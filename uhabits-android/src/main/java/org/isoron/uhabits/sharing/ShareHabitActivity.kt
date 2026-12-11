/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.sharing

import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.isoron.platform.gui.toInt
import org.isoron.uhabits.BuildConfig
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.settings.SettingsActivity
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.sharing.FriendCrypto
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.FriendsException
import org.isoron.uhabits.core.sharing.InviteLink
import org.isoron.uhabits.core.sharing.KeyRenewal
import org.isoron.uhabits.core.sharing.McpShares
import org.isoron.uhabits.core.sharing.Reader
import org.isoron.uhabits.core.sharing.ServerCheck
import org.isoron.uhabits.core.sharing.Share
import org.isoron.uhabits.core.sharing.SharedHistory
import org.isoron.uhabits.core.sharing.SharingApiException
import org.isoron.uhabits.core.sharing.SharingServers
import org.isoron.uhabits.core.sharing.SharingService
import org.isoron.uhabits.databinding.ShareHabitBinding
import org.isoron.uhabits.utils.applyBottomInset
import org.isoron.uhabits.utils.applyRootViewInsets
import org.isoron.uhabits.utils.currentTheme
import org.isoron.uhabits.utils.setupToolbar
import java.text.DateFormat
import java.time.Instant
import java.util.Date

/**
 * Shares one habit with friends (#34): choose the history, share, invite
 * friends with a link or QR code, see and remove them, stop sharing.
 *
 * Opened from the habit screen with the habit's URI as data.
 */
class ShareHabitActivity : AppCompatActivity() {

    private lateinit var binding: ShareHabitBinding
    private lateinit var habit: Habit
    private lateinit var service: SharingService
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var share: Share? = null

    /** The habit color in the current theme, for buttons and radio buttons (#96). */
    private var accentColor = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val component = (application as HabitsApplication).component
        AndroidThemeSwitcher(this, component.preferences).apply()
        val found = intent.data?.let { component.habitList.getById(ContentUris.parseId(it)) }
        if (found == null) {
            finish()
            return
        }
        habit = found
        service = component.sharingService

        binding = ShareHabitBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val appTheme = binding.root.currentTheme()
        binding.root.setupToolbar(
            toolbar = binding.toolbar,
            title = getString(R.string.share_with_friends),
            color = habit.color,
            theme = appTheme
        )
        accentColor = appTheme.color(habit.color).toInt()
        listOf(binding.shareButton, binding.friendButton, binding.inviteButton, binding.mcpButton, binding.sendLinkButton, binding.stopButton)
            .forEach { colorButton(it) }
        val radioTint = ColorStateList.valueOf(accentColor)
        binding.historyToday.buttonTintList = radioTint
        binding.historyAll.buttonTintList = radioTint
        binding.outerLinearLayout.applyBottomInset()
        binding.root.applyRootViewInsets()

        val server = component.preferences.sharingServerUrl
        binding.newShareServer.text = getString(R.string.share_server, sharingHost(server))
        binding.shareButton.setOnClickListener { onShare(server) }
        binding.friendButton.setOnClickListener { onShareWithFriend() }
        binding.inviteButton.setOnClickListener { onInvite() }
        binding.mcpButton.setOnClickListener { onShareWithMcp() }
        binding.stopButton.setOnClickListener { onStopSharing() }

