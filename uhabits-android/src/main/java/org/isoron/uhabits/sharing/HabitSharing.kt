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

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit

/** Where "sharing" of a habit leads: to who can see it, or to sharing it if nobody was given it yet. */
fun sharingIntent(context: Context, habit: Habit): Intent {
    val component = (context.applicationContext as HabitsApplication).component
    val target = if (component.sharingService.sharesOf(habit).isEmpty()) {
        ShareHabitActivity::class.java
    } else {
        HabitAccessActivity::class.java
    }
    return Intent(context, target).setData(Uri.parse(habit.uriString))
}

/** The same for the habit at [uri]; null if there is none. */
fun sharingIntent(context: Context, uri: Uri): Intent? {
    val component = (context.applicationContext as HabitsApplication).component
    return component.habitList.getById(ContentUris.parseId(uri))?.let { sharingIntent(context, it) }
}

/** "Anna", "Anna and Ben", "Anna, Ben and Carol". */
fun Context.joinNames(names: List<String>): String =
    if (names.size < 2) {
        names.joinToString()
    } else {
        getString(R.string.share_names_and, names.dropLast(1).joinToString(", "), names.last())
    }
