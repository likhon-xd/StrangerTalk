package com.strangertalk.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.strangertalk.app.data.di.AppContainer
import com.strangertalk.app.domain.model.EntryType
import com.strangertalk.app.domain.model.RoomSession
import com.strangertalk.app.domain.repository.RoomRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class JoinRoomUiState(
    val entryType: EntryType = EntryType.INVITE_ONLY,
    val code: String = "",
    val joining: Boolean = false,
    val creating: Boolean = false,
    val error: String? = null,
)

class JoinRoomViewModel(
    private val roomRepository: RoomRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(JoinRoomUiState())
    val uiState: StateFlow<JoinRoomUiState> = _uiState.asStateFlow()
    private var joinJob: Job? = null
    private var discardModeratedJoin = false

    fun setEntryType(entryType: EntryType) {
        _uiState.value = _uiState.value.copy(entryType = entryType, error = null)
    }

    fun setCode(code: String) {
        _uiState.value = _uiState.value.copy(
            code = code.take(24).uppercase(),
            error = null,
        )
    }

    fun joinModerated(onSuccess: (RoomSession) -> Unit) {
        if (joinJob?.isActive == true) return
        discardModeratedJoin = false
        joinJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(joining = true, error = null)
            roomRepository.joinModeratedRoom()
                .onSuccess { session ->
                    _uiState.value = _uiState.value.copy(joining = false)
                    if (discardModeratedJoin) {
                        roomRepository.leave(session.roomId)
                    } else {
                        onSuccess(session)
                    }
                }
                .onFailure { error ->
                    _uiState.value = _uiState.value.copy(
                        joining = false,
                        error = when {
                            "not-found" in error.message.orEmpty() ||
                                "No moderated rooms" in error.message.orEmpty() ->
                                "No moderator-hosted room is open. This preview doesn't pair guests at random; ask an approved moderator to open a room and try again."
                            else -> friendlyError(error)
                        },
                    )
                }
        }
    }

    fun cancelJoining() {
        if (joinJob?.isActive == true) {
            discardModeratedJoin = true
        } else {
            _uiState.value = _uiState.value.copy(joining = false)
        }
    }

    fun createInvitation(onCreated: (RoomSession) -> Unit) {
        val state = _uiState.value
        viewModelScope.launch {
            _uiState.value = state.copy(creating = true, error = null)
            roomRepository.createInvitation(state.entryType)
                .onSuccess { session ->
                    _uiState.value = _uiState.value.copy(creating = false)
                    onCreated(session)
                }
                .onFailure { error ->
                    _uiState.value = _uiState.value.copy(
                        creating = false,
                        error = friendlyError(error),
                    )
                }
        }
    }

    fun join(onSuccess: (RoomSession) -> Unit) {
        val state = _uiState.value
        if (state.code.length < 4) {
            _uiState.value = state.copy(error = "Enter the 4+ character code from your host or moderator.")
            return
        }
        joinJob?.cancel()
        joinJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(joining = true, error = null)
            roomRepository.join(
                com.strangertalk.app.domain.model.JoinRequest(
                    code = state.code,
                    entryType = state.entryType,
                ),
            ).onSuccess { session ->
                _uiState.value = _uiState.value.copy(joining = false)
                onSuccess(session)
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(
                    joining = false,
                    error = friendlyError(error),
                )
            }
        }
    }

    private fun friendlyError(error: Throwable): String {
        val message = error.message.orEmpty()
        return when {
            "permission-denied" in message || "UNAUTHENTICATED" in message ->
                "This invite isn't valid, has expired, or you aren't permitted to join."
            "not-found" in message || "NOT_FOUND" in message ->
                "We couldn't find that room. Check the code with your host."
            "resource-exhausted" in message ->
                "Too many join attempts right now. Please try again shortly."
            "already-exists" in message || "full" in message.lowercase() ->
                "This room is full or already closed."
            message.isBlank() -> "Couldn't join the room. Please try again."
            else -> message.substringAfterLast(": ").take(160)
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass == JoinRoomViewModel::class.java)
            return JoinRoomViewModel(container.roomRepository) as T
        }
    }
}
