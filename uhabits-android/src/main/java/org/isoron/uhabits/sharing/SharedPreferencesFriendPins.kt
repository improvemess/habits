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
import me.tatarka.inject.annotations.Inject
import org.isoron.uhabits.core.sharing.DigitsReason
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.FriendPinStore
import org.isoron.uhabits.inject.AppContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Keeps the keys pinned for friends (link-less sharing, #325) in their own
 * preferences file, outside of [org.isoron.uhabits.HabitsBackupAgent]: a
 * friendship belongs to the identity of this device, see
 * [KeystoreIdentityKeyStorage], so a restored phone starts without friends.
 * Only public keys are stored here.
 */
@Inject
class SharedPreferencesFriendPins(
    @AppContext context: Context
) : FriendPinStore {

    private val prefs = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    override var ownDisplayName: String?
        get() = prefs.getString(KEY_OWN_NAME, null)
        set(value) {
            prefs.edit().apply { if (value == null) remove(KEY_OWN_NAME) else putString(KEY_OWN_NAME, value) }.apply()
        }

    override fun all(): List<FriendPin> = prefs.all
        .filterKeys { it.startsWith(PIN_PREFIX) }
        .values
        .mapNotNull { (it as? String)?.let(::decode) }
        .sortedBy { it.pinnedAt }

    override fun find(serverUrl: String, personId: String): FriendPin? =
        prefs.getString(key(serverUrl, personId), null)?.let(::decode)

    override fun put(pin: FriendPin) {
        prefs.edit().putString(key(pin.serverUrl, pin.personId), encode(pin)).apply()
    }

    override fun remove(serverUrl: String, personId: String) {
        prefs.edit().remove(key(serverUrl, personId)).apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    private fun key(serverUrl: String, personId: String) = "$PIN_PREFIX$serverUrl|$personId"

    private fun encode(pin: FriendPin): String = JSONObject()
        .put("server", pin.serverUrl)
        .put("person", pin.personId)
        .put("x25519", pin.x25519PublicKey)
        .put("ed25519", pin.ed25519PublicKey)
        .put("fingerprint", pin.fingerprint)
        .put("name", pin.displayName ?: JSONObject.NULL)
        .put("pinnedAt", pin.pinnedAt)
        .put("state", pin.state.value)
        .put("friendship", pin.friendshipId ?: JSONObject.NULL)
        .put("verified", pin.verified)
        .put("mcp", pin.mcp)
        .put("localName", pin.localName ?: JSONObject.NULL)
        .put("emojis", pin.emojiIndices?.let { JSONArray(it) } ?: JSONObject.NULL)
        .put("digitsReason", pin.digitsReason?.code ?: JSONObject.NULL)
        .put("notifyEntries", pin.notifyEntries)
        .toString()

    private fun decode(text: String): FriendPin? = try {
        val json = JSONObject(text)
        FriendPin(
            serverUrl = json.getString("server"),
            personId = json.getString("person"),
            x25519PublicKey = json.getString("x25519"),
            ed25519PublicKey = json.getString("ed25519"),
            fingerprint = json.getString("fingerprint"),
            displayName = if (json.isNull("name")) null else json.getString("name"),
            pinnedAt = json.getLong("pinnedAt"),
            state = FriendPin.State.of(json.getString("state")),
            friendshipId = if (json.isNull("friendship")) null else json.getString("friendship"),
            verified = json.getBoolean("verified"),
            mcp = json.optBoolean("mcp", false),
            localName = if (json.isNull("localName")) null else json.getString("localName"),
            emojiIndices = json.optJSONArray("emojis")?.let { array -> List(array.length()) { array.getInt(it) } },
            digitsReason = DigitsReason.of(json.optString("digitsReason")),
            notifyEntries = json.optBoolean("notifyEntries", true)
        )
    } catch (e: JSONException) {
        null
    }

    companion object {
        const val FILE_NAME = "friend_pins"
        private const val PIN_PREFIX = "pin:"
        private const val KEY_OWN_NAME = "own_display_name"
    }
}
