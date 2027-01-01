package com.example

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight offline-first singleton backing both [NavListenerService] and the Compose UI.
 * Persists preferences in SharedPreferences and broadcasts live state via StateFlow.
 */
object BridgeStore {
    private const val PREFS_NAME = "nav_bridge_prefs"
    private const val KEY_RELAY_ENABLED = "relay_enabled"
    private const val KEY_COOLDOWN_SECONDS = "cooldown_seconds"
    private const val KEY_P2P_COUNTDOWN_INTERVAL = "p2p_countdown_interval_seconds"
    private const val KEY_MILESTONES = "enabled_milestones"
    private const val KEY_IMMEDIATE_ARRIVAL = "immediate_arrival"
    private const val KEY_AUTO_CLEAR_ON_END = "auto_clear_on_end"
    private const val KEY_DELIVERY_MODE = "delivery_mode"
    private const val KEY_MONITORED_APPS = "monitored_apps_json"
    private const val KEY_WEAR_ENGINE_ENABLED = "wear_engine_enabled"
    private const val KEY_WEAR_ENGINE_PEER_PKG = "wear_engine_peer_pkg"
    private const val KEY_WEAR_ENGINE_PEER_FP = "wear_engine_peer_fp"
    private const val KEY_UPDATE_REPO = "update_github_repo"
    private const val KEY_LOGS_JSON = "relay_logs_json"

    const val MAX_VISIBLE_LOGS = 30

    @Volatile
    private var prefs: SharedPreferences? = null
    private val nextLogId = AtomicLong(1L)

    private val _config = MutableStateFlow(BridgeConfig())
    val config: StateFlow<BridgeConfig> = _config.asStateFlow()

    private val _logs = MutableStateFlow<List<NavLogEntry>>(emptyList())
    val logs: StateFlow<List<NavLogEntry>> = _logs.asStateFlow()

    private val _lastCue = MutableStateFlow<WatchCuePreview?>(null)
    val lastCue: StateFlow<WatchCuePreview?> = _lastCue.asStateFlow()

