package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Watch
import com.example.WearConnectionStatus
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BridgeConfig
import com.example.LogStatus
import com.example.MonitoredApp
import com.example.NavLogEntry
import com.example.R
import com.example.ui.PermissionStatus
import com.example.ui.theme.MonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SectionCard(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    embedded: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    if (embedded) {
        Column(modifier = modifier.fillMaxWidth()) {
            content()
        }
        return
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (trailing != null) {
                    trailing()
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
fun PermissionsStatusCard(
    permissions: PermissionStatus,
    onOpenNotificationAccess: () -> Unit,
    onRequestPostNotifications: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val allGranted = permissions.notificationAccessGranted &&
        permissions.postNotificationsGranted &&
        permissions.batteryOptimizationIgnored
    var manuallyExpanded by remember { mutableStateOf(false) }
    val expanded = !allGranted || manuallyExpanded

    if (!expanded) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(MaterialTheme.shapes.large)
                .clickable { manuallyExpanded = true }
                .testTag("permissions_ready_banner"),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.perm_all_ready),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = stringResource(R.string.perm_tap_review),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        return
    }

    SectionCard(
        title = stringResource(R.string.section_permissions),
        icon = Icons.Rounded.Shield,
        modifier = modifier,
        trailing = if (allGranted) {
            {
                IconButton(onClick = { manuallyExpanded = false }) {
                    Icon(
                        imageVector = Icons.Rounded.ExpandLess,
                        contentDescription = "Collapse permissions"
                    )
                }
            }
        } else {
            null
        }
    ) {
        PermissionRow(
            title = stringResource(R.string.perm_notification_access),
            description = stringResource(R.string.perm_notification_access_desc),
            isGranted = permissions.notificationAccessGranted,
            grantedLabel = stringResource(R.string.state_granted),
            missingLabel = stringResource(R.string.state_missing),
            actionLabel = if (permissions.notificationAccessGranted) {
                stringResource(R.string.btn_settings)
            } else {
                stringResource(R.string.btn_grant)
            },
            icon = if (permissions.notificationAccessGranted) {
                Icons.Rounded.NotificationsActive
            } else {
                Icons.Outlined.NotificationsNone
            },
            buttonTag = "btn_notification_access",
            onActionClick = onOpenNotificationAccess
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 10.dp),
            color = MaterialTheme.colorScheme.outlineVariant
        )

        PermissionRow(
            title = stringResource(R.string.perm_post_notifications),
            description = stringResource(R.string.perm_post_notifications_desc),
            isGranted = permissions.postNotificationsGranted,
            grantedLabel = stringResource(R.string.state_granted),
            missingLabel = stringResource(R.string.state_missing),
            actionLabel = if (permissions.postNotificationsGranted) {
                stringResource(R.string.btn_settings)
            } else {
                stringResource(R.string.btn_grant)
            },
            icon = Icons.Outlined.NotificationsActive,
            buttonTag = "btn_post_notifications",
            onActionClick = onRequestPostNotifications
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 10.dp),
            color = MaterialTheme.colorScheme.outlineVariant
        )

        PermissionRow(
            title = stringResource(R.string.perm_battery_unrestricted),
            description = stringResource(R.string.perm_battery_unrestricted_desc),
            isGranted = permissions.batteryOptimizationIgnored,
            grantedLabel = stringResource(R.string.state_granted),
            missingLabel = stringResource(R.string.state_optimized),
            actionLabel = stringResource(R.string.btn_open),
            icon = if (permissions.batteryOptimizationIgnored) {
                Icons.Outlined.BatteryChargingFull
            } else {
                Icons.Rounded.BatteryAlert
            },
            isWarningWhenMissing = true,
            buttonTag = "btn_battery_optimization",
            onActionClick = onOpenBatterySettings
        )
    }
}

