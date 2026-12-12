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

import org.isoron.platform.crypto.Sha256
import org.isoron.platform.utils.secureRandomBytes

/**
 * One symbol of the emoji check. [id] is stable and names the translated word
 * (`sas_emoji_<id>` in the Android app), [emoji] is the glyph.
 */
data class SasEmoji(val id: String, val emoji: String)

/**
 * The emoji verification (short authentication string) of section 3.8 of
 * `docs/link-less-sharing.md`: the pure functions, byte-compatible with the
 * test vectors of habits-server. The client rules are in [FriendConnections].
 *
 * The table of 64 emojis (and their English and German names in the app) is the
 * SAS emoji table of the Matrix specification (matrix-org/matrix-spec,
 * `data-definitions/sas-emoji.json`), unmodified, Copyright The Matrix.org
 * Foundation C.I.C. and contributors, Apache License 2.0.
 */
object EmojiVerification {
    const val COUNT = 7
    private const val VALUE_BYTES = 32
    private val VALUE = Regex("^[A-Za-z0-9_-]{43}$")

    /** A fresh `rI` or `rR`: 32 random bytes as base64url. */
    fun newValue(): String = FriendCrypto.encode(secureRandomBytes(VALUE_BYTES))

    /** Whether [value] has the shape of a value or commitment; receivers reject any other. */
    fun isValue(value: String?): Boolean = value != null && VALUE.matches(value)

    /** The commitment `c` to [issuerNonce] and the issuer's keys. */
    fun commitment(serverUrl: String, issuerFingerprint: String, issuerNonce: String): String =
        FriendCrypto.encode(hash("sas-commit", canonical(serverUrl), issuerFingerprint, issuerNonce))

    /** The seven indices into [TABLE] both persons compare. */
    fun indices(
        serverUrl: String,
        code: String,
        issuerFingerprint: String,
        requesterFingerprint: String,
        issuerNonce: String,
        requesterNonce: String
    ): List<Int> = indicesOfDigest(
        hash("sas", canonical(serverUrl), code, issuerFingerprint, requesterFingerprint, issuerNonce, requesterNonce)
    )

    /** Seven 6-bit indices from the first 42 bits of [digest], most significant bit first. */
    fun indicesOfDigest(digest: ByteArray): List<Int> {
        var value = 0L
        for (i in 0 until 6) value = (value shl 8) or (digest[i].toLong() and 0xff)
        return List(COUNT) { ((value shr (42 - 6 * it)) and 63L).toInt() }
    }

    /** The emojis of stored [indices]; null if they are not seven numbers from 0 to 63. */
    fun emojis(indices: List<Int>): List<SasEmoji>? =
        indices.takeIf { list -> list.size == COUNT && list.all { it in TABLE.indices } }?.map { TABLE[it] }

    private fun canonical(serverUrl: String): String =
        FriendCrypto.canonicalServerUrl(serverUrl) ?: throw IllegalArgumentException("Invalid server URL")

    private fun hash(label: String, vararg fields: String): ByteArray =
        Sha256.hash((listOf("${FriendCrypto.PREFIX}:$label") + fields).joinToString("\n").encodeToByteArray())

    val TABLE: List<SasEmoji> = listOf(
        SasEmoji("dog", "\uD83D\uDC36"),
        SasEmoji("cat", "\uD83D\uDC31"),
        SasEmoji("lion", "\uD83E\uDD81"),
        SasEmoji("horse", "\uD83D\uDC0E"),
        SasEmoji("unicorn", "\uD83E\uDD84"),
        SasEmoji("pig", "\uD83D\uDC37"),
        SasEmoji("elephant", "\uD83D\uDC18"),
        SasEmoji("rabbit", "\uD83D\uDC30"),
        SasEmoji("panda", "\uD83D\uDC3C"),
        SasEmoji("rooster", "\uD83D\uDC13"),
        SasEmoji("penguin", "\uD83D\uDC27"),
        SasEmoji("turtle", "\uD83D\uDC22"),
        SasEmoji("fish", "\uD83D\uDC1F"),
        SasEmoji("octopus", "\uD83D\uDC19"),
        SasEmoji("butterfly", "\uD83E\uDD8B"),
        SasEmoji("flower", "\uD83C\uDF37"),
        SasEmoji("tree", "\uD83C\uDF33"),
        SasEmoji("cactus", "\uD83C\uDF35"),
        SasEmoji("mushroom", "\uD83C\uDF44"),
        SasEmoji("globe", "\uD83C\uDF0F"),
        SasEmoji("moon", "\uD83C\uDF19"),
        SasEmoji("cloud", "\u2601\uFE0F"),
        SasEmoji("fire", "\uD83D\uDD25"),
        SasEmoji("banana", "\uD83C\uDF4C"),
        SasEmoji("apple", "\uD83C\uDF4E"),
        SasEmoji("strawberry", "\uD83C\uDF53"),
        SasEmoji("corn", "\uD83C\uDF3D"),
        SasEmoji("pizza", "\uD83C\uDF55"),
        SasEmoji("cake", "\uD83C\uDF82"),
        SasEmoji("heart", "\u2764\uFE0F"),
        SasEmoji("smiley", "\uD83D\uDE00"),
        SasEmoji("robot", "\uD83E\uDD16"),
        SasEmoji("hat", "\uD83C\uDFA9"),
        SasEmoji("glasses", "\uD83D\uDC53"),
        SasEmoji("spanner", "\uD83D\uDD27"),
        SasEmoji("santa", "\uD83C\uDF85"),
        SasEmoji("thumbs_up", "\uD83D\uDC4D"),
        SasEmoji("umbrella", "\u2602\uFE0F"),
        SasEmoji("hourglass", "\u231B"),
        SasEmoji("clock", "\u23F0"),
        SasEmoji("gift", "\uD83C\uDF81"),
        SasEmoji("light_bulb", "\uD83D\uDCA1"),
        SasEmoji("book", "\uD83D\uDCD5"),
        SasEmoji("pencil", "\u270F\uFE0F"),
        SasEmoji("paperclip", "\uD83D\uDCCE"),
        SasEmoji("scissors", "\u2702\uFE0F"),
        SasEmoji("lock", "\uD83D\uDD12"),
        SasEmoji("key", "\uD83D\uDD11"),
        SasEmoji("hammer", "\uD83D\uDD28"),
        SasEmoji("telephone", "\u260E\uFE0F"),
        SasEmoji("flag", "\uD83C\uDFC1"),
        SasEmoji("train", "\uD83D\uDE82"),
        SasEmoji("bicycle", "\uD83D\uDEB2"),
        SasEmoji("aeroplane", "\u2708\uFE0F"),
        SasEmoji("rocket", "\uD83D\uDE80"),
        SasEmoji("trophy", "\uD83C\uDFC6"),
        SasEmoji("ball", "\u26BD"),
        SasEmoji("guitar", "\uD83C\uDFB8"),
        SasEmoji("trumpet", "\uD83C\uDFBA"),
        SasEmoji("bell", "\uD83D\uDD14"),
        SasEmoji("anchor", "\u2693"),
        SasEmoji("headphones", "\uD83C\uDFA7"),
        SasEmoji("folder", "\uD83D\uDCC1"),
        SasEmoji("pin", "\uD83D\uDCCC")
    )
}
