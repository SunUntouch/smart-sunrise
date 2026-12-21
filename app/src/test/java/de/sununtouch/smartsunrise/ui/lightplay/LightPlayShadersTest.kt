package de.sununtouch.smartsunrise.ui.lightplay

import de.sununtouch.smartsunrise.domain.LightPlayStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The assembly of the shader sources; whether they compile is checked on a device, as the JVM has no GLSL compiler. */
class LightPlayShadersTest {

    private val snippets = listOf(LightPlayShaders.RAYS, LightPlayShaders.AURORA, LightPlayShaders.CLOUDS)

    private fun String.count(part: String) = windowed(part.length).count { it == part }

    @Test
    fun `every built-in snippet keeps to the contract`() {
        snippets.forEach { snippet ->
            assertEquals(snippet.name, 1, snippet.source.count("float decay()"))
            assertEquals(snippet.name, 1, snippet.source.count("vec2 warp(vec2 uv, float amount)"))
            assertEquals(snippet.name, 1, snippet.source.count("vec3 light(vec2 uv, vec2 p)"))
            assertFalse("no uniforms of its own", snippet.source.contains("uniform "))
            assertFalse("no main of its own", snippet.source.contains("main("))
            assertTrue("a GLSL identifier", snippet.name.matches(Regex("[a-z][a-z0-9]*")))
        }
    }

    @Test
    fun `every style has one complete scene program`() {
        LightPlayStyle.entries.forEach { style ->
            val source = LightPlayShaders.scene(style)
            assertTrue(style.name, source.startsWith("#version 300 es\n"))
            assertEquals(style.name, 1, source.count("void main()"))
            assertEquals(style.name, 1, source.count("uniform float uProgress;"))
        }
    }

    @Test
    fun `a single style is the header, its snippet and the main`() {
        val source = LightPlayShaders.scene(LightPlayStyle.CLOUDS)
        assertTrue(source.contains(LightPlayShaders.CLOUDS.source))
        assertFalse("nothing renamed", source.contains("#define"))
    }

    @Test
    fun `the journey renames the three snippets and blends them by weight`() {
        val source = LightPlayShaders.scene(LightPlayStyle.JOURNEY)
        snippets.forEach { snippet ->
            assertTrue(source.contains("#define light ${snippet.name}_light"))
            assertTrue(source.contains(snippet.source))
            assertTrue(source.contains("${snippet.name}_warp(uv, amount)"))
        }
        assertEquals("the macros are gone again before the generated functions", 3, source.count("#undef light"))
        assertTrue(source.indexOf("float decay() {\n    return (journeyWeights().x)") > source.lastIndexOf("#undef"))
    }

    @Test
    fun `the layered style runs the three single programs as its layers`() {
        assertEquals(
            listOf(LightPlayStyle.RAYS, LightPlayStyle.AURORA, LightPlayStyle.CLOUDS),
            LightPlayShaders.layers(LightPlayStyle.LAYERED),
        )
        listOf(LightPlayStyle.RAYS, LightPlayStyle.AURORA, LightPlayStyle.CLOUDS, LightPlayStyle.JOURNEY).forEach {
            assertEquals(listOf(it), LightPlayShaders.layers(it))
        }
    }
}
