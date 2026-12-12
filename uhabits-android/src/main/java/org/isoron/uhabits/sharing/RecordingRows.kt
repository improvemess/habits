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
package org.isoron.uhabits.sharing

import android.view.View
import android.widget.LinearLayout
import androidx.appcompat.widget.SwitchCompat
import org.isoron.uhabits.R
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.ShareWriter
import org.isoron.uhabits.sharing.ui.ButtonKind
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity
import org.isoron.uhabits.sharing.ui.margins

/**
 * Below a friend: the switch "Can record entries" (#371) and, while it is on,
 * "How far back". [days] is null while the friend may not record.
 */
fun FriendsScreenActivity.recordingRows(
    name: String,
    days: Int?,
    enabled: Boolean,
    onSwitch: (SwitchCompat, Boolean) -> Unit,
    onDays: (Int) -> Unit
): List<View> {
    lateinit var toggle: SwitchCompat
    toggle = ui.switch(days != null, getString(R.string.write_can_record_name, name)) { onSwitch(toggle, it) }
    toggle.isEnabled = enabled
    val allow = ui.row(
        getString(R.string.write_can_record),
        tail = toggle,
        onClick = if (enabled) ({ toggle.toggle() }) else null
    )
    if (days == null) return listOf(allow)

    fun step(label: String, description: Int, value: Int): View {
        val button = ui.rowButton(label, ButtonKind.SECONDARY) { onDays(value) }
        button.contentDescription = getString(description)
        button.isEnabled = enabled && value in ShareWriter.DEFAULT_DAYS_BACK..ShareWriter.MAX_DAYS_BACK
        return button
    }

    val steps = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(step("\u2212", R.string.write_day_less, days - 1))
        val more = step("+", R.string.write_day_more, days + 1)
        addView(more)
        more.margins(left = 8)
    }
    val value = if (days == ShareWriter.DEFAULT_DAYS_BACK) {
        getString(R.string.write_today_yesterday)
    } else {
        getString(R.string.write_last_days, days)
    }
    val howFar = ui.row(value, label = getString(R.string.write_how_far), tail = steps)
    howFar.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    return listOf(allow, howFar)
}

/** Before a friend who was not checked may record entries: compare first, or allow anyway. */
fun FriendsScreenActivity.confirmRecording(friend: FriendPin, onAllow: () -> Unit) {
    val name = friendName(friend)
    lateinit var dialog: com.google.android.material.bottomsheet.BottomSheetDialog
    val compare = ui.button(getString(R.string.friends_compare_emojis)) {
        dialog.dismiss()
        startActivity(CompareActivity.intent(this, friend.serverUrl, friend.personId))
    }
    val allow = ui.button(getString(R.string.write_allow_anyway), ButtonKind.SECONDARY) {
        dialog.dismiss()
        onAllow()
    }
    allow.margins(top = 8)
    val cancel = ui.button(getString(android.R.string.cancel), ButtonKind.TEXT) { dialog.dismiss() }
    cancel.margins(top = 8)
    dialog = sheet(
        getString(R.string.write_unchecked_title, name),
        ui.paragraph(getString(R.string.write_unchecked_message, name)),
        compare,
        allow,
        cancel
    )
}
