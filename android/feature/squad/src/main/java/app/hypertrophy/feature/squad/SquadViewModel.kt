package app.hypertrophy.feature.squad

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.hypertrophy.core.data.local.HostSessionEntity
import app.hypertrophy.core.data.local.ScheduledWorkoutEntity
import app.hypertrophy.core.data.local.SocialDao
import app.hypertrophy.core.data.local.SquadActivityEntity
import app.hypertrophy.core.data.local.SquadDao
import app.hypertrophy.core.data.local.SquadMessageEntity
import app.hypertrophy.core.data.local.SquadPresenceEntity
import app.hypertrophy.core.data.local.TrainingDao
import app.hypertrophy.core.data.local.UserDao
import app.hypertrophy.core.data.local.UserEntity
import app.hypertrophy.core.data.local.WorkoutInvitationEntity
import app.hypertrophy.core.data.network.AuthSessionStore
import app.hypertrophy.core.data.network.TokenProvider
import app.hypertrophy.core.data.network.createAuthenticatedHttpClient
import app.hypertrophy.core.data.plan.PlannedExercise
import app.hypertrophy.core.data.plan.WorkoutPlanCodec
import app.hypertrophy.core.data.remote.HypertrophyApi
import app.hypertrophy.core.data.squad.SquadLiveBus
import app.hypertrophy.core.data.squad.SquadPresenceStatus
import app.hypertrophy.core.data.squad.SquadRealtimeBus
import app.hypertrophy.core.data.squad.SquadRealtimeCommand
import app.hypertrophy.core.data.squad.TeammateSetProgress
import app.hypertrophy.core.data.sync.PlannerOutboxBuilder
import app.hypertrophy.core.data.sync.SocialOutboxBuilder
import app.hypertrophy.core.data.sync.SocialRepository
import app.hypertrophy.core.data.sync.SyncScheduler
import app.hypertrophy.core.data.reminder.ReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class SquadDto(
    val id: String,
    val name: String,
    val inviteCode: String = "",
    val ownerId: String = "",
    val createdAt: Long = 0L,
    val role: String? = null,
)

@Serializable
data class CreateSquadRequest(val name: String)

@Serializable
data class JoinSquadRequest(val inviteCode: String)

@Serializable
data class JoinSquadResponse(val squadId: String, val name: String, val joinedAt: Long)

@Serializable
data class SquadListResponse(val squads: List<SquadDto>)

data class SquadUiState(
    val squads: List<SquadDto> = emptyList(),
    val selectedSquadId: String? = null,
    val currentUserId: String = "",
    val messages: List<SquadChatMessage> = emptyList(),
    val presence: Map<String, SquadMemberStatus> = emptyMap(),
    val members: List<SquadMemberUi> = emptyList(),
    val hostSession: HostSessionUi? = null,
    val stealthMode: Boolean = false,
    val activities: List<SquadActivityUi> = emptyList(),
    val unreadCount: Int = 0,
    val invitations: List<SquadInvitationUi> = emptyList(),
    val isCreatingSquad: Boolean = false,
    val isJoiningSquad: Boolean = false,
    val signInRequired: Boolean = false,
    val respondingInvitationIds: Set<String> = emptySet(),
    val error: String? = null,
    val notice: String? = null,
)

sealed interface SquadNavigationEvent {
    data class OpenWorkout(val workoutId: String) : SquadNavigationEvent

    data class OpenHostSession(val squadId: String) : SquadNavigationEvent
}

