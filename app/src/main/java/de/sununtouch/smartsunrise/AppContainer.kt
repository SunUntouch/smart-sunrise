package de.sununtouch.smartsunrise

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import de.sununtouch.smartsunrise.alarm.AlarmController
import de.sununtouch.smartsunrise.alarm.AlarmRunStore
import de.sununtouch.smartsunrise.alarm.AlarmScheduler
import de.sununtouch.smartsunrise.alarm.SunriseRunControl
import de.sununtouch.smartsunrise.alarm.SystemAlarmScheduler
import de.sununtouch.smartsunrise.backup.AutoExportNotification
import de.sununtouch.smartsunrise.backup.AutoExporter
import de.sununtouch.smartsunrise.backup.BackupManager
import de.sununtouch.smartsunrise.backup.BackupTransfer
import de.sununtouch.smartsunrise.backup.DocumentFolders
import de.sununtouch.smartsunrise.data.AlarmDatabase
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.data.settingsCorruptionHandler
import de.sununtouch.smartsunrise.data.TemplateDatabase
import de.sununtouch.smartsunrise.data.TemplateRepository
import de.sununtouch.smartsunrise.remote.RemoteBridgeNotifier
import de.sununtouch.smartsunrise.remote.RemoteCommandExecutor
import de.sununtouch.smartsunrise.remote.RemoteStateStore
import de.sununtouch.smartsunrise.remote.SunriseRemoteRunPort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import java.io.File

/**
 * Creates and holds the app-wide singletons.
 *
 * Alarms have to ring after a reboot, before the user unlocked the device for the first time. All
 * data therefore lives in device-protected storage, which is readable at that point.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val deviceProtectedContext = appContext.createDeviceProtectedStorageContext()

    private val database by lazy {
        Room.databaseBuilder(deviceProtectedContext, AlarmDatabase::class.java, "alarms.db").build()
    }

    val alarmRepository by lazy { AlarmRepository(database.alarmDao()) }

    /** In regular storage, as templates are only needed with the phone unlocked. */
    val templateRepository by lazy {
        TemplateRepository(Room.databaseBuilder(appContext, TemplateDatabase::class.java, "templates.db").build().alarmDao())
    }

    /**
     * The file is set directly, as the DataStore helpers would resolve it in regular storage. A damaged file is replaced by
     * the defaults instead of failing every read, see [settingsCorruptionHandler].
     */
    val settingsRepository by lazy {
        val file = File(deviceProtectedContext.filesDir, "datastore/settings.preferences_pb")
        SettingsRepository(
            PreferenceDataStoreFactory.create(corruptionHandler = settingsCorruptionHandler(file)) { file },
        )
    }

    val alarmScheduler: AlarmScheduler by lazy { SystemAlarmScheduler(appContext) }
    val alarmRunStore by lazy { AlarmRunStore() }
    val alarmController by lazy { AlarmController(alarmRepository, alarmScheduler, SunriseRunControl(appContext, alarmRunStore)) }

    /** The way back to the bridge app of the remote control. */
    val remoteBridgeNotifier by lazy { RemoteBridgeNotifier(appContext, { settingsRepository.settings.first() }) }

    /**
     * The one executor of the remote control, for its provider and the notification that asks for a tap. Its files lie
     * in regular storage, as the provider is only reachable with the phone unlocked, and no backup includes them.
     */
    val remoteCommandExecutor by lazy {
        RemoteCommandExecutor(
            controller = alarmController,
            repository = alarmRepository,
            runPort = SunriseRemoteRunPort(appContext, alarmRunStore),
            store = RemoteStateStore(appContext.filesDir),
            settings = { settingsRepository.settings.first() },
            onDecided = { remoteBridgeNotifier.notifyConfirmed(it) },
        )
    }

    val backupManager by lazy {
        BackupManager(
            alarmRepository = alarmRepository,
            templateRepository = templateRepository,
            settingsRepository = settingsRepository,
            alarmController = alarmController,
            appVersion = appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName,
            isRunActive = { alarmRunStore.runningAlarmId.value != null },
        )
    }

    /** Never ends, so that an import or export is not cut off when its screen goes away. */
    private val backupScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

    val backupTransfer by lazy {
        BackupTransfer(
            manager = backupManager,
            scope = backupScope,
            openInput = { appContext.contentResolver.openInputStream(it) },
            // Truncating, as a provider may hand out an existing file, whose longer rest would break the JSON.
            openOutput = { appContext.contentResolver.openOutputStream(it, "wt") },
        )
    }

    val autoExporter by lazy {
        AutoExporter(
            manager = backupManager,
            settingsRepository = settingsRepository,
            folders = DocumentFolders(appContext.contentResolver),
            scope = backupScope,
            showFailure = { isShown ->
                if (isShown) AutoExportNotification.show(appContext) else AutoExportNotification.hide(appContext)
            },
        )
    }
}
