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

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.isoron.uhabits.R
import org.isoron.uhabits.core.sharing.FriendPin

/** Tells the user that friends shared habits with them and wait for a confirmation (#327). */
object FriendsNotifications {
    private const val CHANNEL_ID = "FRIEND_SHARES"
    private const val NOTIFICATION_ID = 3_000_001
    private const val REQUEST_CHANNEL_ID = "FRIEND_REQUESTS"
    private const val REQUEST_NOTIFICATION_ID = 3_000_002

    fun newShares(context: Context, count: Int) {
        if (count <= 0) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.inbox_notification_channel),
                NotificationManager.IMPORTANCE_DEFAULT
            )
        )
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, FriendsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.inbox_notification_title))
            .setContentText(context.resources.getQuantityString(R.plurals.inbox_notification_text, count, count))
            .setContentIntent(open)
            .setAutoCancel(true)
            // The same notification stays until it is handled; a new check does not ring again.
            .setOnlyAlertOnce(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            // Notifications are not allowed; the shares are still shown on the friends screen.
        }
    }

    /** "Anna wants to be your friend"; opens the request. */
    fun newRequest(context: Context, server: String, requestId: String, name: String) = person(
        context,
        requestId,
        context.getString(R.string.friends_notification_request, name),
        context.getString(R.string.friends_notification_request_text),
        RequestActivity.incoming(context, server, requestId)
    )

    /** "Anna accepted"; opens the comparison. */
    fun accepted(context: Context, pin: FriendPin) = person(
        context,
        pin.fingerprint,
        context.getString(R.string.friends_notification_accepted, context.friendName(pin)),
        context.getString(R.string.friends_notification_accepted_text),
        CompareActivity.intent(context, pin.serverUrl, pin.personId)
    )

    /** Removes the notification of a request ([tag] is its id) or an accepted one (the fingerprint). */
    fun cancel(context: Context, tag: String) {
        NotificationManagerCompat.from(context).cancel(tag, REQUEST_NOTIFICATION_ID)
    }

    private fun person(context: Context, tag: String, title: String, text: String, open: Intent) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                REQUEST_CHANNEL_ID,
                context.getString(R.string.friends_notification_channel),
                NotificationManager.IMPORTANCE_DEFAULT
            )
        )
        // The data makes the intents of two people differ, so that each notification keeps its own.
        open.data = Uri.fromParts("friend", tag, null)
        val pending = PendingIntent.getActivity(
            context,
            0,
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, REQUEST_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(tag, REQUEST_NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            // Notifications are not allowed; the request is still shown on the friends screen.
        }
    }
}
