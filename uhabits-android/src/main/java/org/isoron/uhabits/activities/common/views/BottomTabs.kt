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
package org.isoron.uhabits.activities.common.views

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.sharing.FriendsActivity
import org.isoron.uhabits.sharing.FriendsStatus
import org.isoron.uhabits.utils.StyledResources

/** The bottom navigation with the tabs "List" and "Friends". */
class BottomTabs(context: Context, private val selected: Tab) : LinearLayout(context) {
    enum class Tab { LIST, FRIENDS }

    private val badge: TextView
    private val friendsTab: FrameLayout

    init {
        orientation = HORIZONTAL
        val styled = StyledResources(context)
        setBackgroundColor(styled.getColor(R.attr.editorCard))
        elevation = dp(4).toFloat()
        addView(tab(Tab.LIST, R.drawable.ic_tab_list, R.string.tab_list, R.id.tabList), LayoutParams(0, dp(56), 1f))
        badge = TextView(context).apply {
            background = context.getDrawable(R.drawable.friends_badge_bg)
            gravity = Gravity.CENTER
            minWidth = dp(16)
            setPadding(dp(4), 0, dp(4), 0)
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            visibility = GONE
        }
        friendsTab = tab(Tab.FRIENDS, R.drawable.ic_friends, R.string.friends, R.id.tabFriends)
        friendsTab.addView(
            badge,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                topMargin = dp(4)
                marginStart = dp(28)
            }
        )
        addView(friendsTab, LayoutParams(0, dp(56), 1f))
        updateBadge()
    }

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    private fun tab(tab: Tab, icon: Int, label: Int, viewId: Int): FrameLayout {
        val styled = StyledResources(context)
        val active = tab == selected
        val color = if (active) styled.getColor(R.attr.colorAccent) else styled.getColor(R.attr.contrast60)
        val column = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            addView(
                ImageView(context).apply {
                    setImageResource(icon)
                    setColorFilter(color)
                },
                LayoutParams(dp(24), dp(24))
            )
            addView(
                TextView(context).apply {
                    setText(label)
                    textSize = 12f
                    setTextColor(color)
                    gravity = Gravity.CENTER
                }
            )
        }
        return FrameLayout(context).apply {
            id = viewId
            isClickable = true
            isFocusable = true
            contentDescription = context.getString(label)
            isSelected = active
            background = StyledResources(context).getDrawable(android.R.attr.selectableItemBackground)
            addView(column, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            setOnClickListener { if (!active) open(tab) }
        }
    }

    /** Shows the number of requests and offered habits that wait for an answer. */
    fun updateBadge() {
        val waiting = FriendsStatus(context).waiting
        badge.text = waiting.toString()
        badge.visibility = if (waiting > 0) VISIBLE else GONE
        friendsTab.contentDescription = if (waiting > 0) {
            context.getString(R.string.friends_waiting_count, waiting)
        } else {
            context.getString(R.string.friends)
        }
    }

    private fun open(tab: Tab) {
        val target = if (tab == Tab.LIST) ListHabitsActivity::class.java else FriendsActivity::class.java
        context.startActivity(
            Intent(context, target).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        )
    }
}
