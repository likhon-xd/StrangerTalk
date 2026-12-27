package com.strangertalk.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.strangertalk.app.data.di.AppContainer
import com.strangertalk.app.domain.model.AuthState
import com.strangertalk.app.domain.model.OnlineCountState
import com.strangertalk.app.domain.repository.AuthRepository
import com.strangertalk.app.domain.repository.PresenceRepository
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
)

class HomeViewModel(
    private val authRepository: AuthRepository,
    private val presenceRepository: PresenceRepository,
    demoMode: Boolean,
) : ViewModel() {
    val uiState: StateFlow<HomeUiState> = combine(
        authRepository.authState,
        presenceRepository.onlineCount,
    ) { auth, count ->
        HomeUiState(authState = auth, onlineCount = count, demoMode = demoMode)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState(demoMode = demoMode))

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    init {
        startSession()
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

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass == HomeViewModel::class.java)
            return HomeViewModel(
                authRepository = container.authRepository,
                presenceRepository = container.presenceRepository,
                demoMode = container.demoMode,
            ) as T
        }
    }
}
