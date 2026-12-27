package com.strangertalk.app.ui.room

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptionConsentGateTest {
    @Test
    fun recognitionRequiresBothConsentsAndAnActiveTalkTurn() {
        assertFalse(CaptionConsentGate.shouldRecognize(false, false, true))
        assertFalse(CaptionConsentGate.shouldRecognize(true, false, true))
        assertFalse(CaptionConsentGate.shouldRecognize(false, true, true))
        assertFalse(CaptionConsentGate.shouldRecognize(true, true, false))
        assertTrue(CaptionConsentGate.shouldRecognize(true, true, true))
    }
}
