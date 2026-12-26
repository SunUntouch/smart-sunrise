package de.sununtouch.smartsunrise

import android.content.Context
import android.media.AudioManager
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import de.sununtouch.smartsunrise.alarm.AlarmController
import de.sununtouch.smartsunrise.alarm.AlarmRunStore
import de.sununtouch.smartsunrise.alarm.AlarmScheduler
import de.sununtouch.smartsunrise.alarm.AlarmVolume
import de.sununtouch.smartsunrise.alarm.SunriseRunControl
import de.sununtouch.smartsunrise.alarm.SystemAlarmScheduler
import de.sununtouch.smartsunrise.backup.AutoExportNotification
import de.sununtouch.smartsunrise.backup.AutoExporter
import de.sununtouch.smartsunrise.backup.BackupManager
import de.sununtouch.smartsunrise.backup.BackupTransfer
import de.sununtouch.smartsunrise.backup.DocumentFolders
import de.sununtouch.smartsunrise.backup.ImportMode
import de.sununtouch.smartsunrise.backup.RestoreMark
import de.sununtouch.smartsunrise.data.AlarmDatabase
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.data.DatabaseLoss
import de.sununtouch.smartsunrise.data.KeepDamagedDatabase
import de.sununtouch.smartsunrise.data.RemotePermissionsRepository
import de.sununtouch.smartsunrise.data.SettingsRepository
import de.sununtouch.smartsunrise.data.createRemotePermissionsStore
import de.sununtouch.smartsunrise.data.isUpdateOfThisPhone
import de.sununtouch.smartsunrise.data.settingsCorruptionHandler
import de.sununtouch.smartsunrise.data.TemplateDatabase
import de.sununtouch.smartsunrise.data.TemplateRepository
import de.sununtouch.smartsunrise.data.defaultExternalRequests
import de.sununtouch.smartsunrise.remote.RemoteBridgeNotifier
import de.sununtouch.smartsunrise.remote.RemoteCommandExecutor
import de.sununtouch.smartsunrise.remote.RemoteStateStore
import de.sununtouch.smartsunrise.remote.SunriseRemoteRunPort
import de.sununtouch.smartsunrise.remote.RemoteNotifications
import kotlinx.coroutines.launch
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

    /** Whether the alarms were lost with a damaged database, until the user has answered the card about it. */
    val alarmLoss by lazy { DatabaseLoss(File(deviceProtectedContext.filesDir, "alarms.lost"), what = "alarms") }

    /** The same for the templates. Found once they are read, which the alarm list and every backup do. */
    val templateLoss by lazy { DatabaseLoss(File(deviceProtectedContext.filesDir, "templates.lost"), what = "templates") }

    /** Whether restoring a backup was cut off by the end of the process, until the user has answered the card about it. */
    val restoreMark by lazy { RestoreMark(File(deviceProtectedContext.filesDir, "restore.running")) }

    private val database by lazy {
        Room.databaseBuilder(deviceProtectedContext, AlarmDatabase::class.java, "alarms.db")
            .openHelperFactory(KeepDamagedDatabase(onDamaged = alarmLoss::report))
            .build()
    }

    val alarmRepository by lazy { AlarmRepository(database.alarmDao(), isLossOpen = { alarmLoss.isOpen.value }) }

    /** In regular storage, as templates are only needed with the phone unlocked. */
    val templateRepository by lazy {
        TemplateRepository(
            Room.databaseBuilder(appContext, TemplateDatabase::class.java, "templates.db")
                .openHelperFactory(KeepDamagedDatabase(onDamaged = templateLoss::report))
                .build()
                .alarmDao(),
        )
    }

    /**
     * The file is set directly, as the DataStore helpers would resolve it in regular storage. A damaged file is replaced by
     * the defaults instead of failing every read, see [settingsCorruptionHandler].
     */
    private val settingsStore by lazy {
        val file = File(deviceProtectedContext.filesDir, "datastore/settings.preferences_pb")
        PreferenceDataStoreFactory.create(corruptionHandler = settingsCorruptionHandler(file)) { file }
    }

    /** What the remote control may do, beside the settings in a file that no backup includes (smart-sunrise#170). */
    private val remotePermissions by lazy {
        val file = File(deviceProtectedContext.filesDir, "datastore/remote-permissions.preferences_pb")
        RemotePermissionsRepository(createRemotePermissionsStore(file, settingsStore) { isUpdateOfThisPhone(appContext) })
    }

    val settingsRepository by lazy {
        SettingsRepository(
            settingsStore,
            externalRequestsDefault = defaultExternalRequests(isDebugBuild = BuildConfig.DEBUG),
            remotePermissions = remotePermissions,
        )
    }

    val alarmScheduler: AlarmScheduler by lazy { SystemAlarmScheduler(appContext) }
    val alarmRunStore by lazy { AlarmRunStore() }

    /** The one place that raises the alarm volume of the phone, for alarms, timers and previews. */
    val alarmVolume by lazy {
        AlarmVolume(appContext.getSystemService(AudioManager::class.java), File(deviceProtectedContext.filesDir, "alarm-volume.before"))
    }

    val alarmController by lazy { AlarmController(alarmRepository, alarmScheduler, SunriseRunControl(appContext, alarmRunStore)) }

    /** The way back to the bridge app of the remote control. */
    val remoteBridgeNotifier by lazy { RemoteBridgeNotifier(appContext, { settingsRepository.settings.first() }) }

    val backupManager by lazy {
        BackupManager(
            alarmRepository = alarmRepository,
            templateRepository = templateRepository,
            settingsRepository = settingsRepository,
            alarmController = alarmController,
            restoreMark = restoreMark,
            appVersion = appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName,
            isRunActive = { alarmRunStore.runningAlarmId.value != null },
            appPackage = appContext.packageName,
            onAlarmsImported = alarmLoss::close,
            onTemplatesImported = templateLoss::close,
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
            // Whoever lost only the templates would get every alarm twice by adding everything.
            suggestedMode = { if (templateLoss.isOpen.value && !alarmLoss.isOpen.value) ImportMode.TEMPLATES else ImportMode.ADD },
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
            // After an import that was cut off, a backup would hold a mix of the old and the restored state.
            isPaused = { alarmLoss.isOpen.value || templateLoss.isOpen.value || restoreMark.isInterrupted.value },
        )
    }

    /** The notifications of the remote control: changes with "Undo", and commands that wait for a tap. */
    val remoteNotifications by lazy { RemoteNotifications(appContext) }

    /** Keeps the notifications that ask for a tap in line with the waiting commands, as long as the process lives. */
    private val remoteScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Default) }

    /**
     * The one executor of the remote control (smart-sunrise#4), for its provider and the notifications. Its state lies
     * beside the settings in device-protected storage, so that a waiting command or an undo still works before the first
     * unlock; no backup includes it. Created on first use only: with the remote control off, nothing of it runs.
     */
    val remoteCommandExecutor by lazy {
        RemoteCommandExecutor(
            controller = alarmController,
            repository = alarmRepository,
            runPort = SunriseRemoteRunPort(appContext, alarmRunStore),
            store = RemoteStateStore(deviceProtectedContext.filesDir),
            settings = { settingsRepository.settings.first() },
            onDecided = { remoteBridgeNotifier.notifyConfirmed(it) },
            onChanged = { change -> remoteNotifications.showChange(change) },
        ).also { executor ->
            remoteScope.launch {
                executor.pendingApprovals.collect { pending -> remoteNotifications.syncApprovals(pending) { alarmRepository.get(it) } }
            }
        }
    }
}
