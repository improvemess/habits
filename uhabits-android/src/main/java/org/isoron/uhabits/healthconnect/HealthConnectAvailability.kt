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
package org.isoron.uhabits.healthconnect

import android.content.Context
import androidx.health.connect.client.HealthConnectClient

/**
 * Whether Health Connect can be used on this device right now.
 *
 * Health Connect ships as a separate Play Store app on Android 9–13 and is
 * part of the OS from Android 14 on; either way this can only be known at
 * runtime, never assumed from the OS version alone, and it can change at any
 * time (the user can uninstall or update the provider).
 */
enum class HealthConnectAvailability {
    /** The provider is installed and a [HealthConnectClient] can be created. */
    AVAILABLE,

    /** The provider is installed, but needs a Play Store update first. */
    NEEDS_UPDATE,

    /** No usable Health Connect provider on this device. */
    UNAVAILABLE;

    companion object {
        fun fromSdkStatus(sdkStatus: Int): HealthConnectAvailability = when (sdkStatus) {
            HealthConnectClient.SDK_AVAILABLE -> AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> NEEDS_UPDATE
            else -> UNAVAILABLE
        }
    }
}

fun healthConnectAvailability(context: Context): HealthConnectAvailability =
    HealthConnectAvailability.fromSdkStatus(HealthConnectClient.getSdkStatus(context))
