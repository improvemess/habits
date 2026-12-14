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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import me.tatarka.inject.annotations.Inject
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.core.AppScope
import org.isoron.uhabits.core.commands.Command
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.commands.EntrySource
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.sharing.FriendShare
import org.isoron.uhabits.core.sharing.FriendsService
import org.isoron.uhabits.core.sharing.IdentityService
import org.isoron.uhabits.core.sharing.JointEvent
import org.isoron.uhabits.core.sharing.JointGroups
import org.isoron.uhabits.core.sharing.JointHabit
import org.isoron.uhabits.core.sharing.JointHabitExit
import org.isoron.uhabits.core.sharing.JointHabitStore
import org.isoron.uhabits.core.sharing.JointNews
import org.isoron.uhabits.core.sharing.JointProgressService
import org.isoron.uhabits.core.sharing.JointPublisher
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
    private val publisher: JointPublisher,
    private val identity: IdentityService,
    private val groups: JointGroups,
    private val notifications: JointNotifications,
    private val widgetUpdater: WidgetUpdater,
    private val friends: FriendsService,
    private val taskRunner: TaskRunner
) : CommandRunner.Listener, JointHabitExit {

    fun interface Listener {
        /** Called on the main thread. */
        fun onJointHabitsUpdated()
    }

    /** Lives as long as the process, so that a started leave is finished. */
    private val scope = MainScope()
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
        tellInvitedAgain()
        if (changed || joint) widgetUpdater.updateWidgets()
        Handler(Looper.getMainLooper()).post { listeners.forEach { it.onJointHabitsUpdated() } }
    }

    /**
     * A new invitation into a joint habit the user left arrives without a
     * question, as the habit of the friend is followed already: say so once.
     */
    private fun tellInvitedAgain() {
        val me = identity.fingerprint()
        for (share in friends.friendShares().filter { it.status == FriendShare.Status.ACTIVE }) {
            val joint = groups.invitedAgain(share.metadata) ?: continue
            val before = joint.members.first { it.fp == me }.earlier.size
            if (once("again:${joint.id}:$before")) notifications.invitedAgain(share)
        }
    }

    /**
     * Publishes what changed in the joint results, notifies what is new and
     * starts or stops looking often. About the habit
     * [ownEntry] the user just recorded something themselves: whether that
     * completed it is remembered, but not notified.
     */
    @Synchronized
    fun check(ownEntry: String? = null) {
        publisher.publish()
        var waiting = false
        for (joint in store.findAll()) {
            if (joint.state == JointHabit.State.ENDED) continue
            val habit = habitList.getByUUID(joint.habitUuid) ?: continue
            if (habit.isArchived) continue
            val seen = memory.getStringSet(joint.habitUuid, null)
            val news = JointNews.of(habit, store.members(joint.jointId), identity.fingerprint(), seen)
            if (news.seen != seen) memory.edit().putStringSet(joint.habitUuid, news.seen).apply()
            val exit = groups.pendingExit(joint.habitUuid)
            // That the last one left is said once, together with what to do now
            val events = if (exit == null) news.events else news.events.filter { it !is JointEvent.Left }
            notifications.show(habit, events, ownEntry = joint.habitUuid == ownEntry)
            if (exit != null && once("notified:${joint.habitUuid}")) notifications.exit(habit, exit)
            for (rift in groups.rifts(joint.habitUuid)) {
                if (once("rift:${joint.habitUuid}:${rift.first}:${rift.second}")) notifications.rift(habit, rift)
            }
            if (JointNews.isWaiting(habit)) waiting = true
        }
        if (HabitsApplication.isTestMode()) return
        if (waiting) ShareSyncWork.scheduleJointWaiting(context) else ShareSyncWork.cancelJointWaiting(context)
    }

    /**
     * A joint habit about which the user has to choose and was not asked on the
     * screen yet, or null. Asking counts as done with this call.
     */
    fun exitToAsk(): Habit? = store.findAll()
        .filter { groups.pendingExit(it.habitUuid) != null }
        .mapNotNull { habitList.getByUUID(it.habitUuid) }
        .firstOrNull { !it.isArchived && once("asked:${it.uuid}") }

    /** True the first time for [key]. */
    private fun once(key: String): Boolean {
        if (memory.getBoolean(key, false)) return false
        memory.edit().putBoolean(key, true).apply()
        return true
    }

    /**
     * Leaves the joint habit of [habit], see [JointGroups.leave]; widgets,
     * reminder and Health Connect move to the personal copy, which is returned.
     */
    suspend fun leave(habit: Habit, continueAlone: Boolean): Habit? {
        val copy = groups.leave(habit.uuid ?: return null, continueAlone)
        notifications.cancelExit(habit)
        // Frozen: the card shows it as ended
        progress.attach()
        val from = habit.id
        val to = copy?.id
        if (from != null && to != null) widgetUpdater.moveWidgets(from, to) else widgetUpdater.updateWidgets()
        listeners.forEach { it.onJointHabitsUpdated() }
        return copy
    }

    override fun mustLeave(habit: Habit): Boolean = groups.isMember(habit)

    override fun deletesLater(habit: Habit): Boolean = groups.isShared(habit)

    override fun leave(habits: List<Habit>, delete: Boolean, continueAlone: Boolean) {
        scope.launch {
            for (habit in habits) {
                try {
                    leave(habit, continueAlone)
                    if (delete) habit.uuid?.let { groups.deleteWhenKnown(it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("JointUpdates", "Leaving a joint habit failed", e)
                }
            }
            // Tells the others, and deletes what they know about
            if (!HabitsApplication.isTestMode()) {
                ShareSyncWork.scheduleSync(context)
                ShareSyncWork.syncJointNow(context)
            }
        }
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
