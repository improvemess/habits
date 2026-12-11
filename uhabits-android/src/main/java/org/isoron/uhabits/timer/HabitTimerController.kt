/*
 * Copyright (C) 2016-2021 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.timer

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.isoron.platform.time.computeToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.models.HabitTimer
import org.isoron.uhabits.receivers.TimerReceiver

/**
 * Starts and stops the timers of duration habits (see #24). A running timer is only a start time
 * in the preferences, with an ongoing notification that shows it and offers "Stop".
 */
class HabitTimerController(context: Context) {
    private val context = context.applicationContext
    private val component = (this.context as HabitsApplication).component
    private val prefs = component.preferences
    private val habitList = component.habitList

    fun runningTimer(habitId: Long): HabitTimer? = prefs.getRunningTimer(habitId)

    fun start(habitId: Long) {
        val habit = habitList.getById(habitId) ?: return
        if (!habit.supportsTimer) return
        val timer = HabitTimer(habitId, System.currentTimeMillis(), computeToday(prefs.midnightDelayHours, 0))
        prefs.startTimer(timer)
        showNotification(habit.name, timer)
    }

    /** Stops the timer and adds the elapsed time to the day it was started on. */
    fun stop(habitId: Long) {
        val timer = prefs.stopTimer(habitId) ?: return
        NotificationManagerCompat.from(context).cancel(notificationId(habitId))
        val habit = habitList.getById(habitId) ?: return
        val added = timer.elapsedValue(System.currentTimeMillis())
        if (added <= 0) return
        val existing = habit.originalEntries.get(timer.date)
        // Values of 0 and below mean "nothing logged yet"; only a real amount is added to
        val base = if (existing.value > 0) existing.value else 0
        component.commandRunner.run(
            CreateRepetitionCommand(habitList, habit, timer.date, base + added, existing.notes)
        )
    }

    private fun showNotification(habitName: String, timer: HabitTimer) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.timer_channel), NotificationManager.IMPORTANCE_LOW)
        )
        val stop = PendingIntent.getBroadcast(
            context,
            (timer.habitId % Int.MAX_VALUE).toInt(),
            Intent(context, TimerReceiver::class.java).apply {
                action = TimerReceiver.ACTION_STOP
                data = Uri.parse("timer://${timer.habitId}")
                putExtra(TimerReceiver.EXTRA_HABIT, timer.habitId)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(habitName)
            .setContentText(context.getString(R.string.timer_running))
            .setContentIntent(component.pendingIntentFactory.showHabit(habitList.getById(timer.habitId)!!))
            .setUsesChronometer(true)
            .setWhen(timer.startMillis)
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(R.drawable.ic_action_cancel, context.getString(R.string.timer_stop), stop)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(notificationId(timer.habitId), notification)
        } catch (e: SecurityException) {
            // Notifications are not allowed; the timer still runs and is shown in the app
        }
    }

    private fun notificationId(habitId: Long) = NOTIFICATION_ID_BASE + (habitId % 1_000_000).toInt()

    companion object {
        private const val CHANNEL_ID = "TIMERS"
        private const val NOTIFICATION_ID_BASE = 2_000_000
    }
}
