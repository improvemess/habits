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
package org.isoron.uhabits.healthconnect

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
import org.isoron.uhabits.HabitsApplication
import java.util.concurrent.TimeUnit

/** Schedules writing Health Connect values into linked habits (see #235). */
object HealthConnectSyncWork {
    private const val PERIODIC = "health-connect-sync"
    private const val NOW = "health-connect-sync-now"

    /** Keeps linked habits filled in, every 6 hours. */
    fun schedulePeriodicSync(context: Context) {
        val request = PeriodicWorkRequestBuilder<HealthConnectSyncWorker>(6, TimeUnit.HOURS).build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Runs a sync as soon as possible, e.g. right after a habit is linked. */
    fun syncNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<HealthConnectSyncWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
    }
}

class HealthConnectSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): ListenableWorker.Result = try {
        val component = HabitsApplication.component
        HealthConnectSync(
            component.habitList,
            component.commandRunner,
            AndroidHealthConnectReader(applicationContext)
        ).sync()
        ListenableWorker.Result.success()
    } catch (e: Exception) {
        Log.e("HealthConnectSyncWork", "Health Connect sync failed", e)
        ListenableWorker.Result.retry()
    }
}
