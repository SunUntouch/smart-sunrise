package de.sununtouch.smartsunrise.remote

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.ScreenLight
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowContentProvider
import org.robolectric.shadows.ShadowSigningInfo
import org.robolectric.util.ReflectionHelpers
import java.time.DayOfWeek
import java.time.LocalTime

/**
 * The provider of the remote control with the real executor on an in-memory database: who may call it, and that a
 * refused call changes neither the stored alarms nor the system alarms.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RemoteControlProviderTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val harness = RemoteHarness()
    private lateinit var provider: RemoteControlProvider

    /** The fingerprints the provider allows, `remote_allowed_cert_sha256` in the app. */
    private var allowedFingerprints = listOf(RemoteCallerVerifier.fingerprintOf(BRIDGE_CERT))

    @Before
    fun setUp() {
        installPackage(BRIDGE, BRIDGE_CERT)
        installPackage(STRANGER, STRANGER_CERT)
        val info = ProviderInfo().apply { authority = RemoteControlProvider.authority(context.packageName) }
        provider = Robolectric.buildContentProvider(RemoteControlProvider::class.java).create(info).get()
        provider.executorSource = { harness.executor }
        provider.verifierSource = { RemoteCallerVerifier(context.packageManager, allowedFingerprints) }
    }

    @After
    fun tearDown() = harness.close()

    private fun installPackage(name: String, certificate: Signature) {
        val signing = ReflectionHelpers.callConstructor(SigningInfo::class.java)
        Shadow.extract<ShadowSigningInfo>(signing).setSignatures(arrayOf(certificate))
        val info = PackageInfo().apply {
            packageName = name
            applicationInfo = ApplicationInfo().apply { packageName = name }
            signingInfo = signing
        }
        shadowOf(context.packageManager).installPackage(info)
    }

    private fun callFrom(caller: String?, method: String, arg: String? = null): JSONObject {
        Shadow.extract<ShadowContentProvider>(provider).setCallingPackage(caller)
        val bundle = provider.call(method, arg, null)
        return JSONObject(requireNotNull(bundle.getString(RemoteControlProvider.KEY_RESULT)))
    }

    private suspend fun addAlarm(): Long = harness.controller.create(
        Alarm(
            name = "Work",
            time = LocalTime.of(7, 0),
            repeatDays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY),
            enabled = true,
            screenLight = ScreenLight(leadMinutes = 20),
        ),
    )

    private fun disable(alarmId: Long) = harness.command("alarm.disable", mapOf("alarmId" to alarmId))

    /** A call that must be refused before anything runs. */
    private fun assertRefusedCaller(caller: String?, alarmId: Long) {
        Shadow.extract<ShadowContentProvider>(provider).setCallingPackage(caller)
        assertThrows(SecurityException::class.java) {
            provider.call(RemoteControlProvider.METHOD_EXECUTE, disable(alarmId), null)
        }
        assertThrows(SecurityException::class.java) {
            provider.call(RemoteControlProvider.METHOD_SNAPSHOT, null, null)
        }
    }

    @Test
    fun anAllowedCertificateRunsTheCommand() = runTest {
        val id = addAlarm()
        val before = harness.fingerprint()

        val result = callFrom(BRIDGE, RemoteControlProvider.METHOD_EXECUTE, disable(id))

        assertEquals("done", result.getString("status"))
        assertFalse(harness.repository.get(id)!!.enabled)
        assertNotEquals(before.second, harness.systemAlarms())
    }

    @Test
    fun aForeignCertificateIsRefusedAndNothingChanges() = runTest {
        val id = addAlarm()
        val before = harness.fingerprint()

        assertRefusedCaller(STRANGER, id)

        assertEquals(before, harness.fingerprint())
        assertTrue(harness.executor.log().isEmpty())
    }

    @Test
    fun aCallWithoutPackageIsRefused() = runTest {
        // Like a call from the shell, which has no package of its own.
        val id = addAlarm()
        val before = harness.fingerprint()

        assertRefusedCaller(null, id)

        assertEquals(before, harness.fingerprint())
    }

    @Test
    fun aPackageThatIsNotInstalledIsRefused() = runTest {
        val id = addAlarm()
        val before = harness.fingerprint()

        assertRefusedCaller("de.example.gone", id)

        assertEquals(before, harness.fingerprint())
    }

    @Test
    fun anEmptyListRefusesEveryCaller() = runTest {
        allowedFingerprints = emptyList()
        val id = addAlarm()
        val before = harness.fingerprint()

        assertRefusedCaller(BRIDGE, id)

        assertEquals(before, harness.fingerprint())
    }

    @Test
    fun theListAcceptsFingerprintsWithColonsInAnyCase() {
        val plain = RemoteCallerVerifier.fingerprintOf(BRIDGE_CERT)
        val withColons = plain.chunked(2).joinToString(":").lowercase()

        assertTrue(RemoteCallerVerifier(context.packageManager, listOf(withColons)).isAllowed(BRIDGE))
        assertFalse(RemoteCallerVerifier(context.packageManager, listOf(withColons)).isAllowed(STRANGER))
    }

    @Test
    fun anUnknownMethodIsInvalid() = runTest {
        val id = addAlarm()
        val before = harness.fingerprint()

        val result = callFrom(BRIDGE, "delete_everything", disable(id))

        assertEquals("refused", result.getString("status"))
        assertEquals("invalid", result.getString("reason"))
        assertEquals(before, harness.fingerprint())
    }

    @Test
    fun theSnapshotNeedsGroupOne() = runTest {
        addAlarm()

        val done = callFrom(BRIDGE, RemoteControlProvider.METHOD_SNAPSHOT)
        assertEquals("done", done.getString("status"))
        assertEquals(1, done.getJSONObject("snapshot").getJSONArray("alarms").length())

        harness.settings = harness.settings.copy(remoteGroup1Enabled = false)
        val refused = callFrom(BRIDGE, RemoteControlProvider.METHOD_SNAPSHOT)
        assertEquals("refused", refused.getString("status"))
        assertEquals("group_disabled", refused.getString("reason"))
        assertTrue(refused.isNull("snapshot"))
    }

    @Test
    fun anInvalidCommandIsAnsweredAndChangesNothing() = runTest {
        addAlarm()
        val before = harness.fingerprint()

        val result = callFrom(BRIDGE, RemoteControlProvider.METHOD_EXECUTE, null)

        assertEquals("invalid", result.getString("reason"))
        assertEquals(before, harness.fingerprint())
    }

    @Test
    fun onlyCallIsServed() {
        val uri = Uri.parse("content://${RemoteControlProvider.authority(context.packageName)}/alarms")
        assertThrows(UnsupportedOperationException::class.java) { provider.query(uri, null, null, null, null) }
        assertThrows(UnsupportedOperationException::class.java) { provider.insert(uri, null) }
        assertThrows(UnsupportedOperationException::class.java) { provider.update(uri, null, null, null) }
        assertThrows(UnsupportedOperationException::class.java) { provider.delete(uri, null, null) }
    }

    private companion object {
        const val BRIDGE = "de.sununtouch.smartsunrise.bridge"
        const val STRANGER = "de.example.stranger"
        val BRIDGE_CERT = Signature(byteArrayOf(1, 2, 3, 4))
        val STRANGER_CERT = Signature(byteArrayOf(9, 8, 7, 6))
    }
}
