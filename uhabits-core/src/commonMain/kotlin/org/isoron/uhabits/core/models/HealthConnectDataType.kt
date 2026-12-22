/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.core.models

/** How the values Health Connect has for one day are combined into the single value of the habit. */
enum class HealthConnectAggregation {
    /** The values add up (steps, distance, calories, water, ...). */
    SUM,

    /** The mean of the day's measurements (heart rate, oxygen saturation, ...). */
    AVERAGE,

    /** The lowest measurement of the day. */
    MIN,

    /** The highest measurement of the day. */
    MAX,

    /** The most recent measurement of the day (weight, body fat, ...). */
    LAST,

    /** The number of records of the day (exercise sessions). */
    COUNT
}

/**
 * Which Health Connect record type a measurable habit is automatically filled in
 * from (see the Health Connect epic, #239). Null (the default) means manual: the
 * habit is not linked and behaves exactly as before.
 *
 * Kept as a plain id here, independent of the actual `androidx.health.connect`
 * types: `uhabits-core` is multiplatform and does not depend on that
 * Android-only library. The mapping to real record types, the sync itself and
 * the permission handling live in `uhabits-android` (#235, #236).
 *
 * Besides the stored [id], every type knows how a day's data is combined
 * ([aggregation]), in which [unit] the value is delivered (or [isDuration]: minutes shown
 * as h:mm) and the [stepSize] that suits it, so the editor can prefill both (#527).
 * The ids are stored in backups: never rename or reuse one.
 */
enum class HealthConnectDataType(
    val id: String,
    val aggregation: HealthConnectAggregation,
    val unit: String,
    val stepSize: Double,
    val isDuration: Boolean = false
) {
    STEPS("steps", HealthConnectAggregation.SUM, "steps", 500.0),
    SLEEP_DURATION("sleep_duration", HealthConnectAggregation.SUM, "", 15.0, isDuration = true),
    DISTANCE("distance", HealthConnectAggregation.SUM, "km", 0.5),
    ACTIVE_CALORIES("active_calories", HealthConnectAggregation.SUM, "kcal", 50.0),
    TOTAL_CALORIES("total_calories", HealthConnectAggregation.SUM, "kcal", 100.0),
    BASAL_CALORIES("basal_calories", HealthConnectAggregation.SUM, "kcal", 100.0),
    FLOORS_CLIMBED("floors_climbed", HealthConnectAggregation.SUM, "floors", 1.0),
    ELEVATION_GAINED("elevation_gained", HealthConnectAggregation.SUM, "m", 10.0),
    WHEELCHAIR_PUSHES("wheelchair_pushes", HealthConnectAggregation.SUM, "pushes", 100.0),
    EXERCISE_DURATION("exercise_duration", HealthConnectAggregation.SUM, "", 15.0, isDuration = true),
    EXERCISE_SESSIONS("exercise_sessions", HealthConnectAggregation.COUNT, "sessions", 1.0),
    HEART_RATE_AVG("heart_rate_avg", HealthConnectAggregation.AVERAGE, "bpm", 1.0),
    HEART_RATE_MIN("heart_rate_min", HealthConnectAggregation.MIN, "bpm", 1.0),
    HEART_RATE_MAX("heart_rate_max", HealthConnectAggregation.MAX, "bpm", 1.0),
    RESTING_HEART_RATE("resting_heart_rate", HealthConnectAggregation.AVERAGE, "bpm", 1.0),
    HEART_RATE_VARIABILITY("heart_rate_variability", HealthConnectAggregation.AVERAGE, "ms", 1.0),
    WEIGHT("weight", HealthConnectAggregation.LAST, "kg", 0.1),
    BODY_FAT("body_fat", HealthConnectAggregation.LAST, "%", 0.1),
    LEAN_BODY_MASS("lean_body_mass", HealthConnectAggregation.LAST, "kg", 0.1),
    BONE_MASS("bone_mass", HealthConnectAggregation.LAST, "kg", 0.1),
    HYDRATION("hydration", HealthConnectAggregation.SUM, "ml", 250.0),
    NUTRITION_ENERGY("nutrition_energy", HealthConnectAggregation.SUM, "kcal", 100.0),
    NUTRITION_PROTEIN("nutrition_protein", HealthConnectAggregation.SUM, "g", 5.0),
    NUTRITION_CARBOHYDRATES("nutrition_carbohydrates", HealthConnectAggregation.SUM, "g", 10.0),
    NUTRITION_FAT("nutrition_fat", HealthConnectAggregation.SUM, "g", 5.0),
    NUTRITION_SUGAR("nutrition_sugar", HealthConnectAggregation.SUM, "g", 5.0),
    NUTRITION_FIBER("nutrition_fiber", HealthConnectAggregation.SUM, "g", 5.0),
    NUTRITION_CAFFEINE("nutrition_caffeine", HealthConnectAggregation.SUM, "mg", 50.0),
    NUTRITION_SODIUM("nutrition_sodium", HealthConnectAggregation.SUM, "mg", 100.0),
    OXYGEN_SATURATION("oxygen_saturation", HealthConnectAggregation.AVERAGE, "%", 1.0),
    RESPIRATORY_RATE("respiratory_rate", HealthConnectAggregation.AVERAGE, "breaths/min", 1.0),
    BODY_TEMPERATURE("body_temperature", HealthConnectAggregation.AVERAGE, "°C", 0.1),
    BLOOD_GLUCOSE("blood_glucose", HealthConnectAggregation.AVERAGE, "mmol/L", 0.1),
    VO2_MAX("vo2_max", HealthConnectAggregation.LAST, "ml/kg/min", 0.1);

    companion object {
        fun fromId(id: String?): HealthConnectDataType? = entries.firstOrNull { it.id == id }
    }
}
