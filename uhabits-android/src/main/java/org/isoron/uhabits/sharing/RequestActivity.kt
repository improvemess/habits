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

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import kotlinx.coroutines.launch
import org.isoron.uhabits.R
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.FriendsException
import org.isoron.uhabits.core.sharing.IncomingRequest
import org.isoron.uhabits.core.sharing.SasCheck
import org.isoron.uhabits.core.sharing.SharingApiException
import org.isoron.uhabits.core.sharing.UnpinnedFriendship
import org.isoron.uhabits.sharing.ui.ButtonKind
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity
import org.isoron.uhabits.sharing.ui.Navigation
import org.isoron.uhabits.sharing.ui.Tone

/**
 * A friend request to answer, or a friendship this phone does not know yet:
 * who it is, and accept or decline. The comparison follows.
 */
class RequestActivity : FriendsScreenActivity() {

    private lateinit var server: String
    private var requestId: String? = null
    private var friendshipId: String? = null
    private var request: IncomingRequest? = null
    private var unpinned: UnpinnedFriendship? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        server = intent.getStringExtra(EXTRA_SERVER).orEmpty()
        requestId = intent.getStringExtra(EXTRA_REQUEST)
        friendshipId = intent.getStringExtra(EXTRA_FRIENDSHIP)
        requestId?.let { FriendsNotifications.cancel(this, it) }
        load()
    }

    private fun load() {
        showWaiting(getString(R.string.friends_loading_step))
        scope.launch {
            val overview = component.refreshFriends(this@RequestActivity, listOf(server))
            request = overview.incoming.firstOrNull { it.serverUrl == server && it.request.requestId == requestId }
            unpinned = overview.unpinned.firstOrNull {
                it.serverUrl == server && it.friendship.friendshipId == friendshipId
            }
            val error = overview.errors[server]
            if (request == null && unpinned == null && error != null) failed(error) else render()
        }
    }

    private fun screen(body: List<View>, footer: List<View>, title: String? = null) =
        show(body = body, footerViews = footer, title = title, navigation = Navigation.CLOSE)

    private fun showWaiting(text: String) = screen(listOf(ui.waiting(text)), emptyList())

    private fun failed(e: Exception) {
        screen(
            listOf(ui.banner(Tone.DANGER, getString(R.string.friends_error_title), friendScreenError(e, server))),
            listOf(ui.button(getString(R.string.friends_try_again)) { load() }),
            getString(R.string.fc_review_title)
        )
    }

    private fun render() {
        val incoming = request
        val known = unpinned
        when {
            incoming != null -> {
                val name = friendName(incoming.request.peer.displayName)
                val body = mutableListOf<View>(
                    ui.card(
                        ui.row(
                            name,
                            sublabel = getString(R.string.friends_wants_to_be_friend),
                            lead = ui.avatar(name, incoming.fingerprint),
                            bold = true
                        )
                    )
                )
                incoming.sameNameAs?.let {
                    body.add(ui.banner(Tone.WARN, null, getString(R.string.fc_same_name_warning, friendName(it))))
                }
                val check = incoming.sas
                checkWarning(check, name)?.let { body.add(it) }
                if (check !is SasCheck.Digits) body.add(ui.paragraph(getString(R.string.friends_request_explanation, name)))
                body.add(details(incoming.fingerprint))
                val decline = ui.button(getString(R.string.fc_decline), ButtonKind.TEXT) { decline(incoming) }
                val first = when (check) {
                    // Nothing to accept: somebody else used the code, or the request is our own.
                    SasCheck.Conflict, SasCheck.Reflection -> null
                    SasCheck.NotReady -> ui.button(getString(R.string.friends_try_again)) { load() }
                    else -> ui.button(getString(R.string.fc_accept)) {
                        accept { component.friendConnections.accept(incoming, false) }
                    }
                }
                screen(body, listOfNotNull(first, decline), getString(R.string.fc_review_title))
            }
            known != null -> {
                val name = friendName(known.friendship.peer.displayName)
                screen(
                    listOf(
                        ui.card(
                            ui.row(
                                name,
                                sublabel = getString(R.string.fc_unpinned),
                                lead = ui.avatar(name, known.friendship.peer.fingerprint),
                                bold = true
                            )
                        ),
                        ui.paragraph(getString(R.string.fc_unpinned_message)),
                        details(known.friendship.peer.fingerprint)
                    ),
                    listOf(ui.button(getString(R.string.fc_pin)) { accept { component.friendConnections.pin(known, false) } }),
                    getString(R.string.fc_review_title)
                )
            }
            else -> screen(
                listOf(ui.hero("📭", getString(R.string.friends_request_gone_title), getString(R.string.friends_request_gone))),
                listOf(ui.button(getString(R.string.friends_back_to_friends)) { finish() })
            )
        }
    }

    /** What the user has to know about the emoji check before answering; null if it is ready. */
    private fun checkWarning(check: SasCheck, name: String): View? = when (check) {
        is SasCheck.Emojis -> null
        is SasCheck.Digits -> ui.banner(Tone.INFO, null, getString(R.string.friends_digits_other_side, name))
        SasCheck.Conflict -> ui.banner(Tone.DANGER, null, getString(R.string.friends_conflict))
        SasCheck.Reflection -> ui.banner(Tone.DANGER, null, getString(R.string.friends_reflection))
        SasCheck.NotReady -> ui.banner(Tone.WARN, null, getString(R.string.friends_not_ready))
    }

    private fun details(fingerprint: String) = ui.details(
        getString(R.string.friends_details),
        safetyNumber(ui, R.string.fc_their_fingerprint, fingerprint),
        safetyNumber(ui, R.string.fc_your_fingerprint, component.friendConnections.ownFingerprint())
    )

    private fun accept(block: suspend () -> FriendPin) {
        showWaiting(getString(R.string.friends_accepting))
        scope.launch {
            try {
                val pin = block()
                startActivity(CompareActivity.intent(this@RequestActivity, pin.serverUrl, pin.personId))
                finish()
            } catch (e: SharingApiException) {
                failed(e)
            } catch (e: FriendsException) {
                failed(e)
            }
        }
    }

    private fun decline(incoming: IncomingRequest) {
        showWaiting(getString(R.string.friends_declining))
        scope.launch {
            try {
                component.friendConnections.decline(incoming)
                finish()
            } catch (e: SharingApiException) {
                failed(e)
            }
        }
    }

    companion object {
        private const val EXTRA_SERVER = "server"
        private const val EXTRA_REQUEST = "request"
        private const val EXTRA_FRIENDSHIP = "friendship"

        fun incoming(context: Context, server: String, requestId: String): Intent =
            Intent(context, RequestActivity::class.java)
                .putExtra(EXTRA_SERVER, server)
                .putExtra(EXTRA_REQUEST, requestId)

        fun unpinned(context: Context, server: String, friendshipId: String): Intent =
            Intent(context, RequestActivity::class.java)
                .putExtra(EXTRA_SERVER, server)
                .putExtra(EXTRA_FRIENDSHIP, friendshipId)
    }
}
