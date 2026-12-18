package de.sununtouch.smartsunrise.domain

/** The screens the guided tour of the first start knows. Everything else pauses the tour until the user comes back. */
enum class TutorialScreen { LIST, EDITOR, SETTINGS, OTHER }

/** An element of the real interface that a step of the tour points at. */
enum class TutorialTarget {
    ADD_BUTTON,
    ALARM_TIME,
    REPEAT_DAYS,
    LIGHT,
    SAVE_BUTTON,
    ALARM_SWITCH,
    ALARM_CARD,
    SETTINGS_BUTTON,

    /** The entry "System and diagnostics" of the settings, whose page starts the introduction again. */
    SYSTEM_SETTINGS_ENTRY,
}

/**
 * One step of the guided tour, which follows the welcome pages. Each step points at an element on one screen, and the
 * user can tap that element, which is how the tour teaches at the real place instead of in pictures.
 *
 * @property screen Where the step is shown.
 * @property target What it points at, or null for a step that only explains, such as what happens when it rings.
 * @property opensScreen The screen that tapping the target opens. The tour then goes on there by itself.
 */
enum class TutorialStep(
    val screen: TutorialScreen,
    val target: TutorialTarget?,
    val opensScreen: TutorialScreen? = null,
) {
    ADD_ALARM(TutorialScreen.LIST, TutorialTarget.ADD_BUTTON, opensScreen = TutorialScreen.EDITOR),
    ALARM_TIME(TutorialScreen.EDITOR, TutorialTarget.ALARM_TIME),
    REPEAT_DAYS(TutorialScreen.EDITOR, TutorialTarget.REPEAT_DAYS),
    LIGHT(TutorialScreen.EDITOR, TutorialTarget.LIGHT),
    SAVE(TutorialScreen.EDITOR, TutorialTarget.SAVE_BUTTON, opensScreen = TutorialScreen.LIST),
    ALARM_SWITCH(TutorialScreen.LIST, TutorialTarget.ALARM_SWITCH),
    ALARM_CARD(TutorialScreen.LIST, TutorialTarget.ALARM_CARD),
    RINGING(TutorialScreen.LIST, target = null),
    SETTINGS(TutorialScreen.LIST, TutorialTarget.SETTINGS_BUTTON, opensScreen = TutorialScreen.SETTINGS),
    RESTART(TutorialScreen.SETTINGS, TutorialTarget.SYSTEM_SETTINGS_ENTRY),
}

/** How the tour moves on. Kept apart from Compose, so that every way through it can be tested. */
object TutorialFlow {

    val first: TutorialStep = TutorialStep.entries.first()

    /**
     * The step after "Next" on [step], or null when the tour is over. A step whose target opens another screen skips the
     * steps there, as the user chose not to go there; a step with nothing left on its own screen offers no "Next" at all.
     */
    fun next(step: TutorialStep): TutorialStep? =
        TutorialStep.entries.drop(step.ordinal + 1).firstOrNull { it.screen == step.screen }

    /** Whether [step] offers "Next", instead of waiting for its target to be tapped. */
    fun canGoNext(step: TutorialStep): Boolean = next(step) != null

    /**
     * The step to show once the user is on [screen]. The current step stays while the screen fits it, and while the user
     * is somewhere the tour does not know. Otherwise the tour jumps ahead to the next step on that screen, which covers
     * tapping a target that opens a screen as well as leaving the editor with Back. Steps behind are never shown again.
     */
    fun onScreen(step: TutorialStep, screen: TutorialScreen): TutorialStep {
        if (step.screen == screen || screen == TutorialScreen.OTHER) return step
        return TutorialStep.entries.drop(step.ordinal + 1).firstOrNull { it.screen == screen } ?: step
    }

    /** The number of [step], counted from one, for "3 of 10". */
    fun position(step: TutorialStep): Int = step.ordinal + 1

    val count: Int = TutorialStep.entries.size
}
