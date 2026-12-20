package de.sununtouch.smartsunrise.bridge

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * The HTTP side of the bridge: the three endpoints `/bridge/...` of the server (see `server/README.md`), with the platform
 * `HttpURLConnection` only. Every request has a 10 s connect and read timeout and is sent once; nothing is retried.
 * Logs name the path and the status code, never a header (the token is in one) or a body.
 *
 * @param serverUrl the server, without a trailing slash.
 * @param token the device token.
 */
class ServerClient(
    private val serverUrl: String,
    private val token: String,
    private val timeoutMs: Int = TIMEOUT_MS,
) {
    /** The answer of `GET /bridge/next`. */
    sealed interface Fetch {
        /** A command, its JSON exactly as the server sent it. */
        data class Command(val body: String) : Fetch

        /** No command waits (204). */
        data object Empty : Fetch

        /** The server does not accept the token (401): paired with another server or paired anew there. */
        data object Unauthorized : Fetch

        /** No usable answer: no connection, a timeout, or another status code. */
        data object Failed : Fetch
    }

    /** Fetches the oldest waiting command. */
    fun next(): Fetch = request("GET", PATH_NEXT, null) { status, body ->
        when (status) {
            HttpURLConnection.HTTP_OK -> body?.let(Fetch::Command) ?: Fetch.Failed
            HttpURLConnection.HTTP_NO_CONTENT -> Fetch.Empty
            HttpURLConnection.HTTP_UNAUTHORIZED -> Fetch.Unauthorized
            else -> Fetch.Failed
        }
    } ?: Fetch.Failed

    /** Posts the result JSON of a command; returns the HTTP status, or null without an answer. */
    fun postResult(resultJson: String): Int? = request("POST", PATH_RESULT, resultJson) { status, _ -> status }

    /** Posts a snapshot JSON the app gave unasked; returns the HTTP status, or null without an answer. */
    fun postSnapshot(snapshotJson: String): Int? = request("POST", PATH_SNAPSHOT, snapshotJson) { status, _ -> status }

    /**
     * Sends one request and hands status and body (for 200 only) to [read]. Returns null when no answer came; the
     * reason is logged by its exception class only.
     */
    private fun <T> request(method: String, path: String, body: String?, read: (Int, String?) -> T): T? {
        val connection = try {
            URL(serverUrl + path).openConnection() as HttpURLConnection
        } catch (e: IOException) {
            BridgeLog.w(TAG, "$method $path: no connection", e)
            return null
        } catch (e: IllegalArgumentException) {
            BridgeLog.w(TAG, "$method $path: bad server URL", e)
            return null
        }
        return try {
            connection.requestMethod = method
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.useCaches = false
            // A redirect could carry the token to another host: the server never redirects, so follow none.
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Accept", "application/json")
            if (body != null) {
                val bytes = body.toByteArray(Charsets.UTF_8)
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            val answer = if (status == HttpURLConnection.HTTP_OK) connection.inputStream.use(::readLimited) else null
            BridgeLog.i(TAG, "$method $path: $status")
            read(status, answer)
        } catch (e: IOException) {
            BridgeLog.w(TAG, "$method $path: no answer", e)
            null
        } finally {
            connection.disconnect()
        }
    }

    /** Reads at most [MAX_BODY_BYTES]; a longer body is cut and then fails as JSON in the app. */
    private fun readLimited(input: InputStream): String {
        val bytes = input.readNBytesCompat(MAX_BODY_BYTES)
        return String(bytes, Charsets.UTF_8)
    }

    private fun InputStream.readNBytesCompat(limit: Int): ByteArray {
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        while (buffer.size() < limit) {
            val read = read(chunk, 0, minOf(chunk.size, limit - buffer.size()))
            if (read < 0) break
            buffer.write(chunk, 0, read)
        }
        return buffer.toByteArray()
    }

    /** Paths and limits of the server. */
    companion object {
        private const val TAG = "ServerClient"

        /** Connect and read timeout of each request. */
        const val TIMEOUT_MS = 10_000

        /** The server answers with one command at a time; more than this is not a command. */
        const val MAX_BODY_BYTES = 256 * 1024

        /** Fetch the oldest waiting command. */
        const val PATH_NEXT = "/bridge/next"

        /** Report a result. */
        const val PATH_RESULT = "/bridge/result"

        /** Report a snapshot. */
        const val PATH_SNAPSHOT = "/bridge/snapshot"
    }
}
