package com.example

import android.app.Activity
import android.content.Context
import android.util.Log
import com.huawei.wearengine.HiWear
import com.huawei.wearengine.auth.AuthCallback
import com.huawei.wearengine.auth.AuthClient
import com.huawei.wearengine.auth.Permission
import com.huawei.wearengine.device.Device
import com.huawei.wearengine.device.DeviceClient
import com.huawei.wearengine.p2p.Message
import com.huawei.wearengine.p2p.P2pClient
import com.huawei.wearengine.p2p.PingCallback
import com.huawei.wearengine.p2p.SendCallback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.Locale

sealed interface WearConnectionStatus {
    data object Idle : WearConnectionStatus
    data object Checking : WearConnectionStatus
    data class Connected(val deviceName: String, val model: String) : WearConnectionStatus
    data class Disconnected(val reason: String) : WearConnectionStatus
    data class PermissionPending(val message: String) : WearConnectionStatus
}

enum class DiagnosticStatus {
    IDLE,
    RUNNING,
    OK,
    WARN,
    FAIL
}

data class DiagnosticCheck(
    val status: DiagnosticStatus = DiagnosticStatus.IDLE,
    val detail: String = ""
)

data class WearDiagnosticsResult(
    val isRunning: Boolean = false,
    val lastRunAtMs: Long? = null,
    val peerPkgChecked: String = BridgeConfig.DEFAULT_WATCH_PEER_PKG,
    val providerCheck: DiagnosticCheck = DiagnosticCheck(),
    val authCheck: DiagnosticCheck = DiagnosticCheck(),
    val watchCheck: DiagnosticCheck = DiagnosticCheck(),
    val handshakeCheck: DiagnosticCheck = DiagnosticCheck()
)

/**
 * P2P sender helper that communicates with the Huawei Watch GT 6 companion app
 * via Huawei Wear Engine SDK.
 *
 * Transmits compact JSON payloads containing:
 * { etaTime, timeLeft, arrowSymbol, distance, street, buzz }
 *
 * Automatically handles Android 11+ provider visibility, Huawei Health authorization
 * (`Permission.DEVICE_MANAGER`), and falls back safely when permissions are pending
 * or no watch is currently paired.
 */
class WearEngineSender(private val context: Context) {

    private val deviceClient: DeviceClient by lazy { HiWear.getDeviceClient(context) }
    private val p2pClient: P2pClient by lazy { HiWear.getP2pClient(context) }
    private val authClient: AuthClient by lazy { HiWear.getAuthClient(context) }

    private val _status = MutableStateFlow<WearConnectionStatus>(WearConnectionStatus.Idle)
    val status: StateFlow<WearConnectionStatus> = _status.asStateFlow()

    private val _deviceManagerAuthorized = MutableStateFlow<Boolean?>(null)
    val deviceManagerAuthorized: StateFlow<Boolean?> = _deviceManagerAuthorized.asStateFlow()

    private val _lastSentPayload = MutableStateFlow<String?>(null)
    val lastSentPayload: StateFlow<String?> = _lastSentPayload.asStateFlow()

    private val _diagnostics = MutableStateFlow(WearDiagnosticsResult())
    val diagnostics: StateFlow<WearDiagnosticsResult> = _diagnostics.asStateFlow()

    /**
     * Verifies Huawei Health's Wear Engine provider is visible and installed before invoking
     * the Wear Engine SDK, avoiding ActivityThread / WearEngineClientInner errors on devices
     * or emulators without Huawei Health.
     */
    fun isHuaweiHealthProviderAvailable(): Boolean {
        return try {
            context.packageManager.resolveContentProvider(HUAWEI_HEALTH_PROVIDER, 0) != null
        } catch (e: Exception) {
            Log.w(TAG, "Unable to resolve Huawei Health provider: ${e.message}")
            false
        }
    }

