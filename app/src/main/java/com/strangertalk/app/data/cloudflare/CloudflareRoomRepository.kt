package com.strangertalk.app.data.cloudflare

import com.strangertalk.app.domain.model.EntryType
import com.strangertalk.app.domain.model.JoinRequest
import com.strangertalk.app.domain.model.ReportReason
import com.strangertalk.app.domain.model.RoomActionResult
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

class CloudflareRoomRepository(
    private val api: CloudflareApiClient,
    private val currentUid: () -> String?,
) : RoomRepository {
    override suspend fun join(request: JoinRequest): Result<RoomSession> = resultOf {
        parseSession(
            api.request(
                path = "/v1/rooms/join",
                method = "POST",
                body = JSONObject()
                    .put("code", request.code.trim().uppercase())
                    .put("entryType", request.entryType.name.lowercase()),
            ),
        )
    }

    override suspend fun joinModeratedRoom(): Result<RoomSession> = resultOf {
        parseSession(api.request("/v1/rooms/join-moderated", "POST"))
    }

    override suspend fun createInvitation(entryType: EntryType): Result<RoomSession> = resultOf {
        val response = api.request(
            path = "/v1/rooms/create",
            method = "POST",
            body = JSONObject().put("roomType", entryType.name.lowercase()),
        )
        parseSession(response).copy(inviteCode = response.optString("code").takeIf(String::isNotBlank))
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
            type = parseRoomType(response.optString("roomType")),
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
            type = parseRoomType(response.optString("roomType")),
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

    private fun parseRoomType(value: String): RoomType =
        if (value == "moderated") RoomType.MODERATED else RoomType.INVITE_ONLY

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
