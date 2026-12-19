package de.mox.foodlog.data.llm

import kotlinx.coroutines.delay

/** Failures that are worth another attempt: flaky connection, rate limit, server hiccup, cut-off reply. */
fun LlmException.isTransient(): Boolean = when (this) {
    is LlmException.Network, is LlmException.RateLimited, is LlmException.BadResponse -> true
    is LlmException.Server -> code >= 500 || code == 408
    else -> false
}

/** A reply the model sent but we cannot use is only repeated once: another try costs money and rarely changes the outcome. */
internal fun LlmException.retryable(attempt: Int): Boolean = isTransient() && !(this is LlmException.BadResponse && attempt >= 2)

/**
 * Runs [block] up to [delaysMs].size + 1 times. Before each retry [beforeRetry] is called with the failure, the planned
 * pause and the number of the next attempt; its default simply waits.
 * [onAttempt] is called with the 1-based attempt number before each try.
 */
suspend fun <T> withRetry(
    delaysMs: List<Long> = DEFAULT_DELAYS_MS,
    onAttempt: (attempt: Int, total: Int) -> Unit = { _, _ -> },
    beforeRetry: suspend (error: LlmException, delayMs: Long, nextAttempt: Int, total: Int) -> Unit = { _, d, _, _ -> delay(d) },
    block: suspend () -> T,
): T {
    val total = delaysMs.size + 1
    var attempt = 1
    while (true) {
        onAttempt(attempt, total)
        try {
            return block()
        } catch (e: LlmException) {
            if (!e.retryable(attempt) || attempt >= total) throw e
            beforeRetry(e, delaysMs[attempt - 1], attempt + 1, total)
            attempt++
        }
    }
}

/** Pauses between attempts: a bad connection (train, basement) needs time to recover, so the gaps grow. */
val DEFAULT_DELAYS_MS = listOf(15_000L, 45_000L, 120_000L)
