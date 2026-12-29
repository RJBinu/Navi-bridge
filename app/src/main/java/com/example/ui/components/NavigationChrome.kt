package com.example.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.ToggleOn
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.DeliveryMode
import com.example.R

/**
 * Top-level dashboard destinations for the adaptive NavBridge shell.
 */
enum class NavBridgeTab(
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    val testTag: String
) {
    LIVE(R.string.tab_live, Icons.Rounded.Navigation, "tab_live"),
    RULES(R.string.tab_rules, Icons.Rounded.Tune, "tab_rules"),
    WATCH(R.string.tab_watch, Icons.Rounded.Watch, "tab_watch"),
    LOGS(R.string.tab_logs, Icons.Rounded.History, "tab_logs")
}

/**
 * Three-way segmented selector letting the driver choose Mirror, P2P Only, or Both delivery modes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeliveryModeCard(
    selectedMode: DeliveryMode,
    onSelectMode: (DeliveryMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val description = when (selectedMode) {
        DeliveryMode.MIRROR_ONLY -> stringResource(R.string.delivery_mode_mirror_desc)
        DeliveryMode.P2P_ONLY -> stringResource(R.string.delivery_mode_p2p_desc)
        DeliveryMode.BOTH -> stringResource(R.string.delivery_mode_both_desc)
    }

    SectionCard(
        title = stringResource(R.string.delivery_mode_title),
        icon = Icons.Rounded.Route,
        modifier = modifier
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            val modes = listOf(
                DeliveryMode.MIRROR_ONLY to R.string.delivery_mode_mirror,
                DeliveryMode.P2P_ONLY to R.string.delivery_mode_p2p,
                DeliveryMode.BOTH to R.string.delivery_mode_both
            )
            modes.forEachIndexed { index, (mode, labelRes) ->
                SegmentedButton(
                    selected = selectedMode == mode,
                    onClick = { onSelectMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("delivery_mode_${mode.name.lowercase()}"),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        inactiveContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Informative card showing live state and setup instructions for the Quick Settings tile.
 */
@Composable
fun QuickSettingsTileCard(
    relayEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val badgeBg = if (relayEnabled) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val badgeFg = if (relayEnabled) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val dotColor = if (relayEnabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    SectionCard(
        title = stringResource(R.string.section_qs_tile),
        icon = Icons.Rounded.ToggleOn,
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = badgeBg,
            border = BorderStroke(
                width = 1.dp,
                color = if (relayEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Text(
                    text = stringResource(
                        if (relayEnabled) R.string.qs_tile_status_active else R.string.qs_tile_status_paused
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeFg
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = stringResource(R.string.qs_tile_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
