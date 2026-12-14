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
import android.text.format.DateUtils
import org.isoron.platform.time.getToday
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.CheatDayHistory
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.MemberState
import org.isoron.uhabits.core.models.StreakUnit
import org.isoron.uhabits.core.sharing.FriendShare
import org.isoron.uhabits.core.sharing.JointPerson
import org.isoron.uhabits.inject.HabitsApplicationComponent

/** The card "Together with ..." of a joint habit (see #444). */
data class TogetherCard(
    val title: String,
    /** "Today", "This week", ... */
    val period: String,
    val rows: List<TogetherRow>,
    /** A missing friendship, or null. */
    val warning: String?
)

data class TogetherRow(val name: String, val state: String, val details: String)

/** Null if [habit] is not joint. */
fun togetherCard(context: Context, component: HabitsApplicationComponent, habit: Habit): TogetherCard? {
    val uuid = habit.uuid ?: return null
    val people = component.jointGroups.people(uuid).filter { it.member.leftOn == null }
    val me = people.firstOrNull { it.isMe } ?: return null
    val others = people.filter { !it.isMe }
    val unit = habit.joint?.unit ?: habit.streakUnit ?: StreakUnit.defaultFor(habit.effectiveFrequency)
    val missing = others.filter { it.missingFriendship }.map { context.memberName(it) }
    return TogetherCard(
        title = if (others.isEmpty()) {
            context.getString(R.string.joint_title)
        } else {
            context.getString(R.string.joint_summary, context.joinNames(others.map { context.memberName(it) }))
        },
        period = context.getString(
            when (unit) {
                StreakUnit.DAYS -> R.string.joint_today
                StreakUnit.WEEKS -> R.string.joint_this_week
                StreakUnit.MONTHS -> R.string.joint_this_month
                StreakUnit.YEARS -> R.string.joint_this_year
            }
        ),
        rows = people.map { togetherRow(context, habit, it, unit) },
        warning = missing.takeIf { it.isNotEmpty() && me.member.leftOn == null }
            ?.let { context.getString(R.string.joint_missing_title, context.joinNames(it)) }
    )
}

private fun togetherRow(context: Context, habit: Habit, person: JointPerson, unit: StreakUnit): TogetherRow {
    val member = person.member
    val joint = habit.joint
    val data = habit.team?.members?.firstOrNull { it.id == member.fingerprint }
    val counting = member.countsSince != null && member.dormantSince == null
    val state = when {
        member.dormantSince != null -> context.getString(R.string.joint_dormant)
        !counting -> context.getString(R.string.joint_not_counting)
        // While the user does not count, there is no joint day to tell about
        data == null -> context.getString(R.string.joint_counts_since, context.friendDay(member.countsSince!!))
        else -> context.getString(
            // Nobody did anything yet in a running week or month: there is no unit to look at
            when (joint?.now?.stateOf(member.fingerprint) ?: unknownState(person, data.knownUntil)) {
                MemberState.DONE -> R.string.joint_state_done
                MemberState.NOT_YET -> R.string.joint_state_not_yet
                MemberState.EXCUSED -> R.string.joint_state_excused
                MemberState.NO_DATA -> R.string.joint_state_no_data
                MemberState.CHEAT_DAY -> R.string.joint_state_cheat_day
                MemberState.MISSED -> R.string.joint_state_missed
            }
        )
    }
    val details = mutableListOf<String>()
    if (counting && !person.isMe) {
        details.add(
            data?.syncedAt?.let {
                val age = DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
                context.getString(R.string.joint_updated, age)
            } ?: context.getString(R.string.joint_never_updated)
        )
    }
    val cap = habit.cheatDayOverrides.levelOn(getToday(), CheatDayHistory()).capFor(unit)
    val stock = joint?.result?.cheatDays?.get(member.fingerprint)?.cheatDays
    if (counting && habit.hasStreak && cap > 0 && stock != null) {
        details.add(context.resources.getQuantityString(R.plurals.joint_cheat_days_left, stock, stock))
    }
    return TogetherRow(context.memberName(person), state, details.joinToString(" · "))
}

private fun unknownState(person: JointPerson, knownUntil: org.isoron.platform.time.LocalDate?) =
    if (!person.isMe && (knownUntil == null || knownUntil.isOlderThan(getToday()))) {
        MemberState.NO_DATA
    } else {
        MemberState.NOT_YET
    }

/** "Part of your joint habit ...", if [share] is the habit of another member of a joint habit; otherwise null. */
fun jointNote(context: Context, component: HabitsApplicationComponent, share: FriendShare): String? {
    val id = share.metadata?.joint?.id ?: return null
    val joint = component.jointHabitStore.findByJointId(id) ?: return null
    val habit = component.habitList.getByUUID(joint.habitUuid) ?: return null
    return context.getString(R.string.joint_friend_habit, habit.shownName(component.preferences.isPrivateMode))
}
