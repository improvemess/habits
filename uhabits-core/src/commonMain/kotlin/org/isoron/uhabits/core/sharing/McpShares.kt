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
 * "Share with Claude / MCP" (#320): builds the link that opens the add-share
 * page of a remote MCP server with an invite. The whole invite URL travels in
 * the fragment, which browsers never send to a server, so the share key stays
 * on the device and in the browser.
 *
 * One invite shares exactly one habit.
 */
object McpShares {
    private const val ADD_SHARE_PATH = "/shares/add"

    /**
     * Returns `<mcpUrl>/shares/add#<inviteUrl>`, or null if [mcpUrl] is no valid
     * server URL (blank, no `https`, ...) or [inviteUrl] is blank. A trailing
     * slash of [mcpUrl] is dropped. Plain `http` is only accepted with
     * [allowInsecure] (debug builds).
     */
    fun addShareUrl(mcpUrl: String, inviteUrl: String, allowInsecure: Boolean = false): String? {
        if (inviteUrl.isBlank()) return null
        val base = SharingServers.normalize(mcpUrl, allowInsecure) ?: return null
        return "$base$ADD_SHARE_PATH#${inviteUrl.trim()}"
    }
}
