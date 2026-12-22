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

package org.isoron.uhabits.core.feedback

enum class FeedbackType(val titlePrefix: String, val heading: String) {
    FEEDBACK("Feedback", "Feedback"),
    BUG("Bug", "Bug report"),
    FEATURE("Feature request", "Feature request"),
}

/**
 * Builds the pre-filled "new issue" link of the fork's GitHub repository. Nothing is sent by the
 * app: the link is opened in the browser, where the user reviews and submits the issue.
 */
object FeedbackUrlBuilder {
    const val NEW_ISSUE_URL = "https://github.com/improvemess/habits/issues/new"
    const val MAX_BODY_LENGTH = 4000
    const val MAX_TITLE_LENGTH = 100

    fun title(type: FeedbackType, text: String): String {
        val firstLine = text.trim().lineSequence().firstOrNull().orEmpty().trim()
        val summary = if (firstLine.length > MAX_TITLE_LENGTH) firstLine.take(MAX_TITLE_LENGTH) + "…" else firstLine
        return if (summary.isEmpty()) "[${type.titlePrefix}] " else "[${type.titlePrefix}] $summary"
    }

    /**
     * @param deviceInfo Lines such as "App version: 5.1.0"; null when the user did not consent.
     */
    fun body(text: String, deviceInfo: String?): String {
        val sb = StringBuilder(text.trim().take(MAX_BODY_LENGTH))
        if (deviceInfo != null) {
            sb.append("\n\n---\nDevice and app information (added by the user):\n")
            sb.append(deviceInfo.trim())
        }
        return sb.toString()
    }

    fun build(type: FeedbackType, text: String, deviceInfo: String?): String {
        return NEW_ISSUE_URL +
            "?title=" + encode(title(type, text)) +
            "&body=" + encode(body(text, deviceInfo))
    }

    /** Percent-encodes [s] as UTF-8 (RFC 3986, unreserved characters kept). */
    fun encode(s: String): String {
        val sb = StringBuilder()
        for (b in s.encodeToByteArray()) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '-' || ch == '.' || ch == '_' || ch == '~') {
                sb.append(ch)
            } else {
                sb.append('%')
                sb.append("0123456789ABCDEF"[c shr 4])
                sb.append("0123456789ABCDEF"[c and 0xF])
            }
        }
        return sb.toString()
    }
}
