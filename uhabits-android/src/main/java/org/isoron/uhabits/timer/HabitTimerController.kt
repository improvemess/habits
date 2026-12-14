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

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.isoron.platform.gui.toInt
import org.isoron.platform.time.computeToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.models.HabitTimer
import org.isoron.uhabits.core.ui.views.DarkTheme
import org.isoron.uhabits.core.ui.views.LightTheme
import org.isoron.uhabits.core.ui.views.PureBlackTheme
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

    /** Starts a stopwatch, or a countdown of [durationMillis] (see #416) that rings when it is over. */
    fun start(habitId: Long, durationMillis: Long = 0) {
        val habit = habitList.getById(habitId) ?: return
        if (!habit.supportsTimer) return
        val timer = HabitTimer(habitId, System.currentTimeMillis(), computeToday(prefs.midnightDelayHours, 0), durationMillis)
        prefs.startTimer(timer)
        showNotification(habit.shownName(prefs.isPrivateMode), timer)
        if (timer.isCountdown) scheduleAlarm(timer)
    }

    /** Stops the timer and adds the elapsed time to the day it was started on. */
    fun stop(habitId: Long) {
        val timer = prefs.stopTimer(habitId) ?: return
        NotificationManagerCompat.from(context).cancel(notificationId(habitId))
        cancelAlarm(habitId)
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

    /** Pauses a running countdown; its alarm is cancelled until it continues (see #490). */
    fun pause(habitId: Long) {
        val timer = runningTimer(habitId) ?: return
        if (!timer.isCountdown || timer.isPaused) return
        update(timer.paused(System.currentTimeMillis()))
        cancelAlarm(habitId)
    }

    fun resume(habitId: Long) {
        val timer = runningTimer(habitId) ?: return
        if (!timer.isCountdown || !timer.isPaused) return
        val resumed = timer.resumed(System.currentTimeMillis())
        update(resumed)
        scheduleAlarm(resumed)
    }

    /** Adds a minute to the countdown, like the +1 min of the Android Clock timer. */
    fun addMinute(habitId: Long) {
        val timer = runningTimer(habitId) ?: return
        if (!timer.isCountdown) return
        val extended = timer.extended(60_000)
        update(extended)
        if (!extended.isPaused) scheduleAlarm(extended)
    }

    /**
     * Resets the countdown to its full length, paused: what has elapsed is recorded like when
     * stopping, and the countdown starts over.
     */
    fun reset(habitId: Long) {
        val timer = runningTimer(habitId) ?: return
        if (!timer.isCountdown) return
        stop(habitId)
        val now = System.currentTimeMillis()
        val fresh = HabitTimer(habitId, now, timer.date, timer.durationMillis, now)
        prefs.startTimer(fresh)
        showNotification(habitList.getById(habitId)?.shownName(prefs.isPrivateMode) ?: return, fresh)
    }

    private fun update(timer: HabitTimer) {
        prefs.updateTimer(timer)
        val habit = habitList.getById(timer.habitId) ?: return
        showNotification(habit.shownName(prefs.isPrivateMode), timer)
    }

    /** Stops the ringing alarm of a finished countdown. */
    fun dismissAlarm(habitId: Long) {
        NotificationManagerCompat.from(context).cancel(notificationId(habitId))
    }

    private fun controlIntent(habitId: Long, action: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        (habitId % Int.MAX_VALUE).toInt(),
        Intent(context, TimerReceiver::class.java).apply {
            this.action = action
            data = Uri.parse("timer://$action/$habitId")
            putExtra(TimerReceiver.EXTRA_HABIT, habitId)
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun showNotification(habitName: String, timer: HabitTimer) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.timer_channel), NotificationManager.IMPORTANCE_LOW)
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(habitName)
            .setContentIntent(component.pendingIntentFactory.showHabit(habitList.getById(timer.habitId)!!))
            .setColor(habitColor(context, timer.habitId))
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (timer.isPaused) {
            // A paused countdown shows its remaining time as text, the chronometer would keep running
            builder.setContentText(
                context.getString(R.string.timer_paused) + " · " + HabitTimer.formatElapsed(timer.remainingMillis(System.currentTimeMillis()))
            ).setShowWhen(false)
        } else {
            builder.setContentText(context.getString(R.string.timer_running))
                .setUsesChronometer(true)
                .setChronometerCountDown(timer.isCountdown)
                .setWhen(if (timer.isCountdown) timer.endMillis else timer.startMillis)
        }
        if (timer.isCountdown) {
            builder.addAction(
                0,
                context.getString(if (timer.isPaused) R.string.timer_resume else R.string.timer_pause),
                controlIntent(timer.habitId, if (timer.isPaused) TimerReceiver.ACTION_RESUME else TimerReceiver.ACTION_PAUSE)
            ).addAction(0, context.getString(R.string.timer_plus_minute), controlIntent(timer.habitId, TimerReceiver.ACTION_PLUS_MINUTE))
        }
        val notification = builder
            .addAction(R.drawable.ic_action_cancel, context.getString(R.string.timer_stop), controlIntent(timer.habitId, TimerReceiver.ACTION_STOP))
            .build()
        try {
            NotificationManagerCompat.from(context).notify(notificationId(timer.habitId), notification)
        } catch (e: SecurityException) {
            // Notifications are not allowed; the timer still runs and is shown in the app
        }
    }

    private fun alarmIntent(habitId: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        (habitId % Int.MAX_VALUE).toInt(),
        Intent(context, TimerReceiver::class.java).apply {
            action = TimerReceiver.ACTION_FINISHED
            data = Uri.parse("timer://finished/$habitId")
            putExtra(TimerReceiver.EXTRA_HABIT, habitId)
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /**
     * Rings when the countdown is over, also when the app is closed. An exact alarm is used when the
     * system allows it (the manifest already declares the permission for reminders); otherwise the
     * alarm may be a little late.
     */
    private fun scheduleAlarm(timer: HabitTimer) {
        val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = alarmIntent(timer.habitId)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        if (exact) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timer.endMillis, intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, timer.endMillis, intent)
        }
    }

    private fun cancelAlarm(habitId: Long) {
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(alarmIntent(habitId))
    }

    /** Sets the alarms of running countdowns again, e.g. after the app was updated or restarted. */
    fun rescheduleAlarms() {
        val now = System.currentTimeMillis()
        for (timer in prefs.getRunningTimers()) {
            if (!timer.isCountdown || timer.isPaused) continue
            if (timer.endMillis <= now) finish(timer.habitId) else scheduleAlarm(timer)
        }
    }

    /**
     * The countdown is over: stops the timer, which records the full duration, and signals it with
     * sound and vibration in a notification. Does nothing if the timer was stopped before.
     */
    fun finish(habitId: Long) {
        val timer = runningTimer(habitId) ?: return
        if (!timer.isCountdown) return
        // A stale alarm of a countdown that was paused or extended since must not ring
        if (timer.isPaused || timer.remainingMillis(System.currentTimeMillis()) > 2000) return
        stop(habitId)
        val habit = habitList.getById(habitId) ?: return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // Rings like a timer alarm: the alarm sound, repeated until the notification is dismissed (see #490)
        manager.createNotificationChannel(
            NotificationChannel(ALARM_CHANNEL_ID, context.getString(R.string.timer_alarm_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 800, 500, 800)
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: Settings.System.DEFAULT_NOTIFICATION_URI,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
            }
        )
        val notification = NotificationCompat.Builder(context, ALARM_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(habit.shownName(prefs.isPrivateMode))
            .setContentText(context.getString(R.string.timer_finished))
            .setContentIntent(component.pendingIntentFactory.showHabit(habit))
            .setColor(habitColor(context, habitId))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.timer_dismiss), controlIntent(habitId, TimerReceiver.ACTION_DISMISS))
            .build()
        // Keeps ringing until the notification is dismissed or opened
        notification.flags = notification.flags or Notification.FLAG_INSISTENT
        try {
            NotificationManagerCompat.from(context).notify(notificationId(habitId), notification)
        } catch (e: SecurityException) {
            // Notifications are not allowed; the countdown was still recorded
        }
    }

    private fun notificationId(habitId: Long) = NOTIFICATION_ID_BASE + (habitId % 1_000_000).toInt()

    companion object {
        /** The color of the habit in the current theme, for everything the timer shows (see #492). */
        fun habitColor(context: Context, habitId: Long): Int {
            val component = (context.applicationContext as HabitsApplication).component
            val habit = component.habitList.getById(habitId) ?: return Color.GRAY
            val prefs = component.preferences
            val theme = when {
                !AndroidThemeSwitcher(context, prefs).isNightMode -> LightTheme()
                prefs.isPureBlackEnabled -> PureBlackTheme()
                else -> DarkTheme()
            }
            return theme.color(habit.color).toInt()
        }

        private const val CHANNEL_ID = "TIMERS"
        private const val ALARM_CHANNEL_ID = "TIMER_ALARM_RINGING"
        private const val NOTIFICATION_ID_BASE = 2_000_000
    }
}
