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
package org.isoron.uhabits.sharing

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import me.tatarka.inject.annotations.Inject
import org.isoron.uhabits.core.sharing.IdentityKeyStorage
import org.isoron.uhabits.core.sharing.IdentityKeys
import org.isoron.uhabits.inject.AppContext
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps the private keys of the device identity (link-less sharing, #324)
 * encrypted with an AES-256-GCM key of the Android Keystore, which cannot be
 * read out of the device (hardware-backed where the device has it). Only the
 * ciphertext is in the preferences file. The file is not part of
 * [org.isoron.uhabits.HabitsBackupAgent] ("preferences" and the database only),
 * and the Keystore key cannot be restored on another device anyway, so an
 * identity never moves: a restored phone gets a new one and friends are
 * connected again.
 *
 * If the Keystore key is gone or unusable, [load] returns null, which makes
 * the caller create a new identity.
 */
@Inject
class KeystoreIdentityKeyStorage(
    @AppContext context: Context
) : IdentityKeyStorage {

    private val prefs = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    @Synchronized
    override fun load(): IdentityKeys? {
        val stored = prefs.getString(KEY_PRIVATE_KEYS, null) ?: return null
        return try {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val iv = bytes.copyOfRange(0, IV_BYTES)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(create = false) ?: return null, GCMParameterSpec(TAG_BITS, iv))
            IdentityKeys.importPrivateKeys(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES))
        } catch (e: GeneralSecurityException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: IndexOutOfBoundsException) {
            null
        }
    }

    @Synchronized
    override fun store(keys: IdentityKeys) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, requireNotNull(secretKey(create = true)))
        val encrypted = cipher.iv + cipher.doFinal(keys.exportPrivateKeys())
        prefs.edit().putString(KEY_PRIVATE_KEYS, Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit()
    }

    @Synchronized
    override fun clear() {
        prefs.edit().remove(KEY_PRIVATE_KEYS).commit()
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.deleteEntry(KEY_ALIAS)
    }

    private fun secretKey(create: Boolean): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) return null
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        const val FILE_NAME = "identity_keys"
        const val KEY_PRIVATE_KEYS = "privateKeys"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "improvemess_habits_identity"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_BITS = 256
        private const val TAG_BITS = 128
        private const val IV_BYTES = 12
    }
}
