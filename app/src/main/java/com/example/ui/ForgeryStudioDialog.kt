package com.example.ui

import android.graphics.Color as AndroidColor
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.MallItemType
import com.example.game.BrushStyle
import com.example.game.ForgeryBitmapHelper
import com.example.game.ForgeryResult
import com.example.game.ForgerySticker
import com.example.game.ForgeryStroke
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentMint
import com.example.ui.theme.AccentRed
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.DisplayMonoFamily
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassSurfaceFrosted
import com.example.ui.theme.GlassSurfaceHigh
import com.example.ui.theme.OnAccentDark
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

@Composable
fun ForgeryStudioOverlay(
    itemType: MallItemType,
    equippedBrushId: String,
    onBrushTick: () -> Unit,
    onSubmit: (ForgeryResult) -> Unit
) {
    val palette = listOf(
        AndroidColor.parseColor("#18202F"),
        AndroidColor.parseColor("#FF5468"),
        AndroidColor.parseColor("#2CE5A7"),
        AndroidColor.parseColor("#FFB547"),
        AndroidColor.parseColor("#4DA3FF"),
        AndroidColor.parseColor("#9E7BFF"),
        AndroidColor.parseColor("#22C55E")
    )
    val stickerOptions = listOf("😂", "⚡", "👑", "🔥", "💀", "💎")

    val shortName = when (itemType) {
        MallItemType.SNEAKER -> "Sneaker"
        MallItemType.HANDBAG -> "Handbag"
        MallItemType.WATCH -> "Watch"
    }

    var secondsLeft by remember { mutableIntStateOf(15) }
    var activeColor by remember { mutableIntStateOf(palette[1]) }
    var brushTier by remember { mutableIntStateOf(1) }
    var activeStyle by remember {
        mutableStateOf(
            when (equippedBrushId) {
                "brush_glitter" -> BrushStyle.GLITTER
                "brush_drip" -> BrushStyle.DRIP
                "brush_crayon" -> BrushStyle.NEON
                else -> BrushStyle.SHARPIE
            }
        )
    }
    var pendingSticker by remember { mutableStateOf<String?>(null) }

    val strokes = remember { mutableStateListOf<ForgeryStroke>() }
    val stickers = remember { mutableStateListOf<ForgerySticker>() }
    val undoHistory = remember { mutableStateListOf<Boolean>() } // true = stroke, false = sticker
    var currentPoints by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var submitted by remember { mutableStateOf(false) }

    val brushWidthRatio = when (brushTier) {
        0 -> 0.025f
        1 -> 0.044f
        else -> 0.068f
    }
    val totalPoints = strokes.sumOf { it.points.size }
    val approxCoverage = (totalPoints * 2 + stickers.size * 12).coerceAtMost(100)
    val estGrade = when {
        totalPoints < 6 && stickers.isEmpty() -> "Blank"
        approxCoverage < 28 -> "Cursed"
        approxCoverage < 55 -> "Bootleg"
        approxCoverage < 82 -> "Almost Legal"
        else -> "Sus Real"
    }

    fun finishAndSubmit() {
        if (submitted) return
        submitted = true
        val res = ForgeryBitmapHelper.renderForgery(itemType, strokes.toList(), stickers.toList())
        onSubmit(res)
    }

    LaunchedEffect(Unit) {
        while (secondsLeft > 0 && !submitted) {
            delay(1000L)
            secondsLeft -= 1
        }
        if (!submitted) finishAndSubmit()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgObsidian.copy(alpha = 0.82f))
            .displayCutoutPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassPanel(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f),
            color = GlassSurfaceFrosted,
            borderColor = GlassBorder,
            cornerRadius = 22.dp,
            contentPadding = PaddingValues(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Left: Wide Drawing Canvas
                Box(
                    modifier = Modifier
                        .weight(1.22f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .border(1.dp, GlassBorder, RoundedCornerShape(16.dp))
                        .pointerInput(activeColor, activeStyle, brushWidthRatio, pendingSticker) {
                            if (pendingSticker != null) {
                                detectTapGestures { offset ->
                                    val nx = (offset.x / size.width).coerceIn(0.06f, 0.94f)
                                    val ny = (offset.y / size.height).coerceIn(0.08f, 0.92f)
                                    stickers.add(ForgerySticker(pendingSticker!!, nx, ny))
                                    undoHistory.add(false)
                                    pendingSticker = null
                                    onBrushTick()
                                }
                            } else {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        val pt = (start.x / size.width).coerceIn(0f, 1f) to (start.y / size.height).coerceIn(0f, 1f)
                                        currentPoints = listOf(pt)
                                        onBrushTick()
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val pt = (change.position.x / size.width).coerceIn(0f, 1f) to (change.position.y / size.height).coerceIn(0f, 1f)
                                        currentPoints = currentPoints + pt
                                    },
                                    onDragEnd = {
                                        if (currentPoints.isNotEmpty()) {
                                            strokes.add(
                                                ForgeryStroke(
                                                    points = currentPoints,
                                                    colorArgb = activeColor,
                                                    widthRatio = brushWidthRatio,
                                                    style = activeStyle
                                                )
                                            )
                                            undoHistory.add(true)
                                        }
                                        currentPoints = emptyList()
                                    }
                                )
                            }
                        }
                        .testTag("forgery_draw_canvas")
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawTemplateGuide(drawContext.canvas.nativeCanvas, size.width, size.height, itemType)
                        val allStrokes = if (currentPoints.isNotEmpty()) {
                            strokes + ForgeryStroke(currentPoints, activeColor, brushWidthRatio, activeStyle)
                        } else strokes
                        for (st in allStrokes) {
                            if (st.points.isEmpty()) continue
                            val p = Path().apply {
                                moveTo(st.points.first().first * size.width, st.points.first().second * size.height)
                                st.points.drop(1).forEach { (nx, ny) ->
                                    lineTo(nx * size.width, ny * size.height)
                                }
                            }
                            val strokeW = st.widthRatio * size.height
                            if (st.style == BrushStyle.NEON) {
                                drawPath(
                                    path = p,
                                    color = Color(st.colorArgb).copy(alpha = 0.28f),
                                    style = Stroke(width = strokeW * 2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                            drawPath(
                                path = p,
                                color = Color(st.colorArgb),
                                style = Stroke(
                                    width = strokeW,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                            if (st.style == BrushStyle.GLITTER) {
                                st.points.forEachIndexed { idx, (nx, ny) ->
                                    if (idx % 3 == 0) {
                                        val jx = ((idx * 17) % 11 - 5) * 1.6f
                                        val jy = ((idx * 23) % 11 - 5) * 1.6f
                                        drawCircle(
                                            color = Color.White,
                                            radius = (strokeW * 0.22f).coerceAtLeast(2.2f),
                                            center = Offset(nx * size.width + jx, ny * size.height + jy)
                                        )
                                    }
                                }
                            } else if (st.style == BrushStyle.DRIP) {
                                st.points.forEachIndexed { idx, (nx, ny) ->
                                    if (idx % 7 == 0) {
                                        val dripLen = ((idx * 13) % 20 + 10).toFloat()
                                        val px = nx * size.width
                                        val py = ny * size.height
                                        drawLine(
                                            color = Color(st.colorArgb),
                                            start = Offset(px, py),
                                            end = Offset(px, py + dripLen),
                                            strokeWidth = (strokeW * 0.45f).coerceAtLeast(2.5f),
                                            cap = StrokeCap.Round
                                        )
                                    }
                                }
                            }
                        }
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            textSize = size.height * 0.18f
                            textAlign = Paint.Align.CENTER
                        }
                        stickers.forEach { st ->
                            drawContext.canvas.nativeCanvas.drawText(
                                st.emoji,
                                st.nx * size.width,
                                st.ny * size.height + size.height * 0.06f,
                                paint
                            )
                        }
                    }
                    StatusChip(
                        text = if (pendingSticker != null) "TAP TO STAMP" else "SKETCH $shortName",
                        tint = AccentMint,
                        bgColor = BgObsidian.copy(alpha = 0.80f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                    )
                }

                // Right: Compact Sleek Tool Panel
                Column(
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Fitting Room", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text("$approxCoverage% · Est: $estGrade", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                            }
                            StatusChip(
                                text = "${secondsLeft}s",
                                tint = if (secondsLeft <= 5) AccentRed else AccentAmber
                            )
                        }

                        // Color Dots
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            palette.forEach { argb ->
                                val sel = activeColor == argb && pendingSticker == null
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(if (sel) 34.dp else 28.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(if (sel) 2.5.dp else 1.dp, if (sel) Color.White else GlassBorder, CircleShape)
                                        .clickable {
                                            activeColor = argb
                                            pendingSticker = null
                                            onBrushTick()
                                        }
                                )
                            }
                        }

                        // Stickers Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            stickerOptions.forEach { emo ->
                                val sel = pendingSticker == emo
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (sel) AccentAmber else GlassSurfaceHigh)
                                        .border(1.dp, if (sel) AccentAmber else GlassBorder, RoundedCornerShape(10.dp))
                                        .clickable {
                                            pendingSticker = if (sel) null else emo
                                            onBrushTick()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(emo, fontSize = 16.sp)
                                }
                            }
                        }

                        // Brush Style Pills
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BrushStyle.entries.forEach { st ->
                                val sel = activeStyle == st && pendingSticker == null
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (sel) AccentMint else GlassSurfaceHigh)
                                        .clickable {
                                            activeStyle = st
                                            pendingSticker = null
                                            onBrushTick()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        st.label,
                                        fontFamily = DisplayMonoFamily,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (sel) OnAccentDark else TextPrimary
                                    )
                                }
                            }
                        }

                        // Size / Undo / Clear row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SecondaryGlassButton(
                                text = when (brushTier) { 0 -> "Small"; 1 -> "Med"; else -> "Bold" },
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    brushTier = (brushTier + 1) % 3
                                    onBrushTick()
                                }
                            )
                            SecondaryGlassButton(
                                text = "Undo",
                                icon = Icons.AutoMirrored.Filled.Undo,
                                enabled = undoHistory.isNotEmpty(),
                                onClick = {
                                    if (undoHistory.isNotEmpty()) {
                                        val wasStroke = undoHistory.removeAt(undoHistory.lastIndex)
                                        if (wasStroke && strokes.isNotEmpty()) {
                                            strokes.removeAt(strokes.lastIndex)
                                        } else if (!wasStroke && stickers.isNotEmpty()) {
                                            stickers.removeAt(stickers.lastIndex)
                                        }
                                    }
                                    onBrushTick()
                                }
                            )
                            SecondaryGlassButton(
                                text = "",
                                icon = Icons.Filled.Delete,
                                contentColor = AccentRed,
                                onClick = {
                                    strokes.clear()
                                    stickers.clear()
                                    undoHistory.clear()
                                    onBrushTick()
                                }
                            )
                        }
                    }

                    PrimaryPillButton(
                        text = "Use Knockoff",
                        icon = Icons.Filled.Check,
                        minHeight = 52.dp,
                        tag = "submit_forgery_button",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { finishAndSubmit() }
                    )
                }
            }
        }
    }
}

