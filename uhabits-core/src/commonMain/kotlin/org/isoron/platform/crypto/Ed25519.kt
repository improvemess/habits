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
 * Ed25519 signatures (RFC 8032), ported from TweetNaCl (public domain). Keys
 * are the raw 32-byte values; a private key is the 32-byte seed.
 */
object Ed25519 {
    const val KEY_BYTES = 32
    const val SIGNATURE_BYTES = 64

    /** The group order, little-endian. */
    private val L = longArrayOf(
        0xed, 0xd3, 0xf5, 0x5c, 0x1a, 0x63, 0x12, 0x58, 0xd6, 0x9c, 0xf7, 0xa2, 0xde, 0xf9, 0xde, 0x14,
        0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x10
    )

    /** A point in extended coordinates (X, Y, Z, T). */
    private class Point(val c: Array<LongArray>) {
        fun copy() = Point(Array(4) { c[it].copyOf() })
    }

    /** The public key of the 32-byte [seed]. */
    fun publicKey(seed: ByteArray): ByteArray {
        require(seed.size == KEY_BYTES) { "A private key has $KEY_BYTES bytes" }
        return pack(scalarBase(expand(seed)))
    }

    /** The detached 64-byte signature of [message]. */
    fun sign(seed: ByteArray, message: ByteArray): ByteArray {
        require(seed.size == KEY_BYTES) { "A private key has $KEY_BYTES bytes" }
        val d = Sha512.hash(seed)
        val a = clamp(d.copyOf(32))
        val publicKey = pack(scalarBase(a))
        val r = reduce(Sha512.hash(d.copyOfRange(32, 64) + message))
        val rPoint = pack(scalarBase(r))
        val h = reduce(Sha512.hash(rPoint + publicKey + message))
        val x = LongArray(64)
        for (i in 0 until 32) x[i] = r[i].toLong() and 0xff
        for (i in 0 until 32) {
            for (j in 0 until 32) x[i + j] += (h[i].toLong() and 0xff) * (a[j].toLong() and 0xff)
        }
        return rPoint + modL(x)
    }

