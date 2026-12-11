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

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The expected values were produced independently with Node's `crypto`
 * (createHash, createHmac, hkdfSync, diffieHellman, sign) on inputs of the
 * pattern `byte i = (7 * i + 3) mod 256`, so that every platform is checked
 * against a standard implementation, not only against itself.
 */
class CryptoPrimitivesTest {
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }

    private fun ByteArray.toHexString() = joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    private fun pattern(n: Int) = ByteArray(n) { (it * 7 + 3).toByte() }

    private val sha256 = listOf(
        0 to "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
        1 to "084fed08b978af4d7d196a7446a86b58009e636b611db16211b65a9aadff29c5",
        3 to "6ab0dba1f4f1dfbb37b4f9eeb092c09fca4900ad32bdcd147d8dde35d6c87c35",
        55 to "e7313d333c272e639f790978283f9eb392e843d0f29b7016828bb1daa4aac70b",
        56 to "4324d65f3c103567f5589c710bc08f8523f929a9272e3af36fc968e52abc6c27",
        63 to "81c80242132f230c3bd41b3e63bbcff16107339549214a99614ff26664625055",
        64 to "39e3d7b6b5d075d37d053ad89b24b41bef4f3c29760c84447cab3f3be1882241",
        65 to "aacca6ff74fdbb296d165a45cecfa04e5127bc008770fbbdd48006f2d2fae95e",
        111 to "67d9492e628fd376e0b2efec8ca2b99b123e202cf620deb270728df979b2f73e",
        112 to "96b928cff8528dbb99602c709a65b846cb6467acb8b722f0d758e4dc27bfc508",
        127 to "a8d23e75d936f303d248888d9b165ee543f4cbafcad3c9dd2a79bd84faa11d07",
        128 to "d2742f1f4ac6bb7ca2b239ee18402ba8b3f9f8e652d2a72973c2b9ba11c08cf6",
        200 to "2c7e18c942ef065b526a2d4e5546283749cd3ddfb51d8fc71f42717363685f46"
    )

    private val sha512 = listOf(
        0 to "cf83e1357eefb8bdf1542850d66d8007d620e4050b5715dc83f4a921d36ce9ce47d0d13c5d85f2b0ff8318d2877eec2f63b931bd47417a81a538327af927da3e",
        1 to "e45bf5817ddf94aa2f7a407071f0eedc6beb98f768b4cd33d1176d44d1563a45a5d7212290eb7670c6786b13591aedac86478993895e8b24e612014abaa6ba04",
        3 to "8853167ab14c043919981a6409307ef68b5b726f4b80dcab259daa24b7cabcb8b4bbfd3e2e36ed98465059661f672e6529cdcc673e7eabfa78dd3186745b112a",
        55 to "14fd424b1fcadee624da946ab03f7e1def7c0d6e00f689594319881a26ff30b875ba4c622ac13100c8cc784c9c2eb23159aecbb4a02e3999062f551193e2b256",
        56 to "480fa85be41ef55a41208ca28ffc8743c91cf7d24758defe6f95bfb16de614fc86b701034896b047dd571de4318853d80e0809df162f1752cb26da6ddb94a0dd",
        63 to "ecd42a703a4e93e163d60d55e3785b1a763838b0351bc2e6f7c94b4bfb24f9aa15da5d744ebcebe11f0fc4315d45ba3a047b6e60e07448357f2795bf34b73502",
        64 to "8f3cc30b3fb5bf963688a46488249248ac2c67f0f85a145233c6c1e3c16dcd1df634c07d1d31da02576f65b9cf64e1c3fdb318b689b8a14e2e9552bcf30fb133",
        65 to "22050d1b2c5bd016c4b04c3e84f513ffbbbc057f83dc9ab196fee6684e5ee19d98b84c6538b3c5e1fc67dbc484e9d0a198254e41d0fa0cf5106991e106632419",
        111 to "68cffa6d0d76f309c9ce0d35280939f8e25990c43b7b086ccdf709be35b07d4ddba599541ff2b1c19d34ea49aeafb9659adb7ac3c0b078bb30a22d57fc6687ef",
        112 to "d0865c524d1dddf7c23b799c413f5adcd7caefd3f66a9b49750ec81066012c25a8bcf94ddea6dc525691673097ca40e0101e897fc97218cfdb0704084e2bef4b",
        127 to "e0b6a20f1c0c88970a9340152cd5a1c1ecf3d3b8de55102741879438079473540133b812706e5dbec322c8c9523b6fc8c6d16ee626e87ad5fe3d2916afedc369",
        128 to "99b16f17aa0b969a5b8f08f367719d516e330ccd2660b6f0688ec031dbc783de50a1cd185a2568dba75070a2403d17d4741d163578515dfd2ff756ddfe4d47b1",
        200 to "cca3c0276046ef9f2897bdfc3ec330f77f4959914b1462bd581b232ddb3e9aa98acf5f5a2b21c7f49d2e43721daa61a2b5cee6af6052dfeb766e66ddb0d1719c"
    )

    private val hmacs = listOf(
        Triple(20, 50, "8a7d0e0ddb07cd3d80f30cee3e4e2258bbe0a6382d6d9bd1ead3b6b9fa45e6b8"),
        Triple(100, 10, "2e02b50a28c80caad5a297099ff4c5cb40ae3fe00c3c69624a8832951f115382"),
        Triple(64, 64, "5bc06492d41dfdf3ad044ed4121556b97ae51ec46d854c9b92bc4ed5e28cd68a"),
        Triple(65, 0, "34bb3ae87adcec2d42a585be6634ffec56e8cf0caac667a4e398ee1e46015c15")
    )

    private val hkdfs = listOf(
        listOf(32, 64, 10, 32) to "081d63f4bbe5cfd3b3a60f31465c7095cbde6dd244de662429f86efc903d7ad7",
        listOf(22, 0, 0, 42) to "0749763cda1f95ff487ca314d310929688250460e55caf912b05b4066869dbda7b253c79283b142d7c36",
        listOf(32, 32, 20, 100) to "c91cfcd6813932ac4740c15f9d81730c37602b3c42f7e1d1ac04a6611054f89fe00ceb5c0c71d7cde155e69e16a6d9d881bd2f1f3ca040e9d2d225736642344d5618e30db2bfd5ed34e8492000f53d5a3f4dc3707321cf1ca0ed0556b422a916469395a6"
    )

    private val x25519 = listOf(
        listOf("0104070a0d101316191c1f2225282b2e3134373a3d404346494c4f5255585b5e", "c37077fb432d19c51d6a8c6fdf9dbf06f8471cf12edb1cadab76aeac29917a1e", "01060b10151a1f24292e33383d42474c51565b60656a6f74797e83888d92979c", "2a101b2b0020454dc7a46e04cd0c087ae165c2b8f19dbb3ff076dcb20e2cd841", "6f76d8028ab8822b9adac0e0ab5a017db41e3100689f49451ca18f3049286a49"),
        listOf("01060b10151a1f24292e33383d42474c51565b60656a6f74797e83888d92979c", "2a101b2b0020454dc7a46e04cd0c087ae165c2b8f19dbb3ff076dcb20e2cd841", "01080f161d242b323940474e555c636a71787f868d949ba2a9b0b7bec5ccd3da", "c8feca81be196cdf2cadeabf13c4903d7632dce4955aa68b6e5d9adef54e2616", "f3914284452ffc5d7c14b3076ff24f417b2640a241ef270730d68a8b3586b42a"),
        listOf("010c17222d38434e59646f7a85909ba6b1bcc7d2dde8f3fe09141f2a35404b56", "23941b97e84e5f29e8b6ed718a13490799dfcd78886cce935bfadecefde71c5b", "010e1b2835424f5c697683909daab7c4d1deebf805121f2c394653606d7a8794", "3c58087c24435f33eaa89fc528d5b10c31953d353ee3b3b1e4c9254ad98a814d", "8422e53ef5a873576cef3b2c8c3e804ec42232745ddc172b0f165cb275a9782d")
    )

    private val ed25519 = listOf(
        listOf("010e1b2835424f5c697683909daab7c4d1deebf805121f2c394653606d7a8794", "098f9f3908b407db2cbfb61df028acc52d5f8da74a9d7e03ab9c2f8656f6a9f0", "0", "b98a24ca1ed6b9ba12031e6e0192ad33f61f07ddfb5957335f6f73e3311df537405df18dcc0a5fd1da959e1d3fa829b271fb8867ec09374f943290e109390b07"),
        listOf("010f1d2b39475563717f8d9ba9b7c5d3e1effd0b19273543515f6d7b8997a5b3", "d6a48f4080a45765423db6a52b21c9c2425c9e78c2474debf38c6386d96f8258", "1", "b363952d28b0296f7fbe372da3979509f4328c737480e65e440fa35f29148cd589e8546651924f4c65659735218a4837c260b9b1702c9bca1c7bfddc2521a20d"),
        listOf("01101f2e3d4c5b6a798897a6b5c4d3e2f1000f1e2d3c4b5a69788796a5b4c3d2", "e31bd967dcc42319072892d296b3223ec3eb0b6eb41e211fa4356d3c91240770", "10", "adb0b389201758e61a7b32c9393ee0811424dc9fde3c8891fffa2e2459cc1f879d84e5c12486c33d237495c0c6b9db9a82b9fdba184aa6d1432caed1f9ff5403"),
        listOf("01112131415161718191a1b1c1d1e1f101112131415161718191a1b1c1d1e1f1", "f122dd6f6dd95b56895394497be073abb2eaef21a54d7f1075fc0afa8b81e1f0", "100", "d869da5ba61221c55607fc246ba541243cc2ffa08c7187e980625d66d78d18deb244b67758f35029e263e6c1f3360fe1cc646c2a5fba19d96b2786cef40a610c"),
        listOf("0112233445566778899aabbccddeef00112233445566778899aabbccddeeff10", "04f2cf618b79b4337ceaecec00405b5dc403bb5dceaf92c50ffc7eeba06c80e5", "1000", "bc8816b7d3cefc6eac20ff9682e7a22c989a2e106614207afce87202f81110264671d5b5b0dff9dcfe3c0e726dff396f1584edf374cdacc31efaf9867283a30e")
    )

    @Test
    fun testSha256() {
        for ((n, expected) in sha256) assertEquals(expected, Sha256.hash(pattern(n)).toHexString(), "length $n")
    }

    @Test
    fun testSha512() {
        for ((n, expected) in sha512) assertEquals(expected, Sha512.hash(pattern(n)).toHexString(), "length $n")
    }

    @Test
    fun testHmacSha256() {
        for ((k, d, expected) in hmacs) {
            assertEquals(expected, HmacSha256.mac(pattern(k), pattern(d)).toHexString(), "key $k data $d")
        }
    }

    @Test
    fun testHkdfSha256() {
        for ((args, expected) in hkdfs) {
            val (a, b, c, length) = args
            assertEquals(expected, HkdfSha256.derive(pattern(a), pattern(b), pattern(c), length).toHexString())
        }
    }

    @Test
    fun testHkdfRejectsEmptyOutput() {
        assertFailsWith<IllegalArgumentException> { HkdfSha256.derive(pattern(1), pattern(1), pattern(1), 0) }
    }

    @Test
    fun testX25519PublicKeysAndSharedSecret() {
        for ((a, pa, b, pb, shared) in x25519) {
            assertEquals(pa, X25519.publicKey(hex(a)).toHexString())
            assertEquals(pb, X25519.publicKey(hex(b)).toHexString())
            assertEquals(shared, X25519.sharedSecret(hex(a), hex(pb)).toHexString())
            assertEquals(shared, X25519.sharedSecret(hex(b), hex(pa)).toHexString())
        }
    }

    @Test
    fun testX25519DetectsAllZeroSharedSecret() {
        val lowOrderPoint = ByteArray(32)
        val shared = X25519.sharedSecret(hex(x25519[0][0]), lowOrderPoint)
        assertTrue(X25519.isAllZero(shared))
        assertFalse(X25519.isAllZero(hex(x25519[0][4])))
    }

    @Test
    fun testEd25519PublicKeyAndSignature() {
        for ((seed, pub, n, sig) in ed25519) {
            assertEquals(pub, Ed25519.publicKey(hex(seed)).toHexString())
            // Ed25519 is deterministic, so the signature equals Node's byte for byte.
            assertEquals(sig, Ed25519.sign(hex(seed), pattern(n.toInt())).toHexString(), "message length $n")
            assertTrue(Ed25519.verify(hex(pub), pattern(n.toInt()), hex(sig)))
        }
    }

    @Test
    fun testEd25519RejectsWrongMessageKeyAndSignature() {
        val (seed, pub, n, sig) = ed25519[2]
        val message = pattern(n.toInt())
        assertFalse(Ed25519.verify(hex(pub), message + 1.toByte(), hex(sig)))
        assertFalse(Ed25519.verify(hex(ed25519[3][1]), message, hex(sig)))
        val flipped = hex(sig).also { it[10] = (it[10].toInt() xor 1).toByte() }
        assertFalse(Ed25519.verify(hex(pub), message, flipped))
        val flippedS = hex(sig).also { it[40] = (it[40].toInt() xor 1).toByte() }
        assertFalse(Ed25519.verify(hex(pub), message, flippedS))
        assertFalse(Ed25519.verify(hex(pub), message, hex(sig).copyOf(63)))
        assertFalse(Ed25519.verify(hex(pub).copyOf(31), message, hex(sig)))
        assertContentEquals(hex(sig), Ed25519.sign(hex(seed), message))
    }

    @Test
    fun testEd25519RejectsNonCanonicalS() {
        val (_, pub, n, sig) = ed25519[1]
        // S + L is the same scalar but not canonical: strict verifiers refuse it.
        val l = hex("edd3f55c1a631258d69cf7a2def9de1400000000000000000000000000000010")
        val signature = hex(sig)
        var carry = 0
        for (i in 0 until 32) {
            val sum = (signature[32 + i].toInt() and 0xff) + (l[i].toInt() and 0xff) + carry
            signature[32 + i] = sum.toByte()
            carry = sum shr 8
        }
        assertFalse(Ed25519.verify(hex(pub), pattern(n.toInt()), signature))
    }
}
