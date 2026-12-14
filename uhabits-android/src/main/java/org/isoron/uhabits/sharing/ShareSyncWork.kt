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

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import org.isoron.uhabits.BuildConfig
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.core.sharing.FriendsService
import org.isoron.uhabits.core.sharing.ShareSyncer
import org.isoron.uhabits.core.sharing.SharingServers
import org.isoron.uhabits.core.sharing.WriteSender
import java.util.concurrent.TimeUnit

/** Schedules sending the sharing outbox and the weekly heartbeat. */
object ShareSyncWork {
    private const val SYNC = "share-sync"
    private const val HEARTBEAT = "share-heartbeat"

    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Sends the outbox as soon as there is a connection; retries with backoff. */
    fun scheduleSync(context: Context) {
        val request = OneTimeWorkRequestBuilder<ShareSyncWorker>()
            .setConstraints(online)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        // Append, so that a change made while a sync is running is sent afterwards.
        WorkManager.getInstance(context).enqueueUniqueWork(SYNC, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    /** Keeps the owner's shares from becoming inactive on the server (see uhabits-server#3). */
    fun scheduleHeartbeat(context: Context) {
        val request = PeriodicWorkRequestBuilder<ShareHeartbeatWorker>(7, TimeUnit.DAYS)
            .setConstraints(online)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(HEARTBEAT, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}

/** Keeps friends' habits up to date and fetches new grants: every 6 hours, and once right away. */
fun ShareSyncWork.scheduleFriendsSync(context: Context) {
    schedulePeriodicFriendsSync(context)
    WorkManager.getInstance(context).enqueueUniqueWork(
        "friends-sync-now",
        ExistingWorkPolicy.REPLACE,
        OneTimeWorkRequestBuilder<FriendsSyncWorker>().setConstraints(onlineConstraints()).build()
    )
}

/** Only the periodic part of [scheduleFriendsSync]; does nothing if it is scheduled already. */
fun ShareSyncWork.schedulePeriodicFriendsSync(context: Context) {
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        "friends-sync",
        ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<FriendsSyncWorker>(6, TimeUnit.HOURS).setConstraints(onlineConstraints()).build()
    )
}

/**
 * While an answer is expected (an open code, a sent friend request or a pending
 * write request), looks every 15 minutes; the worker stops this itself once there is nothing to wait for.
 */
fun ShareSyncWork.scheduleFriendsWaiting(context: Context) {
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        FRIENDS_WAITING,
        ExistingPeriodicWorkPolicy.UPDATE,
        PeriodicWorkRequestBuilder<FriendsSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(onlineConstraints())
            .setInitialDelay(1, TimeUnit.MINUTES)
            .setInputData(workDataOf(KEY_WAITING_RUN to true))
            .build()
    )
}

/**
 * Fetches what the members of joint habits did, right away; e.g. when the habit
 * list opens or after an own entry. Does nothing while such a run is pending.
 */
fun ShareSyncWork.syncJointNow(context: Context) {
    WorkManager.getInstance(context).enqueueUniqueWork(
        "joint-sync-now",
        ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<JointSyncWorker>().setConstraints(onlineConstraints()).build()
    )
}

/** While the user is done and others are not, looks every 15 minutes, see [JointUpdates.check]. */
fun ShareSyncWork.scheduleJointWaiting(context: Context) {
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        JOINT_WAITING,
        ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<JointSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(onlineConstraints())
            .setInitialDelay(1, TimeUnit.MINUTES)
            .build()
    )
}

fun ShareSyncWork.cancelJointWaiting(context: Context) {
    WorkManager.getInstance(context).cancelUniqueWork(JOINT_WAITING)
}

/**
 * To call on app start and resume: fetches the write requests of friends right
 * away and keeps looking every 15 minutes, as long as [needed].
 */
fun ShareSyncWork.updateWriteInbox(context: Context, needed: Boolean) {
    if (!needed) {
        WorkManager.getInstance(context).cancelUniqueWork(WRITE_INBOX)
        return
    }
    schedulePeriodicWriteInbox(context)
    WorkManager.getInstance(context).enqueueUniqueWork(
        "write-inbox-now",
        ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<WriteInboxWorker>().setConstraints(onlineConstraints()).build()
    )
}

/** Only the periodic part of [updateWriteInbox]; does nothing if it is scheduled already. */
fun ShareSyncWork.schedulePeriodicWriteInbox(context: Context) {
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        WRITE_INBOX,
        ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<WriteInboxWorker>(15, TimeUnit.MINUTES)
            .setConstraints(onlineConstraints())
            .build()
    )
}

