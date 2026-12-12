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

import org.isoron.platform.crypto.AesGcm
import org.isoron.platform.crypto.AesGcmException
import org.isoron.platform.crypto.Ed25519
import org.isoron.platform.crypto.HkdfSha256
import org.isoron.platform.crypto.Sha256
import org.isoron.platform.crypto.X25519
import org.isoron.platform.utils.secureRandomBytes
import kotlin.io.encoding.Base64

/** A grant that could not be opened: wrong device, share or revision, or tampered. Says no more than that. */
class GrantUnsealException : Exception("The grant cannot be opened")

/**
 * The cryptography of link-less sharing, as specified in
 * `docs/link-less-sharing.md` of habits-server: fingerprints, signed messages
 * and grants (a share key sealed to the X25519 key of one friend's device).
 * Checked against the spec's test vectors in `LinkLessSharingVectorsTest`.
 */
object FriendCrypto {
    internal const val PREFIX = "improvemess-habits-share:v1"
    private const val GRANT_VERSION = "g1."
    private const val GRANT_BYTES = 32 + 12 + 32 + 16
    private const val NONCE_BYTES = 12
    private const val PUBLIC_KEY_BYTES = 32
    private const val FINGERPRINT_GROUPS = 12
    private const val GROUP_BYTES = 5
    private const val GROUP_MODULUS = 100_000L
    private const val FINGERPRINT_LENGTH = FINGERPRINT_GROUPS * 5
    private val CANONICAL_FINGERPRINT = Regex("^[0-9]{$FINGERPRINT_LENGTH}$")
    private val SERVER_URL = Regex("^(https?)://([^/?#\\s]+)((?:/[^?#\\s]*)?)$", RegexOption.IGNORE_CASE)

    /** Base64url without padding, the encoding of keys, signatures and grants. */
    private val BASE64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    fun encode(bytes: ByteArray): String = BASE64.encode(bytes)

    /** Decodes base64url without padding; null if [text] is no such string. */
    fun decodeOrNull(text: String): ByteArray? = try {
        BASE64.decode(text)
    } catch (e: IllegalArgumentException) {
        null
    }

    /** Decodes a public key of [PUBLIC_KEY_BYTES] bytes; null for anything else. */
    fun decodePublicKeyOrNull(text: String): ByteArray? =
        decodeOrNull(text)?.takeIf { it.size == PUBLIC_KEY_BYTES }

    // Fingerprint

    /**
     * The canonical fingerprint (60 digits) of an identity, see section 3.2 of
     * the spec: it covers both public keys in a fixed order.
     */
    fun fingerprint(x25519PublicKey: ByteArray, ed25519PublicKey: ByteArray): String {
        val encoded = "$PREFIX:fingerprint".encodeToByteArray() + 0.toByte() + x25519PublicKey + ed25519PublicKey
        val digest = Sha256.hash(encoded + 0.toByte()) + Sha256.hash(encoded + 1.toByte())
        val builder = StringBuilder()
        for (i in 0 until FINGERPRINT_GROUPS) {
            var value = 0L
            for (j in 0 until GROUP_BYTES) value = (value shl 8) or (digest[GROUP_BYTES * i + j].toLong() and 0xff)
            builder.append((value % GROUP_MODULUS).toString().padStart(GROUP_BYTES, '0'))
        }
        return builder.toString()
    }

    /** [fingerprint] for keys in their base64url form; null if a key is malformed. */
    fun fingerprintOfEncoded(x25519PublicKey: String, ed25519PublicKey: String): String? {
        val x = decodePublicKeyOrNull(x25519PublicKey) ?: return null
        val e = decodePublicKeyOrNull(ed25519PublicKey) ?: return null
        return fingerprint(x, e)
    }

    /** The 12 groups of 5 digits separated by spaces, 6 per line when [lineBreak] is set. */
    fun displayFingerprint(canonical: String, lineBreak: Boolean = false): String {
        val groups = canonical.chunked(GROUP_BYTES)
        if (!lineBreak) return groups.joinToString(" ")
        val half = groups.size / 2
        return groups.take(half).joinToString(" ") + "\n" + groups.drop(half).joinToString(" ")
    }

