/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify it under the terms
 * of the GNU General Public License as published by the Free Software Foundation, either version
 * 3 of the License, or (at your option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See
 * the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If
 * not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.autopause

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.core.models.AutoPauseChecker
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Schedules the daily location check of the automatic pause (see #230): once a day at about
 * [CHECK_HOUR], never in the background otherwise, and only while a habit has the setting on.
 */
object AutoPauseWork {
    private const val PERIODIC = "auto-pause-check"
    private const val NOW = "auto-pause-check-now"

    /** Hour of the day at which the location is looked at. */
    const val CHECK_HOUR = 7

    fun schedulePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<AutoPauseWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(millisUntilNextCheck(System.currentTimeMillis()), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
    }

    /** Checks as soon as possible, e.g. right after the setting was turned on. */
    fun checkNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<AutoPauseWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
    }

    /** Starts or stops the daily check, depending on whether any habit uses it. */
    fun update(context: Context, anyActive: Boolean) {
        if (anyActive) schedulePeriodic(context) else cancel(context)
    }

    fun millisUntilNextCheck(nowMillis: Long): Long {
        val next = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, CHECK_HOUR)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMillis) add(Calendar.DAY_OF_YEAR, 1)
        }
        return next.timeInMillis - nowMillis
    }
}

class AutoPauseWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): ListenableWorker.Result = try {
        val component = HabitsApplication.component
        val habits = component.habitList.toList().filter { it.autoPause.isActive }
        if (habits.isEmpty()) {
            AutoPauseWork.cancel(applicationContext)
        } else {
            val locator = DeviceLocator(applicationContext)
            val location = withContext(Dispatchers.IO) {
                locator.locate(
                    needPoint = habits.any { it.autoPause.home != null },
                    needCountry = habits.any { it.autoPause.countries.isNotEmpty() }
                )
            }
            val changed = AutoPauseChecker.apply(habits, getToday(), location)
            changed.forEach { it.recompute() }
            if (changed.isNotEmpty()) {
                component.habitList.resort()
                component.widgetUpdater.updateWidgets()
            }
        }
        ListenableWorker.Result.success()
    } catch (e: Exception) {
        Log.e("AutoPauseWork", "Automatic pause check failed", e)
        ListenableWorker.Result.retry()
    }
}