    private val _isListenerConnected = MutableStateFlow(false)
    val isListenerConnected: StateFlow<Boolean> = _isListenerConnected.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            _config.value = loadConfig(sp)
            val savedLogs = loadLogs(sp)
            if (savedLogs.isNotEmpty()) {
                _logs.value = savedLogs
                val maxId = savedLogs.maxOf { it.id }
                nextLogId.set(maxId + 1L)
            }
        }
    }

    fun setListenerConnected(connected: Boolean) {
        _isListenerConnected.value = connected
    }

    fun setRelayEnabled(enabled: Boolean) {
        updateConfig { it.copy(relayEnabled = enabled) }
    }

    fun setCooldownSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(
            BridgeConfig.MIN_COOLDOWN_SECONDS,
            BridgeConfig.MAX_COOLDOWN_SECONDS
        )
        updateConfig { it.copy(cooldownSeconds = clamped) }
    }

    fun setP2pCountdownIntervalSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(
            BridgeConfig.MIN_P2P_COUNTDOWN_INTERVAL_SECONDS,
            BridgeConfig.MAX_P2P_COUNTDOWN_INTERVAL_SECONDS
        )
        updateConfig { it.copy(p2pCountdownIntervalSeconds = clamped) }
    }

    fun toggleMilestone(meters: Int) {
        updateConfig { current ->
            val updated = current.enabledMilestones.toMutableSet()
            if (!updated.add(meters)) {
                updated.remove(meters)
            }
            current.copy(enabledMilestones = updated)
        }
    }

    fun setImmediateArrivalEnabled(enabled: Boolean) {
        updateConfig { it.copy(immediateArrivalEnabled = enabled) }
    }

    fun setAutoClearOnEnd(enabled: Boolean) {
        updateConfig { it.copy(autoClearOnEnd = enabled) }
    }

    fun setDeliveryMode(mode: DeliveryMode) {
        updateConfig {
            it.copy(
                deliveryMode = mode,
                wearEngineEnabled = mode.usesP2p
            )
        }
    }

    fun setWearEngineEnabled(enabled: Boolean) {
        updateConfig { current ->
            val nextMode = when {
                enabled && current.deliveryMode == DeliveryMode.MIRROR_ONLY -> DeliveryMode.BOTH
                !enabled && current.deliveryMode.usesP2p -> DeliveryMode.MIRROR_ONLY
                else -> current.deliveryMode
            }
            current.copy(
                deliveryMode = nextMode,
                wearEngineEnabled = nextMode.usesP2p
            )
        }
    }

    fun setWearEnginePeerConfig(peerPkg: String, peerFingerprint: String) {
        updateConfig {
            it.copy(
                wearEnginePeerPkg = peerPkg.trim(),
                wearEnginePeerFingerprint = peerFingerprint.trim()
            )
        }
    }

    fun setUpdateRepo(repo: String) {
        updateConfig { it.copy(updateRepo = repo.trim()) }
    }

    fun toggleAppEnabled(packageName: String) {
        updateConfig { current ->
            val updated = current.monitoredApps.map { app ->
                if (app.packageName == packageName) app.copy(isEnabled = !app.isEnabled) else app
            }
            current.copy(monitoredApps = updated)
        }
    }

    fun addCustomApp(packageName: String, label: String? = null): Boolean {
        val cleaned = packageName.trim().lowercase()
        if (!isValidPackageName(cleaned)) return false
        val current = _config.value
        if (current.monitoredApps.any { it.packageName.equals(cleaned, ignoreCase = true) }) {
            return false
        }
        val derivedLabel = label?.trim()?.takeIf { it.isNotEmpty() }
            ?: cleaned.substringAfterLast('.')
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                .ifBlank { cleaned }

        val newApp = MonitoredApp(
            packageName = cleaned,
            label = derivedLabel,
            isEnabled = true,
            isDefault = false
        )
        updateConfig { it.copy(monitoredApps = it.monitoredApps + newApp) }
        return true
    }

    fun removeCustomApp(packageName: String) {
        updateConfig { current ->
            val updated = current.monitoredApps.filterNot {
                !it.isDefault && it.packageName == packageName
            }
            current.copy(monitoredApps = updated)
        }
    }

    fun recordLog(
        sourceLabel: String,
        arrow: String,
        formattedTitle: String,
        formattedBody: String,
        status: LogStatus,
        reason: String,
        timestampMs: Long = System.currentTimeMillis(),
        updatePreview: Boolean = false,
        distanceLabel: String? = null,
        etaTime: String = "",
        timeLeft: String = "",
        laneHint: String = ""
    ) {
        val entry = NavLogEntry(
            id = nextLogId.getAndIncrement(),
            timestampMs = timestampMs,
            sourceLabel = sourceLabel,
            arrow = arrow,
            formattedTitle = formattedTitle,
            formattedBody = formattedBody,
            status = status,
            reason = reason
        )
        val updated = (listOf(entry) + _logs.value).take(MAX_VISIBLE_LOGS)
        _logs.value = updated
        prefs?.let { saveLogs(it, updated) }

        if (updatePreview) {
            _lastCue.value = WatchCuePreview(
                arrow = arrow,
                title = formattedTitle,
                body = formattedBody,
                sourceLabel = sourceLabel,
                timestampMs = timestampMs,
                distanceLabel = distanceLabel,
                etaTime = etaTime,
                timeLeft = timeLeft,
                laneHint = laneHint
            )
        }
    }

    fun clearLogs() {
        _logs.value = emptyList()
        prefs?.edit()?.remove(KEY_LOGS_JSON)?.apply()
    }

    fun clearPreview() {
        _lastCue.value = null
    }

    fun isValidPackageName(pkg: String): Boolean {
        return PACKAGE_NAME_REGEX.matches(pkg.trim())
    }

    private fun updateConfig(transform: (BridgeConfig) -> BridgeConfig) {
        val next = transform(_config.value)
        _config.value = next
        prefs?.let { saveConfig(it, next) }
    }

    private fun loadConfig(sp: SharedPreferences): BridgeConfig {
        val relayEnabled = sp.getBoolean(KEY_RELAY_ENABLED, true)
        val cooldown = sp.getInt(KEY_COOLDOWN_SECONDS, BridgeConfig.DEFAULT_COOLDOWN_SECONDS)
            .coerceIn(BridgeConfig.MIN_COOLDOWN_SECONDS, BridgeConfig.MAX_COOLDOWN_SECONDS)
        val p2pInterval = sp.getInt(
            KEY_P2P_COUNTDOWN_INTERVAL,
            BridgeConfig.DEFAULT_P2P_COUNTDOWN_INTERVAL_SECONDS
        ).coerceIn(
            BridgeConfig.MIN_P2P_COUNTDOWN_INTERVAL_SECONDS,
            BridgeConfig.MAX_P2P_COUNTDOWN_INTERVAL_SECONDS
        )
        val savedMilestones = sp.getStringSet(KEY_MILESTONES, null)
            ?.mapNotNull { it.toIntOrNull() }
            ?.toSet()
            ?: BridgeConfig.DEFAULT_MILESTONES
        val immediateArrival = sp.getBoolean(KEY_IMMEDIATE_ARRIVAL, true)
        val autoClearOnEnd = sp.getBoolean(KEY_AUTO_CLEAR_ON_END, true)
        val wearEngineLegacy = sp.getBoolean(KEY_WEAR_ENGINE_ENABLED, true)
        val savedMode = DeliveryMode.fromNameOrNull(sp.getString(KEY_DELIVERY_MODE, null))
            ?: if (wearEngineLegacy) DeliveryMode.BOTH else DeliveryMode.MIRROR_ONLY
        val peerPkg = sp.getString(KEY_WEAR_ENGINE_PEER_PKG, BridgeConfig.DEFAULT_WATCH_PEER_PKG)
            ?: BridgeConfig.DEFAULT_WATCH_PEER_PKG
        val peerFp = sp.getString(KEY_WEAR_ENGINE_PEER_FP, "") ?: ""
        val updateRepo = sp.getString(KEY_UPDATE_REPO, BridgeConfig.DEFAULT_UPDATE_REPO)
            ?.trim()
            ?.ifBlank { BridgeConfig.DEFAULT_UPDATE_REPO }
            ?: BridgeConfig.DEFAULT_UPDATE_REPO
        val appsJson = sp.getString(KEY_MONITORED_APPS, null)
        val apps = parseAppsJson(appsJson) ?: BridgeConfig.DEFAULT_MONITORED_APPS

        return BridgeConfig(
            relayEnabled = relayEnabled,
            cooldownSeconds = cooldown,
            p2pCountdownIntervalSeconds = p2pInterval,
            enabledMilestones = savedMilestones,
            immediateArrivalEnabled = immediateArrival,
            autoClearOnEnd = autoClearOnEnd,
            deliveryMode = savedMode,
            monitoredApps = apps,
            wearEngineEnabled = savedMode.usesP2p,
            wearEnginePeerPkg = peerPkg,
            wearEnginePeerFingerprint = peerFp,
            updateRepo = updateRepo
        )
    }

    private fun saveConfig(sp: SharedPreferences, config: BridgeConfig) {
        val array = JSONArray()
        config.monitoredApps.forEach { app ->
            val obj = JSONObject()
                .put("pkg", app.packageName)
                .put("label", app.label)
                .put("enabled", app.isEnabled)
                .put("default", app.isDefault)
            array.put(obj)
        }

        sp.edit()
            .putBoolean(KEY_RELAY_ENABLED, config.relayEnabled)
            .putInt(KEY_COOLDOWN_SECONDS, config.cooldownSeconds)
            .putInt(KEY_P2P_COUNTDOWN_INTERVAL, config.p2pCountdownIntervalSeconds)
            .putStringSet(KEY_MILESTONES, config.enabledMilestones.map { it.toString() }.toSet())
            .putBoolean(KEY_IMMEDIATE_ARRIVAL, config.immediateArrivalEnabled)
            .putBoolean(KEY_AUTO_CLEAR_ON_END, config.autoClearOnEnd)
            .putString(KEY_DELIVERY_MODE, config.deliveryMode.name)
            .putBoolean(KEY_WEAR_ENGINE_ENABLED, config.deliveryMode.usesP2p)
            .putString(KEY_WEAR_ENGINE_PEER_PKG, config.wearEnginePeerPkg)
            .putString(KEY_WEAR_ENGINE_PEER_FP, config.wearEnginePeerFingerprint)
            .putString(KEY_UPDATE_REPO, config.updateRepo)
            .putString(KEY_MONITORED_APPS, array.toString())
            .apply()
    }

    private fun saveLogs(sp: SharedPreferences, logs: List<NavLogEntry>) {
        val array = JSONArray()
        logs.take(MAX_VISIBLE_LOGS).forEach { entry ->
            array.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("ts", entry.timestampMs)
                    .put("src", entry.sourceLabel)
                    .put("arrow", entry.arrow)
                    .put("title", entry.formattedTitle)
                    .put("body", entry.formattedBody)
                    .put("status", entry.status.name)
                    .put("reason", entry.reason)
            )
        }
        sp.edit().putString(KEY_LOGS_JSON, array.toString()).apply()
    }

    private fun loadLogs(sp: SharedPreferences): List<NavLogEntry> {
        val raw = sp.getString(KEY_LOGS_JSON, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val statusName = obj.optString("status")
                    val status = LogStatus.entries.firstOrNull { it.name == statusName }
                        ?: LogStatus.FORWARDED
                    add(
                        NavLogEntry(
                            id = obj.optLong("id", (i + 1).toLong()),
                            timestampMs = obj.optLong("ts", 0L),
                            sourceLabel = obj.optString("src"),
                            arrow = obj.optString("arrow", "➤"),
                            formattedTitle = obj.optString("title"),
                            formattedBody = obj.optString("body"),
                            status = status,
                            reason = obj.optString("reason")
                        )
                    )
                }
            }.take(MAX_VISIBLE_LOGS)
        }.getOrDefault(emptyList())
    }

    private fun parseAppsJson(raw: String?): List<MonitoredApp>? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val pkg = obj.optString("pkg").trim()
                    if (pkg.isNotEmpty()) {
                        add(
                            MonitoredApp(
                                packageName = pkg,
                                label = obj.optString("label", pkg),
                                isEnabled = obj.optBoolean("enabled", true),
                                isDefault = obj.optBoolean("default", false)
                            )
                        )
                    }
                }
            }.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private val PACKAGE_NAME_REGEX = Regex("""^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z][a-zA-Z0-9_]*)+$""")
}
