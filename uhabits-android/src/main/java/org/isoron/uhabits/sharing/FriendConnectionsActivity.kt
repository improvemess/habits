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

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.isoron.uhabits.BuildConfig
import org.isoron.uhabits.R
import org.isoron.uhabits.core.sharing.FriendCandidate
import org.isoron.uhabits.core.sharing.FriendConnections
import org.isoron.uhabits.core.sharing.FriendLinks
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.FriendsException
import org.isoron.uhabits.core.sharing.SharingApiException
import org.isoron.uhabits.core.sharing.SharingServers
import org.isoron.uhabits.sharing.ui.ButtonKind
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity
import org.isoron.uhabits.sharing.ui.Navigation
import org.isoron.uhabits.sharing.ui.Tone
import org.isoron.uhabits.sharing.ui.margins
import java.text.DateFormat
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.Date

/**
 * Adding a friend (#347) as a short flow: show your code or take theirs (scan,
 * picture or link), confirm, and wait for the other side. The screens move on
 * by themselves; the comparison follows in [CompareActivity].
 */
class FriendConnectionsActivity : FriendsScreenActivity() {

    private sealed class Step {
        data object Choose : Step()
        data class Code(val code: ShownCode) : Step()
        data class Confirm(val candidate: FriendCandidate) : Step()
        data class Sent(val server: String, val fingerprint: String) : Step()
    }

    /** The own code on screen; [known] are the requests that were there before it. */
    private data class ShownCode(
        val server: String,
        val link: String,
        val fingerprint: String,
        val expiresAt: String,
        val sasDropped: Boolean,
        val known: Set<String>
    ) {
        val expired: Boolean
            get() = try {
                Instant.parse(expiresAt).isBefore(Instant.now())
            } catch (e: DateTimeParseException) {
                false
            }
    }

    private lateinit var friends: FriendConnections
    private var step: Step = Step.Choose
    private var message: String? = null

    /** What is being done right now; null if the screen waits for the user. */
    private var busy: String? = null
    private var work: Job? = null
    private var polling: Job? = null
    private var linkText = ""

    private val scan = registerForActivityResult(ScanActivity.Contract()) { text ->
        if (text != null) onLinkText(text)
    }

    private var notificationsRefused = false

