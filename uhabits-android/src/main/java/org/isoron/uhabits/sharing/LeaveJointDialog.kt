/*
 * Copyright (C) 2016-2026 Álinson Santos Xavier <git@axavier.org>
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

import android.content.Context
import androidx.appcompat.app.AlertDialog
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit

/**
 * Asks before joint habits among [habits] are left to archive them, or to
 * [delete] all of [habits]. [onConfirmed] gets whether to continue alone,
 * which only archiving offers.
 */
fun leaveJointDialog(
    context: Context,
    habits: List<Habit>,
    isMember: (Habit) -> Boolean,
    privateMode: Boolean,
    delete: Boolean,
    onConfirmed: (continueAlone: Boolean) -> Unit
): AlertDialog {
    val members = habits.filter(isMember)
    val names = context.joinNames(members.map { "“${it.shownName(privateMode)}”" })
    val builder = AlertDialog.Builder(context).setNegativeButton(android.R.string.cancel, null)
    if (delete) {
        var message = context.getString(R.string.joint_delete_message, names)
        if (members.size < habits.size) message += "\n\n" + context.getString(R.string.joint_delete_others)
        builder.setTitle(R.string.joint_delete_title)
            .setMessage(message)
            .setPositiveButton(R.string.joint_delete_confirm) { _, _ -> onConfirmed(false) }
    } else {
        builder.setTitle(R.string.joint_archive_title)
            .setMessage(context.getString(R.string.joint_archive_message, names))
            .setPositiveButton(R.string.joint_continue_alone) { _, _ -> onConfirmed(true) }
            .setNeutralButton(R.string.joint_just_leave) { _, _ -> onConfirmed(false) }
    }
    return builder.create()
}
