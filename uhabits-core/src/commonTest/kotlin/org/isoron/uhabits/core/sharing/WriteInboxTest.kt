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

import dev.mokkery.mock
import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.Database
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.setToday
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.commands.Command
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.commands.EntrySource
import org.isoron.uhabits.core.commands.ExternalEntryWriter
import org.isoron.uhabits.core.models.Amount
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.models.Pause
import org.isoron.uhabits.core.models.UnitKind
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private class FakeInboxWritesApi : WritesApi {
    val pending = mutableListOf<PendingWriteRequest>()
    val answers = mutableListOf<Pair<String, WriteAckUpload>>()
    var failList: SharingApiException? = null
    var failAck: SharingApiException? = null
    var lists = 0

    override suspend fun allowWrite(serverUrl: String, deviceToken: String, shareId: String, friendshipId: String) = Unit

    override suspend fun forbidWrite(serverUrl: String, deviceToken: String, shareId: String, friendshipId: String) = Unit

    override suspend fun submitWriteRequest(
        serverUrl: String,
        sessionToken: String,
        shareId: String,
        request: WriteRequestUpload
    ): SentWriteRequest = error("not used by the owner")

    override suspend fun listSentWriteRequests(
        serverUrl: String,
        sessionToken: String,
        shareId: String
    ): List<SentWriteRequest> = error("not used by the owner")

    override suspend fun listPendingWriteRequests(serverUrl: String, deviceToken: String): List<PendingWriteRequest> {
        lists++
        failList?.let { throw it }
        return pending.toList()
    }

    override suspend fun acknowledgeWriteRequest(
        serverUrl: String,
        deviceToken: String,
        writeRequestId: String,
        ack: WriteAckUpload
    ) {
        failAck?.let { throw it }
        answers.add(writeRequestId to ack)
        pending.removeAll { it.writeRequestId == writeRequestId }
    }
}

/** The rules of section 17.4 of the specification, one by one. */
class WriteInboxTest : BaseUnitTest() {
    private val today = LocalDate(2026, 12, 12)
    private val yesterday = today.minus(1)
    private val server = "https://habits.example.com/habits"
    private val shareKey = ShareKey.generate()
    private val alice = TestPerson("alice-1", "Alice")
    private val carol = TestPerson("carol-1", "Carol")
    private val me = IdentityKeys.generate()
    private var now = Instant.parse("2026-12-12T12:00:00Z").toEpochMilliseconds()
    private var requests = 0

    private lateinit var db: Database
    private lateinit var shares: ShareStore
    private lateinit var writers: ShareWriterStore
    private lateinit var history: InboundWriteStore
    private lateinit var inbox: WriteInbox
    private lateinit var identity: IdentityService
    private val pins = InMemoryFriendPinStore()
    private val friendshipsApi = FakeFriendshipsApi()
    private val writesApi = FakeInboxWritesApi()
    private val events = mutableListOf<CreateRepetitionCommand>()
    private val announced = mutableListOf<InboundWrite>()

    private suspend fun init() {
        setToday(today)
        db = buildMemoryDatabase()
        val factory = SQLModelFactory(db)
        modelFactory = factory
        habitList = factory.buildHabitList()
        shares = ShareStore(db)
        writers = ShareWriterStore(db)
        history = InboundWriteStore(db)
        commandRunner.addListener(object : CommandRunner.Listener {
            override fun onCommandFinished(command: Command) {
                if (command is CreateRepetitionCommand) events.add(command)
            }
        })
        identity = IdentityService(
            InMemoryIdentityKeyStorage().apply { keys = me },
            InMemoryIdentityRegistrations(),
            FakeFriendsApi()
        ) { 1_000_000L }
        inbox = inbox()
        befriend(alice, "fs-1")
        befriend(carol, "fs-2")
    }

    private fun inbox(
        maxAppliedPerDay: Int = WriteInbox.MAX_APPLIED_PER_DAY,
        publish: suspend () -> Unit = {}
    ) = WriteInbox(
        identity,
        friendshipsApi,
        writesApi,
        pins,
        shares,
        writers,
        history,
        FakeDeviceTokens(),
        habitList,
        commandRunner,
        ExternalEntryWriter(habitList, commandRunner, mock()),
        now = { now },
        maxAppliedPerDay = maxAppliedPerDay,
        publish = publish,
        onApplied = { announced.add(it) }
    )

    private fun befriend(person: TestPerson, friendshipId: String) {
        pins.put(
            FriendPin(
                server,
                person.id,
                person.keys.x25519PublicKeyEncoded,
                person.keys.ed25519PublicKeyEncoded,
                person.fingerprint,
                person.name,
                0,
                FriendPin.State.PINNED,
                friendshipId,
                true
            )
        )
        friendshipsApi.details[friendshipId] =
            FriendshipDetail(friendshipId, true, person.id, person.name, listOf(device(person.id, person.keys)))
    }