@HiltViewModel
class SquadViewModel @Inject constructor(
    private val tokenProvider: TokenProvider,
    private val squadDao: SquadDao,
    private val socialDao: SocialDao,
    private val userDao: UserDao,
    private val trainingDao: TrainingDao,
    private val socialRepository: SocialRepository,
    private val syncScheduler: SyncScheduler,
    private val notifier: SquadNotifier,
    private val reminderScheduler: ReminderScheduler,
) : ViewModel() {
    private val userId: String = AuthSessionStore.requireUserId
    private val client = createAuthenticatedHttpClient(tokenProvider) {
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true })
        }
    }
    private val hostQueueJson = Json { ignoreUnknownKeys = true }

    private val _state = MutableStateFlow(SquadUiState(currentUserId = userId))
    val state: StateFlow<SquadUiState> = _state.asStateFlow()

    private val _navigationEvents = MutableSharedFlow<SquadNavigationEvent>(
        extraBufferCapacity = 4,
    )
    val navigationEvents: SharedFlow<SquadNavigationEvent> = _navigationEvents.asSharedFlow()

    private val baseUrl = "${HypertrophyApi.BASE_URL}/api"

    private var socket: SquadWebSocketClient? = null
    private var socketJob: Job? = null
    private var selectedSquadJob: Job? = null

    private val seenActivityIds = mutableSetOf<String>()
    private var activityBaselineInitialized = false

    init {
        viewModelScope.launch {
            ensureLocalUser()
            userDao.observeUser(userId).collect { user ->
                val stealth = user?.privacyStealthMode ?: false
                _state.update { it.copy(stealthMode = stealth) }
                SquadRealtimeBus.setStealthMode(stealth)
            }
        }
        viewModelScope.launch {
            SquadRealtimeBus.commands.collect(::handleRealtimeCommand)
        }
        viewModelScope.launch {
            squadDao.observeSquadsForUser(userId).collect { cached ->
                val squads = cached.map { it.squad.toDto(it.role) }
                _state.update { current ->
                    current.copy(
                        squads = squads,
                        selectedSquadId = current.selectedSquadId
                            ?.takeIf { selected -> squads.any { it.id == selected } },
                    )
                }
            }
        }
        loadSquads()
    }

    /**
     * Refreshes the network snapshot. The UI never reads this response: the
     * repository writes every payload to Room and the flows above emit it.
     */
    fun loadSquads() {
        viewModelScope.launch {
            // Squad data lives in D1 and is scoped to the Clerk account. Skip
            // the round trip while signed out so the UI does not decode a 401
            // error body as a squad list.
            if (tokenProvider.currentToken().isNullOrBlank()) return@launch
            val response = runCatching {
                val http = client.get("$baseUrl/squads")
                if (http.status.isSuccess()) http.body<SquadListResponse>() else null
            }.getOrNull() ?: return@launch

            val now = System.currentTimeMillis()
            runCatching {
                squadDao.refreshSquadsForUser(
                    userId = userId,
                    squads = response.squads.map { it.toEntity() },
                    members = response.squads.map { it.toMembership(userId, now) },
                    completeRoster = false,
                )
            }
            _state.update { it.copy(error = null, signInRequired = false) }
        }
    }

    /** Clears the sign-in prompt after the app layer reports an active session. */
    fun clearSignInRequirement() {
        _state.update { it.copy(error = null, signInRequired = false) }
    }

    fun createSquad(name: String) {
        if (_state.value.isCreatingSquad) return
        if (name.isBlank()) {
            _state.update { it.copy(error = "Squad name required") }
            return
        }
        _state.update { it.copy(isCreatingSquad = true, error = null) }
        viewModelScope.launch {
            try {
                if (tokenProvider.currentToken().isNullOrBlank()) {
                    _state.update {
                        it.copy(error = SIGN_IN_MESSAGE, signInRequired = true)
                    }
                    return@launch
                }
                val response = runCatching {
                    client.post("$baseUrl/squads") {
                        contentType(ContentType.Application.Json)
                        setBody(CreateSquadRequest(name.trim()))
                    }
                }.getOrElse {
                    _state.update { state ->
                        state.copy(error = "Could not reach the squad service. Check your connection.")
                    }
                    return@launch
                }
                if (!response.status.isSuccess()) {
                    _state.update { state ->
                        state.copy(
                            error = response.squadError(
                                fallback = "Could not create squad. Try again.",
                                badRequest = "Squad name must be 2 to 60 characters.",
                            ),
                            signInRequired = response.status == HttpStatusCode.Unauthorized,
                        )
                    }
                    return@launch
                }
                val squad = runCatching { response.body<SquadDto>() }.getOrElse {
                    _state.update { state ->
                        state.copy(error = "The squad service returned an unexpected response.")
                    }
                    return@launch
                }
                cacheSquad(squad.copy(role = "owner"))
                _state.update { it.copy(error = null, signInRequired = false) }
                loadSquads()
            } finally {
                _state.update { it.copy(isCreatingSquad = false) }
            }
        }
    }

    fun joinByCode(code: String) {
        if (_state.value.isJoiningSquad) return
        val normalized = InviteCode.normalize(code)
        if (!InviteCode.isValid(normalized)) {
            _state.update { it.copy(error = "Invalid invite code") }
            return
        }
        _state.update { it.copy(isJoiningSquad = true, error = null) }
        viewModelScope.launch {
            try {
                if (tokenProvider.currentToken().isNullOrBlank()) {
                    _state.update {
                        it.copy(error = SIGN_IN_MESSAGE, signInRequired = true)
                    }
                    return@launch
                }
                val response = runCatching {
                    client.post("$baseUrl/squads/join") {
                        contentType(ContentType.Application.Json)
                        setBody(JoinSquadRequest(normalized))
                    }
                }.getOrElse {
                    _state.update { state ->
                        state.copy(error = "Could not reach the squad service. Check your connection.")
                    }
                    return@launch
                }
                if (!response.status.isSuccess()) {
                    _state.update { state ->
                        state.copy(
                            error = response.squadError(
                                fallback = "Could not join squad. Try again.",
                                badRequest = "That invite code was not accepted.",
                            ),
                            signInRequired = response.status == HttpStatusCode.Unauthorized,
                        )
                    }
                    return@launch
                }
                val join = runCatching { response.body<JoinSquadResponse>() }.getOrElse {
                    _state.update { state ->
                        state.copy(error = "The squad service returned an unexpected response.")
                    }
                    return@launch
                }
                val squad = SquadDto(
                    id = join.squadId,
                    name = join.name,
                    inviteCode = normalized,
                    createdAt = join.joinedAt,
                    role = "athlete",
                )
                cacheSquad(squad)
                _state.update { it.copy(error = null, signInRequired = false) }
                selectSquad(join.squadId)
                loadSquads()
            } finally {
                _state.update { it.copy(isJoiningSquad = false) }
            }
        }
    }

    private fun HttpResponse.squadError(fallback: String, badRequest: String): String = when {
        status == HttpStatusCode.Unauthorized -> SIGN_IN_MESSAGE
        status == HttpStatusCode.BadRequest -> badRequest
        status.value >= 500 -> "Squad service is unavailable. Try again."
        else -> fallback
    }

    fun selectSquad(squadId: String) {
        if (squadId.isBlank()) return
        if (_state.value.selectedSquadId == squadId && socket != null) {
            refreshSocial()
            return
        }

        socketJob?.cancel()
        socket?.disconnect()
        socket = null
        selectedSquadJob?.cancel()
        activityBaselineInitialized = false
        seenActivityIds.clear()

        _state.update {
            it.copy(
                selectedSquadId = squadId,
                messages = emptyList(),
                presence = emptyMap(),
                members = emptyList(),
                hostSession = null,
                activities = emptyList(),
                unreadCount = 0,
                invitations = emptyList(),
                error = null,
                notice = null,
            )
        }
        val localStealth = _state.value.stealthMode
        viewModelScope.launch {
            val stealth = userDao.findUser(userId)?.privacyStealthMode ?: localStealth
            SquadRealtimeBus.setContext(squadId, userId, stealth)
        }

        selectedSquadJob = observeSquad(squadId)

        val wsBase = HypertrophyApi.BASE_URL
            .replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://")
        val newSocket = SquadWebSocketClient(wsBase, tokenProvider)
        socket = newSocket
        socketJob = viewModelScope.launch {
            newSocket.incoming.collect { text ->
                // Drop buffered frames from a squad that is no longer selected.
                applyEvent(SquadWireParser.parse(text), squadId)
            }
        }
        newSocket.connect(squadId)
        refreshSocial()
    }

    fun refreshSocial() {
        val squadId = _state.value.selectedSquadId ?: return
        viewModelScope.launch {
            socialRepository.refresh(squadId, userId).onFailure {
                _state.update { state ->
                    state.copy(notice = "Offline. Showing cached squad data.")
                }
            }
        }
    }

    fun sendChat(body: String) {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return
        if (_state.value.selectedSquadId == null) {
            _state.update { it.copy(error = "Connect to a squad first") }
            return
        }
        val activeSocket = socket
        if (activeSocket == null) {
            _state.update { it.copy(error = "Squad connection is not ready") }
            return
        }
        activeSocket.chat(trimmed)
    }

    /**
     * Opens a group-session lobby. The active coach plan supplies the queue
     * when available; otherwise the free full-body preset is used.
     */
    fun createHostSession(restSeconds: Int) {
        val squadId = _state.value.selectedSquadId ?: return
        val rest = restSeconds.coerceIn(MIN_REST_SECONDS, MAX_REST_SECONDS)
        commitHostPreset(squadId, hostQueue(rest), rest)
    }

    fun moveHostExercise(fromIndex: Int, toIndex: Int) {
        val squadId = _state.value.selectedSquadId ?: return
        val session = editableHostSession() ?: return
        if (fromIndex !in session.queue.indices || toIndex !in session.queue.indices) return
        if (fromIndex == toIndex) return
        val queue = session.queue.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
        commitHostPreset(squadId, queue, session.restSeconds)
    }

    fun setHostExerciseRest(index: Int, restSeconds: Int) {
        val squadId = _state.value.selectedSquadId ?: return
        val session = editableHostSession() ?: return
        if (index !in session.queue.indices) return
        val rest = restSeconds.coerceIn(MIN_REST_SECONDS, MAX_REST_SECONDS)
        if (session.queue[index].restSeconds == rest) return
        val queue = session.queue.toMutableList()
        queue[index] = queue[index].copy(restSeconds = rest)
        commitHostPreset(squadId, queue, session.restSeconds)
    }

    private fun editableHostSession(): HostSessionUi? =
        _state.value.hostSession?.takeIf { it.isHost && !it.started }

    /**
     * Room is the source of truth for the preset. The same queue is resent as a
     * HOST_SESSION_CREATE frame so every connected teammate receives the edit.
     */
    private fun commitHostPreset(
        squadId: String,
        queue: List<HostExercise>,
        restSeconds: Int,
    ) {
        val createdAt = System.currentTimeMillis()
        viewModelScope.launch {
            socialDao.upsertHostSession(
                HostSessionEntity(
                    squadId = squadId,
                    hostUserId = userId,
                    queueJson = hostQueueJson.encodeToString(queue),
                    restSeconds = restSeconds,
                    startedAt = null,
                    createdAt = createdAt,
                ),
            )
            socket?.createHostSession(queue, restSeconds)
            _state.update { current ->
                current.copy(
                    hostSession = current.hostSession?.copy(
                        queue = queue,
                        restSeconds = restSeconds,
                        createdAtMillis = createdAt,
                        startedAtMillis = null,
                    ) ?: HostSessionUi(
                        hostUserId = userId,
                        queue = queue,
                        restSeconds = restSeconds,
                        createdAtMillis = createdAt,
                        isHost = true,
                    ),
                    error = null,
                )
            }
        }
    }

    fun startHostSession() {
        val session = _state.value.hostSession ?: return
        if (!session.isHost || session.started) return
        socket?.startHostSession()
    }

    fun setPresence(status: PresenceStatus) {
        if (_state.value.stealthMode && status in ACTIVE_PRESENCE) return
        socket?.presence(status)
    }

    fun toggleStealth() {
        setStealthMode(!_state.value.stealthMode)
    }

    fun setStealthMode(enabled: Boolean) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            ensureLocalUser()
            userDao.savePrivacyWithOutbox(
                userId = userId,
                enabled = enabled,
                outboxEntry = SocialOutboxBuilder.privacy(userId, enabled, now),
                updatedAt = now,
            )
            syncScheduler.syncNow()
            socket?.privacy(enabled)
            SquadRealtimeBus.setStealthMode(enabled)
            _state.update {
                it.copy(
                    stealthMode = enabled,
                    notice = if (enabled) "Stealth mode is on" else null,
                )
            }
        }
    }

    fun markFeedRead() {
        val squadId = _state.value.selectedSquadId ?: return
        viewModelScope.launch { socialDao.markAllActivitiesRead(squadId) }
    }

    fun inviteMember(toUserId: String, note: String) {
        val squadId = _state.value.selectedSquadId ?: return
        if (toUserId.isBlank() || toUserId == userId) {
            _state.update { it.copy(error = "Choose a teammate to invite") }
            return
        }
        if (_state.value.members.none { it.userId == toUserId }) {
            _state.update { it.copy(error = "That athlete is not in this squad") }
            return
        }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val active = SquadRealtimeBus.activeWorkout.value
            val exercises = WorkoutPlanCodec.decode(active?.exercisesJson)
                .ifEmpty { defaultInvitationPlan() }
            val invitation = WorkoutInvitationEntity(
                id = UUID.randomUUID().toString(),
                squadId = squadId,
                fromUserId = userId,
                toUserId = toUserId,
                title = active?.title?.takeIf { it.isNotBlank() } ?: "Squad workout",
                note = note.trim().takeIf { it.isNotEmpty() },
                exercisesJson = WorkoutPlanCodec.encode(exercises),
                status = "pending",
                createdAt = now,
                expiresAt = now + INVITATION_TTL_MILLIS,
            )
            socialDao.saveInvitationWithOutbox(
                invitation = invitation,
                outbox = SocialOutboxBuilder.invitation(userId, invitation),
            )
            syncScheduler.syncNow()
            _state.update { it.copy(notice = "Invitation queued for $toUserId") }
        }
    }

    fun respondInvitation(invitationId: String, accept: Boolean) {
        if (invitationId in _state.value.respondingInvitationIds) return
        _state.update {
            it.copy(respondingInvitationIds = it.respondingInvitationIds + invitationId)
        }
        viewModelScope.launch {
            try {
                val invitation = socialDao.findInvitation(invitationId) ?: return@launch
                if (invitation.toUserId != userId || invitation.status != "pending") {
                    return@launch
                }
                val now = System.currentTimeMillis()
                if (invitation.expiresAt <= now) {
                    _state.update { it.copy(error = "This invitation has expired") }
                    return@launch
                }

                var scheduledId: String? = null
                if (accept) {
                    val exercises = WorkoutPlanCodec.decode(invitation.exercisesJson)
                    if (exercises.isEmpty()) {
                        _state.update { it.copy(error = "This invitation has no workout plan") }
                        return@launch
                    }
                    val scheduled = ScheduledWorkoutEntity(
                        id = UUID.randomUUID().toString(),
                        userId = userId,
                        templateId = null,
                        title = invitation.title,
                        scheduledDay = LocalDate.now().toEpochDay(),
                        isRestDay = false,
                        isCompleted = false,
                        isKeyCompound = false,
                        exercisesJson = invitation.exercisesJson,
                        createdAt = now,
                    )
                    trainingDao.saveScheduledWithOutbox(
                        entry = scheduled,
                        outbox = PlannerOutboxBuilder.schedule(scheduled, operation = "create", createdAt = now),
                    )
                    scheduledId = scheduled.id
                    reminderScheduler.reconcileNow(userId)
                }

                val status = if (accept) "accepted" else "declined"
                socialDao.respondInvitationWithOutbox(
                    id = invitation.id,
                    status = status,
                    respondedAt = now,
                    outbox = SocialOutboxBuilder.invitationResponse(
                        userId = userId,
                        invitationId = invitation.id,
                        response = status,
                        respondedAt = now,
                    ),
                )
                syncScheduler.syncNow()
                _state.update {
                    it.copy(
                        notice = if (accept) {
                            "Invitation accepted. Your workout is ready."
                        } else {
                            "Invitation declined."
                        },
                    )
                }
                scheduledId?.let { id ->
                    _navigationEvents.tryEmit(SquadNavigationEvent.OpenWorkout(id))
                }
            } finally {
                _state.update {
                    it.copy(respondingInvitationIds = it.respondingInvitationIds - invitationId)
                }
            }
        }
    }

    private fun observeSquad(squadId: String): Job = viewModelScope.launch {
        launch {
            socialDao.observeMessages(squadId).collect { rows ->
                _state.update { it.copy(messages = rows.map { row -> row.toChat() }) }
            }
        }
        launch {
            socialDao.observePresence(squadId).collect { rows ->
                _state.update {
                    it.copy(
                        presence = rows.associate { row -> row.userId to row.toStatus() },
                    )
                }
            }
        }
        launch {
            socialDao.observeActivities(squadId, ACTIVITY_LIMIT).collect { rows ->
                handleActivities(rows.map(SquadActivityEntity::toUi))
            }
        }
        launch {
            socialDao.observeUnreadCount(squadId).collect { count ->
                _state.update { it.copy(unreadCount = count) }
            }
        }
        launch {
            socialDao.observeInvitations(squadId, userId).collect { rows ->
                _state.update { it.copy(invitations = rows.map(WorkoutInvitationEntity::toUi)) }
            }
        }
        launch {
            socialDao.observeHostSession(squadId).collect { entity ->
                _state.update { it.copy(hostSession = entity?.toHostUi()) }
            }
        }
        launch {
            squadDao.observeSquadMembers(squadId).collect { rows ->
                _state.update { it.copy(members = rows.map { member -> member.toUi() }) }
            }
        }
    }

    private fun handleActivities(rows: List<SquadActivityUi>) {
        val fresh = rows.filter { seenActivityIds.add(it.id) }
        val notify = activityBaselineInitialized
        activityBaselineInitialized = true
        if (notify) {
            fresh.asSequence()
                .filter { it.userId != userId && !_state.value.stealthMode }
                .forEach(notifier::notify)
        }
        _state.update { it.copy(activities = rows) }
    }

    private fun handleRealtimeCommand(command: SquadRealtimeCommand) {
        if (_state.value.selectedSquadId == null) return
        when (command) {
            is SquadRealtimeCommand.Presence -> {
                if (_state.value.stealthMode && command.status in ACTIVE_SQUAD_PRESENCE) return
                socket?.presence(PresenceStatus.fromWire(command.status.wire))
            }

            is SquadRealtimeCommand.LiveSet -> {
                if (_state.value.stealthMode) return
                socket?.liveSet(
                    exerciseId = command.exerciseId,
                    setIndex = command.setIndex,
                    reps = command.reps,
                    weightKg = command.weightKg,
                    isPr = command.isPr,
                )
            }

            is SquadRealtimeCommand.Privacy -> setStealthMode(command.stealthMode)
        }
    }

    private suspend fun applyEvent(event: SquadEvent, eventSquadId: String) {
        val squadId = _state.value.selectedSquadId ?: return
        if (squadId != eventSquadId) return
        when (event) {
            is SquadEvent.History -> {
                socialDao.upsertMessages(event.messages.map { it.toEntity(squadId) })
            }

            is SquadEvent.Presence -> {
                socialDao.upsertPresence(
                    listOf(
                        SquadPresenceEntity(
                            squadId = squadId,
                            userId = event.userId,
                            status = event.status.wire,
                            detail = "",
                            updatedAt = event.at.takeIf { it > 0L } ?: System.currentTimeMillis(),
                        ),
                    ),
                )
            }

            is SquadEvent.Chat -> {
                socialDao.upsertMessages(listOf(event.message.toEntity(squadId)))
            }

            is SquadEvent.LiveSetProgress -> {
                SquadLiveBus.publish(
                    TeammateSetProgress(
                        userId = event.userId,
                        exerciseId = event.exerciseId,
                        setIndex = event.setIndex,
                        reps = event.reps,
                        weightKg = event.weightKg,
                        isPr = event.isPr,
                        at = event.at,
                    ),
                )
            }

            is SquadEvent.HostSessionCreate -> {
                socialDao.upsertHostSession(
                    HostSessionEntity(
                        squadId = squadId,
                        hostUserId = event.hostUserId,
                        queueJson = hostQueueJson.encodeToString(event.queue),
                        restSeconds = event.restSeconds,
                        startedAt = null,
                        createdAt = event.createdAt,
                    ),
                )
                _state.update { it.copy(error = null) }
            }

            is SquadEvent.HostSessionStart -> {
                val existing = socialDao.findHostSession(squadId)
                val alreadyStarted = existing?.startedAt != null
                val queueJson = if (event.queue.isNotEmpty()) {
                    hostQueueJson.encodeToString(event.queue)
                } else {
                    existing?.queueJson ?: "[]"
                }
                socialDao.upsertHostSession(
                    HostSessionEntity(
                        squadId = squadId,
                        hostUserId = event.hostUserId.ifBlank {
                            existing?.hostUserId.orEmpty()
                        },
                        queueJson = queueJson,
                        restSeconds = event.restSeconds.takeIf { it > 0 }
                            ?: existing?.restSeconds
                            ?: DEFAULT_REST_SECONDS,
                        startedAt = event.startedAt,
                        createdAt = event.createdAt.takeIf { it > 0L }
                            ?: existing?.createdAt
                            ?: System.currentTimeMillis(),
                    ),
                )
                if (!alreadyStarted) {
                    _navigationEvents.tryEmit(SquadNavigationEvent.OpenHostSession(squadId))
                }
                _state.update { it.copy(error = null) }
            }

            is SquadEvent.Activity -> ingestActivity(event.activity, squadId)

            is SquadEvent.Error -> {
                if (event.code == "session_exists") {
                    socialDao.clearHostSession(squadId)
                    refreshSocial()
                }
                if (event.code == "privacy_out_of_sync") {
                    // D1 is authoritative; retry after the outbox-backed toggle lands.
                    socket?.privacy(_state.value.stealthMode)
                }
                _state.update { it.copy(error = squadErrorMessage(event.code)) }
            }

            SquadEvent.Unknown -> Unit
        }
    }

    private suspend fun ingestActivity(activity: SquadActivityUi, squadId: String) {
        val isNew = seenActivityIds.add(activity.id)
        if (isNew && activityBaselineInitialized &&
            activity.userId != userId && !_state.value.stealthMode
        ) {
            notifier.notify(activity)
        }
        socialDao.insertActivities(
            listOf(
                SquadActivityEntity(
                    id = activity.id,
                    squadId = squadId,
                    userId = activity.userId,
                    type = activity.type,
                    title = activity.title,
                    body = activity.body,
                    payloadJson = activity.payloadJson,
                    createdAt = activity.createdAtMillis,
                    isRead = false,
                ),
            ),
        )
    }

    private fun hostQueue(restSeconds: Int): List<HostExercise> {
        val planned = WorkoutPlanCodec.decode(SquadRealtimeBus.activeWorkout.value?.exercisesJson)
        if (planned.isNotEmpty()) {
            return planned.map { exercise ->
                HostExercise(
                    exerciseId = exercise.exerciseId,
                    sets = exercise.sets,
                    reps = exercise.reps,
                    restSeconds = exercise.restSeconds.coerceIn(
                        MIN_REST_SECONDS,
                        MAX_REST_SECONDS,
                    ),
                )
            }
        }
        return defaultGroupQueue(restSeconds)
    }

    private fun defaultInvitationPlan(): List<PlannedExercise> =
        defaultGroupQueue(DEFAULT_REST_SECONDS).map { exercise ->
            PlannedExercise(
                exerciseId = exercise.exerciseId,
                sets = exercise.sets,
                reps = exercise.reps,
                weightKg = 0.0,
                restSeconds = exercise.restSeconds,
            )
        }

    private suspend fun ensureLocalUser() {
        if (userDao.findUser(userId) != null) return
        val now = System.currentTimeMillis()
        userDao.upsertUser(
            UserEntity(
                id = userId,
                displayName = userId,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    private suspend fun cacheSquad(squad: SquadDto) {
        val now = System.currentTimeMillis()
        squadDao.upsertSquads(listOf(squad.toEntity()))
        squadDao.upsertSquadMembers(listOf(squad.toMembership(userId, now)))
    }

    private fun SquadMessageEntity.toChat(): SquadChatMessage = SquadChatMessage(
        id = id,
        squadId = squadId,
        userId = userId,
        body = body,
        createdAtMillis = createdAt,
        isSystem = isSystem,
    )

    private fun SquadChatMessage.toEntity(fallbackSquadId: String): SquadMessageEntity =
        SquadMessageEntity(
            id = id,
            squadId = squadId.ifBlank { fallbackSquadId },
            userId = userId,
            body = body,
            createdAt = createdAtMillis,
            isSystem = isSystem,
        )

    private fun SquadPresenceEntity.toStatus(): SquadMemberStatus = SquadMemberStatus(
        userId = userId,
        status = PresenceStatus.fromWire(status),
        detail = detail,
        updatedAtMillis = updatedAt,
    )

    private fun HostSessionEntity.toHostUi(): HostSessionUi {
        val queue = runCatching {
            hostQueueJson.decodeFromString<List<HostExercise>>(queueJson)
        }.getOrDefault(emptyList())
        return HostSessionUi(
            hostUserId = hostUserId,
            queue = queue,
            restSeconds = restSeconds,
            createdAtMillis = createdAt,
            startedAtMillis = startedAt,
            isHost = hostUserId == userId,
        )
    }

    override fun onCleared() {
        super.onCleared()
        socketJob?.cancel()
        selectedSquadJob?.cancel()
        socket?.disconnect()
        socket = null
        client.close()
        SquadRealtimeBus.clearContext()
        SquadLiveBus.clear()
    }

    companion object {
        private const val SIGN_IN_MESSAGE = "Sign in to create or join a squad."
        const val MIN_REST_SECONDS = 15
        const val MAX_REST_SECONDS = 300
        const val DEFAULT_REST_SECONDS = 90
        private const val ACTIVITY_LIMIT = 50
        private const val INVITATION_TTL_MILLIS = 24 * 60 * 60 * 1000L
        private val ACTIVE_PRESENCE = setOf(PresenceStatus.WORKING_OUT, PresenceStatus.RESTING)
        private val ACTIVE_SQUAD_PRESENCE = setOf(
            SquadPresenceStatus.WORKING_OUT,
            SquadPresenceStatus.RESTING,
        )

        fun defaultGroupQueue(restSeconds: Int): List<HostExercise> = listOf(
            HostExercise(
                exerciseId = "ex_back_squat",
                sets = 3,
                reps = 8,
                restSeconds = restSeconds,
            ),
            HostExercise(
                exerciseId = "ex_bench_press",
                sets = 3,
                reps = 8,
                restSeconds = restSeconds,
            ),
            HostExercise(
                exerciseId = "ex_deadlift",
                sets = 3,
                reps = 5,
                restSeconds = restSeconds,
            ),
        )
    }
}
