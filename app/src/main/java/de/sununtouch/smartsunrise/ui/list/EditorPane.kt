package de.sununtouch.smartsunrise.ui.list

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import de.sununtouch.smartsunrise.domain.BuiltInTemplate
import de.sununtouch.smartsunrise.ui.editor.AlarmEditorViewModel

/**
 * The editor that the list shows beside itself on a large window (Ü9), or in its place once the window gets too small
 * for both. Kept by the list destination, so that the draft in it survives what rebuilds the screen, such as turning
 * the device, a change of the theme or the font size, split screen, and a visit to another screen.
 *
 * Each opening gets view models of its own in [owner], which go when the pane closes or opens something else. The
 * request also survives the end of the process, the draft does not: the editor then starts again from the stored alarm.
 */
@Stable
class EditorPaneViewModel(private val handle: SavedStateHandle) : ViewModel() {

    /** What the pane shows, or null while it is closed. */
    var request: EditorRequest? by mutableStateOf(restore(handle))
        private set

    /** The store of the view models of the editor that is open now. */
    var owner: ViewModelStoreOwner = newOwner()
        private set

    /** Tells whether the editor in the pane has changes that are not saved; the editor sets it once it is there. */
    var hasUnsavedChanges: () -> Boolean = { false }

    /** The alarm that the pane changes, or null when it is closed or makes a new alarm. */
    val editedAlarmId: Long?
        get() = request?.takeIf { !it.isCopy && it.alarmId != AlarmEditorViewModel.NEW_ALARM }?.alarmId

    /** Opens [next] in the pane and drops the editor shown so far with its draft; null closes the pane. */
    fun show(next: EditorRequest?) {
        if (next == request) return
        owner.viewModelStore.clear()
        owner = newOwner()
        hasUnsavedChanges = { false }
        request = next
        store(handle, next)
    }

    override fun onCleared() {
        owner.viewModelStore.clear()
    }

    private companion object {
        const val KEY_ALARM = "pane_alarm"
        const val KEY_COPY = "pane_copy"
        const val KEY_TEMPLATE = "pane_template"
        const val KEY_BUILT_IN = "pane_built_in"

        fun newOwner(): ViewModelStoreOwner = object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }

        fun restore(handle: SavedStateHandle): EditorRequest? {
            val alarmId = handle.get<Long>(KEY_ALARM) ?: return null
            return EditorRequest(
                alarmId = alarmId,
                isCopy = handle.get<Boolean>(KEY_COPY) ?: false,
                templateId = handle.get<Long>(KEY_TEMPLATE) ?: AlarmEditorViewModel.NO_TEMPLATE,
                builtIn = BuiltInTemplate.of(handle.get<String>(KEY_BUILT_IN)),
            )
        }

        fun store(handle: SavedStateHandle, request: EditorRequest?) {
            handle[KEY_ALARM] = request?.alarmId
            handle[KEY_COPY] = request?.isCopy
            handle[KEY_TEMPLATE] = request?.templateId
            handle[KEY_BUILT_IN] = request?.builtIn?.name
        }
    }
}

/**
 * What the frame of the app needs to know about the editor of the list: it turns off swiping to the next main screen
 * while the editor is open, and hides the navigation while the editor fills the screen like a screen of its own.
 */
@Stable
class EditorPaneStatus {
    /** The editor is open, beside the list or in its place. */
    var isOpen by mutableStateOf(false)

    /** The editor fills the screen in place of the list, as the window has no room for both. */
    var isFullScreen by mutableStateOf(false)
}
