package com.strangertalk.app.viewmodel

import com.strangertalk.app.domain.model.AppUpdate
import com.strangertalk.app.domain.model.AuthState
import com.strangertalk.app.domain.model.ConnectionState
import com.strangertalk.app.domain.model.OnlineCountState
import com.strangertalk.app.domain.model.ReportReason
import com.strangertalk.app.domain.model.RoomReview
import com.strangertalk.app.domain.model.RoomSession
import com.strangertalk.app.domain.model.RoomStatus
import com.strangertalk.app.domain.model.RoomType
import com.strangertalk.app.domain.model.Speaker
import com.strangertalk.app.domain.repository.UpdateChecker
import com.strangertalk.app.domain.repository.UpdateDownloadStatus
import com.strangertalk.app.domain.repository.UpdateDownloader
import com.strangertalk.app.fakes.FakeAuthRepository
import com.strangertalk.app.fakes.FakePendingReviewStore
import com.strangertalk.app.fakes.FakePresenceRepository
import com.strangertalk.app.fakes.FakeRoomRepository
import com.strangertalk.app.fakes.FakeVoiceTransportFactory
import com.strangertalk.app.fakes.FakeVoiceTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ViewModelsTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `HomeViewModel signs in anonymously and starts presence`() = runTest(dispatcher) {
        val auth = FakeAuthRepository()
        val presence = FakePresenceRepository()
        val viewModel = HomeViewModel(auth, presence, demoMode = false)

        advanceUntilIdle()
        assertEquals(AuthState.SignedIn("uid-alice"), viewModel.uiState.value.authState)
        assertEquals("uid-alice", presence.startedUid)
    }

    @Test
    fun `HomeViewModel exposes sign-in failure`() = runTest(dispatcher) {
        val auth = FakeAuthRepository().apply {
            nextResult = Result.failure(IllegalStateException("network down"))
        }
        val viewModel = HomeViewModel(auth, FakePresenceRepository(), demoMode = false)
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertTrue(state.authState is AuthState.Failed)
        assertEquals(OnlineCountState.Loading, state.onlineCount)
    }

    @Test
    fun `HomeViewModel checks GitHub releases and exposes newer version`() = runTest(dispatcher) {
        var checks = 0
        val viewModel = HomeViewModel(
            FakeAuthRepository(),
            FakePresenceRepository(),
            demoMode = false,
            updateChecker = UpdateChecker {
                checks++
                Result.success(
                    AppUpdate(
                        "9.9.9",
                        "https://github.com/likhon-oss/StrangerTalk/releases/tag/v9.9.9",
                    ),
                )
            },
        )

        advanceUntilIdle()

        assertEquals(1, checks)
        assertEquals("9.9.9", viewModel.uiState.value.update?.version)
    }

    @Test
    fun `HomeViewModel queues download and installs a ready update`() = runTest(dispatcher) {
        var queuedVersion: String? = null
        var currentStatus = UpdateDownloadStatus.DOWNLOADING
        var installedVersion: String? = null
        val update = AppUpdate(
            "9.9.9",
            "https://github.com/likhon-oss/StrangerTalk/releases/tag/v9.9.9",
            "https://github.com/likhon-oss/StrangerTalk/releases/download/v9.9.9/app-release.apk",
        )
        val downloader = object : UpdateDownloader {
            override fun enqueueIfNeeded(update: AppUpdate): Result<Boolean> {
                queuedVersion = update.version
                return Result.success(true)
            }

            override fun downloadStatus(update: AppUpdate): UpdateDownloadStatus = currentStatus

            override fun installDownloaded(update: AppUpdate): Result<Unit> {
                installedVersion = update.version
                return Result.success(Unit)
            }
        }
        val viewModel = HomeViewModel(
            authRepository = FakeAuthRepository(),
            presenceRepository = FakePresenceRepository(),
            demoMode = false,
            updateChecker = UpdateChecker { Result.success(update) },
            updateDownloader = downloader,
        )

        runCurrent()
        assertEquals("9.9.9", queuedVersion)
        assertEquals(UpdateDownloadStatus.DOWNLOADING, viewModel.uiState.value.updateDownloadStatus)

        currentStatus = UpdateDownloadStatus.READY
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(UpdateDownloadStatus.READY, viewModel.uiState.value.updateDownloadStatus)

        viewModel.installUpdate()
        runCurrent()
        assertEquals("9.9.9", installedVersion)
    }

    @Test
    fun `HomeViewModel exposes update install failure message`() = runTest(dispatcher) {
        val update = AppUpdate(
            "9.9.9",
            "https://github.com/likhon-oss/StrangerTalk/releases/tag/v9.9.9",
        )
        val viewModel = HomeViewModel(
            authRepository = FakeAuthRepository(),
            presenceRepository = FakePresenceRepository(),
            demoMode = false,
            updateChecker = UpdateChecker { Result.success(update) },
            updateDownloader = object : UpdateDownloader {
                override fun enqueueIfNeeded(update: AppUpdate) = Result.success(false)
                override fun downloadStatus(update: AppUpdate) = UpdateDownloadStatus.NONE
                override fun installDownloaded(update: AppUpdate): Result<Unit> =
                    Result.failure(IllegalStateException("Installer unavailable"))
            },
        )
        advanceUntilIdle()
        viewModel.installUpdate()
        advanceUntilIdle()
        assertEquals("Installer unavailable", viewModel.uiState.value.updateInstallMessage)
    }

    @Test
    fun `HomeViewModel submits a pending conversation review and clears it`() = runTest(dispatcher) {
        val reviews = FakePendingReviewStore().apply { add("room-1") }
        val rooms = FakeRoomRepository()
        val viewModel = HomeViewModel(
            authRepository = FakeAuthRepository(),
            presenceRepository = FakePresenceRepository(),
            demoMode = false,
            roomRepository = rooms,
            pendingReviewStore = reviews,
        )

        advanceUntilIdle()
        assertEquals("room-1", viewModel.uiState.value.pendingReviewRoomId)
        viewModel.submitPendingReview(4, "Good conversation")
        advanceUntilIdle()

        assertEquals(RoomReview("room-1", 4, "Good conversation"), rooms.submittedReview)
        assertTrue(reviews.roomIds.value.isEmpty())
        assertEquals(null, viewModel.uiState.value.pendingReviewRoomId)
    }

    @Test
    fun `MatchViewModel finds a random stranger automatically`() = runTest(dispatcher) {
        val rooms = FakeRoomRepository()
        val viewModel = MatchViewModel(rooms)
        var matchedSession: RoomSession? = null

        viewModel.findStranger { matchedSession = it }
        advanceUntilIdle()

        assertEquals(1, rooms.matchCalls)
        assertEquals(RoomType.RANDOM, matchedSession?.type)
        assertEquals("room-1", matchedSession?.roomId)
        assertFalse(viewModel.uiState.value.searching)
        assertEquals(null, viewModel.uiState.value.error)
    }

    @Test
    fun `MatchViewModel explains rate limiting`() = runTest(dispatcher) {
        val rooms = FakeRoomRepository().apply {
            matchResult = Result.failure(IllegalStateException("resource-exhausted: slow down"))
        }
        val viewModel = MatchViewModel(rooms)

        viewModel.findStranger {}
        advanceUntilIdle()

        assertEquals(
            "Too many attempts right now. Please wait a moment and try again.",
            viewModel.uiState.value.error,
        )
    }

    @Test
    fun `RoomViewModel maps states and stops transmission on leave`() = runTest(dispatcher) {
        val auth = FakeAuthRepository().apply {
            authState.value = AuthState.SignedIn("uid-alice")
        }
        val rooms = FakeRoomRepository()
        val transportFactory = FakeVoiceTransportFactory()
        val session = RoomSession("room-1", RoomType.RANDOM, 2, null, "uid-bob", true)
        val viewModel = RoomViewModel(session, auth, rooms, transportFactory)

        advanceUntilIdle()
        assertEquals("room-1", transportFactory.transport.connectedRoomId)
        assertEquals(ConnectionState.LISTENING, viewModel.uiState.value.connectionState)

        rooms.speaking.value = Speaker.STRANGER
        advanceUntilIdle()
        assertEquals(ConnectionState.REMOTE_SPEAKING, viewModel.uiState.value.connectionState)

        rooms.speaking.value = Speaker.NONE
        advanceUntilIdle()
        viewModel.onPermissionResult(true)
        viewModel.onPress()
        rooms.speaking.value = Speaker.YOU
        advanceUntilIdle()
        assertEquals(ConnectionState.TRANSMITTING, viewModel.uiState.value.connectionState)
        assertTrue(transportFactory.transport.audioTrackEnabled)

        viewModel.onRelease()
        advanceUntilIdle()
        assertFalse(transportFactory.transport.audioTrackEnabled)
        assertEquals(ConnectionState.LISTENING, viewModel.uiState.value.connectionState)

        viewModel.setReportDialogOpen(true)
        viewModel.report(ReportReason.HARASSMENT, "")
        advanceUntilIdle()
        assertEquals("room-1" to ReportReason.HARASSMENT, rooms.reportCall)
        assertFalse(viewModel.uiState.value.reportDialogOpen)

        var left = false
        viewModel.leave { left = true }
        advanceUntilIdle()
        assertTrue(left)
        assertEquals("room-1", rooms.leftRoomId)
    }

    @Test
    fun `RoomViewModel sends transient captions only after mutual consent during a talk turn`() =
        runTest(dispatcher) {
            val auth = FakeAuthRepository().apply {
                authState.value = AuthState.SignedIn("uid-alice")
            }
            val rooms = FakeRoomRepository()
            val transport = FakeVoiceTransport()
            val viewModel = RoomViewModel(
                RoomSession("room-1", RoomType.RANDOM, 2, null, "uid-bob", true),
                auth,
                rooms,
                FakeVoiceTransportFactory(transport),
            )

            advanceUntilIdle()
            viewModel.setCaptionConsent(true)
            transport.listener?.onRemoteConsentChanged(true)
            viewModel.onLocalCaption("too early", true)
            assertTrue(transport.sentCaptions.isEmpty())

            viewModel.onPermissionResult(true)
            viewModel.onPress()
            rooms.speaking.value = Speaker.YOU
            advanceUntilIdle()
            viewModel.onLocalCaption("hello", false)
            transport.listener?.onCaption("hi there", true)
            advanceUntilIdle()

            assertEquals(listOf("hello" to false), transport.sentCaptions)
            assertEquals("hello", viewModel.uiState.value.localCaption)
            assertEquals("hi there", viewModel.uiState.value.remoteCaption)

            viewModel.setCaptionConsent(false)
            advanceUntilIdle()
            assertEquals(false, transport.captionsEnabled)
            assertEquals("", viewModel.uiState.value.localCaption)
            assertEquals("", viewModel.uiState.value.remoteCaption)
            viewModel.leave {}
            advanceUntilIdle()
        }

    @Test
    fun `RoomViewModel connects when a participant joins an open room`() = runTest(dispatcher) {
        val auth = FakeAuthRepository().apply {
            authState.value = AuthState.SignedIn("uid-alice")
        }
        val rooms = FakeRoomRepository().apply {
            roomSnapshots.value = roomSnapshots.value.copy(
                status = RoomStatus.PENDING,
                participantCount = 1,
                peerUid = null,
            )
        }
        val transportFactory = FakeVoiceTransportFactory()
        val session = RoomSession("room-1", RoomType.RANDOM, 2, null, isInitiator = true)
        val viewModel = RoomViewModel(session, auth, rooms, transportFactory)

        advanceUntilIdle()
        assertEquals(null, transportFactory.transport.connectedRoomId)
        assertEquals(ConnectionState.WAITING_FOR_PARTICIPANT, viewModel.uiState.value.connectionState)

        rooms.roomSnapshots.value = rooms.roomSnapshots.value.copy(
            status = RoomStatus.ACTIVE,
            participantCount = 2,
            peerUid = "uid-guest",
        )
        advanceUntilIdle()

        assertEquals("room-1", transportFactory.transport.connectedRoomId)
        assertEquals("uid-guest", transportFactory.transport.connectedPeerUid)
        assertEquals(true, transportFactory.transport.connectedAsInitiator)
        viewModel.leave {}
        advanceUntilIdle()
        assertTrue(transportFactory.transport.disconnected)
    }

    @Test
    fun `RoomViewModel prompts for review only after a known peer leaves`() = runTest(dispatcher) {
        val auth = FakeAuthRepository().apply {
            authState.value = AuthState.SignedIn("uid-alice")
        }
        val rooms = FakeRoomRepository().apply {
            roomSnapshots.value = roomSnapshots.value.copy(
                status = RoomStatus.PENDING,
                participantCount = 1,
                peerUid = null,
            )
        }
        val pendingReviews = FakePendingReviewStore()
        val session = RoomSession("room-1", RoomType.RANDOM, 2, null)
        val viewModel = RoomViewModel(
            session,
            auth,
            rooms,
            FakeVoiceTransportFactory(),
            pendingReviews,
        )

        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.strangerLeft)

        rooms.roomSnapshots.value = rooms.roomSnapshots.value.copy(
            status = RoomStatus.ACTIVE,
            participantCount = 2,
            peerUid = "uid-bob",
        )
        advanceUntilIdle()
        rooms.roomSnapshots.value = rooms.roomSnapshots.value.copy(
            status = RoomStatus.CLOSED,
            participantCount = 0,
            peerUid = null,
        )
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.strangerLeft)
        assertTrue(viewModel.uiState.value.reviewPromptOpen)
        assertEquals(listOf("room-1"), pendingReviews.roomIds.value)

        viewModel.openReviewForm()
        viewModel.submitReview(5, null)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.reviewSubmitted)
        assertTrue(pendingReviews.roomIds.value.isEmpty())
    }

    @Test
    fun `RoomViewModel shows and submits a review pending from an earlier session`() = runTest(dispatcher) {
        val auth = FakeAuthRepository().apply {
            authState.value = AuthState.SignedIn("uid-alice")
        }
        val rooms = FakeRoomRepository()
        val pendingReviews = FakePendingReviewStore().apply { add("old-room") }
        val session = RoomSession("new-room", RoomType.RANDOM, 2, null, "uid-bob", true)
        val viewModel = RoomViewModel(
            session,
            auth,
            rooms,
            FakeVoiceTransportFactory(),
            pendingReviews,
        )

        advanceUntilIdle()
        assertEquals("old-room", viewModel.uiState.value.pendingReviewRoomId)

        viewModel.openReviewForm()
        viewModel.submitReview(4, "Nice chat")
        advanceUntilIdle()

        assertEquals(RoomReview("old-room", 4, "Nice chat"), rooms.submittedReview)
        assertTrue(pendingReviews.roomIds.value.isEmpty())
    }

    @Test
    fun `RoomViewModel offers review when the user leaves an active conversation`() = runTest(dispatcher) {
        val auth = FakeAuthRepository().apply {
            authState.value = AuthState.SignedIn("uid-alice")
        }
        val rooms = FakeRoomRepository()
        val pendingReviews = FakePendingReviewStore()
        val session = RoomSession("room-1", RoomType.RANDOM, 2, null, "uid-bob", true)
        val viewModel = RoomViewModel(
            session,
            auth,
            rooms,
            FakeVoiceTransportFactory(),
            pendingReviews,
        )
        advanceUntilIdle()

        viewModel.leave {}
        advanceUntilIdle()

        assertEquals(listOf("room-1"), pendingReviews.roomIds.value)
    }
}
