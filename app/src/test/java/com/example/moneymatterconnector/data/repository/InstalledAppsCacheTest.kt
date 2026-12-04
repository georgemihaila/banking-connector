package com.example.moneymatterconnector.data.repository

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstalledAppsCacheTest {

    @Test
    fun peekIsNullUntilAGetFinishes() = runTest {
        val cache = InstalledAppsCache { listOf("Bank") }

        assertNull(cache.peek())
        cache.get()
        assertEquals(listOf("Bank"), cache.peek())
    }

    @Test
    fun loaderRunsOnceAndLaterCallsReuseTheResult() = runTest {
        var loads = 0
        val cache = InstalledAppsCache {
            loads++
            listOf("Bank", "Shop")
        }

        assertEquals(listOf("Bank", "Shop"), cache.get())
        assertEquals(listOf("Bank", "Shop"), cache.get())
        assertEquals(1, loads)
    }

    @Test
    fun concurrentCallersShareOneLoad() = runTest {
        var loads = 0
        val cache = InstalledAppsCache {
            loads++
            delay(10)
            listOf("Bank")
        }

        val first = async { cache.get() }
        val second = async { cache.get() }

        assertEquals(listOf("Bank"), first.await())
        assertEquals(listOf("Bank"), second.await())
        assertEquals(1, loads)
    }

    @Test
    fun failedLoadIsRetriedNextTime() = runTest {
        var attempts = 0
        val cache = InstalledAppsCache {
            attempts++
            if (attempts == 1) error("package manager busy")
            listOf("Bank")
        }

        runCatching { cache.get() }
        assertNull(cache.peek())
        assertEquals(listOf("Bank"), cache.get())
        assertEquals(2, attempts)
    }
}
