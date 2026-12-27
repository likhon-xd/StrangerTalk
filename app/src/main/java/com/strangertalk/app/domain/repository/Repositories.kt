package com.strangertalk.app.domain.repository

import com.strangertalk.app.domain.model.AuthState
import com.strangertalk.app.domain.model.AppUpdate
import com.strangertalk.app.domain.model.OnlineCountState
import com.strangertalk.app.domain.model.ReportReason
import com.strangertalk.app.domain.model.RoomActionResult
import com.strangertalk.app.domain.model.RoomReview
import com.strangertalk.app.domain.model.RoomSession
import com.strangertalk.app.domain.model.RoomSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface PendingReviewStore {
    val roomIds: StateFlow<List<String>>
    fun add(roomId: String)
    fun remove(roomId: String)
}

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

enum class UpdateDownloadStatus { NONE, DOWNLOADING, READY, FAILED }

interface UpdateDownloader {
    /** Starts a release APK download when an update is available. */
    fun enqueueIfNeeded(update: AppUpdate): Result<Boolean>

    /** Returns the current status of a previously queued release download. */
    fun downloadStatus(update: AppUpdate): UpdateDownloadStatus = UpdateDownloadStatus.NONE

    /** Launches Android's package installer for a downloaded update. */
    fun installDownloaded(update: AppUpdate): Result<Unit> =
        Result.failure(IllegalStateException("Automatic installation is unavailable."))
}

interface RoomRepository {
    /** Joins a waiting stranger or opens a new waiting room when nobody is available. */
    suspend fun matchStranger(): Result<RoomSession>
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
    fun setCaptionListener(listener: CaptionListener) = Unit
    fun setCaptionConsent(enabled: Boolean) = Unit
    fun sendCaption(text: String, isFinal: Boolean) = Unit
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

interface CaptionListener {
    fun onRemoteConsentChanged(enabled: Boolean)
    fun onCaption(text: String, isFinal: Boolean)
}
