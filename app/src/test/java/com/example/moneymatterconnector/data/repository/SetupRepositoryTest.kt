package com.example.moneymatterconnector.data.repository

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupRepositoryTest {

    private class FakeStore(override var setupCompleted: Boolean? = null, override var claudeKey: String = "") : SetupStore

    private class FakeProbe(private val hasData: Boolean) : SetupProbe {
        var calls = 0
        override suspend fun hasSetUpData(): Boolean {
            calls++
            return hasData
        }
    }

    @Test
    fun `an install with data from an earlier version counts as set up, and the answer is kept`() = runBlocking {
        val store = FakeStore()
        val probe = FakeProbe(hasData = true)
        val repo = SetupRepository(store, probe)

        assertTrue(repo.isCompleted())
        assertEquals(true, store.setupCompleted)
        assertEquals(1, probe.calls)
    }

    @Test
    fun `a fresh install is not set up, and the wizard is still due`() = runBlocking {
        val store = FakeStore()
        val repo = SetupRepository(store, FakeProbe(hasData = false))

        assertFalse(repo.isCompleted())
        assertEquals(false, store.setupCompleted)
    }

    @Test
    fun `the decision is made once, so an unfinished wizard is not taken for old data later`() = runBlocking {
        val store = FakeStore()
        val probe = FakeProbe(hasData = false)
        val repo = SetupRepository(store, probe)
        assertFalse(repo.isCompleted())

        // The user now configures a destination inside the wizard; the next launch must still show the wizard.
        val later = FakeProbe(hasData = true)
        assertFalse(SetupRepository(store, later).isCompleted())
        assertEquals(0, later.calls)
        assertEquals(1, probe.calls)
    }

    @Test
    fun `a saved answer is used as it is`() = runBlocking {
        val probe = FakeProbe(hasData = false)
        assertTrue(SetupRepository(FakeStore(setupCompleted = true), probe).isCompleted())
        assertEquals(0, probe.calls)
    }

    @Test
    fun `finishing the wizard marks it completed`() {
        val store = FakeStore(setupCompleted = false)
        SetupRepository(store, FakeProbe(hasData = false)).markCompleted()
        assertEquals(true, store.setupCompleted)
    }

    @Test
    fun `the Claude key is trimmed, and blank clears it`() {
        val store = FakeStore()
        val repo = SetupRepository(store, FakeProbe(hasData = false))

        repo.saveClaudeKey("  sk-test  ")
        assertEquals("sk-test", store.claudeKey)
        assertTrue(repo.claudeKeySet)

        repo.saveClaudeKey("   ")
        assertEquals("", store.claudeKey)
        assertFalse(repo.claudeKeySet)
    }

    @Test
    fun `an undecided store reads as undecided`() {
        assertNull(FakeStore().setupCompleted)
    }
}