    private val askForNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsRefused = !it
        render()
    }

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = navigateUp()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        friends = component.friendConnections
        onBackPressedDispatcher.addCallback(this, back)
        savedInstanceState?.let { restore(it) }
        render()
        if (savedInstanceState == null) handleLink(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLink(intent)
    }

    override fun onResume() {
        super.onResume()
        poll()
    }

    override fun onPause() {
        polling?.cancel()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_LINK, linkText)
        when (val current = step) {
            is Step.Code -> with(current.code) {
                outState.putStringArray(STATE_CODE, arrayOf(server, link, fingerprint, expiresAt, sasDropped.toString()))
                outState.putStringArray(STATE_KNOWN, known.toTypedArray())
            }
            is Step.Sent -> outState.putStringArray(STATE_SENT, arrayOf(current.server, current.fingerprint))
            else -> Unit
        }
    }

    private fun restore(state: Bundle) {
        linkText = state.getString(STATE_LINK).orEmpty()
        state.getStringArray(STATE_CODE)?.let {
            val known = state.getStringArray(STATE_KNOWN).orEmpty().toSet()
            step = Step.Code(ShownCode(it[0], it[1], it[2], it[3], it[4].toBoolean(), known))
        }
        state.getStringArray(STATE_SENT)?.let { step = Step.Sent(it[0], it[1]) }
    }

    /** Back and the arrow lead to the first step; from there, and once the request left, out of the flow. */
    override fun navigateUp() {
        if (step is Step.Choose && busy == null || step is Step.Sent) {
            finish()
        } else {
            go(Step.Choose)
        }
    }

    private fun go(next: Step) {
        work?.cancel()
        polling?.cancel()
        busy = null
        message = null
        step = next
        render()
        poll()
    }

    /** A friends link opened from the browser, a QR code or a messenger: always asks before anything is sent. */
    private fun handleLink(intent: Intent?) {
        if (intent == null) return
        val link = intent.data?.toString() ?: return
        intent.data = null
        go(Step.Choose)
        onLinkText(link)
    }

    private fun defaultServer(): String? =
        SharingServers.normalize(component.preferences.sharingServerUrl, BuildConfig.DEBUG)

    private fun render() {
        back.isEnabled = !(step is Step.Choose && busy == null) && step !is Step.Sent
        val doing = busy
        if (doing != null) {
            show(
                body = listOf(ui.waiting(doing)),
                footerViews = listOf(ui.button(getString(android.R.string.cancel), ButtonKind.TEXT) { go(Step.Choose) }),
                title = getString(R.string.fc_add_friend),
                navigation = Navigation.CLOSE
            )
            return
        }
        when (val current = step) {
            Step.Choose -> renderChoose()
            is Step.Code -> renderCode(current.code)
            is Step.Confirm -> renderConfirm(current.candidate)
            is Step.Sent -> renderSent(current)
        }
    }

    private fun errorBanner(): View? = message?.let { ui.banner(Tone.DANGER, null, it) }

    // First step

    private fun renderChoose() {
        val body = mutableListOf<View>()
        errorBanner()?.let { body.add(it) }
        body.add(ui.paragraph(getString(R.string.friends_add_intro), muted = true))
        body.add(ui.button(getString(R.string.friends_show_my_code)) { withName { onShowCode() } })
        val scanButton = ui.button(getString(R.string.friends_scan_code), ButtonKind.SECONDARY) { scan.launch(Unit) }
        scanButton.margins(top = 8)
        body.add(scanButton)
        body.add(ui.section(getString(R.string.friends_far_apart)).apply { margins(top = 16) })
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
            showError(getString(R.string.fc_server_invalid))
            return
        }
        run(server, getString(R.string.friends_code_making)) {
            // What waits already must not look like the answer to the new code.
            val known = refreshFriends(server).incoming.map { it.request.requestId }.toSet()
            val code = friends.createCode(server)
            step = Step.Code(
                ShownCode(server, code.link, code.fingerprint, code.expiresAt, code.sasDropped, known)
            )
            FriendsStatus(this).codeOpenUntil = epochMillis(code.expiresAt)
            ShareSyncWork.scheduleFriendsWaiting(this)
        }
    }

    private fun renderCode(code: ShownCode) {
        val body = mutableListOf<View>()
        errorBanner()?.let { body.add(it) }
        val footer = mutableListOf<View>()
        if (code.expired) {
            body.add(
                ui.banner(
                    Tone.DANGER,
                    getString(R.string.friends_code_expired_title),
                    getString(R.string.friends_code_expired_text)
                )
            )
            footer.add(ui.button(getString(R.string.friends_code_new)) { onShowCode() })
        } else {
            if (code.sasDropped) body.add(ui.banner(Tone.WARN, null, getString(R.string.friends_sas_dropped)))
            body.add(ui.paragraph(getString(R.string.friends_code_scan_hint), muted = true, center = true))
            body.add(qrCode(code.link))
            body.add(ui.note(getString(R.string.friends_code_valid, formatDate(code.expiresAt)), center = true))
            val waiting = ui.chip(getString(R.string.friends_code_waiting), Tone.NEUTRAL)
            (waiting.layoutParams as LinearLayout.LayoutParams).gravity = android.view.Gravity.CENTER_HORIZONTAL
            waiting.margins(bottom = 12)
            waiting.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            body.add(waiting)
            notificationOffer(getString(R.string.friends_notify_question))?.let { body.add(it) }
            footer.add(ui.button(getString(R.string.friends_code_send), ButtonKind.SECONDARY) { send(code.link) })
        }
        val link = ui.text(code.link, 13f, R.attr.editorMuted)
        link.setTextIsSelectable(true)
        link.margins(bottom = 8)
        body.add(
            ui.details(
                getString(R.string.friends_details),
                ui.note(getString(R.string.friends_server, sharingHost(code.server))),
                link,
                safetyNumber(ui, R.string.fc_your_fingerprint, code.fingerprint)
            )
        )
        show(body = body, footerViews = footer, title = getString(R.string.friends_code_title))
    }

    /** Black on a white card in both themes, so that cameras can read it. */
    private fun qrCode(link: String): View {
        val image = ImageView(this)
        image.setImageBitmap(renderQrCode(link))
        image.adjustViewBounds = true
        image.background = ui.rounded(android.graphics.Color.WHITE, 16)
        image.clipToOutline = true
        image.contentDescription = getString(R.string.friends_code_description)
        image.layoutParams = LinearLayout.LayoutParams(ui.dp(260), ui.dp(260)).apply {
            gravity = android.view.Gravity.CENTER_HORIZONTAL
        }
        image.margins(bottom = 12)
        return image
    }

    private fun send(link: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, link)
        }
        startActivity(Intent.createChooser(send, getString(R.string.friends_code_send)))
    }

    // Their code

    /** A friends link (any form) or a friend code typed by hand, for the sharing server of the settings. */
    private fun onLinkText(text: String) {
        val link = try {
            FriendLinks.parse(text, BuildConfig.DEBUG)
        } catch (e: FriendsException) {
            if (!FriendLinks.isCode(text)) {
                showError(friendScreenError(e, ""))
                return
            }
            null
        }
        val server = link?.serverUrl ?: defaultServer()
        val code = link?.code ?: text.trim()
        if (server == null) {
            showError(getString(R.string.fc_server_invalid))
            return
        }
        withName {
            run(server, getString(R.string.friends_looking_up)) {
                step = Step.Confirm(
                    friends.resolve(server, code, link?.fingerprint, link?.mcp == true, link?.sas == true)
                )
            }
        }
    }

    // Confirm and send

    private fun renderConfirm(candidate: FriendCandidate) {
        val changed = candidate.changedFrom
        val body = mutableListOf<View>()
        errorBanner()?.let { body.add(it) }
        val name = candidate.issuer.displayName?.takeIf { it.isNotBlank() }
        val host = sharingHost(candidate.serverUrl)
        val foreign = candidate.serverUrl != defaultServer()
        val already = friends.pins().any {
            it.serverUrl == candidate.serverUrl && it.fingerprint == candidate.fingerprint &&
                it.state == FriendPin.State.PINNED
        }
        val shownName = name ?: getString(if (candidate.mcp) R.string.friends_ai_assistant else R.string.fc_unnamed)
        body.add(
            ui.card(
                ui.row(
                    shownName,
                    sublabel = when {
                        candidate.mcp -> host
                        name == null -> getString(R.string.friends_compare_first)
                        else -> getString(R.string.friends_wants_to_connect)
                    },
                    lead = ui.avatar(shownName, candidate.fingerprint, candidate.mcp),
                    bold = true
                )
            )
        )
        val details = mutableListOf<View>(
            ui.note(getString(if (foreign) R.string.friends_server_foreign else R.string.friends_server, host))
        )
        if (changed != null) {
            body.add(
                ui.banner(
                    Tone.DANGER,
                    getString(R.string.fc_key_changed_title),
                    getString(R.string.fc_key_changed_message, friendName(changed))
                )
            )
            body.add(safetyNumber(ui, R.string.fc_old_fingerprint, changed.fingerprint))
            body.add(safetyNumber(ui, R.string.fc_new_fingerprint, candidate.fingerprint))
        } else {
            details.add(safetyNumber(ui, R.string.fc_their_fingerprint, candidate.fingerprint))
            if (candidate.matchesLink) details.add(ui.note(getString(R.string.fc_matches_link)))
        }
        if (candidate.mcp) {
            body.add(
                ui.banner(Tone.AI, getString(R.string.friends_ai_title), getString(R.string.friends_ai_connect_text))
            )
        }
        if (foreign) body.add(ui.paragraph(getString(R.string.friends_server_foreign, host), muted = true))
        val footer = mutableListOf<View>()
        when {
            changed != null -> Unit
            already -> {
                body.add(ui.banner(Tone.INFO, null, getString(R.string.fc_error_already_friends)))
                footer.add(ui.button(getString(R.string.friends_show_friends)) { finish() })
            }
            else -> {
                if (candidate.sasCommitment == null) {
                    body.add(ui.banner(Tone.INFO, null, getString(R.string.friends_digits_not_offered)))
                }
                if (!candidate.mcp) {
                    val next = if (candidate.sasCommitment == null) {
                        R.string.friends_send_explanation_digits
                    } else {
                        R.string.friends_send_explanation
                    }
                    body.add(ui.paragraph(getString(next, shownName)))
                }
                val label = if (candidate.mcp) R.string.friends_connect else R.string.fc_send_request
                footer.add(ui.button(getString(label)) { send(candidate) })
            }
        }
        footer.add(ui.button(getString(android.R.string.cancel), ButtonKind.TEXT) { go(Step.Choose) })
        body.add(ui.details(getString(R.string.friends_details), *details.toTypedArray()))
        val title = if (candidate.mcp) R.string.friends_ai_connect_title else R.string.fc_candidate_title
        show(body = body, footerViews = footer, title = getString(title))
    }

    private fun send(candidate: FriendCandidate) {
        run(candidate.serverUrl, getString(R.string.friends_sending)) {
            friends.sendRequest(candidate, friends.ownDisplayName, verified = false, mcp = candidate.mcp)
            step = Step.Sent(candidate.serverUrl, candidate.fingerprint)
            ShareSyncWork.scheduleFriendsWaiting(this)
        }
    }

    private fun sentPin(sent: Step.Sent): FriendPin? =
        friends.pins().firstOrNull { it.serverUrl == sent.server && it.fingerprint == sent.fingerprint }

    /** After the request left: who has to act now. */
    private fun renderSent(sent: Step.Sent) {
        val pin = sentPin(sent)
        val name = pin?.let { friendName(it) } ?: getString(R.string.fc_unnamed)
        if (pin == null) {
            result("🤷", getString(R.string.friends_declined_title), getString(R.string.friends_declined_text, name))
            return
        }
        val body = mutableListOf<View>()
        errorBanner()?.let { body.add(it) }
        val next = if (friends.awaitsEmojis(pin) || pin.emojiIndices != null) {
            R.string.friends_sent_text
        } else {
            R.string.friends_sent_text_digits
        }
        body.add(ui.hero("📨", getString(R.string.friends_sent_title), getString(next, name)))
        notificationOffer(getString(R.string.friends_notify_question_name, name))?.let { body.add(it) }
        show(
            body = body,
            footerViews = listOf(
                ui.button(getString(R.string.friends_done)) { finish() },
                ui.button(getString(R.string.fc_cancel_request), ButtonKind.TEXT) { cancel(sent) }
            ),
            navigation = Navigation.CLOSE
        )
    }

    private fun result(picture: String, title: String, text: String) = show(
        body = listOf(ui.hero(picture, title, text)),
        footerViews = listOf(ui.button(getString(R.string.friends_done)) { finish() }),
        navigation = Navigation.CLOSE
    )

    private fun cancel(sent: Step.Sent) {
        polling?.cancel()
        run(sent.server, getString(R.string.friends_loading_step)) {
            val outgoing = refreshFriends(sent.server).outgoing
                .firstOrNull { it.serverUrl == sent.server && it.fingerprint == sent.fingerprint }
            if (outgoing != null) friends.cancel(outgoing)
            finish()
        }
    }

    // Notifications

    /** Offered while waiting, which explains why; null if allowed already or refused once. */
    private fun notificationOffer(question: String): View? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val allowed = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (allowed || notificationsRefused) return null
        return ui.banner(Tone.INFO, null, question, getString(R.string.friends_notify_yes)) {
            askForNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Waiting for the other side

    private suspend fun refreshFriends(server: String) = component.refreshFriends(this, listOf(server))

    /** Asks the server now and then, as long as the screen waits for the other side. */
    private fun poll() {
        polling?.cancel()
        if (busy != null || step !is Step.Code && step !is Step.Sent) return
        polling = scope.launch {
            while (isActive) {
                delay(POLL_MILLIS)
                try {
                    when (val current = step) {
                        is Step.Code -> awaitRequest(current.code)
                        is Step.Sent -> awaitAnswer(current)
                        else -> return@launch
                    }
                } catch (e: SharingApiException) {
                    // Tried again in a moment.
                }
            }
        }
    }

    private suspend fun awaitRequest(code: ShownCode) {
        if (code.expired) {
            render()
            polling?.cancel()
            return
        }
        val request = refreshFriends(code.server).incoming
            .firstOrNull { it.serverUrl == code.server && it.request.requestId !in code.known }
            ?: return
        startActivity(RequestActivity.incoming(this, code.server, request.request.requestId))
        finish()
    }

    private suspend fun awaitAnswer(sent: Step.Sent) {
        val overview = refreshFriends(sent.server)
        val failed = overview.mismatched.firstOrNull { it.serverUrl == sent.server && it.fingerprint == sent.fingerprint }
        val pin = sentPin(sent)
        when {
            failed != null -> {
                // Explained right here.
                FriendsStatus(this).warnings -= friendName(failed)
                val name = friendName(failed)
                result("✋", getString(R.string.friends_not_added, name), getString(R.string.friends_sas_failed, name))
                polling?.cancel()
            }
            pin == null -> {
                render()
                polling?.cancel()
            }
            pin.state == FriendPin.State.PINNED -> {
                startActivity(CompareActivity.intent(this, sent.server, pin.personId))
                finish()
            }
        }
    }

    // Helpers

    /** Runs [block] with a progress indicator; shows errors instead of crashing. */
    private fun run(server: String, doing: String, block: suspend () -> Unit) {
        work?.cancel()
        polling?.cancel()
        message = null
        busy = doing
        render()
        work = scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: SharingApiException) {
                message = friendScreenError(e, server)
            } catch (e: FriendsException) {
                message = friendScreenError(e, server)
            }
            busy = null
            render()
            poll()
        }
    }

    private fun epochMillis(iso: String): Long = try {
        Instant.parse(iso).toEpochMilli()
    } catch (e: DateTimeParseException) {
        0
    }

    private fun showError(text: String) {
        message = text
        render()
    }

    private fun formatDate(iso: String): String = try {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date.from(Instant.parse(iso)))
    } catch (e: DateTimeParseException) {
        iso
    }

    private companion object {
        const val POLL_MILLIS = 5_000L
        const val STATE_LINK = "link"
        const val STATE_CODE = "code"
        const val STATE_KNOWN = "known"
        const val STATE_SENT = "sent"
    }
}
