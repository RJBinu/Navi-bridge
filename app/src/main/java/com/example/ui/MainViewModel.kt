package com.example.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.PowerManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppUpdater
import com.example.BridgeConfig
import com.example.BridgeStore
import com.example.BuildConfig
import com.example.DeliveryMode
import com.example.DiagnosticsReport
import com.example.InstallLaunchResult
import com.example.LogStatus
import com.example.NavListenerService
import com.example.NavLogEntry
import com.example.NavNotifier
import com.example.NavParser
import com.example.RelayTileService
import com.example.UpdateUiState
import com.example.WatchCuePreview
import com.example.WearConnectionStatus
import com.example.WearDiagnosticsResult
import com.example.WearEngineSender
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

data class PermissionStatus(
    val notificationAccessGranted: Boolean = false,
    val postNotificationsGranted: Boolean = false,
    val batteryOptimizationIgnored: Boolean = false
)

data class MainUiState(
    val config: BridgeConfig = BridgeConfig(),
    val permissions: PermissionStatus = PermissionStatus(),
    val isListenerConnected: Boolean = false,
    val wearStatus: WearConnectionStatus = WearConnectionStatus.Idle,
    val wearPermissionGranted: Boolean? = null,
    val lastSentWearPayload: String? = null,
    val logs: List<NavLogEntry> = emptyList(),
    val lastCue: WatchCuePreview? = null,
    val packageInputError: String? = null,
    val updateState: UpdateUiState = UpdateUiState.Idle,
    val wearDiagnostics: WearDiagnosticsResult = WearDiagnosticsResult()
)

sealed interface UiFeedbackEvent {
    data class ShowMessage(val message: String) : UiFeedbackEvent
    data object RequestPostNotificationPermission : UiFeedbackEvent
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val wearEngineSender = WearEngineSender(application)
    private val _permissions = MutableStateFlow(PermissionStatus())
    private val _packageInputError = MutableStateFlow<String?>(null)
    private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    private val _events = MutableSharedFlow<UiFeedbackEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<UiFeedbackEvent> = _events.asSharedFlow()

    private var downloadJob: Job? = null
    private val downloadCancelled = AtomicBoolean(false)

    private var sampleCueIndex = 0

    private val sampleCues = listOf(
        Triple("200 m • Turn left", "King Fahd Rd", "Google Maps"),
        Triple("100 m • Roundabout take the 2nd exit", "Al Olaya St", "Waze"),
        Triple("300 m • Use the right 2 lanes to take exit 14B toward Downtown", "I-95 North", "Google Maps"),
        Triple("400 m • Speed camera ahead", "King Fahd Rd", "Waze"),
        Triple("250 m • Hazard reported ahead", "Corniche Rd", "Waze"),
        Triple("Now • Arrive at destination", "Kingdom Centre", "Waze")
    )

