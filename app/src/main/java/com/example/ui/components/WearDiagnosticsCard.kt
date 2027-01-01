package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BridgeConfig
import com.example.DiagnosticCheck
import com.example.DiagnosticStatus
import com.example.R
import com.example.WearDiagnosticsResult
import com.example.ui.theme.MonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WearDiagnosticsCard(
    peerPkg: String,
    diagnostics: WearDiagnosticsResult,
    onRunHandshakeTest: () -> Unit,
    onResetPeerPackage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cleanPeer = peerPkg.trim()
    val peerMatches = cleanPeer == BridgeConfig.DEFAULT_WATCH_PEER_PKG
    val overallStatus = remember(diagnostics) { computeOverallStatus(diagnostics) }

    val badgeContainer = when (overallStatus) {
        DiagnosticStatus.OK -> MaterialTheme.colorScheme.primaryContainer
        DiagnosticStatus.WARN -> MaterialTheme.colorScheme.tertiaryContainer
        DiagnosticStatus.FAIL -> MaterialTheme.colorScheme.errorContainer
        DiagnosticStatus.RUNNING -> MaterialTheme.colorScheme.secondaryContainer
        DiagnosticStatus.IDLE -> MaterialTheme.colorScheme.surfaceVariant
    }
    val badgeContent = when (overallStatus) {
        DiagnosticStatus.OK -> MaterialTheme.colorScheme.onPrimaryContainer
        DiagnosticStatus.WARN -> MaterialTheme.colorScheme.onTertiaryContainer
        DiagnosticStatus.FAIL -> MaterialTheme.colorScheme.onErrorContainer
        DiagnosticStatus.RUNNING -> MaterialTheme.colorScheme.onSecondaryContainer
        DiagnosticStatus.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val badgeLabel = when (overallStatus) {
        DiagnosticStatus.OK -> stringResource(R.string.diag_status_pass)
        DiagnosticStatus.WARN -> stringResource(R.string.diag_status_warn)
        DiagnosticStatus.FAIL -> stringResource(R.string.diag_status_fail)
        DiagnosticStatus.RUNNING -> stringResource(R.string.diag_status_running)
        DiagnosticStatus.IDLE -> stringResource(R.string.diag_status_idle)
    }

    val lastRunFormatted = remember(diagnostics.lastRunAtMs) {
        diagnostics.lastRunAtMs?.let { millis ->
            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(millis))
        }
    }

    SectionCard(
        title = stringResource(R.string.section_wear_diagnostics),
        icon = Icons.Rounded.NetworkCheck,
        modifier = modifier,
        trailing = {
            Surface(
                shape = RoundedCornerShape(99.dp),
                color = badgeContainer,
                modifier = Modifier.testTag("wear_diag_status_badge")
            ) {
                Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeContent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    ) {
        // Peer package verification row
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = if (peerMatches) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (peerMatches) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = if (peerMatches) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.tertiary
                    },
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.diag_peer_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = cleanPeer.ifEmpty { "—" },
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (peerMatches) {
                            stringResource(R.string.diag_peer_match)
                        } else {
                            stringResource(R.string.diag_peer_mismatch, BridgeConfig.DEFAULT_WATCH_PEER_PKG)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (peerMatches) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        }
                    )
                }
                if (!peerMatches) {
                    TextButton(
                        onClick = onResetPeerPackage,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("diag_reset_peer_btn")
                    ) {
                        Text(
                            text = stringResource(R.string.diag_btn_reset_peer),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 4-step live Wear Engine handshake checklist
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DiagnosticStepRow(
                label = stringResource(R.string.diag_check_provider),
                check = diagnostics.providerCheck
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            DiagnosticStepRow(
                label = stringResource(R.string.diag_check_auth),
                check = diagnostics.authCheck
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            DiagnosticStepRow(
                label = stringResource(R.string.diag_check_watch),
                check = diagnostics.watchCheck
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            DiagnosticStepRow(
                label = stringResource(R.string.diag_check_handshake),
                check = diagnostics.handshakeCheck
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (diagnostics.lastRunAtMs == null) {
            Text(
                text = stringResource(R.string.diag_hint_idle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = onRunHandshakeTest,
                enabled = !diagnostics.isRunning,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("run_handshake_test_btn")
            ) {
                if (diagnostics.isRunning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.diag_btn_running),
                        maxLines = 1
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.diag_btn_run),
                        maxLines = 1
                    )
                }
            }

            if (lastRunFormatted != null) {
                Text(
                    text = lastRunFormatted,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DiagnosticStepRow(
    label: String,
    check: DiagnosticCheck
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier.size(20.dp),
            contentAlignment = Alignment.Center
        ) {
            when (check.status) {
                DiagnosticStatus.RUNNING -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                DiagnosticStatus.OK -> {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DiagnosticStatus.WARN -> {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DiagnosticStatus.FAIL -> {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DiagnosticStatus.IDLE -> {
                    Icon(
                        imageVector = Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (check.detail.isNotBlank()) {
                Text(
                    text = check.detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = when (check.status) {
                        DiagnosticStatus.FAIL -> MaterialTheme.colorScheme.error
                        DiagnosticStatus.WARN -> MaterialTheme.colorScheme.tertiary
                        DiagnosticStatus.OK -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        val dotColor = when (check.status) {
            DiagnosticStatus.OK -> MaterialTheme.colorScheme.primary
            DiagnosticStatus.WARN -> MaterialTheme.colorScheme.tertiary
            DiagnosticStatus.FAIL -> MaterialTheme.colorScheme.error
            DiagnosticStatus.RUNNING -> MaterialTheme.colorScheme.secondary
            DiagnosticStatus.IDLE -> MaterialTheme.colorScheme.outlineVariant
        }
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
    }
}

private fun computeOverallStatus(diagnostics: WearDiagnosticsResult): DiagnosticStatus {
    if (diagnostics.isRunning) return DiagnosticStatus.RUNNING
    val checks = listOf(
        diagnostics.providerCheck.status,
        diagnostics.authCheck.status,
        diagnostics.watchCheck.status,
        diagnostics.handshakeCheck.status
    )
    return when {
        checks.all { it == DiagnosticStatus.IDLE } -> DiagnosticStatus.IDLE
        checks.any { it == DiagnosticStatus.FAIL } -> DiagnosticStatus.FAIL
        checks.all { it == DiagnosticStatus.OK } -> DiagnosticStatus.OK
        checks.any { it == DiagnosticStatus.WARN } -> DiagnosticStatus.WARN
        else -> DiagnosticStatus.IDLE
    }
}
