package com.example.moneymatterconnector.ui.setup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupFlowTest {

    private val nothingDone = SetupFacts(destinationConfigured = false, listenerGranted = false)

    @Test
    fun `next needs a configured destination on the destination step`() {
        assertFalse(SetupFlow.canContinue(SetupStep.DESTINATION, nothingDone))
        assertTrue(SetupFlow.canContinue(SetupStep.DESTINATION, nothingDone.copy(destinationConfigured = true)))
    }

    @Test
    fun `next needs notification access on the permissions step`() {
        assertFalse(SetupFlow.canContinue(SetupStep.PERMISSIONS, nothingDone))
        assertTrue(SetupFlow.canContinue(SetupStep.PERMISSIONS, nothingDone.copy(listenerGranted = true)))
    }

    @Test
    fun `the other steps can always continue`() {
        listOf(SetupStep.WELCOME, SetupStep.APPS, SetupStep.CLAUDE, SetupStep.PROTECT, SetupStep.DONE).forEach { step ->
            assertTrue("$step", SetupFlow.canContinue(step, nothingDone))
        }
    }

    @Test
    fun `skip is offered only on the destination and the optional steps`() {
        assertEquals(
            setOf(SetupStep.DESTINATION, SetupStep.APPS, SetupStep.CLAUDE, SetupStep.PROTECT),
            SetupStep.entries.filter { SetupFlow.canSkip(it) }.toSet(),
        )
    }

    @Test
    fun `notification access is never skipped`() {
        assertFalse(SetupFlow.canSkip(SetupStep.PERMISSIONS))
        assertFalse(SetupFlow.canSkip(SetupStep.WELCOME))
        assertFalse(SetupFlow.canSkip(SetupStep.DONE))
    }

    @Test
    fun `next walks the steps in order and stops at the last one`() {
        val walked = generateSequence(SetupStep.WELCOME) { step -> SetupFlow.next(step).takeIf { it != step } }.toList()
        assertEquals(SetupStep.entries, walked)
    }

    @Test
    fun `previous goes back a step and is null on the welcome screen`() {
        assertNull(SetupFlow.previous(SetupStep.WELCOME))
        assertEquals(SetupStep.WELCOME, SetupFlow.previous(SetupStep.DESTINATION))
        assertEquals(SetupStep.PERMISSIONS, SetupFlow.previous(SetupStep.APPS))
        assertEquals(SetupStep.PROTECT, SetupFlow.previous(SetupStep.DONE))
    }

    @Test
    fun `the numbered steps run from destination to done`() {
        assertEquals(1, SetupFlow.position(SetupStep.DESTINATION))
        assertEquals(SetupFlow.NUMBERED_STEPS, SetupFlow.position(SetupStep.DONE))
        assertEquals(0, SetupFlow.position(SetupStep.WELCOME))
    }
}
