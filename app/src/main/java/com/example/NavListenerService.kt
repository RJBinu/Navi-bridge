package com.example

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils

/**
 * Listens for ongoing turn-by-turn navigation notifications from Google Maps, Waze,
 * and user-configured custom package names, applies smart deduplication & milestone
 * throttling, and reposts clean watch-friendly alerts on channel `nav_watch_bridge`.
 */
class NavListenerService : NotificationListenerService() {

    private val filterEngine = NavFilterEngine()
    private val wearEngineSender by lazy { WearEngineSender(this) }

    override fun onCreate() {
        super.onCreate()
        BridgeStore.init(this)
        NavNotifier.ensureChannel(this)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        BridgeStore.init(this)
        BridgeStore.setListenerConnected(true)
        wearEngineSender.refreshDeviceStatus()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        BridgeStore.setListenerConnected(false)
        // Request the system to rebind the listener automatically if dropped by OS memory pressure.
        runCatching {
            requestRebind(ComponentName(this, NavListenerService::class.java))
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return

        // Never intercept our own bridged notifications.
        if (pkg == packageName) return

        BridgeStore.init(this)
        val config = BridgeStore.config.value

        val monitoredApp = config.monitoredApps.firstOrNull {
            it.isEnabled && it.packageName.equals(pkg, ignoreCase = true)
        } ?: return

        val notification = sbn.notification ?: return

        // Only inspect ongoing / navigation-category notifications to ignore promo/review alerts.
        val isNavLike = sbn.isOngoing ||
            notification.category == Notification.CATEGORY_NAVIGATION ||
            (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        if (!isNavLike) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val textRaw = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val text = textRaw.ifEmpty { bigText }
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()

        if (title.isEmpty() && text.isEmpty()) return

        val cue = NavParser.parse(title = title, text = text, subText = subText)
        val nowMs = System.currentTimeMillis()
        val decision = filterEngine.evaluate(
            packageName = pkg,
            cue = cue,
            config = config,
            nowMs = nowMs
        )

        val mode = config.deliveryMode

        if (decision.shouldForward) {
            val posted = if (mode.usesMirror) {
                NavNotifier.postCue(
                    context = this,
                    title = cue.formattedTitle,
                    body = cue.formattedBody,
                    sourceName = monitoredApp.label
                )
            } else {
                false
            }

            if (mode.usesP2p) {
                wearEngineSender.sendNavCue(
                    cue = cue,
                    buzz = true,
                    peerPkg = config.wearEnginePeerPkg,
                    peerFingerprint = config.wearEnginePeerFingerprint
                )
            }

            val logStatus = when {
                mode == DeliveryMode.P2P_ONLY -> LogStatus.WEAR_SENT
                posted -> decision.status
                else -> LogStatus.SKIPPED_FILTER
            }
            val logReason = when {
                mode == DeliveryMode.P2P_ONLY -> "P2P • ${decision.reason}"
                posted -> decision.reason
                else -> "No notify perm"
            }
            val shouldUpdatePreview = posted || mode == DeliveryMode.P2P_ONLY

            BridgeStore.recordLog(
                sourceLabel = monitoredApp.label,
                arrow = cue.arrow,
                formattedTitle = cue.formattedTitle,
                formattedBody = cue.formattedBody,
                status = logStatus,
                reason = logReason,
                timestampMs = nowMs,
                updatePreview = shouldUpdatePreview,
                distanceLabel = cue.distanceLabel,
                etaTime = cue.etaTime,
                timeLeft = cue.timeLeft,
                laneHint = cue.laneHint
            )
        } else {
            // Stream throttled silent countdown updates to watch companion app (buzz = false)
            if (mode.usesP2p &&
                decision.status == LogStatus.SKIPPED_FILTER &&
                filterEngine.shouldSendSilentP2pUpdate(config = config, nowMs = nowMs)
            ) {
                wearEngineSender.sendNavCue(
                    cue = cue,
                    buzz = false,
                    peerPkg = config.wearEnginePeerPkg,
                    peerFingerprint = config.wearEnginePeerFingerprint
                )
            }

            // Avoid flooding the log with identical duplicate ticks.
            if (decision.status != LogStatus.SKIPPED_DUPLICATE) {
                BridgeStore.recordLog(
                    sourceLabel = monitoredApp.label,
                    arrow = cue.arrow,
                    formattedTitle = cue.formattedTitle,
                    formattedBody = cue.formattedBody,
                    status = decision.status,
                    reason = decision.reason,
                    timestampMs = nowMs,
                    updatePreview = false,
                    distanceLabel = cue.distanceLabel,
                    etaTime = cue.etaTime,
                    timeLeft = cue.timeLeft,
                    laneHint = cue.laneHint
                )
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        val wasActiveNav = filterEngine.hasPackage(pkg)
        filterEngine.clearPackage(pkg)

        if (!wasActiveNav) return

        BridgeStore.init(this)
        val config = BridgeStore.config.value
        val isMonitored = config.monitoredApps.any {
            it.isEnabled && it.packageName.equals(pkg, ignoreCase = true)
        }
        if (!isMonitored || !config.autoClearOnEnd) return

        // Only clear the watch if no other monitored nav app still has an active cue.
        if (!filterEngine.hasAnyActivePackage()) {
            NavNotifier.cancelActiveCue(this)
            BridgeStore.clearPreview()
            if (config.deliveryMode.usesP2p) {
                wearEngineSender.sendNavEnded(
                    peerPkg = config.wearEnginePeerPkg,
                    peerFingerprint = config.wearEnginePeerFingerprint
                )
            }
            val sourceLabel = config.monitoredApps
                .firstOrNull { it.packageName.equals(pkg, ignoreCase = true) }
                ?.label ?: pkg
            BridgeStore.recordLog(
                sourceLabel = sourceLabel,
                arrow = "■",
                formattedTitle = "■ Navigation ended",
                formattedBody = "Cleared active watch alert",
                status = LogStatus.FORWARDED,
                reason = "Auto-cleared",
                updatePreview = false
            )
        }
    }

    override fun onDestroy() {
        BridgeStore.setListenerConnected(false)
        super.onDestroy()
    }

    companion object {
        /**
         * Returns true when this app is enabled inside Android's Notification Access settings.
         */
        fun isNotificationAccessGranted(context: Context): Boolean {
            val enabledListeners = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false

            if (TextUtils.isEmpty(enabledListeners)) return false
            val target = ComponentName(context, NavListenerService::class.java).flattenToString()
            return enabledListeners.split(':').any { entry ->
                entry.equals(target, ignoreCase = true) ||
                    entry.startsWith("${context.packageName}/", ignoreCase = true)
            }
        }
    }
}
