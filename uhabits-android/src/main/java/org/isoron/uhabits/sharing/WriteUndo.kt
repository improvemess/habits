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

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import org.isoron.uhabits.HabitsApplication

/** "Undo" in the notification about an entry of a friend (#373). */
class WriteUndoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val requestId = WriteNotifications.requestIdOf(intent) ?: return
        // As work, because the answer to the friend may take longer than a receiver is allowed to run.
        val request = OneTimeWorkRequestBuilder<WriteUndoWorker>()
            .setInputData(workDataOf(WriteUndoWorker.KEY_REQUEST to requestId))
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork("write-undo-$requestId", ExistingWorkPolicy.KEEP, request)
    }

    companion object {
        /** The data makes the intents of two requests differ. */
        fun intent(context: Context, requestId: String): Intent =
            Intent(context, WriteUndoReceiver::class.java).setData(WriteNotifications.undoUri(requestId))
    }
}

/** Takes the entry back right away, without waiting for a connection. */
class WriteUndoWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val requestId = inputData.getString(KEY_REQUEST) ?: return Result.failure()
        val component = HabitsApplication.component
        var failed = false
        try {
            component.writeInbox.undo(requestId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("WriteUndoWorker", "Undo failed", e)
            failed = true
        }
        WriteNotifications.undone(applicationContext, component, requestId, failed)
        return Result.success()
    }

    companion object {
        const val KEY_REQUEST = "request"
    }
}
