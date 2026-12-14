/*
 * Copyright (C) 2016-2021 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.timer

import android.app.Activity
import android.app.Application
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.HabitTimer

/**
 * Shows every running habit timer as a small floating popup on top of whatever screen of the app
 * is in the foreground (see #415). The timers themselves live in the preferences, so the popup
 * survives navigation and the activity being recreated: it is rebuilt whenever an activity resumes
 * and refreshes itself every second while it is visible. Tapping the time opens the habit, the
 * button stops the timer.
 */
class TimerPopup(private val app: Application) : Application.ActivityLifecycleCallbacks {
    private var current: Activity? = null
    private var container: LinearLayout? = null
    private val tick = object : Runnable {
        override fun run() {
            refresh()
            container?.postDelayed(this, 1000)
        }
    }

    fun register() = app.registerActivityLifecycleCallbacks(this)

    override fun onActivityResumed(activity: Activity) {
        detach()
        val content = activity.findViewById<ViewGroup>(android.R.id.content) as? FrameLayout ?: return
        val density = activity.resources.displayMetrics.density
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            elevation = 12 * density
        }
        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        )
        content.addView(box, params)
        val margin = (8 * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(box) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            (v.layoutParams as FrameLayout.LayoutParams).setMargins(bars.left + margin, margin, bars.right + margin, bars.bottom + margin)
            v.requestLayout()
            insets
        }
        ViewCompat.requestApplyInsets(box)
        current = activity
        container = box
        tick.run()
    }

    override fun onActivityPaused(activity: Activity) {
        if (current === activity) detach()
    }

    private fun detach() {
        container?.removeCallbacks(tick)
        (container?.parent as? ViewGroup)?.removeView(container)
        container = null
        current = null
    }

    private fun refresh() {
        val box = container ?: return
        val activity = current ?: return
        val component = (app as HabitsApplication).component
        val habitList = component.habitList
        val shown = component.preferences.getRunningTimers().filter { habitList.getById(it.habitId) != null }
        if (shown.isEmpty()) {
            box.removeAllViews()
            box.tag = null
            box.visibility = View.GONE
            return
        }
        box.visibility = View.VISIBLE
        // Rebuild only when the set of timers changes; otherwise just update the texts
        val ids = shown.map { it.habitId to it.isCountdown }
        if (box.tag != ids) {
            box.tag = ids
            box.removeAllViews()
            for (timer in shown) box.addView(buildRow(activity, timer.habitId, timer.isCountdown))
        }
        val now = System.currentTimeMillis()
        for (i in shown.indices) {
            val row = box.getChildAt(i) as LinearLayout
            val label = row.getChildAt(0) as TextView
            label.text = habitList.getById(shown[i].habitId)!!.shownName(component.preferences.isPrivateMode) + "  " +
                HabitTimer.formatElapsed(
                    if (shown[i].isCountdown) shown[i].remainingMillis(now) else shown[i].elapsedMillis(now)
                )
            if (shown[i].isCountdown) {
                // The first action is Pause, or Resume while the countdown is paused (see #490)
                val pause = (row.getChildAt(1) as LinearLayout).getChildAt(0) as TextView
                pause.text = activity.getString(if (shown[i].isPaused) R.string.timer_resume else R.string.timer_pause)
            }
        }
    }

    private fun buildRow(activity: Activity, habitId: Long, isCountdown: Boolean): LinearLayout {
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        // The popup follows the color of its habit (see #492); text and button stay readable on it
        val habitColor = HabitTimerController.habitColor(activity, habitId)
        val onColor = if (ColorUtils.calculateLuminance(habitColor) > 0.5) Color.BLACK else Color.WHITE
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(14), dp(8), dp(14), dp(4))
            background = GradientDrawable().apply {
                setColor(habitColor)
                cornerRadius = dp(24).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4); gravity = Gravity.CENTER_HORIZONTAL }
        }
        val label = TextView(activity).apply {
            setTextColor(onColor)
            textSize = 18f
            maxWidth = dp(220)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setOnClickListener {
                val intent = (app as HabitsApplication).component.intentFactory
                    .startShowHabitActivity(activity, habitId)
                activity.startActivity(intent)
            }
        }
        fun action(textRes: Int, onClick: (HabitTimerController) -> Unit) = TextView(activity).apply {
            text = activity.getString(textRes)
            setTextColor(onColor)
            setTypeface(typeface, Typeface.BOLD)
            textSize = 14f
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener {
                onClick(HabitTimerController(activity))
                refresh()
            }
        }
        val actions = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        if (isCountdown) {
            // The same controls as the Android Clock timer: pause or resume, +1 min and reset
            actions.addView(
                action(R.string.timer_pause) {
                    if (it.runningTimer(habitId)?.isPaused == true) it.resume(habitId) else it.pause(habitId)
                }
            )
            actions.addView(action(R.string.timer_plus_minute) { it.addMinute(habitId) })
            actions.addView(action(R.string.timer_reset) { it.reset(habitId) })
        }
        actions.addView(action(R.string.timer_stop_short) { it.stop(habitId) })
        row.addView(label)
        row.addView(actions)
        return row
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityStarted(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
}
