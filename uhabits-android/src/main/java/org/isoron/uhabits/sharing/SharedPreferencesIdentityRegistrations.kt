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
import org.isoron.uhabits.core.sharing.IdentityRegistration
import org.isoron.uhabits.core.sharing.IdentityRegistrations
import org.isoron.uhabits.inject.AppContext

/**
 * Keeps which identity this device has on which sharing server in its own
 * preferences file, outside of [org.isoron.uhabits.HabitsBackupAgent]: an
 * identity belongs to the keys of this device, see [KeystoreIdentityKeyStorage].
 */
@Inject
class SharedPreferencesIdentityRegistrations(
    @AppContext context: Context
) : IdentityRegistrations {

    private val prefs = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    override fun get(serverUrl: String): IdentityRegistration? {
        val parts = prefs.getString(serverUrl, null)?.split(SEPARATOR) ?: return null
        return if (parts.size == 2) IdentityRegistration(parts[0], parts[1]) else null
    }

    override fun put(serverUrl: String, registration: IdentityRegistration) {
        prefs.edit().putString(serverUrl, registration.identityId + SEPARATOR + registration.personId).apply()
    }

    override fun remove(serverUrl: String) {
        prefs.edit().remove(serverUrl).apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        const val FILE_NAME = "identity_registrations"
        private const val SEPARATOR = "|"
    }
}
