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

import android.util.Log
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.core.sharing.FriendShare
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity

/** Lives as long as the process, so that a started join is finished. */
private val joining = MainScope()

/**
 * "Do it together": creates the own habit of the invitation in [share] and
 * opens its members, which connects them. [onFailed] restores the screen.
 */
fun FriendsScreenActivity.joinJointHabit(share: FriendShare, onFailed: () -> Unit) {
    val component = (application as HabitsApplication).component
    joining.launch {
        try {
            val habit = component.jointGroups.join(share)
            if (!isDestroyed) {
                startActivity(JointHabitActivity.intent(this@joinJointHabit, habit))
                finish()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("JointHabits", "Joining failed", e)
            Toast.makeText(applicationContext, R.string.joint_join_failed, Toast.LENGTH_LONG).show()
            if (!isDestroyed) onFailed()
        }
    }
}
