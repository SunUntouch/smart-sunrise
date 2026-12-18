package de.sununtouch.smartsunrise.ui.tutorial

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import de.sununtouch.smartsunrise.domain.TutorialFlow
import de.sununtouch.smartsunrise.domain.TutorialScreen
import de.sununtouch.smartsunrise.domain.TutorialStep
import de.sununtouch.smartsunrise.domain.TutorialTarget

/** Which part of the tutorial is on screen. */
enum class TutorialPhase {
    HIDDEN,

    /** The pages before the app, which explain it and ask for the permissions. */
    WELCOME,

    /** The guided tour over the real interface. */
    TOUR,
}

/**
 * The state of the tutorial, shared by the frame of the app, the screens that hold its targets and the overlay. It only
 * holds state: storing that the tutorial is done is up to the caller of [finish].
 */
@Stable
class TutorialController(
    phase: TutorialPhase = TutorialPhase.HIDDEN,
    step: TutorialStep = TutorialFlow.first,
    private var isStartChecked: Boolean = false,
) {

    var phase by mutableStateOf(phase)
        private set

    var step by mutableStateOf(step)
        private set

    /** The screen the user is on, as the frame of the app reports it. */
    var screen by mutableStateOf(TutorialScreen.OTHER)
        private set

    /** Where the targets on screen are, in window coordinates. A target that leaves the screen is removed. */
    internal val targets = mutableStateMapOf<TutorialTarget, Rect>()

    val isRunning: Boolean
        get() = phase != TutorialPhase.HIDDEN

    /** Whether the overlay of the tour is up, which needs the user on the screen of the current step. */
    val showsTourStep: Boolean
        get() = phase == TutorialPhase.TOUR && step.screen == screen

    /** The target the tour points at right now, so that it can scroll itself into view. */
    val activeTarget: TutorialTarget?
        get() = if (showsTourStep) step.target else null

    /**
     * Opens the welcome pages for a new user, once per start of the app: a tutorial skipped in the middle must not come
     * back while the app is open. Safe to call on every composition.
     */
    fun startOnce(isNewUser: Boolean) {
        if (isStartChecked) return
        isStartChecked = true
        if (isNewUser) startWelcome()
    }

    fun startWelcome() {
        phase = TutorialPhase.WELCOME
        step = TutorialFlow.first
    }

    fun startTour() {
        phase = TutorialPhase.TOUR
        step = TutorialFlow.first
    }

    /** Moves on, and ends the tour after its last step. Returns false when it ended, so the caller can store that. */
    fun next(): Boolean {
        val next = TutorialFlow.next(step) ?: return false.also { phase = TutorialPhase.HIDDEN }
        step = next
        return true
    }

    fun finish() {
        phase = TutorialPhase.HIDDEN
    }

    fun onScreen(screen: TutorialScreen) {
        this.screen = screen
        if (phase == TutorialPhase.TOUR) step = TutorialFlow.onScreen(step, screen)
    }

    internal fun report(target: TutorialTarget, bounds: Rect) {
        // Layout reports often, and an unchanged value must not redraw the overlay.
        if (targets[target] != bounds) targets[target] = bounds
    }

    internal fun remove(target: TutorialTarget) {
        targets.remove(target)
    }

    companion object {
        /** Keeps phase and step when the screen rotates or the process is recreated. */
        val saver: Saver<TutorialController, Any> = listSaver(
            save = { listOf(it.phase.name, it.step.name, it.isStartChecked.toString()) },
            restore = { TutorialController(TutorialPhase.valueOf(it[0]), TutorialStep.valueOf(it[1]), it[2].toBoolean()) },
        )
    }
}

/** The tutorial of the app, or null where there is none, such as in previews. */
val LocalTutorial = staticCompositionLocalOf<TutorialController?> { null }

/**
 * Marks an element the tour can point at. It reports where the element is, and scrolls it into view when its step comes,
 * so that a target further down in the editor is not hidden below the screen.
 */
fun Modifier.tutorialTarget(target: TutorialTarget): Modifier = composed {
    val controller = LocalTutorial.current ?: return@composed Modifier
    val requester = remember { BringIntoViewRequester() }
    val isActive = controller.activeTarget == target
    LaunchedEffect(isActive) {
        if (isActive) requester.bringIntoView()
    }
    DisposableEffect(controller, target) {
        onDispose { controller.remove(target) }
    }
    Modifier
        .bringIntoViewRequester(requester)
        .onGloballyPositioned { controller.report(target, it.boundsInWindow()) }
}