    private fun device(id: String, keys: IdentityKeys, endorsement: FriendDevice.Endorsement? = null) = FriendDevice(
        id,
        keys.x25519PublicKeyEncoded,
        keys.ed25519PublicKeyEncoded,
        keys.fingerprint,
        endorsement,
        true
    )

    private class Shared(val habit: Habit, val share: Share)

    private fun shared(
        type: HabitType = HabitType.YES_NO,
        shareId: String = "share-1",
        days: Int? = 2,
        configure: Habit.() -> Unit = {}
    ): Shared {
        val habit = modelFactory.buildHabit()
        habit.name = shareId
        habit.type = type
        habit.targetType = NumericalHabitType.AT_LEAST
        habit.targetValue = 1.0
        habit.configure()
        habitList.add(habit)
        habit.recompute()
        val share = shares.insert(shareId, habit.uuid!!, server, shareKey, today.minus(30), 0)
        if (days != null) allow(share, "fs-1", alice, days)
        return Shared(habit, share)
    }

    private fun allow(share: Share, friendshipId: String, person: TestPerson, days: Int = 2) {
        writers.put(ShareWriter(server, share.shareId, friendshipId, person.id, 0, days))
    }

    private fun yes() = SharedEntry(SharedEntry.State.YES)
    private fun no() = SharedEntry(SharedEntry.State.NO)
    private fun clear() = SharedEntry(SharedEntry.State.UNKNOWN)
    private fun value(value: Double) = SharedEntry(SharedEntry.State.VALUE, value)

    private fun nextId(): String = "00000000-0000-4000-8000-${(++requests).toString().padStart(12, '0')}"

    /** Puts a request of [sender] into the inbox of the server and returns its request id. */
    private suspend fun request(
        target: Shared,
        entry: SharedEntry,
        date: LocalDate = today,
        op: WriteRequest.Op = WriteRequest.Op.SET,
        timeOfDay: Int? = null,
        sender: TestPerson = alice,
        friendshipId: String = if (sender === carol) "fs-2" else "fs-1",
        createdAt: Long = now - 1.minutes.inWholeMilliseconds + requests,
        keyRevision: Int = 1,
        key: ShareKey = shareKey,
        signer: IdentityKeys = sender.keys,
        senderIdentityId: String = sender.id,
        ownerFingerprint: String = me.fingerprint,
        requestId: String = nextId(),
        sealedRequestId: String = requestId
    ): String {
        val shareId = target.share.shareId
        val created = Instant.fromEpochMilliseconds(createdAt)
        val write = WriteRequest(
            sealedRequestId,
            shareId,
            keyRevision,
            date,
            op,
            entry,
            created,
            created + 2.days,
            timeOfDay
        )
        val payload = WritePayloads.sealRequest(key, write)
        val message = FriendCrypto.writeSignatureMessage(
            server,
            shareId,
            keyRevision,
            signer.fingerprint,
            ownerFingerprint,
            requestId,
            payload
        )
        writesApi.pending.add(
            PendingWriteRequest(
                "wr-$requestId",
                requestId,
                shareId,
                friendshipId,
                senderIdentityId,
                keyRevision,
                payload,
                signer.sign(message),
                "2026-12-12T11:59:00.000Z"
            )
        )
        return requestId
    }

    /** The last answer to [requestId], opened and verified like its sender would. */
    private suspend fun answer(requestId: String, sender: TestPerson = alice): WriteAck {
        val upload = writesApi.answers.last { it.first == "wr-$requestId" }.second
        val shareId = history.find(requestId)?.shareId ?: "share-1"
        val message = FriendCrypto.writeAckSignatureMessage(
            server,
            shareId,
            upload.keyRevision,
            me.fingerprint,
            sender.fingerprint,
            requestId,
            upload.payload
        )
        assertTrue(FriendCrypto.verify(me.ed25519PublicKeyEncoded, message, upload.signature))
        assertEquals(FakeFriendsApi.IDENTITY_ID, upload.signerIdentityId)
        return WritePayloads.openAck(shareKey, shareId, upload.keyRevision, requestId, upload.payload)
    }

    private suspend fun assertStatus(requestId: String, status: WriteAck.Status, reason: WriteAck.Reason? = null) {
        val answer = answer(requestId)
        assertEquals(status, answer.status)
        assertEquals(reason, answer.reason)
    }

    private fun Shared.entry(date: LocalDate = today) = habit.originalEntries.get(date)

