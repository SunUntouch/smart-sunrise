package de.sununtouch.smartsunrise.remote

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import de.sununtouch.smartsunrise.MainActivity
import de.sununtouch.smartsunrise.R
import de.sununtouch.smartsunrise.SmartSunriseApplication
import de.sununtouch.smartsunrise.alarm.NotificationIds
import de.sununtouch.smartsunrise.data.AppLog
import de.sununtouch.smartsunrise.domain.Alarm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

/**
 * The notifications of the remote control (smart-sunrise#4) in a channel of their own:
 * - a change from outside that went through, with "Undo" until it can no longer be undone;
 * - a command that waits for a tap on the phone, with "Allow" and "Reject", which goes away by itself when it expires.
 *
 * Each notification carries the command ID as its tag, so that several can stand side by side. A failure in here is
 * logged and never touches an alarm.
 *
 * @param now The current time, which tests set.
 */
class RemoteNotifications(
    private val context: Context,
    private val now: () -> ZonedDateTime = ZonedDateTime::now,
) {
    private val manager: NotificationManager = context.getSystemService(NotificationManager::class.java)

    /** Creates the channel; it can run any number of times. */
    fun createChannel() {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.remote_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.remote_channel_description)
            },
        )
    }

    /** Tells about [change] with the action "Undo", which stays until [RemoteChange.undoUntil]. */
    fun showChange(change: RemoteChange) {
        val textRes = RemoteTexts.changed(change.op) ?: return
        val remaining = change.undoUntil - nowMillis()
        if (remaining <= 0) return
        val alarm = change.before ?: change.after
        val client = RemoteTexts.client(context, change.client)
        val text = if (change.op == RemoteOp.ALARM_SKIP_NEXT) {
            val today = now().toLocalDate()
            val skipped = change.after?.skippedDate ?: today
            context.getString(textRes, client, RemoteTexts.alarm(context, alarm), RemoteTexts.day(context, skipped, today))
        } else {
            context.getString(textRes, client, RemoteTexts.alarm(context, alarm))
        }
        val notification = builder(R.string.remote_changed_title, text)
            .setTimeoutAfter(remaining)
            .addAction(0, context.getString(R.string.remote_undo), actionIntent(ACTION_UNDO, change.commandId))
            .build()
        post(NotificationIds.REMOTE_CHANGE, change.commandId, notification)
    }

    /**
     * Brings the notifications that ask for a tap in line with [pending]: one for each waiting command, and none for a
     * command that no longer waits.
     *
     * @param alarmOf Reads an alarm for the text, null when it is gone.
     */
    suspend fun syncApprovals(pending: List<PendingApproval>, alarmOf: suspend (Long) -> Alarm?) {
        val waitingIds = pending.map { it.command.id }.toSet()
        shownTags(NotificationIds.REMOTE_APPROVAL).filter { it !in waitingIds }.forEach {
            manager.cancel(it, NotificationIds.REMOTE_APPROVAL)
        }
        pending.forEach { approval ->
            val alarm = try {
                approval.command.alarmId?.let { alarmOf(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The question still has to show, if only without the time of the alarm.
                AppLog.w(TAG, "Could not read the alarm of command ${approval.command.id}", e)
                null
            }
            showApproval(approval, alarm)
        }
    }

    /** Asks for a tap for [approval] on [alarm], with "Allow" and "Reject", until the command expires. */
    fun showApproval(approval: PendingApproval, alarm: Alarm?) {
        val command = approval.command
        val textRes = RemoteTexts.waiting(command.op) ?: return
        val remaining = approval.validUntil - nowMillis()
        if (remaining <= 0) {
            manager.cancel(command.id, NotificationIds.REMOTE_APPROVAL)
            return
        }
        val shown = alarm ?: if (command.op == RemoteOp.ALARM_CREATE) {
            runCatching { RemoteCommandExecutor.created(command.fields) }.getOrNull()
        } else {
            null
        }
        val text = context.getString(textRes, RemoteTexts.client(context, command.client), RemoteTexts.alarm(context, shown))
        val notification = builder(R.string.remote_waiting_title, text)
            // The app only notices the end at the next command, so the system takes it away on time.
            .setTimeoutAfter(remaining)
            .setOnlyAlertOnce(true)
            .addAction(0, context.getString(R.string.remote_allow), actionIntent(ACTION_APPROVE, command.id))
            .addAction(0, context.getString(R.string.remote_reject), actionIntent(ACTION_REJECT, command.id))
            .build()
        post(NotificationIds.REMOTE_APPROVAL, command.id, notification)
    }

    /**
     * Runs the button of a notification: approves, rejects or undoes the command it names through [executor], and takes
     * the notification away. An undo that fails leaves the alarm as it is and says so in place of the button.
     */
    suspend fun handle(intent: Intent, executor: RemoteCommandExecutor) {
        val commandId = intent.getStringExtra(EXTRA_COMMAND_ID) ?: return
        when (intent.action) {
            ACTION_APPROVE -> {
                manager.cancel(commandId, NotificationIds.REMOTE_APPROVAL)
                executor.approve(commandId)
            }
            ACTION_REJECT -> {
                manager.cancel(commandId, NotificationIds.REMOTE_APPROVAL)
                executor.reject(commandId)
            }
            ACTION_UNDO -> when (executor.undo(commandId)) {
                UndoResult.UNDONE -> manager.cancel(commandId, NotificationIds.REMOTE_CHANGE)
                UndoResult.CHANGED_SINCE -> showNotUndone(commandId, R.string.remote_undo_changed_since)
                UndoResult.FAILED -> showNotUndone(commandId, R.string.remote_undo_failed)
            }
        }
    }

    private fun showNotUndone(commandId: String, textRes: Int) =
        post(NotificationIds.REMOTE_CHANGE, commandId, builder(R.string.remote_changed_title, context.getString(textRes)).build())

    private fun nowMillis(): Long = now().toInstant().toEpochMilli()

    private fun builder(titleRes: Int, text: String) = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_shield)
        .setContentTitle(context.getString(titleRes))
        .setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setCategory(NotificationCompat.CATEGORY_STATUS)
        .setContentIntent(appIntent())
        .setAutoCancel(true)

    private fun post(id: Int, tag: String, notification: Notification) {
        try {
            createChannel()
            manager.notify(tag, id, notification)
        } catch (e: SecurityException) {
            // Notifications not allowed: the command still waits and runs out, the change stays in the log.
            AppLog.w(TAG, "Could not show a notification of the remote control", e)
        }
    }

    private fun shownTags(id: Int): List<String> = try {
        manager.activeNotifications.filter { it.id == id && it.tag != null }.map { it.tag }
    } catch (e: RuntimeException) {
        AppLog.w(TAG, "Could not read the shown notifications", e)
        emptyList()
    }

    private fun actionIntent(action: String, commandId: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        // Each command and button has its own request code, so that the extras of one never replace another's.
        (action + commandId).hashCode(),
        Intent(context, RemoteActionReceiver::class.java).setAction(action).putExtra(EXTRA_COMMAND_ID, commandId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun appIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        private const val TAG = "RemoteNotifications"

        /** The channel "Remote control". */
        const val CHANNEL = "remote_control"

        /** The button "Allow" of a waiting command. */
        const val ACTION_APPROVE = "de.sununtouch.smartsunrise.action.REMOTE_APPROVE"

        /** The button "Reject" of a waiting command. */
        const val ACTION_REJECT = "de.sununtouch.smartsunrise.action.REMOTE_REJECT"

        /** The button "Undo" of a change. */
        const val ACTION_UNDO = "de.sununtouch.smartsunrise.action.REMOTE_UNDO"

        /** The ID of the command a button acts on. */
        const val EXTRA_COMMAND_ID = "commandId"
    }
}

/** Receives the buttons of [RemoteNotifications] and hands them to the one executor of the [AppContainer][de.sununtouch.smartsunrise.AppContainer]. */
class RemoteActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as SmartSunriseApplication).container
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                container.remoteNotifications.handle(intent, container.remoteCommandExecutor)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e("RemoteActionReceiver", "Could not handle a button of the remote control", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
