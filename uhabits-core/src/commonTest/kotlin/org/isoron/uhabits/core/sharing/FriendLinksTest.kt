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

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FriendLinksTest {
    private val vectors = Json.parseToJsonElement(LinkLessSharingVectors.JSON).jsonObject.getValue("friendLinks").jsonObject
    private fun vector(name: String) = vectors.getValue(name).jsonPrimitive.content
    private val server = "https://habits.example.com/habits"

    @Test
    fun testHostedFormMatchesTheVector() {
        assertEquals(
            vector("habitsServerHosted"),
            FriendLinks.hosted(server, vector("code"), vector("fingerprint"))
        )
    }

    @Test
    fun testCustomSchemeMatchesTheVector() {
        assertEquals(
            vector("customScheme"),
            FriendLinks.customScheme(server, vector("code"), vector("fingerprint"))
        )
    }

    @Test
    fun testServerIsCanonicalizedInLinks() {
        assertEquals(
            vector("habitsServerHosted"),
            FriendLinks.hosted("HTTPS://Habits.Example.com:443/habits/", vector("code"), vector("fingerprint"))
        )
    }

    @Test
    fun testMalformedPartsGiveNoLink() {
        val code = vector("code")
        val fingerprint = vector("fingerprint")
        assertNull(FriendLinks.hosted("not a url", code, fingerprint))
        assertNull(FriendLinks.hosted(server, "short", fingerprint))
        assertNull(FriendLinks.hosted(server, "$code/../x", fingerprint))
        assertNull(FriendLinks.hosted(server, code, "123"))
        assertNull(FriendLinks.customScheme(server, code, "12 34"))
    }

    @Test
    fun testFormEncode() {
        assertEquals("https%3A%2F%2Fa.b%2Fc", FriendLinks.formEncode("https://a.b/c"))
        assertEquals("a+b%C3%A4", FriendLinks.formEncode("a bä"))
        assertEquals("A-z_0.9*", FriendLinks.formEncode("A-z_0.9*"))
    }

    private fun parsed() = FriendLinks.Parsed(server, vector("code"), vector("fingerprint"))

    @Test
    fun testParsesEveryFormOfTheVectors() {
        assertEquals(parsed(), FriendLinks.parse(vector("habitsServerHosted")))
        assertEquals(parsed(), FriendLinks.parse(vector("thirdPartyHosted")))
        assertEquals(parsed(), FriendLinks.parse(vector("customScheme")))
    }

    @Test
    fun testParseIgnoresWhitespaceCaseOfSchemeAndUnknownParameters() {
        assertEquals(parsed(), FriendLinks.parse("  \n${vector("customScheme").replace("improvemess-habits", "Improvemess-Habits")} \n"))
        assertEquals(parsed(), FriendLinks.parse(vector("customScheme") + "&future=1"))
        assertEquals(parsed(), FriendLinks.parse(vector("habitsServerHosted").replace("https", "HTTPS")))
    }

    @Test
    fun testParseWithoutFingerprintLeavesItToTheUser() {
        val link = "$server/friend/${vector("code")}#v=1"
        assertEquals(FriendLinks.Parsed(server, vector("code"), null), FriendLinks.parse(link))
    }

    @Test
    fun testParseRoundTripsWhatWeBuild() {
        val code = vector("code")
        val fp = vector("fingerprint")
        assertEquals(parsed(), FriendLinks.parse(FriendLinks.hosted(server, code, fp)!!))
        assertEquals(parsed(), FriendLinks.parse(FriendLinks.customScheme(server, code, fp)!!))
    }

    @Test
    fun testUnknownVersionIsATypedError() {
        for (v in listOf("2", "0", "99")) {
            val e = assertFailsWith<FriendsException> {
                FriendLinks.parse(vector("habitsServerHosted").replace("v=1", "v=$v"))
            }
            assertEquals(FriendsError.FRIEND_LINK_VERSION_UNSUPPORTED, e.error)
        }
    }

    @Test
    fun testInvalidLinks() {
        val hosted = vector("habitsServerHosted")
        val third = vector("thirdPartyHosted")
        val custom = vector("customScheme")
        val invalid = listOf(
            "",
            "hello",
            "https://habits.example.com/habits/invite/abc#k=1",
            hosted.replace("&v=1", ""),
            hosted.replace("v=1", "v=x"),
            hosted.replace("fp=1585", "fp=x585"),
            hosted.replace("#fp=", "#fp=1&fp="),
            hosted.replace("friend/Zq3v1mT0cX8yWb2nA5rK4g", "friend/short"),
            third.replace("&c=Zq3v1mT0cX8yWb2nA5rK4g", ""),
            third.replace("#s=", "#x="),
            third.replace("s=https%3A", "s=http%3A"),
            third.replace("s=https%3A%2F%2Fhabits.example.com", "s=ftp%3A%2F%2Fhabits.example.com"),
            custom.replace("friend?", "invite?"),
            custom.replace("%2Fhabits", "%ZZ"),
            custom.replace("%3A", "%3"),
            custom.replace("&c=", "&c=a&c="),
            "improvemess-habits://friend",
            "uhabits://friend?s=https%3A%2F%2Fa.b&c=Zq3v1mT0cX8yWb2nA5rK4g&v=1"
        )
        for (link in invalid) {
            assertNull(FriendLinks.parseOrNull(link), "should be invalid: $link")
            val e = assertFailsWith<FriendsException>(link) { FriendLinks.parse(link) }
            assertTrue(e.error == FriendsError.FRIEND_LINK_INVALID || e.error == FriendsError.FRIEND_LINK_VERSION_UNSUPPORTED)
        }
    }

    @Test
    fun testPlainHttpOnlyWhenAllowed() {
        val http = vector("habitsServerHosted").replace("https://habits.example.com", "http://habits.example.com")
        assertNull(FriendLinks.parseOrNull(http))
        assertEquals(parsed().copy(serverUrl = "http://habits.example.com/habits"), FriendLinks.parse(http, allowInsecure = true))
    }

    @Test
    fun testFormDecode() {
        assertEquals("https://a.b/c", FriendLinks.formDecode("https%3A%2F%2Fa.b%2Fc"))
        assertEquals("a bä", FriendLinks.formDecode("a+b%C3%A4"))
        assertNull(FriendLinks.formDecode("%C3"))
        assertNull(FriendLinks.formDecode("%+f"))
        assertNull(FriendLinks.formDecode("ä"))
    }

    @Test
    fun testKindMcpMarksAnMcpServerInEveryForm() {
        for (name in listOf("habitsServerHosted", "thirdPartyHosted", "customScheme")) {
            assertEquals(parsed().copy(mcp = true), FriendLinks.parse(vector(name) + "&kind=mcp"), name)
        }
    }

    @Test
    fun testWithoutKindMcpTheIssuerIsAPerson() {
        // Where a link is hosted says nothing, and neither does a kind this version does not know.
        for (name in listOf("habitsServerHosted", "thirdPartyHosted", "customScheme")) {
            assertFalse(FriendLinks.parse(vector(name)).mcp, name)
            assertFalse(FriendLinks.parse(vector(name) + "&kind=other").mcp, name)
        }
    }

    @Test
    fun testThirdPartyPageOnABasePathIsAccepted() {
        val third = vector("thirdPartyHosted").replace("mcp.example.org/friend", "mcp.example.org/app/friend/")
        assertEquals(parsed().serverUrl, FriendLinks.parse(third).serverUrl)
    }
}
