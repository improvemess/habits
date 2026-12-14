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
import android.os.Handler
import android.os.Looper
import android.util.Log
import me.tatarka.inject.annotations.Inject
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.core.AppScope
import org.isoron.uhabits.core.commands.Command
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.commands.EntrySource
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.sharing.IdentityService
import org.isoron.uhabits.core.sharing.JointHabit
import org.isoron.uhabits.core.sharing.JointHabitStore
import org.isoron.uhabits.core.sharing.JointNews
import org.isoron.uhabits.core.sharing.JointProgressService
import org.isoron.uhabits.core.tasks.TaskRunner
import org.isoron.uhabits.inject.AppContext
import org.isoron.uhabits.widgets.WidgetUpdater
import java.util.concurrent.CopyOnWriteArrayList

/**
 * What follows when something changed in joint habits, by a fetch or by an own
 * entry: widgets and open screens are brought up to date, news are notified,
 * and while others are still missing their data is fetched often.
 */
@AppScope
@Inject
class JointUpdates(
    @AppContext private val context: Context,
    private val store: JointHabitStore,
    private val habitList: HabitList,
    private val progress: JointProgressService,
    private val identity: IdentityService,
    private val notifications: JointNotifications,
    private val widgetUpdater: WidgetUpdater,
    private val taskRunner: TaskRunner
) : CommandRunner.Listener {

    fun interface Listener {
        /** Called on the main thread. */
        fun onJointHabitsUpdated()
    }

    private val listeners = CopyOnWriteArrayList<Listener>()
    private val memory = context.getSharedPreferences("joint_news", Context.MODE_PRIVATE)

    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    /** To call after data of members was fetched. */
    fun onFetched() {
        val changed = progress.attach()
        val joint = store.findAll().isNotEmpty()
        check()
        if (changed || joint) widgetUpdater.updateWidgets()
        Handler(Looper.getMainLooper()).post { listeners.forEach { it.onJointHabitsUpdated() } }
    }

    /**
     * Notifies what is new and starts or stops looking often. About the habit
     * [ownEntry] the user just recorded something themselves: whether that
     * completed it is remembered, but not notified.
     */
    @Synchronized
    fun check(ownEntry: String? = null) {
        progress.attach()
        var waiting = false
        for (joint in store.findAll()) {
            if (joint.state == JointHabit.State.ENDED) continue
            val habit = habitList.getByUUID(joint.habitUuid) ?: continue
            if (habit.isArchived) continue
            val seen = memory.getStringSet(joint.habitUuid, null)
            val news = JointNews.of(habit, store.members(joint.jointId), identity.fingerprint(), seen)
            if (news.seen != seen) memory.edit().putStringSet(joint.habitUuid, news.seen).apply()
            notifications.show(habit, news.events, ownEntry = joint.habitUuid == ownEntry)
            if (JointNews.isWaiting(habit)) waiting = true
        }
        if (HabitsApplication.isTestMode()) return
        if (waiting) ShareSyncWork.scheduleJointWaiting(context) else ShareSyncWork.cancelJointWaiting(context)
    }

    override fun onCommandFinished(command: Command) {
        if (command !is CreateRepetitionCommand) return
        val uuid = command.habit.uuid ?: return
        taskRunner.execute {
            try {
                if (store.findByHabit(uuid) == null) return@execute
                val byUser = command.source == EntrySource.APP ||
                    command.source == EntrySource.WIDGET ||
                    command.source == EntrySource.NOTIFICATION
                check(ownEntry = uuid.takeIf { byUser })
                // The others may be done already
                if (!HabitsApplication.isTestMode()) ShareSyncWork.syncJointNow(context)
            } catch (e: Exception) {
                Log.e("JointUpdates", "Checking a joint habit failed", e)
            }
        }
    }
}
