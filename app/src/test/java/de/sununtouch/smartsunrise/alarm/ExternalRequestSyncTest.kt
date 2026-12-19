package de.sununtouch.smartsunrise.alarm

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.domain.ExternalRequests
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ExternalRequestSyncTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val aliases = listOf("SetAlarmRequest", "SetTimerRequest", "ShowRequest", "RingingRequest")

    @Test
    fun `the entries are named after the namespace, not the application ID nor the package of a class`() {
        assertEquals("de.sununtouch.smartsunrise.alarm.SetAlarmRequest", ExternalRequestSync.aliasClassName("SetAlarmRequest"))
    }

    @Test
    fun `the entries are found and switched in a build whose application ID differs from the namespace`() {
        // The unit tests run the debug build, whose application ID has the suffix ".debug".
        assertNotEquals("de.sununtouch.smartsunrise", context.packageName)

        ExternalRequestSync.apply(context, ExternalRequests(setsAlarms = false, setsTimers = false, shows = false, stopsRinging = false))
        aliases.forEach { assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, stateOf(it)) }

        ExternalRequestSync.apply(context, ExternalRequests())
        aliases.forEach { assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, stateOf(it)) }
    }

    private fun stateOf(alias: String): Int {
        val component = ComponentName(context, ExternalRequestSync.aliasClassName(alias))
        // Throws for an entry that the manifest does not declare.
        context.packageManager.getActivityInfo(component, PackageManager.MATCH_DISABLED_COMPONENTS)
        return context.packageManager.getComponentEnabledSetting(component)
    }
}
