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

import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.list.views.CheckmarkButtonViewFactory
import org.isoron.uhabits.activities.habits.list.views.CheckmarkPanelViewFactory
import org.isoron.uhabits.activities.habits.list.views.HabitCardListView
import org.isoron.uhabits.activities.habits.list.views.HabitCardView
import org.isoron.uhabits.activities.habits.list.views.HabitCardViewState
import org.isoron.uhabits.activities.habits.list.views.NumberButtonViewFactory
import org.isoron.uhabits.activities.habits.list.views.NumberPanelViewFactory
import org.isoron.uhabits.activities.habits.list.views.RowShape
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.sharing.FriendShare
import org.isoron.uhabits.core.sharing.JointHabit
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsPresenter
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity
import org.isoron.uhabits.utils.dim
import org.isoron.uhabits.utils.sres
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/** The habit rows of a friend: the same row as in the habit list, read only, with the days above. */
class FriendHabitRows(
    private val activity: FriendsScreenActivity,
    private val preferences: Preferences
) {
    /** Friends' rows can be looked at, never toggled. */
    private val readOnly = object : HabitCardListView.Controller {}
    private val ui get() = activity.ui

    /** As many days as fit next to the name. */
    private val buttonCount: Int by lazy {
        val side = activity.resources.getDimension(R.dimen.listSideMargin)
        val width = activity.resources.displayMetrics.widthPixels - 2 * ui.dp(PAGE_MARGIN) - 2 * side
        val dimensions = View(activity)
        val name = max(width / 3, dimensions.dim(R.dimen.habitNameWidth))
        min(MAX_BUTTONS, max(0, ((width - name) / dimensions.dim(R.dimen.checkmarkWidth)).toInt()))
    }

    /** The weekdays and days of the month above the rows, newest first like the list. */
    fun days(): View {
        val row = LinearLayout(activity)
        row.gravity = Gravity.END
        val side = activity.resources.getDimensionPixelSize(R.dimen.listSideMargin)
        row.setPadding(side, ui.dp(6), side, 0)
        row.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        val today = getToday()
        var offsets = (0 until buttonCount).toList()
        if (preferences.isCheckmarkSequenceReversed) offsets = offsets.reversed()
        val width = View(activity).dim(R.dimen.checkmarkWidth).toInt()
        for (offset in offsets) {
            val date = today.minus(offset)
            val weekday = DayOfWeek.of(LocalDate.of(date.year, date.month, date.day).dayOfWeek.value)
                .getDisplayName(TextStyle.SHORT_STANDALONE, Locale.getDefault()).uppercase()
            val label = ui.text("$weekday\n${date.day}", 11f, R.attr.editorMuted, bold = true)
            label.gravity = Gravity.CENTER
            row.addView(label, LinearLayout.LayoutParams(width, WRAP_CONTENT))
        }
        return row
    }

    fun row(share: FriendShare, habit: Habit): View {
        val card = HabitCardView(activity, checkmarkPanels(), numberPanels(), readOnly)
        card.setState(
            HabitCardViewState(
                record = ListHabitsPresenter.cardState(habit, -share.id, buttonCount, cheatDayHistory = preferences.cheatDayHistory),
                selected = false,
                buttonCount = buttonCount,
                showStreak = preferences.isStreakFlameEnabled,
                readOnly = true,
                shape = RowShape.MIDDLE
            )
        )
        card.layoutParams = android.widget.FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        return card
    }

    /** What to say instead of, or below, a habit that is not up to date; null if it is. */
    fun status(share: FriendShare, loaded: Boolean): String? = when (share.status) {
        FriendShare.Status.ACTIVE ->
            if (loaded) null else activity.getString(R.string.friends_loading, sharingHost(share.serverUrl))
        FriendShare.Status.INACTIVE -> activity.getString(R.string.friends_status_inactive)
        FriendShare.Status.ENDED -> activity.getString(R.string.friends_status_ended)
        // After leaving, the friend takes the access away: that is not a removal of its own
        FriendShare.Status.REMOVED -> activity.getString(
            if (jointHabitEnded(share)) R.string.joint_share_over else R.string.friends_status_removed
        )
        FriendShare.Status.STALE -> activity.getString(R.string.friends_status_stale)
        // Never listed: it waits under "Waiting for you".
        FriendShare.Status.HELD -> null
    }

    /** Whether [share] is the habit of a member of a joint habit the user is out of. */
    private fun jointHabitEnded(share: FriendShare): Boolean {
        val id = share.metadata?.joint?.id ?: return false
        val component = (activity.application as HabitsApplication).component
        return component.jointHabitStore.findByJointId(id)?.state == JointHabit.State.ENDED
    }

    /** A status line inside a card. */
    fun statusLine(text: String): View = ui.text(text, 13f, R.attr.editorMuted).apply {
        setTextColor(sres.getColor(R.attr.editorMuted))
        setPadding(ui.dp(18), ui.dp(8), ui.dp(18), ui.dp(12))
    }

    private fun checkmarkPanels() =
        CheckmarkPanelViewFactory(activity, preferences, CheckmarkButtonViewFactory(activity, preferences))

    private fun numberPanels() =
        NumberPanelViewFactory(activity, preferences, NumberButtonViewFactory(activity, preferences))

    private companion object {
        const val PAGE_MARGIN = 16
        const val MAX_BUTTONS = 5
    }
}
