package de.sununtouch.smartsunrise.ui.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.sununtouch.smartsunrise.alarm.AlarmController
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.data.TemplateRepository
import de.sununtouch.smartsunrise.data.savingDatabase
import de.sununtouch.smartsunrise.domain.Alarm
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * Holds the edited copy of an alarm. Nothing is stored or planned before [save].
 *
 * @param isCopy Starts a new alarm from the alarm with [alarmId] instead of changing that one.
 * @param copyName The name of a copy, made from the name of its original.
 * @param request A new alarm as another app asked for it, to start from instead of the current time.
 * @param templateId The template that a new alarm starts from, at the current time.
 * @param hasRequestedTime Whether [request] came from another app with the time it asked for, which the editor then
 *   keeps instead of opening the time picker. A built-in template also arrives as [request], at the current time.
 */
class AlarmEditorViewModel(
    private val alarmId: Long,
    private val repository: AlarmRepository,
    private val controller: AlarmController,
    val isCopy: Boolean = false,
    private val copyName: (String) -> String = { it },
    private val request: Alarm? = null,
    private val templateId: Long = NO_TEMPLATE,
    private val templates: TemplateRepository? = null,
    private val hasRequestedTime: Boolean = false,
) : ViewModel() {

    private var original: Alarm? = null
    private val mutableDraft = MutableStateFlow<Alarm?>(null)

    /** Null while loading. */
    val draft: StateFlow<Alarm?> = mutableDraft.asStateFlow()

    private val mutableIsMissing = MutableStateFlow(false)

    /**
     * Whether the alarm to edit or copy does not exist, as when a link to the editor names an alarm deleted in the
     * meantime. The draft then stays null and saving does nothing, so the screen leaves (smart-sunrise#95).
     */
    val isMissing: StateFlow<Boolean> = mutableIsMissing.asStateFlow()

    /** Whether saving creates an alarm, which is also the case for a copy. */
    val isNew: Boolean = alarmId == NEW_ALARM || isCopy

    /**
     * Whether the editor opens the time picker right away: a new alarm starts at the current time, which is never the
     * wanted one. A copy keeps the time of its original, and a request from another app the time it asked for.
     */
    val opensTimePickerAtStart: Boolean = alarmId == NEW_ALARM && !isCopy && !hasRequestedTime

    /** Set by the first [save] or [delete], so that a second tap neither stores the alarm twice nor leaves twice. */
    private var isLeaving = false

    private val mutableHasSaveFailed = MutableStateFlow(false)

    /** Whether saving or deleting failed, until [saveFailureShown]. The editor stays open with its draft. */
    val hasSaveFailed: StateFlow<Boolean> = mutableHasSaveFailed.asStateFlow()

    fun saveFailureShown() {
        mutableHasSaveFailed.value = false
    }

    val hasUnsavedChanges: Boolean
        get() = mutableDraft.value != original

    init {
        viewModelScope.launch {
            val loaded = when {
                isCopy -> repository.get(alarmId)?.let { it.duplicate(copyName(it.name)) }
                alarmId == NEW_ALARM -> {
                    val now = LocalTime.now().truncatedTo(ChronoUnit.MINUTES)
                    request
                        ?: templates?.takeIf { templateId != NO_TEMPLATE }?.get(templateId)?.fromTemplate(now)
                        ?: Alarm(time = now, enabled = true)
                }
                else -> repository.get(alarmId)
            }
            original = loaded
            mutableDraft.value = loaded
            mutableIsMissing.value = loaded == null
        }
    }

    /** Changes the draft only. Nothing reaches the alarm until it is saved. */
    fun edit(change: (Alarm) -> Alarm) {
        mutableDraft.value = mutableDraft.value?.let(change)
    }

    /**
     * Whether saving asks if the alarm is to be on or off. With [askOnSave] it always does. Otherwise it only asks for an
     * alarm that is off, such as a copy, a one-time alarm that has rung or one switched off by hand, as keeping it off
     * without a word could make the user oversleep. An alarm that is on is saved on.
     *
     * For an alarm that exists, it goes by the stored alarm and not the draft: the alarm may have rung and switched
     * itself off while the editor was open, and saving the draft would switch it on again without asking.
     */
    suspend fun asksOnOrOff(askOnSave: Boolean): Boolean {
        if (askOnSave) return true
        val stored = if (isNew) null else repository.get(alarmId)
        return (stored ?: mutableDraft.value)?.enabled == false
    }

    /** Saves an alarm that is on right away, and else calls [onAsk] for the choice, see [asksOnOrOff]. */
    fun saveOrAsk(askOnSave: Boolean, onAsk: () -> Unit, onDone: () -> Unit) {
        if (isLeaving) return
        viewModelScope.launch {
            // Only an alarm that is on gets to the saving, and a new alarm starts switched on.
            if (asksOnOrOff(askOnSave)) onAsk() else save(enabled = true, onDone)
        }
    }

    /**
     * Stores and plans the alarm, and hands its next wake-up time to the list through [SavedAlarmNotice] when it is on.
     *
     * @param enabled Whether the alarm is to be on after saving.
     */
    fun save(enabled: Boolean, onDone: () -> Unit) {
        if (isLeaving) return
        val toSave = mutableDraft.value?.copy(enabled = enabled) ?: return
        val base = original ?: return
        leave(onDone) {
            val id = if (isNew) {
                controller.create(toSave)
            } else {
                // Only what was changed here, onto the alarm as stored by now (smart-sunrise#110). Whether it is on
                // was chosen just now in any case.
                toSave.id.also { id -> controller.update(id) { it.withChangesOf(base, toSave).copy(enabled = enabled) } }
            }
            // The planned time, as the controller worked it out, so that a skipped date is already in it.
            repository.get(id)?.takeIf { it.enabled }?.plannedWakeAt?.let { SavedAlarmNotice.post(it) }
        }
    }

    /** Deletes the alarm and its planned run right away, and leaves the screen through [onDone] when that is done. */
    fun delete(onDone: () -> Unit) {
        if (isLeaving) return
        leave(onDone) { controller.delete(alarmId) }
    }

    /** Stores [change] and leaves through [onDone]; a write error keeps the editor open. */
    private fun leave(onDone: () -> Unit, change: suspend () -> Unit) {
        isLeaving = true
        viewModelScope.launch {
            if (savingDatabase("Could not store a change from the editor", change)) {
                onDone()
            } else {
                isLeaving = false
                mutableHasSaveFailed.value = true
            }
        }
    }

    companion object {
        const val NEW_ALARM = -1L
        const val NO_TEMPLATE = -1L
    }
}
