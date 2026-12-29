package com.example

import android.Manifest
import android.app.Activity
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.UiFeedbackEvent
import com.example.ui.components.DeliveryModeCard
import com.example.ui.components.FilteringSettingsCard
import com.example.ui.components.LiveLogCard
import com.example.ui.components.MagicOsBatteryTipCard
import com.example.ui.components.MonitoredAppsCard
import com.example.ui.components.NavBridgeTab
import com.example.ui.components.PermissionsStatusCard
import com.example.ui.components.QuickSettingsTileCard
import com.example.ui.components.RelayControlCard
import com.example.ui.components.WatchPreviewCard
import com.example.ui.components.WearEngineStatusCard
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
    var currentTab by rememberSaveable { mutableStateOf(NavBridgeTab.LIVE) }

    BackHandler(enabled = currentTab != NavBridgeTab.LIVE) {
        currentTab = NavBridgeTab.LIVE
    }

    val postNotificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    // Automatically refresh permission status when returning from System Settings.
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

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 700.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!isWide) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        NavBridgeTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.testTag(tab.testTag),
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWide) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        Spacer(modifier = Modifier.height(12.dp))
                        NavBridgeTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.testTag(tab.testTag),
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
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
                                NavBridgeHeader(uiState = uiState)
                            }

                            when (tab) {
                                NavBridgeTab.LIVE -> {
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
                                                    modifier = Modifier.weight(0.9f)
                                                )
                                                Column(
                                                    modifier = Modifier.weight(1.1f),
                                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                                ) {
                                                    RelayControlCard(
                                                        relayEnabled = uiState.config.relayEnabled,
                                                        hasActiveCue = uiState.lastCue != null,
                                                        onRelayToggle = viewModel::setRelayEnabled,
                                                        onSendTestAlert = viewModel::sendTestAlert,
                                                        onClearCue = viewModel::clearActiveCue
                                                    )
                                                    DeliveryModeCard(
                                                        selectedMode = uiState.config.deliveryMode,
                                                        onSelectMode = viewModel::setDeliveryMode
                                                    )
                                                }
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
                                        item(key = "relay_control") {
                                            RelayControlCard(
                                                relayEnabled = uiState.config.relayEnabled,
                                                hasActiveCue = uiState.lastCue != null,
                                                onRelayToggle = viewModel::setRelayEnabled,
                                                onSendTestAlert = viewModel::sendTestAlert,
                                                onClearCue = viewModel::clearActiveCue
                                            )
                                        }
                                        item(key = "delivery_mode_live") {
                                            DeliveryModeCard(
                                                selectedMode = uiState.config.deliveryMode,
                                                onSelectMode = viewModel::setDeliveryMode
                                            )
                                        }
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

                                NavBridgeTab.RULES -> {
                                    item(key = "filtering") {
                                        FilteringSettingsCard(
                                            config = uiState.config,
                                            onCooldownChange = viewModel::setCooldownSeconds,
                                            onToggleMilestone = viewModel::toggleMilestone,
                                            onImmediateArrivalChange = viewModel::setImmediateArrivalEnabled,
                                            onAutoClearOnEndChange = viewModel::setAutoClearOnEnd
                                        )
                                    }
                                    item(key = "apps") {
                                        MonitoredAppsCard(
                                            apps = uiState.config.monitoredApps,
                                            packageInputError = uiState.packageInputError,
                                            onToggleApp = viewModel::toggleAppEnabled,
                                            onAddApp = viewModel::addCustomPackage,
                                            onClearError = viewModel::clearPackageError,
                                            onRemoveCustomApp = viewModel::removeCustomPackage
                                        )
                                    }
                                    item(key = "magicos") {
                                        MagicOsBatteryTipCard(
                                            onOpenBatterySettings = { openBatteryOptimizationSettings(context) }
                                        )
                                    }
                                }

                                NavBridgeTab.WATCH -> {
                                    item(key = "wear_engine") {
                                        WearEngineStatusCard(
                                            wearStatus = uiState.wearStatus,
                                            wearEngineEnabled = uiState.config.deliveryMode.usesP2p,
                                            wearPermissionGranted = uiState.wearPermissionGranted,
                                            peerPkg = uiState.config.wearEnginePeerPkg,
                                            peerFingerprint = uiState.config.wearEnginePeerFingerprint,
                                            lastPayload = uiState.lastSentWearPayload,
                                            onToggleWearEngine = viewModel::setWearEngineEnabled,
                                            onRequestWearAuth = {
                                                context.findActivity()?.let(viewModel::requestWearAuthorization)
                                            },
                                            onRefreshStatus = viewModel::refreshWearStatus,
                                            onSendTestP2p = viewModel::sendTestAlert,
                                            onSavePeerConfig = viewModel::setWearEnginePeerConfig
                                        )
                                    }
                                    item(key = "delivery_mode_watch") {
                                        DeliveryModeCard(
                                            selectedMode = uiState.config.deliveryMode,
                                            onSelectMode = viewModel::setDeliveryMode
                                        )
                                    }
                                    item(key = "qs_tile") {
                                        QuickSettingsTileCard(
                                            relayEnabled = uiState.config.relayEnabled
                                        )
                                    }
                                }

                                NavBridgeTab.LOGS -> {
                                    item(key = "logs") {
                                        LiveLogCard(
                                            logs = uiState.logs,
                                            onClearLogs = viewModel::clearLogs
                                        )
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
}

@Composable
private fun NavBridgeHeader(uiState: MainUiState) {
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
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = stringResource(R.string.app_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Surface(
            shape = RoundedCornerShape(99.dp),
            color = badgeContainer
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeText
                )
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
