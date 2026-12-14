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

import android.content.Context
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.RelativeLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import me.tatarka.inject.annotations.Inject
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.BottomTabs
import org.isoron.uhabits.activities.common.views.ScrollableChart
import org.isoron.uhabits.activities.common.views.TaskProgressBar
import org.isoron.uhabits.activities.habits.list.views.EmptyListView
import org.isoron.uhabits.activities.habits.list.views.EmptyListViewState
import org.isoron.uhabits.activities.habits.list.views.EmptyMode
import org.isoron.uhabits.activities.habits.list.views.HabitCardListAdapter
import org.isoron.uhabits.activities.habits.list.views.HabitCardListView
import org.isoron.uhabits.activities.habits.list.views.HabitCardListViewFactory
import org.isoron.uhabits.activities.habits.list.views.HeaderState
import org.isoron.uhabits.activities.habits.list.views.HeaderView
import org.isoron.uhabits.activities.habits.list.views.HintView
import org.isoron.uhabits.core.models.ModelObservable
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.tasks.TaskRunner
import org.isoron.uhabits.core.ui.screens.habits.list.HintPresenterFactory
import org.isoron.uhabits.core.utils.MidnightTimer
import org.isoron.uhabits.inject.ActivityContext
import org.isoron.uhabits.inject.ActivityScope
import org.isoron.uhabits.utils.addAtBottom
import org.isoron.uhabits.utils.addAtTop
import org.isoron.uhabits.utils.addBelow
import org.isoron.uhabits.utils.buildToolbar
import org.isoron.uhabits.utils.currentTheme
import org.isoron.uhabits.utils.dim
import org.isoron.uhabits.utils.dp
import org.isoron.uhabits.utils.setupToolbar
import org.isoron.uhabits.utils.sres
import kotlin.math.max
import kotlin.math.min

/** Number of days loaded when the list is opened. */
const val INITIAL_CHECKMARK_COUNT = 14

/** Number of additional days loaded each time the user scrolls close to the oldest loaded day. */
const val CHECKMARK_LOAD_STEP = 14

/** Upper limit of days the list can load. */
const val MAX_CHECKMARK_COUNT = 365

private const val LOAD_AHEAD_DAYS = 3

@Inject
@ActivityScope
class ListHabitsRootView(
    @ActivityContext context: Context,
    hintPresenterFactory: HintPresenterFactory,
    preferences: Preferences,
    midnightTimer: MidnightTimer,
    runner: TaskRunner,
    private val listAdapter: HabitCardListAdapter,
    habitCardListViewFactory: HabitCardListViewFactory
) : FrameLayout(context), ModelObservable.Listener {

    val listView: HabitCardListView = habitCardListViewFactory.create()
    val llEmpty = EmptyListView(context)
    val tbar = buildToolbar()
    val progressBar = TaskProgressBar(context, runner)
    val hintView: HintView
    val header = HeaderView(context, preferences, midnightTimer)
    val tabs = BottomTabs(context, BottomTabs.Tab.LIST)

    init {
        val hints = resources.getStringArray(R.array.hints)
        hintView = HintView(context, hintPresenterFactory.create(hints))

        ViewCompat.setOnApplyWindowInsetsListener(tabs) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, 0, 0, bars.bottom)
            insets
        }

        val rootView = RelativeLayout(context).apply {
            background = sres.getDrawable(R.attr.editorBackground)
            addAtTop(tbar)
            addAtBottom(tabs)
            addBelow(header, tbar)
            addBelow(listView, header, height = MATCH_PARENT) { it.addRule(RelativeLayout.ABOVE, tabs.id) }
            addBelow(llEmpty, header, height = MATCH_PARENT) { it.addRule(RelativeLayout.ABOVE, tabs.id) }
            addBelow(progressBar, header) {
                it.topMargin = dp(-6.0f).toInt()
            }
            addBelow(hintView, header) {
                it.removeRule(RelativeLayout.BELOW)
                it.addRule(RelativeLayout.ABOVE, tabs.id)
            }
        }
        rootView.setupToolbar(
            toolbar = tbar,
            title = resources.getString(R.string.main_activity_title),
            color = PaletteColor(17),
            displayHomeAsUpEnabled = false,
            theme = currentTheme()
        )
        addView(rootView, MATCH_PARENT, MATCH_PARENT)
        listAdapter.setListView(listView)
        listView.horizontalScrollTarget = header
    }

    override fun onModelChange() {
        updateEmptyView()
    }

    private fun setupControllers() {
        header.setScrollController(
            object : ScrollableChart.ScrollController {
                override fun onDataOffsetChanged(newDataOffset: Int) {
                    listView.setDataOffset(newDataOffset)
                    loadMoreDaysIfNeeded(newDataOffset)
                }

                override fun onScrollFractionChanged(fraction: Float) {
                    listView.setScrollFraction(fraction)
                }
            }
        )
    }

    /**
     * Number of days for which data is currently loaded. Starts small and grows in steps while
     * the user scrolls back in time.
     */
    var loadedDays = INITIAL_CHECKMARK_COUNT
        private set

    /** Called after [loadedDays] has grown, so the list can reload its data. */
    var onLoadedDaysChanged: () -> Unit = {}

    private fun loadMoreDaysIfNeeded(dataOffset: Int) {
        val count = listView.checkmarkCount
        if (loadedDays >= MAX_CHECKMARK_COUNT) return
        if (dataOffset + count < loadedDays - LOAD_AHEAD_DAYS) return
        loadedDays = min(MAX_CHECKMARK_COUNT, loadedDays + CHECKMARK_LOAD_STEP)
        header.setState(HeaderState(count, max(loadedDays - count, 0)))
        post { onLoadedDaysChanged() }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        setupControllers()
        listAdapter.observable.addListener(this)
    }

    override fun onDetachedFromWindow() {
        listAdapter.observable.removeListener(this)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val count = getCheckmarkCount()
        if (count > loadedDays) {
            loadedDays = count
            post { onLoadedDaysChanged() }
        }
        header.setState(HeaderState(count, max(loadedDays - count, 0)))
        listView.checkmarkCount = count
        super.onSizeChanged(w, h, oldw, oldh)
    }

    private fun getCheckmarkCount(): Int {
        val nameWidth = dim(R.dimen.habitNameWidth)
        val buttonWidth = dim(R.dimen.checkmarkWidth)
        val labelWidth = max((measuredWidth / 3).toFloat(), nameWidth)
        val buttonCount = ((measuredWidth - labelWidth) / buttonWidth).toInt()
        return min(MAX_CHECKMARK_COUNT, max(0, buttonCount))
    }

    private fun updateEmptyView() {
        val mode = if (listAdapter.itemCount == 0) {
            if (listAdapter.hasNoHabit()) {
                EmptyMode.EMPTY
            } else {
                EmptyMode.DONE
            }
        } else {
            EmptyMode.HIDDEN
        }
        llEmpty.setState(EmptyListViewState(mode))
    }
}
