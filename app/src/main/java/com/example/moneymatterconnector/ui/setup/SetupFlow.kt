package com.example.moneymatterconnector.ui.setup

/** The steps of the setup wizard, in order. [DONE] is the last one and has no step after it. */
enum class SetupStep { WELCOME, DESTINATION, PERMISSIONS, APPS, CLAUDE, PROTECT, DONE }

/** What the step rules need to know: whether a destination is set up, and whether notifications are readable. */
data class SetupFacts(val destinationConfigured: Boolean, val listenerGranted: Boolean)

/** The rules of the wizard's steps: when Next and Skip are allowed, and where Back and Next go. */
object SetupFlow {
    /** Number of numbered steps, shown as "Step n of 6". The welcome screen is not numbered. */
    const val NUMBERED_STEPS = 6

    /** Steps the user may leave without finishing their requirement. Notification access is never skipped. */
    private val skippable = setOf(SetupStep.DESTINATION, SetupStep.APPS, SetupStep.CLAUDE, SetupStep.PROTECT)

    /** Next works once the step's requirement is met. A destination and notification access are required; the rest is optional. */
    fun canContinue(step: SetupStep, facts: SetupFacts): Boolean = when (step) {
        SetupStep.DESTINATION -> facts.destinationConfigured
        SetupStep.PERMISSIONS -> facts.listenerGranted
        else -> true
    }

    /** Skip moves on without the requirement. Only the optional steps and the destination (for now) can be skipped. */
    fun canSkip(step: SetupStep): Boolean = step in skippable

    /** The step after [step]. The last step stays where it is. */
    fun next(step: SetupStep): SetupStep = SetupStep.entries.getOrElse(step.ordinal + 1) { step }

    /** The step before [step], or null on the welcome screen, where Back leaves the wizard. */
    fun previous(step: SetupStep): SetupStep? = SetupStep.entries.getOrNull(step.ordinal - 1)

    /** Position of [step] among the numbered steps, 1 to [NUMBERED_STEPS]. The welcome screen is position 0. */
    fun position(step: SetupStep): Int = step.ordinal
}
