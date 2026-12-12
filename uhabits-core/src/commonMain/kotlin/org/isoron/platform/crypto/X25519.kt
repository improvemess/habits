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

/** X25519 key agreement (RFC 7748). */
object X25519 {
    const val KEY_BYTES = 32

    private val BASE_POINT = ByteArray(KEY_BYTES).also { it[0] = 9 }

    /** The public key for the 32-byte private key [privateKey]. */
    fun publicKey(privateKey: ByteArray): ByteArray = scalarMult(privateKey, BASE_POINT)

    /**
     * The shared secret of [privateKey] and [publicKey]. Callers must reject
     * an all-zero result (RFC 7748 section 6.1), see [isAllZero].
     */
    fun sharedSecret(privateKey: ByteArray, publicKey: ByteArray): ByteArray {
        require(publicKey.size == KEY_BYTES) { "A public key has $KEY_BYTES bytes" }
        return scalarMult(privateKey, publicKey)
    }

    fun isAllZero(bytes: ByteArray): Boolean {
        var acc = 0
        for (b in bytes) acc = acc or b.toInt()
        return acc == 0
    }

    private fun scalarMult(n: ByteArray, p: ByteArray): ByteArray {
        require(n.size == KEY_BYTES) { "A private key has $KEY_BYTES bytes" }
        val z = n.copyOf()
        z[31] = ((z[31].toInt() and 127) or 64).toByte()
        z[0] = (z[0].toInt() and 248).toByte()
        val x = Field25519.unpack(p)
        var a = Field25519.ONE
        var b = x.copyOf()
        var c = Field25519.ZERO
        var d = Field25519.ONE
        for (i in 254 downTo 0) {
            val r = (z[i shr 3].toInt() shr (i and 7)) and 1
            Field25519.select(a, b, r)
            Field25519.select(c, d, r)
            var e = Field25519.add(a, c)
            a = Field25519.sub(a, c)
            c = Field25519.add(b, d)
            b = Field25519.sub(b, d)
            d = Field25519.square(e)
            val f = Field25519.square(a)
            a = Field25519.mul(c, a)
            c = Field25519.mul(b, e)
            e = Field25519.add(a, c)
            a = Field25519.sub(a, c)
            b = Field25519.square(a)
            c = Field25519.sub(d, f)
            a = Field25519.mul(c, Field25519.CONSTANT_121665)
            a = Field25519.add(a, d)
            c = Field25519.mul(c, a)
            a = Field25519.mul(d, f)
            d = Field25519.mul(b, x)
            b = Field25519.square(e)
            Field25519.select(a, b, r)
            Field25519.select(c, d, r)
        }
        return Field25519.pack(Field25519.mul(a, Field25519.invert(c)))
    }
}
