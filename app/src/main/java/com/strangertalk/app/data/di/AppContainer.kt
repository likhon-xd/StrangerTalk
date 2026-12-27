package com.strangertalk.app.data.di

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.strangertalk.app.BuildConfig
import com.strangertalk.app.data.auth.FirebaseAuthRepository
import com.strangertalk.app.data.demo.DemoBackend
import com.strangertalk.app.data.presence.FirebasePresenceRepository
import com.strangertalk.app.data.rooms.FirebaseRoomRepository
import com.strangertalk.app.data.voice.FirebaseWebRtcTransport
import com.strangertalk.app.data.update.GitHubReleaseChecker
import com.strangertalk.app.domain.model.AuthState
import com.strangertalk.app.domain.repository.AuthRepository
import com.strangertalk.app.domain.repository.PresenceRepository
import com.strangertalk.app.domain.repository.RoomRepository
import com.strangertalk.app.domain.repository.VoiceTransportFactory
import com.strangertalk.app.domain.repository.UpdateChecker

/** Manual dependency container; no reflection-based DI needed for this app size. */
class AppContainer(
    context: Context,
    firebaseReady: Boolean,
) {
    val demoMode: Boolean = !firebaseReady || !BuildConfig.FIREBASE_BACKEND_ENABLED

    val authRepository: AuthRepository
    val presenceRepository: PresenceRepository
    val roomRepository: RoomRepository
    val voiceTransportFactory: VoiceTransportFactory
    val updateChecker: UpdateChecker = GitHubReleaseChecker()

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
            val database = FirebaseDatabase.getInstance()
            val firestore = FirebaseFirestore.getInstance()
            val functions = FirebaseFunctions.getInstance()

            val authRepo = FirebaseAuthRepository(auth)
            authRepository = authRepo
            presenceRepository = FirebasePresenceRepository(database)
            roomRepository = FirebaseRoomRepository(
                functions = functions,
                firestore = firestore,
                database = database,
                currentUid = { (authRepo.authState.value as? AuthState.SignedIn)?.anonymousUid },
            )
            voiceTransportFactory = VoiceTransportFactory {
                FirebaseWebRtcTransport(appContext, database, functions)
            }
        }
    }

    companion object {
        fun hasFirebaseConfig(context: Context): Boolean =
            BuildConfig.FIREBASE_BACKEND_ENABLED && FirebaseApp.getApps(context).isNotEmpty()

        fun initializeFirebase(context: Context) {
            if (!BuildConfig.FIREBASE_BACKEND_ENABLED) return
            val appCheck = FirebaseAppCheck.getInstance()
            val providerFactory = if (BuildConfig.DEBUG) {
                FirebaseAppCheckDebugProviderFactoryCompat()
            } else {
                PlayIntegrityAppCheckProviderFactory.getInstance()
            }
            appCheck.installAppCheckProviderFactory(providerFactory)
        }
    }
}

private fun FirebaseAppCheckDebugProviderFactoryCompat() =
    DebugAppCheckProviderFactory.getInstance()
