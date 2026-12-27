package com.strangertalk.app.domain.model

/** Who currently holds the server-authorized speaking turn. */
enum class Speaker { NONE, YOU, STRANGER }

enum class ConnectionState {
    IDLE,
    CONNECTING,
    WAITING_FOR_PARTICIPANT,
    LISTENING,
    TRANSMITTING,
    REMOTE_SPEAKING,
    RECONNECTING,
    DISCONNECTED,
}

enum class ReportReason(val code: String, val label: String) {
    HARASSMENT("harassment", "Harassment or bullying"),
    HATE_SPEECH("hate_speech", "Hate speech"),
    THREATS("threats", "Threats or safety concern"),
    INAPPROPRIATE("inappropriate", "Inappropriate content"),
    OTHER("other", "Something else"),
}

enum class ReviewRating { ONE, TWO, THREE, FOUR, FIVE }

enum class RoomType(val apiValue: String) {
    INVITE_ONLY("invite_only"),
    MODERATED("moderated"),
}

enum class EntryType(val roomType: RoomType) {
    INVITE_ONLY(RoomType.INVITE_ONLY),
    MODERATED(RoomType.MODERATED),
}

data class JoinRequest(
    val code: String,
    val entryType: EntryType,
)

/** Only aggregate information. No names, UIDs, profiles, or locations are exposed. */
data class RoomSnapshot(
    val roomId: String,
    val status: RoomStatus,
    val type: RoomType,
    val participantCount: Int,
    val capacity: Int,
    val speaker: Speaker,
    val peerUid: String? = null,
)

data class RoomSession(
    val roomId: String,
    val type: RoomType,
    val capacity: Int,
    val expiresAtMillis: Long?,
    val peerUid: String? = null,
    val isInitiator: Boolean = false,
    val inviteCode: String? = null,
)

data class AppUpdate(
    val version: String,
    val releaseUrl: String,
    val apkUrl: String? = null,
)

data class RoomReview(
    val roomId: String,
    val rating: Int,
    val comment: String?,
)

sealed interface AuthState {
    data object Unknown : AuthState
    data object SigningIn : AuthState
    data class SignedIn(val anonymousUid: String) : AuthState
    data class Failed(val message: String) : AuthState
}

sealed interface OnlineCountState {
    data object Loading : OnlineCountState
    data class Available(val count: Int) : OnlineCountState
    data object Unavailable : OnlineCountState
}

sealed interface RoomActionResult {
    data object Success : RoomActionResult
    data class Failure(val message: String) : RoomActionResult
}

enum class RoomStatus { PENDING, ACTIVE, CLOSED }
