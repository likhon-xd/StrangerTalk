package com.strangertalk.app.ui.room

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume

internal class OnDeviceCaptionRecognizer(
    context: Context,
    private val onCaption: (String, Boolean) -> Unit,
    private val onFailure: () -> Unit,
) {
    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var active = false
    private var activeLanguage = Locale.getDefault().toLanguageTag()

    suspend fun isSupported(language: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            checkLanguageSupport(language)
        } else {
            true
        }
    }

    fun start(language: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || active) return
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)) {
            onFailure()
            return
        }
        try {
            active = true
            activeLanguage = language
            recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext).apply {
                setRecognitionListener(listener)
                startListening(recognitionIntent(language))
            }
        } catch (_: Exception) {
            stop()
            onFailure()
        }
    }

    fun stop() {
        active = false
        handler.removeCallbacks(restartRecognition)
        recognizer?.destroy()
        recognizer = null
    }

    private val restartRecognition = Runnable {
        if (active) {
            try {
                recognizer?.startListening(recognitionIntent(activeLanguage))
            } catch (_: Exception) {
                stop()
                onFailure()
            }
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onError(error: Int) {
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                -> if (active) handler.postDelayed(restartRecognition, RESTART_DELAY_MS)
                else -> {
                    stop()
                    onFailure()
                }
            }
        }

        override fun onResults(results: Bundle?) {
            results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.let { onCaption(it, true) }
            if (active) handler.postDelayed(restartRecognition, RESTART_DELAY_MS)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.let { onCaption(it, false) }
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun checkLanguageSupport(language: String): Boolean =
        suspendCancellableCoroutine { continuation ->
            val executor = ContextCompat.getMainExecutor(appContext)
            try {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext).also { checker ->
                    val request = recognitionIntent(language)
                    checker.checkRecognitionSupport(
                        request,
                        executor,
                        object : RecognitionSupportCallback {
                            override fun onSupportResult(support: RecognitionSupport) {
                                checker.destroy()
                                if (continuation.isActive) {
                                    val requested = Locale.forLanguageTag(language)
                                    continuation.resume(
                                        support.installedOnDeviceLanguages.any { tag ->
                                            val installed = Locale.forLanguageTag(tag)
                                            tag.equals(language, ignoreCase = true) ||
                                                installed.toLanguageTag().equals(requested.toLanguageTag(), ignoreCase = true)
                                        },
                                    )
                                }
                            }

                            override fun onError(error: Int) {
                                checker.destroy()
                                if (continuation.isActive) continuation.resume(false)
                            }
                        },
                    )
                    continuation.invokeOnCancellation { checker.destroy() }
                }
            } catch (_: Exception) {
                if (continuation.isActive) continuation.resume(false)
            }
        }

    private fun recognitionIntent(language: String): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }

    private companion object {
        const val RESTART_DELAY_MS = 250L
    }
}

internal object CaptionConsentGate {
    fun shouldRecognize(localConsent: Boolean, remoteConsent: Boolean, transmitting: Boolean): Boolean =
        localConsent && remoteConsent && transmitting
}
