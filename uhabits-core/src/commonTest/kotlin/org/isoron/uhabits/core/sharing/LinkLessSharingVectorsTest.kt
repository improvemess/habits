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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.isoron.platform.crypto.AesGcm
import org.isoron.platform.crypto.AesGcmException
import org.isoron.platform.crypto.HkdfSha256
import org.isoron.platform.crypto.X25519
import org.isoron.platform.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Runs the test vectors of the link-less sharing spec (habits-server,
 * `docs/link-less-sharing-vectors.json`, copied in [LinkLessSharingVectors])
 * against our own implementation: fingerprints, the grant seal with every
 * intermediate value, the six negative grant cases, the sender signature, the
 * challenge and registration signatures, the endorsement, and write requests and
 * acknowledgements with their negative cases. The implementation must pass them
 * before a release.
 */
class LinkLessSharingVectorsTest {
    private val root: JsonObject = Json.parseToJsonElement(LinkLessSharingVectors.JSON).jsonObject

    private fun JsonElement.obj(name: String): JsonObject = jsonObject.getValue(name).jsonObject
    private fun JsonElement.str(name: String): String = jsonObject.getValue(name).jsonPrimitive.content
    private fun JsonElement.array(name: String): JsonArray = jsonObject.getValue(name).jsonArray

    private fun JsonElement.revision(): Int = jsonObject.getValue("keyRevision").jsonPrimitive.int

