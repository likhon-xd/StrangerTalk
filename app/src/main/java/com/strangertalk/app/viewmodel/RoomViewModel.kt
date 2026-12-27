package com.strangertalk.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.strangertalk.app.data.di.AppContainer
import com.strangertalk.app.domain.model.AuthState
import com.strangertalk.app.domain.model.ConnectionState
import com.strangertalk.app.domain.model.ReportReason
import com.strangertalk.app.domain.model.RoomActionResult
import com.strangertalk.app.domain.model.RoomReview
import com.strangertalk.app.domain.model.RoomSession
import com.strangertalk.app.domain.model.RoomSnapshot
import com.strangertalk.app.domain.model.RoomStatus
import com.strangertalk.app.domain.model.Speaker
import com.strangertalk.app.domain.repository.AuthRepository
import com.strangertalk.app.domain.repository.CaptionListener
import com.strangertalk.app.domain.repository.PendingReviewStore
import com.strangertalk.app.domain.repository.RoomRepository
import com.strangertalk.app.domain.repository.VoiceTransport
import com.strangertalk.app.domain.repository.VoiceTransportFactory
import com.strangertalk.app.domain.repository.VoiceTransportState
import com.strangertalk.app.domain.voice.PushToTalkController
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RoomUiState(
    val connectionState: ConnectionState = ConnectionState.CONNECTING,
    val snapshot: RoomSnapshot? = null,
    val transmitting: Boolean = false,
    val showPermissionRationale: Boolean = false,
    val blocked: Boolean = false,
    val notice: String? = null,
    val reportDialogOpen: Boolean = false,
    val reviewPromptOpen: Boolean = false,
    val reviewFormOpen: Boolean = false,
    val reviewSubmitting: Boolean = false,
    val reviewSubmitted: Boolean = false,
    val reviewError: String? = null,
    val strangerLeft: Boolean = false,
    val pendingReviewRoomId: String? = null,
    val localCaptionConsent: Boolean = false,
    val remoteCaptionConsent: Boolean = false,
    val localCaption: String = "",
    val remoteCaption: String = "",
) {
    val hasPeerInRoom: Boolean
        get() = snapshot?.status == RoomStatus.ACTIVE && snapshot.peerUid != null
}