private const val WRITE_INBOX = "write-inbox"
private const val FRIENDS_WAITING = "friends-waiting"
private const val JOINT_WAITING = "joint-waiting"
private const val KEY_WAITING_RUN = "waiting"

private fun onlineConstraints() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

class FriendsSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val component = HabitsApplication.component
        // Grants first: a rotated key replaces a stale habit before it is read.
        val inbox = component.grantInbox.sync()
        val offered = inbox.pending.size + component.friendsService.heldShares().size
        FriendsNotifications.newShares(applicationContext, offered)
        // The badge of the habit list: requests and offered habits that wait for an answer.
        val server = SharingServers.normalize(component.preferences.sharingServerUrl, BuildConfig.DEBUG)
            ?.takeIf { component.identityService.registration(it) != null }
        val overview = component.refreshFriends(applicationContext, listOfNotNull(server), notify = true)
        val status = FriendsStatus(applicationContext)
        status.waiting = overview.incoming.size + overview.unpinned.size + offered
        if (inputData.getBoolean(KEY_WAITING_RUN, false) && !component.isWaitingForFriends(applicationContext)) {
            WorkManager.getInstance(applicationContext).cancelUniqueWork(FRIENDS_WAITING)
        }
        val unreachable = inbox.errors.values.any { it.isTemporary }
        val habits = component.friendsService.sync()
        val connected = component.connectJointHabits(applicationContext)
        // After the habits, so that a new key is known.
        val writes = component.writeSender.sync()
        if (unreachable || !connected || habits == FriendsService.Result.RETRY || writes == WriteSender.Result.RETRY) {
            Result.retry()
        } else {
            Result.success()
        }
    } catch (e: Exception) {
        Log.e("ShareSyncWork", "Syncing friends' habits failed", e)
        Result.retry()
    }
}

/** Only what joint habits need: the followed habits and the connections of the members. */
class JointSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // No retry: a pending one would hold back the next; the other syncs ask again.
        try {
            val component = HabitsApplication.component
            component.friendsService.sync()
            component.connectJointHabits(applicationContext)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("ShareSyncWork", "Syncing joint habits failed", e)
        }
        return Result.success()
    }
}

/** Applies the write requests of friends and answers them. */
class WriteInboxWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val inbox = HabitsApplication.component.writeInbox
        // No retry: servers that failed are asked again by the next periodic run.
        inbox.sync()
        if (!inbox.isNeeded()) ShareSyncWork.updateWriteInbox(applicationContext, needed = false)
        Result.success()
    } catch (e: Exception) {
        Log.e("ShareSyncWork", "Fetching write requests failed", e)
        Result.failure()
    }
}

class ShareSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = runSharing("sync") {
        // So that entries of joint habits go out with the current joint result
        try {
            HabitsApplication.component.jointPublisher.publish()
        } catch (e: Exception) {
            Log.e("ShareSyncWork", "Publishing joint results failed", e)
        }
        it.sync()
    }
}

class ShareHeartbeatWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = runSharing("heartbeat") { it.heartbeat() }
}

private suspend fun runSharing(
    name: String,
    block: suspend (ShareSyncer) -> ShareSyncer.Result
): ListenableWorker.Result = try {
    when (block(HabitsApplication.component.shareSyncer)) {
        ShareSyncer.Result.DONE -> ListenableWorker.Result.success()
        ShareSyncer.Result.RETRY -> ListenableWorker.Result.retry()
    }
} catch (e: Exception) {
    Log.e("ShareSyncWork", "Sharing $name failed", e)
    ListenableWorker.Result.retry()
}
