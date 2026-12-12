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

import android.content.ContentUris
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.appcompat.app.AlertDialog
import kotlinx.coroutines.launch
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.sharing.FriendsException
import org.isoron.uhabits.core.sharing.KeyRenewal
import org.isoron.uhabits.core.sharing.Reader
import org.isoron.uhabits.core.sharing.Share
import org.isoron.uhabits.core.sharing.SharingApiException
import org.isoron.uhabits.sharing.ui.ButtonKind
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity
import org.isoron.uhabits.sharing.ui.Tone
import org.isoron.uhabits.sharing.ui.margins

/**
 * Who can see a shared habit (#34): the friends who have it, removing them and
 * stopping the sharing. Opened with the habit's URI as data.
 */
class HabitAccessActivity : FriendsScreenActivity() {

    private lateinit var habit: Habit
    private var readers: List<Reader>? = null
    private var message: String? = null
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val found = intent.data?.let { component.habitList.getById(ContentUris.parseId(it)) }
        if (found == null) {
            finish()
            return
        }
        habit = found
        useColorsOf(habit)
    }

    override fun onResume() {
        super.onResume()
        if (::habit.isInitialized) load()
    }

    private fun share(): Share? = component.sharingService.sharesOf(habit).firstOrNull()

    private fun load() {
        val current = share()
        if (current == null) {
            finish()
            return
        }
        busy(current.serverUrl) { readers = component.sharingService.readers(current) }
    }

    private fun render() {
        val current = share() ?: return
        val body = mutableListOf<View>()
        val pill = ui.pill(habit.name)
        pill.margins(left = 4, bottom = 12)
        body.add(pill)
        message?.let { body.add(ui.banner(Tone.INFO, null, it)) }
        val known = readers
        when {
            known == null && busy -> body.add(ui.skeleton(2))
            known.isNullOrEmpty() -> body.add(ui.textCard(getString(R.string.share_no_friends)))
            else -> {
                val rows = known.map { reader ->
                    val name = reader.displayName ?: getString(R.string.share_unnamed_friend)
                    ui.row(
                        name,
                        lead = ui.avatar(name, reader.friendshipId ?: reader.readerId),
                        tail = ui.rowButton(getString(R.string.share_remove_friend), ButtonKind.TEXT) {
                            confirmRevoke(current, reader, name)
                        }
                    )
                }
                body.add(ui.card(*rows.toTypedArray()))
            }
        }
        body.add(
            ui.details(
                getString(R.string.friends_details),
                ui.note(getString(R.string.share_server, sharingHost(current.serverUrl)))
            )
        )
        val footer = listOf(
            ui.button(getString(R.string.share_with_someone), ButtonKind.SECONDARY) {
                startActivity(Intent(this, ShareHabitActivity::class.java).setData(intent.data))
            },
            ui.button(getString(R.string.share_stop), ButtonKind.TEXT) { onStopSharing(current) }
        )
        show(body = body, footerViews = footer, title = getString(R.string.share_access_title))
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
        busy(current.serverUrl) {
            val friendshipId = reader.friendshipId
            if (friendshipId != null) {
                component.shareAccess.revokeFriend(current, friendshipId)
            } else {
                component.sharingService.removeReader(current, reader.readerId)
            }
            var text = getString(R.string.share_revoked)
            // Everybody who is left is found on the server after the revocation.
            if (renewKey) text = renewalMessage(component.shareAccess.renewKey(habit, current))
            readers = component.sharingService.readers(share() ?: current)
            message = text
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

    private fun onStopSharing(current: Share) {
        confirmSheet(
            getString(R.string.share_stop),
            getString(R.string.share_stop_message),
            null,
            getString(R.string.share_stop)
        ) {
            component.sharingService.stopSharing(current)
            finish()
        }
    }

    /** Runs [block] with a placeholder; shows errors of [server] instead of crashing. */
    private fun busy(server: String, block: suspend () -> Unit) {
        message = null
        busy = true
        render()
        scope.launch {
            try {
                block()
            } catch (e: SharingApiException) {
                Log.w("HabitAccessActivity", "Sharing request failed", e)
                message = friendsErrorMessage(e.friendsError) ?: sharingErrorMessage(e, server)
            } catch (e: FriendsException) {
                message = friendsErrorMessage(e.error) ?: e.error.code
            } finally {
                busy = false
            }
            render()
        }
    }
}
