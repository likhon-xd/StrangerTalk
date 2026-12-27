package com.strangertalk.app.data.update

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import com.strangertalk.app.domain.model.AppUpdate
import com.strangertalk.app.domain.repository.UpdateDownloadStatus
import com.strangertalk.app.domain.repository.UpdateDownloader
import java.io.File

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
                    apkFileName(update.version),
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

    override fun downloadStatus(update: AppUpdate): UpdateDownloadStatus {
        val downloadId = storedDownloadId(update.version) ?: return UpdateDownloadStatus.NONE
        val manager = appContext.getSystemService(DownloadManager::class.java)
            ?: return UpdateDownloadStatus.FAILED
        return try {
            manager.query(DownloadManager.Query().setFilterById(downloadId)).use { cursor ->
                if (!cursor.moveToFirst()) {
                    clearStoredDownload()
                    return UpdateDownloadStatus.NONE
                }
                val status = cursor.getInt(
                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS),
                )
                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        if (downloadedApkFile(update.version) != null) {
                            UpdateDownloadStatus.READY
                        } else {
                            clearStoredDownload()
                            UpdateDownloadStatus.FAILED
                        }
                    }
                    DownloadManager.STATUS_FAILED -> {
                        clearStoredDownload()
                        UpdateDownloadStatus.FAILED
                    }
                    DownloadManager.STATUS_PENDING,
                    DownloadManager.STATUS_RUNNING,
                    DownloadManager.STATUS_PAUSED,
                    -> UpdateDownloadStatus.DOWNLOADING
                    else -> UpdateDownloadStatus.DOWNLOADING
                }
            }
        } catch (_: SecurityException) {
            UpdateDownloadStatus.FAILED
        } catch (_: IllegalArgumentException) {
            clearStoredDownload()
            UpdateDownloadStatus.NONE
        }
    }

    override fun installDownloaded(update: AppUpdate): Result<Unit> {
        if (downloadStatus(update) != UpdateDownloadStatus.READY) {
            return Result.failure(IllegalStateException("The update is not ready to install yet."))
        }
        val apkFile = downloadedApkFile(update.version)
            ?: return Result.failure(IllegalStateException("The downloaded update file is missing."))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !appContext.packageManager.canRequestPackageInstalls()
        ) {
            return try {
                val settingsIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${appContext.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(settingsIntent)
                Result.failure(
                    IllegalStateException(
                        "Allow StrangerTalk to install unknown apps, then tap Install update again.",
                    ),
                )
            } catch (_: ActivityNotFoundException) {
                Result.failure(IllegalStateException("This device does not allow app installation."))
            }
        }

        return try {
            val apkUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                apkFile,
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, APK_MIME_TYPE)
                clipData = ClipData.newRawUri("StrangerTalk update", apkUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(installIntent)
            Result.success(Unit)
        } catch (error: ActivityNotFoundException) {
            Result.failure(
                IllegalStateException("No package installer is available on this device.", error),
            )
        } catch (error: SecurityException) {
            Result.failure(
                IllegalStateException("Android did not allow opening the update installer.", error),
            )
        } catch (error: IllegalArgumentException) {
            Result.failure(
                IllegalStateException("The downloaded update file could not be shared with the installer.", error),
            )
        }
    }

    private fun hasActiveDownload(manager: DownloadManager, version: String): Boolean {
        val downloadId = storedDownloadId(version) ?: return false
        val stillRelevant = try {
            manager.query(DownloadManager.Query().setFilterById(downloadId)).use { cursor ->
                if (!cursor.moveToFirst()) return@use false
                when (cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                    DownloadManager.STATUS_FAILED -> false
                    DownloadManager.STATUS_SUCCESSFUL -> downloadedApkFile(version) != null
                    else -> true
                }
            }
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
        if (!stillRelevant) clearStoredDownload()
        return stillRelevant
    }

    private fun storedDownloadId(version: String): Long? {
        if (preferences.getString(KEY_VERSION, null) != version) return null
        val downloadId = preferences.getLong(KEY_DOWNLOAD_ID, INVALID_DOWNLOAD_ID)
        return downloadId.takeIf { it != INVALID_DOWNLOAD_ID }
    }

    private fun downloadedApkFile(version: String): File? {
        val directory = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return null
        return File(directory, apkFileName(version)).takeIf { it.isFile && it.length() > 0L }
    }

    private fun clearStoredDownload() {
        preferences.edit().remove(KEY_VERSION).remove(KEY_DOWNLOAD_ID).apply()
    }

    private fun apkFileName(version: String): String {
        val safeVersion = version.replace(Regex("[^0-9A-Za-z._-]"), "_")
        return "StrangerTalk-${safeVersion}.apk"
    }

    private companion object {
        const val PREFERENCES_NAME = "github_update_download"
        const val KEY_VERSION = "version"
        const val KEY_DOWNLOAD_ID = "download_id"
        const val INVALID_DOWNLOAD_ID = -1L
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    }
}
