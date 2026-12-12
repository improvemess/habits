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

import android.annotation.SuppressLint
import android.content.Context
import me.tatarka.inject.annotations.Inject
import org.isoron.uhabits.core.sharing.SasIssuerRecord
import org.isoron.uhabits.core.sharing.SasRequesterRecord
import org.isoron.uhabits.core.sharing.SasStore
import org.isoron.uhabits.inject.AppContext
import org.json.JSONException
import org.json.JSONObject

/**
 * The values of the emoji check in their own preferences file, outside of
 * [org.isoron.uhabits.HabitsBackupAgent] like the pinned keys. Everything is
 * written with `commit()`: a value must be stored before it leaves the device.
 */
@Inject
@SuppressLint("ApplySharedPref")
class SharedPreferencesSasStore(
    @AppContext context: Context
) : SasStore {

    private val prefs = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    override fun issuers(): List<SasIssuerRecord> = prefs.all
        .filterKeys { it.startsWith(ISSUER) }
        .values
        .mapNotNull { (it as? String)?.let(::decodeIssuer) }

    override fun putIssuer(record: SasIssuerRecord) = write(ISSUER + record.commitment, encode(record))

    override fun removeIssuer(commitment: String) {
        prefs.edit().remove(ISSUER + commitment).commit()
    }

    override fun lockOnce(commitment: String, requesterFingerprint: String, requesterNonce: String): SasIssuerRecord? =
        synchronized(LOCK) {
            val record = prefs.getString(ISSUER + commitment, null)?.let(::decodeIssuer) ?: return null
            if (record.lockedFingerprint != null) return record
            val locked = record.copy(lockedFingerprint = requesterFingerprint, lockedNonce = requesterNonce)
            putIssuer(locked)
            locked
        }

    override fun requester(serverUrl: String, issuerFingerprint: String): SasRequesterRecord? = try {
        prefs.getString(requesterKey(serverUrl, issuerFingerprint), null)?.let {
            val json = JSONObject(it)
            SasRequesterRecord(
                json.getString("server"),
                json.getString("issuer"),
                json.getString("code"),
                json.getString("commitment"),
                json.getString("nonce")
            )
        }
    } catch (e: JSONException) {
        null
    }

    override fun putRequester(record: SasRequesterRecord) = write(
        requesterKey(record.serverUrl, record.issuerFingerprint),
        JSONObject()
            .put("server", record.serverUrl)
            .put("issuer", record.issuerFingerprint)
            .put("code", record.code)
            .put("commitment", record.commitment)
            .put("nonce", record.requesterNonce)
            .toString()
    )

    override fun removeRequester(serverUrl: String, issuerFingerprint: String) {
        prefs.edit().remove(requesterKey(serverUrl, issuerFingerprint)).commit()
    }

    override fun hasOffered(serverUrl: String): Boolean = prefs.getBoolean(OFFERED + serverUrl, false)

    override fun setOffered(serverUrl: String) {
        prefs.edit().putBoolean(OFFERED + serverUrl, true).commit()
    }

    override fun mismatches(fingerprint: String): Int = prefs.getInt(MISMATCHES + fingerprint, 0)

    override fun addMismatch(fingerprint: String) {
        prefs.edit().putInt(MISMATCHES + fingerprint, mismatches(fingerprint) + 1).commit()
    }

    override fun clear() {
        prefs.edit().clear().commit()
    }

    private fun write(key: String, value: String) {
        check(prefs.edit().putString(key, value).commit()) { "Could not store the emoji check" }
    }

    private fun requesterKey(serverUrl: String, issuerFingerprint: String) = "$REQUESTER$serverUrl|$issuerFingerprint"

    private fun encode(record: SasIssuerRecord): String = JSONObject()
        .put("server", record.serverUrl)
        .put("code", record.code)
        .put("fingerprint", record.ownFingerprint)
        .put("nonce", record.issuerNonce)
        .put("commitment", record.commitment)
        .put("createdAt", record.createdAt)
        .put("lockedFingerprint", record.lockedFingerprint ?: JSONObject.NULL)
        .put("lockedNonce", record.lockedNonce ?: JSONObject.NULL)
        .toString()

    private fun decodeIssuer(text: String): SasIssuerRecord? = try {
        val json = JSONObject(text)
        SasIssuerRecord(
            serverUrl = json.getString("server"),
            code = json.getString("code"),
            ownFingerprint = json.getString("fingerprint"),
            issuerNonce = json.getString("nonce"),
            commitment = json.getString("commitment"),
            createdAt = json.getLong("createdAt"),
            lockedFingerprint = if (json.isNull("lockedFingerprint")) null else json.getString("lockedFingerprint"),
            lockedNonce = if (json.isNull("lockedNonce")) null else json.getString("lockedNonce")
        )
    } catch (e: JSONException) {
        null
    }

    companion object {
        const val FILE_NAME = "friend_sas"
        private const val ISSUER = "issuer:"
        private const val REQUESTER = "requester:"
        private const val OFFERED = "offered:"
        private const val MISMATCHES = "mismatches:"

        /** One lock for all instances: the background worker and a screen may reveal at the same time. */
        private val LOCK = Any()
    }
}
