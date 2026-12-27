package com.strangertalk.app.data.cloudflare

import com.strangertalk.app.domain.model.ReportReason
import com.strangertalk.app.domain.model.RoomActionResult
import com.strangertalk.app.domain.model.RoomReview
import com.strangertalk.app.domain.model.RoomSession
import com.strangertalk.app.domain.model.RoomSnapshot
import com.strangertalk.app.domain.model.RoomStatus
import com.strangertalk.app.domain.model.Speaker
import com.strangertalk.app.domain.repository.RoomRepository
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

class CloudflareRoomRepository(
    private val api: CloudflareApiClient,
    private val currentUid: () -> String?,
) : RoomRepository {
    override suspend fun connectToRandomStranger(): Result<RoomSession> = resultOf {
        parseSession(api.request("/v1/rooms/join-random", "POST"))
    }

    override suspend fun leave(roomId: String) {
        api.request("/v1/rooms/$roomId/leave", "POST")
    }

    override suspend fun blockConnection(roomId: String): RoomActionResult =
        actionResult { api.request("/v1/rooms/$roomId/block", "POST") }

    override suspend fun reportConnection(
        roomId: String,
        reason: ReportReason,
        details: String,
    ): RoomActionResult = actionResult {
        api.request(
            path = "/v1/rooms/$roomId/report",
            method = "POST",
            body = JSONObject()
                .put("reasonCode", reason.code)
                .put("details", details.take(MAX_REPORT_DETAILS_LENGTH)),
        )
    }

    override suspend fun submitReview(review: RoomReview): RoomActionResult = actionResult {
        api.request(
            path = "/v1/rooms/${review.roomId}/review",
            method = "POST",
            body = JSONObject()
                .put("rating", review.rating)
                .put("comment", review.comment.orEmpty()),
        )
    }

    override fun observeRoom(roomId: String): Flow<RoomSnapshot> = flow {
        while (currentCoroutineContext().isActive) {
            emit(parseSnapshot(api.request("/v1/rooms/$roomId")))
            delay(ROOM_POLL_INTERVAL_MS)
        }
    }

    override fun observeSpeaking(roomId: String): Flow<Speaker> =
        observeRoom(roomId).map { it.speaker }

    private fun parseSession(response: JSONObject): RoomSession {
        val roomId = response.optString("roomId").takeIf(String::isNotBlank)
            ?: throw IOException("Backend response contained no room ID.")
        val peerUid = response.optString("peerUid").takeIf(String::isNotBlank)
        return RoomSession(
            roomId = roomId,
            capacity = response.optInt("capacity", DEFAULT_CAPACITY),
            expiresAtMillis = response.optLong("expiresAt").takeIf { it > 0 },
            peerUid = peerUid,
            isInitiator = response.optBoolean("isInitiator", false),
        )
    }

    private fun parseSnapshot(response: JSONObject): RoomSnapshot {
        val roomId = response.optString("roomId").takeIf(String::isNotBlank)
            ?: throw IOException("Backend response contained no room ID.")
        val me = currentUid()
        val speakerUid = response.optString("speakerUid").takeIf(String::isNotBlank)
        return RoomSnapshot(
            roomId = roomId,
            status = when (response.optString("status")) {
                "active" -> RoomStatus.ACTIVE
                "closed" -> RoomStatus.CLOSED
                else -> RoomStatus.PENDING
            },
            participantCount = response.optInt("participantCount", 0),
            capacity = response.optInt("capacity", DEFAULT_CAPACITY),
            speaker = when {
                speakerUid == null -> Speaker.NONE
                speakerUid == me -> Speaker.YOU
                else -> Speaker.STRANGER
            },
            peerUid = response.optString("peerUid").takeIf(String::isNotBlank),
        )
    }

    private suspend fun resultOf(block: suspend () -> RoomSession): Result<RoomSession> =
        try {
            Result.success(block())
        } catch (error: IOException) {
            Result.failure(error)
        } catch (error: JSONException) {
            Result.failure(error)
        }

    private suspend fun actionResult(block: suspend () -> Unit): RoomActionResult =
        try {
            block()
            RoomActionResult.Success
        } catch (error: IOException) {
            RoomActionResult.Failure(error.message ?: "The request failed.")
        } catch (error: JSONException) {
            RoomActionResult.Failure(error.message ?: "The response was invalid.")
        }

    private companion object {
        const val DEFAULT_CAPACITY = 2
        const val MAX_REPORT_DETAILS_LENGTH = 300
        const val ROOM_POLL_INTERVAL_MS = 500L
    }
}
