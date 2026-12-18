package de.sununtouch.smartsunrise.ui.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.sununtouch.smartsunrise.alarm.AlarmController
import de.sununtouch.smartsunrise.alarm.AlarmRunStore
import de.sununtouch.smartsunrise.data.AlarmRepository
import de.sununtouch.smartsunrise.data.TemplateRepository
import de.sununtouch.smartsunrise.data.savingDatabase
import de.sununtouch.smartsunrise.domain.Alarm
import de.sununtouch.smartsunrise.domain.AlarmLock
import de.sununtouch.smartsunrise.domain.RunningAlarm
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Passes the actions of the list on to the controller, in a scope that outlives a screen rotation. */
class AlarmListViewModel(
    repository: AlarmRepository,
    private val controller: AlarmController,
    private val templateRepository: TemplateRepository,
    runStore: AlarmRunStore,
) : ViewModel() {

    /** The alarm whose run is in progress, with what it does and the buttons it offers, or null if none runs. */
    val runningAlarm: StateFlow<RunningAlarm?> = runStore.runningAlarm

    val templates: StateFlow<List<Alarm>> = templateRepository.templates
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val mutableHasSaveFailed = MutableStateFlow(false)

    /** Whether a change could not be stored, until [saveFailureShown]. */
    val hasSaveFailed: StateFlow<Boolean> = mutableHasSaveFailed.asStateFlow()

    fun saveFailureShown() {
        mutableHasSaveFailed.value = false
    }

    /** @param onDone Called once the template is stored. */
    fun saveTemplate(alarm: Alarm, onDone: () -> Unit) {
        save(onDone) { templateRepository.add(alarm) }
    }

    /** @param onDone Called once the template is gone, so that undoing is only offered then. */
    fun deleteTemplate(id: Long, onDone: () -> Unit) {
        save(onDone) { templateRepository.delete(id) }
    }

    fun restoreTemplate(template: Alarm) {
        save { templateRepository.restore(template) }
    }

    /** Null until the alarms are loaded. */
    val alarms: StateFlow<List<Alarm>?> = repository.alarms
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setEnabled(id: Long, enabled: Boolean) {
        save { controller.setEnabled(id, enabled) }
    }

    fun skipNextRun(id: Long) {
        save { controller.skipNextRun(id) }
    }

    /** Brings back a run that was skipped. */
    fun cancelSkip(id: Long) {
        save { controller.cancelSkip(id) }
    }

    fun setLock(id: Long, lock: AlarmLock) {
        save { controller.setLock(id, lock) }
    }

    /** @param onDone Called once the alarm is gone, so that undoing is only offered then. */
    fun delete(id: Long, onDone: () -> Unit) {
        save(onDone) { controller.delete(id) }
    }

    /**
     * Brings back a deleted alarm with all its settings and plans it again. It gets a new ID, as an
     * ID is never used twice, and a snooze from before the deletion does not come back.
     */
    fun restore(alarm: Alarm) {
        save { controller.create(alarm.copy(snoozedUntil = null, unansweredRuns = 0)) }
    }

    private fun save(onDone: () -> Unit = {}, change: suspend () -> Unit) {
        viewModelScope.launch {
            if (savingDatabase("Could not store a change from the list", change)) {
                onDone()
            } else {
                mutableHasSaveFailed.value = true
            }
        }
    }
}
