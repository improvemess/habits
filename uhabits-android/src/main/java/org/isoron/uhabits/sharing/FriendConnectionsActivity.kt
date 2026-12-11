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
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.content.FileProvider
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.isoron.uhabits.BuildConfig
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.sharing.FriendCandidate
import org.isoron.uhabits.core.sharing.FriendConnections
import org.isoron.uhabits.core.sharing.FriendEntry
import org.isoron.uhabits.core.sharing.FriendLinks
import org.isoron.uhabits.core.sharing.FriendOverview
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.FriendsError
import org.isoron.uhabits.core.sharing.FriendsException
import org.isoron.uhabits.core.sharing.IncomingRequest
import org.isoron.uhabits.core.sharing.OwnFriendCode
import org.isoron.uhabits.core.sharing.SharingApiException
import org.isoron.uhabits.core.sharing.SharingServers
import org.isoron.uhabits.core.sharing.UnpinnedFriendship
import org.isoron.uhabits.utils.applyBottomInset
import org.isoron.uhabits.utils.applyRootViewInsets
import org.isoron.uhabits.utils.currentTheme
import org.isoron.uhabits.utils.dp
import org.isoron.uhabits.utils.setupToolbar
import java.io.File
import java.text.DateFormat
import java.time.Instant
import java.util.Date

/**
 * Friends for link-less sharing (#325): create a friend code (link and QR
 * code), add a friend with a link, code or QR code, confirm requests, compare
 * fingerprints and see when a friend's key changed. The keys of friends are
 * pinned on this device; a changed key is never accepted silently.
 */
class FriendConnectionsActivity : AppCompatActivity() {

