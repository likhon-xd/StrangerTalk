package com.strangertalk.app.fakes

import com.strangertalk.app.domain.model.AuthState
import com.strangertalk.app.domain.model.JoinRequest
import com.strangertalk.app.domain.model.EntryType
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
import com.strangertalk.app.domain.repository.PendingReviewStore
import com.strangertalk.app.domain.repository.RoomRepository
import com.strangertalk.app.domain.repository.VoiceTransport
import com.strangertalk.app.domain.repository.VoiceTransportFactory
import com.strangertalk.app.domain.repository.VoiceTransportState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine

class FakeAuthRepository : AuthRepository {
    override val authState = MutableStateFlow<AuthState>(AuthState.Unknown)
    var nextResult: Result<String> = Result.success("uid-alice")
    var sessionResets = 0

    override suspend fun ensureAnonymousSession(): Result<String> {
        nextResult.onSuccess { authState.value = AuthState.SignedIn(it) }
            .onFailure { authState.value = AuthState.Failed(it.message ?: "error") }
        return nextResult
    }

    override suspend fun resetSession() {
        sessionResets++
        authState.value = AuthState.Unknown
    }
}

class FakePresenceRepository : PresenceRepository {
    override val onlineCount = MutableStateFlow<OnlineCountState>(OnlineCountState.Loading)
    var startedUid: String? = null
    var stopped = false

    override fun start(uid: String) {
        startedUid = uid
        stopped = false
    }

    override fun stop() {
        stopped = true
    }
}

class FakePendingReviewStore : PendingReviewStore {
    override val roomIds = MutableStateFlow<List<String>>(emptyList())

    override fun add(roomId: String) {
        roomIds.value = (roomIds.value + roomId).distinct()
    }

    override fun remove(roomId: String) {
        roomIds.value = roomIds.value.filterNot { it == roomId }
    }
}

class FakeRoomRepository : RoomRepository {
    val roomSnapshots = MutableStateFlow(
        RoomSnapshot("room-1", RoomStatus.ACTIVE, RoomType.INVITE_ONLY, 2, 2, Speaker.NONE, "uid-bob"),
    )
    val speaking = MutableStateFlow(Speaker.NONE)
    var joinResult: Result<RoomSession> = Result.success(
        RoomSession("room-1", RoomType.INVITE_ONLY, 2, null, "uid-bob", true),
    )
    var moderatedJoinResult: Result<RoomSession> = Result.success(
        RoomSession("moderated-1", RoomType.MODERATED, 2, null, "uid-moderator", false),
    )
    var moderatedJoinCalls = 0
    var invitationResult: Result<RoomSession> = Result.success(
        RoomSession("room-created", RoomType.INVITE_ONLY, 2, null, inviteCode = "ABC123"),
    )
    var lastJoinRequest: JoinRequest? = null
    var leftRoomId: String? = null
    var blockedRoomId: String? = null
    var reportCall: Pair<String, ReportReason>? = null
    var reportResult: RoomActionResult = RoomActionResult.Success
    var submittedReview: RoomReview? = null
    var reviewResult: RoomActionResult = RoomActionResult.Success

    override suspend fun join(request: JoinRequest): Result<RoomSession> {
        lastJoinRequest = request
        return joinResult
    }

    override suspend fun joinModeratedRoom(): Result<RoomSession> {
        moderatedJoinCalls++
        return moderatedJoinResult
    }

    override suspend fun createInvitation(entryType: EntryType): Result<RoomSession> =
        invitationResult

    override suspend fun leave(roomId: String) {
        leftRoomId = roomId
    }

    override suspend fun blockConnection(roomId: String): RoomActionResult {
        blockedRoomId = roomId
        return RoomActionResult.Success
    }

    override suspend fun reportConnection(
        roomId: String,
        reason: ReportReason,
        details: String,
    ): RoomActionResult {
        reportCall = roomId to reason
        return reportResult
    }

    override suspend fun submitReview(review: RoomReview): RoomActionResult {
        submittedReview = review
        return reviewResult
    }

    override fun observeRoom(roomId: String): Flow<RoomSnapshot> =
        combine(roomSnapshots, speaking) { snapshot, speaker ->
            snapshot.copy(speaker = speaker)
        }

}

class FakeVoiceTransport : VoiceTransport {
    override val state = MutableStateFlow(VoiceTransportState.IDLE)
    var connectedRoomId: String? = null
    var connectedPeerUid: String? = null
    var connectedAsInitiator: Boolean? = null
    var audioTrackEnabled = false
    val turnRequests = mutableListOf<Boolean>()
    var disconnected = false

    override suspend fun connect(
        roomId: String,
        uid: String,
        peerUid: String?,
        isInitiator: Boolean,
    ): Result<Unit> {
        connectedRoomId = roomId
        connectedPeerUid = peerUid
        connectedAsInitiator = isInitiator
        state.value = VoiceTransportState.CONNECTED
        return Result.success(Unit)
    }

    override fun setTransmissionEnabled(enabled: Boolean) {
        audioTrackEnabled = enabled
    }

    override suspend fun requestSpeakingTurn(roomId: String, granted: Boolean) {
        turnRequests.add(granted)
    }

    override fun disconnect() {
        disconnected = true
        state.value = VoiceTransportState.IDLE
    }
}

class FakeVoiceTransportFactory(
    val transport: FakeVoiceTransport = FakeVoiceTransport(),
) : VoiceTransportFactory {
    override fun create(): VoiceTransport = transport
}
