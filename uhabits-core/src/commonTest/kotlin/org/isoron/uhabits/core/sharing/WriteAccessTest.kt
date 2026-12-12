package org.isoron.uhabits.core.sharing

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.Database
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.BaseUnitTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WriteAccessTest : BaseUnitTest() {
    private val server = "https://habits.example.com"
    private val friend = FriendPin(server, "bob-1", "x", "ed", "1", "Bob", 0, FriendPin.State.PINNED, "fs-1", true)
    private lateinit var db: Database
    private lateinit var shares: ShareStore
    private lateinit var writers: ShareWriterStore
    private lateinit var share: Share
    private val sharingApi = FakeSharingApi()
    private val writesApi = FakeWritesApi()
    private lateinit var access: WriteAccess

    @AfterTest
    fun closeDatabase() {
        if (::db.isInitialized) db.close()
    }

    private var scheduled = 0

    private suspend fun init() {
        db = buildMemoryDatabase()
        shares = ShareStore(db)
        writers = ShareWriterStore(db)
        share = shares.insert("s1", "habit-uuid", server, ShareKey.generate(), LocalDate(2026, 1, 1), 1)
        access = WriteAccess(writers, sharingApi, writesApi, FakeDeviceTokens(), { scheduled++ }) { 99 }
    }

    @Test
    fun testSupportedOnlyWithWritesFeature() = runTest {
        init()
        assertFalse(access.isSupported(server))
        sharingApi.features = listOf("writes-v1")
        assertTrue(access.isSupported(server))
    }

    @Test
    fun testAllowTellsTheServerAndStoresThePermission() = runTest {
        init()
        access.allow(share, friend)
        assertEquals(listOf("allow s1 fs-1"), writesApi.calls)
        assertEquals(ShareWriter(server, "s1", "fs-1", "bob-1", 99, 2), access.find(share, "fs-1"))
        assertEquals(1, scheduled)
    }

    @Test
    fun testNothingIsStoredIfTheServerRefuses() = runTest {
        init()
        writesApi.failure = SharingApiException(410, "friendship ended")
        assertFailsWith<SharingApiException> { access.allow(share, friend) }
        assertNull(access.find(share, "fs-1"))
        assertEquals(0, scheduled)
    }

    @Test
    fun testDaysBackStayBetweenTwoAndSeven() = runTest {
        init()
        access.allow(share, friend, 30)
        assertEquals(7, access.find(share, "fs-1")?.maxDaysBack)
        access.setMaxDaysBack(share, "fs-1", 1)
        assertEquals(2, access.find(share, "fs-1")?.maxDaysBack)
        access.setMaxDaysBack(share, "fs-2", 5)
        assertNull(access.find(share, "fs-2"), "changing the days allows nobody")
    }

    @Test
    fun testForbidRemovesThePermissionAlsoWithoutServer() = runTest {
        init()
        access.allow(share, friend)
        writesApi.failure = SharingApiException(null, "offline")
        assertFailsWith<SharingApiException> { access.forbid(share, "fs-1") }
        assertNull(access.find(share, "fs-1"))
    }

    @Test
    fun testEndingAShareForgetsItsWriters() = runTest {
        init()
        access.allow(share, friend)
        shares.markEnded(share.id)
        assertTrue(writers.findAll().isEmpty())

        access.allow(share, friend)
        shares.delete(share.id)
        assertTrue(writers.findAll().isEmpty())
    }

    @Test
    fun testRemovingAFriendshipIgnoresHowTheServerIsWritten() = runTest {
        init()
        writers.put(ShareWriter("https://Habits.example.com:443", "s1", "fs-1", "bob-1", 1))
        writers.put(ShareWriter(server, "s1", "fs-2", "anna-1", 1))
        writers.removeFriendship(server, "fs-1")
        assertEquals(listOf("fs-2"), writers.findAll().map { it.friendshipId })
    }
}

private class FakeWritesApi : WritesApi {
    val calls = mutableListOf<String>()
    var failure: SharingApiException? = null

    private fun record(call: String) {
        failure?.let { throw it }
        calls.add(call)
    }

    override suspend fun allowWrite(serverUrl: String, deviceToken: String, shareId: String, friendshipId: String) =
        record("allow $shareId $friendshipId")

    override suspend fun forbidWrite(serverUrl: String, deviceToken: String, shareId: String, friendshipId: String) =
        record("forbid $shareId $friendshipId")

    override suspend fun submitWriteRequest(
        serverUrl: String,
        sessionToken: String,
        shareId: String,
        request: WriteRequestUpload
    ): SentWriteRequest = error("not used")

    override suspend fun listSentWriteRequests(
        serverUrl: String,
        sessionToken: String,
        shareId: String
    ): List<SentWriteRequest> = error("not used")

    override suspend fun listPendingWriteRequests(serverUrl: String, deviceToken: String): List<PendingWriteRequest> =
        error("not used")

    override suspend fun acknowledgeWriteRequest(
        serverUrl: String,
        deviceToken: String,
        writeRequestId: String,
        ack: WriteAckUpload
    ) = error("not used")
}