        share = service.sharesOf(habit).firstOrNull()
        render()
    }

    /**
     * "Nach oben" führt zurück zur Habit-Ansicht, die noch darunter liegt. Ohne das
     * startet AppCompat die Eltern-Activity neu, aber ohne die Habit-URI, und
     * ShowHabitActivity stürzte ab.
     */
    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun render() {
        val current = share
        binding.notSharedCard.visibility = if (current == null) View.VISIBLE else View.GONE
        binding.sharedCard.visibility = if (current != null) View.VISIBLE else View.GONE
        binding.friendsCard.visibility = if (current != null) View.VISIBLE else View.GONE
        if (current != null) {
            binding.shareServer.text = getString(R.string.share_server, sharingHost(current.serverUrl))
            loadFriends(current)
        }
    }

    private fun onShare(server: String) {
        val history = if (binding.historyAll.isChecked) SharedHistory.ALL else SharedHistory.FROM_TODAY
        busy(server) {
            val check = service.checkServer(server, allowInsecure = BuildConfig.DEBUG)
            if (check is ServerCheck.Ok) {
                share = service.share(habit, check.serverUrl, history)
                render()
            } else {
                serverCheckMessage(check, server)?.let { showStatus(it) }
            }
        }
    }

    /** Seals the share key to a friend's device and uploads it, instead of sending an invite link (#326). */
    private fun onShareWithFriend() {
        val current = share ?: return
        val component = (application as HabitsApplication).component
        val server = FriendCrypto.canonicalServerUrl(current.serverUrl)
        val friends = component.friendConnections.pins().filter {
            it.state == FriendPin.State.PINNED && it.friendshipId != null && it.serverUrl == server
        }
        if (friends.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle(R.string.share_with_friend)
                .setMessage(R.string.share_friend_none)
                .setPositiveButton(R.string.friend_connections) { _, _ ->
                    startActivity(Intent(this, FriendConnectionsActivity::class.java))
                }
                .setNegativeButton(R.string.no, null)
                .show()
            return
        }
        val names = friends.map { it.displayName?.takeIf { name -> name.isNotBlank() } ?: getString(R.string.fc_unnamed) }
        AlertDialog.Builder(this)
            .setTitle(R.string.share_friend_pick_title)
            .setItems(names.toTypedArray()) { _, index -> confirmShareWithFriend(current, friends[index], names[index]) }
            .setNegativeButton(R.string.no, null)
            .show()
    }

    private fun confirmShareWithFriend(current: Share, friend: FriendPin, name: String) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.share_friend_confirm_title, name))
            .setMessage(R.string.share_friend_confirm)
            .setPositiveButton(R.string.share_friend_confirm_button) { _, _ ->
                busy(current.serverUrl) {
                    val sent = (application as HabitsApplication).component.grantService.shareWithFriend(current, friend, current.keyRevision)
                    var message = getString(R.string.share_friend_done, name, sent.grants.size)
                    if (sent.skippedDevices > 0) message += "\n" + getString(R.string.share_friend_skipped, sent.skippedDevices)
                    showStatus(message)
                }
            }
            .setNegativeButton(R.string.no, null)
            .show()
    }

    private fun onInvite() {
        val current = share ?: return
        busy(current.serverUrl) { showInvite(service.createInvite(current)) }
    }

    /**
     * Creates an invite (one habit) and opens `<mcp-url>/shares/add#<invite-url>` in the
     * browser (#320). The invite URL contains the share key: it is never logged or shown.
     */
    private fun onShareWithMcp() {
        val current = share ?: return
        val mcpUrl = (application as HabitsApplication).component.preferences.mcpServerUrl
        if (SharingServers.normalize(mcpUrl, allowInsecure = BuildConfig.DEBUG) == null) {
            AlertDialog.Builder(this)
                .setTitle(R.string.share_with_mcp)
                .setMessage(R.string.share_mcp_not_configured)
                .setPositiveButton(R.string.share_mcp_open_settings) { _, _ ->
                    startActivity(Intent(this, SettingsActivity::class.java))
                }
                .setNegativeButton(R.string.no, null)
                .show()
            return
        }
        busy(current.serverUrl) {
            val link = service.createInvite(current)
            val url = McpShares.addShareUrl(mcpUrl, link.url, allowInsecure = BuildConfig.DEBUG)
            if (url == null) {
                showStatus(getString(R.string.pref_mcp_server_invalid))
            } else {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (e: ActivityNotFoundException) {
                    showStatus(getString(R.string.share_mcp_no_browser))
                }
            }
        }
    }

    private fun showInvite(link: InviteLink) {
        binding.invitePanel.visibility = View.VISIBLE
        binding.inviteQr.setImageBitmap(qrCode(link.url))
        binding.inviteLink.text = link.url
        binding.inviteHint.text = getString(R.string.share_invite_hint, formatDate(link.expiresAt))
        binding.sendLinkButton.setOnClickListener {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, getString(R.string.share_invite_message, habit.name, link.url))
            }
            startActivity(Intent.createChooser(send, getString(R.string.share_send_link)))
        }
    }

    private fun loadFriends(current: Share) {
        busy(current.serverUrl) { showFriends(current, service.readers(current)) }
    }

    private fun showFriends(current: Share, readers: List<Reader>) {
        val list = binding.friendsList
        list.removeAllViews()
        if (readers.isEmpty()) {
            list.addView(TextView(this).apply { text = getString(R.string.share_no_friends) })
            return
        }
        for (reader in readers) {
            val name = reader.displayName ?: getString(R.string.share_unnamed_friend)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(
                TextView(this).apply {
                    text = name
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
            )
            row.addView(
                MaterialButton(this, null, R.attr.borderlessButtonStyle).apply {
                    colorButton(this)
                    text = getString(R.string.share_remove_friend)
                    setOnClickListener { confirmRevoke(current, reader, name) }
                }
            )
            list.addView(row)
        }
    }

    /**
     * Two ways to take access away (#328): *Revoke access* stops new data and is quick; *Revoke and renew key*
     * also moves the share to a new key, which is the only way to really exclude somebody. Both say what stays with the friend.
     */
    private fun confirmRevoke(current: Share, reader: Reader, name: String) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.share_revoke_title, name))
            .setMessage(getString(R.string.share_revoke_message, name))
            .setPositiveButton(R.string.share_revoke) { _, _ -> revoke(current, reader, renewKey = false) }
            .setNeutralButton(R.string.share_revoke_renew) { _, _ -> confirmRenew(current, reader, name) }
            .setNegativeButton(R.string.no, null)
            .show()
    }

    private fun confirmRenew(current: Share, reader: Reader, name: String) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.share_renew_title, name))
            .setMessage(getString(R.string.share_renew_message, name))
            .setPositiveButton(R.string.share_revoke_renew) { _, _ -> revoke(current, reader, renewKey = true) }
            .setNegativeButton(R.string.no, null)
            .show()
    }

    private fun revoke(current: Share, reader: Reader, renewKey: Boolean) {
        val component = (application as HabitsApplication).component
        busy(current.serverUrl) {
            val friendshipId = reader.friendshipId
            if (friendshipId != null) {
                component.shareAccess.revokeFriend(current, friendshipId)
            } else {
                service.removeReader(current, reader.readerId)
            }
            var message = getString(R.string.share_revoked)
            if (renewKey) {
                // Everybody who is left is found on the server after the revocation.
                val renewal = component.shareAccess.renewKey(habit, current)
                share = service.sharesOf(habit).firstOrNull()
                message = renewalMessage(renewal)
            }
            showFriends(share ?: current, service.readers(current))
            showStatus(message)
        }
    }

    private fun renewalMessage(renewal: KeyRenewal): String {
        val lines = mutableListOf(getString(R.string.share_renewed, renewal.keyRevision, renewal.regranted.size))
        if (renewal.failed.isNotEmpty()) {
            val names = renewal.failed.joinToString { it.name ?: getString(R.string.fc_unnamed) }
            lines.add(getString(R.string.share_renew_failed, names))
        }
        if (renewal.linkReadersLeft > 0) lines.add(getString(R.string.share_renew_link_readers, renewal.linkReadersLeft))
        return lines.joinToString("\n")
    }

    /** Text and ripple in the habit color, like the toolbar (#96). */
    private fun colorButton(button: MaterialButton) {
        button.setTextColor(accentColor)
        button.rippleColor = ColorStateList.valueOf(accentColor).withAlpha(RIPPLE_ALPHA)
    }

    private fun onStopSharing() {
        val current = share ?: return
        AlertDialog.Builder(this)
            .setTitle(R.string.share_stop)
            .setMessage(R.string.share_stop_message)
            .setPositiveButton(R.string.share_stop) { _, _ ->
                service.stopSharing(current)
                share = null
                binding.invitePanel.visibility = View.GONE
                render()
            }
            .setNegativeButton(R.string.no, null)
            .show()
    }

    /** Runs [block] with a progress indicator; shows errors of [server] instead of crashing. */
    private fun busy(server: String, block: suspend () -> Unit) {
        binding.status.visibility = View.GONE
        binding.progress.visibility = View.VISIBLE
        scope.launch {
            try {
                block()
            } catch (e: SharingApiException) {
                Log.w("ShareHabitActivity", "Sharing request failed", e)
                showStatus(friendsErrorMessage(e.friendsError) ?: sharingErrorMessage(e, server))
            } catch (e: FriendsException) {
                showStatus(friendsErrorMessage(e.error) ?: e.message ?: e.error.code)
            } catch (e: IllegalArgumentException) {
                // E.g. the friend lives on another server than the share.
                Log.w("ShareHabitActivity", "Cannot share with this friend", e)
                showStatus(getString(R.string.share_friend_other_server))
            } finally {
                binding.progress.visibility = View.GONE
            }
        }
    }

    private fun showStatus(message: String) {
        binding.status.text = message
        binding.status.visibility = View.VISIBLE
    }

    private fun formatDate(iso: String): String = try {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date.from(Instant.parse(iso)))
    } catch (e: Exception) {
        iso
    }

    private fun qrCode(text: String): Bitmap {
        val size = 512
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
        val pixels = IntArray(size * size) { i -> if (matrix[i % size, i / size]) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }

    companion object {
        /** About 20 %, like the ripple of a Material text button. */
        private const val RIPPLE_ALPHA = 0x33
    }
}
