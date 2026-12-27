package com.strangertalk.app.viewmodel

import com.strangertalk.app.domain.model.AuthState
import com.strangertalk.app.domain.model.AppUpdate
import com.strangertalk.app.domain.model.ConnectionState
import com.strangertalk.app.domain.model.EntryType
import com.strangertalk.app.domain.model.OnlineCountState
import com.strangertalk.app.domain.model.ReportReason
import com.strangertalk.app.domain.model.RoomSession
import com.strangertalk.app.domain.model.RoomType
import com.strangertalk.app.domain.model.RoomStatus
import com.strangertalk.app.domain.model.Speaker
import com.strangertalk.app.fakes.FakeAuthRepository
import com.strangertalk.app.fakes.FakePresenceRepository
import com.strangertalk.app.fakes.FakePendingReviewStore
import com.strangertalk.app.fakes.FakeRoomRepository
import com.strangertalk.app.fakes.FakeVoiceTransportFactory
import com.strangertalk.app.domain.repository.UpdateChecker
import com.strangertalk.app.domain.repository.UpdateDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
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

        viewModel.resetSession()
        advanceUntilIdle()
        assertEquals(1, auth.sessionResets)
        assertEquals("uid-alice", presence.startedUid)
    }

    @Test
    fun `HomeViewModel exposes sign-in failure`() = runTest(dispatcher) {
        val auth = FakeAuthRepository().apply {
            nextResult = Result.failure(IllegalStateException("network down"))
        }
        val presence = FakePresenceRepository()
        val viewModel = HomeViewModel(auth, presence, demoMode = false)
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertTrue(state.authState is AuthState.Failed)
        assertEquals(null, presence.startedUid)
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
                Result.success(AppUpdate("9.9.9", "https://github.com/likhon-oss/StrangerTalk/releases/tag/v9.9.9"))
            },
        )

        advanceUntilIdle()

        assertEquals(1, checks)
        assertEquals("9.9.9", viewModel.uiState.value.update?.version)
    }

    @Test
    fun `HomeViewModel queues newer APK for download`() = runTest(dispatcher) {
        var queuedVersion: String? = null
        val viewModel = HomeViewModel(
            authRepository = FakeAuthRepository(),
            presenceRepository = FakePresenceRepository(),
            demoMode = false,
            updateChecker = UpdateChecker {
                Result.success(
                    AppUpdate(
                        "9.9.9",
                        "https://github.com/likhon-oss/StrangerTalk/releases/tag/v9.9.9",
                        "https://github.com/likhon-oss/StrangerTalk/releases/download/v9.9.9/app.apk",
                    ),
                )
            },
            updateDownloader = UpdateDownloader { update ->
                queuedVersion = update.version
                Result.success(true)
            },
        )

        advanceUntilIdle()

        assertEquals("9.9.9", queuedVersion)
        assertTrue(viewModel.uiState.value.updateDownloadQueued)
        assertFalse(viewModel.uiState.value.updateDownloadFailed)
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

        assertEquals(4, rooms.submittedReview?.rating)
        assertEquals("Good conversation", rooms.submittedReview?.comment)
        assertTrue(reviews.roomIds.value.isEmpty())
        assertEquals(null, viewModel.uiState.value.pendingReviewRoomId)
    }

    @Test
    fun `JoinRoomViewModel validates code and passes entry type`() = runTest(dispatcher) {
        val rooms = FakeRoomRepository()
        val viewModel = JoinRoomViewModel(rooms)
        var joinedSession: RoomSession? = null

        viewModel.setCode("abc")
        viewModel.join { joinedSession = it }
        assertEquals("Enter the 4+ character code from your host or moderator.", viewModel.uiState.value.error)
        assertEquals(null, rooms.lastJoinRequest)

        viewModel.setEntryType(EntryType.MODERATED)
        viewModel.setCode("hello42")
        viewModel.join { joinedSession = it }
        advanceUntilIdle()
        assertEquals("HELLO42", rooms.lastJoinRequest?.code)
        assertEquals(EntryType.MODERATED, rooms.lastJoinRequest?.entryType)
        assertEquals("room-1", joinedSession?.roomId)
    }

    @Test
    fun `JoinRoomViewModel automatically joins a moderated room`() = runTest(dispatcher) {
        val rooms = FakeRoomRepository()
        val viewModel = JoinRoomViewModel(rooms)
        var joinedSession: RoomSession? = null

        viewModel.joinModerated { joinedSession = it }
        advanceUntilIdle()

        assertEquals(1, rooms.moderatedJoinCalls)
        assertEquals(RoomType.MODERATED, joinedSession?.type)
        assertEquals("moderated-1", joinedSession?.roomId)
    }

    @Test
    fun `JoinRoomViewModel explains when no moderated rooms are available`() = runTest(dispatcher) {
        val rooms = FakeRoomRepository().apply {
            moderatedJoinResult = Result.failure(IllegalStateException("not-found"))
        }
        val viewModel = JoinRoomViewModel(rooms)

        viewModel.joinModerated {}
        advanceUntilIdle()

        assertEquals(
            "No moderator-hosted room is available. Guests can join rooms opened by an approved moderator; try again later or use an invite.",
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
        val session = RoomSession("room-1", com.strangertalk.app.domain.model.RoomType.INVITE_ONLY, 2, null, "uid-bob", true)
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
    fun `RoomViewModel connects when a participant joins an open room`() = runTest(dispatcher) {
        val auth = FakeAuthRepository().apply {
            authState.value = AuthState.SignedIn("uid-moderator")
        }
        val rooms = FakeRoomRepository().apply {
            roomSnapshots.value = roomSnapshots.value.copy(
                status = com.strangertalk.app.domain.model.RoomStatus.PENDING,
                participantCount = 1,
                peerUid = null,
            )
        }
        val transportFactory = FakeVoiceTransportFactory()
        val session = RoomSession("room-1", RoomType.MODERATED, 2, null, isInitiator = true)
        val viewModel = RoomViewModel(session, auth, rooms, transportFactory)

        advanceUntilIdle()
        assertEquals(null, transportFactory.transport.connectedRoomId)
        assertEquals(ConnectionState.WAITING_FOR_PARTICIPANT, viewModel.uiState.value.connectionState)

        rooms.roomSnapshots.value = rooms.roomSnapshots.value.copy(
            status = com.strangertalk.app.domain.model.RoomStatus.ACTIVE,
            participantCount = 2,
            peerUid = "uid-guest",
        )
        advanceUntilIdle()

        assertEquals("room-1", transportFactory.transport.connectedRoomId)
        assertEquals("uid-guest", transportFactory.transport.connectedPeerUid)
        assertEquals(false, transportFactory.transport.connectedAsInitiator)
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
        val session = RoomSession("room-1", RoomType.MODERATED, 2, null)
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
            status = RoomStatus.PENDING,
            participantCount = 1,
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
}
