package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavParserTest {

    @Test
    fun `parses metric turn left cue cleanly`() {
        val cue = NavParser.parse(
            title = "200 m • Turn left",
            text = "King Fahd Rd"
        )
        assertEquals("↰", cue.arrow)
        assertEquals(200, cue.distanceMeters)
        assertEquals("m", cue.distanceUnit)
        assertEquals("↰ 200m • Turn Left", cue.formattedTitle)
        assertEquals("King Fahd Rd", cue.formattedBody)
    }

    @Test
    fun `parses imperial distance cues accurately`() {
        val ftCue = NavParser.parse(
            title = "Turn right in 500 ft",
            text = "Market St"
        )
        assertEquals("↱", ftCue.arrow)
        assertEquals("ft", ftCue.distanceUnit)
        assertEquals(152, ftCue.distanceMeters)
        assertEquals("↱ 500ft • Turn Right", ftCue.formattedTitle)

        val miCue = NavParser.parse(
            title = "1.2 mi • Slight right",
            text = "I-95 North"
        )
        assertEquals("↗", miCue.arrow)
        assertEquals("mi", miCue.distanceUnit)
        assertEquals(1931, miCue.distanceMeters)
        assertEquals("↗ 1.2mi • Slight Right", miCue.formattedTitle)
    }

    @Test
    fun `parses roundabout u-turn straight and arrival cues`() {
        val roundabout = NavParser.parse("100 m • At the roundabout, take the 2nd exit", "Al Olaya St")
        assertEquals("↻", roundabout.arrow)
        assertEquals("↻ 100m • Roundabout Exit 2nd", roundabout.formattedTitle)

        val uTurn = NavParser.parse("150 m • Make a U-turn", "Main Ave")
        assertEquals("↶", uTurn.arrow)
        assertEquals("↶ 150m • U-Turn", uTurn.formattedTitle)

        val straight = NavParser.parse("1.5 km • Continue straight", "Highway 10")
        assertEquals("↑", straight.arrow)

        val arrive = NavParser.parse("Now • You have arrived at your destination", "Kingdom Centre")
        assertEquals("◎", arrive.arrow)
        assertTrue(arrive.isArrival)
        assertTrue(arrive.isImmediate)
    }

    @Test
    fun `instruction key ignores pure distance countdown changes`() {
        val c1 = NavParser.parse("480 m • Turn left", "King Fahd Rd")
        val c2 = NavParser.parse("420 m • Turn left", "King Fahd Rd")
        val c3 = NavParser.parse("420 m • Turn right", "Al Olaya St")

        assertEquals(c1.instructionKey, c2.instructionKey)
        assertNotEquals(c1.instructionKey, c3.instructionKey)
    }

    @Test
    fun `filter engine suppresses countdown noise and forwards milestones with cooldown`() {
        val engine = NavFilterEngine()
        val config = BridgeConfig(
            relayEnabled = true,
            cooldownSeconds = 5,
            enabledMilestones = setOf(500, 200, 100, 50)
        )
        val pkg = BridgeConfig.PKG_GOOGLE_MAPS

        // Initial cue starts navigation -> forward immediately.
        val d0 = engine.evaluate(pkg, NavParser.parse("800 m • Turn left", "King Fahd Rd"), config, 1_000L)
        assertTrue(d0.shouldForward)

        // Regular countdown -> filtered.
        val d1 = engine.evaluate(pkg, NavParser.parse("750 m • Turn left", "King Fahd Rd"), config, 2_000L)
        assertFalse(d1.shouldForward)
        assertEquals(LogStatus.SKIPPED_FILTER, d1.status)

        // Crossing 500m after cooldown elapsed -> forward.
        val d2 = engine.evaluate(pkg, NavParser.parse("490 m • Turn left", "King Fahd Rd"), config, 8_000L)
        assertTrue(d2.shouldForward)
        assertEquals("500m mark", d2.reason)

        // Duplicate 490m tick -> skipped duplicate.
        val d3 = engine.evaluate(pkg, NavParser.parse("490 m • Turn left", "King Fahd Rd"), config, 9_000L)
        assertFalse(d3.shouldForward)
        assertEquals(LogStatus.SKIPPED_DUPLICATE, d3.status)

        // Crossing 200m within 5s cooldown -> suppressed by cooldown.
        val d4 = engine.evaluate(pkg, NavParser.parse("195 m • Turn left", "King Fahd Rd"), config, 10_000L)
        assertFalse(d4.shouldForward)
        assertEquals(LogStatus.SKIPPED_COOLDOWN, d4.status)

        // New street name after 1.5s jitter guard -> forwards immediately even inside 5s cooldown.
        val d5 = engine.evaluate(pkg, NavParser.parse("350 m • Turn right", "Al Olaya St"), config, 10_500L)
        assertTrue(d5.shouldForward)
        assertEquals("New turn", d5.reason)
    }

    @Test
    fun `filter engine respects paused relay state`() {
        val engine = NavFilterEngine()
        val pausedConfig = BridgeConfig(relayEnabled = false)
        val decision = engine.evaluate(
            BridgeConfig.PKG_WAZE,
            NavParser.parse("200 m • Turn left", "King Fahd Rd"),
            pausedConfig,
            5_000L
        )
        assertFalse(decision.shouldForward)
        assertEquals(LogStatus.PAUSED, decision.status)
    }
}
