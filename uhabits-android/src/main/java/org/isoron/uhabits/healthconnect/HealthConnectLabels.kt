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
import androidx.annotation.StringRes
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.HealthConnectDataType
import java.util.Locale

/** The name of this data type as shown in the source picker, e.g. "Distance". */
@StringRes
fun HealthConnectDataType.nameRes(): Int = when (this) {
    HealthConnectDataType.STEPS -> R.string.hc_type_steps
    HealthConnectDataType.SLEEP_DURATION -> R.string.hc_type_sleep_duration
    HealthConnectDataType.DISTANCE -> R.string.hc_type_distance
    HealthConnectDataType.ACTIVE_CALORIES -> R.string.hc_type_active_calories
    HealthConnectDataType.TOTAL_CALORIES -> R.string.hc_type_total_calories
    HealthConnectDataType.BASAL_CALORIES -> R.string.hc_type_basal_calories
    HealthConnectDataType.FLOORS_CLIMBED -> R.string.hc_type_floors_climbed
    HealthConnectDataType.ELEVATION_GAINED -> R.string.hc_type_elevation_gained
    HealthConnectDataType.WHEELCHAIR_PUSHES -> R.string.hc_type_wheelchair_pushes
    HealthConnectDataType.EXERCISE_DURATION -> R.string.hc_type_exercise_duration
    HealthConnectDataType.EXERCISE_SESSIONS -> R.string.hc_type_exercise_sessions
    HealthConnectDataType.HEART_RATE_AVG -> R.string.hc_type_heart_rate_avg
    HealthConnectDataType.HEART_RATE_MIN -> R.string.hc_type_heart_rate_min
    HealthConnectDataType.HEART_RATE_MAX -> R.string.hc_type_heart_rate_max
    HealthConnectDataType.RESTING_HEART_RATE -> R.string.hc_type_resting_heart_rate
    HealthConnectDataType.HEART_RATE_VARIABILITY -> R.string.hc_type_heart_rate_variability
    HealthConnectDataType.WEIGHT -> R.string.hc_type_weight
    HealthConnectDataType.BODY_FAT -> R.string.hc_type_body_fat
    HealthConnectDataType.LEAN_BODY_MASS -> R.string.hc_type_lean_body_mass
    HealthConnectDataType.BONE_MASS -> R.string.hc_type_bone_mass
    HealthConnectDataType.HYDRATION -> R.string.hc_type_hydration
    HealthConnectDataType.NUTRITION_ENERGY -> R.string.hc_type_nutrition_energy
    HealthConnectDataType.NUTRITION_PROTEIN -> R.string.hc_type_nutrition_protein
    HealthConnectDataType.NUTRITION_CARBOHYDRATES -> R.string.hc_type_nutrition_carbohydrates
    HealthConnectDataType.NUTRITION_FAT -> R.string.hc_type_nutrition_fat
    HealthConnectDataType.NUTRITION_SUGAR -> R.string.hc_type_nutrition_sugar
    HealthConnectDataType.NUTRITION_FIBER -> R.string.hc_type_nutrition_fiber
    HealthConnectDataType.NUTRITION_CAFFEINE -> R.string.hc_type_nutrition_caffeine
    HealthConnectDataType.NUTRITION_SODIUM -> R.string.hc_type_nutrition_sodium
    HealthConnectDataType.OXYGEN_SATURATION -> R.string.hc_type_oxygen_saturation
    HealthConnectDataType.RESPIRATORY_RATE -> R.string.hc_type_respiratory_rate
    HealthConnectDataType.BODY_TEMPERATURE -> R.string.hc_type_body_temperature
    HealthConnectDataType.BLOOD_GLUCOSE -> R.string.hc_type_blood_glucose
    HealthConnectDataType.VO2_MAX -> R.string.hc_type_vo2_max
}

/** "Health Connect – Distance": the entry of the source picker. */
fun HealthConnectDataType.sourceLabel(context: Context): String =
    context.getString(R.string.source_health_connect_format, context.getString(nameRes()))

/** The data type as part of a sentence ("your distance"), for the permission rationale. */
fun HealthConnectDataType.rationaleName(context: Context): String = when (this) {
    HealthConnectDataType.STEPS -> context.getString(R.string.health_connect_permission_rationale_steps)
    HealthConnectDataType.SLEEP_DURATION -> context.getString(R.string.health_connect_permission_rationale_sleep_duration)
    else -> context.getString(nameRes()).lowercase(Locale.getDefault())
}
