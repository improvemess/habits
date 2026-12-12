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
 * Friends links (section 8 of `docs/link-less-sharing.md`): they open a
 * friend connection from a link or QR code. A link carries no key material:
 * the habits-server base URL, a single-use friend code, the fingerprint of the
 * issuer's keys and a version.
 *
 * - Form A, hosted by habits-server: `https://<server><base-path>/friend/<code>#fp=<fp>&v=1`
 * - Form C, custom scheme: `improvemess-habits://friend?s=<server>&c=<code>&fp=<fp>&v=1`
 *
 * `sas=1` in the parameters says that the code carries a commitment of the
 * emoji check (section 3.8); it is passed on with the link.
 *
 * Every form may add `kind=mcp` to its parameters: the issuer is an MCP server.
 * Without it the issuer is a person. It is only a hint for the display.
 */
object FriendLinks {
    /**
     * What a friends link says; [fingerprint] is null if the link has none (the
     * user compares by hand). [mcp] is the `kind=mcp` hint of the link: nothing
     * proves it, and no decision about trust depends on it.
     */
    data class Parsed(
        val serverUrl: String,
        val code: String,
        val fingerprint: String?,
        val mcp: Boolean = false,
        val sas: Boolean = false
    )

    const val VERSION = 1
    const val SCHEME = "improvemess-habits"
    private const val KIND_MCP = "mcp"

    /** The friend code alphabet and length of the spec. */
    internal val CODE = Regex("^[A-Za-z0-9_-]{16,64}$")

    /** Whether [text] has the shape of a friend code typed by hand. */
    fun isCode(text: String): Boolean = CODE.matches(text.trim())

    private val HTTPS_URL = Regex("^(https?)://([^/?#\\s]+)(/[^?#\\s]*)?(\\?[^#\\s]*)?(#(\\S*))?$", RegexOption.IGNORE_CASE)
    private val SCHEME_URL = Regex("^$SCHEME://friend/?(\\?(\\S*))?$", RegexOption.IGNORE_CASE)
    private val HOSTED_PATH = Regex("^(.*)/friend/([^/]+)/?$")
    private val THIRD_PARTY_PATH = Regex("^(.*)/friend/?$")

    /**
     * Reads a friends link of any form (section 8.1 of the spec). Surrounding
     * whitespace is ignored. Plain `http` is only accepted with [allowInsecure].
     *
     * @throws FriendsException with [FriendsError.FRIEND_LINK_INVALID] for anything that is no friends
     *   link, and [FriendsError.FRIEND_LINK_VERSION_UNSUPPORTED] for an unknown version `v`.
     */
    fun parse(text: String, allowInsecure: Boolean = false): Parsed {
        val link = text.trim()
        SCHEME_URL.matchEntire(link)?.let { return fromParameters(parameters(it.groupValues[2]), null, allowInsecure) }
        val match = HTTPS_URL.matchEntire(link) ?: invalid()
        val path = match.groupValues[3]
        val params = parameters(match.groupValues[6])
        val hosted = HOSTED_PATH.matchEntire(path)
        if (hosted != null) {
            val server = match.groupValues[1].lowercase() + "://" + match.groupValues[2] + hosted.groupValues[1]
            return fromParameters(params, server to hosted.groupValues[2], allowInsecure)
        }
        if (THIRD_PARTY_PATH.matches(path)) return fromParameters(params, null, allowInsecure)
        invalid()
    }

    fun parseOrNull(text: String, allowInsecure: Boolean = false): Parsed? = try {
        parse(text, allowInsecure)
    } catch (e: FriendsException) {
        null
    }