    private fun Shared.ownerWrites(value: Int, date: LocalDate = today, notes: String = "") =
        habit.originalEntries.add(Entry(date, value, notes))

    // Each habit kind

    @Test
    fun testYesNoHabit() = runTest {
        init()
        val habit = shared()
        val first = request(habit, yes(), timeOfDay = 435)
        inbox.sync()
        assertEquals(Entry.YES_MANUAL, habit.entry().value)
        assertEquals(435, habit.entry().timeOfDay)
        assertStatus(first, WriteAck.Status.APPLIED)
        assertNull(answer(first).appliedValue)

        request(habit, no())
        inbox.sync()
        assertEquals(Entry.NO, habit.entry().value)

        request(habit, clear())
        inbox.sync()
        assertEquals(Entry.UNKNOWN, habit.entry().value)
    }

    @Test
    fun testYesNoHabitTakesNoValuesAndNoAmounts() = runTest {
        init()
        val habit = shared()
        val set = request(habit, value(1.0))
        val add = request(habit, value(1.0), op = WriteRequest.Op.ADD)
        inbox.sync()
        assertStatus(set, WriteAck.Status.REJECTED, WriteAck.Reason.INVALID)
        assertStatus(add, WriteAck.Status.REJECTED, WriteAck.Reason.INVALID)
        assertEquals(Entry.UNKNOWN, habit.entry().value)
    }

    @Test
    fun testHabitToQuitTakesYesAsSuccessAndNoAsRelapse() = runTest {
        init()
        val habit = shared { negativeSince = today.minus(10) }
        // The automatic success of the day does not block the friend
        assertEquals(Entry.YES_MANUAL, habit.habit.computedEntries.get(today).value)
        request(habit, no())
        inbox.sync()
        assertEquals(Entry.NO, habit.entry().value)
        assertEquals(Entry.NO, habit.habit.computedEntries.get(today).value)
        request(habit, yes())
        inbox.sync()
        assertEquals(Entry.YES_MANUAL, habit.entry().value)
    }

    @Test
    fun testMeasurableHabit() = runTest {
        init()
        val habit = shared(HabitType.NUMERICAL)
        val set = request(habit, value(2.5), timeOfDay = 540)
        inbox.sync()
        assertEquals(2500, habit.entry().value)
        assertEquals(540, habit.entry().timeOfDay)
        assertEquals(2.5, answer(set).appliedValue)

        val add = request(habit, value(0.5), op = WriteRequest.Op.ADD, timeOfDay = 600)
        inbox.sync()
        assertEquals(3000, habit.entry().value)
        assertEquals(listOf(Amount(2500, 540), Amount(500, 600)), habit.entry().amounts)
        assertEquals(3.0, answer(add).appliedValue)

        val cleared = request(habit, clear())
        inbox.sync()
        assertEquals(Entry.UNKNOWN, habit.entry().value)
        assertNull(answer(cleared).appliedValue)
    }

    @Test
    fun testRecordOnlyHabit() = runTest {
        init()
        val habit = shared(HabitType.NUMERICAL) { recordOnly = true }
        request(habit, value(80.0))
        request(habit, value(1.0), op = WriteRequest.Op.ADD)
        inbox.sync()
        assertEquals(81_000, habit.entry().value)
    }

    @Test
    fun testDurationHabitIsInMinutesAndTakesNoAmounts() = runTest {
        init()
        val habit = shared(HabitType.NUMERICAL) { unitKind = UnitKind.DURATION }
        val set = request(habit, value(90.0))
        val add = request(habit, value(10.0), op = WriteRequest.Op.ADD)
        inbox.sync()
        assertEquals(90_000, habit.entry().value)
        assertStatus(set, WriteAck.Status.APPLIED)
        assertStatus(add, WriteAck.Status.REJECTED, WriteAck.Reason.INVALID)
        request(habit, clear())
        inbox.sync()
        assertEquals(Entry.UNKNOWN, habit.entry().value)
    }

    @Test
    fun testTimeOfDayHabitTakesWholeMinutesSinceMidnight() = runTest {
        init()
        val habit = shared(HabitType.TIME_OF_DAY)
        val set = request(habit, value(435.0))
        inbox.sync()
        assertEquals(435_000, habit.entry().value)
        assertNull(habit.entry().timeOfDay)
        assertStatus(set, WriteAck.Status.APPLIED)

        val invalid = listOf(
            request(habit, value(1440.0)),
            request(habit, value(7.5)),
            request(habit, value(435.0), timeOfDay = 435),
            request(habit, value(1.0), op = WriteRequest.Op.ADD),
            request(habit, yes())
        )
        inbox.sync()
        for (id in invalid) assertStatus(id, WriteAck.Status.REJECTED, WriteAck.Reason.INVALID)
        assertEquals(435_000, habit.entry().value)
    }