    /**
     * What the user typed or scanned, as a canonical fingerprint: whitespace
     * and dashes are ignored. Null if what is left is not 60 digits.
     */
    fun parseFingerprint(text: String): String? {
        val digits = text.filter { !it.isWhitespace() && it != '-' }
        return digits.takeIf { CANONICAL_FINGERPRINT.matches(it) }
    }

    fun isCanonicalFingerprint(text: String): Boolean = CANONICAL_FINGERPRINT.matches(text)

    // Server URL

    /**
     * The form of a habits-server URL inside signed messages: scheme and host
     * in lowercase, default port omitted, base path kept, no trailing slash.
     * Null if [url] is no `http(s)` URL; whether `http` is acceptable is for
     * the caller to decide.
     */
    fun canonicalServerUrl(url: String): String? {
        val match = SERVER_URL.matchEntire(url.trim()) ?: return null
        val scheme = match.groupValues[1].lowercase()
        var authority = match.groupValues[2].lowercase()
        val defaultPort = if (scheme == "https") ":443" else ":80"
        if (authority.endsWith(defaultPort)) authority = authority.removeSuffix(defaultPort)
        val path = match.groupValues[3].trimEnd('/')
        return "$scheme://$authority$path"
    }

    // Signed messages (all UTF-8, LF-separated, no trailing newline)

    fun registrationMessage(serverUrl: String, x25519PublicKey: String, ed25519PublicKey: String): String =
        "$PREFIX:register\n$serverUrl\n$x25519PublicKey\n$ed25519PublicKey"

    fun authMessage(serverUrl: String, identityId: String, challengeId: String, nonce: String): String =
        "$PREFIX:auth\n$serverUrl\n$identityId\n$challengeId\n$nonce"

    fun endorsementMessage(serverUrl: String, endorserFingerprint: String, endorsedFingerprint: String): String =
        "$PREFIX:endorse\n$serverUrl\n$endorserFingerprint\n$endorsedFingerprint"

    fun grantSignatureMessage(
        serverUrl: String,
        shareId: String,
        keyRevision: Int,
        senderFingerprint: String,
        recipientFingerprint: String,
        grant: String
    ): String = "$PREFIX:grant-sig\n$serverUrl\n$shareId\n$keyRevision\n$senderFingerprint\n" +
        "$recipientFingerprint\n$grant"

    /** Signed by the sending device; [ownerFingerprint] is that of the owner's person (the pinned root). */
    fun writeSignatureMessage(
        serverUrl: String,
        shareId: String,
        keyRevision: Int,
        senderFingerprint: String,
        ownerFingerprint: String,
        requestId: String,
        payload: String
    ): String = "$PREFIX:write-sig\n$serverUrl\n$shareId\n$keyRevision\n$senderFingerprint\n" +
        "$ownerFingerprint\n$requestId\n$payload"

    /** Signed by an owner device; [senderFingerprint] is that of the device that sent the request. */
    fun writeAckSignatureMessage(
        serverUrl: String,
        shareId: String,
        keyRevision: Int,
        ownerDeviceFingerprint: String,
        senderFingerprint: String,
        requestId: String,
        payload: String
    ): String = "$PREFIX:write-ack-sig\n$serverUrl\n$shareId\n$keyRevision\n$ownerDeviceFingerprint\n" +
        "$senderFingerprint\n$requestId\n$payload"

    /** Verifies [signature] (base64url) of the UTF-8 [message] against a base64url Ed25519 key. */
    fun verify(ed25519PublicKey: String, message: String, signature: String): Boolean {
        val key = decodePublicKeyOrNull(ed25519PublicKey) ?: return false
        val sig = decodeOrNull(signature) ?: return false
        return Ed25519.verify(key, message.encodeToByteArray(), sig)
    }

    // Grants

