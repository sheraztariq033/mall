package com.example.game

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.Base64
import com.example.data.MallItemType
import java.io.ByteArrayOutputStream
import kotlin.math.min

data class ForgeryStroke(
    val points: List<Pair<Float, Float>>, // normalized 0..1 coordinates
    val colorArgb: Int,
    val widthRatio: Float,
    val style: BrushStyle
)

enum class BrushStyle(val label: String) {
    SHARPIE("Marker"),
    GLITTER("Glitter"),
    NEON("Neon"),
    DRIP("Drip")
}

data class ForgerySticker(
    val emoji: String,
    val nx: Float,
    val ny: Float
)

data class ForgeryResult(
    val itemType: MallItemType,
    val bitmap: Bitmap,
    val base64Jpeg: String,
    val matchScore: Int,
    val grade: String,
    val title: String
)

object ForgeryBitmapHelper {

    fun drawTemplateSilhouette(canvas: Canvas, size: Float, itemType: MallItemType) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFF8EE")
            style = Paint.Style.FILL
        }
        canvas.drawRect(0f, 0f, size, size, bgPaint)

        val gridPaint = Paint().apply {
            color = Color.parseColor("#18000000")
            strokeWidth = 1f
        }
        val step = size / 8f
        for (i in 1..7) {
            canvas.drawLine(i * step, 0f, i * step, size, gridPaint)
            canvas.drawLine(0f, i * step, size, i * step, gridPaint)
        }

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFFFFF")
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1D2433")
            style = Paint.Style.STROKE
            strokeWidth = size * 0.024f
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }

        val path = Path()
        when (itemType) {
            MallItemType.SNEAKER -> {
                path.moveTo(size * 0.12f, size * 0.72f)
                path.lineTo(size * 0.88f, size * 0.72f)
                path.quadTo(size * 0.92f, size * 0.62f, size * 0.78f, size * 0.56f)
                path.lineTo(size * 0.58f, size * 0.44f)
                path.lineTo(size * 0.46f, size * 0.24f)
                path.lineTo(size * 0.22f, size * 0.28f)
                path.lineTo(size * 0.15f, size * 0.56f)
                path.close()
                canvas.drawPath(path, fillPaint)
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(size * 0.12f, size * 0.64f, size * 0.88f, size * 0.64f, strokePaint)
            }
            MallItemType.HANDBAG -> {
                canvas.drawArc(
                    RectF(size * 0.30f, size * 0.14f, size * 0.70f, size * 0.48f),
                    180f, 180f, false, strokePaint
                )
                val body = RectF(size * 0.18f, size * 0.34f, size * 0.82f, size * 0.82f)
                canvas.drawRoundRect(body, size * 0.06f, size * 0.06f, fillPaint)
                canvas.drawRoundRect(body, size * 0.06f, size * 0.06f, strokePaint)
                canvas.drawArc(
                    RectF(size * 0.20f, size * 0.28f, size * 0.80f, size * 0.58f),
                    0f, 180f, false, strokePaint
                )
                canvas.drawRect(size * 0.45f, size * 0.52f, size * 0.55f, size * 0.62f, strokePaint)
            }
            MallItemType.WATCH -> {
                val strap = RectF(size * 0.36f, size * 0.10f, size * 0.64f, size * 0.90f)
                canvas.drawRoundRect(strap, size * 0.04f, size * 0.04f, fillPaint)
                canvas.drawRoundRect(strap, size * 0.04f, size * 0.04f, strokePaint)
                canvas.drawCircle(size * 0.50f, size * 0.50f, size * 0.24f, fillPaint)
                canvas.drawCircle(size * 0.50f, size * 0.50f, size * 0.24f, strokePaint)
                canvas.drawLine(size * 0.50f, size * 0.50f, size * 0.50f, size * 0.34f, strokePaint)
                canvas.drawLine(size * 0.50f, size * 0.50f, size * 0.62f, size * 0.54f, strokePaint)
            }
            MallItemType.CROWN -> {
                path.moveTo(size * 0.16f, size * 0.72f)
                path.lineTo(size * 0.18f, size * 0.34f)
                path.lineTo(size * 0.36f, size * 0.52f)
                path.lineTo(size * 0.50f, size * 0.22f)
                path.lineTo(size * 0.64f, size * 0.52f)
                path.lineTo(size * 0.82f, size * 0.34f)
                path.lineTo(size * 0.84f, size * 0.72f)
                path.close()
                canvas.drawPath(path, fillPaint)
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(size * 0.16f, size * 0.63f, size * 0.84f, size * 0.63f, strokePaint)
                canvas.drawCircle(size * 0.50f, size * 0.52f, size * 0.04f, strokePaint)
            }
            MallItemType.PORTRAIT -> {
                val frame = RectF(size * 0.18f, size * 0.14f, size * 0.82f, size * 0.86f)
                canvas.drawRoundRect(frame, size * 0.03f, size * 0.03f, fillPaint)
                canvas.drawRoundRect(frame, size * 0.03f, size * 0.03f, strokePaint)
                val inner = RectF(size * 0.26f, size * 0.22f, size * 0.74f, size * 0.78f)
                canvas.drawRect(inner, strokePaint)
                canvas.drawCircle(size * 0.50f, size * 0.44f, size * 0.10f, strokePaint)
                canvas.drawArc(
                    RectF(size * 0.34f, size * 0.56f, size * 0.66f, size * 0.82f),
                    180f, 180f, false, strokePaint
                )
            }
            MallItemType.VASE -> {
                path.moveTo(size * 0.38f, size * 0.16f)
                path.lineTo(size * 0.62f, size * 0.16f)
                path.lineTo(size * 0.58f, size * 0.32f)
                path.quadTo(size * 0.82f, size * 0.48f, size * 0.66f, size * 0.82f)
                path.lineTo(size * 0.34f, size * 0.82f)
                path.quadTo(size * 0.18f, size * 0.48f, size * 0.42f, size * 0.32f)
                path.close()
                canvas.drawPath(path, fillPaint)
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(size * 0.34f, size * 0.56f, size * 0.66f, size * 0.56f, strokePaint)
            }
        }
    }

    fun renderForgery(
        itemType: MallItemType,
        strokes: List<ForgeryStroke>,
        stickers: List<ForgerySticker>,
        sizePx: Int = 256
    ): ForgeryResult {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val s = sizePx.toFloat()
        drawTemplateSilhouette(canvas, s, itemType)

        for (stroke in strokes) {
            if (stroke.points.isEmpty()) continue
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = stroke.colorArgb
                style = Paint.Style.STROKE
                strokeWidth = (stroke.widthRatio * s).coerceAtLeast(3f)
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                if (stroke.style == BrushStyle.NEON) {
                    setShadowLayer(stroke.widthRatio * s * 0.9f, 0f, 0f, stroke.colorArgb)
                }
            }
            val p = Path()
            val first = stroke.points.first()
            p.moveTo(first.first * s, first.second * s)
            for (i in 1 until stroke.points.size) {
                val pt = stroke.points[i]
                p.lineTo(pt.first * s, pt.second * s)
            }
            canvas.drawPath(p, paint)

            if (stroke.style == BrushStyle.GLITTER) {
                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    style = Paint.Style.FILL
                }
                stroke.points.forEachIndexed { idx, pt ->
                    if (idx % 3 == 0) {
                        val jx = ((idx * 17) % 11 - 5) * 1.4f
                        val jy = ((idx * 23) % 11 - 5) * 1.4f
                        canvas.drawCircle(pt.first * s + jx, pt.second * s + jy, 2.2f, dotPaint)
                    }
                }
            }
            if (stroke.style == BrushStyle.DRIP) {
                val dripPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = stroke.colorArgb
                    strokeWidth = (stroke.widthRatio * s * 0.45f).coerceAtLeast(2f)
                    strokeCap = Paint.Cap.ROUND
                }
                stroke.points.forEachIndexed { idx, pt ->
                    if (idx % 7 == 0) {
                        val len = ((idx * 13) % 18 + 8).toFloat()
                        canvas.drawLine(pt.first * s, pt.second * s, pt.first * s, pt.second * s + len, dripPaint)
                    }
                }
            }
        }

        val stickerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = s * 0.16f
            textAlign = Paint.Align.CENTER
        }
        for (st in stickers) {
            canvas.drawText(st.emoji, st.nx * s, st.ny * s + s * 0.05f, stickerPaint)
        }

        val totalPoints = strokes.sumOf { it.points.size }
        val colorCount = strokes.map { it.colorArgb }.distinct().size
        val rawScore = min(98, (totalPoints / 2) + (colorCount * 11) + (stickers.size * 9))
        val matchScore = rawScore.coerceIn(7, 96)
        val grade = when {
            totalPoints < 6 -> "Literally Blank"
            matchScore < 28 -> "Cursed Artifact"
            matchScore < 50 -> "Lawyer Needed"
            matchScore < 72 -> "Certified Bootleg"
            matchScore < 88 -> "Almost Legal"
            else -> "Suspiciously Real"
        }

        val title = when (itemType) {
            MallItemType.SNEAKER -> when {
                matchScore < 35 -> "Air Wobble 99"
                matchScore < 65 -> "Not-Jordan X"
                else -> "Faux Vault Pro"
            }
            MallItemType.HANDBAG -> when {
                matchScore < 35 -> "Guccy Scrawl"
                matchScore < 65 -> "Sussy Tote"
                else -> "Almost Couture"
            }
            MallItemType.WATCH -> when {
                matchScore < 35 -> "Faulex Tick"
                matchScore < 65 -> "Sharpie Crown"
                else -> "Bling Impostor"
            }
            MallItemType.CROWN -> when {
                matchScore < 35 -> "Burger Foil Hat"
                matchScore < 65 -> "Plastic Tiara"
                else -> "Royal Knockoff"
            }
            MallItemType.PORTRAIT -> when {
                matchScore < 35 -> "Stickman Louvre"
                matchScore < 65 -> "Wobbly Warhol"
                else -> "Fake Masterpiece"
            }
            MallItemType.VASE -> when {
                matchScore < 35 -> "Cursed Soup Jar"
                matchScore < 65 -> "Dollar Store Urn"
                else -> "Ming-ish Pottery"
            }
        }

        val small = Bitmap.createScaledBitmap(bitmap, 160, 160, true)
        val baos = ByteArrayOutputStream()
        small.compress(Bitmap.CompressFormat.JPEG, 68, baos)
        val base64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)

        return ForgeryResult(
            itemType = itemType,
            bitmap = bitmap,
            base64Jpeg = base64,
            matchScore = matchScore,
            grade = grade,
            title = title
        )
    }

    fun decodeBase64(base64: String): Bitmap? {
        if (base64.isBlank()) return null
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }
}
