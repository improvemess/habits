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
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.models.HealthConnectDataType

/** The Health Connect permission needed to read [this] data type. */
fun HealthConnectDataType.readPermission(): String = when (this) {
    HealthConnectDataType.STEPS -> HealthPermission.getReadPermission(StepsRecord::class)
    HealthConnectDataType.SLEEP_DURATION -> HealthPermission.getReadPermission(SleepSessionRecord::class)
}

/**
 * The permission to read while the app is in the background, if this device's Health Connect
 * supports it (built into Android 15+, or a recent Health Connect app); empty otherwise. Without
 * it, Health Connect only answers while the app is in the foreground, so the periodic sync falls
 * back to running when the habit list is opened.
 */
fun backgroundReadPermissions(client: HealthConnectClient): Set<String> =
    if (client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) ==
        HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
    ) {
        setOf(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND)
    } else {
        emptySet()
    }

/** Reads Health Connect data through the real provider on the device. */
class AndroidHealthConnectReader(private val context: Context) : HealthConnectValueReader {

    override suspend fun isAvailable(): Boolean =
        healthConnectAvailability(context) == HealthConnectAvailability.AVAILABLE

    override suspend fun hasPermission(type: HealthConnectDataType): Boolean {
        val client = clientOrNull() ?: return false
        return type.readPermission() in client.permissionController.getGrantedPermissions()
    }

    override suspend fun read(type: HealthConnectDataType, date: LocalDate): Double? {
        val client = clientOrNull() ?: return null
        val window = type.window(date)
        val range = TimeRangeFilter.between(window.start, window.end)
        return when (type) {
            HealthConnectDataType.STEPS -> {
                val result = client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), range))
                result[StepsRecord.COUNT_TOTAL]?.toDouble()
            }
            HealthConnectDataType.SLEEP_DURATION -> {
                val result = client.aggregate(AggregateRequest(setOf(SleepSessionRecord.SLEEP_DURATION_TOTAL), range))
                result[SleepSessionRecord.SLEEP_DURATION_TOTAL]?.toMinutes()?.toDouble()
            }
        }
    }

    private fun clientOrNull(): HealthConnectClient? =
        if (healthConnectAvailability(context) == HealthConnectAvailability.AVAILABLE) {
            HealthConnectClient.getOrCreate(context)
        } else {
            null
        }
}
