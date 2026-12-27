package com.strangertalk.app.data.di

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.strangertalk.app.BuildConfig
import com.strangertalk.app.data.auth.FirebaseAuthRepository
import com.strangertalk.app.data.cloudflare.CloudflareApiClient
import com.strangertalk.app.data.cloudflare.CloudflarePresenceRepository
import com.strangertalk.app.data.cloudflare.CloudflareRoomRepository
import com.strangertalk.app.data.demo.DemoBackend
import com.strangertalk.app.data.review.PendingReviewPreferences
import com.strangertalk.app.data.voice.CloudflareWebRtcTransport
import com.strangertalk.app.data.update.GitHubReleaseChecker
import com.strangertalk.app.data.update.GitHubUpdateDownloader
import com.strangertalk.app.domain.model.AuthState
import com.strangertalk.app.domain.repository.AuthRepository
import com.strangertalk.app.domain.repository.PresenceRepository
import com.strangertalk.app.domain.repository.RoomRepository
import com.strangertalk.app.domain.repository.VoiceTransportFactory
import com.strangertalk.app.domain.repository.UpdateChecker
import com.strangertalk.app.domain.repository.UpdateDownloader
import com.strangertalk.app.domain.repository.PendingReviewStore

/** Manual dependency container; no reflection-based DI needed for this app size. */
class AppContainer(
    context: Context,
    firebaseReady: Boolean,
) {
    val demoMode: Boolean = !firebaseReady || !BuildConfig.FIREBASE_CONFIGURED

    val authRepository: AuthRepository
    val presenceRepository: PresenceRepository
    val roomRepository: RoomRepository
    val voiceTransportFactory: VoiceTransportFactory
    val updateChecker: UpdateChecker = GitHubReleaseChecker()
    val updateDownloader: UpdateDownloader = GitHubUpdateDownloader(context)
    val pendingReviewStore: PendingReviewStore = PendingReviewPreferences(context)

    init {
        if (demoMode) {
            val demo = DemoBackend()
            authRepository = demo
            presenceRepository = demo
            roomRepository = demo
            voiceTransportFactory = VoiceTransportFactory { demo.createTransport() }
        } else {
            val appContext = context.applicationContext
            val auth = FirebaseAuth.getInstance()
            val authRepo = FirebaseAuthRepository(auth)
            val api = CloudflareApiClient(BuildConfig.WORKER_API_URL, auth)
            authRepository = authRepo
            presenceRepository = CloudflarePresenceRepository(api)
            roomRepository = CloudflareRoomRepository(
                api = api,
                currentUid = { (authRepo.authState.value as? AuthState.SignedIn)?.anonymousUid },
            )
            voiceTransportFactory = VoiceTransportFactory {
                CloudflareWebRtcTransport(appContext, api)
            }
        }
    }

    companion object {
        fun hasFirebaseConfig(context: Context): Boolean =
            BuildConfig.FIREBASE_CONFIGURED && FirebaseApp.getApps(context).isNotEmpty()
    }
}
