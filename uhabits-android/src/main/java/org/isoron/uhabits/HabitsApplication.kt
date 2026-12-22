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

package org.isoron.uhabits

import android.app.Application
import android.content.Context
import org.isoron.platform.time.computeToday
import org.isoron.platform.time.setFirstWeekday
import org.isoron.platform.time.setToday
import org.isoron.uhabits.autopause.AutoPauseWork
import org.isoron.uhabits.core.database.UnsupportedDatabaseVersionException
import org.isoron.uhabits.core.events.HabitEventPublisher
import org.isoron.uhabits.core.reminders.ReminderScheduler
import org.isoron.uhabits.core.ui.NotificationTray
import org.isoron.uhabits.healthconnect.HealthConnectSyncWork
import org.isoron.uhabits.inject.HabitsApplicationComponent
import org.isoron.uhabits.inject.create
import org.isoron.uhabits.sharing.ShareSyncWork
import org.isoron.uhabits.sharing.scheduleFriendsSync
import org.isoron.uhabits.sharing.scheduleFriendsWaiting
import org.isoron.uhabits.sharing.updateWriteInbox
import org.isoron.uhabits.timer.TimerPopup
import org.isoron.uhabits.utils.DatabaseUtils
import org.isoron.uhabits.widgets.WidgetUpdater
import java.io.File

/**
 * The Android application for Loop Habit Tracker.
 */
class HabitsApplication : Application() {

    private lateinit var context: Context
    private lateinit var widgetUpdater: WidgetUpdater
    private lateinit var reminderScheduler: ReminderScheduler
    private lateinit var notificationTray: NotificationTray
    private lateinit var habitEventPublisher: HabitEventPublisher
    private lateinit var friendsEventPublisher: HabitEventPublisher

    override fun onCreate() {
        super.onCreate()
        context = this

        if (isTestMode()) {
            val db = DatabaseUtils.getDatabaseFile(context)
            if (db.exists()) db.delete()
        }

        try {
            DatabaseUtils.initializeDatabase(context)
        } catch (e: UnsupportedDatabaseVersionException) {
            val db = DatabaseUtils.getDatabaseFile(context)
            db.renameTo(File(db.absolutePath + ".invalid"))
            DatabaseUtils.initializeDatabase(context)
        }

        val db = DatabaseUtils.getDatabaseFile(this)
        HabitsApplication.component = HabitsApplicationComponent::class.create(
            appContext = context,
            dbFile = db
        )

        val prefs = component.preferences
        prefs.lastAppVersion = BuildConfig.VERSION_CODE

        // Identities for sharing habits with friends; created once, on first start.
        component.ownerIdentityStore.getOrCreate()
        component.deviceIdentity.deviceId

        setToday(computeToday(component.preferences.midnightDelayHours, 0))
        setFirstWeekday(prefs.firstWeekday)

        val habitList = component.habitList
        for (h in habitList) h.recompute()

        widgetUpdater = component.widgetUpdater.apply {
            startListening()
            scheduleStartDayWidgetUpdate()
        }

        // Running habit timers float above every screen (see #415).
        TimerPopup(this).register()

        reminderScheduler = component.reminderScheduler
        reminderScheduler.startListening()

        notificationTray = component.notificationTray
        notificationTray.startListening()

        // Sends nothing until the Home Assistant integration is enabled.
        habitEventPublisher = HabitEventPublisher(
            component.commandRunner,
            component.companionAppTransport
        )
        habitEventPublisher.startListening()

        // Sends nothing until a habit is shared with friends.
        friendsEventPublisher = HabitEventPublisher(
            component.commandRunner,
            component.friendsTransport
        )
        friendsEventPublisher.startListening()
        // Gives changed settings of joint habits a new revision.
        component.commandRunner.addListener(component.jointSync)
        // Own entries of joint habits: see whether to look for the others.
        component.commandRunner.addListener(component.jointUpdates)
        if (!isTestMode()) {
            ShareSyncWork.scheduleHeartbeat(this)
            if (component.shareStore.sharesWithPending().isNotEmpty()) ShareSyncWork.scheduleSync(this)
            if (component.friendsService.friendShares().isNotEmpty() || component.grantInbox.servers().isNotEmpty()) {
                ShareSyncWork.scheduleFriendsSync(this)
            }
            if (component.writeSender.hasPending()) ShareSyncWork.scheduleFriendsWaiting(this)
            ShareSyncWork.updateWriteInbox(this, component.writeInbox.isNeeded())
            if (habitList.any { it.healthConnectDataType != null }) HealthConnectSyncWork.schedulePeriodicSync(this)
            // The daily location check of the automatic pause only runs while a habit uses it (see #230)
            AutoPauseWork.update(this, habitList.any { it.autoPause.isActive })
        }

        val taskRunner = component.taskRunner
        taskRunner.execute {
            // Countdown alarms do not survive an app update or a reboot, so set them again (see #416)
            if (!isTestMode()) {
                try {
                    org.isoron.uhabits.timer.HabitTimerController(context).rescheduleAlarms()
                } catch (e: RuntimeException) {
                    android.util.Log.e("HabitsApplication", "could not reschedule timer alarms", e)
                }
            }
            reminderScheduler.scheduleAll()
            widgetUpdater.updateWidgets()
            if (!isTestMode()) {
                try {
                    component.jointUpdates.check()
                } catch (e: RuntimeException) {
                    android.util.Log.e("HabitsApplication", "could not check joint habits", e)
                }
            }
        }
    }

    override fun onTerminate() {
        reminderScheduler.stopListening()
        widgetUpdater.stopListening()
        notificationTray.stopListening()
        habitEventPublisher.stopListening()
        friendsEventPublisher.stopListening()
        component.commandRunner.removeListener(component.jointUpdates)
        component.commandRunner.removeListener(component.jointSync)
        super.onTerminate()
    }

    val component: HabitsApplicationComponent
        get() = HabitsApplication.component

    companion object {
        lateinit var component: HabitsApplicationComponent

        fun isTestMode(): Boolean {
            return try {
                Class.forName("org.isoron.uhabits.BaseAndroidTest")
                true
            } catch (e: ClassNotFoundException) {
                false
            }
        }
    }
}
