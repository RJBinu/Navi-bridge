package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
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

    @Test
    fun `parses ETA and time left and formats compact wear JSON payload`() {
        val cue = NavParser.parse(
            title = "200 m • Turn left",
            text = "King Fahd Rd",
            subText = "ETA 14:35 • 18 min"
        )
        assertEquals("14:35", cue.etaTime)
        assertEquals("18 min", cue.timeLeft)
        assertEquals("↰", cue.arrow)

        val wearJson = cue.toWearPayload(buzz = true)
        assertEquals("14:35", wearJson.getString("etaTime"))
        assertEquals("18 min", wearJson.getString("timeLeft"))
        assertEquals("↰", wearJson.getString("arrowSymbol"))
        assertEquals("200m", wearJson.getString("distance"))
        assertEquals("King Fahd Rd", wearJson.getString("street"))
        assertTrue(wearJson.getBoolean("buzz"))

        val silentJson = cue.toWearPayload(buzz = false)
        assertFalse(silentJson.getBoolean("buzz"))
    }

    @Test
    fun `parses highway exit numbers alternate roundabout formats and lane guidance`() {
        val highwayExit = NavParser.parse(
            title = "300 m • Use the right 2 lanes to take exit 14B toward Downtown",
            text = "I-95 North"
        )
        assertEquals("↗", highwayExit.arrow)
        assertEquals("14B", highwayExit.exitNumber)
        assertEquals("Right 2 lanes", highwayExit.laneHint)
        assertEquals("↗ 300m • Exit 14B", highwayExit.formattedTitle)

        val wearJson = highwayExit.toWearPayload(buzz = true)
        assertEquals("14B", wearJson.getString("exit"))
        assertEquals("Right 2 lanes", wearJson.getString("lane"))

        val altRoundabout = NavParser.parse(
            title = "120 m • Leave roundabout at exit 3",
            text = "Corniche Rd"
        )
        assertEquals("↻", altRoundabout.arrow)
        assertEquals("3", altRoundabout.exitNumber)
        assertEquals("↻ 120m • Roundabout Exit 3", altRoundabout.formattedTitle)

        val middleLane = NavParser.parse(
            title = "400 m • Stay in middle lane and continue straight",
            text = "Sheikh Zayed Rd"
        )
        assertEquals("Middle lane", middleLane.laneHint)
        assertTrue(middleLane.formattedBody.contains("Middle lane"))

        val countFirst = NavParser.parse(
            title = "250 m • Use 2 left lanes to turn left",
            text = "Broadway"
        )
        assertEquals("Left 2 lanes", countFirst.laneHint)
    }

    @Test
    fun `filter engine tracks active packages for auto-clear on route end`() {
        val engine = NavFilterEngine()
        val config = BridgeConfig()
        assertFalse(engine.hasAnyActivePackage())

        engine.evaluate(
            BridgeConfig.PKG_GOOGLE_MAPS,
            NavParser.parse("500 m • Turn left", "Main St"),
            config,
            1_000L
        )
        assertTrue(engine.hasPackage(BridgeConfig.PKG_GOOGLE_MAPS))
        assertFalse(engine.hasPackage(BridgeConfig.PKG_WAZE))
        assertTrue(engine.hasAnyActivePackage())

        engine.clearPackage(BridgeConfig.PKG_GOOGLE_MAPS)
        assertFalse(engine.hasAnyActivePackage())
    }

    @Test
    fun `delivery mode flags map accurately to mirror and P2P behavior`() {
        assertTrue(DeliveryMode.MIRROR_ONLY.usesMirror)
        assertFalse(DeliveryMode.MIRROR_ONLY.usesP2p)

        assertFalse(DeliveryMode.P2P_ONLY.usesMirror)
        assertTrue(DeliveryMode.P2P_ONLY.usesP2p)

        assertTrue(DeliveryMode.BOTH.usesMirror)
        assertTrue(DeliveryMode.BOTH.usesP2p)

        assertEquals(DeliveryMode.P2P_ONLY, DeliveryMode.fromNameOrNull("p2p_only"))
    }

    @Test
    fun `parses Waze speed cameras police hazards road closures and traffic alerts`() {
        val camera = NavParser.parse("400 m • Speed camera ahead", "King Fahd Rd")
        assertEquals("◆", camera.arrow)
        assertEquals("speed_camera", camera.alertType)
        assertEquals("speed_camera", camera.toWearPayload(buzz = true).getString("alert"))

        val redLight = NavParser.parse("200 m • Red light camera ahead", "Al Olaya St")
        assertEquals("◆", redLight.arrow)
        assertEquals("red_light_camera", redLight.alertType)

        val police = NavParser.parse("300 m • Police reported ahead", "Highway 10")
        assertEquals("◈", police.arrow)
        assertEquals("police", police.alertType)

        val hazard = NavParser.parse("250 m • Object on road ahead", "Corniche Rd")
        assertEquals("▲", hazard.arrow)
        assertEquals("hazard", hazard.alertType)

        val closed = NavParser.parse("500 m • Road closed ahead", "Main St")
        assertEquals("⊘", closed.arrow)
        assertEquals("road_closed", closed.alertType)

        val traffic = NavParser.parse("1.0 km • Heavy traffic ahead", "Ring Rd")
        assertEquals("≡", traffic.arrow)
        assertEquals("traffic", traffic.alertType)

        // Street name containing "Police" should still parse as a turn, not a police alert.
        val turnByPoliceStation = NavParser.parse("200 m • Turn left", "Police Station Rd")
        assertEquals("↰", turnByPoliceStation.arrow)
        assertEquals("", turnByPoliceStation.alertType)
    }

    @Test
    fun `throttles silent P2P countdown ticks based on configured interval`() {
        val engine = NavFilterEngine()
        val config = BridgeConfig(
            relayEnabled = true,
            deliveryMode = DeliveryMode.BOTH,
            p2pCountdownIntervalSeconds = 3
        )
        // Initial forwarded turn sets lastSilentP2pSentAtMs = 1_000L.
        engine.evaluate(
            BridgeConfig.PKG_GOOGLE_MAPS,
            NavParser.parse("800 m • Turn left", "King Fahd Rd"),
            config,
            1_000L
        )
        assertFalse(engine.shouldSendSilentP2pUpdate(config, 2_500L))
        assertFalse(engine.shouldSendSilentP2pUpdate(config, 3_999L))
        assertTrue(engine.shouldSendSilentP2pUpdate(config, 4_000L))
        assertFalse(engine.shouldSendSilentP2pUpdate(config, 6_000L))
        assertTrue(engine.shouldSendSilentP2pUpdate(config, 7_000L))

        val mirrorOnly = config.copy(deliveryMode = DeliveryMode.MIRROR_ONLY)
        assertFalse(engine.shouldSendSilentP2pUpdate(mirrorOnly, 15_000L))
    }

    @Test
    fun `builds plain-text diagnostics report with peer verification and logs`() {
        val report = DiagnosticsReport.build(
            appVersion = "1.0",
            versionCode = 1,
            packageId = "com.rj.navbridge.watch",
            config = BridgeConfig(p2pCountdownIntervalSeconds = 4),
            permissions = com.example.ui.PermissionStatus(
                notificationAccessGranted = true,
                postNotificationsGranted = true,
                batteryOptimizationIgnored = false
            ),
            isListenerConnected = true,
            wearStatus = WearConnectionStatus.Connected("Watch GT 6", "GT 6"),
            wearDiagnostics = WearDiagnosticsResult(
                providerCheck = DiagnosticCheck(DiagnosticStatus.OK, "Huawei Health visible"),
                handshakeCheck = DiagnosticCheck(DiagnosticStatus.OK, "Handshake OK (202)")
            ),
            logs = listOf(
                NavLogEntry(
                    id = 1L,
                    timestampMs = 1_700_000_000_000L,
                    sourceLabel = "Waze",
                    arrow = "◆",
                    formattedTitle = "◆ 400m • Speed Camera",
                    formattedBody = "King Fahd Rd",
                    status = LogStatus.FORWARDED,
                    reason = "Speed Camera"
                )
            ),
            generatedAtMs = 1_700_000_000_000L
        )
        assertTrue(report.contains("com.rj.navbridge.watch (MATCH)"))
        assertTrue(report.contains("Silent P2P interval: 4s"))
        assertTrue(report.contains("Handshake OK (202)"))
        assertTrue(report.contains("Speed Camera"))
    }
}
