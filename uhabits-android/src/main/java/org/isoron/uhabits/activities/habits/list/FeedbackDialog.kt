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

package org.isoron.uhabits.activities.habits.list

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.widget.CheckBox
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.BuildConfig
import org.isoron.uhabits.R
import org.isoron.uhabits.core.feedback.FeedbackType
import org.isoron.uhabits.core.feedback.FeedbackUrlBuilder

/**
 * Lets the user write feedback, a bug report or a feature request and opens it as a pre-filled
 * GitHub issue in the browser (#524). Nothing is sent by the app itself; the user sees the exact
 * link and submits the issue in the browser. No habit data is ever included.
 */
object FeedbackDialog {
    fun deviceInfo(): String =
        "App version: ${BuildConfig.VERSION_NAME}\n" +
            "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "Device: ${Build.MANUFACTURER} ${Build.MODEL}"

    fun show(activity: AppCompatActivity) {
        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_feedback, null)
        val group = view.findViewById<RadioGroup>(R.id.feedbackType)
        val text = view.findViewById<EditText>(R.id.feedbackText)
        val device = view.findViewById<CheckBox>(R.id.feedbackDeviceInfo)
        val preview = view.findViewById<TextView>(R.id.feedbackPreview)

        fun type() = when (group.checkedRadioButtonId) {
            R.id.feedbackTypeBug -> FeedbackType.BUG
            R.id.feedbackTypeFeature -> FeedbackType.FEATURE
            else -> FeedbackType.FEEDBACK
        }

        fun url() = FeedbackUrlBuilder.build(
            type(),
            text.text.toString(),
            if (device.isChecked) deviceInfo() else null,
        )

        fun refresh() {
            preview.text = url()
        }
        refresh()
        group.setOnCheckedChangeListener { _, _ -> refresh() }
        device.setOnCheckedChangeListener { _, _ -> refresh() }
        text.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) = Unit
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) = refresh()
        })

        AlertDialog.Builder(activity)
            .setTitle(R.string.send_feedback)
            .setView(view)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.feedback_open_browser) { _, _ ->
                try {
                    activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url())))
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(activity, R.string.feedback_no_browser, Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }
}
