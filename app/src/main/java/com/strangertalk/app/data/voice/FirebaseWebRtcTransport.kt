package com.strangertalk.app.data.voice

import android.content.Context
import android.media.AudioManager
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import com.google.firebase.functions.FirebaseFunctions
import com.strangertalk.app.domain.repository.VoiceTransport
import com.strangertalk.app.domain.repository.VoiceTransportState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SessionDescription
import org.webrtc.SdpObserver
import java.util.concurrent.atomic.AtomicBoolean

/**
 * WebRTC audio transport using Realtime Database for signaling only.
 *
 * Signaling contract (see docs/webrtc-signaling.md):
 * - roomSignaling/{roomId}/peers/{uid}/offer   : { sdp, type }
 * - roomSignaling/{roomId}/peers/{uid}/answer  : { sdp, type }
 * - roomSignaling/{roomId}/peers/{uid}/candidates : { candidate, sdpMid, sdpMLineIndex }
 * - roomSignaling/{roomId}/speaker/uid         : server-arbitrated active speaker
 *
 * Clients may only write under their own UID, and only after the backend has added
 * them to roomMembers/{roomId}/{uid}. Audio is never recorded or persisted.
 */
class FirebaseWebRtcTransport(
    private val context: Context,
    private val database: FirebaseDatabase,
    private val functions: FirebaseFunctions,
) : VoiceTransport {
    private val _state = MutableStateFlow(VoiceTransportState.IDLE)
    override val state: StateFlow<VoiceTransportState> = _state.asStateFlow()

    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var audioTrack: AudioTrack? = null
    private var roomId: String? = null
    private var uid: String? = null
    private var peerUid: String? = null
    private var isInitiator = false
    private var transmissionEnabled = false
    private val listeners = mutableListOf<Pair<com.google.firebase.database.DatabaseReference, ValueEventListener>>()

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    private var previousSpeakerphone: Boolean = false
    private var audioConfigured = false

    override suspend fun connect(
        roomId: String,
        uid: String,
        peerUid: String?,
        isInitiator: Boolean,
    ): Result<Unit> = runCatching {
        disconnect()
        this.roomId = roomId
        this.uid = uid
        this.peerUid = peerUid
        this.isInitiator = isInitiator
        _state.value = VoiceTransportState.CONNECTING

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

        val iceServers = fetchIceServers()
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
            override fun onDataChannel(channel: org.webrtc.DataChannel) = Unit
            override fun onRenegotiationNeeded() = Unit
            override fun onAddTrack(receiver: org.webrtc.RtpReceiver, streams: Array<out org.webrtc.MediaStream>) {
                receiver.track()?.setEnabled(true)
            }
        }) ?: error("WebRTC peer connection could not be created")
        peerConnection = connection

        audioSource = factory!!.createAudioSource(MediaConstraints())
        val track = factory!!.createAudioTrack(AUDIO_TRACK_ID, audioSource)
            ?: error("WebRTC audio track could not be created")
        audioTrack = track
        track.setEnabled(false)
        connection.addTrack(track, listOf(STREAM_ID))

        configureAudioOutput()
        observePeerSignaling()

        if (isInitiator) {
            connection.createOffer(
                object : SdpObserverAdapter() {
                    override fun onCreateSuccess(sdp: SessionDescription) {
                        connection.setLocalDescription(object : SdpObserverAdapter() {
                            override fun onSetSuccess() { publishDescription("offer", sdp) }
                        }, sdp)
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
        val callable = if (granted) "requestSpeaking" else "releaseSpeaking"
        runCatching { functions.getHttpsCallable(callable).call(mapOf("roomId" to roomId)).await() }
            .onFailure { _state.value = VoiceTransportState.RECONNECTING }
    }

    override fun disconnect() {
        listeners.forEach { (ref, listener) -> ref.removeEventListener(listener) }
        listeners.clear()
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
        roomId = null
        uid = null
        peerUid = null
        isInitiator = false
        transmissionEnabled = false
        _state.value = VoiceTransportState.IDLE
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

    private suspend fun fetchIceServers(): List<PeerConnection.IceServer> {
        val result = runCatching {
            @Suppress("UNCHECKED_CAST")
            val data = functions.getHttpsCallable("getIceServers").call().await().data as? Map<String, Any>
            @Suppress("UNCHECKED_CAST")
            val list = data?.get("iceServers") as? List<Map<String, Any>> ?: emptyList()
            list.mapNotNull { entry ->
                val urls = (entry["urls"] as? List<*>)?.filterIsInstance<String>()
                    ?: listOfNotNull(entry["url"] as? String)
                if (urls.isEmpty()) null else PeerConnection.IceServer.builder(urls)
                    .setUsername(entry["username"] as? String ?: "")
                    .setPassword(entry["credential"] as? String ?: "")
                    .createIceServer()
            }
        }.getOrNull()
        return result?.takeIf { it.isNotEmpty() }
            ?: listOf(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer())
    }

    private fun ownSignalingRef() =
        database.getReference("roomSignaling/${roomId}/peers/${uid}")

    private fun peerSignalingRef() =
        peerUid?.let { database.getReference("roomSignaling/${roomId}/peers/$it") }

    private fun publishDescription(kind: String, description: SessionDescription) {
        ownSignalingRef().child(kind).setValue(
            mapOf("sdp" to description.description, "type" to description.type.canonicalForm()),
        )
    }

    private fun publishCandidate(candidate: IceCandidate) {
        ownSignalingRef().child("candidates").push().setValue(
            mapOf(
                "candidate" to candidate.sdp,
                "sdpMid" to candidate.sdpMid,
                "sdpMLineIndex" to candidate.sdpMLineIndex,
            ),
        )
    }

    private fun observe(ref: com.google.firebase.database.DatabaseReference, onValue: (DataSnapshot) -> Unit) {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) = onValue(snapshot)
            override fun onCancelled(error: DatabaseError) {
                _state.value = VoiceTransportState.DISCONNECTED
            }
        }
        ref.addValueEventListener(listener)
        listeners.add(ref to listener)
    }

    private fun observePeerSignaling() {
        val peer = peerSignalingRef() ?: return
        val connection = peerConnection ?: return

        val descriptionPath = if (isInitiator) "answer" else "offer"
        observe(peer.child(descriptionPath)) { snapshot ->
            val sdp = snapshot.child("sdp").getValue(String::class.java) ?: return@observe
            val type = snapshot.child("type").getValue(String::class.java) ?: return@observe
            val sessionDescription = SessionDescription(SessionDescription.Type.fromCanonicalForm(type), sdp)
            connection.setRemoteDescription(object : SdpObserverAdapter() {
                override fun onSetSuccess() {
                    if (!isInitiator) {
                        connection.createAnswer(
                            object : SdpObserverAdapter() {
                                override fun onCreateSuccess(sdp: SessionDescription) {
                                    connection.setLocalDescription(object : SdpObserverAdapter() {
                                        override fun onSetSuccess() { publishDescription("answer", sdp) }
                                    }, sdp)
                                }
                            },
                            MediaConstraints(),
                        )
                    }
                }
            }, sessionDescription)
        }

        observe(peer.child("candidates")) { snapshot ->
            snapshot.children.forEach { child ->
                val candidate = child.child("candidate").getValue(String::class.java) ?: return@forEach
                val sdpMid = child.child("sdpMid").getValue(String::class.java)
                val sdpMLineIndex = (child.child("sdpMLineIndex").getValue(Long::class.java) ?: 0).toInt()
                connection.addIceCandidate(IceCandidate(sdpMid, sdpMLineIndex, candidate))
            }
        }
    }

    private open class SdpObserverAdapter : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription) = Unit
        override fun onSetSuccess() = Unit
        override fun onCreateFailure(error: String) = Unit
        override fun onSetFailure(error: String) = Unit
    }

    private companion object {
        const val AUDIO_TRACK_ID = "strangertalk-audio"
        const val STREAM_ID = "strangertalk-stream"
        val initialized = AtomicBoolean(false)
    }
}
