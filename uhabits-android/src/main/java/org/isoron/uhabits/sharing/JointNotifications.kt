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
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.sharing.FriendPinStore
import org.isoron.uhabits.core.sharing.JointSettingsChange

/** What happens in joint habits, see `docs/design/friends/JOINT_HABITS.md`. */
object JointNotifications {
    private const val CHANNEL_ID = "JOINT_HABITS"
    private const val SETTINGS_NOTIFICATION_ID = 3_000_003

    /** A member changed the settings of a joint habit: say who; opens the habit's members. */
    fun settingsChanged(context: Context, pins: FriendPinStore, habits: HabitList, change: JointSettingsChange) {
        val habit = habits.getByUUID(change.habitUuid) ?: return
        val name = pins.all().firstOrNull { it.fingerprint == change.by }?.let { context.friendName(it) }
            ?: context.getString(R.string.joint_unknown_person)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.joint_notification_channel),
                NotificationManager.IMPORTANCE_DEFAULT
            )
        )
        val open = PendingIntent.getActivity(
            context,
            0,
            JointHabitActivity.intent(context, habit).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val title = context.getString(R.string.joint_settings_changed_title, name, habit.name)
        val text = context.getString(
            if (change.replacedOwnChange) R.string.joint_settings_replaced_text else R.string.joint_settings_changed_text
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(change.habitUuid, SETTINGS_NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            // Notifications are not allowed; the new settings are shown in the habit.
        }
    }
}