    /**
     * Requests Huawei Health user consent for [Permission.DEVICE_MANAGER] via [AuthClient].
     * Once AppGallery Connect approves Wear Engine access, calling this lets Huawei Health
     * prompt the user to authorize bonded device lookup and P2P communication.
     */
    fun requestWearPermission(
        activity: Activity,
        onResult: ((granted: Boolean, message: String) -> Unit)? = null
    ) {
        if (!isHuaweiHealthProviderAvailable()) {
            _deviceManagerAuthorized.value = false
            val msg = "Huawei Health app not installed or unavailable"
            _status.value = WearConnectionStatus.Disconnected(msg)
            onResult?.invoke(false, msg)
            return
        }

        try {
            val activityAuthClient = HiWear.getAuthClient(activity)
            activityAuthClient.requestPermission(
                object : AuthCallback {
                    override fun onOk(permissions: Array<out Permission>?) {
                        val granted = permissions?.any {
                            it.name == Permission.DEVICE_MANAGER.name
                        } ?: true
                        _deviceManagerAuthorized.value = granted
                        if (granted) {
                            refreshDeviceStatus()
                            onResult?.invoke(true, "Wear Engine authorized")
                        } else {
                            _status.value = WearConnectionStatus.PermissionPending(
                                "DEVICE_MANAGER permission was not granted"
                            )
                            onResult?.invoke(false, "Permission not granted")
                        }
                    }

                    override fun onCancel() {
                        _deviceManagerAuthorized.value = false
                        _status.value = WearConnectionStatus.PermissionPending(
                            "Wear Engine authorization cancelled"
                        )
                        onResult?.invoke(false, "Authorization cancelled")
                    }
                },
                Permission.DEVICE_MANAGER
            ).addOnFailureListener { error ->
                val errMsg = error.message.orEmpty().ifBlank {
                    "Wear Engine authorization pending in AppGallery Connect"
                }
                _deviceManagerAuthorized.value = false
                _status.value = WearConnectionStatus.PermissionPending(errMsg)
                onResult?.invoke(false, errMsg)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Wear Engine auth request failed safely: ${e.message}")
            val errMsg = e.message.orEmpty().ifBlank { "AppGallery Connect authorization pending" }
            _deviceManagerAuthorized.value = false
            _status.value = WearConnectionStatus.PermissionPending(errMsg)
            onResult?.invoke(false, errMsg)
        }
    }

    /**
     * Checks DEVICE_MANAGER authorization and whether a Huawei Watch GT device is bonded
     * and connected in Huawei Health.
     */
    fun refreshDeviceStatus(onResult: ((WearConnectionStatus) -> Unit)? = null) {
        if (!isHuaweiHealthProviderAvailable()) {
            _deviceManagerAuthorized.value = null
            val unavailable = WearConnectionStatus.Disconnected(
                "Huawei Health app not installed or unavailable"
            )
            _status.value = unavailable
            onResult?.invoke(unavailable)
            return
        }

        _status.value = WearConnectionStatus.Checking
        try {
            authClient.checkPermission(Permission.DEVICE_MANAGER)
                .addOnSuccessListener { granted ->
                    _deviceManagerAuthorized.value = granted == true
                    if (granted == true) {
                        queryBondedDevices(onResult)
                    } else {
                        val pending = WearConnectionStatus.PermissionPending(
                            "Tap Authorize Watch to grant DEVICE_MANAGER in Huawei Health"
                        )
                        _status.value = pending
                        onResult?.invoke(pending)
                    }
                }
                .addOnFailureListener {
                    // Fall back to querying bondedDevices directly in case checkPermission isn't supported yet.
                    queryBondedDevices(onResult)
                }
        } catch (e: Exception) {
            Log.w(TAG, "Wear Engine check failed safely: ${e.message}")
            val failStatus = WearConnectionStatus.PermissionPending(
                "AppGallery Connect Wear Engine authorization pending"
            )
            _status.value = failStatus
            onResult?.invoke(failStatus)
        }
    }

    private fun queryBondedDevices(onResult: ((WearConnectionStatus) -> Unit)? = null) {
        try {
            deviceClient.bondedDevices
                .addOnSuccessListener { devices ->
                    val connectedWatch = devices?.firstOrNull { it.isConnected }
                        ?: devices?.firstOrNull()

                    val nextStatus = when {
                        connectedWatch != null && connectedWatch.isConnected -> {
                            WearConnectionStatus.Connected(
                                deviceName = connectedWatch.name ?: "Huawei Watch",
                                model = connectedWatch.model ?: "Watch GT"
                            )
                        }
                        connectedWatch != null -> {
                            WearConnectionStatus.Disconnected(
                                "Watch paired (${connectedWatch.name}), but currently disconnected"
                            )
                        }
                        else -> {
                            WearConnectionStatus.Disconnected("No paired Huawei watch found in Huawei Health")
                        }
                    }
                    _status.value = nextStatus
                    onResult?.invoke(nextStatus)
                }
                .addOnFailureListener { error ->
                    val msg = error.message.orEmpty()
                    val nextStatus = if (msg.contains("auth", ignoreCase = true) ||
                        msg.contains("permission", ignoreCase = true) ||
                        msg.contains("scope", ignoreCase = true)
                    ) {
                        _deviceManagerAuthorized.value = false
                        WearConnectionStatus.PermissionPending(
                            "Wear Engine permissions pending approval in AppGallery Connect"
                        )
                    } else {
                        WearConnectionStatus.Disconnected(msg.ifBlank { "Failed to query paired devices" })
                    }
                    _status.value = nextStatus
                    onResult?.invoke(nextStatus)
                }
        } catch (e: Exception) {
            Log.w(TAG, "Wear Engine bondedDevices failed safely: ${e.message}")
            val failStatus = WearConnectionStatus.PermissionPending(
                "AppGallery Connect Wear Engine authorization pending"
            )
            _status.value = failStatus
            onResult?.invoke(failStatus)
        }
    }

    /**
     * Sends the compact navigation payload to the Watch GT 6 companion app.
     *
     * @param cue The parsed navigation cue containing distance, arrow, street, and ETA.
     * @param buzz True if the watch should vibrate for a new turn or milestone crossing.
     * @param peerPkg Companion app package name on HarmonyOS (default: `com.rj.navbridge.watch`).
     * @param peerFingerprint Signed watch `.hap` SHA-256 fingerprint from DevEco Studio.
     * @param onComplete Result callback: (success: Boolean, message: String) -> Unit.
     */
    fun sendNavCue(
        cue: ParsedNavCue,
        buzz: Boolean,
        peerPkg: String = BridgeConfig.DEFAULT_WATCH_PEER_PKG,
        peerFingerprint: String = "",
        onComplete: ((success: Boolean, message: String) -> Unit)? = null
    ) {
        val payloadObj: JSONObject = cue.toWearPayload(buzz = buzz)
        sendRawPayload(
            payloadString = payloadObj.toString(),
            description = "NavBridge P2P Cue",
            peerPkg = peerPkg,
            peerFingerprint = peerFingerprint,
            onComplete = onComplete
        )
    }

    /**
     * Notifies the Watch GT 6 companion app that active navigation has ended so it can clear the display.
     */
    fun sendNavEnded(
        peerPkg: String = BridgeConfig.DEFAULT_WATCH_PEER_PKG,
        peerFingerprint: String = "",
        onComplete: ((success: Boolean, message: String) -> Unit)? = null
    ) {
        val payload = JSONObject().apply {
            put("etaTime", "")
            put("timeLeft", "")
            put("arrowSymbol", "■")
            put("distance", "")
            put("street", "Navigation ended")
            put("buzz", false)
            put("ended", true)
        }
        sendRawPayload(
            payloadString = payload.toString(),
            description = "NavBridge Route Ended",
            peerPkg = peerPkg,
            peerFingerprint = peerFingerprint,
            onComplete = onComplete
        )
    }

    private fun sendRawPayload(
        payloadString: String,
        description: String,
        peerPkg: String,
        peerFingerprint: String,
        onComplete: ((success: Boolean, message: String) -> Unit)?
    ) {
        _lastSentPayload.value = payloadString

        if (!isHuaweiHealthProviderAvailable()) {
            onComplete?.invoke(false, "Huawei Health not available")
            return
        }

        val cleanPkg = peerPkg.trim()
        val cleanFp = normalizeFingerprint(peerFingerprint)

        try {
            deviceClient.bondedDevices
                .addOnSuccessListener { devices ->
                    val targetDevice = devices?.firstOrNull { it.isConnected }
                        ?: devices?.firstOrNull()

                    if (targetDevice == null) {
                        onComplete?.invoke(false, "No paired watch")
                        return@addOnSuccessListener
                    }

                    val message = Message.Builder()
                        .setPayload(payloadString.toByteArray(StandardCharsets.UTF_8))
                        .setDescription(description)
                        .build()

                    val sendCallback = object : SendCallback {
                        override fun onSendResult(resultCode: Int) {
                            Log.d(TAG, "P2P send result code: $resultCode")
                            val (ok, label) = interpretSendResult(resultCode)
                            onComplete?.invoke(ok, label)
                        }

                        override fun onSendProgress(progress: Long) {
                            Log.d(TAG, "P2P send progress: $progress%")
                        }
                    }

                    if (cleanPkg.isNotEmpty() && cleanFp.isNotEmpty()) {
                        p2pClient.setPeerPkgName(cleanPkg)
                        p2pClient.setPeerFingerPrint(cleanFp)
                        p2pClient.send(targetDevice, cleanPkg, cleanFp, message, sendCallback)
                    } else if (cleanPkg.isNotEmpty()) {
                        p2pClient.setPeerPkgName(cleanPkg)
                        p2pClient.send(targetDevice, message, sendCallback)
                    } else {
                        p2pClient.send(targetDevice, message, sendCallback)
                    }
                }
                .addOnFailureListener { error ->
                    val errorMsg = error.message.orEmpty()
                    Log.w(TAG, "Wear Engine send failed: $errorMsg")
                    onComplete?.invoke(false, errorMsg.ifBlank { "Wear Engine auth pending" })
                }
        } catch (e: Exception) {
            Log.w(TAG, "Wear Engine caught safe exception: ${e.message}")
            onComplete?.invoke(false, "AppGallery permission pending")
        }
    }

    /**
     * Runs a live 4-step Wear Engine handshake check against Huawei Health,
     * `DEVICE_MANAGER` authorization, bonded watch discovery, `isAppInstalled`,
     * and `P2pClient.ping` targeting [peerPkg].
     */
    fun runHandshakeDiagnostics(
        peerPkg: String = BridgeConfig.DEFAULT_WATCH_PEER_PKG,
        peerFingerprint: String = ""
    ) {
        val cleanPkg = peerPkg.trim().ifBlank { BridgeConfig.DEFAULT_WATCH_PEER_PKG }
        val cleanFp = normalizeFingerprint(peerFingerprint)
        val now = System.currentTimeMillis()

        _diagnostics.value = WearDiagnosticsResult(
            isRunning = true,
            lastRunAtMs = now,
            peerPkgChecked = cleanPkg,
            providerCheck = DiagnosticCheck(DiagnosticStatus.RUNNING, "Checking Huawei Health provider…"),
            authCheck = DiagnosticCheck(),
            watchCheck = DiagnosticCheck(),
            handshakeCheck = DiagnosticCheck()
        )

        if (!isHuaweiHealthProviderAvailable()) {
            _diagnostics.value = _diagnostics.value.copy(
                isRunning = false,
                providerCheck = DiagnosticCheck(DiagnosticStatus.FAIL, "Provider not found ($HUAWEI_HEALTH_PROVIDER)"),
                authCheck = DiagnosticCheck(DiagnosticStatus.IDLE, "Skipped"),
                watchCheck = DiagnosticCheck(DiagnosticStatus.IDLE, "Skipped"),
                handshakeCheck = DiagnosticCheck(DiagnosticStatus.IDLE, "Skipped")
            )
            return
        }

        _diagnostics.value = _diagnostics.value.copy(
            providerCheck = DiagnosticCheck(DiagnosticStatus.OK, "Huawei Health visible"),
            authCheck = DiagnosticCheck(DiagnosticStatus.RUNNING, "Checking DEVICE_MANAGER…")
        )

        try {
            authClient.checkPermission(Permission.DEVICE_MANAGER)
                .addOnSuccessListener { granted ->
                    val isGranted = granted == true
                    _deviceManagerAuthorized.value = isGranted
                    if (!isGranted) {
                        _diagnostics.value = _diagnostics.value.copy(
                            isRunning = false,
                            authCheck = DiagnosticCheck(DiagnosticStatus.WARN, "Not authorized — tap Authorize Watch"),
                            watchCheck = DiagnosticCheck(DiagnosticStatus.IDLE, "Waiting for auth"),
                            handshakeCheck = DiagnosticCheck(DiagnosticStatus.IDLE, "Waiting for auth")
                        )
                        return@addOnSuccessListener
                    }
                    _diagnostics.value = _diagnostics.value.copy(
                        authCheck = DiagnosticCheck(DiagnosticStatus.OK, "DEVICE_MANAGER granted"),
                        watchCheck = DiagnosticCheck(DiagnosticStatus.RUNNING, "Querying paired watches…")
                    )
                    runWatchAndPingCheck(cleanPkg, cleanFp)
                }
                .addOnFailureListener { error ->
                    _diagnostics.value = _diagnostics.value.copy(
                        authCheck = DiagnosticCheck(
                            DiagnosticStatus.WARN,
                            error.message?.ifBlank { "Auth check failed — retrying watch query" }
                                ?: "Auth check failed"
                        ),
                        watchCheck = DiagnosticCheck(DiagnosticStatus.RUNNING, "Querying paired watches…")
                    )
                    runWatchAndPingCheck(cleanPkg, cleanFp)
                }
        } catch (e: Exception) {
            _diagnostics.value = _diagnostics.value.copy(
                isRunning = false,
                authCheck = DiagnosticCheck(
                    DiagnosticStatus.FAIL,
                    e.message?.ifBlank { "Auth API unavailable" } ?: "Auth API unavailable"
                )
            )
        }
    }

    private fun runWatchAndPingCheck(cleanPkg: String, cleanFp: String) {
        try {
            deviceClient.bondedDevices
                .addOnSuccessListener { devices ->
                    val targetDevice = devices?.firstOrNull { it.isConnected }
                        ?: devices?.firstOrNull()

                    if (targetDevice == null) {
                        _diagnostics.value = _diagnostics.value.copy(
                            isRunning = false,
                            watchCheck = DiagnosticCheck(DiagnosticStatus.WARN, "No paired watch in Huawei Health"),
                            handshakeCheck = DiagnosticCheck(DiagnosticStatus.IDLE, "Skipped")
                        )
                        return@addOnSuccessListener
                    }

                    val deviceLabel = "${targetDevice.name ?: "Huawei Watch"} (${targetDevice.model ?: "GT"})"
                    if (!targetDevice.isConnected) {
                        _diagnostics.value = _diagnostics.value.copy(
                            isRunning = false,
                            watchCheck = DiagnosticCheck(DiagnosticStatus.WARN, "$deviceLabel disconnected"),
                            handshakeCheck = DiagnosticCheck(DiagnosticStatus.IDLE, "Connect watch to ping")
                        )
                        return@addOnSuccessListener
                    }

                    _diagnostics.value = _diagnostics.value.copy(
                        watchCheck = DiagnosticCheck(DiagnosticStatus.OK, "$deviceLabel connected"),
                        handshakeCheck = DiagnosticCheck(DiagnosticStatus.RUNNING, "Pinging $cleanPkg…")
                    )
                    _status.value = WearConnectionStatus.Connected(
                        deviceName = targetDevice.name ?: "Huawei Watch",
                        model = targetDevice.model ?: "Watch GT"
                    )
                    verifyInstalledAndPing(targetDevice, cleanPkg, cleanFp)
                }
                .addOnFailureListener { error ->
                    _diagnostics.value = _diagnostics.value.copy(
                        isRunning = false,
                        watchCheck = DiagnosticCheck(
                            DiagnosticStatus.FAIL,
                            error.message?.ifBlank { "Failed to read bonded devices" } ?: "Failed to read bonded devices"
                        ),
                        handshakeCheck = DiagnosticCheck(DiagnosticStatus.IDLE, "Skipped")
                    )
                }
        } catch (e: Exception) {
            _diagnostics.value = _diagnostics.value.copy(
                isRunning = false,
                watchCheck = DiagnosticCheck(
                    DiagnosticStatus.FAIL,
                    e.message?.ifBlank { "DeviceClient error" } ?: "DeviceClient error"
                )
            )
        }
    }

    private fun verifyInstalledAndPing(targetDevice: Device, cleanPkg: String, cleanFp: String) {
        try {
            p2pClient.isAppInstalled(targetDevice, cleanPkg)
                .addOnSuccessListener { installed ->
                    if (installed == false) {
                        _diagnostics.value = _diagnostics.value.copy(
                            isRunning = false,
                            handshakeCheck = DiagnosticCheck(
                                DiagnosticStatus.WARN,
                                "$cleanPkg not installed on watch"
                            )
                        )
                    } else {
                        performPingHandshake(targetDevice, cleanPkg, cleanFp)
                    }
                }
                .addOnFailureListener {
                    // Proceed to ping directly if isAppInstalled isn't supported on this watch firmware.
                    performPingHandshake(targetDevice, cleanPkg, cleanFp)
                }
        } catch (_: Exception) {
            performPingHandshake(targetDevice, cleanPkg, cleanFp)
        }
    }

    private fun performPingHandshake(targetDevice: Device, cleanPkg: String, cleanFp: String) {
        try {
            p2pClient.setPeerPkgName(cleanPkg)
            if (cleanFp.isNotEmpty()) {
                p2pClient.setPeerFingerPrint(cleanFp)
            }
            p2pClient.ping(targetDevice, object : PingCallback {
                override fun onPingResult(errCode: Int) {
                    val (status, message) = interpretPingResult(errCode)
                    _diagnostics.value = _diagnostics.value.copy(
                        isRunning = false,
                        handshakeCheck = DiagnosticCheck(status, message)
                    )
                }
            }).addOnFailureListener { error ->
                _diagnostics.value = _diagnostics.value.copy(
                    isRunning = false,
                    handshakeCheck = DiagnosticCheck(
                        DiagnosticStatus.FAIL,
                        error.message?.ifBlank { "Ping failed" } ?: "Ping failed"
                    )
                )
            }
        } catch (e: Exception) {
            _diagnostics.value = _diagnostics.value.copy(
                isRunning = false,
                handshakeCheck = DiagnosticCheck(
                    DiagnosticStatus.FAIL,
                    e.message?.ifBlank { "Ping threw exception" } ?: "Ping threw exception"
                )
            )
        }
    }

    companion object {
        private const val TAG = "WearEngineSender"
        const val HUAWEI_HEALTH_PROVIDER = "com.huawei.healthcloud.health.provider"
        const val CODE_WATCH_APP_NOT_RUNNING = 200
        const val CODE_WATCH_APP_RUNNING = 201
        const val CODE_P2P_OTHER_ERROR = 202
        const val CODE_WATCH_APP_NOT_INSTALLED = 204
        const val CODE_COMM_FAIL = 206
        const val CODE_COMM_SUCCESS = 207

        const val PING_APP_NOT_INSTALLED = 200
        const val PING_APP_NOT_RUNNING = 201
        const val PING_APP_RUNNING = 202

        /**
         * Huawei Wear Engine requires peer SHA-256 fingerprints without colons or spaces.
         */
        fun normalizeFingerprint(raw: String): String {
            return raw.replace(":", "")
                .replace("-", "")
                .replace(Regex("""\s+"""), "")
                .uppercase(Locale.US)
        }

        fun interpretSendResult(resultCode: Int): Pair<Boolean, String> {
            return when (resultCode) {
                CODE_COMM_SUCCESS, 0 -> true to "Delivered to watch"
                CODE_WATCH_APP_RUNNING -> true to "Watch app running"
                CODE_WATCH_APP_NOT_RUNNING -> false to "Watch app not open (200)"
                CODE_WATCH_APP_NOT_INSTALLED -> false to "Watch app not installed (204)"
                CODE_COMM_FAIL -> false to "Communication failed (206)"
                CODE_P2P_OTHER_ERROR -> false to "P2P error (202)"
                else -> false to "Code $resultCode"
            }
        }

        fun interpretPingResult(errCode: Int): Pair<DiagnosticStatus, String> {
            return when (errCode) {
                PING_APP_RUNNING -> DiagnosticStatus.OK to "Handshake OK — watch app running (202)"
                PING_APP_NOT_RUNNING -> DiagnosticStatus.WARN to "Installed, open watch app (201)"
                PING_APP_NOT_INSTALLED -> DiagnosticStatus.WARN to "Watch app not installed (200)"
                else -> DiagnosticStatus.FAIL to "Ping error ($errCode)"
            }
        }
    }
}
