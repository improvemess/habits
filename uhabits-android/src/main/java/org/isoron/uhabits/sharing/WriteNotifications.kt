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

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.sharing.FriendPinStore
import org.isoron.uhabits.core.sharing.InboundWrite
import org.isoron.uhabits.inject.HabitsApplicationComponent
import org.isoron.uhabits.intents.PendingIntentFactory

/**
 * "Changes by friends" (#373): one notification per applied entry with "Undo",
 * grouped per friend.
 */
object WriteNotifications {
    private const val CHANNEL_ID = "FRIEND_WRITES"
    private const val ENTRY_ID = 3_000_003
    private const val GROUP_ID = 3_000_004
    private const val GROUP_PREFIX = "writes:"

    /** Announces [write], unless the user turned this off for the friend. */
    fun applied(
        context: Context,
        pins: FriendPinStore,
        habitList: HabitList,
        intents: PendingIntentFactory,
        write: InboundWrite
    ) {
        val pin = pins.all().firstOrNull { it.friendshipId == write.friendshipId } ?: return
        if (!pin.notifyEntries) return
        val habit = habitList.getByUUID(write.habitUuid) ?: return
        val name = context.friendName(pin)
        val undo = PendingIntent.getBroadcast(
            context,
            0,
            WriteUndoReceiver.intent(context, write.requestId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val group = group(write.friendshipId)
        val entry = builder(context, group, context.recordedSentence(name, habit, write))
            .setContentIntent(intents.showHabit(habit))
            .addAction(R.drawable.ic_notification, context.getString(R.string.undo), undo)
            .build()
        val summary = builder(context, group, context.getString(R.string.write_notification_group, name))
            .setGroupSummary(true)
            // Only the entries ring, not their summary.
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .build()
        notify(context, write.requestId, ENTRY_ID, entry)
        notify(context, write.friendshipId, GROUP_ID, summary)
    }

    /** Replaces the notification of a request with what became of its "Undo". */
    fun undone(context: Context, component: HabitsApplicationComponent, requestId: String, failed: Boolean) {
        val write = component.inboundWriteStore.find(requestId) ?: return cancel(context, requestId)
        val name = component.friendPinStore.all().firstOrNull { it.friendshipId == write.friendshipId }
            ?.let { context.friendName(it) }
            ?: context.getString(R.string.recorded_a_friend)
        val (title, text) = when {
            write.status == InboundWrite.Status.UNDONE -> context.getString(R.string.write_undone) to
                if (write.ackedAt == null) context.getString(R.string.write_undone_later, name) else null
            failed -> context.getString(R.string.write_not_undone) to context.getString(R.string.write_try_again)
            else -> context.getString(R.string.write_nothing_to_undo) to context.getString(R.string.write_changed_since)
        }
        val builder = builder(context, group(write.friendshipId), title)
            .setStyle(null)
            .setContentText(text)
            .setOnlyAlertOnce(true)
        component.habitList.getByUUID(write.habitUuid)?.let {
            builder.setContentIntent(component.pendingIntentFactory.showHabit(it))
        }
        notify(context, requestId, ENTRY_ID, builder.build())
    }

    /** Removes the notification of a request, and the summary of its friend with the last one. */
    fun cancel(context: Context, requestId: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val active = manager.activeNotifications
        val group = active.firstOrNull { it.id == ENTRY_ID && it.tag == requestId }?.notification?.group
        manager.cancel(requestId, ENTRY_ID)
        if (group == null) return
        val others = active.any { it.id == ENTRY_ID && it.tag != requestId && it.notification.group == group }
        if (!others) manager.cancel(group.removePrefix(GROUP_PREFIX), GROUP_ID)
    }

    private fun group(friendshipId: String) = "$GROUP_PREFIX$friendshipId"

    private fun builder(context: Context, group: String, title: String): NotificationCompat.Builder {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.write_channel),
                NotificationManager.IMPORTANCE_DEFAULT
            )
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            // The title is cut off after one line; the whole sentence shows when expanded.
            .setStyle(NotificationCompat.BigTextStyle().bigText(title))
            .setGroup(group)
            .setAutoCancel(true)
    }

    private fun notify(context: Context, tag: String, id: Int, notification: Notification) {
        try {
            NotificationManagerCompat.from(context).notify(tag, id, notification)
        } catch (e: SecurityException) {
            // Notifications are not allowed; the habit screen still shows the entry.
        }
    }

    internal fun undoUri(requestId: String): Uri = Uri.fromParts("write", requestId, null)

    internal fun requestIdOf(intent: Intent): String? = intent.data?.schemeSpecificPart
}
