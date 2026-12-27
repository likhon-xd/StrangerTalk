package com.strangertalk.app.data.presence

import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import com.strangertalk.app.domain.model.OnlineCountState
import com.strangertalk.app.domain.repository.PresenceRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Connection-aware presence via Realtime Database.
 *
 * Clients only write their own presence node and only read the aggregate `publicStats/onlineCount`.
 * A trusted Cloud Function maintains the counter so clients can never alter it.
 */
class FirebasePresenceRepository(
    private val database: FirebaseDatabase,
) : PresenceRepository {
    private val _onlineCount = MutableStateFlow<OnlineCountState>(OnlineCountState.Loading)
    override val onlineCount: StateFlow<OnlineCountState> = _onlineCount.asStateFlow()

    private var activeUid: String? = null
    private var connectionListener: ValueEventListener? = null
    private var countListener: ValueEventListener? = null

    override fun start(uid: String) {
        if (activeUid == uid) return
        stop()
        activeUid = uid

        val countRef = database.getReference("publicStats/onlineCount")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val value = snapshot.getValue(Long::class.java)
                _onlineCount.value = if (value == null) {
                    OnlineCountState.Loading
                } else {
                    OnlineCountState.Available(value.coerceAtLeast(0).toInt())
                }
            }
            override fun onCancelled(error: DatabaseError) {
                _onlineCount.value = OnlineCountState.Unavailable
            }
        }
        countListener = listener
        countRef.addValueEventListener(listener)

        val connectedRef = database.getReference(".info/connected")
        val connectionCallback = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (snapshot.getValue(Boolean::class.java) == true) {
                    val presenceRef = database.getReference("presence/$uid")
                    // Register disconnect cleanup before marking online to avoid stale presence.
                    presenceRef.onDisconnect().setValue(
                        mapOf("online" to false, "lastSeen" to ServerValue.TIMESTAMP),
                    )
                    presenceRef.setValue(
                        mapOf("online" to true, "lastSeen" to ServerValue.TIMESTAMP),
                    )
                }
            }
            override fun onCancelled(error: DatabaseError) = Unit
        }
        connectionListener = connectionCallback
        connectedRef.addValueEventListener(connectionCallback)
    }

    override fun stop() {
        activeUid?.let { uid ->
            database.getReference("presence/$uid").apply {
                onDisconnect().cancel()
                setValue(mapOf("online" to false, "lastSeen" to ServerValue.TIMESTAMP))
            }
        }
        activeUid = null
        connectionListener?.let { database.getReference(".info/connected").removeEventListener(it) }
        countListener?.let { database.getReference("publicStats/onlineCount").removeEventListener(it) }
        connectionListener = null
        countListener = null
    }
}
