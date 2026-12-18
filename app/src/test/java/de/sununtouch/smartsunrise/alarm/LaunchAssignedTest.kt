package de.sununtouch.smartsunrise.alarm

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.coroutineContext

/** Runs on an unconfined scope, which starts a block in place like the immediate main dispatcher of the service. */
class LaunchAssignedTest {
    private val scope = CoroutineScope(Job() + Dispatchers.Unconfined)
    private var current: Job? = null

    @After
    fun cancelScope() = scope.cancel()

    @Test
    fun `a block that never suspends finds its own job`() {
        var seen: Job? = null
        var own: Job? = null
        scope.launchAssigned({ current = it }) {
            seen = current
            own = coroutineContext[Job]
        }
        assertSame(own, seen)
    }

    @Test
    fun `a job started inside the block stays the current one`() {
        var inner: Job? = null
        scope.launchAssigned({ current = it }) {
            scope.launchAssigned({ current = it }) {
                inner = coroutineContext[Job]
                awaitCancellation()
            }
        }
        assertSame(inner, current)
        assertTrue(current!!.isActive)
    }

    @Test
    fun `a job cancelled while it is assigned does not run`() {
        var hasRun = false
        scope.launchAssigned({ it.cancel() }) { hasRun = true }
        assertFalse(hasRun)
    }
}
