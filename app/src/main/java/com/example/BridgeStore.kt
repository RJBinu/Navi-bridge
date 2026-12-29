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
    private const val KEY_MILESTONES = "enabled_milestones"
    private const val KEY_IMMEDIATE_ARRIVAL = "immediate_arrival"
    private const val KEY_MONITORED_APPS = "monitored_apps_json"

    const val MAX_VISIBLE_LOGS = 5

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
        distanceLabel: String? = null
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

        if (updatePreview) {
            _lastCue.value = WatchCuePreview(
                arrow = arrow,
                title = formattedTitle,
                body = formattedBody,
                sourceLabel = sourceLabel,
                timestampMs = timestampMs,
                distanceLabel = distanceLabel
            )
        }
    }

    fun clearLogs() {
        _logs.value = emptyList()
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
        val savedMilestones = sp.getStringSet(KEY_MILESTONES, null)
            ?.mapNotNull { it.toIntOrNull() }
            ?.toSet()
            ?: BridgeConfig.DEFAULT_MILESTONES
        val immediateArrival = sp.getBoolean(KEY_IMMEDIATE_ARRIVAL, true)
        val appsJson = sp.getString(KEY_MONITORED_APPS, null)
        val apps = parseAppsJson(appsJson) ?: BridgeConfig.DEFAULT_MONITORED_APPS

        return BridgeConfig(
            relayEnabled = relayEnabled,
            cooldownSeconds = cooldown,
            enabledMilestones = savedMilestones,
            immediateArrivalEnabled = immediateArrival,
            monitoredApps = apps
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
            .putStringSet(KEY_MILESTONES, config.enabledMilestones.map { it.toString() }.toSet())
            .putBoolean(KEY_IMMEDIATE_ARRIVAL, config.immediateArrivalEnabled)
            .putString(KEY_MONITORED_APPS, array.toString())
            .apply()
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