    /** Builds the result from the `s`, `c`, `fp`, `v` parameters; [hosted] is server and code of form A, which has no `s` and `c`. */
    private fun fromParameters(params: Map<String, String>, hosted: Pair<String, String>?, allowInsecure: Boolean): Parsed {
        val version = params["v"] ?: invalid()
        if (!version.all { it in '0'..'9' } || version.isEmpty() || version.length > 9) invalid()
        if (version.toInt() != VERSION) throw FriendsException(FriendsError.FRIEND_LINK_VERSION_UNSUPPORTED)
        val serverText = hosted?.first ?: params["s"] ?: invalid()
        val code = hosted?.second ?: params["c"] ?: invalid()
        val server = FriendCrypto.canonicalServerUrl(serverText) ?: invalid()
        if (!server.startsWith("https://") && !allowInsecure) invalid()
        if (!CODE.matches(code)) invalid()
        val fingerprint = params["fp"]
        if (fingerprint != null && !FriendCrypto.isCanonicalFingerprint(fingerprint)) invalid()
        return Parsed(server, code, fingerprint, mcp = params["kind"] == KIND_MCP, sas = params["sas"] == "1")
    }

    /** Reads `a=b&c=d`, decoded; a name that occurs twice makes the link ambiguous, so it is invalid. */
    private fun parameters(text: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        if (text.isEmpty()) return result
        for (part in text.split('&')) {
            if (part.isEmpty()) continue
            val name = formDecode(part.substringBefore('=')) ?: invalid()
            val value = formDecode(part.substringAfter('=', "")) ?: invalid()
            if (result.put(name, value) != null) invalid()
        }
        return result
    }

    private fun invalid(): Nothing = throw FriendsException(FriendsError.FRIEND_LINK_INVALID)

    /** The reverse of [formEncode]; null for a broken `%` escape or text that is no UTF-8. */
    internal fun formDecode(text: String): String? {
        val bytes = mutableListOf<Byte>()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '+' -> bytes.add(' '.code.toByte())
                c == '%' -> {
                    val hex = text.substring(i + 1).take(2)
                    if (hex.length != 2 || !hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
                    bytes.add(hex.toInt(16).toByte())
                    i += 2
                }
                c.code < 0x80 -> bytes.add(c.code.toByte())
                else -> return null
            }
            i++
        }
        return try {
            bytes.toByteArray().decodeToString(throwOnInvalidSequence = true)
        } catch (e: CharacterCodingException) {
            null
        }
    }

    /** Form A: the link to show as QR code or send to a friend. [serverUrl] is canonicalized. */
    fun hosted(serverUrl: String, code: String, fingerprint: String, sas: Boolean = false): String? {
        val server = FriendCrypto.canonicalServerUrl(serverUrl) ?: return null
        if (!CODE.matches(code) || !FriendCrypto.isCanonicalFingerprint(fingerprint)) return null
        return "$server/friend/$code#fp=$fingerprint&v=$VERSION" + sasParameter(sas)
    }

    /** Form C, which needs no web host. */
    fun customScheme(serverUrl: String, code: String, fingerprint: String, sas: Boolean = false): String? {
        val server = FriendCrypto.canonicalServerUrl(serverUrl) ?: return null
        if (!CODE.matches(code) || !FriendCrypto.isCanonicalFingerprint(fingerprint)) return null
        return "$SCHEME://friend?s=${formEncode(server)}&c=$code&fp=$fingerprint&v=$VERSION" + sasParameter(sas)
    }

    private fun sasParameter(sas: Boolean) = if (sas) "&sas=1" else ""

    /** Percent-encoding as `application/x-www-form-urlencoded` (what `URLSearchParams` produces). */
    internal fun formEncode(text: String): String {
        val builder = StringBuilder()
        for (byte in text.encodeToByteArray()) {
            val c = byte.toInt() and 0xff
            val plain = c in 'A'.code..'Z'.code || c in 'a'.code..'z'.code || c in '0'.code..'9'.code ||
                c == '-'.code || c == '_'.code || c == '.'.code || c == '*'.code
            when {
                plain -> builder.append(c.toChar())
                c == ' '.code -> builder.append('+')
                else -> builder.append('%').append(HEX[c shr 4]).append(HEX[c and 0xf])
            }
        }
        return builder.toString()
    }

    private const val HEX = "0123456789ABCDEF"
}
