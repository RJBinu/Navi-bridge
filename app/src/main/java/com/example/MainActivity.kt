package com.example

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.UiFeedbackEvent
import com.example.ui.components.AboutSummaryCard
import com.example.ui.components.AppUpdatesCard
import com.example.ui.components.ExpandableSettingsCard
import com.example.ui.components.FilteringSettingsCard
import com.example.ui.components.LiveLogCard
import com.example.ui.components.MonitoredAppsCard
import com.example.ui.components.NavBridgeTab
import com.example.ui.components.PermissionsStatusCard
import com.example.ui.components.PrimaryRelayCard
import com.example.ui.components.TipsAndTileContent
import com.example.ui.components.WatchPreviewCard
import com.example.ui.components.WearDiagnosticsCard
import com.example.ui.components.WearEngineContent
import com.example.ui.theme.NavBridgeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NavBridgeTheme {
                NavBridgeApp()
            }
        }
    }
}

@Composable
fun NavBridgeApp(
    viewModel: MainViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var currentTab by rememberSaveable { mutableStateOf(NavBridgeTab.HOME) }
    var expandedSettingsSection by rememberSaveable { mutableStateOf<String?>(null) }

    BackHandler(enabled = currentTab != NavBridgeTab.HOME) {
        currentTab = NavBridgeTab.HOME
    }

    val postNotificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is UiFeedbackEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
                UiFeedbackEvent.RequestPostNotificationPermission -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        postNotificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        openAppNotificationSettings(context)
                    }
                }
            }
        }
    }

    val onRequestPostNotifications: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !uiState.permissions.postNotificationsGranted) {
            postNotificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openAppNotificationSettings(context)
        }
    }

    val openWatchSettings: () -> Unit = {
        expandedSettingsSection = "watch"
        currentTab = NavBridgeTab.SETTINGS
    }

    val hasUpdateBadge = uiState.updateState is UpdateUiState.Available ||
        uiState.updateState is UpdateUiState.Downloaded

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 700.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                AnimatedContent(
                    targetState = currentTab,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    label = "dashboard_tab_transition"
                ) { tab ->
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = if (isWide) 880.dp else 600.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        item(key = "header") {
                            when (tab) {
                                NavBridgeTab.SETTINGS -> SubScreenHeader(
                                    title = stringResource(R.string.tab_settings),
                                    backTestTag = "settings_back_button",
                                    onBack = { currentTab = NavBridgeTab.HOME }
                                )
                                NavBridgeTab.LOGS -> SubScreenHeader(
                                    title = stringResource(R.string.tab_logs),
                                    backTestTag = "logs_back_button",
                                    onBack = { currentTab = NavBridgeTab.HOME }
                                )
                                NavBridgeTab.HOME -> NavBridgeHeader(
                                    uiState = uiState,
                                    hasUpdateBadge = hasUpdateBadge,
                                    onOpenSettings = { currentTab = NavBridgeTab.SETTINGS },
                                    onOpenLogs = { currentTab = NavBridgeTab.LOGS }
                                )
                            }
                        }

                            when (tab) {
                                NavBridgeTab.HOME -> {
                                    if (isWide) {
                                        item(key = "wide_hero") {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                WatchPreviewCard(
                                                    cue = uiState.lastCue,
                                                    isRelayActive = uiState.config.relayEnabled,
                                                    isAccessReady = uiState.permissions.notificationAccessGranted &&
                                                        uiState.permissions.postNotificationsGranted,
                                                    modifier = Modifier.weight(0.85f)
                                                )
                                                PrimaryRelayCard(
                                                    relayEnabled = uiState.config.relayEnabled,
                                                    hasActiveCue = uiState.lastCue != null,
                                                    selectedMode = uiState.config.deliveryMode,
                                                    wearStatus = uiState.wearStatus,
                                                    onRelayToggle = viewModel::setRelayEnabled,
                                                    onSelectMode = viewModel::setDeliveryMode,
                                                    onSendTestAlert = viewModel::sendTestAlert,
                                                    onClearCue = viewModel::clearActiveCue,
                                                    onOpenWatchSettings = openWatchSettings,
                                                    modifier = Modifier.weight(1.15f)
                                                )
                                            }
                                        }
                                    } else {
                                        item(key = "watch_preview") {
                                            WatchPreviewCard(
                                                cue = uiState.lastCue,
                                                isRelayActive = uiState.config.relayEnabled,
                                                isAccessReady = uiState.permissions.notificationAccessGranted &&
                                                    uiState.permissions.postNotificationsGranted
                                            )
                                        }
                                        item(key = "primary_relay") {
                                            PrimaryRelayCard(
                                                relayEnabled = uiState.config.relayEnabled,
                                                hasActiveCue = uiState.lastCue != null,
                                                selectedMode = uiState.config.deliveryMode,
                                                wearStatus = uiState.wearStatus,
                                                onRelayToggle = viewModel::setRelayEnabled,
                                                onSelectMode = viewModel::setDeliveryMode,
                                                onSendTestAlert = viewModel::sendTestAlert,
                                                onClearCue = viewModel::clearActiveCue,
                                                onOpenWatchSettings = openWatchSettings
                                            )
                                        }
                                    }

                                    item(key = "wear_diagnostics") {
                                        WearDiagnosticsCard(
                                            peerPkg = uiState.config.wearEnginePeerPkg,
                                            diagnostics = uiState.wearDiagnostics,
                                            onRunHandshakeTest = viewModel::runWearDiagnostics,
                                            onResetPeerPackage = viewModel::resetPeerPackageToDefault
                                        )
                                    }

                                    item(key = "permissions") {
                                        PermissionsStatusCard(
                                            permissions = uiState.permissions,
                                            onOpenNotificationAccess = { openNotificationAccessSettings(context) },
                                            onRequestPostNotifications = onRequestPostNotifications,
                                            onOpenBatterySettings = { openBatteryOptimizationSettings(context) }
                                        )
                                    }
                                }

                                NavBridgeTab.LOGS -> {
                                    item(key = "logs") {
                                        LiveLogCard(
                                            logs = uiState.logs,
                                            onClearLogs = viewModel::clearLogs,
                                            onCopyReport = {
                                                val report = viewModel.buildDiagnosticsReport()
                                                copyToClipboard(context, "NavBridge Diagnostics", report)
                                            }
                                        )
                                    }
                                }

                                NavBridgeTab.SETTINGS -> {
                                    val toggleSection: (String) -> Unit = { key ->
                                        expandedSettingsSection = if (expandedSettingsSection == key) null else key
                                    }

                                    val enabledAppsCount = uiState.config.monitoredApps.count { it.isEnabled }
                                    val wearSummary = when (val s = uiState.wearStatus) {
                                        is WearConnectionStatus.Connected -> "Connected: ${s.deviceName}"
                                        is WearConnectionStatus.PermissionPending -> "Authorization needed"
                                        is WearConnectionStatus.Disconnected -> s.reason
                                        WearConnectionStatus.Checking -> context.getString(R.string.wear_status_checking)
                                        WearConnectionStatus.Idle -> uiState.config.wearEnginePeerPkg
                                    }
                                    val wearNeedsAttention = uiState.config.deliveryMode.usesP2p &&
                                        uiState.wearStatus is WearConnectionStatus.PermissionPending
                                    val hasUpdateReady = uiState.updateState is UpdateUiState.Available ||
                                        uiState.updateState is UpdateUiState.Downloaded

                                    item(key = "settings_watch") {
                                        ExpandableSettingsCard(
                                            title = stringResource(R.string.section_wear_engine),
                                            summary = wearSummary,
                                            icon = Icons.Rounded.Watch,
                                            expanded = expandedSettingsSection == "watch",
                                            onToggle = { toggleSection("watch") },
                                            accentBadgeColor = if (wearNeedsAttention) {
                                                MaterialTheme.colorScheme.tertiary
                                            } else {
                                                null
                                            },
                                            headerTag = "settings_watch_header"
                                        ) {
                                            WearEngineContent(
                                                wearStatus = uiState.wearStatus,
                                                wearPermissionGranted = uiState.wearPermissionGranted,
                                                peerPkg = uiState.config.wearEnginePeerPkg,
                                                peerFingerprint = uiState.config.wearEnginePeerFingerprint,
                                                lastPayload = uiState.lastSentWearPayload,
                                                onRequestWearAuth = {
                                                    context.findActivity()?.let(viewModel::requestWearAuthorization)
                                                },
                                                onRefreshStatus = viewModel::refreshWearStatus,
                                                onSavePeerConfig = viewModel::setWearEnginePeerConfig
                                            )
                                        }
                                    }

                                    item(key = "settings_filtering") {
                                        val autoClearLabel = if (uiState.config.autoClearOnEnd) "Auto-clear ON" else "Auto-clear OFF"
                                        ExpandableSettingsCard(
                                            title = stringResource(R.string.section_alerts_filtering),
                                            summary = "${uiState.config.cooldownSeconds}s cooldown • ${uiState.config.p2pCountdownIntervalSeconds}s P2P • $autoClearLabel",
                                            icon = Icons.Rounded.Tune,
                                            expanded = expandedSettingsSection == "filtering",
                                            onToggle = { toggleSection("filtering") },
                                            headerTag = "settings_filtering_header"
                                        ) {
                                            FilteringSettingsCard(
                                                config = uiState.config,
                                                onCooldownChange = viewModel::setCooldownSeconds,
                                                onP2pIntervalChange = viewModel::setP2pCountdownIntervalSeconds,
                                                onToggleMilestone = viewModel::toggleMilestone,
                                                onImmediateArrivalChange = viewModel::setImmediateArrivalEnabled,
                                                onAutoClearOnEndChange = viewModel::setAutoClearOnEnd,
                                                embedded = true
                                            )
                                        }
                                    }

                                    item(key = "settings_apps") {
                                        ExpandableSettingsCard(
                                            title = stringResource(R.string.section_apps),
                                            summary = "$enabledAppsCount active • Maps, Waze & custom",
                                            icon = Icons.Rounded.Navigation,
                                            expanded = expandedSettingsSection == "apps",
                                            onToggle = { toggleSection("apps") },
                                            headerTag = "settings_apps_header"
                                        ) {
                                            MonitoredAppsCard(
                                                apps = uiState.config.monitoredApps,
                                                packageInputError = uiState.packageInputError,
                                                onToggleApp = viewModel::toggleAppEnabled,
                                                onAddApp = viewModel::addCustomPackage,
                                                onClearError = viewModel::clearPackageError,
                                                onRemoveCustomApp = viewModel::removeCustomPackage,
                                                embedded = true
                                            )
                                        }
                                    }

                                    item(key = "settings_tips") {
                                        ExpandableSettingsCard(
                                            title = stringResource(R.string.section_tips_tile),
                                            summary = stringResource(R.string.tips_tile_summary),
                                            icon = Icons.Outlined.BatteryChargingFull,
                                            expanded = expandedSettingsSection == "tips",
                                            onToggle = { toggleSection("tips") },
                                            headerTag = "settings_tips_header"
                                        ) {
                                            TipsAndTileContent(
                                                relayEnabled = uiState.config.relayEnabled,
                                                onOpenBatterySettings = { openBatteryOptimizationSettings(context) }
                                            )
                                        }
                                    }

                                    item(key = "settings_about") {
                                        ExpandableSettingsCard(
                                            title = stringResource(R.string.section_about_updates),
                                            summary = "v${BuildConfig.VERSION_NAME} • ${BridgeConfig.DEFAULT_UPDATE_REPO}",
                                            icon = Icons.Rounded.Info,
                                            expanded = expandedSettingsSection == "about",
                                            onToggle = { toggleSection("about") },
                                            accentBadgeColor = if (hasUpdateReady) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                null
                                            },
                                            headerTag = "settings_about_header"
                                        ) {
                                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                                AboutSummaryCard(embedded = true)
                                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                                AppUpdatesCard(
                                                    configuredRepo = BridgeConfig.DEFAULT_UPDATE_REPO,
                                                    updateState = uiState.updateState,
                                                    onCheckUpdates = viewModel::checkForUpdates,
                                                    onDownloadUpdate = viewModel::downloadUpdate,
                                                    onCancelDownload = viewModel::cancelUpdateDownload,
                                                    onInstallUpdate = viewModel::installDownloadedUpdate,
                                                    onOpenReleaseUrl = { url -> openExternalUrl(context, url) },
                                                    embedded = true
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                        item(key = "bottom_spacer") {
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubScreenHeader(
    title: String,
    backTestTag: String,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag(backTestTag)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.tab_home),
                tint = MaterialTheme.colorScheme.onBackground
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
private fun NavBridgeHeader(
    uiState: MainUiState,
    hasUpdateBadge: Boolean,
    onOpenSettings: () -> Unit,
    onOpenLogs: () -> Unit
) {
    val accessReady = uiState.permissions.notificationAccessGranted &&
        uiState.permissions.postNotificationsGranted
    val isLive = uiState.config.relayEnabled && accessReady

    val badgeContainer = when {
        !accessReady -> MaterialTheme.colorScheme.errorContainer
        isLive -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val badgeText = when {
        !accessReady -> MaterialTheme.colorScheme.onErrorContainer
        isLive -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val dotColor = when {
        !accessReady -> MaterialTheme.colorScheme.error
        isLive -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusText = when {
        !accessReady -> stringResource(R.string.status_access_required)
        isLive -> stringResource(R.string.status_relay_active)
        else -> stringResource(R.string.status_relay_paused)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(R.string.app_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(99.dp),
                color = badgeContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeText,
                        maxLines = 1
                    )
                }
            }

            IconButton(
                onClick = onOpenLogs,
                modifier = Modifier.testTag("tab_logs")
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = stringResource(R.string.tab_logs),
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }

            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("tab_settings")
            ) {
                BadgedBox(
                    badge = {
                        if (hasUpdateBadge) {
                            Badge(
                                containerColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("settings_update_badge")
                            )
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.tab_settings),
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }
    }
}

private fun openNotificationAccessSettings(context: Context) {
    val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

private fun openAppNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
    }.apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun openBatteryOptimizationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
        context.startActivity(intent)
    }.onFailure {
        val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(fallback) }
    }
}

private fun openExternalUrl(context: Context, url: String) {
    if (!url.startsWith("https://")) return
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    android.widget.Toast.makeText(
        context,
        context.getString(R.string.toast_report_copied),
        android.widget.Toast.LENGTH_SHORT
    ).show()
}
