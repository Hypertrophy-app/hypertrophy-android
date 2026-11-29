package app.hypertrophy.core.data.squad

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class SquadPresenceStatus(val wire: String) {
    WORKING_OUT("WORKING_OUT"),
    RESTING("RESTING"),
    IDLE("IDLE"),
    OFFLINE("OFFLINE"),
}

data class SquadSessionContext(
    val squadId: String? = null,
    val stealthMode: Boolean = false,
    val userId: String? = null,
)

data class ActiveWorkoutPlan(
    val title: String,
    val exercisesJson: String,
)

/** Outbound coach events consumed by the squad socket owner. */
sealed interface SquadRealtimeCommand {
    data class Presence(
        val status: SquadPresenceStatus,
        val detail: String = "",
    ) : SquadRealtimeCommand

    data class LiveSet(
        val exerciseId: String,
        val setIndex: Int,
        val reps: Int,
        val weightKg: Double,
        val isPr: Boolean,
    ) : SquadRealtimeCommand

    data class Privacy(val stealthMode: Boolean) : SquadRealtimeCommand
}

/**
 * Cross-feature bridge. Coach publishes compact lifecycle events; the squad
 * feature owns the socket and turns them into wire frames. The bus also carries
 * the selected squad and the active plan used for invitations.
 */
object SquadRealtimeBus {
    private val _context = MutableStateFlow(SquadSessionContext())
    val context: StateFlow<SquadSessionContext> = _context.asStateFlow()

    private val _commands = MutableSharedFlow<SquadRealtimeCommand>(
        extraBufferCapacity = 64,
    )
    val commands: SharedFlow<SquadRealtimeCommand> = _commands.asSharedFlow()

    private val _activeWorkout = MutableStateFlow<ActiveWorkoutPlan?>(null)
    val activeWorkout: StateFlow<ActiveWorkoutPlan?> = _activeWorkout.asStateFlow()

    fun setContext(squadId: String?, userId: String?, stealthMode: Boolean) {
        _context.value = SquadSessionContext(
            squadId = squadId,
            stealthMode = stealthMode,
            userId = userId,
        )
    }

    fun setStealthMode(stealthMode: Boolean) {
        _context.value = _context.value.copy(stealthMode = stealthMode)
    }

    fun clearContext() {
        _context.value = SquadSessionContext()
    }

    fun publish(command: SquadRealtimeCommand) {
        _commands.tryEmit(command)
    }

    fun setActiveWorkout(plan: ActiveWorkoutPlan?) {
        _activeWorkout.value = plan
    }

    fun clearActiveWorkout() {
        _activeWorkout.value = null
    }
}
