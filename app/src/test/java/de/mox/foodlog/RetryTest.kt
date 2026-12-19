package de.mox.foodlog

import de.mox.foodlog.data.llm.LlmException
import de.mox.foodlog.data.llm.withRetry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RetryTest {
    private val fast = listOf(0L, 0L)

    @Test fun succeedsAfterTransientFailures() = runBlocking {
        var calls = 0
        val seen = mutableListOf<Int>()
        val result = withRetry(fast, { a, _ -> seen += a }) {
            if (++calls < 3) throw LlmException.Network("down") else "ok"
        }
        assertEquals("ok", result); assertEquals(listOf(1, 2, 3), seen)
    }

    @Test fun givesUpAfterAllAttempts() {
        var calls = 0
        assertThrows(LlmException.Network::class.java) {
            runBlocking { withRetry<Unit>(fast) { calls++; throw LlmException.Network("down") } }
        }
        assertEquals(3, calls)
    }

    @Test fun doesNotRetryAuthOrCreditErrors() {
        var calls = 0
        assertThrows(LlmException.Unauthorized::class.java) {
            runBlocking { withRetry<Unit>(fast) { calls++; throw LlmException.Unauthorized("no") } }
        }
        assertEquals(1, calls)
    }

    @Test fun retriesServerErrorsButNotClientErrors() {
        var calls = 0
        assertThrows(LlmException.Server::class.java) {
            runBlocking { withRetry<Unit>(fast) { calls++; throw LlmException.Server(400, "bad") } }
        }
        assertEquals(1, calls)
        calls = 0
        assertThrows(LlmException.Server::class.java) {
            runBlocking { withRetry<Unit>(fast) { calls++; throw LlmException.Server(503, "busy") } }
        }
        assertEquals(3, calls)
    }

    @Test fun repeatsAnUnusableReplyOnlyOnce() {
        var calls = 0
        assertThrows(LlmException.BadResponse::class.java) {
            runBlocking { withRetry<Unit>(fast) { calls++; throw LlmException.BadResponse("empty") } }
        }
        assertEquals(2, calls)
    }

    @Test fun reportsEachWaitBeforeRetrying() = runBlocking {
        val waits = mutableListOf<Pair<Long, Int>>()
        var calls = 0
        withRetry(listOf(5L, 7L), beforeRetry = { _, d, next, _ -> waits += d to next }) {
            if (++calls < 3) throw LlmException.Network("down") else "ok"
        }
        assertEquals(listOf(5L to 2, 7L to 3), waits)
    }
}
