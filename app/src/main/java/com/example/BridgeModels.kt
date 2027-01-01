package com.example

/**
 * Navigation app package monitored by [NavListenerService].
 */
data class MonitoredApp(
    val packageName: String,
    val label: String,
    val isEnabled: Boolean = true,
    val isDefault: Boolean = false
)

/**
 * Outcome recorded for each processed navigation notification.
 */
enum class LogStatus(val label: String) {
    FORWARDED("Forwarded"),
    WEAR_SENT("Wear P2P"),
    TEST_ALERT("Test"),
    SKIPPED_COOLDOWN("Cooldown"),
    SKIPPED_FILTER("Filtered"),
    SKIPPED_DUPLICATE("Duplicate"),
    PAUSED("Paused")
}

/**
 * Entry shown in the live mini-log (latest 5 entries displayed in UI).
 */
data class NavLogEntry(
    val id: Long,
    val timestampMs: Long,
    val sourceLabel: String,
    val arrow: String,
    val formattedTitle: String,
    val formattedBody: String,
    val status: LogStatus,
    val reason: String
)

/**
 * How navigation alerts are delivered to the Huawei Watch GT 6.
 */
enum class DeliveryMode(
    val label: String,
    val usesMirror: Boolean,
    val usesP2p: Boolean
) {
    MIRROR_ONLY("Mirror", usesMirror = true, usesP2p = false),
    P2P_ONLY("P2P Only", usesMirror = false, usesP2p = true),
    BOTH("Both", usesMirror = true, usesP2p = true);

    companion object {
        fun fromNameOrNull(raw: String?): DeliveryMode? {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
        }
    }
}

/**
 * Last cue formatted for the watch notification preview bezel.
 */
data class WatchCuePreview(
    val arrow: String,
    val title: String,
    val body: String,
    val sourceLabel: String,
    val timestampMs: Long,
    val distanceLabel: String?,
    val etaTime: String = "",
    val timeLeft: String = "",
    val laneHint: String = ""
)

/**
 * User-configurable bridge preferences persisted offline in SharedPreferences.
 */
data class BridgeConfig(
    val relayEnabled: Boolean = true,
    val cooldownSeconds: Int = DEFAULT_COOLDOWN_SECONDS,
    val p2pCountdownIntervalSeconds: Int = DEFAULT_P2P_COUNTDOWN_INTERVAL_SECONDS,
    val enabledMilestones: Set<Int> = DEFAULT_MILESTONES,
    val immediateArrivalEnabled: Boolean = true,
    val autoClearOnEnd: Boolean = true,
    val deliveryMode: DeliveryMode = DeliveryMode.BOTH,
    val monitoredApps: List<MonitoredApp> = DEFAULT_MONITORED_APPS,
    val wearEngineEnabled: Boolean = true,
    val wearEnginePeerPkg: String = DEFAULT_WATCH_PEER_PKG,
    val wearEnginePeerFingerprint: String = "",
    val updateRepo: String = DEFAULT_UPDATE_REPO
) {
    companion object {
        const val DEFAULT_COOLDOWN_SECONDS = 5
        const val MIN_COOLDOWN_SECONDS = 0
        const val MAX_COOLDOWN_SECONDS = 20
        const val DEFAULT_P2P_COUNTDOWN_INTERVAL_SECONDS = 3
        const val MIN_P2P_COUNTDOWN_INTERVAL_SECONDS = 1
        const val MAX_P2P_COUNTDOWN_INTERVAL_SECONDS = 10
        const val DEFAULT_WATCH_PEER_PKG = "com.rj.navbridge.watch"
        const val DEFAULT_UPDATE_REPO = "RJBinu/Navi-bridge"

        val ALL_MILESTONES = listOf(500, 200, 100, 50)
        val DEFAULT_MILESTONES = setOf(500, 200, 100, 50)

        const val PKG_GOOGLE_MAPS = "com.google.android.apps.maps"
        const val PKG_WAZE = "com.waze"

        val DEFAULT_MONITORED_APPS = listOf(
            MonitoredApp(
                packageName = PKG_GOOGLE_MAPS,
                label = "Google Maps",
                isEnabled = true,
                isDefault = true
            ),
            MonitoredApp(
                packageName = PKG_WAZE,
                label = "Waze",
                isEnabled = true,
                isDefault = true
            )
        )

        val QUICK_ADD_PRESETS = listOf(
            MonitoredApp("com.generalmagic.magicearth", "Magic Earth", isEnabled = true, isDefault = false),
            MonitoredApp("net.osmand", "OsmAnd", isEnabled = true, isDefault = false),
            MonitoredApp("com.sygic.aura", "Sygic", isEnabled = true, isDefault = false)
        )
    }
}
