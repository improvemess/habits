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

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class McpSharesTest {
    private val invite = "https://habits.example.com/invite/Zq3v1mT0cX8yWb2nA5rK4g#k=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8&v=1"

    @Test
    fun testBuildsUrlWithInviteInFragment() {
        assertEquals(
            "https://mcp.example.com/shares/add#$invite",
            McpShares.addShareUrl("https://mcp.example.com", invite)
        )
    }

    @Test
    fun testStripsTrailingSlashAndWhitespace() {
        assertEquals(
            "https://mcp.example.com/shares/add#$invite",
            McpShares.addShareUrl("  https://mcp.example.com/ ", invite)
        )
    }

    @Test
    fun testKeepsSubPath() {
        assertEquals(
            "https://example.com/mcp/shares/add#$invite",
            McpShares.addShareUrl("https://example.com/mcp/", invite)
        )
    }

    @Test
    fun testRejectsEmptyAndInvalidUrls() {
        assertNull(McpShares.addShareUrl("", invite))
        assertNull(McpShares.addShareUrl("   ", invite))
        assertNull(McpShares.addShareUrl("mcp.example.com", invite))
        assertNull(McpShares.addShareUrl("https://mcp.example.com/?a=b", invite))
        assertNull(McpShares.addShareUrl("https://mcp.example.com", " "))
    }

    @Test
    fun testHttpOnlyWhenInsecureAllowed() {
        assertNull(McpShares.addShareUrl("http://localhost:3000", invite))
        assertEquals(
            "http://localhost:3000/shares/add#$invite",
            McpShares.addShareUrl("http://localhost:3000/", invite, allowInsecure = true)
        )
    }
}
