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

import androidx.health.connect.client.HealthConnectClient
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthConnectAvailabilityTest {
    @Test
    fun `SDK_AVAILABLE maps to AVAILABLE`() {
        assertEquals(
            HealthConnectAvailability.AVAILABLE,
            HealthConnectAvailability.fromSdkStatus(HealthConnectClient.SDK_AVAILABLE)
        )
    }

    @Test
    fun `SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED maps to NEEDS_UPDATE`() {
        assertEquals(
            HealthConnectAvailability.NEEDS_UPDATE,
            HealthConnectAvailability.fromSdkStatus(HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED)
        )
    }

    @Test
    fun `SDK_UNAVAILABLE and unknown values map to UNAVAILABLE`() {
        assertEquals(
            HealthConnectAvailability.UNAVAILABLE,
            HealthConnectAvailability.fromSdkStatus(HealthConnectClient.SDK_UNAVAILABLE)
        )
        assertEquals(
            HealthConnectAvailability.UNAVAILABLE,
            HealthConnectAvailability.fromSdkStatus(-1)
        )
    }
}
