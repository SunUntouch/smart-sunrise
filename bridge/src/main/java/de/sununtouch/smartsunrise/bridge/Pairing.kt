package de.sununtouch.smartsunrise.bridge

import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder

/**
 * The server this bridge is paired with.
 *
 * @property serverUrl the https URL of the server, without a trailing slash; the endpoints follow as `/bridge/...`.
 * @property token the device token, sent as `Authorization: Bearer <token>`. Never logged: [toString] hides it.
 */
class Pairing(val serverUrl: String, val token: String) {
    /** The host of [serverUrl], for showing the user which server the bridge talks to. */
    val host: String get() = URI(serverUrl).host.orEmpty()

    override fun equals(other: Any?): Boolean =
        other is Pairing && other.serverUrl == serverUrl && other.token == token

    override fun hashCode(): Int = 31 * serverUrl.hashCode() + token.hashCode()

    override fun toString(): String = "Pairing(serverUrl=$serverUrl, token=***)"
}

/**
 * Reads the pairing link the server prints (`python3 -m sunrise_mcp pair`):
 * `smartsunrise-bridge://pair?u=<https-url>&t=<token>`, both values percent-encoded.
 */
object PairingLink {
    /** Why a link was not accepted. */
    enum class Problem {
        /** Not a `smartsunrise-bridge://pair` link, or not readable at all. */
        NOT_A_PAIRING_LINK,

        /** `u` is missing, not https, has no host, or carries user info, a query or a fragment. */
        BAD_URL,

        /** `t` is missing or not a token as the server makes them. */
        BAD_TOKEN,
    }

    /** The result of [parse]: either a [Pairing] or a [Problem]. */
    sealed interface Result {
        /** The link is valid. */
        data class Valid(val pairing: Pairing) : Result

        /** The link was refused for [problem]. */
        data class Invalid(val problem: Problem) : Result
    }

    /** The URL scheme of the link. */
    const val SCHEME = "smartsunrise-bridge"

    /** The host part of the link. */
    const val HOST = "pair"

    /**
     * The server makes tokens with `secrets.token_urlsafe(32)`: 43 characters of the URL-safe Base64 alphabet. A little
     * room on both sides, should the length change, but nothing that could break a header.
     */
    private val TOKEN = Regex("[A-Za-z0-9_-]{32,128}")

    /** Parses [link]. Never throws, never logs the link (it holds the token). */
    fun parse(link: String?): Result {
        val uri = try {
            URI(link ?: return Result.Invalid(Problem.NOT_A_PAIRING_LINK))
        } catch (e: URISyntaxException) {
            return Result.Invalid(Problem.NOT_A_PAIRING_LINK)
        }
        if (!uri.scheme.equals(SCHEME, ignoreCase = true) || !uri.host.equals(HOST, ignoreCase = true)) {
            return Result.Invalid(Problem.NOT_A_PAIRING_LINK)
        }
        val params = queryParameters(uri.rawQuery) ?: return Result.Invalid(Problem.NOT_A_PAIRING_LINK)

        val serverUrl = params["u"]?.let(::normalizeServerUrl) ?: return Result.Invalid(Problem.BAD_URL)
        val token = params["t"]?.takeIf(TOKEN::matches) ?: return Result.Invalid(Problem.BAD_TOKEN)
        return Result.Valid(Pairing(serverUrl, token))
    }

    /** The decoded query parameters, or null when a key appears twice or a value cannot be decoded. */
    private fun queryParameters(rawQuery: String?): Map<String, String>? {
        if (rawQuery.isNullOrEmpty()) return emptyMap()
        val params = mutableMapOf<String, String>()
        for (part in rawQuery.split('&')) {
            if (part.isEmpty()) continue
            val key = part.substringBefore('=')
            val value = try {
                URLDecoder.decode(part.substringAfter('=', ""), Charsets.UTF_8.name())
            } catch (e: IllegalArgumentException) {
                return null
            }
            // A second "u" or "t" could smuggle in another value than the one shown: refuse the link.
            if (params.put(key, value) != null) return null
        }
        return params
    }

    /** Returns [raw] without trailing slashes when it is a plain https URL with a host, else null. */
    private fun normalizeServerUrl(raw: String): String? {
        val uri = try {
            URI(raw)
        } catch (e: URISyntaxException) {
            return null
        }
        val valid = uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrEmpty() &&
            uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null
        return if (valid) raw.trimEnd('/') else null
    }
}