    @Test
    fun testTheTimeOfApplyingIsNeverUsed() = runTest {
        init()
        val habit = shared()
        request(habit, yes())
        inbox.sync()
        assertNull(habit.entry().timeOfDay)
    }

    @Test
    fun testAnEntryLooksLikeAnyOtherChangeFromAFriend() = runTest {
        init()
        val habit = shared()
        habit.ownerWrites(Entry.UNKNOWN, notes = "mine")
        request(habit, yes())
        val sync = inbox.sync()
        assertEquals("mine", habit.entry().notes)
        assertEquals(EntrySource.FRIEND, events.single().source)
        val write = sync.processed.single()
        assertEquals(InboundWrite.Status.APPLIED, write.status)
        assertEquals(Entry.UNKNOWN, write.prevValue)
        assertEquals(Entry.YES_MANUAL, write.newValue)
        assertEquals(now, write.appliedAt)
        assertEquals(now, history.find(write.requestId)?.ackedAt)
    }

    // The sender

    private suspend fun assertIgnored(habit: Shared) {
        val sync = inbox.sync()
        assertTrue(sync.processed.isEmpty())
        assertTrue(writesApi.answers.isEmpty())
        assertTrue(history.findAll().isEmpty())
        assertEquals(Entry.UNKNOWN, habit.entry().value)
    }

    @Test
    fun testAForgedSignatureIsIgnored() = runTest {
        init()
        val habit = shared()
        request(habit, yes(), signer = IdentityKeys.generate())
        assertIgnored(habit)
    }

    @Test
    fun testAnUnknownDeviceIsIgnored() = runTest {
        init()
        val habit = shared()
        val stranger = IdentityKeys.generate()
        request(habit, yes(), signer = stranger, senderIdentityId = "stranger")
        assertIgnored(habit)
    }

    @Test
    fun testAnotherFriendCannotWriteInTheNameOfTheFriend() = runTest {
        init()
        val habit = shared()
        request(habit, yes(), sender = carol, friendshipId = "fs-1")
        assertIgnored(habit)
    }

    @Test
    fun testARequestSignedForAnotherOwnerIsIgnored() = runTest {
        init()
        val habit = shared()
        request(habit, yes(), ownerFingerprint = IdentityKeys.generate().fingerprint)
        assertIgnored(habit)
    }

    @Test
    fun testAChangedKeyOfThePinIsIgnored() = runTest {
        init()
        val habit = shared()
        val impostor = TestPerson(alice.id, "Alice")
        friendshipsApi.details["fs-1"] =
            FriendshipDetail("fs-1", true, alice.id, "Alice", listOf(device(alice.id, impostor.keys)))
        request(habit, yes(), sender = impostor)
        assertIgnored(habit)
    }

    @Test
    fun testAnEndedOrUnpinnedFriendshipIsIgnored() = runTest {
        init()
        val habit = shared()
        friendshipsApi.details["fs-1"] = friendshipsApi.details.getValue("fs-1").copy(active = false)
        request(habit, yes())
        assertIgnored(habit)
        pins.clear()
        assertIgnored(habit)
    }

    @Test
    fun testADeviceEndorsedByThePinnedOneMayWrite() = runTest {
        init()
        val habit = shared()
        val second = IdentityKeys.generate()
        val signature = alice.keys.sign(FriendCrypto.endorsementMessage(server, alice.fingerprint, second.fingerprint))
        friendshipsApi.details["fs-1"] = FriendshipDetail(
            "fs-1",
            true,
            alice.id,
            "Alice",
            listOf(
                device(alice.id, alice.keys),
                device("alice-2", second, FriendDevice.Endorsement(alice.id, signature))
            )
        )
        request(habit, yes(), signer = second, senderIdentityId = "alice-2")
        inbox.sync()
        assertEquals(Entry.YES_MANUAL, habit.entry().value)
    }

    // Rejections

    @Test
    fun testAnOldKeyRevisionIsRejected() = runTest {
        init()
        val habit = shared()
        shares.rotateKey(habit.share.id, shareKey, 2)
        val id = request(habit, yes(), keyRevision = 1)
        inbox.sync()
        assertStatus(id, WriteAck.Status.REJECTED, WriteAck.Reason.KEY_ROTATED)
        assertEquals(2, writesApi.answers.single().second.keyRevision)
        assertEquals(Entry.UNKNOWN, habit.entry().value)
    }

