package com.strangertalk.app.domain.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pure state machine for hold-to-talk with server-authorized turns.
 *
 * Pressing requests a speaking turn from the trusted backend. Transmission starts only when
 * the button is held AND permission, connection, focus, lifecycle, and the server turn are all
 * granted. Releasing or any interruption immediately ends the turn.
 */
class PushToTalkController(
    private val listener: Listener,
) {
    interface Listener {
        fun onPermissionNeeded()
        fun onTransmissionChange(transmitting: Boolean)
        fun onTurnRequest(granted: Boolean)
    }

    data class State(
        val held: Boolean = false,
        val permissionGranted: Boolean = false,
        val awaitingPermission: Boolean = false,
        val connected: Boolean = false,
        val turnGranted: Boolean = false,
        val turnRequested: Boolean = false,
        val remoteSpeaking: Boolean = false,
        val audioFocusLost: Boolean = false,
        val lifecycleActive: Boolean = true,
        val transmitting: Boolean = false,
    ) {
        val localReady: Boolean
            get() = held && permissionGranted && connected && !remoteSpeaking &&
                !audioFocusLost && lifecycleActive
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun press() {
        val current = _state.value
        if (!current.permissionGranted) {
            _state.value = current.copy(held = true, awaitingPermission = true)
            listener.onPermissionNeeded()
        } else {
            recompute(current.copy(held = true))
        }
    }

    fun release() = recompute(_state.value.copy(held = false))

    /** Alias for release on pointer cancellation or gesture interruption. */
    fun cancel() = release()

    fun setPermissionGranted(granted: Boolean) {
        if (!granted) {
            recompute(
                _state.value.copy(
                    permissionGranted = false,
                    awaitingPermission = false,
                    held = false,
                    turnGranted = false,
                ),
            )
        } else {
            recompute(_state.value.copy(permissionGranted = true, awaitingPermission = false))
        }
    }

    fun setPermissionDenied() = setPermissionGranted(false)

    fun setConnected(connected: Boolean) {
        recompute(
            _state.value.copy(
                connected = connected,
                held = if (connected) _state.value.held else false,
                turnGranted = if (connected) _state.value.turnGranted else false,
            ),
        )
    }

    fun setTurnGranted(granted: Boolean) = recompute(_state.value.copy(turnGranted = granted))

    fun setRemoteSpeaking(speaking: Boolean) = recompute(_state.value.copy(remoteSpeaking = speaking))

    fun setAudioFocusLost(lost: Boolean) {
        recompute(_state.value.copy(audioFocusLost = lost, held = if (lost) false else _state.value.held))
    }

    fun setLifecycleActive(active: Boolean) {
        recompute(
            _state.value.copy(
                lifecycleActive = active,
                held = if (active) _state.value.held else false,
            ),
        )
    }

    fun reset() {
        val wasTransmitting = _state.value.transmitting
        val hadTurnRequest = _state.value.turnRequested
        _state.value = State()
        if (wasTransmitting) listener.onTransmissionChange(false)
        if (hadTurnRequest) listener.onTurnRequest(false)
    }

    private fun recompute(next: State) {
        val previous = _state.value
        val localReady = next.localReady
        val shouldTransmit = localReady && next.turnGranted
        val resolved = next.copy(
            awaitingPermission = false,
            turnRequested = localReady,
            transmitting = shouldTransmit,
        )
        _state.value = resolved

        if (localReady != previous.turnRequested) {
            listener.onTurnRequest(localReady)
        }
        if (shouldTransmit != previous.transmitting) {
            listener.onTransmissionChange(shouldTransmit)
        }
    }
}
