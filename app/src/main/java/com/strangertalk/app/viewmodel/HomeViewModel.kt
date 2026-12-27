package com.strangertalk.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.strangertalk.app.data.di.AppContainer
import com.strangertalk.app.domain.model.AuthState
import com.strangertalk.app.domain.model.AppUpdate
import com.strangertalk.app.domain.model.OnlineCountState
import com.strangertalk.app.domain.model.RoomActionResult
import com.strangertalk.app.domain.model.RoomReview
import com.strangertalk.app.domain.repository.AuthRepository
import com.strangertalk.app.domain.repository.PendingReviewStore
import com.strangertalk.app.domain.repository.PresenceRepository
import com.strangertalk.app.domain.repository.RoomRepository
import com.strangertalk.app.domain.repository.UpdateChecker
import com.strangertalk.app.domain.repository.UpdateDownloader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch

data class HomeUiState(
    val authState: AuthState = AuthState.Unknown,
    val onlineCount: OnlineCountState = OnlineCountState.Loading,
    val demoMode: Boolean = false,
    val update: AppUpdate? = null,
    val updateCheckFailed: Boolean = false,
    val updateDownloadQueued: Boolean = false,
    val updateDownloadFailed: Boolean = false,
    val pendingReviewRoomId: String? = null,
    val reviewSubmitting: Boolean = false,
    val reviewMessage: String? = null,
)

class HomeViewModel(
    private val authRepository: AuthRepository,
    private val presenceRepository: PresenceRepository,
    demoMode: Boolean,
    private val updateChecker: UpdateChecker = UpdateChecker { Result.success(null) },
    private val updateDownloader: UpdateDownloader = UpdateDownloader { Result.success(false) },
    private val roomRepository: RoomRepository? = null,
    private val pendingReviewStore: PendingReviewStore? = null,
) : ViewModel() {
    private data class UpdateState(
        val update: AppUpdate? = null,
        val checkFailed: Boolean = false,
        val downloadQueued: Boolean = false,
        val downloadFailed: Boolean = false,
    )

    private val reviewSubmitting = MutableStateFlow(false)
    private val reviewMessage = MutableStateFlow<String?>(null)
    private val pendingRoomIds: StateFlow<List<String>> =
        pendingReviewStore?.roomIds ?: MutableStateFlow(emptyList())

    private val updateState = MutableStateFlow(UpdateState())
    val uiState: StateFlow<HomeUiState> = combine(
        authRepository.authState,
        presenceRepository.onlineCount,
        updateState,
        pendingRoomIds,
        combine(reviewSubmitting, reviewMessage) { submitting, message -> submitting to message },
    ) { auth, count, update, pendingRooms, review ->
        HomeUiState(
            authState = auth,
            onlineCount = count,
            demoMode = demoMode,
            update = update.update,
            updateCheckFailed = update.checkFailed,
            updateDownloadQueued = update.downloadQueued,
            updateDownloadFailed = update.downloadFailed,
            pendingReviewRoomId = pendingRooms.lastOrNull(),
            reviewSubmitting = review.first,
            reviewMessage = review.second,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeUiState(demoMode = demoMode))

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    init {
        startSession()
        checkForUpdates()
    }

    private fun checkForUpdates() {
        viewModelScope.launch {
            updateChecker.checkForUpdate()
                .onSuccess { update ->
                    val downloadResult = update?.let(updateDownloader::enqueueIfNeeded)
                    updateState.value = UpdateState(
                        update = update,
                        downloadQueued = downloadResult?.getOrDefault(false) == true,
                        downloadFailed = downloadResult?.isFailure == true,
                    )
                }
                .onFailure { updateState.value = UpdateState(checkFailed = true) }
        }
    }

    fun startSession() {
        viewModelScope.launch {
            _busy.value = true
            authRepository.ensureAnonymousSession()
                .onSuccess { uid -> presenceRepository.start(uid) }
            _busy.value = false
        }
    }

    fun resetSession() {
        viewModelScope.launch {
            _busy.value = true
            presenceRepository.stop()
            authRepository.resetSession()
            authRepository.ensureAnonymousSession()
                .onSuccess { uid -> presenceRepository.start(uid) }
            _busy.value = false
        }
    }

    fun stopPresence() {
        presenceRepository.stop()
    }

    fun submitPendingReview(rating: Int, comment: String?) {
        if (reviewSubmitting.value) return
        val roomId = pendingRoomIds.value.lastOrNull()
        val rooms = roomRepository
        val reviewStore = pendingReviewStore
        if (roomId == null || rooms == null || reviewStore == null) return

        reviewSubmitting.value = true
        reviewMessage.value = null
        viewModelScope.launch {
            val result = rooms.submitReview(
                RoomReview(roomId = roomId, rating = rating, comment = comment?.take(300)),
            )
            when (result) {
                RoomActionResult.Success -> {
                    reviewStore.remove(roomId)
                    reviewMessage.value = "Thanks for your review."
                }
                is RoomActionResult.Failure -> reviewMessage.value = result.message
            }
            reviewSubmitting.value = false
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass == HomeViewModel::class.java)
            return HomeViewModel(
                authRepository = container.authRepository,
                presenceRepository = container.presenceRepository,
                demoMode = container.demoMode,
                updateChecker = container.updateChecker,
                updateDownloader = container.updateDownloader,
                roomRepository = container.roomRepository,
                pendingReviewStore = container.pendingReviewStore,
            ) as T
        }
    }
}
