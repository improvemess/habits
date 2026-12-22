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
package org.isoron.uhabits.sharing.ui

import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.isoron.platform.gui.toInt
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.common.views.BottomTabs
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.ui.HabitColorScheme
import org.isoron.uhabits.inject.HabitsApplicationComponent
import org.isoron.uhabits.utils.StyledResources

/** What the arrow or cross at the top left does: both leave the screen. */
enum class Navigation { BACK, CLOSE }

/**
 * The frame of the friends screens: an arrow (or cross) at the top, a scrolling
 * body with a large title, and the buttons at the bottom. Screens are rebuilt
 * with [show] whenever their state changes; the scroll position stays.
 */
abstract class FriendsScreenActivity : AppCompatActivity() {

    protected lateinit var component: HabitsApplicationComponent
    lateinit var ui: FriendsUi
        private set
    protected val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var themeSwitcher: AndroidThemeSwitcher
    private lateinit var root: LinearLayout
    private lateinit var bar: LinearLayout
    private var tabs: BottomTabs? = null
    private var tabBarColor = 0
    private lateinit var content: LinearLayout
    private lateinit var footer: LinearLayout
    private var refresher: SwipeRefreshLayout? = null
    private var openSheet: BottomSheetDialog? = null

    /** Set by screens that can be pulled down to load again. */
    protected open val onPullToRefresh: (() -> Unit)? get() = null

    /** Set by the screens of the bottom navigation, which then show it. */
    protected open val bottomTab: BottomTabs.Tab? get() = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        component = (application as HabitsApplication).component
        val theme = AndroidThemeSwitcher(this, component.preferences)
        theme.apply()
        themeSwitcher = theme
        ui = FriendsUi(this)
        val background = ui.color(R.attr.editorBackground)

        bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = ui.dp(56)
            setPadding(ui.dp(4), 0, ui.dp(12), 0)
        }
        if (bottomTab != null) styleTabBar()
        content = ui.column().apply { setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(16)) }
        val scroll = ScrollView(this).apply {
            id = R.id.friendsScroll
            isFillViewport = false
            addView(content)
        }
        footer = ui.column().apply { setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(16)) }
        val pull = onPullToRefresh
        val body: View = if (pull == null) {
            scroll
        } else {
            SwipeRefreshLayout(this).also {
                it.addView(scroll, ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                it.setColorSchemeColors(ui.color(R.attr.colorAccent))
                it.setProgressBackgroundColorSchemeColor(ui.color(R.attr.editorCard))
                it.setOnRefreshListener { pull() }
                refresher = it
            }
        }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(background)
            addView(bar, MATCH_PARENT, WRAP_CONTENT)
            addView(body, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(footer, MATCH_PARENT, WRAP_CONTENT)
            bottomTab?.let { tab -> BottomTabs(this@FriendsScreenActivity, tab).also { tabs = it; addView(it, MATCH_PARENT, WRAP_CONTENT) } }
        }
        setContentView(root)
        applySystemBars(background, theme.isNightMode)
    }

    /**
     * The screens of the bottom navigation look like the list: the same colored bar at the top (with
     * the status bar in its color) and the same navigation bar at the bottom, so that switching tabs
     * does not make the header or the tab bar jump (see #517).
     */
    private fun styleTabBar() {
        val res = StyledResources(this)
        tabBarColor = if (!res.getBoolean(R.attr.useHabitColorAsPrimary)) {
            res.getColor(R.attr.colorPrimary)
        } else {
            themeSwitcher.currentTheme.color(PaletteColor(17)).toInt()
        }
        bar.setBackgroundColor(tabBarColor)
        bar.elevation = ui.dp(2).toFloat()
    }

    @Suppress("DEPRECATION")
    private fun applySystemBars(background: Int, night: Boolean) {
        val tabs = tabs
        window.statusBarColor = if (tabs != null) tabBarColor else background
        if (tabs == null) window.navigationBarColor = background
        window.decorView.setBackgroundColor(background)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = if (tabs != null) false else !night
        if (tabs == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) controller.isAppearanceLightNavigationBars = !night
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            if (tabs == null) {
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                // The bar reaches under the status bar and the tab bar under the navigation bar, as in the list
                val system = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
                val keyboard = if (bars.bottom > system.bottom) bars.bottom else 0
                view.setPadding(bars.left, 0, bars.right, keyboard)
                bar.setPadding(ui.dp(4), system.top, ui.dp(12), 0)
                tabs.setPadding(0, 0, 0, if (keyboard > 0) 0 else system.bottom)
            }
            insets
        }
    }

    override fun onDestroy() {
        openSheet?.dismiss()
        scope.cancel()
        super.onDestroy()
    }

    /** What the arrow or cross at the top does; screens with steps go one back. */
    protected open fun navigateUp() = finish()

    /** For the screens of one habit: its color is the accent. Call before building views. */
    protected fun useColorsOf(habit: Habit) {
        ui.habitColors = HabitColorScheme.of(
            themeSwitcher.currentTheme.color(habit.color).toInt(),
            ui.color(R.attr.editorCard),
            themeSwitcher.isNightMode
        )
    }

    /** Replaces what is on the screen. */
    protected fun show(
        body: List<View>,
        footerViews: List<View> = emptyList(),
        title: CharSequence? = null,
        navigation: Navigation = Navigation.BACK,
        action: View? = null
    ) {
        bar.removeAllViews()
        bar.addView(navigationButton(navigation))
        // A screen of the bottom navigation shows its title in the bar, like the list does (see #517)
        val titleInBar = tabs != null && title != null
        if (titleInBar) {
            bar.addView(
                ui.text(title!!, 20f, bold = true).apply {
                    setTextColor(0xFFFFFFFF.toInt())
                    ViewCompat.setAccessibilityHeading(this, true)
                },
                LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            )
        } else {
            bar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        }
        action?.let { bar.addView(it) }
        content.removeAllViews()
        if (!titleInBar) {
            title?.let {
                val heading = ui.heading(it)
                heading.margins(left = 4, bottom = 12)
                content.addView(heading)
            }
        }
        body.forEach { content.addView(it) }
        footer.removeAllViews()
        footerViews.forEachIndexed { index, view ->
            footer.addView(view)
            if (index > 0) view.margins(top = 8)
        }
        footer.visibility = if (footerViews.isEmpty()) View.GONE else View.VISIBLE
    }

    protected fun setRefreshing(refreshing: Boolean) {
        refresher?.isRefreshing = refreshing
    }

    private fun navigationButton(navigation: Navigation) = ImageButton(this).apply {
        setImageResource(if (navigation == Navigation.BACK) R.drawable.ic_nav_back else R.drawable.ic_editor_close)
        imageTintList = ColorStateList.valueOf(if (tabs != null) 0xFFFFFFFF.toInt() else ui.color(R.attr.contrast100))
        background = null
        foreground = ui.rounded(0, 24)
        contentDescription = getString(
            if (navigation == Navigation.BACK) R.string.friends_back else R.string.friends_close
        )
        layoutParams = LinearLayout.LayoutParams(ui.dp(48), ui.dp(48))
        setOnClickListener { navigateUp() }
    }

    /** A bottom sheet with a title, used for confirmations and short inputs. */
    fun sheet(title: CharSequence, vararg children: View): BottomSheetDialog {
        openSheet?.dismiss()
        val dialog = BottomSheetDialog(this)
        val view = ui.column()
        val radius = ui.dp(28).toFloat()
        view.background = ui.rounded(ui.color(R.attr.editorCard), 0).apply {
            cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
        }
        view.setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(16))
        view.addView(ui.heading(title, 20f).apply { margins(bottom = 8) })
        children.forEach { view.addView(it) }
        dialog.setContentView(ScrollView(this).apply { addView(view) })
        (view.parent.parent as? View)?.background = null
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true
        openSheet = dialog
        dialog.show()
        return dialog
    }
}
