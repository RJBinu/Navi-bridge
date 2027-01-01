package com.example

import com.example.ui.PermissionStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Formats a concise, privacy-safe plain-text diagnostics report that users can copy
 * from the Logs tab when troubleshooting real drives on their phone and Watch GT 6.
 */
object DiagnosticsReport {
    fun build(
        appVersion: String,
        versionCode: Int,
        packageId: String,
        config: BridgeConfig,
        permissions: PermissionStatus,
        isListenerConnected: Boolean,
        wearStatus: WearConnectionStatus,
        wearDiagnostics: WearDiagnosticsResult,
        logs: List<NavLogEntry>,
        generatedAtMs: Long = System.currentTimeMillis()
    ): String {
        val timeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val rowFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        val peerMatches = config.wearEnginePeerPkg.trim() == BridgeConfig.DEFAULT_WATCH_PEER_PKG
        val enabledApps = config.monitoredApps.filter { it.isEnabled }.joinToString(", ") { it.packageName }

        return buildString {
            appendLine("=== NavBridge Diagnostics Report ===")
            appendLine("Generated: ${timeFmt.format(Date(generatedAtMs))}")
            appendLine("App: v$appVersion ($versionCode) • $packageId")
            appendLine("Relay: ${if (config.relayEnabled) "ON" else "OFF"} • Mode: ${config.deliveryMode.label}")
            appendLine("Cooldown: ${config.cooldownSeconds}s • Silent P2P interval: ${config.p2pCountdownIntervalSeconds}s")
            appendLine("Milestones: ${config.enabledMilestones.sortedDescending().joinToString("m, ")}m")
            appendLine("Auto-clear on end: ${config.autoClearOnEnd}")
            appendLine("Peer package: ${config.wearEnginePeerPkg} (${if (peerMatches) "MATCH" else "EXPECTED ${BridgeConfig.DEFAULT_WATCH_PEER_PKG}"})")
            appendLine("Apps: ${enabledApps.ifEmpty { "none" }}")
            appendLine()
            appendLine("Permissions:")
            appendLine("- Notification access: ${permissions.notificationAccessGranted} (listener connected: $isListenerConnected)")
            appendLine("- Post notifications: ${permissions.postNotificationsGranted}")
            appendLine("- Battery unrestricted: ${permissions.batteryOptimizationIgnored}")
            appendLine()
            appendLine("Wear Engine:")
            appendLine("- Status: $wearStatus")
            appendLine("- Provider: ${wearDiagnostics.providerCheck.status} ${wearDiagnostics.providerCheck.detail}".trim())
            appendLine("- Auth: ${wearDiagnostics.authCheck.status} ${wearDiagnostics.authCheck.detail}".trim())
            appendLine("- Watch: ${wearDiagnostics.watchCheck.status} ${wearDiagnostics.watchCheck.detail}".trim())
            appendLine("- Handshake: ${wearDiagnostics.handshakeCheck.status} ${wearDiagnostics.handshakeCheck.detail}".trim())
            appendLine()
            appendLine("Recent Logs (${logs.size}):")
            if (logs.isEmpty()) {
                appendLine("- (none)")
            } else {
                logs.forEach { entry ->
                    appendLine(
                        "- ${rowFmt.format(Date(entry.timestampMs))} [${entry.status.label}] " +
                            "${entry.sourceLabel}: ${entry.formattedTitle} | ${entry.formattedBody} (${entry.reason})"
                    )
                }
            }
        }.trimEnd()
    }
}
