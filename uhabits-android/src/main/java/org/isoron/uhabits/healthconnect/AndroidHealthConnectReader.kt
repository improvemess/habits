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
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.aggregate.AggregationResult
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.BloodGlucoseRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.BodyTemperatureRecord
import androidx.health.connect.client.records.BoneMassRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.FloorsClimbedRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RespiratoryRateRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.WheelchairPushesRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.models.HealthConnectAggregation
import org.isoron.uhabits.core.models.HealthConnectDataType
import kotlin.reflect.KClass

/**
 * How one [HealthConnectDataType] is read: through Health Connect's own aggregation
 * ([Aggregated]) where it has a metric for it, otherwise by reading the day's records and
 * combining them as the type's aggregation says ([FromRecords]). The value is always in the unit
 * of [HealthConnectDataType.unit], durations in minutes.
 */
private sealed class Source(val record: KClass<out Record>) {
    class Aggregated(
        record: KClass<out Record>,
        val metric: AggregateMetric<*>,
        val convert: (Any) -> Double
    ) : Source(record)

    class FromRecords<T : Record>(
        val recordType: KClass<T>,
        val extract: (T) -> Double?
    ) : Source(recordType)
}

private inline fun <reified T : Record> records(noinline extract: (T) -> Double?) =
    Source.FromRecords(T::class, extract)

private fun aggregated(record: KClass<out Record>, metric: AggregateMetric<*>, convert: (Any) -> Double) =
    Source.Aggregated(record, metric, convert)

private fun nutrition(metric: AggregateMetric<androidx.health.connect.client.units.Mass>, grams: Boolean) =
    aggregated(NutritionRecord::class, metric) {
        val mass = it as androidx.health.connect.client.units.Mass
        if (grams) mass.inGrams else mass.inMilligrams
    }

private fun source(type: HealthConnectDataType): Source = when (type) {
    HealthConnectDataType.STEPS ->
        aggregated(StepsRecord::class, StepsRecord.COUNT_TOTAL) { (it as Long).toDouble() }
    HealthConnectDataType.SLEEP_DURATION ->
        aggregated(SleepSessionRecord::class, SleepSessionRecord.SLEEP_DURATION_TOTAL) {
            (it as java.time.Duration).toMinutes().toDouble()
        }
    HealthConnectDataType.DISTANCE ->
        aggregated(DistanceRecord::class, DistanceRecord.DISTANCE_TOTAL) {
            (it as androidx.health.connect.client.units.Length).inKilometers
        }
    HealthConnectDataType.ACTIVE_CALORIES ->
        aggregated(ActiveCaloriesBurnedRecord::class, ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL) {
            (it as androidx.health.connect.client.units.Energy).inKilocalories
        }
    HealthConnectDataType.TOTAL_CALORIES ->
        aggregated(
            androidx.health.connect.client.records.TotalCaloriesBurnedRecord::class,
            androidx.health.connect.client.records.TotalCaloriesBurnedRecord.ENERGY_TOTAL
        ) { (it as androidx.health.connect.client.units.Energy).inKilocalories }
    HealthConnectDataType.BASAL_CALORIES ->
        aggregated(BasalMetabolicRateRecord::class, BasalMetabolicRateRecord.BASAL_CALORIES_TOTAL) {
            (it as androidx.health.connect.client.units.Energy).inKilocalories
        }
    HealthConnectDataType.FLOORS_CLIMBED ->
        aggregated(FloorsClimbedRecord::class, FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL) { it as Double }
    HealthConnectDataType.ELEVATION_GAINED ->
        aggregated(ElevationGainedRecord::class, ElevationGainedRecord.ELEVATION_GAINED_TOTAL) {
            (it as androidx.health.connect.client.units.Length).inMeters
        }
    HealthConnectDataType.WHEELCHAIR_PUSHES ->
        aggregated(WheelchairPushesRecord::class, WheelchairPushesRecord.COUNT_TOTAL) { (it as Long).toDouble() }
    HealthConnectDataType.EXERCISE_DURATION ->
        aggregated(ExerciseSessionRecord::class, ExerciseSessionRecord.EXERCISE_DURATION_TOTAL) {
            (it as java.time.Duration).toMinutes().toDouble()
        }
    HealthConnectDataType.EXERCISE_SESSIONS -> records<ExerciseSessionRecord> { 1.0 }
    HealthConnectDataType.HEART_RATE_AVG ->
        aggregated(HeartRateRecord::class, HeartRateRecord.BPM_AVG) { (it as Long).toDouble() }
    HealthConnectDataType.HEART_RATE_MIN ->
        aggregated(HeartRateRecord::class, HeartRateRecord.BPM_MIN) { (it as Long).toDouble() }
    HealthConnectDataType.HEART_RATE_MAX ->
        aggregated(HeartRateRecord::class, HeartRateRecord.BPM_MAX) { (it as Long).toDouble() }
    HealthConnectDataType.RESTING_HEART_RATE ->
        aggregated(RestingHeartRateRecord::class, RestingHeartRateRecord.BPM_AVG) { (it as Long).toDouble() }
    HealthConnectDataType.HEART_RATE_VARIABILITY ->
        records<HeartRateVariabilityRmssdRecord> { it.heartRateVariabilityMillis }
    HealthConnectDataType.WEIGHT -> records<WeightRecord> { it.weight.inKilograms }
    HealthConnectDataType.BODY_FAT -> records<BodyFatRecord> { it.percentage.value }
    HealthConnectDataType.LEAN_BODY_MASS -> records<LeanBodyMassRecord> { it.mass.inKilograms }
    HealthConnectDataType.BONE_MASS -> records<BoneMassRecord> { it.mass.inKilograms }
    HealthConnectDataType.HYDRATION ->
        aggregated(HydrationRecord::class, HydrationRecord.VOLUME_TOTAL) {
            (it as androidx.health.connect.client.units.Volume).inMilliliters
        }
    HealthConnectDataType.NUTRITION_ENERGY ->
        aggregated(NutritionRecord::class, NutritionRecord.ENERGY_TOTAL) {
            (it as androidx.health.connect.client.units.Energy).inKilocalories
        }
    HealthConnectDataType.NUTRITION_PROTEIN -> nutrition(NutritionRecord.PROTEIN_TOTAL, grams = true)
    HealthConnectDataType.NUTRITION_CARBOHYDRATES -> nutrition(NutritionRecord.TOTAL_CARBOHYDRATE_TOTAL, grams = true)
    HealthConnectDataType.NUTRITION_FAT -> nutrition(NutritionRecord.TOTAL_FAT_TOTAL, grams = true)
    HealthConnectDataType.NUTRITION_SUGAR -> nutrition(NutritionRecord.SUGAR_TOTAL, grams = true)
    HealthConnectDataType.NUTRITION_FIBER -> nutrition(NutritionRecord.DIETARY_FIBER_TOTAL, grams = true)
    HealthConnectDataType.NUTRITION_CAFFEINE -> nutrition(NutritionRecord.CAFFEINE_TOTAL, grams = false)
    HealthConnectDataType.NUTRITION_SODIUM -> nutrition(NutritionRecord.SODIUM_TOTAL, grams = false)
    HealthConnectDataType.OXYGEN_SATURATION -> records<OxygenSaturationRecord> { it.percentage.value }
    HealthConnectDataType.RESPIRATORY_RATE -> records<RespiratoryRateRecord> { it.rate }
    HealthConnectDataType.BODY_TEMPERATURE -> records<BodyTemperatureRecord> { it.temperature.inCelsius }
    HealthConnectDataType.BLOOD_GLUCOSE -> records<BloodGlucoseRecord> { it.level.inMillimolesPerLiter }
    HealthConnectDataType.VO2_MAX -> records<Vo2MaxRecord> { it.vo2MillilitersPerMinuteKilogram }
}

