/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify it under the terms
 * of the GNU General Public License as published by the Free Software Foundation, either version
 * 3 of the License, or (at your option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See
 * the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If
 * not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.autopause

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import org.isoron.uhabits.core.models.DeviceLocation
import org.isoron.uhabits.core.models.HomePoint
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Finds out roughly where the device is, for the automatic pause (see #230). Only platform APIs are
 * used (no Google Play Services), only coarse location, and only when asked: nothing is tracked,
 * stored or sent. The result is used once and thrown away.
 */
class DeviceLocator(private val context: Context) {
    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * The country and, with the permission, the coarse position. Blocks for a few seconds at most,
     * so call it from a background thread. Null if nothing is known.
     *
     * The country comes from the mobile network (works offline and needs no permission); without a
     * network, from the position through the geocoder of the device, and as a last resort from the
     * SIM. The position is only looked up if [needPoint] or no country is known yet.
     */
    fun locate(needPoint: Boolean, needCountry: Boolean): DeviceLocation? {
        var country = if (needCountry) networkCountry() else null
        val point = if (hasPermission() && (needPoint || (needCountry && country == null))) coarsePoint() else null
        if (needCountry && country == null && point != null) country = countryOf(point)
        if (needCountry && country == null) country = simCountry()
        if (country == null && point == null) return null
        return DeviceLocation(country, point?.let { HomePoint.rounded(it.latitude, it.longitude) })
    }

    private fun telephony() = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager

    private fun networkCountry(): String? =
        telephony()?.networkCountryIso?.takeIf { it.length == 2 }?.uppercase()

    private fun simCountry(): String? =
        telephony()?.simCountryIso?.takeIf { it.length == 2 }?.uppercase()

    @SuppressLint("MissingPermission")
    private fun coarsePoint(): Location? {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val now = System.currentTimeMillis()
        val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        val last = providers.mapNotNull {
            try {
                manager.getLastKnownLocation(it)
            } catch (e: Exception) {
                Log.w(TAG, "No last known location from $it", e)
                null
            }
        }.maxByOrNull { it.time }
        // A position of the last two hours is good enough for an area of tens of kilometers
        if (last != null && now - last.time < FRESH_MILLIS) return last
        val fresh = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) currentLocation(manager) else null
        return fresh ?: last?.takeIf { now - it.time < MAX_AGE_MILLIS }
    }

    @SuppressLint("MissingPermission")
    private fun currentLocation(manager: LocationManager): Location? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        if (!manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) return null
        val latch = CountDownLatch(1)
        var result: Location? = null
        val signal = CancellationSignal()
        try {
            manager.getCurrentLocation(
                LocationManager.NETWORK_PROVIDER,
                signal,
                { it.run() }
            ) {
                result = it
                latch.countDown()
            }
            if (!latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) signal.cancel()
        } catch (e: Exception) {
            Log.w(TAG, "No current location", e)
        }
        return result
    }

    @Suppress("DEPRECATION")
    private fun countryOf(point: Location): String? {
        if (!Geocoder.isPresent()) return null
        return try {
            Geocoder(context).getFromLocation(point.latitude, point.longitude, 1)
                ?.firstOrNull()?.countryCode?.takeIf { it.length == 2 }?.uppercase()
        } catch (e: Exception) {
            Log.w(TAG, "No country for the position", e)
            null
        }
    }

    companion object {
        private const val TAG = "DeviceLocator"
        private const val FRESH_MILLIS = 2 * 60 * 60 * 1000L
        private const val MAX_AGE_MILLIS = 24 * 60 * 60 * 1000L
        private const val TIMEOUT_SECONDS = 20L
    }
}
