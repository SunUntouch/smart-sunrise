package de.sununtouch.smartsunrise.data

import android.app.Application
import android.app.backup.BackupAgent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.ParcelFileDescriptor
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.domain.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.IOException

/**
 * The permissions of the remote control stay on the phone where they were given (smart-sunrise#170): the move out of the
 * settings, which Android backs up, and what a restore, a damaged file and the end of the process make of it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RemotePermissionsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val scopes = mutableListOf<CoroutineScope>()
    private val settingsFile by lazy { File(folder.root, "datastore/settings.preferences_pb") }
    private val file by lazy { File(folder.root, "datastore/remote-permissions.preferences_pb") }

    private val off = RemotePermissions(emptySet(), 12)

    /** What the user of version 1.2.0 had chosen: groups 1 and 4, 2 explicitly off, and no guard window. */
    private val chosen = RemotePermissions(setOf(1, 4), 0)
    private val oldNames = setOf("remote_group_1", "remote_group_2", "remote_group_4", "remote_guard_hours", "remote_bridge_paired")

    @After
    fun tearDown() = endProcess()

    private fun newScope() = CoroutineScope(Dispatchers.IO + Job()).also(scopes::add)

    /** Only one DataStore may be open on a file, so each "process" of a test ends with this. */
    private fun endProcess() = runBlocking {
        scopes.forEach { it.coroutineContext.job.cancelAndJoin() }
        scopes.clear()
    }

    private fun openSettings() =
        PreferenceDataStoreFactory.create(corruptionHandler = settingsCorruptionHandler(settingsFile), scope = newScope()) { settingsFile }

    /** One start of the app: both files opened as in the app, read once, and the process ended again. */
    private fun start(isUpdate: Boolean, wrap: (DataStore<Preferences>) -> DataStore<Preferences> = { it }): RemotePermissions = runBlocking {
        val settings = openSettings()
        val store = createRemotePermissionsStore(file, wrap(settings), newScope()) { isUpdate }
        val permissions = RemotePermissionsRepository(store).permissions.first()
        endProcess()
        permissions
    }

    /** Settings as version 1.2.0 left them, or as a backup of it brings them to another phone. */
    private fun writeOldSettings() = runBlocking {
        openSettings().edit {
            it[booleanPreferencesKey("remote_group_1")] = true
            it[booleanPreferencesKey("remote_group_2")] = false
            it[booleanPreferencesKey("remote_group_4")] = true
            it[intPreferencesKey("remote_guard_hours")] = 0
            it[booleanPreferencesKey("remote_bridge_paired")] = true
            it[stringPreferencesKey("theme_mode")] = ThemeMode.DARK.name
        }
        endProcess()
    }

    private fun namesInSettings(): Set<String> = runBlocking {
        openSettings().data.first().asMap().keys.map { it.name }.toSet().also { endProcess() }
    }

    /** Android backs up only the settings file, so it must hold nothing of the remote control, and everything else still. */
    private fun assertMovedOut() = assertEquals(setOf("theme_mode"), namesInSettings())

    // ---- The move ----

    @Test
    fun `an update keeps the permissions and takes them out of the settings`() {
        writeOldSettings()

        assertEquals(chosen, start(isUpdate = true))

        assertMovedOut()
        assertEquals("decided once", chosen, start(isUpdate = false))
    }

    @Test
    fun `settings from a backup of an older version switch nothing on, also not after a later update`() {
        writeOldSettings()

        assertEquals(off, start(isUpdate = false))

        assertMovedOut()
        assertEquals(off, start(isUpdate = true))
    }

    @Test
    fun `a new installation starts switched off`() {
        assertEquals(off, start(isUpdate = false))
        assertEquals(off, start(isUpdate = true))
    }

    @Test
    fun `old settings that come back after the move change nothing and are cleaned again`() {
        assertEquals(off, start(isUpdate = true))
        writeOldSettings()

        assertEquals(off, start(isUpdate = true))
        assertMovedOut()
    }

    // ---- The process ends, or the storage fails, on the way ----

    /** The settings of the app, where [canRead] and [canWrite] tell what the storage lets through. */
    private class Unreliable(private val real: DataStore<Preferences>, val canRead: Boolean, val canWrite: Boolean) : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow {
            if (!canRead) throw IOException("The storage is not readable right now")
            emitAll(real.data)
        }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            if (!canWrite) throw IOException("No space left")
            return real.updateData(transform)
        }
    }

    @Test
    fun `a move that ends before the new file is written starts again`() {
        writeOldSettings()
        // The new file cannot be written, as something else lies in its place.
        File(file, "in the way").mkdirs()

        assertEquals("safe until it worked", off, start(isUpdate = true))
        assertEquals("nothing lost", oldNames + "theme_mode", namesInSettings())

        file.deleteRecursively()
        assertEquals(chosen, start(isUpdate = true))
        assertMovedOut()
    }

    @Test
    fun `a move that ends before the old values are removed only removes them later`() {
        writeOldSettings()

        assertEquals(chosen, start(isUpdate = true) { Unreliable(it, canRead = true, canWrite = false) })
        assertEquals("still in both", oldNames + "theme_mode", namesInSettings())

        assertEquals(chosen, start(isUpdate = false))
        assertMovedOut()
    }

    @Test
    fun `a change after the move is not undone by old values left behind`() {
        writeOldSettings()
        start(isUpdate = true) { Unreliable(it, canRead = true, canWrite = false) }
        runBlocking {
            val store = createRemotePermissionsStore(file, Unreliable(openSettings(), canRead = true, canWrite = false), newScope()) { true }
            RemotePermissionsRepository(store).setGroupEnabled(1, false)
            endProcess()
        }

        assertEquals(RemotePermissions(setOf(4), 0), start(isUpdate = true))
        assertMovedOut()
    }

    @Test
    fun `settings that cannot be read are moved later`() {
        writeOldSettings()

        assertEquals(off, start(isUpdate = true) { Unreliable(it, canRead = false, canWrite = true) })
        assertEquals(chosen, start(isUpdate = true))

        // Once moved, the settings no longer matter.
        assertEquals(chosen, start(isUpdate = true) { Unreliable(it, canRead = false, canWrite = false) })
    }

    // ---- A damaged or unreadable file ----

    @Test
    fun `a damaged file switches everything off, keeps a copy and does not go back to old values`() {
        writeOldSettings()
        start(isUpdate = true)
        writeOldSettings()
        // Field 1 announces 127 bytes, but the file ends right after.
        val damaged = byteArrayOf(0x0A, 0x7F, 0x01, 0x02)
        file.writeBytes(damaged)

        assertEquals(off, start(isUpdate = true))

        assertArrayEquals(damaged, corruptSettingsCopy(file).readBytes())
        assertMovedOut()
        assertEquals(off, start(isUpdate = true))
    }

    @Test
    fun `a file that cannot be read counts as off and comes back by itself`() = runTest {
        val content = createRemotePermissionsStore(file, openSettings(), newScope()) { false }
        RemotePermissionsRepository(content).setGroupEnabled(3, true)
        var fails = true
        val flaky = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow {
                if (fails) throw IOException("The storage is not readable right now")
                emitAll(content.data)
            }

            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) = content.updateData(transform)
        }
        val seen = mutableListOf<RemotePermissions>()

        RemotePermissionsRepository(flaky).permissions.first {
            seen += it
            fails = false
            it.groups.isNotEmpty()
        }

        assertEquals(listOf(off, off.copy(groups = setOf(3))), seen)
    }

    // ---- Together with the settings ----

    private fun hangingStore() = object : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { awaitCancellation() }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = awaitCancellation()
    }

    @Test
    fun `nothing shows before the permissions are known, but a ringing alarm does not wait for them`() = runTest {
        val settings = openSettings()
        settings.edit { it[stringPreferencesKey("theme_mode")] = ThemeMode.DARK.name }
        val repository = SettingsRepository(settings, remotePermissions = RemotePermissionsRepository(hangingStore()))

        assertNull(withTimeoutOrNull(1_000) { repository.settings.first() })
        val ringing = repository.readForRinging()

        assertFalse(ringing.isDefault)
        assertEquals(ThemeMode.DARK, ringing.settings.themeMode)
    }

    @Test
    fun `one flow has the settings and the permissions, and restoring a backup leaves the permissions alone`() = runTest {
        val settings = openSettings()
        val store = createRemotePermissionsStore(file, settings, newScope()) { false }
        val repository = SettingsRepository(settings, remotePermissions = RemotePermissionsRepository(store))
        repository.setRemoteGroupEnabled(2, true)
        repository.setRemoteGuardHours(5)

        repository.replaceBackupValues(mapOf("theme_mode" to ThemeMode.DARK.name, "remote_group_1" to true, "remote_guard_hours" to 0))

        val all = repository.settings.first()
        assertEquals(ThemeMode.DARK, all.themeMode)
        assertEquals(listOf(false, true, false, false), (1..4).map(all::isRemoteGroupEnabled))
        assertEquals(5, all.remoteGuardHours)
        assertFalse(repository.readBackupValues().keys.any { it.startsWith("remote") })
    }

    // ---- What Android backs up and restores ----

    private fun includedPaths(xml: Int): List<Pair<String, String>> = buildList {
        context.resources.getXml(xml).use { parser ->
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG) continue
                assertFalse("only a list of what goes along", parser.name == "exclude")
                if (parser.name == "include") {
                    add(parser.getAttributeValue(null, "domain") to parser.getAttributeValue(null, "path"))
                }
            }
        }
    }

    @Test
    fun `Android backs up the settings but not the file of the permissions`() {
        val files = listOf(R.xml.data_extraction_rules, R.xml.backup_rules).flatMap(::includedPaths).filter { "database" !in it.first }

        assertEquals(setOf("device_file" to "datastore/settings.preferences_pb"), files.toSet())
        assertEquals("cloud, device transfer and up to Android 11", 3, files.size)
    }

    private fun setInstallTimes(first: Long, last: Long) {
        val info: PackageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        info.firstInstallTime = first
        info.lastUpdateTime = last
        shadowOf(context.packageManager).installPackage(info)
    }

    @Test
    fun `only an update on this phone counts as one`() {
        setInstallTimes(first = 1_000, last = 1_000)
        assertFalse("a new installation", isUpdateOfThisPhone(context))

        setInstallTimes(first = 1_000, last = 2_000)
        assertTrue("an update", isUpdateOfThisPhone(context))

        Robolectric.buildBackupAgent(RestoreAgent::class.java).create().get().onRestoreFinished()
        assertFalse("an update after a restore", isUpdateOfThisPhone(context))
    }

    /** A write-ahead log of the old alarms would be applied to the restored ones. */
    @Test
    fun `a restore leaves nothing of the old databases, but what it brought itself`() {
        val alarms = context.createDeviceProtectedStorageContext().getDatabasePath("alarms.db")
        val templates = context.getDatabasePath("templates.db")
        val old = listOf(alarms, templates).flatMap { listOf(it, File("$it-wal"), File("$it-shm")) }
        old.forEach {
            it.parentFile!!.mkdirs()
            it.writeText("old")
        }
        val agent = Robolectric.buildBackupAgent(RestoreAgent::class.java).create().get()
        fun restore(destination: File) {
            val source = File.createTempFile("backup", null).apply { writeText("new") }
            ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY).use {
                agent.onRestoreFile(it, source.length(), destination, BackupAgent.TYPE_FILE, 0b110_000_000, 0)
            }
        }

        // The order of the files is up to Android.
        restore(File("$alarms-wal"))
        restore(alarms)

        assertEquals(listOf(alarms, File("$alarms-wal")), old.filter { it.exists() })
        assertEquals(listOf("new", "new"), listOf(alarms, File("$alarms-wal")).map { it.readText() })
    }

    @Test
    fun `Android calls the agent after a restore and still backs up files`() {
        val app = context.applicationInfo
        assertEquals(RestoreAgent::class.java.name, app.backupAgentName)
        assertTrue(app.flags and ApplicationInfo.FLAG_FULL_BACKUP_ONLY != 0)
        assertTrue(app.flags and ApplicationInfo.FLAG_ALLOW_BACKUP != 0)
    }
}