    @Test
    fun testAnUnreadableOrMismatchedPayloadIsRejected() = runTest {
        init()
        val habit = shared()
        val wrongKey = request(habit, yes(), key = ShareKey.generate())
        val mismatch = request(habit, yes(), sealedRequestId = "00000000-0000-4000-8000-999999999999")
        inbox.sync()
        assertStatus(wrongKey, WriteAck.Status.REJECTED, WriteAck.Reason.INVALID)
        assertStatus(mismatch, WriteAck.Status.REJECTED, WriteAck.Reason.INVALID)
        assertEquals(Entry.UNKNOWN, habit.entry().value)
    }

    @Test
    fun testAValueThatReadsAsSkipOrNothingIsRejected() = runTest {
        init()
        val habit = shared(HabitType.NUMERICAL)
        val skip = request(habit, value(0.003))
        val nothing = request(habit, value(0.0001), op = WriteRequest.Op.ADD)
        habit.ownerWrites(1, yesterday)
        val sum = request(habit, value(0.002), date = yesterday, op = WriteRequest.Op.ADD)
        inbox.sync()
        for (id in listOf(skip, nothing, sum)) assertStatus(id, WriteAck.Status.REJECTED, WriteAck.Reason.INVALID)
        assertEquals(Entry.UNKNOWN, habit.entry().value)
        assertEquals(1, habit.entry(yesterday).value)
    }

    @Test
    fun testATotalBeyondTheMaximumIsRejected() = runTest {
        init()
        val habit = shared(HabitType.NUMERICAL)
        habit.ownerWrites(1_000_000_000)
        val id = request(habit, value(1_000_000.0), op = WriteRequest.Op.ADD)
        inbox.sync()
        assertStatus(id, WriteAck.Status.REJECTED, WriteAck.Reason.INVALID)
        assertEquals(1_000_000_000, habit.entry().value)
    }

    @Test
    fun testWithoutPermissionForThisShareNothingIsWritten() = runTest {
        init()
        val allowed = shared()
        val other = shared(shareId = "share-2", days = null)
        val noRow = request(other, yes())
        val otherFriend = request(allowed, yes(), sender = carol)
        inbox.sync()
        assertStatus(noRow, WriteAck.Status.REJECTED, WriteAck.Reason.NOT_ALLOWED)
        assertEquals(WriteAck.Reason.NOT_ALLOWED, answer(otherFriend, carol).reason)
        assertEquals(Entry.UNKNOWN, allowed.entry().value)
        assertEquals(Entry.UNKNOWN, other.entry().value)
    }

    @Test
    fun testAnArchivedHabitIsRejected() = runTest {
        init()
        val habit = shared { isArchived = true }
        val id = request(habit, yes())
        inbox.sync()
        assertStatus(id, WriteAck.Status.REJECTED, WriteAck.Reason.HABIT_ARCHIVED)
        assertEquals(Entry.UNKNOWN, habit.entry().value)
    }

    @Test
    fun testTheDefaultDaysAreTodayAndYesterday() = runTest {
        init()
        val habit = shared()
        val future = request(habit, yes(), date = today.plus(1))
        val old = request(habit, yes(), date = today.minus(2))
        val ok = request(habit, yes(), date = yesterday)
        inbox.sync()
        assertStatus(future, WriteAck.Status.REJECTED, WriteAck.Reason.DATE)
        assertStatus(old, WriteAck.Status.REJECTED, WriteAck.Reason.DATE)
        assertStatus(ok, WriteAck.Status.APPLIED)
        assertEquals(listOf(yesterday), habit.habit.originalEntries.getKnown().map { it.date })
    }

    @Test
    fun testAtMostSevenDaysAreAllowed() = runTest {
        init()
        val habit = shared(days = 30)
        val oldest = request(habit, yes(), date = today.minus(6))
        val older = request(habit, yes(), date = today.minus(7))
        inbox.sync()
        assertStatus(oldest, WriteAck.Status.APPLIED)
        assertStatus(older, WriteAck.Status.REJECTED, WriteAck.Reason.DATE)
    }

    @Test
    fun testDaysBeforeTheSharedHistoryAreRejected() = runTest {
        init()
        val habit = shared(days = null)
        val recent = shares.insert("share-new", habit.habit.uuid!!, server, shareKey, today, 0)
        allow(recent, "fs-1", alice, 7)
        val target = Shared(habit.habit, recent)
        val id = request(target, yes(), date = yesterday)
        inbox.sync()
        assertEquals(WriteAck.Reason.DATE.code, history.find(id)?.reason)
        assertEquals(Entry.UNKNOWN, habit.entry(yesterday).value)
    }

