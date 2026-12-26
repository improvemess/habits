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
package org.isoron.uhabits.core.models

import org.isoron.platform.Synchronized
import org.isoron.platform.time.LocalDate
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/** A point on the map, rounded to about a kilometer: more precision is neither needed nor kept (see #230). */
data class HomePoint(val latitude: Double, val longitude: Double) {
    /** Distance to [other] in kilometers (haversine). */
    fun distanceKm(other: HomePoint): Double {
        val dLat = (other.latitude - latitude).toRadians()
        val dLon = (other.longitude - longitude).toRadians()
        val a = sin(dLat / 2).pow(2) +
            cos(latitude.toRadians()) * cos(other.latitude.toRadians()) * sin(dLon / 2).pow(2)
        return 2 * EARTH_RADIUS_KM * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    private fun Double.toRadians() = this * PI / 180.0

    companion object {
        private const val EARTH_RADIUS_KM = 6371.0

        fun rounded(latitude: Double, longitude: Double) =
            HomePoint(round(latitude * 100) / 100, round(longitude * 100) / 100)
    }
}

/** Where the device is right now, as far as known: a [country] (ISO 3166 code), a [point], or both. */
data class DeviceLocation(val country: String? = null, val point: HomePoint? = null)

/**
 * "Pause automatically when outside <area>" of a habit (see #230). The area is a list of
 * [countries] (ISO 3166-1 alpha-2, upper case), a [home] point with a radius, or both; the device is
 * inside if it is in one of the countries or within the radius. Off by default. A habit without
 * any area is never paused.
 */
data class AutoPauseSettings(
    val enabled: Boolean = false,
    val countries: List<String> = emptyList(),
    val home: HomePoint? = null,
    val radiusKm: Int = DEFAULT_RADIUS_KM
) {
    /** Whether the area is complete enough to decide anything. */
    val hasArea: Boolean get() = countries.isNotEmpty() || home != null

    val isActive: Boolean get() = enabled && hasArea

    /**
     * Whether [location] is outside the area: true for outside, false for inside and null if it
     * cannot be told (not active, or the location lacks what the area needs). Unknown never
     * pauses and never resumes.
     */
    fun isOutside(location: DeviceLocation): Boolean? {
        if (!isActive) return null
        val country = location.country?.uppercase()
        val point = location.point
        val countryChecked = countries.isNotEmpty() && country != null
        val pointChecked = home != null && point != null
        if (countryChecked && country in countries) return false
        if (pointChecked && home!!.distanceKm(point!!) <= radiusKm) return false
        // Outside every part of the area that was checked. That only proves "outside" if all parts
        // of the area could be checked.
        val complete = (countries.isEmpty() || countryChecked) && (home == null || pointChecked)
        return if (complete) true else null
    }

    /** Text for the database: empty for the defaults, otherwise `enabled;countries;lat,lon;radius`. */
    fun encode(): String {
        if (this == AutoPauseSettings()) return ""
        val point = home?.let { "${it.latitude},${it.longitude}" } ?: ""
        return "${if (enabled) 1 else 0};${countries.joinToString(",")};$point;$radiusKm"
    }

    companion object {
        const val DEFAULT_RADIUS_KM = 50
        const val MIN_RADIUS_KM = 5
        const val MAX_RADIUS_KM = 500

        /** Reads [encode]d text; anything unreadable means "off", so a damaged value never pauses. */
        fun decode(text: String?): AutoPauseSettings {
            if (text.isNullOrBlank()) return AutoPauseSettings()
            val parts = text.split(";")
            if (parts.size != 4) return AutoPauseSettings()
            val countries = parts[1].split(",").map { it.trim().uppercase() }.filter { it.length == 2 }
            val coords = parts[2].split(",")
            val home = if (coords.size == 2) {
                val lat = coords[0].toDoubleOrNull()
                val lon = coords[1].toDoubleOrNull()
                if (lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0) {
                    HomePoint(lat, lon)
                } else {
                    null
                }
            } else {
                null
            }
            val radius = parts[3].toIntOrNull()?.coerceIn(MIN_RADIUS_KM, MAX_RADIUS_KM) ?: DEFAULT_RADIUS_KM
            return AutoPauseSettings(parts[0] == "1", countries.distinct(), home, radius)
        }
    }
}

/**
 * The days on which a habit was paused automatically, plus the days on which the user overrode
 * that. Only the result per day is stored (see #230): days inside the area are absent, and a day
 * of the past is never rewritten, so changing the area cannot change history. This base
 * implementation keeps everything in memory; subclasses may persist it.
 */
open class AutoPauseDays {
    private val outside = HashSet<Int>()
    private val overridden = HashSet<Int>()

    @Synchronized
    open fun getOutsideDays(): Set<LocalDate> = outside.map { LocalDate(it) }.toSet()

    @Synchronized
    open fun getOverriddenDays(): Set<LocalDate> = overridden.map { LocalDate(it) }.toSet()

    /** Marks [day] as paused automatically, unless the user overrode it. */
    @Synchronized
    open fun setOutside(day: LocalDate) {
        if (day.daysSince2000 in overridden) return
        outside.add(day.daysSince2000)
    }

    /** [day] was inside: removes the automatic pause (an override stays, it is harmless). */
    @Synchronized
    open fun setInside(day: LocalDate) {
        outside.remove(day.daysSince2000)
    }

    /** The user resumed the habit on [day] although the device is outside the area. */
    @Synchronized
    open fun override(day: LocalDate) {
        outside.remove(day.daysSince2000)
        overridden.add(day.daysSince2000)
    }

    /** Takes back an override: [day] is paused automatically again. */
    @Synchronized
    open fun removeOverride(day: LocalDate) {
        overridden.remove(day.daysSince2000)
        outside.add(day.daysSince2000)
    }

    @Synchronized
    open fun clear() {
        outside.clear()
        overridden.clear()
    }

    /** Adds a stored day as it is, without the override rule (loading and importing). */
    @Synchronized
    open fun restore(day: LocalDate, isOverridden: Boolean) {
        if (isOverridden) overridden.add(day.daysSince2000) else outside.add(day.daysSince2000)
    }

    fun isAutoPaused(day: LocalDate): Boolean = day in getOutsideDays()

    fun isOverridden(day: LocalDate): Boolean = day in getOverriddenDays()

    fun isEmpty(): Boolean = getOutsideDays().isEmpty() && getOverriddenDays().isEmpty()
}

/** Decides what the daily location check means for the habits (see #230). */
object AutoPauseChecker {
    /**
     * Records for [today] whether the device is outside the area of each habit with an active
     * auto-pause. A null [location] (no fix and no country) leaves everything as it is. Returns
     * the habits whose automatic pause for today changed.
     */
    fun apply(habits: Iterable<Habit>, today: LocalDate, location: DeviceLocation?): List<Habit> {
        if (location == null) return emptyList()
        val changed = mutableListOf<Habit>()
        for (habit in habits) {
            val outside = habit.autoPause.isOutside(location) ?: continue
            val days = habit.autoPauseDays
            val before = days.isAutoPaused(today)
            if (outside) days.setOutside(today) else days.setInside(today)
            if (days.isAutoPaused(today) != before) changed.add(habit)
        }
        return changed
    }
}