private fun drawTemplateGuide(
    canvas: android.graphics.Canvas,
    w: Float,
    h: Float,
    itemType: MallItemType
) {
    val bgPaint = Paint().apply {
        color = AndroidColor.WHITE
        style = Paint.Style.FILL
    }
    canvas.drawRect(0f, 0f, w, h, bgPaint)

    val gridPaint = Paint().apply {
        color = AndroidColor.parseColor("#E9EEF5")
        strokeWidth = 2f
    }
    val step = (w / 14f).coerceAtLeast(20f)
    var x = step
    while (x < w) {
        canvas.drawLine(x, 0f, x, h, gridPaint)
        x += step
    }
    var y = step
    while (y < h) {
        canvas.drawLine(0f, y, w, y, gridPaint)
        y += step
    }

    val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.parseColor("#9BA7B8")
        style = Paint.Style.STROKE
        strokeWidth = 5f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
    }
    val cx = w / 2f
    val cy = h / 2f
    val s = minOf(w / 340f, h / 250f)

    when (itemType) {
        MallItemType.SNEAKER -> {
            val path = AndroidPath().apply {
                moveTo(cx - 118f * s, cy + 50f * s)
                lineTo(cx + 118f * s, cy + 50f * s)
                quadTo(cx + 132f * s, cy + 28f * s, cx + 92f * s, cy + 10f * s)
                lineTo(cx + 30f * s, cy - 8f * s)
                lineTo(cx + 10f * s, cy - 70f * s)
                lineTo(cx - 88f * s, cy - 70f * s)
                lineTo(cx - 108f * s, cy + 18f * s)
                close()
            }
            canvas.drawPath(path, dashPaint)
        }
        MallItemType.HANDBAG -> {
            canvas.drawArc(
                RectF(cx - 44f * s, cy - 84f * s, cx + 44f * s, cy + 6f * s),
                180f, 180f, false, dashPaint
            )
            val bag = AndroidPath().apply {
                moveTo(cx - 86f * s, cy - 36f * s)
                lineTo(cx + 86f * s, cy - 36f * s)
                lineTo(cx + 108f * s, cy + 76f * s)
                lineTo(cx - 108f * s, cy + 76f * s)
                close()
            }
            canvas.drawPath(bag, dashPaint)
        }
        MallItemType.WATCH -> {
            val strap = RectF(cx - 32f * s, cy - 104f * s, cx + 32f * s, cy + 104f * s)
            canvas.drawRoundRect(strap, 14f * s, 14f * s, dashPaint)
            canvas.drawCircle(cx, cy, 68f * s, bgPaint)
            canvas.drawCircle(cx, cy, 68f * s, dashPaint)
        }
    }
}