    @Test
    fun testAppliedWritesPerFriendAndDayAreLimited() = runTest {
        init()
        val habit = shared(HabitType.NUMERICAL)
        allow(habit.share, "fs-2", carol)
        // A small limit: signing 50 requests takes too long with the JS crypto of the browser tests.
        val limit = 3
        inbox = inbox(maxAppliedPerDay = limit)
        repeat(limit) { request(habit, value(1.0), op = WriteRequest.Op.ADD) }
        val tooMuch = request(habit, value(1.0), op = WriteRequest.Op.ADD)
        val otherFriend = request(habit, value(1.0), op = WriteRequest.Op.ADD, sender = carol)
        inbox.sync()
        assertStatus(tooMuch, WriteAck.Status.REJECTED, WriteAck.Reason.LIMIT_REACHED)
        assertEquals(WriteAck.Status.APPLIED, answer(otherFriend, carol).status)
        assertEquals((limit + 1) * 1000, habit.entry().value)

        now += 25.hours.inWholeMilliseconds
        val later = request(habit, value(1.0), op = WriteRequest.Op.ADD)
        inbox.sync()
        assertStatus(later, WriteAck.Status.APPLIED)
    }

    @Test
    fun testAnExpiredRequestIsNotApplied() = runTest {
        init()
        val habit = shared()
        val id = request(habit, yes(), createdAt = now - 3.days.inWholeMilliseconds)
        inbox.sync()
        assertStatus(id, WriteAck.Status.EXPIRED)
        assertEquals(Entry.UNKNOWN, habit.entry().value)
    }

    // Order and repetition

    @Test
    fun testRequestsAreProcessedInTheOrderTheyWereCreated() = runTest {
        init()
        val habit = shared()
        val newer = request(habit, no(), createdAt = now - 1000)
        val older = request(habit, yes(), createdAt = now - 2000)
        val sync = inbox.sync()
        assertEquals(listOf(older, newer), sync.processed.map { it.requestId })
        assertEquals(Entry.NO, habit.entry().value)
    }

    @Test
    fun testAnOlderSetArrivingLaterIsSuperseded() = runTest {
        init()
        val habit = shared()
        request(habit, no(), createdAt = now - 1000)
        inbox.sync()
        val late = request(habit, yes(), createdAt = now - 2000)
        inbox.sync()
        assertStatus(late, WriteAck.Status.SUPERSEDED)
        assertEquals(Entry.NO, habit.entry().value)
    }

    @Test
    fun testAKnownRequestIsNeverAppliedTwice() = runTest {
        init()
        val habit = shared(HabitType.NUMERICAL)
        val id = request(habit, value(1.0), op = WriteRequest.Op.ADD)
        val copy = writesApi.pending.single()
        writesApi.pending.add(copy)
        inbox.sync()
        assertEquals(1000, habit.entry().value)

        writesApi.answers.clear()
        writesApi.pending.add(copy)
        assertTrue(inbox.sync().processed.isEmpty())
        assertEquals(1000, habit.entry().value)
        assertStatus(id, WriteAck.Status.APPLIED)
        assertEquals(1.0, answer(id).appliedValue)
    }

    @Test
    fun testARequestIdReusedByAnotherFriendIsIgnored() = runTest {
        init()
        val habit = shared()
        allow(habit.share, "fs-2", carol)
        val id = request(habit, yes())
        inbox.sync()
        writesApi.answers.clear()
        request(habit, no(), sender = carol, requestId = id)
        inbox.sync()
        assertTrue(writesApi.answers.isEmpty())
        assertEquals(Entry.YES_MANUAL, habit.entry().value)
    }

    // The owner's entry wins

    @Test
    fun testAnEntryOfTheOwnerIsNeverReplacedOrCleared() = runTest {
        init()
        val habit = shared()
        for (mine in listOf(Entry.NO, Entry.YES_MANUAL, Entry.SKIP)) {
            habit.ownerWrites(mine)
            val set = request(habit, yes())
            val cleared = request(habit, clear())
            inbox.sync()
            assertStatus(set, WriteAck.Status.CONFLICT)
            assertStatus(cleared, WriteAck.Status.CONFLICT)
            assertEquals(mine, habit.entry().value)
        }
    }

    @Test
    fun testAnEntryTheOwnerChangedSinceIsKept() = runTest {
        init()
        val habit = shared()
        request(habit, yes())
        inbox.sync()
        habit.ownerWrites(Entry.NO)
        val id = request(habit, yes())
        inbox.sync()
        assertStatus(id, WriteAck.Status.CONFLICT)
        assertEquals(Entry.NO, habit.entry().value)
    }

    @Test
    fun testAChangedTimeCountsAsAChange() = runTest {
        init()
        val habit = shared()
        request(habit, yes(), timeOfDay = 400)
        inbox.sync()
        habit.habit.originalEntries.add(Entry(today, Entry.YES_MANUAL, timeOfDay = 500))
        val id = request(habit, no())
        inbox.sync()
        assertStatus(id, WriteAck.Status.CONFLICT)
    }

