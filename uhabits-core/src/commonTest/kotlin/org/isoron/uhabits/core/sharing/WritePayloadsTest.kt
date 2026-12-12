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

import kotlinx.coroutines.test.runTest
import org.isoron.platform.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class WritePayloadsTest {
    private val requestId = "3f2a9c1e-7b4d-4e8a-9c2f-5a6b7c8d9e0f"
    private val createdAt = Instant.parse("2026-12-12T07:20:00.000Z")
    private val request = WriteRequest(
        requestId,
        "share-1",
        2,
        LocalDate(2026, 12, 12),
        WriteRequest.Op.SET,
        SharedEntry(SharedEntry.State.YES),
        createdAt,
        createdAt + 7.days,
        435
    )

    @Test
    fun testRequestRoundTrip() = runTest {
        val key = ShareKey.generate()
        val sealed = WritePayloads.sealRequest(key, request)
        assertEquals(request, WritePayloads.openRequest(key, "share-1", 2, requestId, sealed))
        val unknown = request.copy(entry = SharedEntry(SharedEntry.State.UNKNOWN), timeOfDay = null)
        assertEquals(unknown, WritePayloads.decodeRequest(WritePayloads.encodeRequest(unknown)))
    }

    @Test
    fun testRequestRules() {
        val yes = WritePayloads.encodeRequest(request)
        val broken = listOf(
            yes.replace("\"v\":1", "\"v\":2"),
            yes.replace(requestId, requestId.uppercase()),
            yes.replace("\"set\"", "\"add\""),
            yes.replace("\"set\"", "\"replace\""),
            yes.replace("\"YES\"", "\"SKIP\""),
            yes.replace("\"YES\"", "\"VALUE\""),
            yes.replace("\"YES\"", "\"VALUE\",\"value\":1000001"),
            yes.replace("\"YES\"", "\"NO\""),
            yes.replace("435", "1440"),
            yes.replace("2026-12-12\"", "2026-02-30\""),
            yes.replace("2026-12-19T07:20:00Z", (createdAt + 7.days + 1.seconds).toString()),
            yes.replace("2026-12-19T07:20:00Z", createdAt.toString()),
            "{}"
        )
        for (json in broken) assertFailsWith<SharePayloadException>(json) { WritePayloads.decodeRequest(json) }
    }

    @Test
    fun testTimesWithOffsetAndUnknownFields() {
        val json = WritePayloads.encodeRequest(request)
            .replace("2026-12-12T07:20:00Z", "2026-12-12T09:20:00+02:00")
            .replace("{", "{\"later\":true,")
        assertEquals(request, WritePayloads.decodeRequest(json))
    }

    @Test
    fun testAck() = runTest {
        val rejected = WriteAck(requestId, WriteAck.Status.REJECTED, WriteAck.Reason.DATE)
        val key = ShareKey.generate()
        val sealed = WritePayloads.sealAck(key, "share-1", 3, rejected)
        assertEquals(rejected, WritePayloads.openAck(key, "share-1", 3, requestId, sealed))
        val json = WritePayloads.encodeAck(rejected)
        assertEquals(WriteAck.Reason.OTHER, WritePayloads.decodeAck(json.replace("\"date\"", "\"new\"")).reason)
        assertFailsWith<SharePayloadException> { WritePayloads.decodeAck(json.replace("rejected", "applied")) }
        assertFailsWith<SharePayloadException> { WritePayloads.decodeAck(json.replace("rejected", "maybe")) }
    }
}
