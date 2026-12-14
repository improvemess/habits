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
package org.isoron.uhabits.core.preferences

import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getFirstWeekdayNumberAccordingToLocale
import org.isoron.platform.time.getToday
import org.isoron.platform.utils.StringUtils.Companion.joinLongs
import org.isoron.platform.utils.StringUtils.Companion.splitLongs
import org.isoron.uhabits.core.models.CheatDayHistory
import org.isoron.uhabits.core.models.CheatDayLevel
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.HabitTimer
import org.isoron.uhabits.core.models.TimeFormat
import org.isoron.uhabits.core.sharing.SharingServers
import org.isoron.uhabits.core.ui.ThemeSwitcher
import kotlin.math.max
import kotlin.math.min

open class Preferences(private val storage: Storage) {
    private val listeners: MutableList<Listener>
    private var shouldReverseCheckmarks: Boolean? = null
    open fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    open fun getDefaultHabitColor(fallbackColor: Int): Int {
        return storage.getInt(
            "pref_default_habit_palette_color",
            fallbackColor
        )
    }

    open var defaultPrimaryOrder: HabitList.Order
        get() {
            val name = storage.getString("pref_default_order", "BY_POSITION")
            return try {
                HabitList.Order.valueOf(name)
            } catch (e: IllegalArgumentException) {
                defaultPrimaryOrder = HabitList.Order.BY_POSITION
                HabitList.Order.BY_POSITION
            }
        }
        set(order) {
            storage.putString("pref_default_order", order.name)
        }
    open var defaultSecondaryOrder: HabitList.Order
        get() {
            val name = storage.getString("pref_default_secondary_order", "BY_NAME_ASC")
            return try {
                HabitList.Order.valueOf(name)
            } catch (e: IllegalArgumentException) {
                defaultSecondaryOrder = HabitList.Order.BY_NAME_ASC
                HabitList.Order.BY_POSITION
            }
        }
        set(order) {
            storage.putString("pref_default_secondary_order", order.name)
        }
    open var scoreCardSpinnerPosition: Int
        get() = min(4, max(0, storage.getInt("pref_score_view_interval", 1)))
        set(position) {
            storage.putInt("pref_score_view_interval", position)
        }
    open var barCardBoolSpinnerPosition: Int
        get() = min(3, max(0, storage.getInt("pref_bar_card_bool_spinner", 0)))
        set(position) {
            storage.putInt("pref_bar_card_bool_spinner", position)
        }
    open var barCardNumericalSpinnerPosition: Int
        get() = min(4, max(0, storage.getInt("pref_bar_card_numerical_spinner", 0)))
        set(position) {
            storage.putInt("pref_bar_card_numerical_spinner", position)
        }
    open val lastHintNumber: Int
        get() = storage.getInt("last_hint_number", -1)
    open val lastHintDate: LocalDate?
        get() {
            val unixTime = storage.getLong("last_hint_timestamp", -1)
            return if (unixTime < 0) null else LocalDate.fromUnixTime(unixTime)
        }

    /** Stores the time of day when a habit is checked (issue #160). */
    open var saveTimeOfDay: Boolean
        get() = storage.getBoolean("pref_save_time_of_day", true)
        set(value) {
            storage.putBoolean("pref_save_time_of_day", value)
        }

    /** Id of the habit list that is shown on the main screen (see #290). */
    open var selectedListId: Long
        get() = storage.getLong("pref_selected_list", 1L)
        set(value) {
            storage.putLong("pref_selected_list", value)
        }

    open var showArchived: Boolean
        get() = storage.getBoolean("pref_show_archived", false)
        set(showArchived) {
            storage.putBoolean("pref_show_archived", showArchived)
        }
    open var showCompleted: Boolean
        get() = storage.getBoolean("pref_show_completed", true)
        set(showCompleted) {
            storage.putBoolean("pref_show_completed", showCompleted)
        }

    open var theme: Int
        get() = storage.getInt("pref_theme", ThemeSwitcher.THEME_AUTOMATIC)
        set(theme) {
            storage.putInt("pref_theme", theme)
        }

    /** How times of day are shown and edited; the settings list stores the value as a string. */
    open var timeFormat: TimeFormat
        get() = TimeFormat.fromValue(storage.getString("pref_time_format", "0").toIntOrNull() ?: 0)
        set(format) {
            storage.putString("pref_time_format", format.value.toString())
        }

    open fun incrementLaunchCount() {
        storage.putInt("launch_count", launchCount + 1)
    }