@Composable
private fun PermissionRow(
    title: String,
    description: String,
    isGranted: Boolean,
    grantedLabel: String,
    missingLabel: String,
    actionLabel: String,
    icon: ImageVector,
    buttonTag: String,
    isWarningWhenMissing: Boolean = false,
    onActionClick: () -> Unit
) {
    val statusColor = when {
        isGranted -> MaterialTheme.colorScheme.primary
        isWarningWhenMissing -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.error
    }
    val statusContainer = when {
        isGranted -> MaterialTheme.colorScheme.primaryContainer
        isWarningWhenMissing -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.errorContainer
    }
    val statusOnContainer = when {
        isGranted -> MaterialTheme.colorScheme.onPrimaryContainer
        isWarningWhenMissing -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onErrorContainer
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isGranted) Icons.Rounded.CheckCircle else icon,
            contentDescription = null,
            tint = statusColor,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = statusContainer
                ) {
                    Text(
                        text = if (isGranted) grantedLabel else missingLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusOnContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (isGranted) {
            TextButton(
                onClick = onActionClick,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(buttonTag),
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Text(text = actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        } else {
            OutlinedButton(
                onClick = onActionClick,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(buttonTag),
                contentPadding = PaddingValues(horizontal = 12.dp),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = statusColor)
            ) {
                Text(text = actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun RelayControlCard(
    relayEnabled: Boolean,
    hasActiveCue: Boolean,
    onRelayToggle: (Boolean) -> Unit,
    onSendTestAlert: () -> Unit,
    onClearCue: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (relayEnabled) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.master_relay_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (relayEnabled) {
                            stringResource(R.string.master_relay_on)
                        } else {
                            stringResource(R.string.master_relay_off)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (relayEnabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = relayEnabled,
                    onCheckedChange = onRelayToggle,
                    modifier = Modifier
                        .testTag("master_relay_switch")
                        .semantics { contentDescription = "Toggle master navigation relay" },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onSendTestAlert,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("send_test_alert_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.btn_test_alert),
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                if (hasActiveCue) {
                    OutlinedButton(
                        onClick = onClearCue,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("clear_cue_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.btn_clear_cue),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FilteringSettingsCard(
    config: BridgeConfig,
    onCooldownChange: (Int) -> Unit,
    onP2pIntervalChange: (Int) -> Unit,
    onToggleMilestone: (Int) -> Unit,
    onImmediateArrivalChange: (Boolean) -> Unit,
    onAutoClearOnEndChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    embedded: Boolean = false
) {
    SectionCard(
        title = stringResource(R.string.section_filtering),
        icon = Icons.Rounded.Tune,
        modifier = modifier,
        embedded = embedded
    ) {
        // Cooldown slider
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.cooldown_label),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    text = stringResource(R.string.cooldown_value_fmt, config.cooldownSeconds),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.cooldown_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = config.cooldownSeconds.toFloat(),
            onValueChange = { onCooldownChange(it.roundToInt()) },
            valueRange = BridgeConfig.MIN_COOLDOWN_SECONDS.toFloat()..BridgeConfig.MAX_COOLDOWN_SECONDS.toFloat(),
            steps = BridgeConfig.MAX_COOLDOWN_SECONDS - 1,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("cooldown_slider"),
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary
            )
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("0s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("5s default", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("20s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 14.dp),
            color = MaterialTheme.colorScheme.outlineVariant
        )

        // Silent P2P countdown interval throttle slider (battery efficiency)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.p2p_interval_label),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    text = stringResource(R.string.cooldown_value_fmt, config.p2pCountdownIntervalSeconds),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.p2p_interval_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = config.p2pCountdownIntervalSeconds.toFloat(),
            onValueChange = { onP2pIntervalChange(it.roundToInt()) },
            valueRange = BridgeConfig.MIN_P2P_COUNTDOWN_INTERVAL_SECONDS.toFloat()..BridgeConfig.MAX_P2P_COUNTDOWN_INTERVAL_SECONDS.toFloat(),
            steps = BridgeConfig.MAX_P2P_COUNTDOWN_INTERVAL_SECONDS - BridgeConfig.MIN_P2P_COUNTDOWN_INTERVAL_SECONDS - 1,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("p2p_interval_slider"),
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary
            )
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("1s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("3s default", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("10s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 14.dp),
            color = MaterialTheme.colorScheme.outlineVariant
        )

        // Distance Milestones Checkboxes
        Text(
            text = stringResource(R.string.milestones_label),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = stringResource(R.string.milestones_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BridgeConfig.ALL_MILESTONES.forEach { meters ->
                val checked = meters in config.enabledMilestones
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onToggleMilestone(meters) }
                        .testTag("milestone_checkbox_$meters"),
                    shape = RoundedCornerShape(12.dp),
                    color = if (checked) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    border = BorderStroke(
                        1.dp,
                        if (checked) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                        } else {
                            Color.Transparent
                        }
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = null,
                            colors = CheckboxDefaults.colors(
                                checkedColor = MaterialTheme.colorScheme.primary,
                                checkmarkColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${meters}m",
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = if (checked) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.immediate_arrival_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.immediate_arrival_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = config.immediateArrivalEnabled,
                onCheckedChange = onImmediateArrivalChange,
                modifier = Modifier.testTag("immediate_arrival_switch")
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 12.dp),
            color = MaterialTheme.colorScheme.outlineVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.auto_clear_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.auto_clear_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = config.autoClearOnEnd,
                onCheckedChange = onAutoClearOnEndChange,
                modifier = Modifier.testTag("auto_clear_switch")
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MonitoredAppsCard(
    apps: List<MonitoredApp>,
    packageInputError: String?,
    onToggleApp: (String) -> Unit,
    onAddApp: (String, String?) -> Boolean,
    onClearError: () -> Unit,
    onRemoveCustomApp: (String) -> Unit,
    modifier: Modifier = Modifier,
    embedded: Boolean = false
) {
    var inputText by remember { mutableStateOf("") }

    val availablePresets = remember(apps) {
        BridgeConfig.QUICK_ADD_PRESETS.filter { preset ->
            apps.none { it.packageName.equals(preset.packageName, ignoreCase = true) }
        }
    }

    SectionCard(
        title = stringResource(R.string.section_apps),
        icon = Icons.Rounded.Navigation,
        modifier = modifier,
        embedded = embedded
    ) {
        apps.forEachIndexed { index, app ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = app.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (app.isDefault) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        ) {
                            Text(
                                text = stringResource(
                                    if (app.isDefault) R.string.badge_default else R.string.badge_custom
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (app.isDefault) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = app.packageName,
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!app.isDefault) {
                    IconButton(
                        onClick = { onRemoveCustomApp(app.packageName) },
                        modifier = Modifier.testTag("remove_app_${app.packageName}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_remove_app, app.label),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Switch(
                    checked = app.isEnabled,
                    onCheckedChange = { onToggleApp(app.packageName) },
                    modifier = Modifier.testTag("toggle_app_${app.packageName}")
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = {
                    inputText = it
                    if (packageInputError != null) onClearError()
                },
                label = { Text(stringResource(R.string.add_package_label)) },
                placeholder = {
                    Text(
                        text = stringResource(R.string.add_package_hint),
                        fontFamily = MonoFontFamily,
                        fontSize = 12.sp
                    )
                },
                singleLine = true,
                isError = packageInputError != null,
                supportingText = if (packageInputError != null) {
                    { Text(packageInputError) }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (onAddApp(inputText, null)) {
                            inputText = ""
                        }
                    }
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("custom_package_input")
            )

            Button(
                onClick = {
                    if (onAddApp(inputText, null)) {
                        inputText = ""
                    }
                },
                modifier = Modifier
                    .padding(top = 6.dp)
                    .heightIn(min = 52.dp)
                    .testTag("add_package_button"),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 14.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.btn_add))
            }
        }

        if (availablePresets.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.quick_add_label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                availablePresets.forEach { preset ->
                    FilterChip(
                        selected = false,
                        onClick = { onAddApp(preset.packageName, preset.label) },
                        label = {
                            Text(
                                text = "+ ${preset.label}",
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("quick_add_${preset.packageName}"),
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveLogCard(
    logs: List<NavLogEntry>,
    onClearLogs: () -> Unit,
    onCopyReport: () -> Unit,
    modifier: Modifier = Modifier,
    embedded: Boolean = false
) {
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    var activeFilter by remember { mutableStateOf("ALL") }

    val filteredLogs = remember(logs, activeFilter) {
        when (activeFilter) {
            "SENT" -> logs.filter {
                it.status == LogStatus.FORWARDED ||
                    it.status == LogStatus.WEAR_SENT ||
                    it.status == LogStatus.TEST_ALERT
            }
            "FILTERED" -> logs.filter {
                it.status == LogStatus.SKIPPED_FILTER ||
                    it.status == LogStatus.SKIPPED_COOLDOWN ||
                    it.status == LogStatus.SKIPPED_DUPLICATE ||
                    it.status == LogStatus.PAUSED
            }
            else -> logs
        }
    }

    SectionCard(
        title = stringResource(R.string.section_log),
        icon = Icons.Rounded.History,
        modifier = modifier,
        embedded = embedded,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onCopyReport,
                    modifier = Modifier.testTag("copy_diagnostics_report_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.btn_copy_report),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (logs.isNotEmpty()) {
                    TextButton(
                        onClick = onClearLogs,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("clear_logs_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.btn_clear))
                    }
                }
            }
        }
    ) {
        if (embedded) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onCopyReport,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("copy_diagnostics_report_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.btn_copy_report),
                        maxLines = 1
                    )
                }
                if (logs.isNotEmpty()) {
                    TextButton(
                        onClick = onClearLogs,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("clear_logs_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.btn_clear))
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (logs.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Rounded.FilterList,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.log_empty_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.log_empty_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Text(
                text = stringResource(R.string.log_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val filterChips = listOf(
                    "ALL" to R.string.log_filter_all,
                    "SENT" to R.string.log_filter_sent,
                    "FILTERED" to R.string.log_filter_filtered
                )
                filterChips.forEach { (key, labelRes) ->
                    FilterChip(
                        selected = activeFilter == key,
                        onClick = { activeFilter = key },
                        label = {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("log_filter_${key.lowercase()}")
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            if (filteredLogs.isEmpty()) {
                Text(
                    text = "No entries match this filter.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                filteredLogs.forEachIndexed { index, entry ->
                    if (index > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                    }
                    LogEntryRow(entry = entry, timeFormatter = timeFormatter)
                }
            }
        }
    }
}

@Composable
private fun LogEntryRow(
    entry: NavLogEntry,
    timeFormatter: SimpleDateFormat
) {
    val badgeBg: Color
    val badgeFg: Color
    when (entry.status) {
        LogStatus.FORWARDED, LogStatus.WEAR_SENT -> {
            badgeBg = MaterialTheme.colorScheme.primaryContainer
            badgeFg = MaterialTheme.colorScheme.onPrimaryContainer
        }
        LogStatus.TEST_ALERT -> {
            badgeBg = MaterialTheme.colorScheme.secondaryContainer
            badgeFg = MaterialTheme.colorScheme.onSecondaryContainer
        }
        LogStatus.SKIPPED_COOLDOWN -> {
            badgeBg = MaterialTheme.colorScheme.tertiaryContainer
            badgeFg = MaterialTheme.colorScheme.onTertiaryContainer
        }
        LogStatus.PAUSED -> {
            badgeBg = MaterialTheme.colorScheme.errorContainer
            badgeFg = MaterialTheme.colorScheme.onErrorContainer
        }
        LogStatus.SKIPPED_FILTER, LogStatus.SKIPPED_DUPLICATE -> {
            badgeBg = MaterialTheme.colorScheme.surfaceVariant
            badgeFg = MaterialTheme.colorScheme.onSurfaceVariant
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("log_entry_row"),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            modifier = Modifier.size(36.dp),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = entry.arrow,
                    fontSize = 18.sp,
                    color = if (entry.status == LogStatus.FORWARDED || entry.status == LogStatus.WEAR_SENT || entry.status == LogStatus.TEST_ALERT) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = badgeBg
                ) {
                    Text(
                        text = "${entry.status.label} • ${entry.reason}",
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = timeFormatter.format(Date(entry.timestampMs)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = entry.formattedTitle,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${entry.formattedBody}  •  ${entry.sourceLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun MagicOsBatteryTipCard(
    onOpenBatterySettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("magicos_tips_header"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.tertiaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.section_magicos),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.magicos_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = stringResource(R.string.cd_expand_tips),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    HorizontalDivider(
                        modifier = Modifier.padding(bottom = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                    Text(
                        text = stringResource(R.string.magicos_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 20.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onOpenBatterySettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("magicos_open_battery_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.btn_battery_settings))
                    }
                }
            }
        }
    }
}

@Composable
fun WearEngineContent(
    wearStatus: WearConnectionStatus,
    wearPermissionGranted: Boolean?,
    peerPkg: String,
    peerFingerprint: String,
    lastPayload: String?,
    onRequestWearAuth: () -> Unit,
    onRefreshStatus: () -> Unit,
    onSavePeerConfig: (String, String) -> Unit
) {
    var pkgInput by remember(peerPkg) { mutableStateOf(peerPkg) }
    var fpInput by remember(peerFingerprint) { mutableStateOf(peerFingerprint) }
    var showPeerConfig by remember { mutableStateOf(peerFingerprint.isBlank()) }

    val statusText = when (wearStatus) {
        is WearConnectionStatus.Connected -> stringResource(R.string.wear_status_connected, "${wearStatus.deviceName} (${wearStatus.model})")
        is WearConnectionStatus.Disconnected -> wearStatus.reason
        is WearConnectionStatus.PermissionPending -> wearStatus.message
        WearConnectionStatus.Checking -> stringResource(R.string.wear_status_checking)
        WearConnectionStatus.Idle -> "Wear Engine ready to connect"
    }

    val badgeContainer = when (wearStatus) {
        is WearConnectionStatus.Connected -> MaterialTheme.colorScheme.primaryContainer
        is WearConnectionStatus.PermissionPending -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }

    val badgeColor = when (wearStatus) {
        is WearConnectionStatus.Connected -> MaterialTheme.colorScheme.onPrimaryContainer
        is WearConnectionStatus.PermissionPending -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = badgeContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when (wearStatus) {
                                is WearConnectionStatus.Connected -> MaterialTheme.colorScheme.primary
                                is WearConnectionStatus.PermissionPending -> MaterialTheme.colorScheme.tertiary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onRequestWearAuth,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("authorize_wear_btn"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = if (wearPermissionGranted == true) Icons.Rounded.CheckCircle else Icons.Rounded.Shield,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        if (wearPermissionGranted == true) R.string.wear_btn_authorized else R.string.wear_btn_authorize
                    ),
                    maxLines = 1
                )
            }

            OutlinedButton(
                onClick = onRefreshStatus,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("refresh_wear_status_btn"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.wear_btn_refresh),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Expandable Watch Companion Config (peerPkg + peerFingerprint)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { showPeerConfig = !showPeerConfig }
                .testTag("wear_peer_config_toggle"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.wear_peer_config_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "$peerPkg • ${if (peerFingerprint.isBlank()) "SHA-256 missing" else "SHA-256 saved"}",
                    fontFamily = MonoFontFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = if (showPeerConfig) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        AnimatedVisibility(
            visible = showPeerConfig,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = pkgInput,
                    onValueChange = { pkgInput = it },
                    label = { Text(stringResource(R.string.wear_peer_pkg_label)) },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.wear_peer_pkg_hint),
                            fontFamily = MonoFontFamily,
                            fontSize = 12.sp
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wear_peer_pkg_input")
                )

                OutlinedTextField(
                    value = fpInput,
                    onValueChange = { fpInput = it },
                    label = { Text(stringResource(R.string.wear_peer_fp_label)) },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.wear_peer_fp_hint),
                            fontFamily = MonoFontFamily,
                            fontSize = 11.sp
                        )
                    },
                    minLines = 2,
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wear_peer_fp_input")
                )

                Button(
                    onClick = { onSavePeerConfig(pkgInput, fpInput) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("wear_save_peer_config_btn"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.wear_btn_save_peer))
                }
            }
        }

        if (lastPayload != null) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                        text = stringResource(R.string.wear_payload_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = lastPayload,
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}


