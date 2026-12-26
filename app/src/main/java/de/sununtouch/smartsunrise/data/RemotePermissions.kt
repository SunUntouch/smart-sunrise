package de.sununtouch.smartsunrise.data

import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import de.sununtouch.smartsunrise.domain.GuardWindow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import java.io.File
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

/** What the user allows the remote control: the [groups] switched on, of 1 to 4, and the [GuardWindow] in hours. */
data class RemotePermissions(val groups: Set<Int> = emptySet(), val guardHours: Int = GuardWindow.DEFAULT_HOURS)

/**
 * Keeps the [RemotePermissions] in a file of their own, which Android neither backs up nor moves to a new phone
 * (smart-sunrise#170): they open this phone to another device, so they have to be given on each phone on purpose. The other
 * settings go along, see `data_extraction_rules.xml`.
 *
 * @param dataStore Made by [createRemotePermissionsStore], which takes over what older versions stored.
 */
class RemotePermissionsRepository(private val dataStore: DataStore<Preferences>) {

    /**
     * Emits first when the file was read, and never fails: as long as it cannot be read, everything is off and the guard
     * window at its default.
     */
    val permissions: Flow<RemotePermissions> = dataStore.data
        .map { preferences ->
            RemotePermissions(
                groups = GROUPS.filterValues { preferences[it] == true }.keys,
                guardHours = GuardWindow.sanitize(preferences[GUARD_HOURS] ?: GuardWindow.DEFAULT_HOURS),
            )
        }
        .retryWhen { cause, attempt ->
            if (cause !is Exception || cause is CancellationException) return@retryWhen false
            if (attempt == 0L) AppLog.e(TAG, "The permissions of the remote control cannot be read and count as off", cause)
            emit(RemotePermissions())
            delay(RETRY_PAUSE)
            true
        }

    /** Allows or forbids the operations of [group], 1 to 4. A write error is only logged. */
    suspend fun setGroupEnabled(group: Int, enabled: Boolean) {
        val key = requireNotNull(GROUPS[group]) { "No remote group $group" }
        savingSettings("Could not save a permission of the remote control") { dataStore.edit { it[key] = enabled } }
    }

    /** Sets the guard window, 0 for off or 2 to 24 hours. A write error is only logged. */
    suspend fun setGuardHours(hours: Int) {
        savingSettings("Could not save the guard window") { dataStore.edit { it[GUARD_HOURS] = GuardWindow.sanitize(hours) } }
    }

    private companion object {
        val RETRY_PAUSE = 10.seconds
    }
}

/**
 * Opens the [file] of the [RemotePermissions]. Its first read decides once, whether it takes over what a version up to 1.2.0
 * kept in the [settings], see [MoveFromSettings].
 *
 * A damaged file is copied aside and replaced with everything off, see [settingsCorruptionHandler] for the settings.
 *
 * @param isUpdate Whether the values in [settings] were set on this phone, see [isUpdateOfThisPhone].
 */
fun createRemotePermissionsStore(
    file: File,
    settings: DataStore<Preferences>,
    scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
    isUpdate: () -> Boolean,
): DataStore<Preferences> = PreferenceDataStoreFactory.create(
    corruptionHandler = ReplaceFileCorruptionHandler { error ->
        AppLog.e(TAG, "The permissions of the remote control are damaged and all switched off", error)
        keepDamagedCopy(file)
        // With the mark, so that old values that came back into the settings are not taken for the lost ones.
        mutablePreferencesOf(IS_MOVED to true)
    },
    migrations = listOf(MoveFromSettings(settings, isUpdate)),
    scope = scope,
) { file }

/**
 * Moves the permissions out of the [settings], where versions up to 1.2.0 kept them, so that no backup of Android carries
 * them any more.
 *
 * They only count on the phone where they were given. The settings of a new phone may come from a backup of such a version,
 * and then the permissions are dropped. Whether they count is decided once and remembered by [IS_MOVED] in the new file, in
 * the same write as the values. After that, old values in the settings are only removed, never read, whatever brought
 * them back.
 *
 * The process may end at any time: until that write, the settings keep everything and the move starts again; after it, only
 * the removal is left, which the next start does. What cannot be read or written is tried again as well, and until then
 * the permissions count as off.
 */
private class MoveFromSettings(
    private val settings: DataStore<Preferences>,
    private val isUpdate: () -> Boolean,
) : DataMigration<Preferences> {

    override suspend fun shouldMigrate(currentData: Preferences): Boolean = currentData[IS_MOVED] != true || try {
        settings.data.first().asMap().keys.any { it in OLD_KEYS }
    } catch (e: IOException) {
        AppLog.w(TAG, "Could not look for old permissions of the remote control", e)
        false
    }

    override suspend fun migrate(currentData: Preferences): Preferences {
        if (currentData[IS_MOVED] == true) return currentData
        val moved = currentData.toMutablePreferences()
        if (isUpdate()) {
            val old = settings.data.first()
            GROUPS.values.forEach { key -> old[key]?.let { moved[key] = it } }
            old[GUARD_HOURS]?.let { moved[GUARD_HOURS] = it }
            AppLog.i(TAG, "Took over the permissions of the remote control: ${moved.asMap()}")
        } else {
            AppLog.i(TAG, "The remote control starts switched off on this phone")
        }
        moved[IS_MOVED] = true
        return moved
    }

    override suspend fun cleanUp() {
        // Must not throw, as that would fail the read of the new file, which is complete by now.
        savingSettings("Could not remove the old permissions of the remote control") {
            settings.edit { preferences -> OLD_KEYS.forEach { preferences.remove(it) } }
        }
    }
}

private const val TAG = "RemotePermissions"

private val GROUPS: Map<Int, Preferences.Key<Boolean>> = (1..4).associateWith { booleanPreferencesKey("remote_group_$it") }
private val GUARD_HOURS = intPreferencesKey("remote_guard_hours")

/** Whether the values of the settings were taken over or dropped. Set with the first write of the file. */
private val IS_MOVED = booleanPreferencesKey("moved_from_settings")

/**
 * What versions up to 1.2.0 may have left in the settings. `remote_bridge_paired` is not moved but only removed: nothing reads
 * it, as only the bridge knows whether it is paired (smart-sunrise#102).
 */
private val OLD_KEYS: Set<Preferences.Key<*>> = GROUPS.values.toSet() + GUARD_HOURS + booleanPreferencesKey("remote_bridge_paired")
