package com.strangertalk.app.domain.repository

import com.strangertalk.app.domain.model.AuthState
import com.strangertalk.app.domain.model.AppUpdate
import com.strangertalk.app.domain.model.OnlineCountState
import com.strangertalk.app.domain.model.ReportReason
import com.strangertalk.app.domain.model.RoomActionResult
import com.strangertalk.app.domain.model.RoomReview
import com.strangertalk.app.domain.model.RoomSession
import com.strangertalk.app.domain.model.RoomSnapshot
import com.strangertalk.app.domain.model.Speaker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface AuthRepository {
    val authState: StateFlow<AuthState>
    suspend fun ensureAnonymousSession(): Result<String>
    suspend fun resetSession()
}

interface PresenceRepository {
    val onlineCount: StateFlow<OnlineCountState>
    fun start(uid: String)
    fun stop()
}

fun interface UpdateChecker {
    suspend fun checkForUpdate(): Result<AppUpdate?>
}

fun interface UpdateDownloader {
    fun enqueueIfNeeded(update: AppUpdate): Result<Boolean>
}

interface RoomRepository {
    /** Connects the user to a random online stranger with no invite code or room creation. */
    suspend fun connectToRandomStranger(): Result<RoomSession>
    suspend fun leave(roomId: String)
    suspend fun blockConnection(roomId: String): RoomActionResult
    suspend fun reportConnection(
        roomId: String,
        reason: ReportReason,
        details: String = "",
    ): RoomActionResult
    /** Submits a rating/review for a completed session. */
    suspend fun submitReview(review: RoomReview): RoomActionResult
    fun observeRoom(roomId: String): Flow<RoomSnapshot>
    fun observeSpeaking(roomId: String): Flow<Speaker>
}

fun interface VoiceTransportFactory {
    fun create(): VoiceTransport
}

enum class VoiceTransportState {
    IDLE,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    DISCONNECTED,
    FAILED,
}

interface VoiceTransport {
    val state: StateFlow<VoiceTransportState>
    suspend fun connect(
        roomId: String,
        uid: String,
        peerUid: String?,
        isInitiator: Boolean,
    ): Result<Unit>
    fun setTransmissionEnabled(enabled: Boolean)
    suspend fun requestSpeakingTurn(roomId: String, granted: Boolean)
    fun disconnect()
}
