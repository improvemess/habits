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
import android.view.WindowManager
import org.isoron.uhabits.R
import org.isoron.uhabits.core.sharing.FriendConnections
import org.isoron.uhabits.core.sharing.FriendCrypto
import org.isoron.uhabits.core.sharing.FriendEntry
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.sharing.ui.ButtonKind
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity
import org.isoron.uhabits.sharing.ui.FriendsUi
import org.isoron.uhabits.sharing.ui.Tone
import org.isoron.uhabits.sharing.ui.margins

/** The status of a friend in words: "Checked", "Not checked" or "Connected service". */
fun friendChip(ui: FriendsUi, pin: FriendPin, status: FriendEntry.Status? = null): View {
    val (text, tone) = when {
        status == FriendEntry.Status.KEY_CHANGED -> R.string.friends_chip_key_changed to Tone.DANGER
        status == FriendEntry.Status.ENDED -> R.string.friends_chip_ended to Tone.NEUTRAL
        pin.mcp -> R.string.friends_ai_assistant to Tone.AI
        pin.verified -> R.string.fc_verified to Tone.OK
        else -> R.string.fc_not_verified to Tone.WARN
    }
    return ui.chip(ui.context.getString(text), tone)
}

/** The safety number (60 digits), four groups of five to a line, so that it fits a narrow screen. */
fun safetyNumber(ui: FriendsUi, label: Int, fingerprint: String): View {
    val number = ui.text(
        fingerprint.chunked(GROUP_DIGITS).chunked(GROUPS_PER_LINE).joinToString("\n") { it.joinToString(" ") },
        16f
    )
    number.typeface = android.graphics.Typeface.MONOSPACE
    number.setTextIsSelectable(true)
    number.contentDescription = FriendCrypto.displayFingerprint(fingerprint)
    val view = ui.column(ui.text(ui.context.getString(label), 13f, R.attr.editorMuted), number)
    view.margins(bottom = 8)
    return view
}

/** Asks for the name friends see, and keeps it. */
fun FriendsScreenActivity.editOwnName(friends: FriendConnections, onSaved: () -> Unit) {
    nameSheet(
        getString(R.string.friends_name_title),
        getString(R.string.friends_name_hint),
        friends.ownDisplayName.orEmpty(),
        allowEmpty = false
    ) {
        friends.ownDisplayName = it
        onSaved()
    }
}

/** A sheet with one name field and a button to save it. */
fun FriendsScreenActivity.nameSheet(
    title: String,
    message: String,
    value: String,
    allowEmpty: Boolean,
    onSave: (String) -> Unit
) {
    val (row, input) = ui.inputRow(getString(R.string.friends_name_label), value, "", MAX_NAME)
    row.background = ui.rounded(ui.color(R.attr.editorBackground), 16)
    lateinit var dialog: com.google.android.material.bottomsheet.BottomSheetDialog
    val save = ui.button(getString(R.string.save)) {
        val name = input.text.toString().trim()
        if (name.isNotEmpty() || allowEmpty) {
            dialog.dismiss()
            onSave(name)
        }
    }
    save.margins(top = 12)
    dialog = sheet(title, ui.paragraph(message, muted = true), row, save)
    dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
}

/** A confirmation as a bottom sheet: what happens, what stays, the action and Cancel. */
fun FriendsScreenActivity.confirmSheet(
    title: String,
    message: String,
    note: String?,
    action: String,
    onConfirm: () -> Unit
) {
    lateinit var dialog: com.google.android.material.bottomsheet.BottomSheetDialog
    val confirm = ui.button(action, ButtonKind.DESTRUCTIVE) {
        dialog.dismiss()
        onConfirm()
    }
    val cancel = ui.button(getString(android.R.string.cancel), ButtonKind.TEXT) { dialog.dismiss() }
    cancel.margins(top = 8)
    val views = mutableListOf<View>(ui.paragraph(message))
    note?.let { views.add(ui.paragraph(it, muted = true)) }
    views.add(confirm)
    views.add(cancel)
    dialog = sheet(title, *views.toTypedArray())
}

private const val GROUP_DIGITS = 5
private const val GROUPS_PER_LINE = 4
private const val MAX_NAME = 40
