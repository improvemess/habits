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
package org.isoron.uhabits.core.sharing

/**
 * Which own habits each friend can see: the readers of every active share plus
 * the grants that still wait for the friend's device.
 */
class SharedByMe(
    private val shares: ShareStore,
    private val sharing: SharingService,
    private val grants: GrantService
) {
    /**
     * Habit UUIDs per friendship id. [previous] is what was known before: a
     * share whose server cannot be asked keeps what it had.
     */
    suspend fun load(previous: Map<String, Set<String>>): Map<String, Set<String>> {
        val result = mutableMapOf<String, MutableSet<String>>()
        for (share in shares.findAll().filter { !it.ended }) {
            val friendships = try {
                sharing.readers(share).mapNotNull { it.friendshipId } + grants.pending(share).map { it.friendshipId }
            } catch (e: SharingApiException) {
                previous.filterValues { share.habitUuid in it }.keys
            }
            for (friendship in friendships) result.getOrPut(friendship) { mutableSetOf() }.add(share.habitUuid)
        }
        return result
    }
}
