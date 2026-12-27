package com.strangertalk.app.data.auth

import com.google.firebase.auth.FirebaseAuth
import com.strangertalk.app.domain.model.AuthState
import com.strangertalk.app.domain.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

/** Anonymous Firebase Auth: the UID is an internal session key, not an identity or age proof. */
class FirebaseAuthRepository(
    private val auth: FirebaseAuth,
) : AuthRepository {
    private val _authState = MutableStateFlow<AuthState>(AuthState.Unknown)
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val authStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val uid = firebaseAuth.currentUser?.uid
        if (uid != null) {
            _authState.value = AuthState.SignedIn(uid)
        } else if (_authState.value !is AuthState.SigningIn) {
            _authState.value = AuthState.Unknown
        }
    }

    init {
        auth.addAuthStateListener(authStateListener)
    }

    override suspend fun ensureAnonymousSession(): Result<String> = runCatching {
        auth.currentUser?.uid?.let { existing ->
            _authState.value = AuthState.SignedIn(existing)
            return@runCatching existing
        }
        _authState.value = AuthState.SigningIn
        val uid = auth.signInAnonymously().await().user?.uid
            ?: error("Anonymous sign-in did not return a user")
        _authState.value = AuthState.SignedIn(uid)
        uid
    }.onFailure { error ->
        _authState.value = AuthState.Failed(error.message ?: "Anonymous sign-in failed")
    }

    override suspend fun resetSession() {
        auth.signOut()
        ensureAnonymousSession()
    }
}