    private lateinit var friends: FriendConnections
    private lateinit var preferences: Preferences
    private lateinit var content: LinearLayout
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var nameInput: EditText
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var overview: FriendOverview? = null
    private var photoUri: Uri? = null

    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val uri = photoUri
        if (taken && uri != null) onImage(uri)
    }

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onImage(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val component = (application as HabitsApplication).component
        AndroidThemeSwitcher(this, component.preferences).apply()
        friends = component.friendConnections
        preferences = component.preferences

        val toolbar = layoutInflater.inflate(R.layout.toolbar, null) as Toolbar
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = dp(16f).toInt()
            setPadding(padding, padding, padding, padding)
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            visibility = View.GONE
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(toolbar, MATCH_PARENT, WRAP_CONTENT)
            addView(progress, MATCH_PARENT, WRAP_CONTENT)
            addView(ScrollView(this@FriendConnectionsActivity).apply { addView(content) }, MATCH_PARENT, MATCH_PARENT)
        }
        setContentView(root)
        root.setupToolbar(
            toolbar = toolbar,
            title = getString(R.string.friend_connections),
            color = PaletteColor(17),
            theme = root.currentTheme()
        )
        content.applyBottomInset()
        root.applyRootViewInsets()
        status = text("").apply { visibility = View.GONE }
        nameInput = EditText(this).apply {
            setSingleLine()
            hint = getString(R.string.fc_name_label)
            setText(friends.ownDisplayName ?: "")
        }
        render()
        if (savedInstanceState == null) handleLink(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLink(intent)
    }

    /** A friends link opened from the browser, a QR code or a messenger: always asks before anything is sent. */
    private fun handleLink(intent: Intent?) {
        if (intent == null) return
        val link = intent.data?.toString() ?: return
        intent.data = null
        onLinkText(link)
    }

    override fun onResume() {
        super.onResume()
        // A friend can send grants as soon as there is a friendship, so poll the inbox from now on.
        if (friends.pins().any { it.state == FriendPin.State.PINNED }) ShareSyncWork.schedulePeriodicFriendsSync(this)
        refresh()
    }

    override fun onPause() {
        saveName()
        super.onPause()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun defaultServer(): String? = SharingServers.normalize(preferences.sharingServerUrl, BuildConfig.DEBUG)

    private fun saveName() {
        if (::nameInput.isInitialized) friends.ownDisplayName = nameInput.text.toString()
    }

    private fun refresh() {
        busy(defaultServer() ?: "") {
            overview = friends.refresh(listOfNotNull(defaultServer()))
            overview?.dropped?.forEach {
                Toast.makeText(this, getString(R.string.fc_dropped, nameOf(it)), Toast.LENGTH_LONG).show()
            }
            overview?.errors?.entries?.firstOrNull()?.let { showStatus(errorMessage(it.value, it.key)) }
            render()
        }
    }

    // Screen

    private fun render() {
        content.removeAllViews()
        content.addView(text(getString(R.string.fc_name_label)))
        content.addView(nameInput, MATCH_PARENT, WRAP_CONTENT)
        content.addView(button(R.string.fc_show_code) { onShowCode() })
        content.addView(button(R.string.fc_add_friend) { showAddDialog() })
        content.addView(status, MATCH_PARENT, WRAP_CONTENT)

        val current = overview
        val incoming = current?.incoming.orEmpty()
        val unpinned = current?.unpinned.orEmpty()
        if (incoming.isNotEmpty() || unpinned.isNotEmpty()) {
            content.addView(heading(R.string.fc_section_requests))
            for (request in incoming) {
                content.addView(
                    row(
                        getString(R.string.fc_incoming, nameOf(request.request.peer.displayName)),
                        fingerprintLines(request.fingerprint),
                        R.string.fc_review
                    ) { showIncoming(request) }
                )
            }
            for (item in unpinned) {
                content.addView(
                    row(
                        item.friendship.peer.displayName ?: getString(R.string.fc_unnamed),
                        getString(R.string.fc_unpinned),
                        R.string.fc_review
                    ) { showUnpinned(item) }
                )
            }
        }
        content.addView(heading(R.string.fc_section_friends))
        val entries = current?.friends.orEmpty()
        if (entries.isEmpty()) content.addView(text(getString(R.string.fc_none)))
        for (entry in entries) {
            val pin = entry.pin
            content.addView(
                row(nameOf(pin), entryStatus(entry), R.string.fc_review) {
                    if (entry.status == FriendEntry.Status.WAITING) showWaiting(entry) else showFriend(entry)
                }
            )
        }
    }

    private fun entryStatus(entry: FriendEntry): String {
        val description = statusOf(entry)
        return if (entry.pin.mcp) getString(R.string.fc_mcp_suffix, description) else description
    }

    private fun statusOf(entry: FriendEntry): String = when (entry.status) {
        FriendEntry.Status.WAITING -> getString(R.string.fc_waiting, nameOf(entry.pin))
        FriendEntry.Status.KEY_CHANGED -> getString(R.string.fc_status_changed)
        FriendEntry.Status.ENDED -> getString(R.string.fc_status_ended)
        FriendEntry.Status.ACTIVE ->
            getString(if (entry.pin.verified) R.string.fc_verified else R.string.fc_not_verified)
    }

    // Own friend code

    private fun onShowCode() {
        saveName()
        val server = defaultServer()
        if (server == null) {
            showStatus(getString(R.string.fc_server_invalid))
            return
        }
        busy(server) { showCode(friends.createCode(server)) }
    }

    private fun showCode(code: OwnFriendCode) {
        val view = column()
        view.addView(text(getString(R.string.fc_code_hint, formatDate(code.expiresAt))))
        view.addView(
            ImageView(this).apply {
                setImageBitmap(renderQrCode(code.link))
                adjustViewBounds = true
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(260f).toInt())
            }
        )
        view.addView(text(code.link).apply { setTextIsSelectable(true) })
        view.addView(heading(R.string.fc_your_fingerprint))
        view.addView(fingerprintView(code.fingerprint))
        AlertDialog.Builder(this)
            .setTitle(R.string.fc_code_title)
            .setView(ScrollView(this).apply { addView(view) })
            .setPositiveButton(R.string.fc_done, null)
            .setNeutralButton(R.string.fc_send_link) { _, _ ->
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, code.link)
                }
                startActivity(Intent.createChooser(send, getString(R.string.fc_send_link)))
            }
            .show()
    }

    // Adding a friend

    private fun showAddDialog() {
        val input = EditText(this).apply {
            hint = getString(R.string.fc_add_hint)
            setSingleLine()
        }
        val view = column()
        view.addView(text(getString(R.string.fc_add_help)))
        view.addView(input, MATCH_PARENT, WRAP_CONTENT)
        var dialog: AlertDialog? = null
        view.addView(
            button(R.string.fc_scan_camera) {
                dialog?.dismiss()
                scanWithCamera()
            }
        )
        view.addView(
            button(R.string.fc_scan_image) {
                dialog?.dismiss()
                pickImage.launch("image/*")
            }
        )
        dialog = AlertDialog.Builder(this)
            .setTitle(R.string.fc_add_title)
            .setView(view)
            .setPositiveButton(R.string.fc_continue) { _, _ -> onLinkText(input.text.toString()) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun scanWithCamera() {
        val file = File(cacheDir, "friend-qr.jpg")
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        photoUri = uri
        try {
            takePhoto.launch(uri)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.fc_no_camera, Toast.LENGTH_LONG).show()
        }
    }

    private fun onImage(uri: Uri) {
        val text = readQrCode(this, uri)
        File(cacheDir, "friend-qr.jpg").delete()
        if (text == null) {
            showStatus(getString(R.string.fc_no_qr))
        } else {
            onLinkText(text)
        }
    }

    /** A friends link (any form) or a friend code typed by hand, for the sharing server of the settings. */
    private fun onLinkText(text: String) {
        saveName()
        val link = try {
            FriendLinks.parse(text, BuildConfig.DEBUG)
        } catch (e: FriendsException) {
            if (!FriendLinks.isCode(text)) {
                showStatus(errorMessage(e, ""))
                return
            }
            null
        }
        val server = link?.serverUrl ?: defaultServer()
        val code = link?.code ?: text.trim()
        if (server == null) {
            showStatus(getString(R.string.fc_server_invalid))
            return
        }
        busy(server) { showCandidate(friends.resolve(server, code, link?.fingerprint, link?.hostedBy)) }
    }

    private fun showCandidate(candidate: FriendCandidate) {
        val changed = candidate.changedFrom
        if (changed != null) {
            val view = column()
            view.addView(text(getString(R.string.fc_key_changed_message, nameOf(changed))))
            view.addView(heading(R.string.fc_old_fingerprint))
            view.addView(fingerprintView(changed.fingerprint))
            view.addView(heading(R.string.fc_new_fingerprint))
            view.addView(fingerprintView(candidate.fingerprint))
            AlertDialog.Builder(this)
                .setTitle(R.string.fc_key_changed_title)
                .setView(ScrollView(this).apply { addView(view) })
                .setPositiveButton(android.R.string.ok, null)
                .show()
            return
        }
        val name = candidate.issuer.displayName
        val view = column()
        val host = sharingHost(candidate.serverUrl)
        view.addView(
            text(
                if (name.isNullOrBlank()) {
                    getString(R.string.fc_candidate_message_unnamed, host)
                } else {
                    getString(R.string.fc_candidate_message, name, host)
                }
            )
        )
        view.addView(fingerprintView(candidate.fingerprint))
        view.addView(text(getString(if (candidate.matchesLink) R.string.fc_matches_link else R.string.fc_compare_by_hand)))
        val compared = CheckBox(this).apply { text = getString(R.string.fc_compared) }
        view.addView(compared)
        val mcp = CheckBox(this).apply {
            text = getString(R.string.fc_is_mcp)
            isChecked = candidate.mcpSuggested
        }
        view.addView(mcp)
        view.addView(text(getString(R.string.fc_mcp_explanation)))
        AlertDialog.Builder(this)
            .setTitle(R.string.fc_candidate_title)
            .setView(ScrollView(this).apply { addView(view) })
            .setPositiveButton(R.string.fc_send_request) { _, _ ->
                busy(candidate.serverUrl) {
                    friends.sendRequest(candidate, friends.ownDisplayName, compared.isChecked, mcp.isChecked)
                    Toast.makeText(
                        this,
                        getString(R.string.fc_request_sent, name ?: getString(R.string.fc_unnamed)),
                        Toast.LENGTH_LONG
                    ).show()
                    overview = friends.refresh(listOfNotNull(defaultServer()))
                    render()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // Requests and friends

    private fun showIncoming(request: IncomingRequest) {
        val name = nameOf(request.request.peer.displayName)
        val view = column()
        view.addView(text(getString(R.string.fc_review_message, name)))
        view.addView(fingerprintView(request.fingerprint))
        request.sameNameAs?.let { view.addView(warning(getString(R.string.fc_same_name_warning, nameOf(it)))) }
        val compared = CheckBox(this).apply { text = getString(R.string.fc_compared) }
        view.addView(compared)
        AlertDialog.Builder(this)
            .setTitle(R.string.fc_review_title)
            .setView(ScrollView(this).apply { addView(view) })
            .setPositiveButton(R.string.fc_accept) { _, _ ->
                busy(request.serverUrl) {
                    friends.accept(request, compared.isChecked)
                    overview = friends.refresh(listOfNotNull(defaultServer()))
                    render()
                }
            }
            .setNegativeButton(R.string.fc_decline) { _, _ ->
                busy(request.serverUrl) {
                    friends.decline(request)
                    overview = friends.refresh(listOfNotNull(defaultServer()))
                    render()
                }
            }
            .setNeutralButton(android.R.string.cancel, null)
            .show()
    }

    private fun showUnpinned(item: UnpinnedFriendship) {
        val view = column()
        view.addView(text(getString(R.string.fc_unpinned_message)))
        view.addView(fingerprintView(item.friendship.peer.fingerprint))
        val compared = CheckBox(this).apply { text = getString(R.string.fc_compared) }
        view.addView(compared)
        AlertDialog.Builder(this)
            .setTitle(item.friendship.peer.displayName ?: getString(R.string.fc_unnamed))
            .setView(ScrollView(this).apply { addView(view) })
            .setPositiveButton(R.string.fc_pin) { _, _ ->
                busy(item.serverUrl) {
                    friends.pin(item, compared.isChecked)
                    overview = friends.refresh(listOfNotNull(defaultServer()))
                    render()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showWaiting(entry: FriendEntry) {
        val outgoing = overview?.outgoing?.firstOrNull {
            it.serverUrl == entry.pin.serverUrl && it.request.peer.identityId == entry.pin.personId
        }
        val view = column()
        view.addView(text(getString(R.string.fc_waiting, nameOf(entry.pin))))
        view.addView(fingerprintView(entry.pin.fingerprint))
        AlertDialog.Builder(this)
            .setTitle(nameOf(entry.pin))
            .setView(view)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(R.string.fc_cancel_request) { _, _ ->
                busy(entry.pin.serverUrl) {
                    if (outgoing != null) friends.cancel(outgoing) else friends.remove(entry.pin)
                    overview = friends.refresh(listOfNotNull(defaultServer()))
                    render()
                }
            }
            .show()
    }

    private fun showFriend(entry: FriendEntry) {
        val pin = entry.pin
        val view = column()
        if (entry.status == FriendEntry.Status.KEY_CHANGED) {
            view.addView(warning(getString(R.string.fc_status_changed)))
            view.addView(heading(R.string.fc_old_fingerprint))
            view.addView(fingerprintView(pin.fingerprint))
            view.addView(heading(R.string.fc_new_fingerprint))
            view.addView(fingerprintView(entry.newFingerprint ?: ""))
        } else {
            if (entry.status == FriendEntry.Status.ENDED) view.addView(text(getString(R.string.fc_status_ended)))
            view.addView(heading(R.string.fc_their_fingerprint))
            view.addView(fingerprintView(pin.fingerprint))
            view.addView(heading(R.string.fc_your_fingerprint))
            view.addView(fingerprintView(friends.ownFingerprint()))
        }
        val verified = CheckBox(this).apply {
            text = getString(R.string.fc_mark_verified)
            isChecked = pin.verified
            visibility = if (entry.status == FriendEntry.Status.ACTIVE) View.VISIBLE else View.GONE
        }
        view.addView(verified)
        val mcp = CheckBox(this).apply {
            text = getString(R.string.fc_is_mcp)
            isChecked = pin.mcp
        }
        view.addView(mcp)
        if (pin.mcp) view.addView(text(getString(R.string.fc_mcp_explanation)))
        val builder = AlertDialog.Builder(this)
            .setTitle(nameOf(pin))
            .setView(ScrollView(this).apply { addView(view) })
            .setPositiveButton(android.R.string.ok) { _, _ ->
                if (verified.isChecked != pin.verified && entry.status == FriendEntry.Status.ACTIVE) {
                    friends.setVerified(pin, verified.isChecked)
                }
                if (mcp.isChecked != pin.mcp) friends.setMcp(pin, mcp.isChecked)
                refresh()
            }
            .setNegativeButton(R.string.fc_remove) { _, _ -> confirmRemove(pin) }
        val newFingerprint = entry.newFingerprint
        if (entry.status == FriendEntry.Status.KEY_CHANGED && newFingerprint != null) {
            builder.setNeutralButton(R.string.fc_repin) { _, _ -> confirmRepin(pin, newFingerprint) }
        }
        builder.show()
    }

    private fun confirmRemove(pin: FriendPin) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.fc_remove_title, nameOf(pin)))
            .setMessage(R.string.fc_remove_message)
            .setPositiveButton(R.string.fc_remove) { _, _ ->
                busy(pin.serverUrl) {
                    friends.remove(pin)
                    overview = friends.refresh(listOfNotNull(defaultServer()))
                    render()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmRepin(pin: FriendPin, newFingerprint: String) {
        AlertDialog.Builder(this)
            .setTitle(R.string.fc_repin_title)
            .setMessage(R.string.fc_repin_message)
            .setPositiveButton(R.string.fc_repin) { _, _ ->
                busy(pin.serverUrl) {
                    friends.repin(pin, newFingerprint)
                    overview = friends.refresh(listOfNotNull(defaultServer()))
                    render()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // Helpers

    /** Runs [block] with a progress indicator; shows errors instead of crashing. */
    private fun busy(server: String, block: suspend () -> Unit) {
        status.visibility = View.GONE
        progress.visibility = View.VISIBLE
        scope.launch {
            try {
                block()
            } catch (e: SharingApiException) {
                showStatus(errorMessage(e, server))
            } catch (e: FriendsException) {
                showStatus(errorMessage(e, server))
            } finally {
                progress.visibility = View.GONE
            }
        }
    }

    private fun showStatus(message: String) {
        status.text = message
        status.visibility = View.VISIBLE
    }

    private fun errorMessage(e: Exception, server: String): String = when (e) {
        is FriendsException -> when (e.error) {
            FriendsError.FINGERPRINT_MISMATCH -> getString(R.string.fc_error_fingerprint_mismatch)
            FriendsError.PEER_KEY_CHANGED -> getString(R.string.fc_error_key_changed)
            FriendsError.INVALID_PUBLIC_KEY -> getString(R.string.fc_error_invalid_key)
            FriendsError.FRIEND_LINK_VERSION_UNSUPPORTED -> getString(R.string.fc_link_version)
            else -> getString(R.string.fc_link_invalid)
        }
        is SharingApiException -> when (e.friendsError) {
            FriendsError.FRIEND_CODE_NOT_FOUND -> getString(R.string.fc_error_code_not_found)
            FriendsError.FRIEND_CODE_EXPIRED -> getString(R.string.fc_error_code_expired)
            FriendsError.FRIEND_CODE_USED -> getString(R.string.fc_error_code_used)
            FriendsError.CANNOT_BEFRIEND_SELF -> getString(R.string.fc_error_self)
            FriendsError.ALREADY_FRIENDS -> getString(R.string.fc_error_already_friends)
            FriendsError.FRIEND_LIMIT_REACHED -> getString(R.string.fc_error_friend_limit)
            FriendsError.RATE_LIMITED -> getString(R.string.fc_error_rate_limited)
            FriendsError.FRIEND_REQUEST_NOT_PENDING,
            FriendsError.FRIEND_REQUEST_EXPIRED,
            FriendsError.FRIEND_REQUEST_NOT_FOUND -> getString(R.string.fc_error_request_gone)
            FriendsError.FRIENDSHIP_ENDED -> getString(R.string.fc_error_friendship_ended)
            FriendsError.IDENTITY_EXPIRED -> getString(R.string.fc_error_identity_expired)
            else ->
                if (e.status == 404 && e.code == null) {
                    getString(R.string.fc_server_unsupported)
                } else {
                    sharingErrorMessage(e, server)
                }
        }
        else -> e.message ?: e.toString()
    }

    private fun nameOf(pin: FriendPin): String = nameOf(pin.displayName)

    private fun nameOf(name: String?): String = name?.takeIf { it.isNotBlank() } ?: getString(R.string.fc_unnamed)

    private fun formatDate(iso: String): String = try {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date.from(Instant.parse(iso)))
    } catch (e: Exception) {
        iso
    }

    /** Twelve groups of five digits, four groups to a line, so that they fit a narrow screen. */
    private fun fingerprintLines(fingerprint: String): String =
        fingerprint.chunked(GROUP_DIGITS).chunked(GROUPS_PER_LINE).joinToString("\n") { it.joinToString(" ") }

    private fun fingerprintView(fingerprint: String) = TextView(this).apply {
        text = fingerprintLines(fingerprint)
        typeface = Typeface.MONOSPACE
        setTextSize(TypedValue.COMPLEX_UNIT_SP, FINGERPRINT_SP)
        setTextIsSelectable(true)
        val padding = dp(8f).toInt()
        setPadding(0, padding, 0, padding)
    }

    private fun column() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val padding = dp(24f).toInt()
        setPadding(padding, padding / 2, padding, 0)
    }

    private fun text(value: String) = TextView(this).apply {
        text = value
        val padding = dp(8f).toInt()
        setPadding(0, padding, 0, padding)
    }

    private fun warning(value: String) = text(value).apply { setTextColor(WARNING_COLOR) }

    private fun heading(res: Int) = text(getString(res)).apply {
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(16f).toInt(), 0, dp(4f).toInt())
    }

    private fun button(res: Int, onClick: () -> Unit) = MaterialButton(this, null, R.attr.borderlessButtonStyle).apply {
        text = getString(res)
        setOnClickListener { onClick() }
    }

    private fun row(title: String, subtitle: String, actionRes: Int, onClick: () -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        }
        texts.addView(
            TextView(this).apply {
                text = title
                setTypeface(typeface, Typeface.BOLD)
            }
        )
        texts.addView(TextView(this).apply { text = subtitle })
        row.addView(texts)
        row.addView(button(actionRes, onClick))
        return row
    }

    private companion object {
        const val GROUP_DIGITS = 5
        const val GROUPS_PER_LINE = 4
        const val FINGERPRINT_SP = 18f
        val WARNING_COLOR = Color.rgb(0xB0, 0x00, 0x20)
    }
}
