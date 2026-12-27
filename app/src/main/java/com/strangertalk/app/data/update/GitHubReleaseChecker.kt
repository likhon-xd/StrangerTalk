package com.strangertalk.app.data.update

import com.strangertalk.app.BuildConfig
import com.strangertalk.app.domain.model.AppUpdate
import com.strangertalk.app.domain.repository.UpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class GitHubReleaseChecker : UpdateChecker {
    override suspend fun checkForUpdate(): Result<AppUpdate?> = withContext(Dispatchers.IO) {
        try {
            Result.success(fetchLatestUpdate())
        } catch (error: IOException) {
            Result.failure(error)
        } catch (error: JSONException) {
            Result.failure(error)
        }
    }

    private fun fetchLatestUpdate(): AppUpdate? {
        val connection = URL(RELEASES_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "StrangerTalk-Android")
        return try {
            if (connection.responseCode !in 200..299) {
                throw IOException("GitHub release check returned HTTP ${connection.responseCode}")
            }
            val releases = JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
            (0 until releases.length())
                .mapNotNull { index -> releases.optJSONObject(index)?.toCandidate() }
                .filter { compareVersions(it.version, BuildConfig.VERSION_NAME) > 0 }
                .maxWithOrNull { left, right -> compareVersions(left.version, right.version) }
                ?.let { AppUpdate(it.version, it.releaseUrl, it.apkUrl) }
        } finally {
            connection.disconnect()
        }
    }

    private fun org.json.JSONObject.toCandidate(): ReleaseCandidate? {
        if (optBoolean("draft", true)) return null
        val tag = optString("tag_name")
        val url = optString("html_url")
        val assets = optJSONArray("assets") ?: return null
        val apkUrl = (0 until assets.length())
            .mapNotNull { assets.optJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
            ?.optString("browser_download_url")
            ?.takeIf { it.startsWith(APK_DOWNLOAD_PREFIX) }
            ?: return null
        if (!url.startsWith(RELEASE_PAGE_PREFIX)) return null
        val version = tag.removePrefix("v")
        if (!version.matches(VERSION_PATTERN)) return null
        return ReleaseCandidate(version, url, apkUrl)
    }

    private data class ReleaseCandidate(val version: String, val releaseUrl: String, val apkUrl: String)

    private fun compareVersions(left: String, right: String): Int {
        val leftParts = left.split('-', limit = 2)
        val rightParts = right.split('-', limit = 2)
        val leftNumbers = leftParts.first().split('.').map(String::toInt)
        val rightNumbers = rightParts.first().split('.').map(String::toInt)
        for (index in 0..2) {
            val comparison = leftNumbers[index].compareTo(rightNumbers[index])
            if (comparison != 0) return comparison
        }
        val leftPreRelease = leftParts.getOrNull(1)
        val rightPreRelease = rightParts.getOrNull(1)
        if (leftPreRelease == null || rightPreRelease == null) {
            return when {
                leftPreRelease == rightPreRelease -> 0
                leftPreRelease == null -> 1
                else -> -1
            }
        }
        return compareIdentifiers(leftPreRelease, rightPreRelease)
    }

    private fun compareIdentifiers(left: String, right: String): Int {
        val leftParts = left.split('.')
        val rightParts = right.split('.')
        for (index in 0 until minOf(leftParts.size, rightParts.size)) {
            val leftPart = leftParts[index]
            val rightPart = rightParts[index]
            val leftNumber = leftPart.toIntOrNull()
            val rightNumber = rightPart.toIntOrNull()
            val comparison = when {
                leftNumber != null && rightNumber != null -> leftNumber.compareTo(rightNumber)
                leftNumber != null -> -1
                rightNumber != null -> 1
                else -> leftPart.compareTo(rightPart)
            }
            if (comparison != 0) return comparison
        }
        return leftParts.size.compareTo(rightParts.size)
    }

    companion object {
        const val RELEASES_URL = "https://api.github.com/repos/likhon-oss/StrangerTalk/releases?per_page=10"
        const val RELEASE_PAGE_PREFIX = "https://github.com/likhon-oss/StrangerTalk/releases/tag/"
        const val APK_DOWNLOAD_PREFIX = "https://github.com/likhon-oss/StrangerTalk/releases/download/"
        const val TIMEOUT_MS = 8_000
        private val VERSION_PATTERN = Regex("""\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?""")
    }
}
