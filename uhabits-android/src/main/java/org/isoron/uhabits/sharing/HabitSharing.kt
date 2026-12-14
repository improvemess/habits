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

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.sharing.SharingApiException

/** Where "sharing" of a habit leads: to who can see it, or to sharing it if nobody was given it yet. */
fun sharingIntent(context: Context, habit: Habit): Intent {
    val component = (context.applicationContext as HabitsApplication).component
    if (component.jointGroups.isJoint(habit)) return JointHabitActivity.intent(context, habit)
    val target = if (component.sharingService.sharesOf(habit).isEmpty()) {
        ShareHabitActivity::class.java
    } else {
        HabitAccessActivity::class.java
    }
    return Intent(context, target).setData(Uri.parse(habit.uriString))
}

/** The same for the habit at [uri]; null if there is none. */
fun sharingIntent(context: Context, uri: Uri): Intent? {
    val component = (context.applicationContext as HabitsApplication).component
    return component.habitList.getById(ContentUris.parseId(uri))?.let { sharingIntent(context, it) }
}

/**
 * What the habit screen says under "Sharing"; null if sharing is nothing this
 * user does (no share and no friends). Uses what is known on this phone.
 */
fun sharingSummary(context: Context, habit: Habit): String? {
    val component = (context.applicationContext as HabitsApplication).component
    val uuid = habit.uuid
    if (uuid != null && component.jointGroups.isJoint(habit)) {
        val others = component.jointGroups.people(uuid).filter { !it.isMe && it.member.leftOn == null }
        return if (others.isEmpty()) {
            context.getString(R.string.joint_title)
        } else {
            context.getString(R.string.joint_summary, context.joinNames(others.map { context.memberName(it) }))
        }
    }
    val pins = component.friendConnections.pins().filter { it.friendshipId != null }
    if (component.sharingService.sharesOf(habit).isEmpty()) {
        return if (pins.isEmpty()) null else context.getString(R.string.sharing_not_shared)
    }
    val status = FriendsStatus(context)
    if (habit.uuid in status.seenByNobody) return context.getString(R.string.sharing_not_shared)
    val shared = status.sharedByFriendship.orEmpty()
    val names = pins.filter { habit.uuid in shared[it.friendshipId].orEmpty() }
        .map { context.friendName(it) }
        .sortedBy { it.lowercase() }
    return when (names.size) {
        0 -> context.getString(R.string.shared_icon)
        1 -> context.getString(R.string.sharing_with_one, names.first())
        else -> context.resources.getQuantityString(
            R.plurals.sharing_with_more,
            names.size - 1,
            names.first(),
            names.size - 1
        )
    }
}

/** Asks the server who sees [habit] and keeps it for [sharingSummary]; without a connection nothing changes. */
suspend fun refreshAudience(context: Context, habit: Habit) {
    val component = (context.applicationContext as HabitsApplication).component
    val share = component.sharingService.sharesOf(habit).firstOrNull() ?: return
    val uuid = habit.uuid ?: return
    try {
        val readers = component.sharingService.readers(share)
        val friends = (
            readers.mapNotNull { it.friendshipId } +
                component.grantService.pending(share).map { it.friendshipId }
            ).toSet()
        FriendsStatus(context).setAudience(uuid, friends, friends.isEmpty() && readers.isEmpty())
    } catch (e: SharingApiException) {
        Log.i("HabitSharing", "Who sees the habit cannot be asked right now", e)
    }
}

/** "Anna", "Anna and Ben", "Anna, Ben and Carol". */
fun Context.joinNames(names: List<String>): String =
    if (names.size < 2) {
        names.joinToString()
    } else {
        getString(R.string.share_names_and, names.dropLast(1).joinToString(", "), names.last())
    }
