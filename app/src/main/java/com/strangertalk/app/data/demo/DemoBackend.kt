package com.strangertalk.app.data.demo

import com.strangertalk.app.domain.model.AuthState
import com.strangertalk.app.domain.model.JoinRequest
import com.strangertalk.app.domain.model.EntryType
import com.strangertalk.app.domain.model.OnlineCountState
import com.strangertalk.app.domain.model.ReportReason
import com.strangertalk.app.domain.model.RoomActionResult
import com.strangertalk.app.domain.model.RoomSession
import com.strangertalk.app.domain.model.RoomSnapshot
import com.strangertalk.app.domain.model.RoomStatus
import com.strangertalk.app.domain.model.RoomType
import com.strangertalk.app.domain.model.Speaker
import com.strangertalk.app.domain.repository.AuthRepository
import com.strangertalk.app.domain.repository.PresenceRepository
import com.strangertalk.app.domain.repository.RoomRepository
import com.strangertalk.app.domain.repository.VoiceTransport
import com.strangertalk.app.domain.repository.VoiceTransportState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * In-memory backend used when google-services.json is not present.
 *
 * It lets the app be built, previewed, and UI-tested from a clean checkout with zero
 * credentials. It simulates a single anonymous counterpart; it does not connect to
 * other real users or transmit audio over the network.
 */
class DemoBackend : AuthRepository, PresenceRepository, RoomRepository {
    private val _authState = MutableStateFlow<AuthState>(AuthState.Unknown)
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _onlineCount = MutableStateFlow<OnlineCountState>(OnlineCountState.Loading)
    override val onlineCount: StateFlow<OnlineCountState> = _onlineCount.asStateFlow()

    private val speaker = MutableStateFlow(Speaker.NONE)
    private var activeRoomId: String? = null
    private var activePeerUid: String? = null
    private var activeRoomType = RoomType.INVITE_ONLY
    private var currentUid: String? = null

    init {
        _onlineCount.value = OnlineCountState.Available(12)
    }

    override suspend fun ensureAnonymousSession(): Result<String> {
        val uid = currentUid ?: "demo-${UUID.randomUUID().toString().take(8)}"
        currentUid = uid
        _authState.value = AuthState.SignedIn(uid)
        return Result.success(uid)
    }

    override suspend fun resetSession() {
        currentUid = null
        _authState.value = AuthState.Unknown
        ensureAnonymousSession()
    }

    override fun start(uid: String) {
        _onlineCount.value = OnlineCountState.Available(12)
    }

    override fun stop() = Unit

    override suspend fun join(request: JoinRequest): Result<RoomSession> {
        val code = request.code.trim()
        if (code.length < 4) {
            return Result.failure(IllegalArgumentException("Invite codes are at least 4 characters"))
        }
        delay(600)
        val roomId = "demo-${code.uppercase()}"
        activeRoomId = roomId
        activePeerUid = "demo-stranger"
        activeRoomType = if (request.entryType == EntryType.MODERATED) RoomType.MODERATED else RoomType.INVITE_ONLY
        speaker.value = Speaker.NONE
        return Result.success(
            RoomSession(
                roomId = roomId,
                type = activeRoomType,
                capacity = 2,
                expiresAtMillis = null,
                peerUid = "demo-stranger",
                isInitiator = true,
            ),
        )
    }

    override suspend fun joinModeratedRoom(): Result<RoomSession> {
        delay(600)
        val roomId = "demo-moderated-${UUID.randomUUID().toString().take(8)}"
        activeRoomId = roomId
        activePeerUid = "demo-moderator"
        activeRoomType = RoomType.MODERATED
        speaker.value = Speaker.NONE
        return Result.success(
            RoomSession(
                roomId = roomId,
                type = RoomType.MODERATED,
                capacity = 2,
                expiresAtMillis = null,
                peerUid = "demo-moderator",
            ),
        )
    }

    override suspend fun createInvitation(entryType: EntryType): Result<RoomSession> {
        val code = "DEMO${UUID.randomUUID().toString().take(2).uppercase().filter { it.isLetterOrDigit() }}"
        val roomId = "demo-$code"
        activeRoomId = roomId
        activePeerUid = null
        activeRoomType = if (entryType == EntryType.MODERATED) RoomType.MODERATED else RoomType.INVITE_ONLY
        return Result.success(
            RoomSession(
                roomId = roomId,
                type = activeRoomType,
                capacity = 2,
                expiresAtMillis = null,
                isInitiator = true,
                inviteCode = code,
            ),
        )
    }

    override suspend fun leave(roomId: String) {
        if (activeRoomId == roomId) {
            activeRoomId = null
            activePeerUid = null
        }
        speaker.value = Speaker.NONE
    }

    override suspend fun blockConnection(roomId: String): RoomActionResult {
        speaker.value = Speaker.NONE
        return RoomActionResult.Success
    }

    override suspend fun reportConnection(
        roomId: String,
        reason: ReportReason,
        details: String,
    ): RoomActionResult = RoomActionResult.Success

    override fun observeRoom(roomId: String): Flow<RoomSnapshot> =
        speaker.map { current ->
            RoomSnapshot(
                roomId = roomId,
                status = when {
                    activeRoomId != roomId -> RoomStatus.CLOSED
                    activePeerUid == null -> RoomStatus.PENDING
                    else -> RoomStatus.ACTIVE
                },
                type = activeRoomType,
                participantCount = if (activePeerUid == null) 1 else 2,
                capacity = 2,
                speaker = current,
                peerUid = activePeerUid,
            )
        }

    override fun observeSpeaking(roomId: String): Flow<Speaker> = flow {
        var tick = 0
        while (true) {
            delay(5_000)
            tick++
            if (speaker.value != Speaker.YOU) {
                speaker.value = if (tick % 2 == 1) Speaker.STRANGER else Speaker.NONE
            }
            emit(speaker.value)
        }
    }

    fun setDemoSpeaking(speakerValue: Speaker) {
        speaker.value = speakerValue
    }

    fun createTransport(): VoiceTransport = DemoVoiceTransport(this)
}

private class DemoVoiceTransport(
    private val backend: DemoBackend,
) : VoiceTransport {
    private val _state = MutableStateFlow(VoiceTransportState.IDLE)
    override val state: StateFlow<VoiceTransportState> = _state.asStateFlow()

    override suspend fun connect(
        roomId: String,
        uid: String,
        peerUid: String?,
        isInitiator: Boolean,
    ): Result<Unit> {
        _state.value = VoiceTransportState.CONNECTING
        delay(400)
        _state.value = VoiceTransportState.CONNECTED
        return Result.success(Unit)
    }

    override fun setTransmissionEnabled(enabled: Boolean) = Unit

    override suspend fun requestSpeakingTurn(roomId: String, granted: Boolean) {
        backend.setDemoSpeaking(if (granted) Speaker.YOU else Speaker.NONE)
    }

    override fun disconnect() {
        _state.value = VoiceTransportState.IDLE
        backend.setDemoSpeaking(Speaker.NONE)
    }
}
