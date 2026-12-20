package de.sununtouch.smartsunrise.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.net.URLEncoder

/** The pairing link `smartsunrise-bridge://pair?u=<https-url>&t=<token>` (server: `sunrise_mcp pair`). */
class PairingLinkTest {
    /** Builds a link the way the server does (`quote(value, safe='')`). */
    private fun link(url: String?, token: String?, extra: String = ""): String {
        val params = listOfNotNull(
            url?.let { "u=" + URLEncoder.encode(it, "UTF-8") },
            token?.let { "t=" + URLEncoder.encode(it, "UTF-8") },
        ).joinToString("&")
        return "smartsunrise-bridge://pair?$params$extra"
    }

    private fun invalid(problem: PairingLink.Problem) = PairingLink.Result.Invalid(problem)

    @Test
    fun `a link of the server is accepted`() {
        val result = PairingLink.parse(link("https://sunrise.example.org", TEST_TOKEN))
        assertEquals(PairingLink.Result.Valid(Pairing("https://sunrise.example.org", TEST_TOKEN)), result)
    }

    @Test
    fun `a path prefix stays and trailing slashes go`() {
        val result = PairingLink.parse(link("https://example.org/sunrise/", TEST_TOKEN)) as PairingLink.Result.Valid
        assertEquals("https://example.org/sunrise", result.pairing.serverUrl)
        assertEquals("example.org", result.pairing.host)
    }

    @Test
    fun `http is refused`() =
        assertEquals(invalid(PairingLink.Problem.BAD_URL), PairingLink.parse(link("http://sunrise.example.org", TEST_TOKEN)))

    @Test
    fun `a URL without host, with user info, query or fragment is refused`() {
        for (url in listOf("https:///bridge", "https://user:pw@example.org", "https://example.org?x=1", "https://example.org#a")) {
            assertEquals(url, invalid(PairingLink.Problem.BAD_URL), PairingLink.parse(link(url, TEST_TOKEN)))
        }
    }

    @Test
    fun `a missing URL is refused`() =
        assertEquals(invalid(PairingLink.Problem.BAD_URL), PairingLink.parse(link(null, TEST_TOKEN)))

    @Test
    fun `a missing token is refused`() =
        assertEquals(invalid(PairingLink.Problem.BAD_TOKEN), PairingLink.parse(link("https://example.org", null)))

    @Test
    fun `a token of the wrong form is refused`() {
        for (token in listOf("", "short", TEST_TOKEN.dropLast(12), "$TEST_TOKEN!", "has space ${TEST_TOKEN.take(30)}", "a".repeat(129))) {
            assertEquals(token, invalid(PairingLink.Problem.BAD_TOKEN), PairingLink.parse(link("https://example.org", token)))
        }
    }

    @Test
    fun `a second value for a key is refused`() {
        val doubled = link("https://example.org", TEST_TOKEN, extra = "&u=https%3A%2F%2Fevil.example")
        assertEquals(invalid(PairingLink.Problem.NOT_A_PAIRING_LINK), PairingLink.parse(doubled))
    }

    @Test
    fun `other links are refused`() {
        for (other in listOf(null, "", "not a uri at all %%", "https://pair?u=x&t=y", "smartsunrise-bridge://other?u=x&t=y")) {
            assertEquals(other, invalid(PairingLink.Problem.NOT_A_PAIRING_LINK), PairingLink.parse(other))
        }
    }

    @Test
    fun `the token never shows in toString`() =
        assertFalse(Pairing("https://example.org", TEST_TOKEN).toString().contains(TEST_TOKEN))
}