    private fun b64(text: String): ByteArray = requireNotNull(FriendCrypto.decodeOrNull(text)) { "not base64url: $text" }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }

    private fun ByteArray.toHexString() = joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    private fun identity(name: String): IdentityKeys {
        val keys = root.obj("keys").obj(name)
        return IdentityKeys(b64(keys.obj("x25519").str("privateKey")), b64(keys.obj("ed25519").str("privateKey")))
    }

    private val sharer get() = identity("sharer")
    private val recipient get() = identity("recipient")
    private val device2 get() = identity("recipientDevice2")
    private val grantVector get() = root.obj("grant")
    private val shareKey get() = ShareKey(hex(grantVector.str("shareKeyHex")))

    @Test
    fun testPublicKeysDerivedFromPrivateKeys() {
        val keys = root.obj("keys")
        for (name in listOf("sharer", "recipient", "recipientDevice2")) {
            val pair = keys.obj(name)
            assertEquals(pair.obj("x25519").str("publicKey"), identity(name).x25519PublicKeyEncoded, name)
            assertEquals(pair.obj("ed25519").str("publicKey"), identity(name).ed25519PublicKeyEncoded, name)
        }
        val ephemeral = keys.obj("grantEphemeral").obj("x25519")
        assertEquals(
            ephemeral.str("publicKey"),
            FriendCrypto.encode(X25519.publicKey(b64(ephemeral.str("privateKey"))))
        )
    }

    @Test
    fun testFingerprints() {
        for (case in root.obj("fingerprint").array("cases")) {
            val canonical = FriendCrypto.fingerprintOfEncoded(case.str("x25519PublicKey"), case.str("ed25519PublicKey"))
            assertEquals(case.str("canonical"), canonical, case.str("name"))
            assertEquals(case.str("display"), FriendCrypto.displayFingerprint(case.str("canonical")))
            assertEquals(case.str("canonical"), FriendCrypto.parseFingerprint(case.str("display")))
        }
        val first = root.obj("fingerprint").array("cases")[1] // the recipient, as in the generator
        val swapped = FriendCrypto.fingerprintOfEncoded(first.str("ed25519PublicKey"), first.str("x25519PublicKey"))
        assertEquals(root.obj("fingerprint").str("swappedKeyOrderCanonical"), swapped)
    }

    @Test
    fun testIdentityKeysFingerprintMatchesVector() {
        val expected = root.obj("fingerprint").array("cases").associate { it.str("name") to it.str("canonical") }
        assertEquals(expected.getValue("sharer"), sharer.fingerprint)
        assertEquals(expected.getValue("recipient"), recipient.fingerprint)
        assertEquals(expected.getValue("recipientDevice2"), device2.fingerprint)
    }

    @Test
    fun testGrantIntermediateValues() = runTest {
        val g = grantVector
        val ephemeralPrivate = b64(root.obj("keys").obj("grantEphemeral").obj("x25519").str("privateKey"))
        val recipientPublic = b64(g.str("recipientX25519PublicKey"))
        val shared = X25519.sharedSecret(ephemeralPrivate, recipientPublic)
        assertEquals(g.str("sharedSecretHex"), shared.toHexString())
        val ephemeralPublic = b64(g.str("ephemeralPublicKey"))
        val hkdf = g.obj("hkdf")
        assertEquals(hkdf.str("saltHex"), (ephemeralPublic + recipientPublic).toHexString())
        val wrapKey = HkdfSha256.derive(shared, hex(hkdf.str("saltHex")), hkdf.str("info").encodeToByteArray(), 32)
        assertEquals(g.str("wrapKeyHex"), wrapKey.toHexString())
        assertEquals(
            g.str("aad"),
            FriendCrypto.grantAad(g.str("shareId"), g.revision(), g.str("recipientFingerprint"))
        )
        val sealed = AesGcm.encrypt(wrapKey, hex(g.str("nonceHex")), shareKey.toByteArray(), g.str("aad").encodeToByteArray())
        assertEquals(g.str("ciphertextHex") + g.str("tagHex"), sealed.toHexString())
    }

    @Test
    fun testSealGrantMatchesVector() = runTest {
        val g = grantVector
        val sealed = FriendCrypto.sealGrant(
            shareKey,
            g.str("shareId"),
            g.revision(),
            b64(g.str("recipientX25519PublicKey")),
            g.str("recipientFingerprint"),
            b64(root.obj("keys").obj("grantEphemeral").obj("x25519").str("privateKey")),
            hex(g.str("nonceHex"))
        )
        assertEquals(g.str("grant"), sealed)
        assertTrue(FriendCrypto.isGrantShape(sealed))
    }

    @Test
    fun testOpenGrantMatchesVector() = runTest {
        val g = grantVector
        val key = FriendCrypto.openGrant(g.str("grant"), g.str("shareId"), g.revision(), recipient)
        assertEquals(shareKey, key)
    }

    @Test
    fun testSealAndOpenRoundTripWithFreshRandomness() = runTest {
        val g = grantVector
        val revision = g.revision()
        val key = ShareKey.generate()
        val first = FriendCrypto.sealGrant(key, g.str("shareId"), revision, recipient.x25519PublicKey, recipient.fingerprint)
        val second = FriendCrypto.sealGrant(key, g.str("shareId"), revision, recipient.x25519PublicKey, recipient.fingerprint)
        assertTrue(first != second, "every grant uses a fresh ephemeral key and nonce")
        assertEquals(key, FriendCrypto.openGrant(first, g.str("shareId"), revision, recipient))
        assertFailsWith<GrantUnsealException> { FriendCrypto.openGrant(first, g.str("shareId"), revision, device2) }
    }

    @Test
    fun testNegativeGrantCases() = runTest {
        val g = grantVector
        val shareId = g.str("shareId")
        val revision = g.revision()
        val cases = g.array("negative").associateBy { it.str("name") }
        assertEquals(6, cases.size)
        for (case in cases.values) assertEquals("fails", case.str("unsealed"), case.str("name"))

        // Wrong revision or share id: the AAD of the inbox item differs.
        assertFailsWith<GrantUnsealException> {
            FriendCrypto.openGrant(g.str("grant"), shareId, revision + 1, recipient)
        }
        assertFailsWith<GrantUnsealException> {
            FriendCrypto.openGrant(g.str("grant"), "00000000-0000-4000-8000-000000000000", revision, recipient)
        }
        // Another device's private key, tampered ciphertext, unknown version.
        val other = cases.getValue("grant opened with the private key of another device")
        assertEquals(device2.x25519PublicKeyEncoded, FriendCrypto.encode(X25519.publicKey(b64(other.str("recipientPrivateKey")))))
        assertFailsWith<GrantUnsealException> { FriendCrypto.openGrant(other.str("grant"), shareId, revision, device2) }
        val flipped = cases.getValue("one flipped bit in the ciphertext")
        assertFailsWith<GrantUnsealException> { FriendCrypto.openGrant(flipped.str("grant"), shareId, revision, recipient) }
        val version = cases.getValue("wrong version prefix")
        assertFailsWith<GrantUnsealException> { FriendCrypto.openGrant(version.str("grant"), shareId, revision, recipient) }

        // A grant sealed for another device's fingerprint: the AAD of the vector fails with the right key.
        val otherDevice = cases.getValue("grant addressed to another device (AAD carries the other device fingerprint)")
        assertEquals(
            FriendCrypto.grantAad(shareId, revision, device2.fingerprint),
            otherDevice.str("aad")
        )
        val grant = b64(g.str("grant").removePrefix("g1."))
        val wrapKey = HkdfSha256.derive(
            recipient.agree(grant.copyOfRange(0, 32)),
            grant.copyOfRange(0, 32) + recipient.x25519PublicKey,
            "improvemess-habits-share:v1:grant:key".encodeToByteArray(),
            32
        )
        assertFailsWith<AesGcmException> {
            AesGcm.decrypt(wrapKey, grant.copyOfRange(32, 44), grant.copyOfRange(44, 92), otherDevice.str("aad").encodeToByteArray())
        }
    }

    @Test
    fun testGrantShapeRejectsOtherLengthsAndPrefixes() {
        val grant = grantVector.str("grant")
        assertTrue(FriendCrypto.isGrantShape(grant))
        assertFalse(FriendCrypto.isGrantShape(grant.dropLast(4)))
        assertFalse(FriendCrypto.isGrantShape(grant + "AAAA"))
        assertFalse(FriendCrypto.isGrantShape("g2." + grant.removePrefix("g1.")))
        assertFalse(FriendCrypto.isGrantShape("v1." + grant.removePrefix("g1.")))
        assertFalse(FriendCrypto.isGrantShape("g1.***"))
    }

    @Test
    fun testSenderSignature() {
        val g = grantVector
        val sig = g.obj("senderSignature")
        val message = FriendCrypto.grantSignatureMessage(
            g.str("server"),
            g.str("shareId"),
            g.revision(),
            sig.str("signerFingerprint"),
            g.str("recipientFingerprint"),
            g.str("grant")
        )
        assertEquals(sig.str("message"), message)
        assertEquals(sharer.fingerprint, sig.str("signerFingerprint"))
        assertEquals(sig.str("signature"), sharer.sign(message))
        assertTrue(sig.getValue("verifies").jsonPrimitive.boolean)
        assertTrue(FriendCrypto.verify(sharer.ed25519PublicKeyEncoded, message, sig.str("signature")))
        assertFalse(FriendCrypto.verify(recipient.ed25519PublicKeyEncoded, message, sig.str("signature")))
        assertFalse(FriendCrypto.verify(sharer.ed25519PublicKeyEncoded, message + "x", sig.str("signature")))
    }

    @Test
    fun testChallengeSignature() {
        val c = root.obj("challenge")
        val message = FriendCrypto.authMessage(c.str("server"), c.str("identityId"), c.str("challengeId"), c.str("nonce"))
        assertEquals(c.str("message"), message)
        assertEquals(c.str("messageHex"), message.encodeToByteArray().toHexString())
        assertEquals(c.str("signature"), recipient.sign(message))
        assertEquals(c.str("signerEd25519PublicKey"), recipient.ed25519PublicKeyEncoded)
        assertTrue(FriendCrypto.verify(c.str("signerEd25519PublicKey"), message, c.str("signature")))
        val replay = c.obj("replayOnOtherServer")
        assertEquals(replay.str("message"), FriendCrypto.authMessage("https://other.example.org", c.str("identityId"), c.str("challengeId"), c.str("nonce")))
        assertFalse(FriendCrypto.verify(c.str("signerEd25519PublicKey"), replay.str("message"), c.str("signature")))
    }

    @Test
    fun testRegistrationProof() {
        val r = root.obj("registration")
        val message = FriendCrypto.registrationMessage(r.str("server"), r.str("x25519PublicKey"), r.str("ed25519PublicKey"))
        assertEquals(r.str("message"), message)
        assertEquals(r.str("signature"), recipient.sign(message))
        assertTrue(FriendCrypto.verify(r.str("ed25519PublicKey"), message, r.str("signature")))
    }

    @Test
    fun testEndorsement() {
        val e = root.obj("endorsement")
        val message = FriendCrypto.endorsementMessage(e.str("server"), e.str("endorserFingerprint"), e.str("endorsedFingerprint"))
        assertEquals(e.str("message"), message)
        assertEquals(recipient.fingerprint, e.str("endorserFingerprint"))
        assertEquals(device2.fingerprint, e.str("endorsedFingerprint"))
        assertEquals(e.str("signature"), recipient.sign(message))
        assertTrue(FriendCrypto.verify(e.str("endorserEd25519PublicKey"), message, e.str("signature")))
    }

    @Test
    fun testWriteRequestVectors() = runTest {
        val w = root.obj("writeRequest")
        val context = ShareContext.write(w.str("shareId"), w.revision(), w.str("requestId"))
        checkWriteVector(w, context)
        assertEquals(
            w.str("message"),
            FriendCrypto.writeSignatureMessage(
                w.str("server"),
                w.str("shareId"),
                w.revision(),
                w.str("signerFingerprint"),
                w.str("peerFingerprint"),
                w.str("requestId"),
                w.str("payload")
            )
        )
        assertEquals(w.str("signature"), recipient.sign(w.str("message")))
        val request = WritePayloads.openRequest(
            ShareKey(hex(w.str("shareKeyHex"))),
            w.str("shareId"),
            w.revision(),
            w.str("requestId"),
            w.str("payload")
        )
        assertEquals(LocalDate(2026, 12, 12), request.date)
        assertEquals(WriteRequest.Op.ADD, request.op)
        assertEquals(SharedEntry(SharedEntry.State.VALUE, 1.5), request.entry)
        assertEquals(435, request.timeOfDay)
    }

    @Test
    fun testWriteAckVectors() = runTest {
        val w = root.obj("writeAck")
        val context = ShareContext.writeAck(w.str("shareId"), w.revision(), w.str("requestId"))
        checkWriteVector(w, context)
        assertEquals(
            w.str("message"),
            FriendCrypto.writeAckSignatureMessage(
                w.str("server"),
                w.str("shareId"),
                w.revision(),
                w.str("signerFingerprint"),
                w.str("peerFingerprint"),
                w.str("requestId"),
                w.str("payload")
            )
        )
        assertEquals(w.str("signature"), sharer.sign(w.str("message")))
        val ack = WritePayloads.openAck(
            ShareKey(hex(w.str("shareKeyHex"))),
            w.str("shareId"),
            w.revision(),
            w.str("requestId"),
            w.str("payload")
        )
        assertEquals(WriteAck(w.str("requestId"), WriteAck.Status.APPLIED, appliedValue = 2.5), ack)
    }

    /** AAD, seal, open, signature and the negative cases of a write request or acknowledgement. */
    private suspend fun checkWriteVector(w: JsonObject, context: ShareContext) {
        val key = ShareKey(hex(w.str("shareKeyHex")))
        assertEquals(w.str("aad"), context.value)
        val plaintext = w.str("plaintext").encodeToByteArray()
        assertEquals(w.str("payload"), ShareCipher.seal(key, plaintext, context, hex(w.str("nonceHex"))))
        assertEquals(w.str("plaintext"), ShareCipher.openText(key, w.str("payload"), context))
        val signer = w.str("signerEd25519PublicKey")
        assertTrue(FriendCrypto.verify(signer, w.str("message"), w.str("signature")))
        for (case in w.array("negativeSignature")) {
            assertFalse(FriendCrypto.verify(signer, case.str("message"), case.str("signature")), case.str("name"))
        }
        for (case in w.array("negativeOpen")) {
            // The other side of the open: the AAD of the case, as the client would build it.
            val parts = case.str("aad").split(":")
            val (shareId, revision, requestId) = parts.takeLast(3)
            val other = if (parts[parts.size - 4] == "write") {
                ShareContext.write(shareId, revision.toInt(), requestId)
            } else {
                ShareContext.writeAck(shareId, revision.toInt(), requestId)
            }
            assertEquals(case.str("aad"), other.value, case.str("name"))
            assertFailsWith<ShareDecryptionException>(case.str("name")) {
                ShareCipher.open(ShareKey(hex(case.str("shareKeyHex"))), case.str("payload"), other)
            }
        }
    }

    @Test
    fun testCanonicalServerUrl() {
        assertEquals("https://habits.example.com/habits", FriendCrypto.canonicalServerUrl("https://habits.example.com/habits"))
        assertEquals("https://habits.example.com/habits", FriendCrypto.canonicalServerUrl(" HTTPS://Habits.Example.COM:443/habits/ "))
        assertEquals("https://habits.example.com", FriendCrypto.canonicalServerUrl("https://habits.example.com/"))
        assertEquals("http://localhost:8080", FriendCrypto.canonicalServerUrl("http://LOCALHOST:8080"))
        assertEquals("http://localhost", FriendCrypto.canonicalServerUrl("http://localhost:80"))
        assertEquals("https://h.example:8443/Base", FriendCrypto.canonicalServerUrl("https://h.example:8443/Base"))
        assertEquals(null, FriendCrypto.canonicalServerUrl("ftp://h.example"))
        assertEquals(null, FriendCrypto.canonicalServerUrl("https://h.example/?x=1"))
        assertNotNull(FriendCrypto.canonicalServerUrl("https://h.example"))
    }

    @Test
    fun testParseFingerprintIgnoresSeparatorsAndRejectsOthers() {
        val canonical = "158585780951736173157190013803370198175944679863226805195473"
        assertEquals(canonical, FriendCrypto.parseFingerprint("15858-57809 51736\n17315 71900 13803 37019 81759 44679 86322 68051 95473"))
        assertEquals(null, FriendCrypto.parseFingerprint(canonical.dropLast(1)))
        assertEquals(null, FriendCrypto.parseFingerprint(canonical + "1"))
        assertEquals(null, FriendCrypto.parseFingerprint(canonical.replaceRange(3, 4, "x")))
        assertContentEquals(
            "15858 57809 51736 17315 71900 13803\n37019 81759 44679 86322 68051 95473".encodeToByteArray(),
            FriendCrypto.displayFingerprint(canonical, lineBreak = true).encodeToByteArray()
        )
    }
}