    open val launchCount: Int
        get() = storage.getInt("launch_count", 0)
    open var isDeveloper: Boolean
        get() = storage.getBoolean("pref_developer", false)
        set(isDeveloper) {
            storage.putBoolean("pref_developer", isDeveloper)
        }
    open var isFirstRun: Boolean
        get() = storage.getBoolean("pref_first_run", true)
        set(isFirstRun) {
            storage.putBoolean("pref_first_run", isFirstRun)
        }
    open var isPureBlackEnabled: Boolean
        get() = storage.getBoolean("pref_pure_black", false)
        set(enabled) {
            storage.putBoolean("pref_pure_black", enabled)
        }
    open var isShortToggleEnabled: Boolean
        get() = storage.getBoolean("pref_short_toggle", false)
        set(enabled) {
            storage.putBoolean("pref_short_toggle", enabled)
        }

    open fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    /** Timers running for duration habits, by habit id (see #24). */
    open fun getRunningTimers(): List<HabitTimer> =
        HabitTimer.deserialize(storage.getString("running_timers", ""))

    open fun getRunningTimer(habitId: Long): HabitTimer? =
        getRunningTimers().firstOrNull { it.habitId == habitId }

    /** Starts a timer for the habit unless one is already running. */
    open fun startTimer(timer: HabitTimer) {
        val timers = getRunningTimers()
        if (timers.any { it.habitId == timer.habitId }) return
        storage.putString("running_timers", HabitTimer.serialize(timers + timer))
    }

    /** Replaces the running timer of the habit, e.g. after a pause or +1 min (see #490). */
    open fun updateTimer(timer: HabitTimer) {
        val timers = getRunningTimers()
        if (timers.none { it.habitId == timer.habitId }) return
        storage.putString(
            "running_timers",
            HabitTimer.serialize(timers.map { if (it.habitId == timer.habitId) timer else it })
        )
    }

    /** Removes the running timer of the habit and returns it, or null if none was running. */
    open fun stopTimer(habitId: Long): HabitTimer? {
        val timers = getRunningTimers()
        val timer = timers.firstOrNull { it.habitId == habitId } ?: return null
        storage.putString("running_timers", HabitTimer.serialize(timers - timer))
        return timer
    }

    open fun clear() {
        storage.clear()
    }

    open fun setDefaultHabitColor(color: Int) {
        storage.putInt("pref_default_habit_palette_color", color)
    }

    open fun setNotificationsSticky(sticky: Boolean) {
        storage.putBoolean("pref_sticky_notifications", sticky)
        for (l in listeners) l.onNotificationsChanged()
    }

    open fun shouldMakeNotificationsSticky(): Boolean {
        return storage.getBoolean("pref_sticky_notifications", false)
    }

    open var isCheckmarkSequenceReversed: Boolean
        get() {
            if (shouldReverseCheckmarks == null) {
                shouldReverseCheckmarks =
                    storage.getBoolean("pref_checkmark_reverse_order", false)
            }
            return shouldReverseCheckmarks!!
        }
        set(reverse) {
            shouldReverseCheckmarks = reverse
            storage.putBoolean("pref_checkmark_reverse_order", reverse)
            for (l in listeners) l.onCheckmarkSequenceChanged()
        }

    open var isMidnightDelayEnabled: Boolean
        get() = storage.getBoolean("pref_midnight_delay", true)
        set(enabled) {
            storage.putBoolean("pref_midnight_delay", enabled)
            for (l in listeners) l.onCheckmarkSequenceChanged()
        }

    open val midnightDelayHours: Int
        get() = if (isMidnightDelayEnabled) MIDNIGHT_DELAY_HOURS else 0

    companion object {
        const val MIDNIGHT_DELAY_HOURS = 3
        const val SHARING_SERVER_KEY = "pref_sharing_server"
        private const val NOT_SET = Int.MIN_VALUE
    }

    open fun updateLastHint(number: Int, date: LocalDate) {
        storage.putInt("last_hint_number", number)
        storage.putLong("last_hint_timestamp", date.unixTime)
    }

    open var lastAppVersion: Int
        get() = storage.getInt("last_version", 0)
        set(version) {
            storage.putInt("last_version", version)
        }
    open var widgetOpacity: Int
        get() = storage.getString("pref_widget_opacity", "255").toInt()
        set(value) {
            storage.putString("pref_widget_opacity", value.toString())
        }

    /** Server for new shares; existing shares keep theirs (see [org.isoron.uhabits.core.sharing.Share]). */
    open var sharingServerUrl: String
        get() {
            val url = storage.getString(SHARING_SERVER_KEY, SharingServers.DEFAULT)
            // Installs that stored an earlier default use the current server.
            return if (url.isBlank() || url in SharingServers.FORMER_DEFAULTS) SharingServers.DEFAULT else url
        }
        set(url) {
            storage.putString(SHARING_SERVER_KEY, url)
        }

    /** The small icon behind the name of a shared habit in the list (#352). */
    open var isSharedIconEnabled: Boolean
        get() = storage.getBoolean("pref_shared_icon", true)
        set(enabled) {
            storage.putBoolean("pref_shared_icon", enabled)
        }