class RoomViewModel(
    private val session: RoomSession,
    private val authRepository: AuthRepository,
    private val roomRepository: RoomRepository,
    private val voiceTransportFactory: VoiceTransportFactory,
    private val pendingReviewStore: PendingReviewStore? = null,
) : ViewModel() {
    private data class Flags(
        val showPermissionRationale: Boolean = false,
        val blocked: Boolean = false,
        val notice: String? = null,
        val reportDialogOpen: Boolean = false,
        val reviewPromptOpen: Boolean = false,
        val reviewFormOpen: Boolean = false,
        val reviewSubmitting: Boolean = false,
        val reviewSubmitted: Boolean = false,
        val reviewError: String? = null,
        val strangerLeft: Boolean = false,
        val localCaptionConsent: Boolean = false,
        val remoteCaptionConsent: Boolean = false,
        val localCaption: String = "",
        val remoteCaption: String = "",
    )

    private val _transportState = MutableStateFlow(VoiceTransportState.CONNECTING)
    private val _snapshot = MutableStateFlow<RoomSnapshot?>(null)
    private val _flags = MutableStateFlow(Flags())
    private val pendingReviewIds: StateFlow<List<String>> =
        pendingReviewStore?.roomIds ?: MutableStateFlow(emptyList())

    private var transport: VoiceTransport? = null
    private var turnJob: Job? = null
    private var roomJob: Job? = null
    private var transportStateJob: Job? = null
    private var connectJob: Job? = null
    private var connectedPeerUid: String? = null
    private var peerWasPresent = session.peerUid != null
    private var strangerHasLeft = false

    private val ptt = PushToTalkController(object : PushToTalkController.Listener {
        override fun onPermissionNeeded() {
            _flags.update { it.copy(showPermissionRationale = true) }
        }

        override fun onTransmissionChange(transmitting: Boolean) {
            transport?.setTransmissionEnabled(transmitting)
        }

        override fun onTurnRequest(granted: Boolean) {
            turnJob?.cancel()
            turnJob = viewModelScope.launch {
                transport?.requestSpeakingTurn(session.roomId, granted)
            }
        }
    })

    val uiState: StateFlow<RoomUiState> = combine(
        _transportState,
        _snapshot,
        ptt.state,
        _flags,
        pendingReviewIds,
    ) { transportState, snapshot, pttState, flags, pendingReviews ->
        val connection = when {
            flags.blocked || transportState == VoiceTransportState.FAILED ||
                transportState == VoiceTransportState.DISCONNECTED ||
                transportState == VoiceTransportState.IDLE ||
                snapshot?.status == RoomStatus.CLOSED -> ConnectionState.DISCONNECTED
            snapshot?.status == RoomStatus.PENDING && snapshot.peerUid == null ->
                ConnectionState.WAITING_FOR_PARTICIPANT
            transportState == VoiceTransportState.CONNECTING -> ConnectionState.CONNECTING
            transportState == VoiceTransportState.RECONNECTING -> ConnectionState.RECONNECTING
            pttState.transmitting -> ConnectionState.TRANSMITTING
            snapshot?.speaker == Speaker.STRANGER -> ConnectionState.REMOTE_SPEAKING
            else -> ConnectionState.LISTENING
        }
        RoomUiState(
            connectionState = connection,
            snapshot = snapshot,
            transmitting = pttState.transmitting,
            showPermissionRationale = flags.showPermissionRationale,
            blocked = flags.blocked,
            notice = flags.notice,
            reportDialogOpen = flags.reportDialogOpen,
            reviewPromptOpen = flags.reviewPromptOpen,
            reviewFormOpen = flags.reviewFormOpen,
            reviewSubmitting = flags.reviewSubmitting,
            reviewSubmitted = flags.reviewSubmitted,
            reviewError = flags.reviewError,
            strangerLeft = flags.strangerLeft,
            pendingReviewRoomId = pendingReviews.lastOrNull(),
            localCaptionConsent = flags.localCaptionConsent,
            remoteCaptionConsent = flags.remoteCaptionConsent,
            localCaption = flags.localCaption,
            remoteCaption = flags.remoteCaption,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, RoomUiState())

    init {
        connect()
    }

    private fun connect() {
        viewModelScope.launch {
            val uid = (authRepository.authState.value as? AuthState.SignedIn)?.anonymousUid
                ?: authRepository.ensureAnonymousSession().getOrNull()
            if (uid == null) {
                _transportState.value = VoiceTransportState.FAILED
                _flags.update { it.copy(notice = "Anonymous session unavailable. Go back and try again.") }
                return@launch
            }

            roomJob = launch {
                roomRepository.observeRoom(session.roomId).collect { snapshot ->
                    _snapshot.value = snapshot
                    ptt.setRemoteSpeaking(snapshot.speaker == Speaker.STRANGER)
                    ptt.setTurnGranted(snapshot.speaker == Speaker.YOU)
                    val peerUid = snapshot.peerUid
                    if (peerUid != null && peerUid != uid) {
                        peerWasPresent = true
                        if (connectedPeerUid != peerUid) {
                            connectTransport(uid, peerUid, uid < peerUid)
                        }
                    } else if (
                        peerWasPresent &&
                        !strangerHasLeft &&
                        !_flags.value.blocked &&
                        (snapshot.status == RoomStatus.CLOSED || peerUid == null)
                    ) {
                        strangerHasLeft = true
                        ptt.reset()
                        clearCaptions()
                        turnJob?.cancel()
                        transport?.disconnect()
                        pendingReviewStore?.add(session.roomId)
                        _flags.update { it.copy(strangerLeft = true, reviewPromptOpen = true) }
                    }
                }
            }
        }
    }

    private fun connectTransport(uid: String, peerUid: String, isInitiator: Boolean) {
        if (connectedPeerUid == peerUid) return
        connectedPeerUid = peerUid
        connectJob?.cancel()
        connectJob = viewModelScope.launch {
            val activeTransport = transport ?: voiceTransportFactory.create().also { created ->
                transport = created
                created.setCaptionListener(object : CaptionListener {
                    override fun onRemoteConsentChanged(enabled: Boolean) {
                        _flags.update {
                            it.copy(
                                remoteCaptionConsent = enabled,
                                localCaption = if (enabled && it.localCaptionConsent) it.localCaption else "",
                                remoteCaption = if (enabled && it.localCaptionConsent) it.remoteCaption else "",
                            )
                        }
                    }

                    override fun onCaption(text: String, isFinal: Boolean) {
                        if (
                            _flags.value.localCaptionConsent &&
                            _flags.value.remoteCaptionConsent &&
                            text.length <= MAX_CAPTION_LENGTH
                        ) {
                            _flags.update { it.copy(remoteCaption = text) }
                        }
                    }
                })
                transportStateJob = viewModelScope.launch {
                    created.state.collect { state ->
                        _transportState.value = state
                        ptt.setConnected(state == VoiceTransportState.CONNECTED)
                    }
                }
            }
            activeTransport.connect(
                roomId = session.roomId,
                uid = uid,
                peerUid = peerUid,
                isInitiator = isInitiator,
            ).onFailure {
                _transportState.value = VoiceTransportState.FAILED
                _flags.update { it.copy(notice = "Connection failed. Check your network and try again.") }
            }
        }
    }

    fun onPermissionResult(granted: Boolean) {
        _flags.update { it.copy(showPermissionRationale = false) }
        if (granted) ptt.setPermissionGranted(true) else ptt.setPermissionDenied()
    }

    fun onPress() = ptt.press()

    fun onRelease() = ptt.release()

    fun onCancel() = ptt.cancel()

    fun onToggleTransmission() {
        if (ptt.state.value.held) ptt.release() else ptt.press()
    }

    fun onAudioFocusLost(lost: Boolean) = ptt.setAudioFocusLost(lost)

    fun onLifecycleActive(active: Boolean) = ptt.setLifecycleActive(active)

    fun setCaptionConsent(enabled: Boolean) {
        _flags.update {
            it.copy(
                localCaptionConsent = enabled,
                localCaption = if (enabled && it.remoteCaptionConsent) it.localCaption else "",
                remoteCaption = if (enabled && it.remoteCaptionConsent) it.remoteCaption else "",
            )
        }
        transport?.setCaptionConsent(enabled)
    }

    fun onLocalCaption(text: String, isFinal: Boolean) {
        val trimmed = text.trim().take(MAX_CAPTION_LENGTH)
        val flags = _flags.value
        if (
            trimmed.isEmpty() ||
            !flags.localCaptionConsent ||
            !flags.remoteCaptionConsent ||
            !ptt.state.value.transmitting
        ) return
        _flags.update { it.copy(localCaption = trimmed) }
        transport?.sendCaption(trimmed, isFinal)
    }

    private fun clearCaptions() {
        _flags.update {
            it.copy(
                localCaptionConsent = false,
                remoteCaptionConsent = false,
                localCaption = "",
                remoteCaption = "",
            )
        }
        transport?.setCaptionConsent(false)
    }

    fun setReportDialogOpen(open: Boolean) {
        _flags.update { it.copy(reportDialogOpen = open) }
    }

    fun setReviewPromptOpen(open: Boolean) {
        _flags.update { it.copy(reviewPromptOpen = open) }
    }

    fun openReviewForm() {
        _flags.update {
            it.copy(reviewPromptOpen = false, reviewFormOpen = true, reviewError = null)
        }
    }

    fun setReviewFormOpen(open: Boolean) {
        _flags.update { it.copy(reviewFormOpen = open, reviewError = null) }
    }

    fun dismissReviewPrompt() {
        _flags.update { it.copy(reviewPromptOpen = false) }
    }

    fun submitReview(rating: Int, comment: String?) {
        if (rating !in 1..5 || _flags.value.reviewSubmitting) return
        val roomId = pendingReviewIds.value.lastOrNull() ?: session.roomId
        _flags.update { it.copy(reviewSubmitting = true, reviewError = null) }
        viewModelScope.launch {
            val result = roomRepository.submitReview(
                RoomReview(roomId, rating, comment),
            )
            when (result) {
                is RoomActionResult.Success -> {
                    pendingReviewStore?.remove(roomId)
                    _flags.update {
                        it.copy(
                            reviewPromptOpen = false,
                            reviewFormOpen = false,
                            reviewSubmitting = false,
                            reviewSubmitted = true,
                            reviewError = null,
                            notice = "Thanks for your review.",
                        )
                    }
                }
                is RoomActionResult.Failure -> {
                    _flags.update {
                        it.copy(reviewSubmitting = false, reviewError = result.message)
                    }
                }
            }
        }
    }

    fun report(reason: ReportReason, details: String) {
        viewModelScope.launch {
            when (val result = roomRepository.reportConnection(session.roomId, reason, details)) {
                is RoomActionResult.Success -> {
                    _flags.update {
                        it.copy(reportDialogOpen = false, notice = "Report sent. Our moderation team will review it.")
                    }
                }
                is RoomActionResult.Failure -> {
                    _flags.update { it.copy(notice = result.message) }
                }
            }
        }
    }

    fun blockConnection() {
        viewModelScope.launch {
            when (val result = roomRepository.blockConnection(session.roomId)) {
                is RoomActionResult.Success -> {
                    ptt.reset()
                    clearCaptions()
                    connectJob?.cancel()
                    transport?.disconnect()
                    _flags.update {
                        it.copy(blocked = true, notice = "Connection blocked. You can leave safely now.")
                    }
                }
                is RoomActionResult.Failure -> {
                    _flags.update { it.copy(notice = result.message) }
                }
            }
        }
    }

    fun leave(onLeft: () -> Unit) {
        if (peerWasPresent && !strangerHasLeft && !_flags.value.blocked) {
            pendingReviewStore?.add(session.roomId)
        }
        ptt.reset()
        clearCaptions()
        connectJob?.cancel()
        roomJob?.cancel()
        viewModelScope.launch {
            roomRepository.leave(session.roomId)
            transport?.disconnect()
            onLeft()
        }
    }

    override fun onCleared() {
        ptt.reset()
        clearCaptions()
        transport?.disconnect()
        roomJob?.cancel()
        turnJob?.cancel()
        connectJob?.cancel()
        transportStateJob?.cancel()
        super.onCleared()
    }

    class Factory(
        private val session: RoomSession,
        private val container: AppContainer,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass == RoomViewModel::class.java)
            return RoomViewModel(
                session = session,
                authRepository = container.authRepository,
                roomRepository = container.roomRepository,
                voiceTransportFactory = container.voiceTransportFactory,
                pendingReviewStore = container.pendingReviewStore,
            ) as T
        }

    }

    private companion object {
        const val MAX_CAPTION_LENGTH = 500
    }
}
