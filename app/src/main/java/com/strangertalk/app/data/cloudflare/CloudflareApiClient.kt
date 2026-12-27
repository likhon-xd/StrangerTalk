package com.strangertalk.app.data.cloudflare

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers

class CloudflareApiClient(
    private val baseUrl: String,
    private val auth: FirebaseAuth,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build(),
) {
    suspend fun request(
        path: String,
        method: String = "GET",
        body: JSONObject? = null,
    ): JSONObject = withContext(Dispatchers.IO) {
        val token = idToken()
        val requestBuilder = Request.Builder()
            .url(apiUrl(path))
            .header("Authorization", "Bearer $token")
        when (method) {
            "GET", "DELETE" -> requestBuilder.method(method, null)
            else -> requestBuilder.method(
                method,
                (body ?: JSONObject()).toString().toRequestBody(JSON_MEDIA_TYPE),
            )
        }

        client.newCall(requestBuilder.build()).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()
            val json = responseBody.takeIf(String::isNotBlank)?.let(::JSONObject) ?: JSONObject()
            if (!response.isSuccessful) {
                val error = json.optJSONObject("error")
                val code = error?.optString("code").orEmpty()
                val message = error?.optString("message").orEmpty()
                throw IOException(listOf(code, message).filter(String::isNotBlank).joinToString(": ")
                    .ifBlank { "Backend request failed with HTTP ${response.code}" })
            }
            json
        }
    }

    suspend fun openSignalSocket(
        roomId: String,
        onEvent: (JSONObject) -> Unit,
        onFailure: (Throwable) -> Unit,
    ): WebSocket {
        val token = idToken()
        val httpUrl = apiUrl("/v1/rooms/$roomId/signal").toHttpUrlOrNull()
            ?: throw IOException("Worker URL is invalid.")
        val socketUrl = httpUrl.newBuilder()
            .scheme(if (httpUrl.isHttps) "wss" else "ws")
            .build()
        val request = Request.Builder()
            .url(socketUrl)
            .header("Authorization", "Bearer $token")
            .build()

        return suspendCancellableCoroutine { continuation ->
            val listener = object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (continuation.isActive) continuation.resume(webSocket) else webSocket.cancel()
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    try {
                        onEvent(JSONObject(text))
                    } catch (error: Exception) {
                        onFailure(error)
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(IOException("Signaling connection failed.", t))
                    } else {
                        onFailure(t)
                    }
                }
            }
            val socket = client.newWebSocket(request, listener)
            continuation.invokeOnCancellation { socket.cancel() }
        }
    }

    private suspend fun idToken(): String {
        val user = auth.currentUser ?: throw IOException("Anonymous session is not available.")
        return user.getIdToken(false).await().token
            ?: throw IOException("Firebase did not return an ID token.")
    }

    private fun apiUrl(path: String): String {
        if (baseUrl.isBlank()) {
            throw IOException("Cloudflare Worker URL is not configured. Set strangertalk.workerUrl.")
        }
        if (!baseUrl.startsWith("https://")) {
            throw IOException("Cloudflare Worker URL must use HTTPS.")
        }
        return "${baseUrl.trimEnd('/')}$path"
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
