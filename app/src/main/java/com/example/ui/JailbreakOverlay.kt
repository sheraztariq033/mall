package com.example.ui

import android.graphics.Paint
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentMint
import com.example.ui.theme.AccentRed
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassSurfaceFrosted
import com.example.ui.theme.GlassSurfaceHigh
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun JailbreakOverlay(
    onLockClick: (Boolean) -> Unit,
    onEscaped: () -> Unit
) {
    val requiredLocks = 3
    var hits by remember { mutableIntStateOf(0) }
    var timeLeft by remember { mutableIntStateOf(15) }
    var needleAngleDeg by remember { mutableFloatStateOf(0f) }
    var zoneStartDeg by remember { mutableFloatStateOf(65f) }
    var zoneSizeDeg by remember { mutableFloatStateOf(62f) }
    var feedback by remember { mutableStateOf("none") }
    var alarmResetBanner by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = when (feedback) {
            "hit" -> 1.06f
            "miss" -> 0.95f
            else -> 1f
        },
        label = "latchScale"
    )

    LaunchedEffect(hits) {
        if (hits >= requiredLocks) {
            delay(200L)
            onEscaped()
        }
    }

    LaunchedEffect(Unit) {
        while (hits < requiredLocks) {
            needleAngleDeg = (needleAngleDeg + 2.8f + hits * 0.7f) % 360f
            delay(16L)
        }
    }

    LaunchedEffect(Unit) {
        while (hits < requiredLocks) {
            delay(1000L)
            if (timeLeft > 1) {
                timeLeft -= 1
            } else if (hits < requiredLocks) {
                timeLeft = 10
                alarmResetBanner = true
                zoneStartDeg = (zoneStartDeg + 95f) % 360f
                onLockClick(false)
                delay(900L)
                alarmResetBanner = false
            }
        }
    }

    LaunchedEffect(feedback) {
        if (feedback != "none") {
            delay(220L)
            feedback = "none"
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgObsidian.copy(alpha = 0.85f))
            .displayCutoutPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassPanel(
            modifier = Modifier.widthIn(max = 560.dp),
            color = GlassSurfaceFrosted,
            borderColor = GlassBorder,
            cornerRadius = 22.dp,
            contentPadding = PaddingValues(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                // Left: Lockpick Dial
                Canvas(
                    modifier = Modifier
                        .size(188.dp)
                        .scale(scale)
                ) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val ringRadius = size.minDimension * 0.40f

                    drawCircle(color = GlassSurfaceHigh, radius = ringRadius, center = Offset(cx, cy))
                    drawCircle(
                        color = GlassBorder,
                        radius = ringRadius,
                        center = Offset(cx, cy),
                        style = Stroke(width = 14.dp.toPx())
                    )
                    drawArc(
                        color = AccentMint,
                        startAngle = zoneStartDeg,
                        sweepAngle = zoneSizeDeg,
                        useCenter = false,
                        topLeft = Offset(cx - ringRadius, cy - ringRadius),
                        size = Size(ringRadius * 2f, ringRadius * 2f),
                        style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                    )
                    val rad = needleAngleDeg * (PI / 180.0)
                    val tipX = cx + (cos(rad) * (ringRadius + 6.dp.toPx())).toFloat()
                    val tipY = cy + (sin(rad) * (ringRadius + 6.dp.toPx())).toFloat()
                    drawLine(
                        color = if (feedback == "miss") AccentRed else AccentAmber,
                        start = Offset(cx, cy),
                        end = Offset(tipX, tipY),
                        strokeWidth = 6.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(color = TextPrimary, radius = 9.dp.toPx(), center = Offset(cx, cy))

                    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.parseColor("#F4F7FB")
                        textSize = size.minDimension * 0.12f
                        textAlign = Paint.Align.CENTER
                        isFakeBoldText = true
                    }
                    drawContext.canvas.nativeCanvas.drawText(
                        "$hits / $requiredLocks",
                        cx,
                        cy + ringRadius * 0.56f,
                        textPaint
                    )
                }

                // Right: Status & Crack Button
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusChip(
                            if (alarmResetBanner) "ALARM RESET!" else "SECURITY LOCK",
                            tint = AccentRed
                        )
                        StatusChip("${timeLeft}s", tint = if (timeLeft <= 4) AccentRed else AccentAmber)
                    }
                    Text("Crack the Vent Latch", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                    Text(
                        "Tap when the needle sweeps across the mint zone (${requiredLocks - hits} pins remaining).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    PrimaryPillButton(
                        text = if (hits >= requiredLocks) "VENT OPEN!" else "Crack Latch",
                        enabled = hits < requiredLocks,
                        minHeight = 52.dp,
                        tag = "jailbreak_crack_button",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (hits >= requiredLocks) return@PrimaryPillButton
                            val mid = (zoneStartDeg + zoneSizeDeg / 2f) % 360f
                            val rawDiff = abs(needleAngleDeg - mid)
                            val diff = if (rawDiff > 180f) 360f - rawDiff else rawDiff
                            if (diff <= zoneSizeDeg / 2f + 10f) {
                                hits += 1
                                feedback = "hit"
                                zoneStartDeg = (zoneStartDeg + 118f + (hits * 37f)) % 360f
                                zoneSizeDeg = (zoneSizeDeg - 6f).coerceAtLeast(44f)
                                onLockClick(true)
                            } else {
                                feedback = "miss"
                                timeLeft = (timeLeft - 1).coerceAtLeast(1)
                                onLockClick(false)
                            }
                        }
                    )
                }
            }
        }
    }
}
