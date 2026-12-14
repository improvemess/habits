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
package org.isoron.uhabits.core.sharing

import org.isoron.uhabits.core.events.HabitEvent
import org.isoron.uhabits.core.io.Logging
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.IntervalMode
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.models.Pause
import org.isoron.uhabits.core.models.PeriodUnit
import org.isoron.uhabits.core.models.UnitKind
import org.isoron.uhabits.core.models.memory.MemoryModelFactory

/**
 * The friend's side of sharing: keep followed habits up to date, stop
 * following. New habits arrive as grants, see [GrantInbox]. Followed habits
 * are read-only by construction: they
 * live in [FriendStore], never in the own habit list, and no command can
 * change them.
 */
class FriendsService(
    private val store: FriendStore,
    private val api: SharingApi,
    logging: Logging,
    /** Called after habits were fetched, see [JointSync.sync]. */
    private val onSynced: suspend () -> Unit = {},
    private val now: () -> Long
) {
    enum class Result { DONE, RETRY }

    private val logger = logging.getLogger("FriendsService")

    /** The followed habits. */
    fun friendShares(): List<FriendShare> = store.findAll().filter { it.status != FriendShare.Status.HELD }

    /** Habits that wait for the user to accept them, see [FriendShare.Status.HELD]. */
    fun heldShares(): List<FriendShare> = store.findAll().filter { it.status == FriendShare.Status.HELD }

    /** The user wants the held habit. */
    fun confirm(friendShare: FriendShare) = store.setStatus(friendShare.id, FriendShare.Status.ACTIVE)

    /** Fetches what changed for every followed habit. One unreachable server does not stop the others. */
    suspend fun sync(): Result {
        var result = Result.DONE
        for (friendShare in store.findAll()) {
            if (friendShare.status == FriendShare.Status.REMOVED || friendShare.status == FriendShare.Status.STALE) continue
            if (!syncOne(friendShare)) result = Result.RETRY
        }
        onSynced()
        return result
    }

    /** Stops following; tells the server if it can be reached, forgets the habit either way. */
    suspend fun leave(friendShare: FriendShare) {
        try {
            api.leaveShare(friendShare.serverUrl, friendShare.readerToken)
        } catch (e: SharingApiException) {
            logger.info("Could not tell ${friendShare.serverUrl} about leaving: ${e.status}")
        }
        store.delete(friendShare.id)
    }

    /** Fetches what changed for [friendShare], e.g. right after a grant was redeemed. Returns false if it should be retried later. */
    suspend fun refresh(friendShare: FriendShare): Boolean = syncOne(friendShare).also { onSynced() }

    /** Returns false if it should be retried later. */
    private suspend fun syncOne(friendShare: FriendShare): Boolean {
        val content = try {
            api.readShare(friendShare.serverUrl, friendShare.readerToken, friendShare.shareId, friendShare.revision)
        } catch (e: SharingApiException) {
            return when {
                e.isTemporary -> false
                e.friendsError == FriendsError.KEY_ROTATED -> {
                    store.setStatus(friendShare.id, FriendShare.Status.STALE)
                    true
                }
                e.isUnauthorized -> {
                    store.setStatus(friendShare.id, FriendShare.Status.REMOVED)
                    true
                }
                e.isShareGone -> {
                    store.setStatus(friendShare.id, FriendShare.Status.ENDED)
                    true
                }
                else -> {
                    logger.error("Reading ${friendShare.shareId} failed: ${e.status} ${e.message}")
                    true
                }
            }
        }
        val metadata = content.meta?.let { sealed ->
            try {
                SharePayloads.openMetadata(friendShare.key, friendShare.shareId, sealed)
            } catch (e: Exception) {
                logger.error("Cannot read metadata of ${friendShare.shareId}: ${e.message}")
                null
            }
        } ?: friendShare.metadata
        for (entry in content.entries) {
            try {
                val shared = SharePayloads.openEntry(friendShare.key, friendShare.shareId, entry.date, entry.data)
                val value = shared.toEntryValue()
                store.setEntry(friendShare.id, entry.date, if (value == Entry.UNKNOWN) null else value)
            } catch (e: Exception) {
                logger.error("Skipping unreadable entry ${entry.date} of ${friendShare.shareId}: ${e.message}")
            }
        }
        var status = FriendShare.Status.of(content.status)
        // Still to be accepted; nothing to show if it ended in the meantime.
        if (friendShare.status == FriendShare.Status.HELD && status != FriendShare.Status.ENDED) {
            status = FriendShare.Status.HELD
        }
        store.update(
            friendShare.id,
            status,
            content.revision,
            metadata,
            canWrite = "write" in content.permissions
        )
        store.markSynced(friendShare.id, now())
        return true
    }

    /**
     * Builds a habit for display only, so that history, streak and score are
     * computed exactly like for one's own habits. It belongs to no habit list
     * and is never saved.
     */
    fun habitOf(friendShare: FriendShare): Habit? {
        val meta = friendShare.metadata ?: return null
        val factory = MemoryModelFactory()
        val habit = factory.buildHabit()
        habit.name = meta.name
        habit.description = meta.description
        habit.color = PaletteColor(meta.color)
        habit.frequency = Frequency(meta.frequencyNumerator, meta.frequencyDenominator, meta.frequencyUnit?.let { PeriodUnit.fromId(it) })
        habit.type = when {
            meta.habitType != HabitEvent.Type.NUMERICAL -> HabitType.YES_NO
            meta.kind == HabitEvent.Kind.TIME_OF_DAY -> HabitType.TIME_OF_DAY
            else -> HabitType.NUMERICAL
        }
        if (meta.kind == HabitEvent.Kind.DURATION) habit.unitKind = UnitKind.DURATION
        // The wire unit of durations and times is only the plain text "min".
        habit.unit = if (habit.isDuration) "" else meta.unit
        meta.target?.let { habit.targetValue = it }
        meta.targetUpper?.let { habit.targetValueUpper = it }
        habit.targetType = when (meta.targetType) {
            HabitEvent.TargetType.AT_MOST -> NumericalHabitType.AT_MOST
            HabitEvent.TargetType.BETWEEN -> NumericalHabitType.BETWEEN
            else -> NumericalHabitType.AT_LEAST
        }
        habit.negativeSince = meta.negativeSince
        habit.calendarPeriod = meta.calendarPeriod
        habit.countDays = meta.countDays
        habit.recordOnly = meta.recordOnly
        habit.intervalMode = IntervalMode.fromId(meta.intervalMode)
        for (pause in meta.pauses) habit.pauses.add(Pause(pause.start, pause.end))
        for ((date, value) in store.entries(friendShare.id)) {
            if (date >= meta.historyStart) habit.originalEntries.add(Entry(date, value))
        }
        habit.recompute()
        return habit
    }
}