    @Test
    fun testTheEntryOfAnotherFriendIsKept() = runTest {
        init()
        val habit = shared()
        allow(habit.share, "fs-2", carol)
        request(habit, yes())
        val other = request(habit, no(), sender = carol)
        inbox.sync()
        assertEquals(WriteAck.Status.CONFLICT, answer(other, carol).status)
        assertEquals(Entry.YES_MANUAL, habit.entry().value)
    }

    @Test
    fun testAddingToTheOwnersAmountDoesNotMakeItTheFriends() = runTest {
        init()
        val habit = shared(HabitType.NUMERICAL)
        habit.ownerWrites(2000)
        val add = request(habit, value(1.0), op = WriteRequest.Op.ADD)
        val set = request(habit, value(0.5))
        val cleared = request(habit, clear())
        inbox.sync()
        assertStatus(add, WriteAck.Status.APPLIED)
        assertStatus(set, WriteAck.Status.CONFLICT)
        assertStatus(cleared, WriteAck.Status.CONFLICT)
        assertEquals(3000, habit.entry().value)
    }

    @Test
    fun testAddingNeverAppliesToASkippedDay() = runTest {
        init()
        val habit = shared(HabitType.NUMERICAL)
        habit.ownerWrites(Entry.SKIP)
        val id = request(habit, value(1.0), op = WriteRequest.Op.ADD)
        inbox.sync()
        assertStatus(id, WriteAck.Status.CONFLICT)
        assertEquals(Entry.SKIP, habit.entry().value)
    }

    @Test
    fun testAPausedDayWithoutEntryCanBeWritten() = runTest {
        init()
        val habit = shared()
        habit.habit.pauses.add(Pause(today, today))
        habit.habit.recompute()
        request(habit, yes())
        inbox.sync()
        assertEquals(Entry.YES_MANUAL, habit.entry().value)
    }

    @Test
    fun testThePermissionGivenByWriteAccessCounts() = runTest {
        init()
        val habit = shared(days = null)
        val access = WriteAccess(writers, FakeSharingApi(), writesApi, FakeDeviceTokens()) { now }
        access.allow(habit.share, pins.all().first { it.friendshipId == "fs-1" })
        val allowed = request(habit, yes())
        inbox.sync()
        assertStatus(allowed, WriteAck.Status.APPLIED)

        access.forbid(habit.share, "fs-1")
        val forbidden = request(habit, no())
        inbox.sync()
        assertStatus(forbidden, WriteAck.Status.REJECTED, WriteAck.Reason.NOT_ALLOWED)
        assertEquals(Entry.YES_MANUAL, habit.entry().value)
    }

    // Undo

    @Test
    fun testUndoRestoresTheDayAndAnswersUndone() = runTest {
        init()
        val habit = shared()
        habit.ownerWrites(Entry.UNKNOWN, notes = "mine")
        val id = request(habit, yes(), timeOfDay = 400)
        inbox.sync()
        assertTrue(inbox.undo(id))
        assertEquals(Entry.UNKNOWN, habit.entry().value)
        assertNull(habit.entry().timeOfDay)
        assertEquals("mine", habit.entry().notes)
        assertEquals(EntrySource.APP, events.last().source)
        assertStatus(id, WriteAck.Status.UNDONE)
        assertEquals(now, history.find(id)?.undoneAt)
        assertFalse(inbox.undo(id))
    }

    @Test
    fun testUndoingAnAddedAmountRestoresTheAmountsBefore() = runTest {
        init()
        val habit = shared(HabitType.NUMERICAL)
        habit.habit.originalEntries.add(Entry(today, 2000, timeOfDay = 300))
        val id = request(habit, value(0.5), op = WriteRequest.Op.ADD, timeOfDay = 600)
        inbox.sync()
        assertTrue(inbox.undo(id))
        assertEquals(2000, habit.entry().value)
        assertEquals(300, habit.entry().timeOfDay)
        assertTrue(habit.entry().amounts.isEmpty())
    }

    @Test
    fun testUndoingTheLatestOfTwoWritesLeavesTheFirstWithTheFriend() = runTest {
        init()
        val habit = shared()
        request(habit, yes())
        val second = request(habit, no())
        inbox.sync()
        assertTrue(inbox.undo(second))
        assertEquals(Entry.YES_MANUAL, habit.entry().value)
        val third = request(habit, no())
        inbox.sync()
        assertStatus(third, WriteAck.Status.APPLIED)
    }

