package de.sununtouch.smartsunrise.bridge

import android.Manifest
import android.app.AlertDialog
import android.app.Application
import android.app.job.JobScheduler
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.bridge.ui.AndroidBridgeFacts
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.net.URLEncoder

/** The Android side: names of the build, receivers that schedule the jobs, the pairing screen, the network check. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AndroidPartsTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val scheduler = context.getSystemService(JobScheduler::class.java)
    private val log = LogCapture()

    @After
    fun tearDown() {
        log.assertClean()
        log.uninstall()
    }

    @Test
    fun `a debug bridge serves the debug app only`() {
        org.junit.Assume.assumeTrue("debug build only", BuildConfig.DEBUG)
        assertEquals("de.sununtouch.smartsunrise.debug", BridgeNames.targetAppId)
        assertEquals("de.sununtouch.smartsunrise.debug.remote", BridgeNames.authority())
        assertEquals("de.sununtouch.smartsunrise.debug.permission.REMOTE_CONTROL", BridgeNames.remoteControlPermission())
        assertEquals("de.sununtouch.smartsunrise.remote", BridgeNames.authority("de.sununtouch.smartsunrise"))
    }

    @Test
    fun `the manifest asks for the permissions the bridge needs`() {
        val requested = context.packageManager
            .getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty().toList()
        assertTrue(Manifest.permission.INTERNET in requested)
        // The jobs have a network constraint: without it, schedule() throws from targetSdk 34 (Robolectric does not).
        assertTrue(Manifest.permission.ACCESS_NETWORK_STATE in requested)
        assertTrue(LocalNetwork.PERMISSION in requested)
        assertTrue(BridgeNames.remoteControlPermission() in requested)
    }

    @Test
    fun `a poke schedules the fetch job, expedited`() {
        PollReceiver().onReceive(context, Intent(BridgeNames.ACTION_POLL))
        val job = scheduler.getPendingJob(BridgeRuntime.JOB_POLL)!!
        assertTrue(job.isExpedited)
        assertTrue(job.requiredNetwork != null)
    }

    @Test
    fun `a broadcast with another action schedules nothing`() {
        PollReceiver().onReceive(context, Intent("something.else"))
        AppEventReceiver().onReceive(context, Intent("something.else"))
        assertTrue(scheduler.allPendingJobs.isEmpty())
    }

    @Test
    fun `a change of the app schedules the report job`() {
        AppEventReceiver().onReceive(context, Intent(BridgeNames.ACTION_CHANGED))
        assertTrue(scheduler.getPendingJob(BridgeRuntime.JOB_REPORT)!!.isExpedited)
    }

    @Test
    fun `an approval without command ID is ignored`() {
        AppEventReceiver().onReceive(context, Intent(BridgeNames.ACTION_CONFIRMED))
        assertNull(scheduler.getPendingJob(BridgeRuntime.JOB_REPORT))
    }

    @Test
    fun `below Android 17 the home network is open, from 17 only with the permission`() {
        assertTrue(LocalNetwork.isAllowed(context, sdkInt = 36))
        assertFalse(LocalNetwork.isAllowed(context, sdkInt = 37))
        shadowOf(context).grantPermissions(LocalNetwork.PERMISSION)
        assertTrue(LocalNetwork.isAllowed(context, sdkInt = 37))
    }

    private fun pairIntent(url: String, token: String = TEST_TOKEN) = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("smartsunrise-bridge://pair?u=${URLEncoder.encode(url, "UTF-8")}&t=$token"),
    )

    private fun startPairing(intent: Intent, store: TokenStore): PairActivity {
        val controller = Robolectric.buildActivity(PairActivity::class.java, intent)
        controller.get().tokenStore = { store }
        return controller.create().get()
    }

    @Test
    fun `a valid link pairs only after the user confirms, and replaces the old pairing`() {
        val store = InMemoryTokenStore(Pairing("https://old.example.org", "o".repeat(43)))
        startPairing(pairIntent("https://sunrise.example.org"), store)

        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertTrue(shadowOf(dialog).message.contains("sunrise.example.org"))
        assertEquals("https://old.example.org", store.load()!!.serverUrl)

        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(Pairing("https://sunrise.example.org", TEST_TOKEN), store.load())
    }

    @Test
    fun `a new pairing forgets state, command log and approvals of the old server`() {
        val status = PrefsStatusStore(context).apply {
            record(BridgeState.UNAUTHORIZED, NOW)
            recordContact(NOW)
        }
        val commandLog = BridgeRuntime.commandLog(context)
        commandLog.record(CommandLogEntry(NOW, "old", "alarm.disable", "claude", "done", null, delivered = true))
        val controller = Robolectric.buildActivity(PairActivity::class.java, pairIntent("https://sunrise.example.org"))
        controller.get().tokenStore = { InMemoryTokenStore() }
        val activity = controller.create().get()

        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        assertNull(status.last())
        assertNull(status.lastContact())
        assertTrue(commandLog.entries().isEmpty())
        // Below Android 17 nothing more to ask: the activity is done.
        assertTrue(activity.isFinishing)
    }

    @Test
    fun `from Android 17 on the pairing asks for the local network, explained in the dialog`() {
        val store = InMemoryTokenStore()
        val controller = Robolectric.buildActivity(PairActivity::class.java, pairIntent("https://sunrise.example.org"))
        controller.get().tokenStore = { store }
        controller.get().forgetOldPairing = {}
        controller.get().sdkInt = LocalNetwork.FIRST_API
        val activity = controller.create().get()

        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertTrue(shadowOf(dialog).message.contains(context.getString(R.string.pair_message_local_network)))
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(store.load() != null)
        val request = shadowOf(activity).lastRequestedPermission
        assertEquals(listOf(LocalNetwork.PERMISSION), request.requestedPermissions.toList())
        assertTrue(LocalNetwork.wasAsked(context))
        assertFalse(activity.isFinishing)

        activity.onRequestPermissionsResult(request.requestCode, request.requestedPermissions, intArrayOf(-1))
        assertTrue(activity.isFinishing)
    }

    @Test
    fun `a rotation while Android asks for the network does not ask to pair again`() {
        val store = InMemoryTokenStore()
        val first = Robolectric.buildActivity(PairActivity::class.java, pairIntent("https://sunrise.example.org"))
        first.get().tokenStore = { store }
        first.get().forgetOldPairing = {}
        first.get().sdkInt = LocalNetwork.FIRST_API
        first.create()
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val saved = android.os.Bundle()
        first.saveInstanceState(saved)
        val dialogsBefore = ShadowDialog.getShownDialogs().size

        val second = Robolectric.buildActivity(PairActivity::class.java, pairIntent("https://sunrise.example.org"))
        second.get().tokenStore = { store }
        second.get().sdkInt = LocalNetwork.FIRST_API
        val activity = second.create(saved).get()

        assertEquals(dialogsBefore, ShadowDialog.getShownDialogs().size)
        assertFalse(activity.isFinishing)
        activity.onRequestPermissionsResult(1, arrayOf(LocalNetwork.PERMISSION), intArrayOf(0))
        assertTrue(activity.isFinishing)
    }

    @Test
    fun `cancelling keeps the old pairing`() {
        val old = Pairing("https://old.example.org", "o".repeat(43))
        val store = InMemoryTokenStore(old)
        val activity = startPairing(pairIntent("https://evil.example"), store)

        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(old, store.load())
        assertTrue(activity.isFinishing)
    }

    @Test
    fun `an invalid link pairs nothing and closes`() {
        val store = InMemoryTokenStore()
        val activity = startPairing(pairIntent("http://sunrise.example.org"), store)
        assertNull(store.load())
        assertTrue(activity.isFinishing)
        assertTrue(log.lines.any { it.contains("BAD_URL") })
    }

    @Test
    fun `the autostart screen is asked of the Xiaomi security center only`() {
        val intent = AndroidBridgeFacts.xiaomiAutostartIntent()
        assertEquals("miui.intent.action.OP_AUTO_START", intent.action)
        // Bound to one package: on other phones no app that declares the action can catch it.
        assertEquals("com.miui.securitycenter", intent.`package`)
        assertNull(intent.component)
    }

    @Test
    fun `the open button of the remote control lands on its settings page, also in an app that is already open`() {
        val launch = Intent(Intent.ACTION_MAIN).setClassName("de.sununtouch.smartsunrise", "de.sununtouch.smartsunrise.MainActivity")
        val intent = AndroidBridgeFacts.remoteSettingsIntent(launch)
        // Route and extra name are fixed in the app: SettingsPage.REMOTE_CONTROL.key and MainActivity.EXTRA_OPEN_ROUTE.
        assertEquals("settings?page=remote", intent.getStringExtra("open_route"))
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertEquals("de.sununtouch.smartsunrise.MainActivity", intent.component?.className)
    }
}
