package com.strangertalk.app.data.review

import android.content.Context
import android.util.Log
import com.strangertalk.app.domain.repository.PendingReviewStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONException

class PendingReviewPreferences(context: Context) : PendingReviewStore {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE,
    )
    private val lock = Any()
    private val _roomIds = MutableStateFlow(readRoomIds())
    override val roomIds: StateFlow<List<String>> = _roomIds

    override fun add(roomId: String) {
        synchronized(lock) {
            writeRoomIds((_roomIds.value + roomId).distinct())
        }
    }

    override fun remove(roomId: String) {
        synchronized(lock) {
            writeRoomIds(_roomIds.value.filterNot { it == roomId })
        }
    }

    private fun readRoomIds(): List<String> {
        val value = preferences.getString(KEY_ROOM_IDS, null) ?: return emptyList()
        return try {
            val array = JSONArray(value)
            (0 until array.length())
                .mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
                .distinct()
        } catch (error: JSONException) {
            Log.w(TAG, "Ignoring invalid saved review-session list.", error)
            emptyList()
        }
    }

    private fun writeRoomIds(roomIds: List<String>) {
        preferences.edit().putString(KEY_ROOM_IDS, JSONArray(roomIds).toString()).apply()
        _roomIds.value = roomIds
    }

    private companion object {
        const val PREFERENCES_NAME = "pending_session_reviews"
        const val KEY_ROOM_IDS = "room_ids"
        const val TAG = "PendingReviewPrefs"
    }
}
