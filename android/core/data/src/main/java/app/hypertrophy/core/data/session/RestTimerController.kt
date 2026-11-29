package app.hypertrophy.core.data.session

import android.os.SystemClock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class RestTimerState(
    val isActive: Boolean = false,
    val remainingSeconds: Int = 0,
    val totalSeconds: Int = 0,
    val progress: Float = 0f,
)

sealed class RestTimerEvent {
    object Completed : RestTimerEvent()
    object Skipped : RestTimerEvent()
}

object RestTimerMath {
    fun remainingSeconds(remainingMs: Long): Int =
        ((remainingMs.coerceAtLeast(0L) + 999L) / 1_000L).toInt()

    fun progress(remainingMs: Long, totalMs: Long): Float {
        if (totalMs <= 0L) return 0f
        return (1f - remainingMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
    }
}

/**
 * Process-scoped rest timer. The coach writes to it, and the app scaffold
 * renders it, so leaving the workout screen never resets or pauses the clock.
 */
@Singleton
class RestTimerController @Inject constructor() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(RestTimerState())
    val state: StateFlow<RestTimerState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<RestTimerEvent>(
        extraBufferCapacity = 2,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<RestTimerEvent> = _events.asSharedFlow()

    private var job: Job? = null
    private var endsAtMs = 0L
    private var totalMs = 0L

    fun start(seconds: Int) {
        val durationSeconds = seconds.coerceIn(MIN_SECONDS, MAX_SECONDS)
        cancelInternal()
        totalMs = durationSeconds * 1_000L
        endsAtMs = SystemClock.elapsedRealtime() + totalMs
        _state.value = RestTimerState(
            isActive = true,
            remainingSeconds = durationSeconds,
            totalSeconds = durationSeconds,
            progress = 0f,
        )
        job = scope.launch {
            while (isActive) {
                val remainingMs = (endsAtMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                _state.value = RestTimerState(
                    isActive = true,
                    remainingSeconds = RestTimerMath.remainingSeconds(remainingMs),
                    totalSeconds = (totalMs / 1_000L).toInt(),
                    progress = RestTimerMath.progress(remainingMs, totalMs),
                )
                if (remainingMs <= 0L) break
                delay(TICK_MS)
            }
            job = null
            _state.value = _state.value.copy(
                isActive = false,
                remainingSeconds = 0,
                progress = 1f,
            )
            _events.emit(RestTimerEvent.Completed)
        }
    }

    fun addTime(seconds: Int) {
        if (!_state.value.isActive || seconds <= 0) return
        val addedMs = seconds * 1_000L
        endsAtMs += addedMs
        totalMs += addedMs
        val remainingMs = (endsAtMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        _state.value = _state.value.copy(
            remainingSeconds = RestTimerMath.remainingSeconds(remainingMs),
            totalSeconds = (totalMs / 1_000L).toInt(),
            progress = RestTimerMath.progress(remainingMs, totalMs),
        )
    }

    /** Skips the countdown but still tells the active workout to advance. */
    fun skip() {
        if (!_state.value.isActive) return
        cancelInternal()
        _events.tryEmit(RestTimerEvent.Skipped)
    }

    /** Clears the timer without producing a completion event. */
    fun clear() {
        cancelInternal()
    }

    private fun cancelInternal() {
        job?.cancel()
        job = null
        endsAtMs = 0L
        totalMs = 0L
        _state.value = RestTimerState()
    }

    private companion object {
        const val MIN_SECONDS = 15
        const val MAX_SECONDS = 600
        const val TICK_MS = 100L
    }
}
