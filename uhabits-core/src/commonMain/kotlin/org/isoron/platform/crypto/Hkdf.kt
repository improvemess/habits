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
package org.isoron.platform.crypto

/** HMAC-SHA-256 (RFC 2104). */
object HmacSha256 {
    fun mac(key: ByteArray, data: ByteArray): ByteArray {
        val block = Sha256.BLOCK_BYTES
        val k = (if (key.size > block) Sha256.hash(key) else key).copyOf(block)
        val inner = ByteArray(block) { (k[it].toInt() xor 0x36).toByte() }
        val outer = ByteArray(block) { (k[it].toInt() xor 0x5c).toByte() }
        return Sha256.hash(outer + Sha256.hash(inner + data))
    }
}

/** HKDF with SHA-256 (RFC 5869). */
object HkdfSha256 {
    private const val MAX_BLOCKS = 255

    fun derive(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val blocks = (length + Sha256.DIGEST_BYTES - 1) / Sha256.DIGEST_BYTES
        require(length > 0 && blocks <= MAX_BLOCKS) { "Invalid output length" }
        val prk = HmacSha256.mac(if (salt.isEmpty()) ByteArray(Sha256.DIGEST_BYTES) else salt, ikm)
        var previous = ByteArray(0)
        var okm = ByteArray(0)
        for (counter in 1..blocks) {
            previous = HmacSha256.mac(prk, previous + info + byteArrayOf(counter.toByte()))
            okm += previous
        }
        return okm.copyOf(length)
    }
}