    /** Notification once everyone did a joint habit (#445). On by default. */
    open var isJointDoneNotificationEnabled: Boolean
        get() = storage.getBoolean("pref_joint_done_notification", true)
        set(enabled) {
            storage.putBoolean("pref_joint_done_notification", enabled)
        }

    /** Notification when only the user is missing in a joint habit (#445). Off by default. */
    open var isJointMissingNotificationEnabled: Boolean
        get() = storage.getBoolean("pref_joint_missing_notification", false)
        set(enabled) {
            storage.putBoolean("pref_joint_missing_notification", enabled)
        }

    /** Private mode: the names of habits marked "blur in private mode" are hidden (see #241). */
    open var isPrivateMode: Boolean
        get() = storage.getBoolean("pref_private_mode", false)
        set(enabled) {
            storage.putBoolean("pref_private_mode", enabled)
        }

    /** Collapsed state of the virtual "Uncategorized" category of the habit list (see #411). */
    open var isUncategorizedCollapsed: Boolean
        get() = storage.getBoolean("pref_uncategorized_collapsed", false)
        set(collapsed) {
            storage.putBoolean("pref_uncategorized_collapsed", collapsed)
        }

    open var isStreakFlameEnabled: Boolean
        get() = storage.getBoolean("pref_streak_flame", true)
        set(enabled) {
            storage.putBoolean("pref_streak_flame", enabled)
        }

    /** Global cheat days level as a history, so that a change never applies to the past (see #20). */
    open var cheatDayHistory: CheatDayHistory
        get() = CheatDayHistory.decode(storage.getString("pref_cheat_days_history", ""))
        set(history) {
            storage.putString("pref_cheat_days_history", history.encode())
        }

    /** The cheat days level now; changing it only takes effect from today on. */
    open var cheatDayLevel: CheatDayLevel
        get() = cheatDayHistory.current
        set(level) {
            cheatDayHistory = cheatDayHistory.changedFrom(getToday(), level)
        }

    /**
     * The last day up to which the user was told which cheat days were used (see #210); null until
     * the first start. UI state: deliberately not part of backups.
     */
    open var cheatDayNotifiedUntil: LocalDate?
        get() = storage.getInt("pref_cheat_days_notified_until", NOT_SET).takeIf { it != NOT_SET }?.let { LocalDate(it) }
        set(date) {
            storage.putInt("pref_cheat_days_notified_until", date?.daysSince2000 ?: NOT_SET)
        }

    /** Whether a dialog tells which habits used a cheat day (see #210). On by default. */
    open var isCheatDayNoticeEnabled: Boolean
        get() = storage.getBoolean("pref_cheat_day_notice", true)
        set(enabled) {
            storage.putBoolean("pref_cheat_day_notice", enabled)
        }

    /**
     * @return An integer representing the first day of the week. Sunday
     * corresponds to 1, Monday to 2, and so on, until Saturday, which is
     * represented by 7. By default, this is based on the current system locale,
     * unless the user changed this in the settings.
     */
    @get:Deprecated("")
    open val firstWeekdayInt: Int
        get() {
            val weekday = storage.getString("pref_first_weekday", "")
            return if (weekday.isEmpty()) getFirstWeekdayNumberAccordingToLocale() else weekday.toInt()
        }
    open val firstWeekday: DayOfWeek
        get() {
            var weekday = storage.getString("pref_first_weekday", "-1").toInt()
            if (weekday < 0) weekday = getFirstWeekdayNumberAccordingToLocale()
            return when (weekday) {
                1 -> DayOfWeek.SUNDAY
                2 -> DayOfWeek.MONDAY
                3 -> DayOfWeek.TUESDAY
                4 -> DayOfWeek.WEDNESDAY
                5 -> DayOfWeek.THURSDAY
                6 -> DayOfWeek.FRIDAY
                7 -> DayOfWeek.SATURDAY
                else -> throw IllegalArgumentException()
            }
        }

    interface Listener {
        fun onCheckmarkSequenceChanged() {}
        fun onNotificationsChanged() {}
    }

    interface Storage {
        fun clear()
        fun getBoolean(key: String, defValue: Boolean): Boolean
        fun getInt(key: String, defValue: Int): Int
        fun getLong(key: String, defValue: Long): Long
        fun getString(key: String, defValue: String): String
        fun onAttached(preferences: Preferences) {}
        fun putBoolean(key: String, value: Boolean)
        fun putInt(key: String, value: Int)
        fun putLong(key: String, value: Long)
        fun putString(key: String, value: String)
        fun remove(key: String)
        fun putLongArray(key: String, values: LongArray) {
            putString(key, joinLongs(values))
        }

        fun getLongArray(key: String, defValue: LongArray): LongArray {
            val string = getString(key, "")
            return if (string.isEmpty()) {
                defValue
            } else {
                splitLongs(
                    string
                )
            }
        }
    }

    init {
        listeners = mutableListOf()
        storage.onAttached(this)
    }
}
