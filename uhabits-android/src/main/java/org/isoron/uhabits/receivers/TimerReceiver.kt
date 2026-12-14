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
package org.isoron.uhabits.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import org.isoron.uhabits.timer.HabitTimerController

/** Stops a habit timer from its notification (see #24). Not exported: only the app sends this. */
class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val habitId = intent.getLongExtra(EXTRA_HABIT, -1)
        if (habitId < 0) return
        try {
            val controller = HabitTimerController(context)
            when (intent.action) {
                ACTION_FINISHED -> controller.finish(habitId)
                ACTION_STOP -> controller.stop(habitId)
                ACTION_PAUSE -> controller.pause(habitId)
                ACTION_RESUME -> controller.resume(habitId)
                ACTION_PLUS_MINUTE -> controller.addMinute(habitId)
                ACTION_DISMISS -> controller.dismissAlarm(habitId)
            }
        } catch (e: RuntimeException) {
            Log.e("TimerReceiver", "could not stop timer", e)
        }
    }

    companion object {
        const val ACTION_STOP = "org.isoron.uhabits.ACTION_STOP_TIMER"
        const val ACTION_FINISHED = "org.isoron.uhabits.ACTION_TIMER_FINISHED"
        const val ACTION_PAUSE = "org.isoron.uhabits.ACTION_PAUSE_TIMER"
        const val ACTION_RESUME = "org.isoron.uhabits.ACTION_RESUME_TIMER"
        const val ACTION_PLUS_MINUTE = "org.isoron.uhabits.ACTION_TIMER_PLUS_MINUTE"
        const val ACTION_DISMISS = "org.isoron.uhabits.ACTION_TIMER_DISMISS"
        const val EXTRA_HABIT = "org.isoron.uhabits.EXTRA_HABIT"
    }
}
