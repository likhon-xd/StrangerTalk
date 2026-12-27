package com.strangertalk.app.domain.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PushToTalkControllerTest {
    private val events = mutableListOf<String>()
    private val controller = PushToTalkController(object : PushToTalkController.Listener {
        override fun onPermissionNeeded() { events.add("permission") }
        override fun onTransmissionChange(transmitting: Boolean) {
            events.add("transmit:$transmitting")
        }
        override fun onTurnRequest(granted: Boolean) { events.add("turn:$granted") }
    })

    private fun openLocalGates() {
        controller.setConnected(true)
        controller.setPermissionGranted(true)
    }

    @Test
    fun `press without permission asks for permission and never transmits`() {
        controller.setConnected(true)
        controller.press()
        assertTrue(controller.state.value.showPermissionRationale)
        assertFalse(controller.state.value.transmitting)
        assertEquals(listOf("permission"), events)
    }

    @Test
    fun `hold only transmits after server grants the turn`() {
        openLocalGates()
        controller.press()
        assertEquals(listOf("turn:true"), events)
        assertFalse(controller.state.value.transmitting)

        controller.setTurnGranted(true)
        assertTrue(controller.state.value.transmitting)
        assertEquals(listOf("turn:true", "transmit:true"), events)

        controller.release()
        assertFalse(controller.state.value.transmitting)
        assertEquals(listOf("turn:true", "transmit:true", "turn:false", "transmit:false"), events)
    }

    @Test
    fun `release or cancel stops transmission immediately`() {
        openLocalGates()
        controller.press()
        controller.setTurnGranted(true)
        controller.release()
        assertFalse(controller.state.value.transmitting)
        assertFalse(controller.state.value.turnRequested)

        controller.press()
        assertTrue(controller.state.value.transmitting)
        controller.cancel()
        assertFalse(controller.state.value.transmitting)
    }

    @Test
    fun `remote speaking blocks and stops transmission`() {
        openLocalGates()
        controller.press()
        controller.setTurnGranted(true)
        assertTrue(controller.state.value.transmitting)

        controller.setRemoteSpeaking(true)
        assertFalse(controller.state.value.transmitting)
        assertFalse(controller.state.value.turnRequested)
    }

    @Test
    fun `audio focus loss and lifecycle pause stop transmission`() {
        openLocalGates()
        controller.press()
        controller.setTurnGranted(true)

        controller.setAudioFocusLost(true)
        assertFalse(controller.state.value.transmitting)
        assertFalse(controller.state.value.held)

        controller.setAudioFocusLost(false)
        controller.press()
        assertTrue(controller.state.value.transmitting)
        controller.setLifecycleActive(false)
        assertFalse(controller.state.value.transmitting)
    }

    @Test
    fun `disconnect and permission denial clear held state`() {
        openLocalGates()
        controller.press()
        controller.setTurnGranted(true)
        controller.setConnected(false)
        assertFalse(controller.state.value.transmitting)
        assertFalse(controller.state.value.held)
        assertFalse(controller.state.value.turnRequested)

        controller.setConnected(true)
        controller.setPermissionDenied()
        assertFalse(controller.state.value.permissionGranted)
        assertFalse(controller.state.value.transmitting)
    }
}
