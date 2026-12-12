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
import org.isoron.uhabits.core.sharing.FriendOverview
import org.isoron.uhabits.inject.HabitsApplicationComponent
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * What the app last knew from the servers, to show it at once and without a
 * connection: how much waits for an answer (the badge of the habit list) and
 * which habits each friend can see. Only a cache, not part of any backup.
 */
class FriendsStatus(context: Context) {
    private val prefs = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    /** Friend requests and offered habits that wait for an answer. */
    var waiting: Int
        get() = prefs.getInt(KEY_WAITING, 0)
        set(value) {
            prefs.edit().putInt(KEY_WAITING, value).apply()
        }

    /** Habit UUIDs per friendship id; null before the servers were asked once. */
    var sharedByFriendship: Map<String, Set<String>>?
        get() = prefs.getString(KEY_SHARED, null)?.let { text ->
            try {
                val json = JSONObject(text)
                json.keys().asSequence().associateWith { key ->
                    val habits = json.getJSONArray(key)
                    (0 until habits.length()).map { habits.getString(it) }.toSet()
                }
            } catch (e: JSONException) {
                null
            }
        }
        set(value) {
            if (value == null) {
                prefs.edit().remove(KEY_SHARED).apply()
                return
            }
            val json = JSONObject()
            value.forEach { (friendship, habits) -> json.put(friendship, JSONArray(habits.toList())) }
            prefs.edit().putString(KEY_SHARED, json.toString()).apply()
        }

    /** Friends whose emoji check failed, to warn about until the user has seen it. */
    var warnings: Set<String>
        get() = prefs.getStringSet(KEY_WARNINGS, null).orEmpty().toSet()
        set(value) {
            prefs.edit().putStringSet(KEY_WARNINGS, value).apply()
        }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        const val FILE_NAME = "friends_status"
        private const val KEY_WAITING = "waiting"
        private const val KEY_SHARED = "shared"
        private const val KEY_WARNINGS = "warnings"
    }
}

/**
 * Refreshes the friends. A failed emoji check is reported only once, so it is
 * kept here to warn about it on the friends screen, whichever screen found it.
 */
suspend fun HabitsApplicationComponent.refreshFriends(
    context: Context,
    extraServers: Collection<String> = emptyList()
): FriendOverview {
    val overview = friendConnections.refresh(extraServers)
    if (overview.mismatched.isNotEmpty()) {
        FriendsStatus(context).warnings += overview.mismatched.map { context.friendName(it) }
    }
    return overview
}
