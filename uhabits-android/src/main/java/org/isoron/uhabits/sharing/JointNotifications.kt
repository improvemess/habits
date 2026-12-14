/*
 * Copyright (C) 2016-2026 Álinson Santos Xavier <git@axavier.org>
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

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import me.tatarka.inject.annotations.Inject
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.StreakUnit
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.sharing.FriendPinStore
import org.isoron.uhabits.core.sharing.FriendShare
import org.isoron.uhabits.core.sharing.JointEvent
import org.isoron.uhabits.core.sharing.JointExit
import org.isoron.uhabits.core.sharing.JointGroups
import org.isoron.uhabits.core.sharing.JointRift
import org.isoron.uhabits.core.sharing.JointSettingsChange
import org.isoron.uhabits.core.sharing.friendIn
import org.isoron.uhabits.inject.AppContext
import org.isoron.uhabits.intents.PendingIntentFactory

/** What happens in joint habits, see `docs/design/friends/JOINT_HABITS.md`. */
@Inject
class JointNotifications(
    @AppContext private val context: Context,
    private val preferences: Preferences,
    private val groups: JointGroups,
    private val pins: FriendPinStore,
    private val pendingIntents: PendingIntentFactory
) {
    /** Tells [events] of [habit]; after an [ownEntry] not that it completed the habit or who is missing. */
    fun show(habit: Habit, events: List<JointEvent>, ownEntry: Boolean) {
        val uuid = habit.uuid ?: return
        val name = habit.shownName(preferences.isPrivateMode)
        for (event in events) {
            when (event) {
                is JointEvent.UnitEvent -> {
                    if (ownEntry) continue
                    val done = event is JointEvent.EveryoneDone
                    val enabled = if (done) {
                        preferences.isJointDoneNotificationEnabled
                    } else {
                        preferences.isJointMissingNotificationEnabled
                    }
                    if (!enabled) continue
                    val title = if (done) R.string.joint_done_title else R.string.joint_missing_you_title
                    val text = if (done) R.string.joint_done_text else R.string.joint_missing_you_text
                    context.post(
                        "$uuid:${event.date.daysSince2000}",
                        UNIT_NOTIFICATION_ID,
                        context.getString(title, name),
                        context.getString(text, context.getString(periodOf(event))),
                        pendingIntents.showHabit(habit)
                    )
                }
                is JointEvent.Joined -> member(habit, event.member, R.string.joint_joined_title, R.string.joint_joined_text)
                is JointEvent.Left -> member(habit, event.member, R.string.joint_left_title, R.string.joint_left_text)
                is JointEvent.Dormant -> dormant(habit, event)
            }
        }
    }

    /** Tells that two members are no friends any more, so that somebody has to leave. */
    fun rift(habit: Habit, rift: JointRift) {
        val uuid = habit.uuid ?: return
        val people = groups.people(uuid)
        context.post(
            "$uuid:${rift.first}:${rift.second}",
            RIFT_NOTIFICATION_ID,
            context.getString(R.string.joint_incomplete_title, habit.shownName(preferences.isPrivateMode)),
            context.riftTitle(rift, people),
            context.openMembers(habit)
        )
    }

    private fun dormant(habit: Habit, event: JointEvent.Dormant) {
        val uuid = habit.uuid ?: return
        val people = groups.people(uuid)
        val person = people.firstOrNull { it.member.fingerprint == event.member } ?: return
        val by = people.firstOrNull { it.member.fingerprint == event.by }?.let { context.memberName(it) }
            ?: context.getString(R.string.joint_unknown_person)
        val name = habit.shownName(preferences.isPrivateMode)
        val member = context.memberName(person)
        val title = when {
            person.isMe -> context.getString(
                if (event.dormant) R.string.joint_you_set_dormant else R.string.joint_you_set_back,
                by,
                name
            )
            event.by == event.member -> context.getString(
                if (event.dormant) R.string.joint_is_dormant else R.string.joint_is_back,
                member,
                name
            )
            else -> context.getString(
                if (event.dormant) R.string.joint_set_dormant_title else R.string.joint_set_back_title,
                by,
                member,
                name
            )
        }
        context.post(
            "$uuid:${event.member}",
            MEMBER_NOTIFICATION_ID,
            title,
            context.getString(if (event.dormant) R.string.joint_dormant_note else R.string.joint_back_note),
            context.openMembers(habit)
        )
    }

    /** Tells that a friend invites the user back into a joint habit; opens the habit of the friend, which offers it. */
    fun invitedAgain(share: FriendShare) {
        val metadata = share.metadata ?: return
        val friend = share.friendIn(pins.all())?.let { context.friendName(it) }
            ?: context.getString(R.string.joint_unknown_person)
        context.post(
            "again:${share.id}",
            MEMBER_NOTIFICATION_ID,
            context.getString(R.string.joint_invited_again_title, friend, metadata.name),
            context.getString(R.string.joint_invited_again_text),
            PendingIntent.getActivity(
                context,
                share.id.toInt(),
                FriendHabitActivity.intent(context, share.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        )
    }

    /** Tells that the user has to choose how to go on; opens the habit's members, which ask. */
    fun exit(habit: Habit, exit: JointExit) {
        val uuid = habit.uuid ?: return
        val title = if (exit == JointExit.REMOVED) R.string.joint_removed_title else R.string.joint_alone_title
        context.post(
            uuid,
            EXIT_NOTIFICATION_ID,
            context.getString(title, habit.shownName(preferences.isPrivateMode)),
            context.getString(R.string.joint_exit_text),
            context.openMembers(habit)
        )
    }

    /** Takes back [exit], once the user chose. */
    fun cancelExit(habit: Habit) {
        val uuid = habit.uuid ?: return
        NotificationManagerCompat.from(context).cancel(uuid, EXIT_NOTIFICATION_ID)
    }

    private fun member(habit: Habit, fingerprint: String, title: Int, text: Int) {
        val uuid = habit.uuid ?: return
        val person = groups.people(uuid).firstOrNull { it.member.fingerprint == fingerprint } ?: return
        context.post(
            "$uuid:$fingerprint",
            MEMBER_NOTIFICATION_ID,
            context.getString(title, context.memberName(person), habit.shownName(preferences.isPrivateMode)),
            context.getString(text),
            context.openMembers(habit)
        )
    }

    private fun periodOf(event: JointEvent.UnitEvent): Int = when (event.unit) {
        StreakUnit.DAYS -> if (event.past) R.string.joint_yesterday else R.string.joint_today
        StreakUnit.WEEKS -> if (event.past) R.string.joint_last_week else R.string.joint_this_week
        StreakUnit.MONTHS -> if (event.past) R.string.joint_last_month else R.string.joint_this_month
        StreakUnit.YEARS -> if (event.past) R.string.joint_last_year else R.string.joint_this_year
    }

    companion object {
        private const val CHANNEL_ID = "JOINT_HABITS"
        private const val SETTINGS_NOTIFICATION_ID = 3_000_003
        private const val UNIT_NOTIFICATION_ID = 3_000_004
        private const val MEMBER_NOTIFICATION_ID = 3_000_005
        private const val EXIT_NOTIFICATION_ID = 3_000_006
        private const val RIFT_NOTIFICATION_ID = 3_000_007

        /** A member changed the settings of a joint habit: say who; opens the habit's members. */
        fun settingsChanged(context: Context, pins: FriendPinStore, habits: HabitList, change: JointSettingsChange) {
            val habit = habits.getByUUID(change.habitUuid) ?: return
            val name = pins.all().firstOrNull { it.fingerprint == change.by }?.let { context.friendName(it) }
                ?: context.getString(R.string.joint_unknown_person)
            context.post(
                change.habitUuid,
                SETTINGS_NOTIFICATION_ID,
                context.getString(R.string.joint_settings_changed_title, name, habit.name),
                context.getString(
                    if (change.replacedOwnChange) {
                        R.string.joint_settings_replaced_text
                    } else {
                        R.string.joint_settings_changed_text
                    }
                ),
                context.openMembers(habit)
            )
        }

        private fun Context.openMembers(habit: Habit): PendingIntent = PendingIntent.getActivity(
            this,
            0,
            JointHabitActivity.intent(this, habit).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        private fun Context.post(tag: String, id: Int, title: String, text: String, open: PendingIntent) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.joint_notification_channel),
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
            val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            try {
                NotificationManagerCompat.from(this).notify(tag, id, notification)
            } catch (e: SecurityException) {
                // Notifications are not allowed; the habit shows it.
            }
        }
    }
}
