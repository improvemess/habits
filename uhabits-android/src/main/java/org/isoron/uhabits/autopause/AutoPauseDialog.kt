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

import android.app.Activity
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.AutoPauseSettings
import org.isoron.uhabits.core.models.HomePoint
import org.isoron.uhabits.databinding.DialogAutoPauseBinding
import java.util.Locale
import kotlin.concurrent.thread

/**
 * "Pause automatically when outside an area" (see #230): turns the setting on or off and edits the
 * area (countries and/or a home point with a radius). Off by default; the permission for the
 * approximate location is only asked for here, after an explanation, and only if the area needs
 * it. [requestPermission] asks the system and reports whether it was granted.
 */
class AutoPauseDialog(
    private val activity: Activity,
    private val current: AutoPauseSettings,
    private val dialogTheme: Int,
    private val requestPermission: (onResult: (Boolean) -> Unit) -> Unit,
    private val onSaved: (AutoPauseSettings) -> Unit
) {
    private val binding = DialogAutoPauseBinding.inflate(LayoutInflater.from(activity))
    private val locator = DeviceLocator(activity)
    private var home: HomePoint? = current.home

    fun show() {
        binding.autoPauseSwitch.isChecked = current.enabled
        binding.autoPauseCountries.setText(current.countries.joinToString(", "))
        binding.autoPauseRadius.setText(current.radiusKm.toString())
        binding.autoPauseSwitch.setOnCheckedChangeListener { _, _ -> updateFields() }
        binding.autoPauseUseLocation.setOnClickListener { useCurrentLocation() }
        binding.autoPauseClearHome.setOnClickListener {
            home = null
            updateFields()
        }
        updateFields()
        val dialog = MaterialAlertDialogBuilder(activity, dialogTheme)
            .setTitle(R.string.auto_pause)
            .setView(binding.root)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            // Validates first, so the dialog stays open on a mistake
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (save()) dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun updateFields() {
        binding.autoPauseFields.visibility = if (binding.autoPauseSwitch.isChecked) View.VISIBLE else View.GONE
        val point = home
        binding.autoPauseHome.text = if (point == null) {
            activity.getString(R.string.auto_pause_home_none)
        } else {
            activity.getString(R.string.auto_pause_home_set, point.latitude, point.longitude)
        }
        binding.autoPauseClearHome.visibility = if (point == null) View.GONE else View.VISIBLE
        binding.autoPauseUseLocation.setText(
            if (point == null) R.string.auto_pause_use_location else R.string.auto_pause_use_location_again
        )
    }

    private fun parseCountries(): List<String>? {
        val parts = binding.autoPauseCountries.text.toString()
            .split(',', ' ', ';').map { it.trim().uppercase(Locale.ROOT) }.filter { it.isNotEmpty() }
        if (parts.any { it.length != 2 || !it.all { c -> c in 'A'..'Z' } }) return null
        return parts.distinct()
    }

    private fun save(): Boolean {
        if (!binding.autoPauseSwitch.isChecked) {
            onSaved(current.copy(enabled = false))
            return true
        }
        val countries = parseCountries()
        if (countries == null) {
            binding.autoPauseCountries.error = activity.getString(R.string.auto_pause_countries_invalid)
            return false
        }
        val radius = (binding.autoPauseRadius.text.toString().toIntOrNull() ?: AutoPauseSettings.DEFAULT_RADIUS_KM)
            .coerceIn(AutoPauseSettings.MIN_RADIUS_KM, AutoPauseSettings.MAX_RADIUS_KM)
        val settings = AutoPauseSettings(true, countries, home, radius)
        if (!settings.hasArea) {
            Toast.makeText(activity, R.string.auto_pause_area_missing, Toast.LENGTH_LONG).show()
            return false
        }
        onSaved(settings)
        // A home area needs the position; countries mostly work without it (mobile network)
        if (home != null && !locator.hasPermission()) askForPermission { }
        return true
    }

    /** Explains why the approximate location is needed before the system asks. */
    private fun askForPermission(onResult: (Boolean) -> Unit) {
        if (locator.hasPermission()) {
            onResult(true)
            return
        }
        MaterialAlertDialogBuilder(activity, dialogTheme)
            .setTitle(R.string.auto_pause_permission_title)
            .setMessage(R.string.auto_pause_permission_message)
            .setPositiveButton(R.string.auto_pause_permission_continue) { _, _ ->
                requestPermission { granted ->
                    if (!granted) Toast.makeText(activity, R.string.auto_pause_permission_denied, Toast.LENGTH_LONG).show()
                    onResult(granted)
                }
            }
            .setNegativeButton(android.R.string.cancel) { _, _ -> onResult(false) }
            .show()
    }

    private fun useCurrentLocation() {
        askForPermission { granted ->
            if (!granted) return@askForPermission
            binding.autoPauseUseLocation.isEnabled = false
            thread {
                val point = locator.locate(needPoint = true, needCountry = false)?.point
                activity.runOnUiThread {
                    binding.autoPauseUseLocation.isEnabled = true
                    if (point == null) {
                        Toast.makeText(activity, R.string.auto_pause_location_failed, Toast.LENGTH_LONG).show()
                    } else {
                        home = point
                        updateFields()
                    }
                }
            }
        }
    }
}