    /** Whether [signature] is a valid signature of [message] by [publicKey]. Never throws. */
    fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        if (publicKey.size != KEY_BYTES || signature.size != SIGNATURE_BYTES) return false
        val s = signature.copyOfRange(32, 64)
        if (!isBelowL(s)) return false
        val q = unpackNegated(publicKey) ?: return false
        val h = reduce(Sha512.hash(signature.copyOfRange(0, 32) + publicKey + message))
        val p = scalarMult(q, h)
        add(p, scalarBase(s))
        return pack(p).contentEquals(signature.copyOfRange(0, 32))
    }

    private fun expand(seed: ByteArray): ByteArray = clamp(Sha512.hash(seed).copyOf(32))

    private fun clamp(d: ByteArray): ByteArray {
        d[0] = (d[0].toInt() and 248).toByte()
        d[31] = ((d[31].toInt() and 127) or 64).toByte()
        return d
    }

    /** Whether the little-endian number [s] is smaller than the group order. */
    private fun isBelowL(s: ByteArray): Boolean {
        for (i in 31 downTo 0) {
            val a = s[i].toInt() and 0xff
            val b = L[i].toInt()
            if (a < b) return true
            if (a > b) return false
        }
        return false
    }

    private fun add(p: Point, q: Point) {
        val f = Field25519
        val a0 = f.mul(f.sub(p.c[1], p.c[0]), f.sub(q.c[1], q.c[0]))
        val b0 = f.mul(f.add(p.c[0], p.c[1]), f.add(q.c[0], q.c[1]))
        val c0 = f.mul(f.mul(p.c[3], q.c[3]), f.D2)
        val d0 = f.mul(p.c[2], q.c[2])
        val d = f.add(d0, d0)
        val e = f.sub(b0, a0)
        val ff = f.sub(d, c0)
        val g = f.add(d, c0)
        val h = f.add(b0, a0)
        p.c[0] = f.mul(e, ff)
        p.c[1] = f.mul(h, g)
        p.c[2] = f.mul(g, ff)
        p.c[3] = f.mul(e, h)
    }

    private fun cswap(p: Point, q: Point, b: Int) {
        for (i in 0 until 4) Field25519.select(p.c[i], q.c[i], b)
    }

    private fun pack(p: Point): ByteArray {
        val zi = Field25519.invert(p.c[2])
        val tx = Field25519.mul(p.c[0], zi)
        val ty = Field25519.mul(p.c[1], zi)
        val r = Field25519.pack(ty)
        r[31] = (r[31].toInt() xor (Field25519.parity(tx) shl 7)).toByte()
        return r
    }

    private fun scalarMult(q0: Point, s: ByteArray): Point {
        val q = q0.copy()
        val p = Point(arrayOf(Field25519.ZERO, Field25519.ONE, Field25519.ONE, Field25519.ZERO))
        for (i in 255 downTo 0) {
            val b = (s[i / 8].toInt() shr (i and 7)) and 1
            cswap(p, q, b)
            add(q, p)
            add(p, p)
            cswap(p, q, b)
        }
        return p
    }

    private fun scalarBase(s: ByteArray): Point {
        val q = Point(
            arrayOf(
                Field25519.BASE_X.copyOf(),
                Field25519.BASE_Y.copyOf(),
                Field25519.ONE,
                Field25519.mul(Field25519.BASE_X, Field25519.BASE_Y)
            )
        )
        return scalarMult(q, s)
    }

    /** Decodes [p] and returns the negated point, or null if it is not on the curve. */
    private fun unpackNegated(p: ByteArray): Point? {
        val f = Field25519
        val r2 = f.ONE
        val r1 = f.unpack(p)
        val num0 = f.square(r1)
        val den0 = f.mul(num0, f.D)
        val num = f.sub(num0, r2)
        val den = f.add(r2, den0)
        val den2 = f.square(den)
        val den4 = f.square(den2)
        val den6 = f.mul(den4, den2)
        var t = f.mul(f.mul(den6, num), den)
        t = f.pow2523(t)
        t = f.mul(f.mul(f.mul(t, num), den), den)
        var r0 = f.mul(t, den)
        var chk = f.mul(f.square(r0), den)
        if (f.notEqual(chk, num)) r0 = f.mul(r0, f.SQRT_M1)
        chk = f.mul(f.square(r0), den)
        if (f.notEqual(chk, num)) return null
        if (f.parity(r0) == ((p[31].toInt() shr 7) and 1)) r0 = f.sub(f.ZERO, r0)
        return Point(arrayOf(r0, r1, r2, f.mul(r0, r1)))
    }

    /** Reduces the 64-byte little-endian number [r] modulo the group order. */
    private fun reduce(r: ByteArray): ByteArray {
        val x = LongArray(64) { r[it].toLong() and 0xff }
        return modL(x)
    }

    private fun modL(x: LongArray): ByteArray {
        var carry = 0L
        for (i in 63 downTo 32) {
            carry = 0
            var j = i - 32
            while (j < i - 12) {
                x[j] += carry - 16 * x[i] * L[j - (i - 32)]
                carry = (x[j] + 128) shr 8
                x[j] -= carry shl 8
                j++
            }
            x[j] += carry
            x[i] = 0
        }
        carry = 0
        for (j in 0 until 32) {
            x[j] += carry - (x[31] shr 4) * L[j]
            carry = x[j] shr 8
            x[j] = x[j] and 255
        }
        for (j in 0 until 32) x[j] -= carry * L[j]
        val out = ByteArray(32)
        for (i in 0 until 32) {
            x[i + 1] += x[i] shr 8
            out[i] = (x[i] and 255).toByte()
        }
        return out
    }
}
