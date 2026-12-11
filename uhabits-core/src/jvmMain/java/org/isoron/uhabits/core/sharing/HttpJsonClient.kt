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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.isoron.uhabits.core.sharing.SharingApiException.Kind
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * The HTTP(S) transport of [HttpSharingApi] and [HttpFriendsApi]: one JSON
 * request with [HttpURLConnection], mapped to [SharingApiException] on failure.
 */
internal class HttpJsonClient(
    private val connectTimeoutMillis: Int = 15_000,
    private val readTimeoutMillis: Int = 30_000
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Sends the request and returns the response body; throws on anything but 2xx. */
    suspend fun request(
        serverUrl: String,
        method: String,
        path: String,
        token: String? = null,
        body: String? = null
    ): String = withContext(Dispatchers.IO) {
        val url = try {
            URI(serverUrl.trimEnd('/') + path).toURL()
        } catch (e: Exception) {
            throw SharingApiException(null, "Invalid server URL", e, Kind.INVALID_URL)
        }
        val connection = try {
            url.openConnection() as HttpURLConnection
        } catch (e: IOException) {
            throw SharingApiException(null, "Cannot connect to ${url.host}", e, kindOf(e))
        }
        try {
            connection.requestMethod = method
            connection.connectTimeout = connectTimeoutMillis
            connection.readTimeout = readTimeoutMillis
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.encodeToByteArray()) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.use { it.readBytes().decodeToString() } ?: ""
            if (status !in 200..299) {
                val error = parseError(text)
                throw SharingApiException(status, "$method $path: $status ${error.error}", code = error.code)
            }
            text
        } catch (e: IOException) {
            throw SharingApiException(null, "$method $path failed: ${e.message}", e, kindOf(e))
        } catch (e: SecurityException) {
            // E.g. network access denied to the app.
            throw SharingApiException(null, "$method $path failed: ${e.message}", e, Kind.CONNECTION)
        } finally {
            connection.disconnect()
        }
    }

    private fun kindOf(e: IOException): Kind = when (e) {
        is UnknownHostException -> Kind.DNS
        is SSLException -> Kind.TLS
        is SocketTimeoutException -> Kind.TIMEOUT
        else -> Kind.CONNECTION
    }

    private fun parseError(body: String): ErrorBody = try {
        json.decodeFromString(ErrorBody.serializer(), body)
    } catch (e: IllegalArgumentException) {
        ErrorBody()
    }

    @Serializable
    private data class ErrorBody(val error: String = "", val code: String? = null)
}
