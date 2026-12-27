package com.strangertalk.app.data.voice

import android.content.Context
import android.media.AudioManager
import com.strangertalk.app.data.cloudflare.CloudflareApiClient
import com.strangertalk.app.domain.repository.VoiceTransport
import com.strangertalk.app.domain.repository.VoiceTransportState
import com.strangertalk.app.domain.repository.CaptionListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.WebSocket
import org.json.JSONArray
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SessionDescription
import org.webrtc.SdpObserver
import java.util.concurrent.atomic.AtomicBoolean
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

/** WebRTC carries encrypted live audio peer-to-peer; the Worker relays signaling only. */
class CloudflareWebRtcTransport(
    private val context: Context,
    private val api: CloudflareApiClient,
) : VoiceTransport {
    private val _state = MutableStateFlow(VoiceTransportState.IDLE)
    override val state: StateFlow<VoiceTransportState> = _state.asStateFlow()

    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var audioTrack: AudioTrack? = null
    private var captionChannel: DataChannel? = null
    private var captionListener: CaptionListener? = null
    @Volatile private var localCaptionConsent = false
    @Volatile private var remoteCaptionConsent = false
    private var transmissionEnabled = false
    private var signalingSocket: WebSocket? = null
    private val candidateLock = Any()
    private val pendingCandidates = mutableListOf<IceCandidate>()
    private var remoteDescriptionSet = false

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    private var previousSpeakerphone: Boolean = false
    private var audioConfigured = false

    override fun setCaptionListener(listener: CaptionListener) {
        captionListener = listener
    }

    override fun setCaptionConsent(enabled: Boolean) {
        localCaptionConsent = enabled
        sendCaptionMessage(JSONObject().put("type", "consent").put("enabled", enabled))
    }

    override fun sendCaption(text: String, isFinal: Boolean) {
        val trimmed = text.trim()
        if (
            !localCaptionConsent ||
            !remoteCaptionConsent ||
            trimmed.isEmpty() ||
            trimmed.length > MAX_CAPTION_LENGTH
        ) return
        sendCaptionMessage(
            JSONObject()
                .put("type", "caption")
                .put("text", trimmed)
                .put("isFinal", isFinal),
        )
    }

    override suspend fun connect(
        roomId: String,
        uid: String,
        peerUid: String?,
        isInitiator: Boolean,
    ): Result<Unit> = runCatching {
        disconnect()
        _state.value = VoiceTransportState.CONNECTING
        val iceServers = parseIceServers(api.request("/v1/ice-servers"))

        if (initialized.compareAndSet(false, true)) {
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                    .createInitializationOptions(),
            )
        }
        val options = PeerConnectionFactory.Options().apply {
            disableEncryption = false
            disableNetworkMonitor = true
        }
        factory = PeerConnectionFactory.builder()
            .setOptions(options)
            .createPeerConnectionFactory()

        val config = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        val connection = factory!!.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
                when (state) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED,
                    -> _state.value = VoiceTransportState.CONNECTED
                    PeerConnection.IceConnectionState.DISCONNECTED,
                    PeerConnection.IceConnectionState.FAILED,
                    PeerConnection.IceConnectionState.CLOSED,
                    -> _state.value = VoiceTransportState.DISCONNECTED
                    else -> _state.value = VoiceTransportState.RECONNECTING
                }
            }
            override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) = Unit
            override fun onIceCandidate(candidate: IceCandidate) {
                publishCandidate(candidate)
            }
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) = Unit
            override fun onAddStream(stream: org.webrtc.MediaStream) = Unit
            override fun onRemoveStream(stream: org.webrtc.MediaStream) = Unit
            override fun onDataChannel(channel: DataChannel) {
                if (channel.label() == CAPTION_CHANNEL_LABEL) attachCaptionChannel(channel)
                else channel.close()
            }
            override fun onRenegotiationNeeded() = Unit
            override fun onAddTrack(receiver: org.webrtc.RtpReceiver, streams: Array<out org.webrtc.MediaStream>) {
                receiver.track()?.setEnabled(true)
            }
        }) ?: error("WebRTC peer connection could not be created")
        peerConnection = connection
        if (isInitiator) {
            connection.createDataChannel(CAPTION_CHANNEL_LABEL, DataChannel.Init())
                ?.let(::attachCaptionChannel)
        }

        audioSource = factory!!.createAudioSource(MediaConstraints())
        val track = factory!!.createAudioTrack(AUDIO_TRACK_ID, audioSource)
            ?: error("WebRTC audio track could not be created")
        audioTrack = track
        track.setEnabled(false)
        connection.addTrack(track, listOf(STREAM_ID))

        configureAudioOutput()
        signalingSocket = api.openSignalSocket(
            roomId = roomId,
            onEvent = ::handleSignal,
            onFailure = { _state.value = VoiceTransportState.RECONNECTING },
        )

        if (isInitiator) {
            connection.createOffer(
                object : SdpObserverAdapter() {
                    override fun onCreateSuccess(sdp: SessionDescription) {
                        val preferredSdp = SessionDescription(sdp.type, preferOpus(sdp.description))
                        connection.setLocalDescription(object : SdpObserverAdapter() {
                            override fun onSetSuccess() { publishDescription("offer", preferredSdp) }
                        }, preferredSdp)
                    }
                },
                MediaConstraints(),
            )
        }
    }.onFailure {
        _state.value = VoiceTransportState.FAILED
        disconnect()
    }

    override fun setTransmissionEnabled(enabled: Boolean) {
        transmissionEnabled = enabled
        audioTrack?.setEnabled(enabled)
    }

    override suspend fun requestSpeakingTurn(roomId: String, granted: Boolean) {
        val event = if (granted) "request-speaking" else "release-speaking"
        if (signalingSocket?.send(JSONObject().put("type", event).toString()) != true) {
            _state.value = VoiceTransportState.RECONNECTING
        }
    }

    override fun disconnect() {
        signalingSocket?.close(1000, "Leaving room")
        signalingSocket = null
        synchronized(candidateLock) {
            pendingCandidates.clear()
            remoteDescriptionSet = false
        }
        captionChannel?.let { channel ->
            channel.unregisterObserver()
            channel.close()
            channel.dispose()
        }
        captionChannel = null
        remoteCaptionConsent = false
        captionListener?.onRemoteConsentChanged(false)
        safeDispose { peerConnection?.close() }
        safeDispose { peerConnection?.dispose() }
        safeDispose { audioTrack?.dispose() }
        safeDispose { audioSource?.dispose() }
        safeDispose { factory?.dispose() }
        peerConnection = null
        audioTrack = null
        audioSource = null
        factory = null
        restoreAudioOutput()
        transmissionEnabled = false
        _state.value = VoiceTransportState.IDLE
    }

    private fun attachCaptionChannel(channel: DataChannel) {
        captionChannel?.let { previous ->
            previous.unregisterObserver()
            previous.close()
            previous.dispose()
        }
        captionChannel = channel
        channel.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) = Unit

            override fun onStateChange() {
                if (channel.state() == DataChannel.State.OPEN) {
                    sendCaptionMessage(
                        JSONObject()
                            .put("type", "consent")
                            .put("enabled", localCaptionConsent),
                    )
                } else if (channel.state() == DataChannel.State.CLOSED) {
                    remoteCaptionConsent = false
                    captionListener?.onRemoteConsentChanged(false)
                }
            }

            override fun onMessage(buffer: DataChannel.Buffer) {
                if (buffer.binary || buffer.data.remaining() > MAX_MESSAGE_BYTES) return
                val bytes = ByteArray(buffer.data.remaining())
                buffer.data.get(bytes)
                handleCaptionMessage(String(bytes, StandardCharsets.UTF_8))
            }
        })
    }

    private fun handleCaptionMessage(raw: String) {
        if (raw.length > MAX_MESSAGE_BYTES) return
        val message = try {
            JSONObject(raw)
        } catch (_: Exception) {
            return
        }
        when (message.optString("type")) {
            "consent" -> {
                val enabled = message.opt("enabled") as? Boolean ?: return
                remoteCaptionConsent = enabled
                captionListener?.onRemoteConsentChanged(remoteCaptionConsent)
            }
            "caption" -> {
                val text = message.opt("text") as? String ?: return
                val isFinal = message.opt("isFinal") as? Boolean ?: return
                if (
                    localCaptionConsent &&
                    remoteCaptionConsent &&
                    text.isNotBlank() &&
                    text.length <= MAX_CAPTION_LENGTH
                ) {
                    captionListener?.onCaption(text, isFinal)
                }
            }
        }
    }

    private fun sendCaptionMessage(message: JSONObject) {
        val channel = captionChannel ?: return
        if (channel.state() != DataChannel.State.OPEN) return
        val bytes = message.toString().toByteArray(StandardCharsets.UTF_8)
        if (bytes.size > MAX_MESSAGE_BYTES) return
        channel.send(DataChannel.Buffer(ByteBuffer.wrap(bytes), false))
    }

    private fun safeDispose(action: () -> Unit) {
        try {
            action()
        } catch (_: Exception) {
            // Cleanup must continue even if one WebRTC object is already disposed.
        }
    }

    @Suppress("DEPRECATION")
    private fun configureAudioOutput() {
        previousAudioMode = audioManager.mode
        previousSpeakerphone = audioManager.isSpeakerphoneOn
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        audioManager.isSpeakerphoneOn = true
        audioConfigured = true
    }

    @Suppress("DEPRECATION")
    private fun restoreAudioOutput() {
        if (!audioConfigured) return
        audioManager.mode = previousAudioMode
        audioManager.isSpeakerphoneOn = previousSpeakerphone
        audioConfigured = false
    }

    private fun publishDescription(kind: String, description: SessionDescription) {
        sendSignal(
            kind,
            JSONObject()
                .put("sdp", description.description)
                .put("type", description.type.canonicalForm()),
        )
    }

    private fun publishCandidate(candidate: IceCandidate) {
        sendSignal(
            "candidate",
            JSONObject()
                .put("candidate", candidate.sdp)
                .put("sdpMid", candidate.sdpMid ?: JSONObject.NULL)
                .put("sdpMLineIndex", candidate.sdpMLineIndex),
        )
    }

    private fun sendSignal(type: String, payload: JSONObject) {
        if (signalingSocket?.send(JSONObject().put("type", type).put("payload", payload).toString()) != true) {
            _state.value = VoiceTransportState.RECONNECTING
        }
    }

    private fun handleSignal(event: JSONObject) {
        val connection = peerConnection ?: return
        when (event.optString("type")) {
            "offer", "answer" -> {
                val payload = event.optJSONObject("payload") ?: return
                val sdp = payload.optString("sdp").takeIf(String::isNotBlank) ?: return
                val type = payload.optString("type").takeIf(String::isNotBlank) ?: return
                val sessionDescription = SessionDescription(
                    SessionDescription.Type.fromCanonicalForm(type),
                    sdp,
                )
                connection.setRemoteDescription(object : SdpObserverAdapter() {
                    override fun onSetSuccess() {
                        markRemoteDescriptionReady(connection)
                        if (type == "offer") {
                            connection.createAnswer(
                                object : SdpObserverAdapter() {
                                    override fun onCreateSuccess(sdp: SessionDescription) {
                                        val preferredSdp =
                                            SessionDescription(sdp.type, preferOpus(sdp.description))
                                        connection.setLocalDescription(
                                            object : SdpObserverAdapter() {
                                                override fun onSetSuccess() {
                                                    publishDescription("answer", preferredSdp)
                                                }
                                            },
                                            preferredSdp,
                                        )
                                    }
                                },
                                MediaConstraints(),
                            )
                        }
                    }
                }, sessionDescription)
            }
            "candidate" -> {
                val payload = event.optJSONObject("payload") ?: return
                val candidate = payload.optString("candidate").takeIf(String::isNotBlank) ?: return
                val mid = payload.optString("sdpMid").takeIf(String::isNotBlank)
                addRemoteCandidate(
                    connection,
                    IceCandidate(mid, payload.optInt("sdpMLineIndex"), candidate),
                )
            }
            "peer-disconnected", "room-closed" -> _state.value = VoiceTransportState.DISCONNECTED
        }
    }

    private fun parseIceServers(response: JSONObject): List<PeerConnection.IceServer> {
        val definitions = response.optJSONArray("iceServers")
            ?: error("Worker returned no ICE server configuration.")
        return buildList {
            for (index in 0 until definitions.length()) {
                val definition = definitions.optJSONObject(index) ?: continue
                val urls = definition.optJSONArray("urls")
                    ?.strings()
                    ?: listOfNotNull(definition.optString("urls").takeIf(String::isNotBlank))
                for (url in urls) {
                    val builder = PeerConnection.IceServer.builder(url)
                    definition.optString("username").takeIf(String::isNotBlank)?.let(builder::setUsername)
                    definition.optString("credential").takeIf(String::isNotBlank)?.let(builder::setPassword)
                    add(builder.createIceServer())
                }
            }
        }.also { if (it.isEmpty()) error("Worker returned no usable ICE servers.") }
    }

    private fun JSONArray.strings(): List<String> =
        (0 until length()).mapNotNull { index ->
            optString(index).takeIf(String::isNotBlank)
        }

    private fun addRemoteCandidate(connection: PeerConnection, candidate: IceCandidate) {
        val addNow = synchronized(candidateLock) {
            if (remoteDescriptionSet) {
                true
            } else {
                pendingCandidates += candidate
                false
            }
        }
        if (addNow) connection.addIceCandidate(candidate)
    }

    private fun markRemoteDescriptionReady(connection: PeerConnection) {
        val candidates = synchronized(candidateLock) {
            remoteDescriptionSet = true
            pendingCandidates.toList().also { pendingCandidates.clear() }
        }
        candidates.forEach(connection::addIceCandidate)
    }

    private fun preferOpus(sdp: String): String {
        val lines = sdp.split("\r\n").toMutableList()
        val audioLine = lines.indexOfFirst { it.startsWith("m=audio ") }
        if (audioLine < 0) return sdp
        val opusPayload = lines.asSequence()
            .mapNotNull { OPUS_RTPMAP.matchEntire(it)?.groupValues?.get(1) }
            .firstOrNull() ?: return sdp
        val fields = lines[audioLine].split(' ').toMutableList()
        val payloadIndex = fields.indexOf(opusPayload)
        if (payloadIndex > 3) {
            fields.removeAt(payloadIndex)
            fields.add(3, opusPayload)
            lines[audioLine] = fields.joinToString(" ")
        }
        return lines.joinToString("\r\n")
    }

    private open class SdpObserverAdapter : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription) = Unit
        override fun onSetSuccess() = Unit
        override fun onCreateFailure(error: String) = Unit
        override fun onSetFailure(error: String) = Unit
    }

    private companion object {
        const val CAPTION_CHANNEL_LABEL = "strangertalk-captions"
        const val MAX_CAPTION_LENGTH = 500
        const val MAX_MESSAGE_BYTES = 2100
        const val AUDIO_TRACK_ID = "strangertalk-audio"
        const val STREAM_ID = "strangertalk-stream"
        val OPUS_RTPMAP = Regex("""a=rtpmap:(\d+) opus/48000/2""", RegexOption.IGNORE_CASE)
        val initialized = AtomicBoolean(false)
    }
}
