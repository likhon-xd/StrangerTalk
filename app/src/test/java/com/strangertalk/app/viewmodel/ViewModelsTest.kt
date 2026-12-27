package com.strangertalk.app.viewmodel

import com.strangertalk.app.domain.model.AuthState
import com.strangertalk.app.domain.model.ConnectionState
import com.strangertalk.app.domain.model.EntryType
import com.strangertalk.app.domain.model.OnlineCountState
import com.strangertalk.app.domain.model.ReportReason
import com.strangertalk.app.domain.model.RoomSession
import com.strangertalk.app.domain.model.Speaker
import com.strangertalk.app.fakes.FakeAuthRepository
import com.strangertalk.app.fakes.FakePresenceRepository
import com.strangertalk.app.fakes.FakeRoomRepository
import com.strangertalk.app.fakes.FakeVoiceTransportFactory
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
        assertTrue(transportFactory.transport.transmissionEnabled)

        viewModel.onRelease()
        advanceUntilIdle()
        assertFalse(transportFactory.transport.transmissionEnabled)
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
        assertTrue(transportFactory.transport.disconnected)
    }
}
