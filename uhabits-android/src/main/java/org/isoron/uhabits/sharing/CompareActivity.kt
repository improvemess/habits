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
import kotlinx.coroutines.launch
import org.isoron.uhabits.R
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.SharingApiException
import org.isoron.uhabits.sharing.ui.ButtonKind
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity
import org.isoron.uhabits.sharing.ui.Navigation
import org.isoron.uhabits.sharing.ui.margins

/** Compares the safety numbers of both phones, to be sure that the friend is who they seem to be. */
class CompareActivity : FriendsScreenActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val server = intent.getStringExtra(EXTRA_SERVER)
        val personId = intent.getStringExtra(EXTRA_PERSON)
        val friends = component.friendConnections
        val pin = friends.pins().firstOrNull { it.serverUrl == server && it.personId == personId }
        if (pin == null) {
            finish()
            return
        }
        val name = friendName(pin)
        val numbers = ui.card(
            ui.column(
                safetyNumber(ui, R.string.fc_their_fingerprint, pin.fingerprint),
                safetyNumber(ui, R.string.fc_your_fingerprint, friends.ownFingerprint())
            ).apply { setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(4)) }
        )
        val match = ui.button(getString(R.string.friends_they_match)) {
            friends.setVerified(pin, true)
            finish()
        }
        val differ = ui.button(getString(R.string.friends_they_differ), ButtonKind.DESTRUCTIVE) {
            friends.setVerified(pin, false)
            confirmSheet(
                getString(R.string.fc_remove_title, name),
                getString(R.string.friends_mismatch),
                null,
                getString(R.string.fc_remove)
            ) { remove(pin) }
        }
        val later = ui.button(getString(R.string.inbox_later), ButtonKind.TEXT) { finish() }
        val question = ui.paragraph(getString(R.string.friends_compare_question, name))
        question.margins(left = 4, right = 4)
        show(
            body = listOf(question, numbers),
            footerViews = listOf(match, differ, later),
            title = getString(R.string.friends_compare_numbers),
            navigation = Navigation.CLOSE
        )
    }

    private fun remove(pin: FriendPin) {
        scope.launch {
            try {
                component.friendConnections.remove(pin)
                finish()
            } catch (e: SharingApiException) {
                sheet(getString(R.string.friends_error_title), ui.paragraph(friendScreenError(e, pin.serverUrl)))
            }
        }
    }

    companion object {
        private const val EXTRA_SERVER = "server"
        private const val EXTRA_PERSON = "person"

        fun intent(context: Context, server: String, personId: String): Intent =
            Intent(context, CompareActivity::class.java)
                .putExtra(EXTRA_SERVER, server)
                .putExtra(EXTRA_PERSON, personId)
    }
}
