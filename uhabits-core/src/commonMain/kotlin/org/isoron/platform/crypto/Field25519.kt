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

/**
 * Arithmetic in GF(2^255 - 19) with 16 limbs of 16 bits, ported from TweetNaCl
 * (public domain; Bernstein, van Gastel, Janssen, Lange, Schwabe, Smetsers).
 * Straight-line integer code without lookups that depend on secrets, shared by
 * [X25519] and [Ed25519]. Plain Kotlin so that it behaves the same on the JVM,
 * Android and JS, where the platform has no Curve25519 before API 33.
 */
internal object Field25519 {
    val ZERO: LongArray get() = LongArray(16)
    val ONE: LongArray get() = LongArray(16).also { it[0] = 1 }
    val CONSTANT_121665 = LongArray(16).also {
        it[0] = 0xDB41
        it[1] = 1
    }

    val D = longArrayOf(
        0x78a3, 0x1359, 0x4dca, 0x75eb, 0xd8ab, 0x4141, 0x0a4d, 0x0070,
        0xe898, 0x7779, 0x4079, 0x8cc7, 0xfe73, 0x2b6f, 0x6cee, 0x5203
    )
    val D2 = longArrayOf(
        0xf159, 0x26b2, 0x9b94, 0xebd6, 0xb156, 0x8283, 0x149a, 0x00e0,
        0xd130, 0xeef3, 0x80f2, 0x198e, 0xfce7, 0x56df, 0xd9dc, 0x2406
    )
    val BASE_X = longArrayOf(
        0xd51a, 0x8f25, 0x2d60, 0xc956, 0xa7b2, 0x9525, 0xc760, 0x692c,
        0xdc5c, 0xfdd6, 0xe231, 0xc0a4, 0x53fe, 0xcd6e, 0x36d3, 0x2169
    )
    val BASE_Y = longArrayOf(
        0x6658, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666,
        0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666
    )

    /** The square root of -1. */
    val SQRT_M1 = longArrayOf(
        0xa0b0, 0x4a0e, 0x1b27, 0xc4ee, 0xe478, 0xad2f, 0x1806, 0x2f43,
        0xd7a7, 0x3dfb, 0x0099, 0x2b4d, 0xdf0b, 0x4fc1, 0x2480, 0x2b83
    )

    fun copy(a: LongArray): LongArray = a.copyOf()

    fun carry(o: LongArray) {
        for (i in 0 until 16) {
            o[i] += 1L shl 16
            val c = o[i] shr 16
            o[(i + 1) * (if (i < 15) 1 else 0)] += c - 1 + 37 * (c - 1) * (if (i == 15) 1 else 0)
            o[i] -= c shl 16
        }
    }

    /** Swaps [p] and [q] if [b] is 1, in constant time. */
    fun select(p: LongArray, q: LongArray, b: Int) {
        val c = (b - 1).toLong().inv()
        for (i in 0 until 16) {
            val t = c and (p[i] xor q[i])
            p[i] = p[i] xor t
            q[i] = q[i] xor t
        }
    }

    fun pack(n: LongArray): ByteArray {
        val t = n.copyOf()
        carry(t)
        carry(t)
        carry(t)
        val m = LongArray(16)
        for (j in 0 until 2) {
            m[0] = t[0] - 0xffed
            for (i in 1 until 15) {
                m[i] = t[i] - 0xffff - ((m[i - 1] shr 16) and 1)
                m[i - 1] = m[i - 1] and 0xffff
            }
            m[15] = t[15] - 0x7fff - ((m[14] shr 16) and 1)
            val b = ((m[15] shr 16) and 1).toInt()
            m[14] = m[14] and 0xffff
            select(t, m, 1 - b)
        }
        val o = ByteArray(32)
        for (i in 0 until 16) {
            o[2 * i] = (t[i] and 0xff).toByte()
            o[2 * i + 1] = (t[i] shr 8).toByte()
        }
        return o
    }

    /** Reads 32 little-endian bytes; the top bit is ignored. */
    fun unpack(n: ByteArray): LongArray {
        val o = LongArray(16)
        for (i in 0 until 16) {
            o[i] = (n[2 * i].toLong() and 0xff) + ((n[2 * i + 1].toLong() and 0xff) shl 8)
        }
        o[15] = o[15] and 0x7fff
        return o
    }

    fun add(a: LongArray, b: LongArray): LongArray = LongArray(16) { a[it] + b[it] }

    fun sub(a: LongArray, b: LongArray): LongArray = LongArray(16) { a[it] - b[it] }

    fun mul(a: LongArray, b: LongArray): LongArray {
        val t = LongArray(31)
        for (i in 0 until 16) {
            for (j in 0 until 16) t[i + j] += a[i] * b[j]
        }
        for (i in 0 until 15) t[i] += 38 * t[i + 16]
        val o = LongArray(16) { t[it] }
        carry(o)
        carry(o)
        return o
    }

    fun square(a: LongArray): LongArray = mul(a, a)

    fun invert(i: LongArray): LongArray {
        var c = i.copyOf()
        for (a in 253 downTo 0) {
            c = square(c)
            if (a != 2 && a != 4) c = mul(c, i)
        }
        return c
    }

    /** i^((p - 5) / 8), used to take square roots. */
    fun pow2523(i: LongArray): LongArray {
        var c = i.copyOf()
        for (a in 250 downTo 0) {
            c = square(c)
            if (a != 1) c = mul(c, i)
        }
        return c
    }

    fun notEqual(a: LongArray, b: LongArray): Boolean = !pack(a).contentEquals(pack(b))

    /** The lowest bit of the canonical value. */
    fun parity(a: LongArray): Int = pack(a)[0].toInt() and 1
}
