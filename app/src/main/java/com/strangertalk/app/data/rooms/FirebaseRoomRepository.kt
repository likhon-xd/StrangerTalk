package com.strangertalk.app.data.rooms

import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.strangertalk.app.domain.model.JoinRequest
import com.strangertalk.app.domain.model.EntryType
import com.strangertalk.app.domain.model.ReportReason
import com.strangertalk.app.domain.model.RoomActionResult
import com.strangertalk.app.domain.model.RoomSession
import com.strangertalk.app.domain.model.RoomSnapshot
import com.strangertalk.app.domain.model.RoomStatus
import com.strangertalk.app.domain.model.RoomType
import com.strangertalk.app.domain.model.Speaker
import com.strangertalk.app.domain.repository.RoomRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.tasks.await

/** All authorization decisions happen in Cloud Functions; clients only call callables. */
class FirebaseRoomRepository(
    private val functions: FirebaseFunctions,
    private val firestore: FirebaseFirestore,
    private val database: FirebaseDatabase,
    private val currentUid: () -> String?,
) : RoomRepository {

    override suspend fun join(request: JoinRequest): Result<RoomSession> = runCatching {
        val data = call(
            "joinRoom",
            mapOf(
                "code" to request.code.trim().uppercase(),
                "entryType" to request.entryType.name.lowercase(),
            ),
        )
        parseRoomSession(data)
    }

    override suspend fun joinModeratedRoom(): Result<RoomSession> = runCatching {
        parseRoomSession(call("joinModeratedRoom", emptyMap()))
    }

    override suspend fun createInvitation(entryType: EntryType): Result<RoomSession> = runCatching {
        val data = call(
            "createInvitation",
            mapOf(
                "roomType" to entryType.name.lowercase(),
            ),
        )
        val code = data["code"] as? String ?: error("Invitation response contained no code")
        parseRoomSession(data).copy(inviteCode = code)
    }

    override suspend fun leave(roomId: String) {
        runCatching { call("leaveRoom", mapOf("roomId" to roomId)) }
    }

    override suspend fun blockConnection(roomId: String): RoomActionResult = runCatching {
        call("blockConnection", mapOf("roomId" to roomId))
        RoomActionResult.Success
    }.getOrElse { RoomActionResult.Failure(it.message ?: "Could not block this connection") }

    override suspend fun reportConnection(
        roomId: String,
        reason: ReportReason,
        details: String,
    ): RoomActionResult = runCatching {
        call(
            "submitReport",
            mapOf(
                "roomId" to roomId,
                "reasonCode" to reason.code,
                "details" to details.take(MAX_REPORT_DETAILS_LENGTH),
            ),
        )
        RoomActionResult.Success
    }.getOrElse { RoomActionResult.Failure(it.message ?: "Could not submit report") }

    /** Firestore rules permit reads only to current room members. */
    override fun observeRoom(roomId: String): Flow<RoomSnapshot> = callbackFlow {
        val listener = firestore.collection("rooms").document(roomId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                if (snapshot == null || !snapshot.exists()) return@addSnapshotListener
                val members = snapshot.get("memberUids") as? List<*> ?: emptyList<Any>()
                trySend(
                    RoomSnapshot(
                        roomId = roomId,
                        status = parseRoomStatus(snapshot.getString("status")),
                        type = parseRoomType(snapshot.getString("roomType")),
                        participantCount = members.size,
                        capacity = (snapshot.get("capacity") as? Number)?.toInt() ?: 2,
                        speaker = Speaker.NONE,
                        peerUid = members.firstNotNullOfOrNull { member ->
                            (member as? String)?.takeIf { it != currentUid() }
                        },
                    ),
                )
            }
        awaitClose { listener.remove() }
    }.combine(observeSpeaking(roomId)) { snapshot, speaker ->
        snapshot.copy(speaker = speaker)
    }

    /** Backend arbitrates the speaking turn and publishes only the active speaker UID. */
    override fun observeSpeaking(roomId: String): Flow<Speaker> = callbackFlow {
        val ref = database.getReference("roomSignaling/$roomId/speaker/uid")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val speakerUid = snapshot.getValue(String::class.java)
                val me = currentUid()
                trySend(
                    when {
                        speakerUid.isNullOrBlank() -> Speaker.NONE
                        speakerUid == me -> Speaker.YOU
                        else -> Speaker.STRANGER
                    },
                )
            }
            override fun onCancelled(error: DatabaseError) = Unit
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    private suspend fun call(name: String, data: Map<String, Any>): Map<String, Any> {
        @Suppress("UNCHECKED_CAST")
        return (functions.getHttpsCallable(name).call(data).await().data as? Map<String, Any>)
            ?: emptyMap()
    }

    private fun parseRoomSession(data: Map<String, Any>): RoomSession {
        val roomId = data["roomId"] as? String ?: error("Room response contained no roomId")
        return RoomSession(
            roomId = roomId,
            type = parseRoomType(data["roomType"] as? String),
            capacity = (data["capacity"] as? Number)?.toInt() ?: 2,
            expiresAtMillis = (data["expiresAt"] as? Number)?.toLong(),
            peerUid = data["peerUid"] as? String,
            isInitiator = data["isInitiator"] as? Boolean ?: false,
        )
    }

    private fun parseRoomType(value: String?): RoomType =
        if (value == "moderated") RoomType.MODERATED else RoomType.INVITE_ONLY

    private fun parseRoomStatus(value: String?): RoomStatus = when (value) {
        "active" -> RoomStatus.ACTIVE
        "closed" -> RoomStatus.CLOSED
        else -> RoomStatus.PENDING
    }

    private companion object {
        const val MAX_REPORT_DETAILS_LENGTH = 300
    }
}
