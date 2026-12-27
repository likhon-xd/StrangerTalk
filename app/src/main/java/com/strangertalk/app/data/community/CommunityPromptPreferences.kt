package com.strangertalk.app.data.community

import android.content.Context
import java.time.LocalDate

class CommunityPromptPreferences(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE,
    )

    fun markShownIfDue(today: LocalDate = LocalDate.now()): Boolean {
        val date = today.toString()
        if (preferences.getString(KEY_LAST_SHOWN_DATE, null) == date) return false
        preferences.edit().putString(KEY_LAST_SHOWN_DATE, date).apply()
        return true
    }

    companion object {
        const val PREFERENCES_NAME = "community_prompt"
        private const val KEY_LAST_SHOWN_DATE = "last_shown_date"
    }
}
