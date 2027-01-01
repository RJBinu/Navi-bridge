package com.example

import java.util.Locale
import kotlin.math.roundToInt

import org.json.JSONObject

/**
 * Structured representation of a turn-by-turn navigation notification cue.
 */
data class ParsedNavCue(
    val rawTitle: String,
    val rawText: String,
    val rawSubText: String,
    val distanceValue: Double?,
    val distanceUnit: String?,
    val distanceMeters: Int?,
    val distanceLabel: String?,
    val etaTime: String = "",
    val timeLeft: String = "",
    val exitNumber: String = "",
    val laneHint: String = "",
    val alertType: String = "",
    val isImmediate: Boolean,
    val isArrival: Boolean,
    val arrow: String,
    val actionLabel: String,
    val streetName: String,
    val instructionKey: String,
    val formattedTitle: String,
    val formattedBody: String
) {
    /**
     * Compact JSON payload for Huawei Watch GT 6 companion app:
     * { etaTime, timeLeft, arrowSymbol, distance, street, buzz, (optional) exit, lane, alert }
     */
    fun toWearPayload(buzz: Boolean): JSONObject {
        return JSONObject().apply {
            put("etaTime", etaTime)
            put("timeLeft", timeLeft)
            put("arrowSymbol", arrow)
            put("distance", distanceLabel ?: if (isArrival || isImmediate) "Now" else "")
            put("street", streetName.ifBlank { formattedBody })
            put("buzz", buzz)
            if (exitNumber.isNotEmpty()) put("exit", exitNumber)
            if (laneHint.isNotEmpty()) put("lane", laneHint)
            if (alertType.isNotEmpty()) put("alert", alertType)
        }
    }

    fun toWearPayloadString(buzz: Boolean): String = toWearPayload(buzz).toString()
}

/**
 * Result produced by [NavFilterEngine.evaluate].
 */
data class FilterDecision(
    val shouldForward: Boolean,
    val status: LogStatus,
    val reason: String,
    val cue: ParsedNavCue
)

/**
 * Pure Kotlin regex parser for extracting directions, Unicode arrows,
 * street names, metric/imperial distances, and ETA from navigation notifications.
 */
object NavParser {

    // Matches metric (m, km) and imperial (ft, yd, mi) distances cleanly.
    private val DISTANCE_REGEX = Regex(
        pattern = """(?i)\b(\d+(?:[.,]\d+)?)\s*(kilometers?|km|meters?|m|miles?|mi|feet|foot|ft|yards?|yd|yds)\b"""
    )

    // Matches ETA times like "14:35", "2:35 PM", "ETA 16:40"
    private val ETA_TIME_REGEX = Regex(
        pattern = """(?i)\b(?:eta\s*:?\s*)?(\d{1,2}:\d{2}(?:\s*(?:AM|PM|am|pm))?)\b"""
    )

    // Matches travel duration remaining like "18 min", "1 hr 12 min", "45 mins"
    private val TIME_LEFT_REGEX = Regex(
        pattern = """(?i)\b(\d+\s*(?:hr|hrs|hour|hours|h)?\s*\d*\s*(?:min|mins|minute|minutes))\b"""
    )

    // Strips leading "in 200 m", "200 m •", "- 200m", etc. when extracting clean action text.
    private val LEADING_DISTANCE_REGEX = Regex(
        pattern = """(?i)^\s*(?:in\s+)?\d+(?:[.,]\d+)?\s*(?:kilometers?|km|meters?|m|miles?|mi|feet|foot|ft|yards?|yd|yds)\s*[•·\-–—:|,]*\s*"""
    )

    private val INLINE_IN_DISTANCE_REGEX = Regex(
        pattern = """(?i)\s*\bin\s+\d+(?:[.,]\d+)?\s*(?:kilometers?|km|meters?|m|miles?|mi|feet|foot|ft|yards?|yd|yds)\b\s*"""
    )

    private val ETA_NOISE_REGEX = Regex(
        pattern = """(?i)\b\d+\s*(?:hr|hrs|hour|hours|h|min|mins|minute|minutes)\b.*$"""
    )

