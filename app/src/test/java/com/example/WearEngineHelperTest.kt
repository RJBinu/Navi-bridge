package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WearEngineHelperTest {

    @Test
    fun `normalizes SHA-256 fingerprint by stripping colons dashes and spaces`() {
        val raw = "3b:ba:63:0e 53:3f:54:e6-97:c2:fc:fe"
        assertEquals("3BBA630E533F54E697C2FCFE", WearEngineSender.normalizeFingerprint(raw))
    }

    @Test
    fun `interprets Huawei Wear Engine P2P result codes accurately`() {
        val (ok207, msg207) = WearEngineSender.interpretSendResult(207)
        assertTrue(ok207)
        assertEquals("Delivered to watch", msg207)

        val (ok200, msg200) = WearEngineSender.interpretSendResult(200)
        assertFalse(ok200)
        assertTrue(msg200.contains("200"))

        val (ok204, msg204) = WearEngineSender.interpretSendResult(204)
        assertFalse(ok204)
        assertTrue(msg204.contains("not installed"))

        val (ok206, msg206) = WearEngineSender.interpretSendResult(206)
        assertFalse(ok206)
        assertTrue(msg206.contains("206"))
    }
}
