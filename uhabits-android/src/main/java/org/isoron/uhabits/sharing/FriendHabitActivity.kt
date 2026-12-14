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
import android.util.Log
import android.view.View
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.shortRes
import org.isoron.uhabits.core.models.DueDays
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.ScheduleDescription
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.FriendShare
import org.isoron.uhabits.core.sharing.friendIn
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsPresenter
import org.isoron.uhabits.sharing.ui.ButtonKind
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity
import org.isoron.uhabits.sharing.ui.Tone
import org.isoron.uhabits.sharing.ui.margins
import org.isoron.uhabits.utils.toFormattedString
import org.isoron.uhabits.utils.toText

/**
 * One habit of a friend: whose it is, "Stop following" and, if the friend
 * allows it, recording entries.
 */
class FriendHabitActivity : FriendsScreenActivity() {

    private var shareId = 0L
    private lateinit var rows: FriendHabitRows
    private lateinit var recording: FriendRecording

    /** What the screen shows of what a sync can change. */
    private var shown: Any? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shareId = intent.getLongExtra(EXTRA_SHARE, 0)
        rows = FriendHabitRows(this, component.preferences)
        recording = FriendRecording(this, component, shareId, savedInstanceState, ::render) {
            render()
            refresh()
        }
    }

    override fun onResume() {
        super.onResume()
        render()
        refresh()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        recording.save(outState)
    }

    private fun friendShare(): FriendShare? =
        component.friendsService.friendShares().firstOrNull { it.id == shareId }

    private fun snapshot(share: FriendShare) =
        listOf(share.status, share.revision, share.canWrite, recording.writes(share))

    /** Fetches the habit, sends waiting entries and reads the answers. */
    private fun refresh() {
        scope.launch {
            try {
                friendShare()
                    ?.takeIf { it.status != FriendShare.Status.REMOVED && it.status != FriendShare.Status.STALE }
                    ?.let { component.friendsService.refresh(it) }
                component.writeSender.sync()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("FriendHabitActivity", "Refreshing failed", e)
            }
            // Only rebuild on a change, to not disturb typing.
            if (friendShare()?.let { snapshot(it) } != shown) render()
        }
    }

    private fun render() {
        val share = friendShare()
        val habit = share?.let { component.friendsService.habitOf(it) }
        if (share == null || habit == null) {
            finish()
            return
        }
        val body = mutableListOf<View>()
        val pins = component.friendConnections.pins()
        val friend = share.friendIn(pins)
        val owner = when {
            friend != null -> getString(R.string.friends_from_friend, friendName(friend))
            share.friendshipId == null -> getString(R.string.friends_from_invite_link, sharingHost(share.serverUrl))
            else -> getString(R.string.friends_unknown_friend, sharingHost(share.serverUrl))
        }
        val meta = share.metadata!!
        // Sending needs the pinned keys of the friend.
        val canRecord = share.canWrite && share.status == FriendShare.Status.ACTIVE &&
            friend?.state == FriendPin.State.PINNED
        val pill = ui.pill(getString(if (canRecord) R.string.write_you_can_record else R.string.friends_read_only, owner))
        pill.margins(left = 4, bottom = 12)
        body.add(pill)
        rows.status(share, loaded = true)?.let { body.add(ui.banner(Tone.WARN, null, it)) }
        val card = ui.column(rows.days(), rows.row(share, habit))
        card.setPadding(0, 0, 0, ui.dp(4))
        body.add(ui.card(card))
        friend?.let {
            body.addAll(recording.history(share, meta, friendName(it)))
            if (canRecord) body.addAll(recording.controls(share, meta, friendName(it)))
        }

        val state = ListHabitsPresenter.cardState(habit, -share.id, 1, cheatDayHistory = component.preferences.cheatDayHistory)
        val last = component.friendStore.entries(share.id)
            .filterValues { it != Entry.NO && it != Entry.UNKNOWN }
            .keys.maxOrNull()
        val facts = mutableListOf<View>()
        if (state.hasStreak) {
            facts.add(ui.row("${state.streak} ${getString(state.streakUnit.shortRes)}", label = getString(R.string.friends_streak)))
        }
        facts.add(
            ui.row(
                ScheduleDescription.of(habit).toText(
                    resources,
                    habit.dueDays.current?.let { DueDays.toWeekdayList(it).toFormattedString(this) }
                ),
                label = getString(R.string.frequency)
            )
        )
        last?.let { facts.add(ui.row(friendDay(it), label = getString(R.string.friends_last_entry))) }
        body.add(ui.card(*facts.toTypedArray()))

        val gone = share.status == FriendShare.Status.ENDED || share.status == FriendShare.Status.REMOVED
        val leave = ui.button(
            getString(if (gone) R.string.friends_delete_from_phone else R.string.friends_leave),
            ButtonKind.TEXT
        ) { confirmLeave(share, habit.name) }
        val footer = mutableListOf<View>()
        // Invited, but so far only following: the choice stays open.
        if (friend != null && component.jointGroups.invitationIn(meta) != null) {
            footer.add(
                ui.button(getString(R.string.joint_do_together)) { joinJointHabit(share) { render() } }
            )
        }
        footer.add(leave)
        show(body = body, footerViews = footer, title = habit.name)
        shown = snapshot(share)
    }

    private fun confirmLeave(share: FriendShare, name: String) {
        confirmSheet(
            getString(R.string.friends_leave_title, name),
            getString(R.string.friends_leave_message),
            null,
            getString(R.string.friends_leave)
        ) {
            scope.launch {
                component.friendsService.leave(share)
                finish()
            }
        }
    }

    companion object {
        private const val EXTRA_SHARE = "share"

        fun intent(context: Context, shareId: Long): Intent =
            Intent(context, FriendHabitActivity::class.java).putExtra(EXTRA_SHARE, shareId)
    }
}
