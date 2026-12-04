package com.example.moneymatterconnector.destination.notion

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotionRateLimitTest {

    @Test
    fun theRetryWaitIsRetryAfterInWholeSecondsCappedAndDefaultsToOneSecond() {
        assertEquals(1_000L, NotionApi.retryWaitMs(null))
        assertEquals(1_000L, NotionApi.retryWaitMs("soon"))
        assertEquals(2_000L, NotionApi.retryWaitMs(" 2 "))
        assertEquals(0L, NotionApi.retryWaitMs("0"))
        assertEquals(30_000L, NotionApi.retryWaitMs("999"))
    }

    @Test
    fun theSharedPacerKeepsRequestsApart() = runBlocking {
        val pacer = RequestPacer(100)

        val started = System.currentTimeMillis()
        repeat(3) { pacer.await() }
        val elapsed = System.currentTimeMillis() - started

        // Three requests 100 ms apart take at least 200 ms: the first is free, the next two wait.
        assertTrue("elapsed $elapsed ms", elapsed >= 190)
    }
}
