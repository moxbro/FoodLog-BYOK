package de.mox.foodlog.data.llm

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class RunStep { PREPARING, UPLOADING, WAITING, RECEIVING, PARSING, RETRY_WAIT, NO_NETWORK }

enum class RetryReason { NETWORK, SERVER, RATE_LIMIT, BAD_REPLY }

sealed interface RunnerState {
    data object Idle : RunnerState

    data class Running(
        val owner: Long,
        val correction: Boolean,
        val hasPhotos: Boolean,
        val step: RunStep,
        /** Progress inside the step (upload only). */
        val fraction: Float,
        val attempt: Int,
        val attempts: Int,
        /** When the whole analysis started and when the current step started, for elapsed-time displays. */
        val startedAt: Long,
        val stepSince: Long,
        /** Seconds until the next attempt while [step] is RETRY_WAIT. */
        val waitSec: Int = 0,
        val reason: RetryReason? = null,
    ) : RunnerState

    data class Done(val owner: Long, val correction: Boolean, val result: MealAnalysis) : RunnerState

    data class Failed(val owner: Long, val correction: Boolean, val error: LlmException) : RunnerState
}

/** Callbacks the runner hands to the actual request so it can report what it is doing. */
class RunnerHooks(
    val onProgress: (AnalysisProgress) -> Unit,
    val onAttempt: (attempt: Int, total: Int) -> Unit,
    val beforeRetry: suspend (error: LlmException, delayMs: Long, nextAttempt: Int, total: Int) -> Unit,
)

/**
 * Runs one meal analysis at a time in the app scope, so it keeps going when the screen closes, another app is opened
 * or the user leaves the Add screen. Screens only watch [state]. [onActive] is told when a run starts and ends (used to
 * keep the process alive with a foreground service and to notify when the result is ready).
 */
class AnalysisRunner(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onActive: (running: Boolean, finished: RunnerState?) -> Unit,
) {
    private val _state = MutableStateFlow<RunnerState>(RunnerState.Idle)
    val state: StateFlow<RunnerState> = _state.asStateFlow()
    private var job: Job? = null

    val isRunning: Boolean get() = _state.value is RunnerState.Running

    fun start(owner: Long, correction: Boolean, hasPhotos: Boolean, run: suspend (RunnerHooks) -> MealAnalysis) {
        if (isRunning) return
        val now = System.currentTimeMillis()
        _state.value = RunnerState.Running(owner, correction, hasPhotos, RunStep.PREPARING, 0f, 1, 0, now, now)
        onActive(true, null)
        job = scope.launch {
            val hooks = RunnerHooks(
                onProgress = { p ->
                    update {
                        val step = when (p.step) {
                            AnalysisStep.PREPARING -> RunStep.PREPARING
                            AnalysisStep.UPLOADING -> RunStep.UPLOADING
                            AnalysisStep.WAITING -> RunStep.WAITING
                            AnalysisStep.RECEIVING -> RunStep.RECEIVING
                            AnalysisStep.PARSING -> RunStep.PARSING
                        }
                        it.copy(step = step, fraction = p.fraction, stepSince = if (step != it.step) System.currentTimeMillis() else it.stepSince, waitSec = 0)
                    }
                },
                onAttempt = { attempt, total -> update { it.copy(attempt = attempt, attempts = total) } },
                beforeRetry = { error, delayMs, _, _ -> waitBeforeRetry(error, delayMs) },
            )
            val outcome: RunnerState = try {
                RunnerState.Done(owner, correction, run(hooks))
            } catch (e: CancellationException) {
                throw e
            } catch (e: LlmException) {
                RunnerState.Failed(owner, correction, e)
            } catch (e: Exception) {
                RunnerState.Failed(owner, correction, LlmException.BadResponse(e.message ?: "Unexpected error"))
            }
            _state.value = outcome
            onActive(false, outcome)
        }
    }

    /** Stops the running analysis (user pressed cancel). */
    fun cancel() {
        job?.cancel()
        job = null
        if (_state.value is RunnerState.Running) {
            _state.value = RunnerState.Idle
            onActive(false, null)
        }
    }

    /** A screen has taken over the result or error. */
    fun consume() {
        if (_state.value !is RunnerState.Running) _state.value = RunnerState.Idle
    }

    private inline fun update(transform: (RunnerState.Running) -> RunnerState.Running) {
        val s = _state.value
        if (s is RunnerState.Running) _state.value = transform(s)
    }

    /** Counts the pause down in the state, then also waits until the phone has a working connection again. */
    private suspend fun waitBeforeRetry(error: LlmException, delayMs: Long) {
        val reason = when (error) {
            is LlmException.RateLimited -> RetryReason.RATE_LIMIT
            is LlmException.Server -> RetryReason.SERVER
            is LlmException.BadResponse -> RetryReason.BAD_REPLY
            else -> RetryReason.NETWORK
        }
        var left = delayMs
        while (left > 0) {
            update { it.copy(step = RunStep.RETRY_WAIT, waitSec = ((left + 999) / 1000).toInt(), reason = reason, fraction = 0f, stepSince = System.currentTimeMillis()) }
            val slice = minOf(1_000L, left)
            delay(slice)
            left -= slice
        }
        var offlineFor = 0L
        while (!isOnline()) {
            update { it.copy(step = RunStep.NO_NETWORK, reason = reason, fraction = 0f) }
            if (offlineFor >= MAX_OFFLINE_WAIT_MS) throw error
            delay(2_000)
            offlineFor += 2_000
        }
    }

    private fun isOnline(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private companion object {
        const val MAX_OFFLINE_WAIT_MS = 30 * 60 * 1000L
    }
}