    @Test
    fun testAChangedDayCannotBeUndone() = runTest {
        init()
        val habit = shared()
        val id = request(habit, yes())
        inbox.sync()
        habit.ownerWrites(Entry.NO)
        assertFalse(inbox.undo(id))
        assertEquals(Entry.NO, habit.entry().value)
        assertStatus(id, WriteAck.Status.APPLIED)
    }

    @Test
    fun testUndoWorksOfflineAndIsSentLater() = runTest {
        init()
        val habit = shared()
        val id = request(habit, yes())
        inbox.sync()
        writesApi.failAck = SharingApiException(null, "offline")
        assertTrue(inbox.undo(id))
        assertEquals(Entry.UNKNOWN, habit.entry().value)
        assertNull(history.find(id)?.ackedAt)
        writesApi.failAck = null
        inbox.sync()
        assertStatus(id, WriteAck.Status.UNDONE)
        assertEquals(now, history.find(id)?.ackedAt)
    }

    // Publishing and scheduling

    @Test
    fun testEntriesArePublishedBeforeTheyAreAcknowledged() = runTest {
        init()
        val habit = shared()
        val id = request(habit, yes())
        val published = mutableListOf<Pair<Int, Long?>>()
        inbox = inbox(publish = { published.add(habit.entry().value to history.find(id)?.ackedAt) })
        inbox.sync()
        assertTrue(inbox.undo(id))
        assertEquals(listOf<Pair<Int, Long?>>(Entry.YES_MANUAL to null, Entry.UNKNOWN to null), published)
    }

    @Test
    fun testNeededWhileAFriendMayWrite() = runTest {
        init()
        assertFalse(inbox.isNeeded())
        val habit = shared()
        assertTrue(inbox.isNeeded())
        writers.removeShare(server, habit.share.shareId)
        assertFalse(inbox.isNeeded())
    }

    @Test
    fun testNeededWhileAnAnswerIsNotSent() = runTest {
        init()
        val habit = shared()
        writesApi.failAck = SharingApiException(null, "offline")
        request(habit, yes())
        inbox.sync()
        writers.removeShare(server, habit.share.shareId)
        assertTrue(inbox.isNeeded())
        writesApi.failAck = null
        inbox.sync()
        assertFalse(inbox.isNeeded())
    }

    // What the owner is told

    @Test
    fun testOnlyAppliedRequestsAreAnnounced() = runTest {
        init()
        val habit = shared()
        val applied = request(habit, yes())
        request(habit, yes(), date = today.minus(5))
        inbox.sync()
        inbox.sync()
        assertEquals(listOf(applied), announced.map { it.requestId })
    }

    @Test
    fun testRecordedListsOneEntryPerDayThatStillStands() = runTest {
        init()
        val habit = shared()
        val earlier = request(habit, yes(), date = yesterday)
        val first = request(habit, yes())
        val second = request(habit, no())
        inbox.sync()
        assertEquals(listOf(second, earlier), inbox.recorded(habit.habit).map { it.requestId })
        inbox.undo(second)
        assertEquals(listOf(first, earlier), inbox.recorded(habit.habit).map { it.requestId })
        habit.ownerWrites(Entry.NO)
        assertEquals(listOf(earlier), inbox.recorded(habit.habit).map { it.requestId })
    }

    // The server

    @Test
    fun testAnAnswerThatCannotBeSentIsRetriedWithoutApplyingAgain() = runTest {
        init()
        val habit = shared(HabitType.NUMERICAL)
        writesApi.failAck = SharingApiException(null, "offline")
        val id = request(habit, value(1.0), op = WriteRequest.Op.ADD)
        assertEquals(setOf(server), inbox.sync().errors.keys)
        writesApi.failAck = null
        assertTrue(inbox.sync().errors.isEmpty())
        assertEquals(1000, habit.entry().value)
        assertStatus(id, WriteAck.Status.APPLIED)
    }

    @Test
    fun testARefusalThatIsFinalEndsTheRetries() = runTest {
        init()
        val habit = shared()
        writesApi.failAck = SharingApiException(409, "taken", code = "write_already_acked")
        val id = request(habit, yes())
        inbox.sync()
        assertEquals(now, history.find(id)?.ackedAt)
    }

    @Test
    fun testAnUnreachableServerIsReported() = runTest {
        init()
        shared()
        writesApi.failList = SharingApiException(null, "offline")
        assertEquals(setOf(server), inbox.sync().errors.keys)
    }

    @Test
    fun testAStoppedShareIsNotWritten() = runTest {
        init()
        val habit = shared()
        request(habit, yes())
        shares.markEnded(habit.share.id)
        assertIgnored(habit)
    }

    @Test
    fun testWithoutWritersTheServerIsNotAsked() = runTest {
        init()
        shared(days = null)
        inbox.sync()
        assertEquals(0, writesApi.lists)
    }
}
