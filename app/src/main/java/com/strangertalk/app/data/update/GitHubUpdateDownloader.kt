package com.strangertalk.app.data.update

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import com.strangertalk.app.domain.model.AppUpdate
import com.strangertalk.app.domain.repository.UpdateDownloader

class GitHubUpdateDownloader(context: Context) : UpdateDownloader {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    override fun enqueueIfNeeded(update: AppUpdate): Result<Boolean> {
        val apkUrl = update.apkUrl?.takeIf { it.startsWith(GitHubReleaseChecker.APK_DOWNLOAD_PREFIX) }
            ?: return Result.failure(IllegalArgumentException("The GitHub release has no trusted APK download URL."))
        val manager = appContext.getSystemService(DownloadManager::class.java)
            ?: return Result.failure(IllegalStateException("Android's download service is unavailable."))

        return try {
            if (hasActiveDownload(manager, update.version)) return Result.success(true)
            val request = DownloadManager.Request(Uri.parse(apkUrl))
                .setTitle("StrangerTalk ${update.version}")
                .setDescription("Downloading update over an unmetered connection")
                .setMimeType(APK_MIME_TYPE)
                .setAllowedOverMetered(false)
                .setAllowedOverRoaming(false)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(
                    appContext,
                    Environment.DIRECTORY_DOWNLOADS,
                    "StrangerTalk-${update.version}.apk",
                )
            val downloadId = manager.enqueue(request)
            preferences.edit()
                .putString(KEY_VERSION, update.version)
                .putLong(KEY_DOWNLOAD_ID, downloadId)
                .apply()
            Result.success(true)
        } catch (error: IllegalArgumentException) {
            Result.failure(error)
        } catch (error: SecurityException) {
            Result.failure(error)
        } catch (error: IllegalStateException) {
            Result.failure(error)
        }
    }

    private fun hasActiveDownload(manager: DownloadManager, version: String): Boolean {
        if (preferences.getString(KEY_VERSION, null) != version) return false
        val downloadId = preferences.getLong(KEY_DOWNLOAD_ID, INVALID_DOWNLOAD_ID)
        if (downloadId == INVALID_DOWNLOAD_ID) return false

        val stillRelevant = manager.query(DownloadManager.Query().setFilterById(downloadId)).use { cursor ->
            cursor.moveToFirst() &&
                cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) !=
                DownloadManager.STATUS_FAILED
        }
        if (!stillRelevant) {
            preferences.edit().remove(KEY_VERSION).remove(KEY_DOWNLOAD_ID).apply()
        }
        return stillRelevant
    }

    private companion object {
        const val PREFERENCES_NAME = "github_update_download"
        const val KEY_VERSION = "version"
        const val KEY_DOWNLOAD_ID = "download_id"
        const val INVALID_DOWNLOAD_ID = -1L
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    }
}
