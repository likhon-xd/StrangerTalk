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

data class MatchUiState(
    val searching: Boolean = false,
    val error: String? = null,
)

class MatchViewModel(
    private val roomRepository: RoomRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(MatchUiState())
    val uiState: StateFlow<MatchUiState> = _uiState.asStateFlow()
    private var matchJob: Job? = null
    private var discardMatch = false

    fun findStranger(onMatched: (RoomSession) -> Unit) {
        if (matchJob?.isActive == true) return
        discardMatch = false
        matchJob = viewModelScope.launch {
            _uiState.value = MatchUiState(searching = true)
            roomRepository.matchStranger()
                .onSuccess { session ->
                    _uiState.value = MatchUiState(searching = false)
                    if (discardMatch) {
                        roomRepository.leave(session.roomId)
                    } else {
                        onMatched(session)
                    }
                }
                .onFailure { error ->
                    _uiState.value = MatchUiState(
                        searching = false,
                        error = friendlyError(error),
                    )
                }
        }
    }

    fun cancelMatching() {
        if (matchJob?.isActive == true) {
            discardMatch = true
        } else {
            _uiState.value = _uiState.value.copy(searching = false)
        }
    }

    private fun friendlyError(error: Throwable): String {
        val message = error.message.orEmpty()
        return when {
            "resource-exhausted" in message ->
                "Too many attempts right now. Please wait a moment and try again."
            message.isBlank() -> "Couldn't find a stranger right now. Please try again."
            else -> "Couldn't connect: ${message.substringAfterLast(": ").take(160)}"
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass == MatchViewModel::class.java)
            return MatchViewModel(container.roomRepository) as T
        }
    }
}
