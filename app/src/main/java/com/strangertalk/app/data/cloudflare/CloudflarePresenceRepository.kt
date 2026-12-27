package com.strangertalk.app.data.cloudflare

import com.strangertalk.app.domain.model.OnlineCountState
import com.strangertalk.app.domain.repository.PresenceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONException
import java.io.IOException

class CloudflarePresenceRepository(
    private val api: CloudflareApiClient,
) : PresenceRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _onlineCount = MutableStateFlow<OnlineCountState>(OnlineCountState.Loading)
    override val onlineCount: StateFlow<OnlineCountState> = _onlineCount.asStateFlow()

    private var activeUid: String? = null
    private var heartbeatJob: Job? = null

    override fun start(uid: String) {
        if (activeUid == uid && heartbeatJob?.isActive == true) return
        stop()
        activeUid = uid
        heartbeatJob = scope.launch {
            while (isActive) {
                try {
                    api.request("/v1/presence", "POST")
                    val count = api.request("/v1/stats").optInt("onlineCount", 0)
                    _onlineCount.value = OnlineCountState.Available(count.coerceAtLeast(0))
                } catch (error: IOException) {
                    _onlineCount.value = OnlineCountState.Unavailable
                } catch (error: JSONException) {
                    _onlineCount.value = OnlineCountState.Unavailable
                }
                delay(HEARTBEAT_INTERVAL_MS)
            }
        }
    }

    override fun stop() {
        val uid = activeUid
        activeUid = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        if (uid != null) {
            scope.launch {
                try {
                    api.request("/v1/presence", "DELETE")
                } catch (error: IOException) {
                    _onlineCount.value = OnlineCountState.Unavailable
                } catch (error: JSONException) {
                    _onlineCount.value = OnlineCountState.Unavailable
                }
            }
        }
    }

    fun close() {
        stop()
        scope.cancel()
    }

    private companion object {
        const val HEARTBEAT_INTERVAL_MS = 20_000L
    }
}
