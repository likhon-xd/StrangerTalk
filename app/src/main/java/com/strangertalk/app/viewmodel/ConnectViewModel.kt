package com.strangertalk.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.strangertalk.app.data.di.AppContainer
import com.strangertalk.app.domain.model.RoomSession
import com.strangertalk.app.domain.repository.RoomRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ConnectUiState(
    val connecting: Boolean = false,
    val error: String? = null,
)

class ConnectViewModel(
    private val roomRepository: RoomRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ConnectUiState())
    val uiState: StateFlow<ConnectUiState> = _uiState.asStateFlow()
    private var joinJob: Job? = null

    fun connectToRandomStranger(onSuccess: (RoomSession) -> Unit) {
        if (joinJob?.isActive == true) return
        joinJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(connecting = true, error = null)
            roomRepository.connectToRandomStranger()
                .onSuccess { session ->
                    _uiState.value = _uiState.value.copy(connecting = false)
                    onSuccess(session)
                }
                .onFailure { error ->
                    _uiState.value = _uiState.value.copy(
                        connecting = false,
                        error = friendlyError(error),
                    )
                }
        }
    }

    fun cancelConnecting() {
        if (joinJob?.isActive == true) {
            joinJob?.cancel()
        }
        _uiState.value = _uiState.value.copy(connecting = false)
    }

    private fun friendlyError(error: Throwable): String {
        val message = error.message.orEmpty()
        return when {
            "permission-denied" in message || "UNAUTHENTICATED" in message ->
                "You aren't permitted to start a conversation right now."
            "not-found" in message || "NOT_FOUND" in message ->
                "No stranger is available at the moment. Please try again shortly."
            "resource-exhausted" in message ->
                "Too many connection attempts right now. Please try again shortly."
            message.isBlank() -> "Couldn't connect to a stranger. Please try again."
            else -> message.substringAfterLast(": ").take(160)
        }
    }

    override fun onCleared() {
        cancelConnecting()
        super.onCleared()
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass == ConnectViewModel::class.java)
            return ConnectViewModel(container.roomRepository) as T
        }
    }
}
