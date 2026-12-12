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

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.commands.Command
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.commands.EntrySource
import org.isoron.uhabits.core.commands.ExternalEntryWriter
import org.isoron.uhabits.core.commands.WritePolicy
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import kotlin.math.floor
import kotlin.math.max
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/** What one run of [WriteInbox.sync] did. */
data class WriteSync(
    /** The requests decided in this run, applied or not. */
    val processed: List<InboundWrite>,
    /** Servers that could not be reached or refused, keyed by server URL. */
    val errors: Map<String, SharingApiException>
)

/**
 * The owner side of write access (section 17.4 of `docs/link-less-sharing.md`):
 * fetches the pending write requests, decides about each one, writes the entry
 * and answers. This device is the only place that decides; nothing the server
 * says is trusted unless the friend's signature covers it.
 *
 * A request whose signature cannot be traced to the pinned key of the friend it
 * is attributed to is ignored without an answer.
 *
 * Habits to quit: `YES` means the day was a success (abstained), `NO` a relapse,
 * and clearing the entry makes the day count as a success again.
 */
class WriteInbox(
    private val identity: IdentityService,
    private val friendships: FriendshipsApi,
    private val writes: WritesApi,
    private val pins: FriendPinStore,
    private val shares: ShareStore,
    private val writers: ShareWriterStore,
    private val history: InboundWriteStore,
    private val tokens: DeviceTokenSource,
    private val habitList: HabitList,
    private val commandRunner: CommandRunner,
    private val entryWriter: ExternalEntryWriter,
    private val maxAppliedPerDay: Int = MAX_APPLIED_PER_DAY,
    /** Sends changed entries to the friends, so that they see them once the answer arrives. */
    private val publish: suspend () -> Unit = {},
    /** Called for every request [sync] has just applied, so that the owner hears of it (#373). */
    private val onApplied: (InboundWrite) -> Unit = {},
    private val now: () -> Long
) {
    /** A request whose sender is verified and whose content could be opened. */
    private class Candidate(
        val share: Share,
        val item: PendingWriteRequest,
        val senderFingerprint: String,
        val request: WriteRequest
    )

    private class Decision(
        val status: InboundWrite.Status,
        val reason: WriteAck.Reason? = null,
        val command: CreateRepetitionCommand? = null
    )

    /** [sync] and [undo] run one at a time, so that nothing is applied or answered twice. */
    private val lock = Mutex()
    private val boundServers = mutableSetOf<String>()

    /**
     * Decides about all pending requests in the order they were created, and
     * sends every answer the server does not have yet. One unreachable server
     * does not stop the others.
     */
    suspend fun sync(): WriteSync = lock.withLock {
        val errors = linkedMapOf<String, SharingApiException>()
        val candidates = mutableListOf<Candidate>()
        for (server in servers()) {
            val items = try {
                tokens.withToken(server) { writes.listPendingWriteRequests(server, it) }
            } catch (e: SharingApiException) {
                errors[server] = e
                continue
            }
            val details = mutableMapOf<String, FriendshipDetail?>()
            for (item in items) {
                try {
                    receive(server, item, details)?.let { candidates.add(it) }
                } catch (e: SharingApiException) {
                    // The request stays pending; the others are not held up by it
                    errors[server] = e
                }
            }
        }
        val processed = candidates.sortedBy { it.request.createdAt }.mapNotNull { candidate ->
            process(candidate)?.also { if (it.status == InboundWrite.Status.APPLIED) onApplied(it) }
        }
        publish()
        sendAnswers(errors)
        WriteSync(processed, errors)
    }

    /**
     * Takes back an applied request and answers `undone`; the answer is sent by
     * a later [sync] if the server cannot be reached now.
     *
     * @return false, changing nothing, unless the day still holds what the request wrote.
     */
    suspend fun undo(requestId: String): Boolean = lock.withLock {
        var undone = false
        commandRunner.runExclusively {
            undoCommand(requestId)?.also { command ->
                history.transaction {
                    command.run()
                    history.markUndone(requestId, now())
                }
                undone = true
            }
        }
        if (undone) {
            publish()
            sendAnswers(mutableMapOf())
        }
        undone
    }

    /** Whether [sync] has to run regularly: a friend may write, or an answer is not sent yet. */
    fun isNeeded(): Boolean =
        writers.findAll().any { shares.findByShareId(it.shareId)?.ended == false } ||
            history.findUnacknowledged().any { it.writeRequestId != null && it.senderFingerprint != null }

    /**
     * The applied requests of [habit] whose entry still stands, so that [undo] works for them: at
     * most one per day, the newest day first.
     */
    fun recorded(habit: Habit): List<InboundWrite> = history.findByHabit(habit.uuid ?: "")
        .filter { it.status == InboundWrite.Status.APPLIED && stands(habit, it) }
        .groupBy { it.date }
        .values
        .map { day -> day.maxWith(compareBy<InboundWrite> { it.appliedAt }.thenBy { it.createdAt }) }
        .sortedByDescending { it.date.unixTime }

    /** Servers with a share that a friend may or could write to. */
    private fun servers(): List<String> {
        val ids = (writers.findAll().map { it.shareId } + history.findAll().map { it.shareId }).toSet()
        return shares.findAll()
            .filter { !it.ended && it.shareId in ids }
            .map { it.serverUrl }
            .distinct()
    }

    private fun undoCommand(requestId: String): CreateRepetitionCommand? {
        val write = history.find(requestId) ?: return null
        if (write.status != InboundWrite.Status.APPLIED) return null
        val habit = habitList.getByUUID(write.habitUuid) ?: return null
        if (!stands(habit, write)) return null
        val current = habit.originalEntries.get(write.date)
        return CreateRepetitionCommand(
            habitList,
            habit,
            write.date,
            write.prevValue ?: Entry.UNKNOWN,
            current.notes,
            EntrySource.APP,
            write.prevTime
        )
    }

    /** Whether the day still holds what [write] wrote. */
    private fun stands(habit: Habit, write: InboundWrite): Boolean {
        val current = habit.originalEntries.get(write.date)
        return current.value == write.newValue && current.timeOfDay == write.newTime
    }

    /**
     * Verifies the sender of [item] and opens it. Answers at once what needs no
     * look at the content: a repeated request, an old key, an unreadable one.
     */
    private suspend fun receive(
        server: String,
        item: PendingWriteRequest,
        details: MutableMap<String, FriendshipDetail?>
    ): Candidate? {
        val share = shares.findByShareId(item.shareId)?.takeIf { !it.ended && it.serverUrl == server } ?: return null
        val fingerprint = verifySender(server, item, details) ?: return null
        val known = history.find(item.requestId)
        if (known != null) {
            // Processed already: never apply again, send the stored answer again
            if (known.shareId == item.shareId && known.friendshipId == item.friendshipId) {
                send(share, item.writeRequestId, fingerprint, answerOf(known))
                history.markAcknowledged(known.requestId, now())
            }
            return null
        }
        if (item.keyRevision != share.keyRevision) {
            reject(share, item, fingerprint, WriteAck.Reason.KEY_ROTATED)
            return null
        }
        val request = try {
            WritePayloads.openRequest(share.key, item.shareId, item.keyRevision, item.requestId, item.payload)
        } catch (e: ShareDecryptionException) {
            null
        } catch (e: SharePayloadException) {
            null
        }
        if (request == null) {
            reject(share, item, fingerprint, WriteAck.Reason.INVALID)
            return null
        }
        return Candidate(share, item, fingerprint, request)
    }

    /**
     * The fingerprint of the device that signed [item], if it chains to the
     * pinned key of the friend of that friendship; null otherwise.
     */
    private suspend fun verifySender(
        server: String,
        item: PendingWriteRequest,
        details: MutableMap<String, FriendshipDetail?>
    ): String? {
        val canonical = FriendCrypto.canonicalServerUrl(server) ?: return null
        val friend = pinOf(canonical, item.friendshipId) ?: return null
        val detail = details.getOrPut(item.friendshipId) {
            try {
                identity.withSession(canonical) { friendships.getFriendship(canonical, it, item.friendshipId) }
            } catch (e: SharingApiException) {
                if (e.isTemporary) throw e
                null
            }
        } ?: return null
        if (!detail.active) return null
        val trusted = try {
            FriendTrust.trustedDevices(canonical, detail, friend)
        } catch (e: FriendsException) {
            return null
        }
        val sender = trusted[item.senderIdentityId] ?: return null
        val fingerprint = FriendCrypto.fingerprintOfEncoded(sender.x25519PublicKey, sender.ed25519PublicKey)
            ?: return null
        // This app creates no further devices of its owner: this device is the root friends have pinned
        val message = FriendCrypto.writeSignatureMessage(
            canonical,
            item.shareId,
            item.keyRevision,
            fingerprint,
            identity.fingerprint(),
            item.requestId,
            item.payload
        )
        return fingerprint.takeIf { FriendCrypto.verify(sender.ed25519PublicKey, message, item.signature) }
    }

    private fun pinOf(server: String, friendshipId: String): FriendPin? = pins.all().firstOrNull {
        it.serverUrl == server && it.state == FriendPin.State.PINNED && it.friendshipId == friendshipId
    }

    /** Decides about [candidate] and stores entry and history in one step. */
    private suspend fun process(candidate: Candidate): InboundWrite? {
        val request = candidate.request
        var result: InboundWrite? = null
        var applied: CreateRepetitionCommand? = null
        commandRunner.runExclusively {
            var command: Command? = null
            val habit = habitList.getByUUID(candidate.share.habitUuid)
            // Without the habit or once sharing stopped there is nothing to decide
            val shared = shares.findById(candidate.share.id)?.ended == false
            if (habit != null && shared && history.find(request.requestId) == null) {
                val previous = habit.originalEntries.get(request.date)
                val decision = decide(candidate, habit, previous)
                history.transaction {
                    decision.command?.run()
                    val written = decision.command?.let { habit.originalEntries.get(request.date) }
                    val time = now()
                    val write = InboundWrite(
                        requestId = request.requestId,
                        shareId = candidate.share.shareId,
                        habitUuid = candidate.share.habitUuid,
                        friendshipId = candidate.item.friendshipId,
                        senderIdentityId = candidate.item.senderIdentityId,
                        date = request.date,
                        prevValue = written?.let { previous.value },
                        prevTime = written?.let { previous.timeOfDay },
                        newValue = written?.value,
                        newTime = written?.timeOfDay,
                        status = decision.status,
                        reason = decision.reason?.code,
                        createdAt = request.createdAt.toEpochMilliseconds(),
                        receivedAt = time,
                        appliedAt = written?.let { time },
                        writeRequestId = candidate.item.writeRequestId,
                        senderFingerprint = candidate.senderFingerprint,
                        op = request.op
                    )
                    history.insert(write)
                    result = write
                }
                applied = decision.command
                command = decision.command
            }
            command
        }
        applied?.let { entryWriter.cancelReminder(it) }
        return result
    }

    /** The rules of section 17.4; the first one that matches decides. */
    private fun decide(candidate: Candidate, habit: Habit, current: Entry): Decision {
        val request = candidate.request
        val share = candidate.share
        val friendshipId = candidate.item.friendshipId
        if (!fitsKind(request, habit)) return rejected(WriteAck.Reason.INVALID)
        val writer = writerOf(share, friendshipId) ?: return rejected(WriteAck.Reason.NOT_ALLOWED)
        if (habit.isArchived) return rejected(WriteAck.Reason.HABIT_ARCHIVED)

        val today = getToday()
        val days = minOf(writer.maxDaysBack, ShareWriter.MAX_DAYS_BACK)
        val earliest = maxOf(share.historyStart, today.minus(days - 1))
        if (request.date.isNewerThan(today) || request.date.isOlderThan(earliest)) return rejected(WriteAck.Reason.DATE)
        if (history.countAppliedSince(friendshipId, now() - 1.days.inWholeMilliseconds) >= maxAppliedPerDay) {
            return rejected(WriteAck.Reason.LIMIT_REACHED)
        }
        if (Instant.fromEpochMilliseconds(now()) > request.expiresAt) return Decision(InboundWrite.Status.EXPIRED)

        val earlier = history.findByDay(share.habitUuid, request.date)
        val isAdd = request.op == WriteRequest.Op.ADD
        val superseded = !isAdd && earlier.any {
            it.friendshipId == friendshipId && it.appliedAt != null && it.op != WriteRequest.Op.ADD &&
                it.createdAt > request.createdAt.toEpochMilliseconds()
        }
        if (superseded) return Decision(InboundWrite.Status.SUPERSEDED)

        // The owner's entry wins
        val conflict = if (isAdd) {
            current.value == Entry.SKIP
        } else {
            current.value != Entry.UNKNOWN && !isEntryOfFriend(current, earlier, friendshipId)
        }
        if (conflict) return Decision(InboundWrite.Status.CONFLICT)

        val value = when (request.entry.state) {
            SharedEntry.State.YES -> "yes"
            SharedEntry.State.NO -> "no"
            SharedEntry.State.UNKNOWN -> "unknown"
            SharedEntry.State.SKIP -> return rejected(WriteAck.Reason.INVALID)
            SharedEntry.State.VALUE -> {
                val amount = request.entry.toEntryValue()
                val total = if (isAdd) max(0, current.value).toLong() + amount else amount.toLong()
                // A total of 0.003 would read as a skip
                if (total > MAX_ENTRY_VALUE || total == Entry.SKIP.toLong()) return rejected(WriteAck.Reason.INVALID)
                (total / 1000.0).toString()
            }
        }
        val command = entryWriter.prepare(
            habit,
            request.date.toCSVString(),
            value,
            EntrySource.FRIEND,
            WritePolicy(
                yesNoValues = setOf(Entry.YES_MANUAL, Entry.NO, Entry.UNKNOWN),
                earliestDate = earliest,
                numericalUnknown = true
            ),
            // As the friend gave it, never the time of applying
            request.timeOfDay
        ).command ?: return rejected(WriteAck.Reason.INVALID)
        return Decision(InboundWrite.Status.APPLIED, command = command)
    }

    private fun rejected(reason: WriteAck.Reason) = Decision(InboundWrite.Status.REJECTED, reason)

    /** The rules of section 17.3 that depend on the kind of the habit. */
    private fun fitsKind(request: WriteRequest, habit: Habit): Boolean {
        val state = request.entry.state
        val isAdd = request.op == WriteRequest.Op.ADD
        if (!habit.isNumerical) return !isAdd && state != SharedEntry.State.VALUE
        if (state != SharedEntry.State.VALUE && state != SharedEntry.State.UNKNOWN) return false
        if (isAdd && !habit.tracksAmounts) return false
        val value = request.entry.value
        if (habit.isTimeOfDay) {
            if (request.timeOfDay != null) return false
            if (value != null && (value != floor(value) || value > LAST_MINUTE)) return false
        }
        // An amount that rounds to nothing would only replace the time of the entry
        return !isAdd || request.entry.toEntryValue() > 0
    }

    private fun writerOf(share: Share, friendshipId: String): ShareWriter? {
        val server = FriendCrypto.canonicalServerUrl(share.serverUrl) ?: return null
        val friend = pinOf(server, friendshipId) ?: return null
        return writers.findAll().firstOrNull {
            it.shareId == share.shareId && it.friendshipId == friendshipId && it.personId == friend.personId &&
                FriendCrypto.canonicalServerUrl(it.serverUrl) == server
        }
    }

    /**
     * Whether the entry of the day was written by this friend and nobody changed
     * it since: the applied requests lead from [current] back to an empty day,
     * all of them by this friend.
     */
    private fun isEntryOfFriend(current: Entry, earlier: List<InboundWrite>, friendshipId: String): Boolean {
        var value = current.value
        var time = current.timeOfDay
        val latestFirst = earlier.filter { it.status == InboundWrite.Status.APPLIED }
            .sortedWith(compareByDescending<InboundWrite> { it.appliedAt }.thenByDescending { it.createdAt })
        for (write in latestFirst) {
            if (write.friendshipId != friendshipId || write.newValue != value || write.newTime != time) return false
            value = write.prevValue ?: return false
            time = write.prevTime
            if (value == Entry.UNKNOWN) return true
        }
        return false
    }

    private fun answerOf(write: InboundWrite): WriteAck {
        val numerical = habitList.getByUUID(write.habitUuid)?.isNumerical == true
        return WriteAck(
            requestId = write.requestId,
            status = WriteAck.Status.entries.first { it.code == write.status.value },
            reason = write.reason?.let { code ->
                WriteAck.Reason.entries.firstOrNull { it.code == code } ?: WriteAck.Reason.OTHER
            },
            appliedValue = write.newValue
                ?.takeIf { write.status == InboundWrite.Status.APPLIED && numerical && it >= 0 }
                ?.let { it / 1000.0 }
        )
    }

    /** Not stored: the answer follows from the request alone and is given again if it gets lost. */
    private suspend fun reject(share: Share, item: PendingWriteRequest, fingerprint: String, reason: WriteAck.Reason) {
        send(share, item.writeRequestId, fingerprint, WriteAck(item.requestId, WriteAck.Status.REJECTED, reason))
    }

    /** Sends the answers of the history that the server does not have yet. */
    private suspend fun sendAnswers(errors: MutableMap<String, SharingApiException>) {
        for (write in history.findUnacknowledged()) {
            val writeRequestId = write.writeRequestId ?: continue
            val fingerprint = write.senderFingerprint ?: continue
            val share = shares.findByShareId(write.shareId)
            if (share != null && !share.ended) {
                try {
                    send(share, writeRequestId, fingerprint, answerOf(write))
                } catch (e: SharingApiException) {
                    if (e.friendsError !in FINAL_ERRORS) {
                        errors[share.serverUrl] = e
                        continue
                    }
                }
            }
            history.markAcknowledged(write.requestId, now())
        }
    }

    /** Seals the answer with the current key, signs it with this device and uploads it. */
    private suspend fun send(share: Share, writeRequestId: String, senderFingerprint: String, ack: WriteAck) {
        val server = FriendCrypto.canonicalServerUrl(share.serverUrl) ?: return
        val signer = identity.ensureRegistered(server)
        // The server only takes answers of a device that belongs to the owner of the share
        if (server !in boundServers) {
            tokens.withToken(share.serverUrl) { identity.bindOwner(server, it) }
            boundServers.add(server)
        }
        val payload = WritePayloads.sealAck(share.key, share.shareId, share.keyRevision, ack)
        val keys = identity.identityKeys()
        val message = FriendCrypto.writeAckSignatureMessage(
            server,
            share.shareId,
            share.keyRevision,
            keys.fingerprint,
            senderFingerprint,
            ack.requestId,
            payload
        )
        val upload = WriteAckUpload(signer.identityId, share.keyRevision, payload, keys.sign(message))
        tokens.withToken(share.serverUrl) { writes.acknowledgeWriteRequest(share.serverUrl, it, writeRequestId, upload) }
    }

    companion object {
        /** Applied requests of one friend within 24 hours, those undone later included. */
        const val MAX_APPLIED_PER_DAY = 50

        private const val MAX_ENTRY_VALUE = (WriteRequest.MAX_VALUE * 1000).toLong()
        private const val LAST_MINUTE = 24 * 60 - 1

        /** Refusals after which sending the answer again is pointless. */
        private val FINAL_ERRORS = setOf(
            FriendsError.WRITE_REQUEST_NOT_FOUND,
            FriendsError.WRITE_ALREADY_ACKED,
            FriendsError.SHARE_ENDED
        )
    }
}