    private val IMMEDIATE_REGEX = Regex(
        pattern = """(?i)\b(now|immediately|turn now|here)\b"""
    )

    private val ARRIVAL_REGEX = Regex(
        pattern = """(?i)\b(arrive|arrived|arriving|destination|you have arrived)\b"""
    )

    private val ROUNDABOUT_EXIT_REGEX = Regex(
        pattern = """(?i)(?:take\s+)?(?:the\s+)?(\d+(?:st|nd|rd|th)?)\s+exit|\bexit\s+(\d+(?:st|nd|rd|th)?)\b"""
    )

    // Matches motorway/highway exits such as "Take exit 14B", "Exit 27A toward Downtown", "Exit 5"
    private val HIGHWAY_EXIT_REGEX = Regex(
        pattern = """(?i)\b(?:take\s+)?exit\s+(\d{1,4}[a-z]?)\b"""
    )

    // Matches lane guidance hints such as "Use the left 2 lanes", "Use 2 right lanes", "Stay in middle lane"
    private val LANE_GUIDANCE_COUNT_FIRST_REGEX = Regex(
        pattern = """(?i)\b(?:use|take|keep\s+in|stay\s+in)\s+(?:the\s+)?(\d+)\s+(left|right|middle|center|centre)(?:-most)?\s+lanes?\b"""
    )

    private val LANE_GUIDANCE_DIR_FIRST_REGEX = Regex(
        pattern = """(?i)\b(?:use|take|keep\s+in|stay\s+in)\s+(?:the\s+)?(left|right|middle|center|centre)(?:-most)?(?:\s+(\d+))?\s+lanes?\b"""
    )

