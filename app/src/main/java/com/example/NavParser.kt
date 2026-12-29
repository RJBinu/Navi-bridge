package com.example

import java.util.Locale
import kotlin.math.roundToInt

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
    val isImmediate: Boolean,
    val isArrival: Boolean,
    val arrow: String,
    val actionLabel: String,
    val streetName: String,
    val instructionKey: String,
    val formattedTitle: String,
    val formattedBody: String
)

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
 * street names, and metric/imperial distances from navigation notifications.
 */
object NavParser {

    // Matches metric (m, km) and imperial (ft, yd, mi) distances cleanly.
    private val DISTANCE_REGEX = Regex(
        pattern = """(?i)\b(\d+(?:[.,]\d+)?)\s*(kilometers?|km|meters?|m|miles?|mi|feet|foot|ft|yards?|yd|yds)\b"""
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
        pattern = """(?i)(?:take\s+)?(?:the\s+)?(\d+(?:st|nd|rd|th)?)\s+exit"""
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
        val actionLabel: String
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

        val formattedBody = when {
            streetName.isNotEmpty() -> streetName
            cleanSub.isNotEmpty() -> cleanSub
            cleanText.isNotEmpty() -> stripDistanceTokens(cleanText)
            else -> "Continue on route"
        }.ifBlank { "Continue on route" }

        val instructionKey = buildInstructionKey(maneuver.actionLabel, streetName, combined)

        return ParsedNavCue(
            rawTitle = cleanTitle,
            rawText = cleanText,
            rawSubText = cleanSub,
            distanceValue = distanceMatch?.value,
            distanceUnit = distanceMatch?.unit,
            distanceMeters = distanceMatch?.meters,
            distanceLabel = displayDistance,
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
        if (lower.contains("u-turn") || lower.contains("u turn") || lower.contains("uturn")) {
            return ManeuverInfo("↶", "U-Turn")
        }
        if (lower.contains("roundabout") || lower.contains("rotary") || lower.contains("traffic circle")) {
            val exitMatch = ROUNDABOUT_EXIT_REGEX.find(combined)
            val label = if (exitMatch != null) {
                "Roundabout Exit ${exitMatch.groupValues[1]}"
            } else {
                "Roundabout"
            }
            return ManeuverInfo("↻", label)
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

            val reason = when {
                previous == null -> "Nav started"
                cue.isArrival -> "Arriving"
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
        return FilterDecision(
            shouldForward = true,
            status = LogStatus.FORWARDED,
            reason = "${crossedMilestone}m mark",
            cue = cue
        )
    }

    fun clearPackage(packageName: String) {
        stateByPackage.remove(packageName)
    }

    fun reset() {
        stateByPackage.clear()
        lastForwardedAtMs = 0L
    }
}
