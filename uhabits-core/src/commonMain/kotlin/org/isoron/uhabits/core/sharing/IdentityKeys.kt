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

import org.isoron.platform.crypto.Ed25519
import org.isoron.platform.crypto.X25519
import org.isoron.platform.utils.secureRandomBytes

/**
 * The two key pairs of this device for link-less sharing: X25519 for the
 * grants friends seal to it, Ed25519 for signatures. The private keys never
 * leave the device: they are not exported, not backed up and never logged.
 */
class IdentityKeys(x25519PrivateKey: ByteArray, ed25519PrivateKey: ByteArray) {
    private val x25519Private = x25519PrivateKey.copyOf()
    private val ed25519Private = ed25519PrivateKey.copyOf()

    init {
        require(x25519Private.size == KEY_BYTES && ed25519Private.size == KEY_BYTES) {
            "Private keys have $KEY_BYTES bytes"
        }
    }

    val x25519PublicKey: ByteArray = X25519.publicKey(x25519Private)
    val ed25519PublicKey: ByteArray = Ed25519.publicKey(ed25519Private)

    /** The canonical fingerprint of the two public keys, see [FriendCrypto.fingerprint]. */
    val fingerprint: String = FriendCrypto.fingerprint(x25519PublicKey, ed25519PublicKey)

    val x25519PublicKeyEncoded: String get() = FriendCrypto.encode(x25519PublicKey)
    val ed25519PublicKeyEncoded: String get() = FriendCrypto.encode(ed25519PublicKey)

    fun sign(message: ByteArray): ByteArray = Ed25519.sign(ed25519Private, message)

    /** Signs the UTF-8 [message] and returns the signature as base64url. */
    fun sign(message: String): String = FriendCrypto.encode(sign(message.encodeToByteArray()))

    /** The X25519 shared secret with [peerPublicKey]; used to open grants. */
    internal fun agree(peerPublicKey: ByteArray): ByteArray = X25519.sharedSecret(x25519Private, peerPublicKey)

    /** The private keys, concatenated (X25519, then Ed25519), for [IdentityKeyStorage] implementations. */
    fun exportPrivateKeys(): ByteArray = x25519Private + ed25519Private

    /** Never contains a private key, so that identities are safe to log. */
    override fun toString(): String = "IdentityKeys(fingerprint=$fingerprint, privateKeys=<redacted>)"

    companion object {
        const val KEY_BYTES = 32

        fun generate(): IdentityKeys = IdentityKeys(secureRandomBytes(KEY_BYTES), secureRandomBytes(KEY_BYTES))

        /** Reads what [exportPrivateKeys] wrote; null if [bytes] has the wrong size. */
        fun importPrivateKeys(bytes: ByteArray): IdentityKeys? =
            if (bytes.size == 2 * KEY_BYTES) {
                IdentityKeys(bytes.copyOfRange(0, KEY_BYTES), bytes.copyOfRange(KEY_BYTES, 2 * KEY_BYTES))
            } else {
                null
            }
    }
}

/**
 * Where the private keys of [IdentityKeys] are kept. Implementations must
 * protect them (Android: encrypted with a hardware-backed Android Keystore
 * key) and keep them outside of the database and of every backup or export,
 * so that two devices restored from one backup never share an identity.
 */
interface IdentityKeyStorage {
    fun load(): IdentityKeys?
    fun store(keys: IdentityKeys)
    fun clear()
}

/**
 * Which identity this device has on which habits-server. One key pair may be
 * registered on several servers (it has the same fingerprint everywhere).
 * Implementations keep it outside of backups, like [IdentityKeyStorage].
 */
interface IdentityRegistrations {
    fun get(serverUrl: String): IdentityRegistration?
    fun put(serverUrl: String, registration: IdentityRegistration)
    fun remove(serverUrl: String)

    /** Forgets every registration, e.g. because the keys they belong to are gone. */
    fun clear()
}

/** An identity this device registered on a server. */
data class IdentityRegistration(val identityId: String, val personId: String)
