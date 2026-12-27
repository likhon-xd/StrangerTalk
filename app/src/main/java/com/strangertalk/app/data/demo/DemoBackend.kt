package com.strangertalk.app.data.demo

import com.strangertalk.app.domain.model.AuthState
import com.strangertalk.app.domain.model.EntryType
import com.strangertalk.app.domain.model.JoinRequest
import com.strangertalk.app.domain.model.OnlineCountState
import com.strangertalk.app.domain.model.ReportReason
import com.strangertalk.app.domain.model.RoomActionResult
import com.strangertalk.app.domain.model.RoomReview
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
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * In-memory backend used when the Firebase backend is disabled.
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
    private var activeRoomType = RoomType.MODERATED
    private var activePeerUid: String? = null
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

    override suspend fun joinModeratedRoom(): Result<RoomSession> {
        delay(600)
        return Result.success(openDemoSession(RoomType.MODERATED, "demo-stranger"))
    }

    override suspend fun join(request: JoinRequest): Result<RoomSession> {
        delay(300)
        return Result.success(openDemoSession(request.entryType.roomType, "demo-stranger"))
    }

    override suspend fun createInvitation(entryType: EntryType): Result<RoomSession> =
        Result.success(openDemoSession(entryType.roomType, peerUid = null, inviteCode = "DEMO42"))

    private fun openDemoSession(
        type: RoomType,
        peerUid: String?,
        inviteCode: String? = null,
    ): RoomSession {
        val roomId = "demo-${UUID.randomUUID().toString().take(8)}"
        activeRoomId = roomId
        activeRoomType = type
        activePeerUid = peerUid
        speaker.value = Speaker.NONE
        return RoomSession(
            roomId = roomId,
            type = type,
            capacity = 2,
            expiresAtMillis = null,
            peerUid = peerUid,
            isInitiator = true,
            inviteCode = inviteCode,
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

    override suspend fun submitReview(review: RoomReview): RoomActionResult =
        RoomActionResult.Success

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
