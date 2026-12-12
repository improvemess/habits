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
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import org.isoron.uhabits.BuildConfig
import org.isoron.uhabits.R
import org.isoron.uhabits.core.sharing.FriendCandidate
import org.isoron.uhabits.core.sharing.FriendConnections
import org.isoron.uhabits.core.sharing.FriendLinks
import org.isoron.uhabits.core.sharing.FriendsException
import org.isoron.uhabits.core.sharing.OwnFriendCode
import org.isoron.uhabits.core.sharing.SharingApiException
import org.isoron.uhabits.core.sharing.SharingServers
import org.isoron.uhabits.sharing.ui.ButtonKind
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity
import org.isoron.uhabits.sharing.ui.Navigation
import org.isoron.uhabits.sharing.ui.Tone
import org.isoron.uhabits.sharing.ui.margins
import java.io.File
import java.text.DateFormat
import java.time.Instant
import java.util.Date

/**
 * Adding a friend: show your own friend code (link and QR code), or add one
 * from a friends link, code or QR code.
 */
class FriendConnectionsActivity : FriendsScreenActivity() {

    private lateinit var friends: FriendConnections
    private var photoUri: Uri? = null
    private var message: String? = null
    private var busy = false
    private var linkText = ""

    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val uri = photoUri
        if (taken && uri != null) onImage(uri)
    }

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onImage(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        friends = component.friendConnections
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

    private fun defaultServer(): String? =
        SharingServers.normalize(component.preferences.sharingServerUrl, BuildConfig.DEBUG)

    private fun render() {
        val body = mutableListOf<View>()
        message?.let { body.add(ui.banner(Tone.DANGER, null, it)) }
        if (busy) {
            body.add(ui.waiting(getString(R.string.friends_loading_step)))
            show(body = body, title = getString(R.string.fc_add_friend), navigation = Navigation.CLOSE)
            return
        }
        body.add(ui.paragraph(getString(R.string.friends_add_intro), muted = true))
        body.add(ui.button(getString(R.string.friends_show_my_code)) { withName { onShowCode() } })
        val scan = ui.button(getString(R.string.friends_scan_code), ButtonKind.SECONDARY) { scanWithCamera() }
        scan.margins(top = 8)
        body.add(scan)
        body.add(ui.button(getString(R.string.fc_scan_image), ButtonKind.TEXT) { pickImage.launch("image/*") })
        body.add(ui.section(getString(R.string.friends_far_apart)))
        val (row, input) = ui.inputRow(getString(R.string.friends_paste_link), linkText, "https://…")
        input.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        input.contentDescription = getString(R.string.friends_paste_link)
        body.add(ui.card(row))
        body.add(
            ui.button(getString(R.string.fc_continue), ButtonKind.TEXT) {
                linkText = input.text.toString()
                onLinkText(linkText)
            }
        )
        show(body = body, title = getString(R.string.fc_add_friend), navigation = Navigation.CLOSE)
    }

    /** Friends see your name: asked once, before the first code or request. */
    private fun withName(block: () -> Unit) {
        if (friends.ownDisplayName != null) block() else editOwnName(friends) { block() }
    }

    // Own friend code

    private fun onShowCode() {
        val server = defaultServer()
        if (server == null) {
            showStatus(getString(R.string.fc_server_invalid))
            return
        }
        busy(server) { showCode(friends.createCode(server)) }
    }

    private fun showCode(code: OwnFriendCode) {
        val view = column()
        if (code.sasDropped) view.addView(text(getString(R.string.friends_sas_dropped)))
        view.addView(text(getString(R.string.fc_code_hint, formatDate(code.expiresAt))))
        view.addView(
            ImageView(this).apply {
                setImageBitmap(renderQrCode(code.link))
                adjustViewBounds = true
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ui.dp(260))
            }
        )
        view.addView(text(code.link).apply { setTextIsSelectable(true) })
        view.addView(safetyNumber(ui, R.string.fc_your_fingerprint, code.fingerprint))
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
        val link = try {
            FriendLinks.parse(text, BuildConfig.DEBUG)
        } catch (e: FriendsException) {
            if (!FriendLinks.isCode(text)) {
                showStatus(friendScreenError(e, ""))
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
        withName { busy(server) { showCandidate(friends.resolve(server, code, link?.fingerprint, link?.mcp == true, link?.sas == true)) } }
    }

    private fun showCandidate(candidate: FriendCandidate) {
        val changed = candidate.changedFrom
        if (changed != null) {
            val view = column()
            view.addView(text(getString(R.string.fc_key_changed_message, friendName(changed))))
            view.addView(safetyNumber(ui, R.string.fc_old_fingerprint, changed.fingerprint))
            view.addView(safetyNumber(ui, R.string.fc_new_fingerprint, candidate.fingerprint))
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
        view.addView(safetyNumber(ui, R.string.fc_their_fingerprint, candidate.fingerprint))
        if (candidate.matchesLink) view.addView(text(getString(R.string.fc_matches_link)))
        if (candidate.sasCommitment == null) view.addView(text(getString(R.string.friends_digits_not_offered)))
        val mcp = CheckBox(this).apply {
            text = getString(R.string.fc_is_mcp)
            isChecked = candidate.mcp
        }
        view.addView(mcp)
        view.addView(text(getString(R.string.fc_mcp_explanation)))
        AlertDialog.Builder(this)
            .setTitle(R.string.fc_candidate_title)
            .setView(ScrollView(this).apply { addView(view) })
            .setPositiveButton(R.string.fc_send_request) { _, _ ->
                busy(candidate.serverUrl) {
                    friends.sendRequest(candidate, friends.ownDisplayName, verified = false, mcp = mcp.isChecked)
                    Toast.makeText(
                        this,
                        getString(R.string.fc_request_sent, name ?: getString(R.string.fc_unnamed)),
                        Toast.LENGTH_LONG
                    ).show()
                    finish()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // Helpers

    /** Runs [block] with a progress indicator; shows errors instead of crashing. */
    private fun busy(server: String, block: suspend () -> Unit) {
        message = null
        busy = true
        render()
        scope.launch {
            try {
                block()
            } catch (e: SharingApiException) {
                message = friendScreenError(e, server)
            } catch (e: FriendsException) {
                message = friendScreenError(e, server)
            } finally {
                busy = false
                render()
            }
        }
    }

    private fun showStatus(text: String) {
        message = text
        render()
    }

    private fun formatDate(iso: String): String = try {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date.from(Instant.parse(iso)))
    } catch (e: Exception) {
        iso
    }

    private fun column() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val padding = ui.dp(24)
        setPadding(padding, padding / 2, padding, 0)
    }

    private fun text(value: String) = TextView(this).apply {
        text = value
        val padding = ui.dp(8)
        setPadding(0, padding, 0, padding)
    }
}
