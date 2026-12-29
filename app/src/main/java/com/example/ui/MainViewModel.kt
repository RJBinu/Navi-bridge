package com.example.ui

import android.app.Application
import android.content.Context
import android.os.PowerManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BridgeConfig
import com.example.BridgeStore
import com.example.LogStatus
import com.example.NavListenerService
import com.example.NavLogEntry
import com.example.NavNotifier
import com.example.NavParser
import com.example.WatchCuePreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class PermissionStatus(
    val notificationAccessGranted: Boolean = false,
    val postNotificationsGranted: Boolean = false,
    val batteryOptimizationIgnored: Boolean = false
)

data class MainUiState(
    val config: BridgeConfig = BridgeConfig(),
    val permissions: PermissionStatus = PermissionStatus(),
    val isListenerConnected: Boolean = false,
    val logs: List<NavLogEntry> = emptyList(),
    val lastCue: WatchCuePreview? = null,
    val packageInputError: String? = null
)

sealed interface UiFeedbackEvent {
    data class ShowMessage(val message: String) : UiFeedbackEvent
    data object RequestPostNotificationPermission : UiFeedbackEvent
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val _permissions = MutableStateFlow(PermissionStatus())
    private val _packageInputError = MutableStateFlow<String?>(null)
    private val _events = MutableSharedFlow<UiFeedbackEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<UiFeedbackEvent> = _events.asSharedFlow()

    private var sampleCueIndex = 0

    private val sampleCues = listOf(
        Triple("200 m • Turn left", "King Fahd Rd", "Google Maps"),
        Triple("100 m • Roundabout take the 2nd exit", "Al Olaya St", "Waze"),
        Triple("50 m • Slight right", "Prince Sultan Blvd", "Google Maps"),
        Triple("Now • Arrive at destination", "Kingdom Centre", "Waze")
    )

    val uiState: StateFlow<MainUiState> = combine(
        BridgeStore.config,
        _permissions,
        BridgeStore.isListenerConnected,
        BridgeStore.logs,
        combine(BridgeStore.lastCue, _packageInputError) { cue, err -> cue to err }
    ) { config, permissions, connected, logs, cueAndErr ->
        MainUiState(
            config = config,
            permissions = permissions,
            isListenerConnected = connected,
            logs = logs,
            lastCue = cueAndErr.first,
            packageInputError = cueAndErr.second
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState(config = BridgeStore.config.value)
    )

    init {
        BridgeStore.init(application)
        NavNotifier.ensureChannel(application)
        refreshPermissions()
    }

    fun refreshPermissions() {
        val ctx = getApplication<Application>()
        val notifAccess = NavListenerService.isNotificationAccessGranted(ctx)
        val postNotif = NavNotifier.hasPostNotificationPermission(ctx)
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val batteryIgnored = pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: false

        _permissions.value = PermissionStatus(
            notificationAccessGranted = notifAccess,
            postNotificationsGranted = postNotif,
            batteryOptimizationIgnored = batteryIgnored
        )
    }

    fun setRelayEnabled(enabled: Boolean) {
        BridgeStore.setRelayEnabled(enabled)
        if (!enabled) {
            NavNotifier.cancelActiveCue(getApplication())
        }
    }

    fun setCooldownSeconds(seconds: Int) {
        BridgeStore.setCooldownSeconds(seconds)
    }

    fun toggleMilestone(meters: Int) {
        BridgeStore.toggleMilestone(meters)
    }

    fun setImmediateArrivalEnabled(enabled: Boolean) {
        BridgeStore.setImmediateArrivalEnabled(enabled)
    }

    fun toggleAppEnabled(packageName: String) {
        BridgeStore.toggleAppEnabled(packageName)
    }

    fun addCustomPackage(rawInput: String, presetLabel: String? = null): Boolean {
        val cleaned = rawInput.trim()
        if (!BridgeStore.isValidPackageName(cleaned)) {
            _packageInputError.value = "Enter a valid package name (e.g. com.example.nav)"
            return false
        }
        val exists = BridgeStore.config.value.monitoredApps.any {
            it.packageName.equals(cleaned, ignoreCase = true)
        }
        if (exists) {
            _packageInputError.value = "That package is already in the list"
            return false
        }
        _packageInputError.value = null
        return BridgeStore.addCustomApp(cleaned, presetLabel)
    }

    fun clearPackageError() {
        _packageInputError.value = null
    }

    fun removeCustomPackage(packageName: String) {
        BridgeStore.removeCustomApp(packageName)
    }

    fun sendTestAlert() {
        val ctx = getApplication<Application>()
        refreshPermissions()

        val (rawTitle, rawBody, sourceLabel) = sampleCues[sampleCueIndex % sampleCues.size]
        sampleCueIndex += 1
        val cue = NavParser.parse(title = rawTitle, text = rawBody)
        val posted = NavNotifier.postCue(
            context = ctx,
            title = cue.formattedTitle,
            body = cue.formattedBody,
            sourceName = "$sourceLabel • Test"
        )

        BridgeStore.recordLog(
            sourceLabel = "$sourceLabel (Test)",
            arrow = cue.arrow,
            formattedTitle = cue.formattedTitle,
            formattedBody = cue.formattedBody,
            status = if (posted) LogStatus.TEST_ALERT else LogStatus.SKIPPED_FILTER,
            reason = if (posted) "Sent to watch" else "Need notify perm",
            updatePreview = true,
            distanceLabel = cue.distanceLabel
        )

        if (posted) {
            _events.tryEmit(UiFeedbackEvent.ShowMessage("Test alert sent to nav_watch_bridge"))
        } else {
            _events.tryEmit(UiFeedbackEvent.RequestPostNotificationPermission)
            _events.tryEmit(UiFeedbackEvent.ShowMessage("Grant Notification permission to post watch alerts"))
        }
    }

    fun clearActiveCue() {
        NavNotifier.cancelActiveCue(getApplication())
        BridgeStore.clearPreview()
        _events.tryEmit(UiFeedbackEvent.ShowMessage("Active watch cue cleared"))
    }

    fun clearLogs() {
        BridgeStore.clearLogs()
    }
}
