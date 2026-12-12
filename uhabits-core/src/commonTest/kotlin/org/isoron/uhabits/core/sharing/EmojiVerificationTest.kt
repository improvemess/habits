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

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The `sas` vectors of habits-server, see [LinkLessSharingVectors]. */
class EmojiVerificationTest {
    private val sas = Json.parseToJsonElement(LinkLessSharingVectors.JSON).jsonObject.getValue("sas")

    private fun JsonElement.str(name: String) = jsonObject.getValue(name).jsonPrimitive.content
    private fun JsonElement.list(name: String) = jsonObject.getValue(name).jsonArray
    private fun JsonElement.ints(name: String) = list(name).map { it.jsonPrimitive.int }
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }

    private fun indices(vector: JsonElement) = EmojiVerification.indices(
        vector.str("server"),
        vector.str("code"),
        vector.str("issuerFingerprint"),
        vector.str("requesterFingerprint"),
        vector.str("issuerNonce"),
        vector.str("requesterNonce")
    )

    private fun commitment(vector: JsonElement) = EmojiVerification.commitment(
        vector.str("server"),
        vector.str("issuerFingerprint"),
        vector.str("issuerNonce")
    )

    @Test
    fun testCommitmentIndicesAndEmojis() {
        assertEquals(sas.str("commitment"), commitment(sas))
        assertEquals(sas.ints("indices"), indices(sas))
        val emojis = EmojiVerification.emojis(indices(sas))!!
        assertEquals(sas.list("ids").map { it.jsonPrimitive.content }, emojis.map { it.id })
        assertEquals(sas.list("emojis").map { it.jsonPrimitive.content }, emojis.map { it.emoji })
    }

    @Test
    fun testTheTableIsTheOneOfTheSpec() {
        val table = sas.list("emojiTable")
        assertEquals(64, EmojiVerification.TABLE.size)
        assertEquals(table.map { it.str("id") }, EmojiVerification.TABLE.map { it.id })
        assertEquals(table.map { it.str("emoji") }, EmojiVerification.TABLE.map { it.emoji })
    }

    @Test
    fun testOtherKeysOrValuesDoNotMatchTheCommitment() {
        for (vector in sas.list("commitmentMismatch")) {
            assertEquals(vector.str("commitment"), commitment(vector))
            assertNotEquals(sas.str("commitment"), commitment(vector))
        }
    }

    @Test
    fun testOtherInputsGiveOtherEmojis() {
        for (vector in sas.list("different")) assertEquals(vector.ints("indices"), indices(vector))
        for (vector in sas.list("bitExtraction")) {
            assertEquals(vector.ints("indices"), EmojiVerification.indicesOfDigest(hex(vector.str("digestHex"))))
        }
    }

    @Test
    fun testOnlyValuesOfTheRightShape() {
        assertTrue(EmojiVerification.isValue(EmojiVerification.newValue()))
        assertNotEquals(EmojiVerification.newValue(), EmojiVerification.newValue())
        assertFalse(EmojiVerification.isValue(null))
        assertFalse(EmojiVerification.isValue(sas.str("issuerNonce") + "A"))
        assertNull(EmojiVerification.emojis(listOf(1, 2, 3)))
        assertNull(EmojiVerification.emojis(List(7) { 64 }))
    }

    @Test
    fun testLinksCarrySas() {
        val links = sas.jsonObject.getValue("friendLinks")
        val server = sas.str("server")
        val code = sas.str("code")
        val fingerprint = sas.str("issuerFingerprint")
        assertEquals(links.str("habitsServerHosted"), FriendLinks.hosted(server, code, fingerprint, sas = true))
        assertEquals(links.str("customScheme"), FriendLinks.customScheme(server, code, fingerprint, sas = true))
        for (name in listOf("habitsServerHosted", "thirdPartyHosted", "customScheme")) {
            assertTrue(FriendLinks.parse(links.str(name)).sas, name)
        }
        assertFalse(FriendLinks.parse(FriendLinks.hosted(server, code, fingerprint)!!).sas)
    }
}