    private val LANE_CLAUSE_STRIP_REGEX = Regex(
        pattern = """(?i)\b(?:use|take|keep\s+in|stay\s+in)\s+(?:the\s+)?(?:\d+\s+)?(?:left|right|middle|center|centre)(?:-most)?(?:\s+\d+)?\s+lanes?(?:\s+to)?\s*"""
    )

    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9\s]+""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    // Immediate "Now" / distance-less threshold in meters (under 25m counts as immediate).
    private const val IMMEDIATE_METERS_THRESHOLD = 20

    private data class DistanceMatch(
        val value: Double,
        val unit: String,
        val meters: Int,
        val label: String
    )

    private data class ManeuverInfo(
        val arrow: String,
        val actionLabel: String,
        val exitNumber: String = "",
        val alertType: String = ""
    )

    fun parse(
        title: String,
        text: String,
        subText: String = ""
    ): ParsedNavCue {
        val cleanTitle = title.trim()
        val cleanText = text.trim()
        val cleanSub = subText.trim()

        val combined = listOf(cleanTitle, cleanText).filter { it.isNotEmpty() }.joinToString(" • ")
        val distanceMatch = extractDistance(cleanTitle) ?: extractDistance(cleanText)

        val isArrival = ARRIVAL_REGEX.containsMatchIn(combined)
        val isImmediateText = IMMEDIATE_REGEX.containsMatchIn(cleanTitle) ||
            IMMEDIATE_REGEX.containsMatchIn(cleanText)
        val isImmediate = isArrival || isImmediateText ||
            (distanceMatch != null && distanceMatch.meters <= IMMEDIATE_METERS_THRESHOLD)

        val maneuver = classifyManeuver(combined, isArrival)
        val laneHint = extractLaneHint(combined)
        val streetName = extractStreetName(cleanTitle, cleanText, maneuver.actionLabel)

        val displayDistance = when {
            isArrival -> "Now"
            distanceMatch != null && distanceMatch.meters <= IMMEDIATE_METERS_THRESHOLD -> "Now"
            distanceMatch != null -> distanceMatch.label
            isImmediateText -> "Now"
            else -> null
        }

        val formattedTitle = buildString {
            append(maneuver.arrow)
            append(' ')
            if (!displayDistance.isNullOrEmpty()) {
                append(displayDistance)
                append(" • ")
            }
            append(maneuver.actionLabel)
        }

        val baseBody = when {
            streetName.isNotEmpty() -> streetName
            cleanSub.isNotEmpty() -> cleanSub
            cleanText.isNotEmpty() -> stripDistanceTokens(cleanText)
            else -> "Continue on route"
        }.ifBlank { "Continue on route" }

        val formattedBody = if (laneHint.isNotEmpty() && !baseBody.contains("lane", ignoreCase = true)) {
            "$baseBody • $laneHint"
        } else {
            baseBody
        }

        val etaMatch = ETA_TIME_REGEX.find(cleanSub)
            ?: ETA_TIME_REGEX.find(cleanText)
            ?: ETA_TIME_REGEX.find(cleanTitle)
        val etaTime = etaMatch?.groupValues?.get(1)?.trim().orEmpty()

        val timeLeftMatch = TIME_LEFT_REGEX.find(cleanSub)
            ?: TIME_LEFT_REGEX.find(cleanText)
            ?: TIME_LEFT_REGEX.find(cleanTitle)
        val timeLeft = timeLeftMatch?.groupValues?.get(1)?.trim().orEmpty()

        val instructionKey = buildInstructionKey(maneuver.actionLabel, streetName, combined)

        return ParsedNavCue(
            rawTitle = cleanTitle,
            rawText = cleanText,
            rawSubText = cleanSub,
            distanceValue = distanceMatch?.value,
            distanceUnit = distanceMatch?.unit,
            distanceMeters = distanceMatch?.meters,
            distanceLabel = displayDistance,
            etaTime = etaTime,
            timeLeft = timeLeft,
            exitNumber = maneuver.exitNumber,
            laneHint = laneHint,
            alertType = maneuver.alertType,
            isImmediate = isImmediate,
            isArrival = isArrival,
            arrow = maneuver.arrow,
            actionLabel = maneuver.actionLabel,
            streetName = streetName,
            instructionKey = instructionKey,
            formattedTitle = formattedTitle,
            formattedBody = formattedBody
        )
    }

    private fun extractDistance(input: String): DistanceMatch? {
        if (input.isEmpty()) return null
        val match = DISTANCE_REGEX.find(input) ?: return null
        val rawNumber = match.groupValues[1].replace(',', '.')
        val value = rawNumber.toDoubleOrNull() ?: return null
        val rawUnit = match.groupValues[2].lowercase(Locale.US)

        val (canonicalUnit, meters) = when {
            rawUnit.startsWith("km") || rawUnit.startsWith("kilo") ->
                "km" to (value * 1000.0).roundToInt()
            rawUnit.startsWith("mi") ->
                "mi" to (value * 1609.344).roundToInt()
            rawUnit.startsWith("ft") || rawUnit.startsWith("f") ->
                "ft" to (value * 0.3048).roundToInt()
            rawUnit.startsWith("yd") || rawUnit.startsWith("ya") ->
                "yd" to (value * 0.9144).roundToInt()
            else ->
                "m" to value.roundToInt()
        }

        val label = formatDistance(value, canonicalUnit)
        return DistanceMatch(
            value = value,
            unit = canonicalUnit,
            meters = meters,
            label = label
        )
    }

    fun formatDistance(value: Double, unit: String): String {
        val numberStr = if (value % 1.0 == 0.0 || unit == "m" || unit == "ft" || unit == "yd") {
            value.roundToInt().toString()
        } else {
            String.format(Locale.US, "%.1f", value)
        }
        return "$numberStr$unit"
    }

    private fun classifyManeuver(combined: String, isArrival: Boolean): ManeuverInfo {
        val lower = combined.lowercase(Locale.US)
        if (isArrival) {
            return ManeuverInfo("◎", "Arrive")
        }
        // Explicit Waze / Maps safety alerts checked before generic left/right matching
        // so phrases like "Hazard on road right side" aren't misread as a turn instruction.
        classifySafetyAlert(lower)?.let { return it }

        if (lower.contains("u-turn") || lower.contains("u turn") || lower.contains("uturn")) {
            return ManeuverInfo("↶", "U-Turn")
        }
        if (lower.contains("roundabout") || lower.contains("rotary") || lower.contains("traffic circle")) {
            val exitMatch = ROUNDABOUT_EXIT_REGEX.find(combined)
            val exitToken = exitMatch?.groupValues?.get(1)?.takeIf { it.isNotEmpty() }
                ?: exitMatch?.groupValues?.get(2)?.takeIf { it.isNotEmpty() }
                .orEmpty()
            val label = if (exitToken.isNotEmpty()) {
                "Roundabout Exit $exitToken"
            } else {
                "Roundabout"
            }
            return ManeuverInfo("↻", label, exitNumber = exitToken)
        }
        val highwayExitMatch = HIGHWAY_EXIT_REGEX.find(combined)
        if (highwayExitMatch != null) {
            val exitCode = highwayExitMatch.groupValues[1].uppercase(Locale.US)
            val arrow = if (lower.contains("exit left") || lower.contains("left exit") ||
                lower.contains("left lane") && !lower.contains("right")
            ) "↖" else "↗"
            return ManeuverInfo(arrow, "Exit $exitCode", exitNumber = exitCode)
        }
        if (lower.contains("sharp left")) {
            return ManeuverInfo("↰", "Sharp Left")
        }
        if (lower.contains("slight left") || lower.contains("keep left") ||
            lower.contains("bear left") || lower.contains("exit left")
        ) {
            val label = when {
                lower.contains("keep left") -> "Keep Left"
                lower.contains("exit left") -> "Exit Left"
                else -> "Slight Left"
            }
            return ManeuverInfo("↖", label)
        }
        if (lower.contains("sharp right")) {
            return ManeuverInfo("↱", "Sharp Right")
        }
        if (lower.contains("slight right") || lower.contains("keep right") ||
            lower.contains("bear right") || lower.contains("exit right")
        ) {
            val label = when {
                lower.contains("keep right") -> "Keep Right"
                lower.contains("exit right") -> "Exit Right"
                else -> "Slight Right"
            }
            return ManeuverInfo("↗", label)
        }
        if (lower.contains("turn left") || Regex("""\bleft\b""").containsMatchIn(lower)) {
            return ManeuverInfo("↰", "Turn Left")
        }
        if (lower.contains("turn right") || Regex("""\bright\b""").containsMatchIn(lower)) {
            return ManeuverInfo("↱", "Turn Right")
        }
        if (lower.contains("merge")) {
            return ManeuverInfo("⇄", "Merge")
        }
        if (lower.contains("exit") || lower.contains("ramp")) {
            return ManeuverInfo("↗", "Take Exit")
        }
        if (lower.contains("straight") || lower.contains("continue") || lower.contains("head ")) {
            return ManeuverInfo("↑", "Straight")
        }
        return ManeuverInfo("➤", "Proceed")
    }

    private fun classifySafetyAlert(lower: String): ManeuverInfo? {
        return when {
            lower.contains("red light camera") || lower.contains("red-light camera") ->
                ManeuverInfo("◆", "Red Light Camera", alertType = "red_light_camera")
            lower.contains("speed camera") || lower.contains("speed trap") ||
                lower.contains("mobile camera") || lower.contains("speed check") ->
                ManeuverInfo("◆", "Speed Camera", alertType = "speed_camera")
            Regex("""\bpolice\s+(ahead|reported|nearby|spotted)\b""").containsMatchIn(lower) ||
                lower.contains("watch for police") ->
                ManeuverInfo("◈", "Police Ahead", alertType = "police")
            lower.contains("road closed") || lower.contains("road closure") ->
                ManeuverInfo("⊘", "Road Closed", alertType = "road_closed")
            lower.contains("hazard ahead") || lower.contains("hazard reported") ||
                lower.contains("object on road") || lower.contains("stopped vehicle") ||
                lower.contains("vehicle stopped") || lower.contains("car stopped") ||
                lower.contains("debris on road") || lower.contains("pothole ahead") ||
                lower.contains("accident ahead") || lower.contains("crash ahead") ||
                lower.contains("crash reported") || lower.contains("animal on road") ||
                lower.contains("construction ahead") || lower.contains("roadwork ahead") ->
                ManeuverInfo("▲", "Hazard Ahead", alertType = "hazard")
            lower.contains("heavy traffic") || lower.contains("traffic jam") ||
                lower.contains("standstill traffic") || lower.contains("slowdown ahead") ->
                ManeuverInfo("≡", "Heavy Traffic", alertType = "traffic")
            else -> null
        }
    }

    private fun extractLaneHint(combined: String): String {
        LANE_GUIDANCE_COUNT_FIRST_REGEX.find(combined)?.let { match ->
            val count = match.groupValues[1]
            val dir = match.groupValues[2].lowercase(Locale.US)
                .replace("centre", "center")
                .replaceFirstChar { it.titlecase(Locale.US) }
            val unit = if (count == "1") "lane" else "lanes"
            return "$dir $count $unit"
        }
        LANE_GUIDANCE_DIR_FIRST_REGEX.find(combined)?.let { match ->
            val dir = match.groupValues[1].lowercase(Locale.US)
                .replace("centre", "center")
                .replaceFirstChar { it.titlecase(Locale.US) }
            val count = match.groupValues[2]
            return if (count.isNotEmpty()) {
                val unit = if (count == "1") "lane" else "lanes"
                "$dir $count $unit"
            } else {
                "$dir lane"
            }
        }
        return ""
    }

    private fun extractStreetName(
        title: String,
        text: String,
        actionLabel: String
    ): String {
        // Common Google Maps pattern: Title="200 m • Turn left", Text="King Fahd Rd"
        // Common Waze pattern: Title="Turn left onto King Fahd Rd", Text="200 m"
        val cleanedText = stripDistanceTokens(text)
            .replace(ETA_NOISE_REGEX, "")
            .trim(' ', '•', '·', '-', '–', '—', ':')

        if (cleanedText.isNotEmpty() && !isPureActionPhrase(cleanedText, actionLabel)) {
            return shortenForWatch(cleanedText)
        }

        val ontoSplit = Regex("""(?i)\b(?:onto|toward|towards|on)\s+(.+)$""").find(title)
            ?: Regex("""(?i)\b(?:onto|toward|towards|on)\s+(.+)$""").find(text)
        if (ontoSplit != null) {
            val street = stripDistanceTokens(ontoSplit.groupValues[1])
                .trim(' ', '•', '·', '-', '–', '—', ':')
            if (street.isNotEmpty()) return shortenForWatch(street)
        }

        val cleanedTitle = stripDistanceTokens(title)
            .replace(ETA_NOISE_REGEX, "")
            .trim(' ', '•', '·', '-', '–', '—', ':')
        if (cleanedTitle.isNotEmpty() && !cleanedTitle.equals(actionLabel, ignoreCase = true)) {
            val afterBullet = cleanedTitle.substringAfterLast('•', "")
                .ifEmpty { cleanedTitle.substringAfterLast('·', "") }
                .trim()
            if (afterBullet.isNotEmpty() && !afterBullet.equals(actionLabel, ignoreCase = true)) {
                return shortenForWatch(afterBullet)
            }
            return shortenForWatch(cleanedTitle)
        }

        return ""
    }

    private fun stripDistanceTokens(input: String): String {
        return input
            .replace(LANE_CLAUSE_STRIP_REGEX, "")
            .replace(LEADING_DISTANCE_REGEX, "")
            .replace(INLINE_IN_DISTANCE_REGEX, " ")
            .replace(DISTANCE_REGEX, "")
            .replace(IMMEDIATE_REGEX, "")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim(' ', '•', '·', '-', '–', '—', ':', ',')
    }

    private fun isPureActionPhrase(text: String, actionLabel: String): Boolean {
        val normText = normalizeKey(text)
        val normAction = normalizeKey(actionLabel)
        return normText.isEmpty() || normText == normAction ||
            normText in setOf("turn left", "turn right", "left", "right", "straight", "continue", "u turn", "arrive")
    }

    private fun buildInstructionKey(
        actionLabel: String,
        streetName: String,
        combined: String
    ): String {
        val normAction = normalizeKey(actionLabel)
        val normStreet = normalizeKey(streetName)
        return if (normStreet.isNotEmpty()) {
            "$normAction|$normStreet"
        } else {
            val fallback = normalizeKey(stripDistanceTokens(combined))
            "$normAction|$fallback"
        }
    }

    private fun normalizeKey(value: String): String {
        return value
            .lowercase(Locale.US)
            .replace(NON_ALNUM_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    private fun shortenForWatch(street: String, maxChars: Int = 46): String {
        val trimmed = street.trim()
        return if (trimmed.length <= maxChars) trimmed else trimmed.take(maxChars - 1).trimEnd() + "…"
    }
}

/**
 * Stateful deduplication, milestone crossing, and cooldown throttling engine.
 * Safe to unit-test directly on the JVM by supplying explicit [nowMs] timestamps.
 */
class NavFilterEngine(
    private val newInstructionJitterGuardMs: Long = 1_500L
) {
    private data class TrackState(
        val instructionKey: String,
        val lastDistanceMeters: Int?,
        val firedMilestones: MutableSet<Int> = mutableSetOf(),
        var immediateFired: Boolean = false
    )

    private val stateByPackage = mutableMapOf<String, TrackState>()
    private var lastForwardedAtMs: Long = 0L
    private var lastSilentP2pSentAtMs: Long = 0L

    fun evaluate(
        packageName: String,
        cue: ParsedNavCue,
        config: BridgeConfig,
        nowMs: Long
    ): FilterDecision {
        if (!config.relayEnabled) {
            return FilterDecision(
                shouldForward = false,
                status = LogStatus.PAUSED,
                reason = "Relay paused",
                cue = cue
            )
        }

        val elapsedSinceLast = if (lastForwardedAtMs == 0L) Long.MAX_VALUE else nowMs - lastForwardedAtMs
        val cooldownMs = config.cooldownSeconds * 1000L
        val previous = stateByPackage[packageName]

        // Case 1: Brand new turn instruction or street name change.
        if (previous == null || previous.instructionKey != cue.instructionKey) {
            // Tiny debounce guard prevents double-buzz if an app posts 2 variants within ~1.5s.
            if (previous != null && elapsedSinceLast < newInstructionJitterGuardMs) {
                return FilterDecision(
                    shouldForward = false,
                    status = LogStatus.SKIPPED_COOLDOWN,
                    reason = "Jitter guard",
                    cue = cue
                )
            }

            val nextState = TrackState(
                instructionKey = cue.instructionKey,
                lastDistanceMeters = cue.distanceMeters,
                immediateFired = cue.isImmediate
            )
            // Mark any milestones already passed on initial entry so they won't re-fire on next tick.
            if (cue.distanceMeters != null) {
                config.enabledMilestones.filter { cue.distanceMeters <= it }.forEach {
                    nextState.firedMilestones.add(it)
                }
            }
            stateByPackage[packageName] = nextState
            lastForwardedAtMs = nowMs
            lastSilentP2pSentAtMs = nowMs

            val reason = when {
                previous == null -> "Nav started"
                cue.isArrival -> "Arriving"
                cue.alertType.isNotEmpty() -> cue.actionLabel
                else -> "New turn"
            }
            return FilterDecision(
                shouldForward = true,
                status = LogStatus.FORWARDED,
                reason = reason,
                cue = cue
            )
        }

        // Case 2: Same instruction & same distance -> pure duplicate.
        val distanceChanged = cue.distanceMeters != previous.lastDistanceMeters
        val immediateNewlyReached = cue.isImmediate && !previous.immediateFired
        if (!distanceChanged && !immediateNewlyReached) {
            return FilterDecision(
                shouldForward = false,
                status = LogStatus.SKIPPED_DUPLICATE,
                reason = "Unchanged",
                cue = cue
            )
        }

        // Case 3: Immediate "Now / Arrive" threshold reached.
        if (immediateNewlyReached && config.immediateArrivalEnabled) {
            previous.immediateFired = true
            stateByPackage[packageName] = previous.copy(lastDistanceMeters = cue.distanceMeters)
            // Respect cooldown for non-arrival immediate buzzes; let Arrival punch through after jitter guard.
            val guard = if (cue.isArrival) newInstructionJitterGuardMs else cooldownMs
            if (elapsedSinceLast < guard) {
                val waitSec = ((guard - elapsedSinceLast) + 999) / 1000
                return FilterDecision(
                    shouldForward = false,
                    status = LogStatus.SKIPPED_COOLDOWN,
                    reason = "Cooldown ${waitSec}s",
                    cue = cue
                )
            }
            lastForwardedAtMs = nowMs
            lastSilentP2pSentAtMs = nowMs
            return FilterDecision(
                shouldForward = true,
                status = LogStatus.FORWARDED,
                reason = if (cue.isArrival) "Arrive" else "Turn now",
                cue = cue
            )
        }

        // Case 4: Distance countdown milestone crossing check.
        val currentMeters = cue.distanceMeters
        val prevMeters = previous.lastDistanceMeters
        stateByPackage[packageName] = previous.copy(lastDistanceMeters = currentMeters)

        if (currentMeters == null) {
            return FilterDecision(
                shouldForward = false,
                status = LogStatus.SKIPPED_FILTER,
                reason = "No distance",
                cue = cue
            )
        }

        val crossedMilestone = config.enabledMilestones
            .sorted() // Check smallest milestone first (e.g., 50 before 100 before 200)
            .firstOrNull { milestone ->
                milestone !in previous.firedMilestones &&
                    currentMeters <= milestone &&
                    (prevMeters == null || prevMeters > milestone)
            }

        if (crossedMilestone == null) {
            return FilterDecision(
                shouldForward = false,
                status = LogStatus.SKIPPED_FILTER,
                reason = "Countdown",
                cue = cue
            )
        }

        // Mark this milestone and any larger ones as consumed.
        config.enabledMilestones.filter { it >= crossedMilestone }.forEach {
            previous.firedMilestones.add(it)
        }

        if (elapsedSinceLast < cooldownMs) {
            val waitSec = ((cooldownMs - elapsedSinceLast) + 999) / 1000
            return FilterDecision(
                shouldForward = false,
                status = LogStatus.SKIPPED_COOLDOWN,
                reason = "Cooldown ${waitSec}s",
                cue = cue
            )
        }

        lastForwardedAtMs = nowMs
        lastSilentP2pSentAtMs = nowMs
        return FilterDecision(
            shouldForward = true,
            status = LogStatus.FORWARDED,
            reason = "${crossedMilestone}m mark",
            cue = cue
        )
    }

    /**
     * Rate-limits silent (non-buzzing) Wear Engine P2P countdown updates to reduce
     * Bluetooth wakeups and save battery on the Watch GT 6 during real drives.
     */
    fun shouldSendSilentP2pUpdate(
        config: BridgeConfig,
        nowMs: Long
    ): Boolean {
        if (!config.relayEnabled || !config.deliveryMode.usesP2p) return false
        val intervalMs = config.p2pCountdownIntervalSeconds.coerceAtLeast(1) * 1_000L
        val elapsed = if (lastSilentP2pSentAtMs == 0L) Long.MAX_VALUE else nowMs - lastSilentP2pSentAtMs
        if (elapsed < intervalMs) return false
        lastSilentP2pSentAtMs = nowMs
        return true
    }

    fun clearPackage(packageName: String) {
        stateByPackage.remove(packageName)
        if (stateByPackage.isEmpty()) {
            lastSilentP2pSentAtMs = 0L
        }
    }

    fun hasPackage(packageName: String): Boolean = stateByPackage.containsKey(packageName)

    fun hasAnyActivePackage(): Boolean = stateByPackage.isNotEmpty()

    fun reset() {
        stateByPackage.clear()
        lastForwardedAtMs = 0L
        lastSilentP2pSentAtMs = 0L
    }
}
