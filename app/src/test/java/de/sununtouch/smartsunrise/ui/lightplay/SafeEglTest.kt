package de.sununtouch.smartsunrise.ui.lightplay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import javax.microedition.khronos.egl.EGL10

/**
 * What of [SafeEgl] runs without a graphics driver: the guard of the GL thread and the choice of the configuration.
 * The EGL classes exist neither in the JVM nor in Robolectric, so the calls into EGL are checked on a device. The EGL10
 * constants below are compile-time constants and need no class at run time.
 */
class SafeEglTest {

    @Test
    fun `an uncaught exception on a guarded thread ends only that thread and is reported`() {
        val failures = mutableListOf<Throwable>()
        val safe = SafeEgl { failures += it }
        val thread = Thread { throw IllegalStateException("createContext failed") }
        safe.guard(thread)
        thread.start()
        thread.join()

        assertEquals(listOf("createContext failed"), failures.map { it.message })
    }

    @Test
    fun `a thread is guarded once, and one failure is reported once`() {
        val failures = mutableListOf<Throwable>()
        val safe = SafeEgl { failures += it }
        val thread = Thread { throw IllegalStateException("first") }
        safe.guard(thread)
        val handler = thread.uncaughtExceptionHandler
        safe.guard(thread)
        assertEquals(handler, thread.uncaughtExceptionHandler)

        handler?.uncaughtException(thread, IllegalStateException("first"))
        handler?.uncaughtException(thread, IllegalStateException("second"))
        assertEquals(listOf("first"), failures.map { it.message })
    }

    private val exact = mapOf(
        EGL10.EGL_RED_SIZE to 8, EGL10.EGL_GREEN_SIZE to 8, EGL10.EGL_BLUE_SIZE to 8,
        EGL10.EGL_ALPHA_SIZE to 0, EGL10.EGL_DEPTH_SIZE to 0, EGL10.EGL_STENCIL_SIZE to 0,
    )
    private val deep = exact + (EGL10.EGL_DEPTH_SIZE to 24) + (EGL10.EGL_ALPHA_SIZE to 8)

    @Test
    fun `the exact format is preferred to a deeper one`() {
        val configs = listOf("deep", "exact")
        val attributes = mapOf("deep" to deep, "exact" to exact)

        assertEquals("exact", pickConfig(configs) { config, attribute -> attributes.getValue(config)[attribute] ?: -1 })
    }

    @Test
    fun `without the exact format the first one is taken, and without any none`() {
        assertEquals("deep", pickConfig(listOf("deep")) { _, attribute -> deep[attribute] ?: -1 })
        assertEquals("unreadable", pickConfig(listOf("unreadable")) { _, _ -> -1 })
        assertNull(pickConfig(emptyList<String>()) { _, _ -> 0 })
    }
}