    val uiState: StateFlow<MainUiState> = combine(
        BridgeStore.config,
        _permissions,
        BridgeStore.isListenerConnected,
        combine(
            wearEngineSender.status,
            wearEngineSender.deviceManagerAuthorized,
            _updateState,
            wearEngineSender.diagnostics
        ) { status, auth, upd, diag ->
            Tuple4(status, auth, upd, diag)
        },
        combine(BridgeStore.logs, BridgeStore.lastCue, _packageInputError, wearEngineSender.lastSentPayload) { logs, cue, err, payload ->
            Tuple4(logs, cue, err, payload)
        }
    ) { config, permissions, connected, wearTuple, tuple ->
        MainUiState(
            config = config,
            permissions = permissions,
            isListenerConnected = connected,
            wearStatus = wearTuple.a,
            wearPermissionGranted = wearTuple.b,
            lastSentWearPayload = tuple.d,
            logs = tuple.a,
            lastCue = tuple.b,
            packageInputError = tuple.c,
            updateState = wearTuple.c,
            wearDiagnostics = wearTuple.d
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState(config = BridgeStore.config.value)
    )

    private data class Tuple4<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    init {
        BridgeStore.init(application)
        NavNotifier.ensureChannel(application)
        refreshPermissions()
        checkForUpdatesSilently()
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
        wearEngineSender.refreshDeviceStatus()
    }

    fun setRelayEnabled(enabled: Boolean) {
        BridgeStore.setRelayEnabled(enabled)
        if (!enabled) {
            NavNotifier.cancelActiveCue(getApplication())
        }
        RelayTileService.requestUpdate(getApplication())
    }

    fun setDeliveryMode(mode: DeliveryMode) {
        BridgeStore.setDeliveryMode(mode)
        if (!mode.usesMirror) {
            NavNotifier.cancelActiveCue(getApplication())
        }
        _events.tryEmit(UiFeedbackEvent.ShowMessage("Delivery mode: ${mode.label}"))
    }

    fun setWearEngineEnabled(enabled: Boolean) {
        BridgeStore.setWearEngineEnabled(enabled)
    }

    fun setWearEnginePeerConfig(pkg: String, fp: String) {
        val cleanedPkg = pkg.trim().ifBlank { BridgeConfig.DEFAULT_WATCH_PEER_PKG }
        BridgeStore.setWearEnginePeerConfig(cleanedPkg, fp.trim())
        _events.tryEmit(UiFeedbackEvent.ShowMessage("Saved watch peer settings ($cleanedPkg)"))
    }

    fun requestWearAuthorization(activity: Activity) {
        wearEngineSender.requestWearPermission(activity) { _, message ->
            _events.tryEmit(UiFeedbackEvent.ShowMessage(message))
        }
    }

    fun refreshWearStatus() {
        wearEngineSender.refreshDeviceStatus()
    }

    fun runWearDiagnostics() {
        val config = BridgeStore.config.value
        wearEngineSender.runHandshakeDiagnostics(
            peerPkg = config.wearEnginePeerPkg,
            peerFingerprint = config.wearEnginePeerFingerprint
        )
    }

    fun resetPeerPackageToDefault() {
        val fp = BridgeStore.config.value.wearEnginePeerFingerprint
        BridgeStore.setWearEnginePeerConfig(BridgeConfig.DEFAULT_WATCH_PEER_PKG, fp)
        _events.tryEmit(UiFeedbackEvent.ShowMessage("Peer package reset to ${BridgeConfig.DEFAULT_WATCH_PEER_PKG}"))
    }

    fun setCooldownSeconds(seconds: Int) {
        BridgeStore.setCooldownSeconds(seconds)
    }

    fun setP2pCountdownIntervalSeconds(seconds: Int) {
        BridgeStore.setP2pCountdownIntervalSeconds(seconds)
    }

    fun toggleMilestone(meters: Int) {
        BridgeStore.toggleMilestone(meters)
    }

    fun setImmediateArrivalEnabled(enabled: Boolean) {
        BridgeStore.setImmediateArrivalEnabled(enabled)
    }

    fun setAutoClearOnEnd(enabled: Boolean) {
        BridgeStore.setAutoClearOnEnd(enabled)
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
        val cue = NavParser.parse(title = rawTitle, text = rawBody, subText = "14:35 • 18 min")
        val config = BridgeStore.config.value
        val mode = config.deliveryMode
        val posted = if (mode.usesMirror) {
            NavNotifier.postCue(
                context = ctx,
                title = cue.formattedTitle,
                body = cue.formattedBody,
                sourceName = "$sourceLabel • Test"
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
            ) { success, msg ->
                val p2pMsg = if (success) "Watch P2P: Delivered" else "Watch P2P: $msg"
                _events.tryEmit(UiFeedbackEvent.ShowMessage(p2pMsg))
            }
        }

        val logStatus = when {
            mode == DeliveryMode.P2P_ONLY -> LogStatus.WEAR_SENT
            posted -> LogStatus.TEST_ALERT
            else -> LogStatus.SKIPPED_FILTER
        }
        val logReason = when {
            mode == DeliveryMode.P2P_ONLY -> "P2P test"
            posted -> "Sent to watch"
            else -> "Need notify perm"
        }

        BridgeStore.recordLog(
            sourceLabel = "$sourceLabel (Test)",
            arrow = cue.arrow,
            formattedTitle = cue.formattedTitle,
            formattedBody = cue.formattedBody,
            status = logStatus,
            reason = logReason,
            updatePreview = posted || mode == DeliveryMode.P2P_ONLY,
            distanceLabel = cue.distanceLabel,
            etaTime = cue.etaTime,
            timeLeft = cue.timeLeft,
            laneHint = cue.laneHint
        )

        if (mode == DeliveryMode.P2P_ONLY) {
            _events.tryEmit(UiFeedbackEvent.ShowMessage("Test P2P cue queued for watch"))
        } else if (posted) {
            _events.tryEmit(UiFeedbackEvent.ShowMessage("Test alert sent to nav_watch_bridge"))
        } else {
            _events.tryEmit(UiFeedbackEvent.RequestPostNotificationPermission)
            _events.tryEmit(UiFeedbackEvent.ShowMessage("Grant Notification permission to post watch alerts"))
        }
    }

    fun clearActiveCue() {
        val config = BridgeStore.config.value
        NavNotifier.cancelActiveCue(getApplication())
        BridgeStore.clearPreview()
        if (config.deliveryMode.usesP2p) {
            wearEngineSender.sendNavEnded(
                peerPkg = config.wearEnginePeerPkg,
                peerFingerprint = config.wearEnginePeerFingerprint
            )
        }
        _events.tryEmit(UiFeedbackEvent.ShowMessage("Active watch cue cleared"))
    }

    fun clearLogs() {
        BridgeStore.clearLogs()
    }

    fun buildDiagnosticsReport(): String {
        val state = uiState.value
        return DiagnosticsReport.build(
            appVersion = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            packageId = BuildConfig.APPLICATION_ID,
            config = state.config,
            permissions = state.permissions,
            isListenerConnected = state.isListenerConnected,
            wearStatus = state.wearStatus,
            wearDiagnostics = state.wearDiagnostics,
            logs = state.logs
        )
    }

    private fun checkForUpdatesSilently() {
        viewModelScope.launch {
            val result = AppUpdater.checkLatestRelease(
                rawRepo = BridgeConfig.DEFAULT_UPDATE_REPO,
                currentVersion = BuildConfig.VERSION_NAME
            )
            // Keep silent when offline, errored, or already up to date; only badge if an update exists.
            if (result is UpdateUiState.Available && _updateState.value is UpdateUiState.Idle) {
                _updateState.value = result
            }
        }
    }

    fun checkForUpdates() {
        val repo = BridgeConfig.DEFAULT_UPDATE_REPO
        _updateState.value = UpdateUiState.Checking
        viewModelScope.launch {
            _updateState.value = AppUpdater.checkLatestRelease(
                rawRepo = repo,
                currentVersion = BuildConfig.VERSION_NAME
            )
        }
    }

    fun downloadUpdate() {
        val release = when (val current = _updateState.value) {
            is UpdateUiState.Available -> current.release
            is UpdateUiState.Error -> return
            else -> return
        }
        if (release.apkDownloadUrl == null) {
            _updateState.value = UpdateUiState.Error("No APK file found in ${release.tagName}")
            return
        }

        downloadCancelled.set(false)
        downloadJob?.cancel()
        _updateState.value = UpdateUiState.Downloading(release, 0L, release.apkSizeBytes)

        downloadJob = viewModelScope.launch {
            val result = AppUpdater.downloadApk(
                context = getApplication(),
                release = release,
                onProgress = { downloaded, total ->
                    if (!downloadCancelled.get()) {
                        _updateState.value = UpdateUiState.Downloading(release, downloaded, total)
                    }
                },
                isCancelled = { downloadCancelled.get() }
            )

            result.onSuccess { apkFile ->
                _updateState.value = UpdateUiState.Downloaded(release, apkFile)
                _events.tryEmit(UiFeedbackEvent.ShowMessage("Update downloaded and ready to install"))
            }.onFailure { err ->
                if (downloadCancelled.get()) {
                    _updateState.value = UpdateUiState.Available(release)
                    _events.tryEmit(UiFeedbackEvent.ShowMessage("Download cancelled"))
                } else {
                    _updateState.value = UpdateUiState.Error(
                        err.message?.takeIf { it.isNotBlank() } ?: "Download failed"
                    )
                }
            }
        }
    }

    fun cancelUpdateDownload() {
        downloadCancelled.set(true)
        downloadJob?.cancel()
    }

    fun installDownloadedUpdate() {
        val downloaded = _updateState.value as? UpdateUiState.Downloaded ?: return
        when (AppUpdater.launchInstaller(getApplication(), downloaded.apkFile)) {
            InstallLaunchResult.LAUNCHED -> Unit
            InstallLaunchResult.PERMISSION_REQUIRED -> {
                _events.tryEmit(
                    UiFeedbackEvent.ShowMessage(
                        "Allow Install unknown apps for NavBridge, then tap Install Update again"
                    )
                )
            }
            InstallLaunchResult.FAILED -> {
                _events.tryEmit(UiFeedbackEvent.ShowMessage("Could not launch installer"))
            }
        }
    }
}