/** The Health Connect permission needed to read [this] data type. */
fun HealthConnectDataType.readPermission(): String = HealthPermission.getReadPermission(source(this).record)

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
        return when (val source = source(type)) {
            is Source.Aggregated -> {
                val result: AggregationResult = client.aggregate(AggregateRequest(setOf(source.metric), range))
                result[source.metric]?.let(source.convert)
            }
            is Source.FromRecords<*> -> combine(type.aggregation, readValues(client, source, range))
        }
    }

    private suspend fun <T : Record> readValues(
        client: HealthConnectClient,
        source: Source.FromRecords<T>,
        range: TimeRangeFilter
    ): List<Double> {
        // Ascending by time, so the last element is the latest measurement
        val values = mutableListOf<Double>()
        var pageToken: String? = null
        do {
            val response = client.readRecords(ReadRecordsRequest(source.recordType, range, pageToken = pageToken))
            response.records.mapNotNullTo(values) { source.extract(it) }
            pageToken = response.pageToken
        } while (pageToken != null)
        return values
    }

    private fun clientOrNull(): HealthConnectClient? =
        if (healthConnectAvailability(context) == HealthConnectAvailability.AVAILABLE) {
            HealthConnectClient.getOrCreate(context)
        } else {
            null
        }
}

/** Combines the [values] of one day (ascending by time) as [aggregation] says; null without values. */
internal fun combine(aggregation: HealthConnectAggregation, values: List<Double>): Double? {
    if (values.isEmpty()) return null
    return when (aggregation) {
        HealthConnectAggregation.SUM -> values.sum()
        HealthConnectAggregation.AVERAGE -> values.average()
        HealthConnectAggregation.MIN -> values.min()
        HealthConnectAggregation.MAX -> values.max()
        HealthConnectAggregation.LAST -> values.last()
        HealthConnectAggregation.COUNT -> values.size.toDouble()
    }
}
