package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.WatchCuePreview
import com.example.ui.theme.CautionAmber
import com.example.ui.theme.CockpitTextPrimary
import com.example.ui.theme.CockpitTextSecondary
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.WatchAmoledBlack
import com.example.ui.theme.WatchBezelInner
import com.example.ui.theme.WatchBezelOuter
import com.example.ui.theme.WatchCardSurface
import kotlin.math.cos
import kotlin.math.sin

/**
 * Custom Canvas-rendered circular Huawei Watch GT 6 bezel showing a live preview
 * of the latest formatted navigation alert pushed to `nav_watch_bridge`.
 */
@Composable
fun WatchPreviewCard(
    cue: WatchCuePreview?,
    isRelayActive: Boolean,
    isAccessReady: Boolean,
    modifier: Modifier = Modifier
) {
    val accentColor = when {
        !isAccessReady -> CautionAmber
        isRelayActive -> SignalEmerald
        else -> CockpitTextSecondary
    }

    val pulseTransition = rememberInfiniteTransition(label = "watch_pulse")
    val pulsePhase by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_angle"
    )
    val glowAlpha by pulseTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_alpha"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(228.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(228.dp)) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val outerRadius = size.minDimension / 2f - 4.dp.toPx()
                val bezelThickness = 11.dp.toPx()
                val screenRadius = outerRadius - bezelThickness

                // Soft ambient glow behind the bezel when active
                if (isRelayActive && isAccessReady) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = glowAlpha * 0.22f),
                                Color.Transparent
                            ),
                            center = Offset(cx, cy),
                            radius = outerRadius + 10.dp.toPx()
                        ),
                        radius = outerRadius + 6.dp.toPx(),
                        center = Offset(cx, cy)
                    )
                }

                // Side crown button (Huawei Watch GT 6 silhouette hint at ~2 o'clock)
                drawLine(
                    color = WatchBezelOuter,
                    start = Offset(cx + outerRadius * 0.86f, cy - outerRadius * 0.34f),
                    end = Offset(cx + outerRadius * 0.99f, cy - outerRadius * 0.39f),
                    strokeWidth = 10.dp.toPx(),
                    cap = StrokeCap.Round
                )
                // Lower side button (~4 o'clock)
                drawLine(
                    color = WatchBezelInner,
                    start = Offset(cx + outerRadius * 0.88f, cy + outerRadius * 0.29f),
                    end = Offset(cx + outerRadius * 0.97f, cy + outerRadius * 0.33f),
                    strokeWidth = 8.dp.toPx(),
                    cap = StrokeCap.Round
                )

                // Metallic outer watch bezel ring
                drawCircle(
                    color = WatchBezelOuter,
                    radius = outerRadius,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = WatchBezelInner,
                    radius = outerRadius - 3.dp.toPx(),
                    center = Offset(cx, cy)
                )

                // Subtle rotating telemetry arc when relay is live
                val arcInset = outerRadius - 5.dp.toPx()
                drawArc(
                    color = accentColor.copy(alpha = if (isRelayActive) 0.85f else 0.25f),
                    startAngle = if (isRelayActive) pulsePhase else -120f,
                    sweepAngle = if (isRelayActive) 68f else 48f,
                    useCenter = false,
                    topLeft = Offset(cx - arcInset, cy - arcInset),
                    size = Size(arcInset * 2f, arcInset * 2f),
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                )

                // AMOLED circular watch display
                drawCircle(
                    color = WatchAmoledBlack,
                    radius = screenRadius,
                    center = Offset(cx, cy)
                )

                // Crisp radial dial ticks around the watch face edge
                val tickOuter = screenRadius - 5.dp.toPx()
                for (i in 0 until 24) {
                    val angleRad = Math.toRadians((i * 15).toDouble())
                    val isCardinal = i % 6 == 0
                    val tickInner = tickOuter - if (isCardinal) 7.dp.toPx() else 3.5.dp.toPx()
                    drawLine(
                        color = if (isCardinal) {
                            accentColor.copy(alpha = 0.65f)
                        } else {
                            Color.White.copy(alpha = 0.14f)
                        },
                        start = Offset(
                            cx + (tickInner * cos(angleRad)).toFloat(),
                            cy + (tickInner * sin(angleRad)).toFloat()
                        ),
                        end = Offset(
                            cx + (tickOuter * cos(angleRad)).toFloat(),
                            cy + (tickOuter * sin(angleRad)).toFloat()
                        ),
                        strokeWidth = if (isCardinal) 2.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            // Inner AMOLED watch notification content
            AnimatedContent(
                targetState = cue,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                label = "watch_cue_transition"
            ) { activeCue ->
                Column(
                    modifier = Modifier
                        .size(164.dp)
                        .clip(CircleShape)
                        .padding(horizontal = 14.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    // Mini watch status pill
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(accentColor)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = activeCue?.sourceLabel?.uppercase() ?: "WATCH GT 6",
                            fontFamily = MonoFontFamily,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp,
                            color = accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Big glanceable turn arrow glyph
                    Text(
                        text = activeCue?.arrow ?: "➤",
                        fontSize = 36.sp,
                        lineHeight = 38.sp,
                        color = if (activeCue != null) SignalEmerald else CockpitTextSecondary.copy(alpha = 0.55f),
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    if (activeCue != null) {
                        // Mirror-style compact watch card inside the round face
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = WatchCardSurface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = activeCue.title.removePrefix(activeCue.arrow).trim(),
                                    fontFamily = DisplayFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    lineHeight = 14.sp,
                                    color = CockpitTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = activeCue.body,
                                    fontSize = 11.sp,
                                    lineHeight = 13.sp,
                                    color = CockpitTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                if (activeCue.laneHint.isNotEmpty() && !activeCue.body.contains("lane", ignoreCase = true)) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = activeCue.laneHint,
                                        fontFamily = MonoFontFamily,
                                        fontSize = 9.sp,
                                        color = CautionAmber,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                                val etaLine = listOf(
                                    if (activeCue.etaTime.isNotEmpty()) "ETA ${activeCue.etaTime}" else "",
                                    activeCue.timeLeft
                                ).filter { it.isNotEmpty() }.joinToString(" • ")
                                if (etaLine.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = etaLine,
                                        fontFamily = MonoFontFamily,
                                        fontSize = 9.sp,
                                        color = MaterialTheme.colorScheme.secondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.watch_preview_idle_title),
                            fontFamily = DisplayFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = CockpitTextPrimary.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.watch_preview_idle_body),
                            fontSize = 10.sp,
                            lineHeight = 13.sp,
                            color = CockpitTextSecondary,
                            textAlign = TextAlign.Center,
                            maxLines = 2
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stringResource(R.string.watch_preview_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
