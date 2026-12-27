package com.strangertalk.app.data.cloudflare

import com.strangertalk.app.domain.model.ReportReason
import com.strangertalk.app.domain.model.RoomActionResult
import com.strangertalk.app.domain.model.RoomReview
import com.strangertalk.app.domain.model.RoomSession
import com.strangertalk.app.domain.model.RoomSnapshot
import com.strangertalk.app.domain.model.RoomStatus
import com.strangertalk.app.domain.model.RoomType
import com.strangertalk.app.domain.model.Speaker
import com.strangertalk.app.domain.repository.RoomRepository
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

class CloudflareRoomRepository(
    private val api: CloudflareApiClient,
    private val currentUid: () -> String?,
) : RoomRepository {
    override suspend fun matchStranger(): Result<RoomSession> = resultOf {
        parseSession(api.request("/v1/rooms/match", "POST"))
    }

    override suspend fun leave(roomId: String) {
        api.request(roomPath(roomId, "leave"), "POST")
    }

    override suspend fun blockConnection(roomId: String): RoomActionResult =
        actionResult { api.request(roomPath(roomId, "block"), "POST") }

    override suspend fun reportConnection(
        roomId: String,
        reason: ReportReason,
        details: String,
    ): RoomActionResult = actionResult {
        api.request(
            path = roomPath(roomId, "report"),
            method = "POST",
            body = JSONObject()
                .put("reasonCode", reason.code)
                .put("details", details.take(MAX_REPORT_DETAILS_LENGTH)),
        )
    }

    private fun roomType(value: String): RoomType =
        RoomType.entries.firstOrNull { it.apiValue == value }
            ?: throw IOException("Backend returned an invalid room type.")

    override suspend fun submitReview(review: RoomReview): RoomActionResult {
        if (review.rating !in 1..5) {
            return RoomActionResult.Failure("Choose a rating from 1 to 5.")
        }
        return actionResult {
            api.request(
                path = roomPath(review.roomId, "review"),
                method = "POST",
                body = JSONObject()
                    .put("rating", review.rating)
                    .put("comment", review.comment.orEmpty().take(MAX_REVIEW_COMMENT_LENGTH)),
            )
        }
    }

    override fun observeRoom(roomId: String): Flow<RoomSnapshot> = flow {
        val path = roomPath(roomId)
        var failures = 0
        while (currentCoroutineContext().isActive) {
            try {
                emit(parseSnapshot(api.request(path)))
                failures = 0
            } catch (error: IOException) {
                val message = error.message.orEmpty()
                if ("not-found" in message || "permission-denied" in message) {
                    emit(
                        RoomSnapshot(
                            roomId = roomId,
                            status = RoomStatus.CLOSED,
                            type = RoomType.RANDOM,
                            participantCount = 0,
                            capacity = 2,
                            speaker = Speaker.NONE,
                            peerUid = null,
                        ),
                    )
                    break
                }
                failures++
            } catch (error: JSONException) {
                failures++
            }
            delay(minOf(ROOM_POLL_INTERVAL_MS * failures.coerceAtLeast(1), MAX_ROOM_POLL_DELAY_MS))
        }
    }

    private fun roomPath(roomId: String, action: String? = null): String {
        if (!ROOM_ID_PATTERN.matches(roomId)) throw IOException("Invalid room identifier.")
        return "/v1/rooms/$roomId${action?.let { "/$it" }.orEmpty()}"
    }

    private fun parseSession(response: JSONObject): RoomSession {
        val roomId = response.optString("roomId").takeIf(ROOM_ID_PATTERN::matches)
            ?: throw IOException("Backend response contained no room ID.")
        val peerUid = response.optString("peerUid").takeIf(String::isNotBlank)
        return RoomSession(
            roomId = roomId,
            type = roomType(response.optString("roomType", RoomType.RANDOM.apiValue)),
            capacity = response.optInt("capacity", DEFAULT_CAPACITY),
            expiresAtMillis = response.optLong("expiresAt").takeIf { it > 0 },
            peerUid = peerUid,
            isInitiator = response.optBoolean("isInitiator", false),
        )
    }

    private fun parseSnapshot(response: JSONObject): RoomSnapshot {
        val roomId = response.optString("roomId").takeIf(ROOM_ID_PATTERN::matches)
            ?: throw IOException("Backend response contained no room ID.")
        val me = currentUid()
        val speakerUid = response.optString("speakerUid").takeIf(String::isNotBlank)
        val status = when (response.optString("status")) {
            "active" -> RoomStatus.ACTIVE
            "closed" -> RoomStatus.CLOSED
            "pending" -> RoomStatus.PENDING
            else -> throw IOException("Backend returned an invalid room status.")
        }
        return RoomSnapshot(
            roomId = roomId,
            status = status,
            type = roomType(response.optString("roomType", RoomType.RANDOM.apiValue)),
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
        const val MAX_REVIEW_COMMENT_LENGTH = 300
        const val ROOM_POLL_INTERVAL_MS = 400L
        const val MAX_ROOM_POLL_DELAY_MS = 4_000L
        val ROOM_ID_PATTERN = Regex("[A-Za-z0-9_-]{4,64}")
    }
}
