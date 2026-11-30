package app.hypertrophy.feature.squad

import app.hypertrophy.core.data.network.TokenProvider
import app.hypertrophy.core.data.network.createAuthenticatedHttpClient
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

class SquadWebSocketClient(
    private val baseUrl: String,
    tokenProvider: TokenProvider,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // AuthTokenPlugin attaches the Clerk JWT to the handshake; the backend
    // verifies it with requireAuth before upgrading the socket.
    private val client = createAuthenticatedHttpClient(tokenProvider) {
        install(WebSockets)
    }

    private val _incoming = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val incoming: SharedFlow<String> = _incoming.asSharedFlow()

    private val sendChannel = Channel<String>(Channel.BUFFERED)

    @Volatile
    private var running = false

    fun connect(squadId: String) {
        if (running) return
        running = true
        scope.launch {
            var failures = 0
            while (running && failures < MAX_RECONNECT_ATTEMPTS) {
                var connected = false
                try {
                    // Identity comes from the verified JWT (the backend replaces any
                    // userId query param with the token's sub before it reaches the
                    // durable object).
                    client.webSocket("$baseUrl/rooms/$squadId?squadId=$squadId") {
                        connected = true
                        launch {
                            for (msg in sendChannel) {
                                send(Frame.Text(msg))
                            }
                        }
                        for (frame in incoming) {
                            if (frame is Frame.Text) {
                                _incoming.emit(frame.readText())
                            }
                        }
                    }
                } catch (_: Throwable) {
                    // A dropped socket must recover without waiting for a squad reselection.
                }
                if (running) {
                    failures = if (connected) 0 else failures + 1
                    if (failures < MAX_RECONNECT_ATTEMPTS) {
                        delay((1L shl failures.coerceAtMost(4)) * 1_000L)
                    }
                }
            }
        }
    }

    fun send(text: String) {
        scope.launch { sendChannel.send(text) }
    }

    fun presence(status: PresenceStatus) {
        send("""{"type":"PRESENCE_UPDATE","status":"${status.wire}"}""")
    }

    fun chat(body: String) {
        send("""{"type":"CHAT_MESSAGE","body":${Json.encodeToString(serializer<String>(), body)}}""")
    }

    fun createHostSession(queue: List<HostExercise>, restSeconds: Int) {
        send(SquadWireCodec.hostSessionCreate(queue, restSeconds))
    }

    fun startHostSession() {
        send(SquadWireCodec.hostSessionStart())
    }

    fun liveSet(
        exerciseId: String,
        setIndex: Int,
        reps: Int,
        weightKg: Double,
        isPr: Boolean,
    ) {
        send(SquadWireCodec.liveSet(exerciseId, setIndex, reps, weightKg, isPr))
    }

    fun privacy(enabled: Boolean) {
        send(SquadWireCodec.privacy(enabled))
    }

    fun disconnect() {
        running = false
        client.close()
    }

    private companion object {
        const val MAX_RECONNECT_ATTEMPTS = 6
    }
}