    /** The associated data of a grant: bound to the share, key revision and recipient device. */
    fun grantAad(shareId: String, keyRevision: Int, recipientFingerprint: String): String =
        "$PREFIX:grant:$shareId:$keyRevision:$recipientFingerprint"

    /** Whether [grant] has the shape of a `g1.` grant: right prefix, exactly 92 bytes of base64url. */
    fun isGrantShape(grant: String): Boolean =
        grant.startsWith(GRANT_VERSION) &&
            decodeOrNull(grant.substring(GRANT_VERSION.length))?.size == GRANT_BYTES

    /**
     * Seals [shareKey] to the device with X25519 key [recipientX25519PublicKey].
     * A fresh ephemeral key pair and nonce are used for every grant.
     */
    suspend fun sealGrant(
        shareKey: ShareKey,
        shareId: String,
        keyRevision: Int,
        recipientX25519PublicKey: ByteArray,
        recipientFingerprint: String
    ): String = sealGrant(
        shareKey,
        shareId,
        keyRevision,
        recipientX25519PublicKey,
        recipientFingerprint,
        secureRandomBytes(PUBLIC_KEY_BYTES),
        secureRandomBytes(NONCE_BYTES)
    )

    /** Like [sealGrant], with the ephemeral private key and the nonce given, for the test vectors. */
    internal suspend fun sealGrant(
        shareKey: ShareKey,
        shareId: String,
        keyRevision: Int,
        recipientX25519PublicKey: ByteArray,
        recipientFingerprint: String,
        ephemeralPrivateKey: ByteArray,
        nonce: ByteArray
    ): String {
        val ephemeralPublicKey = X25519.publicKey(ephemeralPrivateKey)
        val shared = X25519.sharedSecret(ephemeralPrivateKey, recipientX25519PublicKey)
        require(!X25519.isAllZero(shared)) { "Invalid recipient key" }
        val wrapKey = wrapKey(shared, ephemeralPublicKey, recipientX25519PublicKey)
        val aad = grantAad(shareId, keyRevision, recipientFingerprint).encodeToByteArray()
        val ciphertext = AesGcm.encrypt(wrapKey, nonce, shareKey.toByteArray(), aad)
        return GRANT_VERSION + encode(ephemeralPublicKey + nonce + ciphertext)
    }

    /**
     * Opens a grant with the private key of this device. [shareId] and
     * [keyRevision] are those of the inbox item, [identity] is the recipient.
     *
     * @throws GrantUnsealException on any failure, without saying which.
     */
    suspend fun openGrant(grant: String, shareId: String, keyRevision: Int, identity: IdentityKeys): ShareKey {
        if (!grant.startsWith(GRANT_VERSION)) throw GrantUnsealException()
        val bytes = decodeOrNull(grant.substring(GRANT_VERSION.length)) ?: throw GrantUnsealException()
        if (bytes.size != GRANT_BYTES) throw GrantUnsealException()
        val ephemeralPublicKey = bytes.copyOfRange(0, 32)
        val nonce = bytes.copyOfRange(32, 44)
        val ciphertext = bytes.copyOfRange(44, GRANT_BYTES)
        val shared = identity.agree(ephemeralPublicKey)
        if (X25519.isAllZero(shared)) throw GrantUnsealException()
        val wrapKey = wrapKey(shared, ephemeralPublicKey, identity.x25519PublicKey)
        val aad = grantAad(shareId, keyRevision, identity.fingerprint).encodeToByteArray()
        return try {
            ShareKey(AesGcm.decrypt(wrapKey, nonce, ciphertext, aad))
        } catch (e: AesGcmException) {
            throw GrantUnsealException()
        } catch (e: IllegalArgumentException) {
            throw GrantUnsealException()
        }
    }

    private fun wrapKey(shared: ByteArray, ephemeralPublicKey: ByteArray, recipientPublicKey: ByteArray): ByteArray =
        HkdfSha256.derive(
            ikm = shared,
            salt = ephemeralPublicKey + recipientPublicKey,
            info = "$PREFIX:grant:key".encodeToByteArray(),
            length = 32
        )
}
