package com.example.mynotes.engine.elements

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.example.mynotes.domain.model.ElementAsset
import com.example.mynotes.domain.model.ElementAssetType
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Built-in 100% offline vector presets drawn directly to Android [Canvas] so thumbnails,
 * live page elements, and exported/cached page thumbnails stay razor-sharp at any scale.
 */
object BuiltinElementPresets {
    // Math Diagrams
    const val MATH_AXES_2D = "math_axes_2d"
    const val MATH_AXES_3D = "math_axes_3d"
    const val MATH_UNIT_CIRCLE = "math_unit_circle"
    const val MATH_NUMBER_LINE = "math_number_line"
    const val MATH_BELL_CURVE = "math_bell_curve"

    // Sticky Notes & Badges / Callouts
    const val STICKY_YELLOW = "sticky_yellow"
    const val STICKY_PINK = "sticky_pink"
    const val STICKY_BLUE = "sticky_blue"
    const val BADGE_IMPORTANT = "badge_important"
    const val TAG_EXAMPLE = "tag_example"
    const val TAG_PROOF = "tag_proof"
    const val CALLOUT_CHECK = "callout_check"
    const val CALLOUT_ALERT = "callout_alert"

    val mathAssets: List<ElementAsset> = emptyList()

    val stickerAssets: List<ElementAsset> = emptyList()

    val systemAssets: List<ElementAsset> = listOf(
        ElementAsset(
            id = "preset_$STICKY_YELLOW",
            name = "黃色便條",
            collectionId = ElementAsset.COLLECTION_SYSTEM,
            type = ElementAssetType.VECTOR_PRESET,
            presetKey = STICKY_YELLOW,
            defaultWidth = 240f,
            defaultHeight = 220f,
            subCollection = "便條",
        ),
        ElementAsset(
            id = "preset_$STICKY_PINK",
            name = "粉色便條",
            collectionId = ElementAsset.COLLECTION_SYSTEM,
            type = ElementAssetType.VECTOR_PRESET,
            presetKey = STICKY_PINK,
            defaultWidth = 240f,
            defaultHeight = 220f,
            subCollection = "便條",
        ),
        ElementAsset(
            id = "preset_$STICKY_BLUE",
            name = "藍色便條",
            collectionId = ElementAsset.COLLECTION_SYSTEM,
            type = ElementAssetType.VECTOR_PRESET,
            presetKey = STICKY_BLUE,
            defaultWidth = 240f,
            defaultHeight = 220f,
            subCollection = "便條",
        ),
    )

    val all: List<ElementAsset> = systemAssets

    /**
     * Draws the vector preset identified by [presetKey] inside `[0, width] x [0, height]`.
     */
    fun drawPreset(
        canvas: Canvas,
        presetKey: String,
        width: Float,
        height: Float,
    ) {
        if (width <= 1f || height <= 1f) return
        when (presetKey) {
            MATH_AXES_2D -> drawAxes2D(canvas, width, height)
            MATH_AXES_3D -> drawAxes3D(canvas, width, height)
            MATH_UNIT_CIRCLE -> drawUnitCircle(canvas, width, height)
            MATH_NUMBER_LINE -> drawNumberLine(canvas, width, height)
            MATH_BELL_CURVE -> drawBellCurve(canvas, width, height)
            STICKY_YELLOW -> drawStickyNote(canvas, width, height, 0xFFFFF59D.toInt(), 0xFFF2DC6B.toInt(), 0xFFE6C84F.toInt())
            STICKY_PINK -> drawStickyNote(canvas, width, height, 0xFFFCC8D8.toInt(), 0xFFF2A3BD.toInt(), 0xFFE484A5.toInt())
            STICKY_BLUE -> drawStickyNote(canvas, width, height, 0xFFCBE5FF.toInt(), 0xFF9AC8FA.toInt(), 0xFF7CB2EE.toInt())
            BADGE_IMPORTANT -> drawPillBadge(
                canvas, width, height,
                bgColor = 0xFFDC2626.toInt(),
                textColor = Color.WHITE,
                label = "Important",
                icon = "!",
            )
            TAG_EXAMPLE -> drawPillBadge(
                canvas, width, height,
                bgColor = 0xFF2563EB.toInt(),
                textColor = Color.WHITE,
                label = "Example",
                icon = null,
            )
            TAG_PROOF -> drawPillBadge(
                canvas, width, height,
                bgColor = 0xFF0F766E.toInt(),
                textColor = Color.WHITE,
                label = "Proof",
                icon = null,
            )
            CALLOUT_CHECK -> drawCalloutCircle(canvas, width, height, 0xFF16A34A.toInt(), isCheck = true)
            CALLOUT_ALERT -> drawCalloutCircle(canvas, width, height, 0xFFD97706.toInt(), isCheck = false)
        }
    }

    private fun drawArrowHead(
        canvas: Canvas,
        tipX: Float,
        tipY: Float,
        dirX: Float,
        dirY: Float,
        size: Float,
        paint: Paint,
    ) {
        val len = kotlin.math.hypot(dirX, dirY).coerceAtLeast(1e-4f)
        val ux = dirX / len
        val uy = dirY / len
        val px = -uy
        val py = ux
        val path = Path().apply {
            moveTo(tipX, tipY)
            lineTo(tipX - ux * size + px * size * 0.55f, tipY - uy * size + py * size * 0.55f)
            moveTo(tipX, tipY)
            lineTo(tipX - ux * size - px * size * 0.55f, tipY - uy * size - py * size * 0.55f)
        }
        canvas.drawPath(path, paint)
    }

    private fun drawAxes2D(canvas: Canvas, w: Float, h: Float) {
        val pad = min(w, h) * 0.08f
        val cx = w * 0.5f
        val cy = h * 0.5f
        val strokeW = (min(w, h) * 0.016f).coerceIn(1.2f, 4f)

        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x22334155
            style = Paint.Style.STROKE
            strokeWidth = strokeW * 0.55f
        }
        val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1E293B.toInt()
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1E293B.toInt()
            textSize = (min(w, h) * 0.11f).coerceIn(9f, 34f)
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        }

        val stepX = (w - pad * 2f) / 6f
        val stepY = (h - pad * 2f) / 6f

        // Subtle grid lines
        for (i in 1..5) {
            val gx = pad + stepX * i
            val gy = pad + stepY * i
            canvas.drawLine(gx, pad, gx, h - pad, gridPaint)
            canvas.drawLine(pad, gy, w - pad, gy, gridPaint)
        }

        // X and Y axes
        canvas.drawLine(pad, cy, w - pad, cy, axisPaint)
        canvas.drawLine(cx, h - pad, cx, pad, axisPaint)

        val arrowSize = (min(w, h) * 0.055f).coerceIn(4f, 16f)
        drawArrowHead(canvas, w - pad, cy, 1f, 0f, arrowSize, axisPaint)
        drawArrowHead(canvas, cx, pad, 0f, -1f, arrowSize, axisPaint)

        // Axis ticks
        val tickHalf = min(w, h) * 0.024f
        for (i in 1..5) {
            if (i == 3) continue
            val gx = pad + stepX * i
            val gy = pad + stepY * i
            canvas.drawLine(gx, cy - tickHalf, gx, cy + tickHalf, axisPaint)
            canvas.drawLine(cx - tickHalf, gy, cx + tickHalf, gy, axisPaint)
        }

        canvas.drawText("x", w - pad - labelPaint.textSize * 0.55f, cy - tickHalf * 1.9f, labelPaint)
        canvas.drawText("y", cx + tickHalf * 1.7f, pad + labelPaint.textSize * 0.85f, labelPaint)
        labelPaint.textSize *= 0.82f
        canvas.drawText("O", cx - labelPaint.textSize * 1.05f, cy + labelPaint.textSize * 1.15f, labelPaint)
    }

    private fun drawAxes3D(canvas: Canvas, w: Float, h: Float) {
        val m = min(w, h)
        val strokeW = (m * 0.017f).coerceIn(1.2f, 4f)
        val cx = w * 0.48f
        val cy = h * 0.55f
        val len = m * 0.39f

        val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1E293B.toInt()
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val dashPaint = Paint(axisPaint).apply {
            color = 0x66475569
            pathEffect = DashPathEffect(floatArrayOf(m * 0.03f, m * 0.025f), 0f)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1E293B.toInt()
            textSize = (m * 0.11f).coerceIn(9f, 32f)
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        }

        val arrowSize = (m * 0.055f).coerceIn(4f, 16f)

        // +Z (up), +Y (right), +X (down-left isometric)
        val zEndX = cx
        val zEndY = cy - len * 1.08f
        val yEndX = cx + len * 1.02f
        val yEndY = cy
        val xEndX = cx - len * 0.72f
        val xEndY = cy + len * 0.56f

        // Dashed negative axes
        canvas.drawLine(cx, cy, cx, cy + len * 0.62f, dashPaint)
        canvas.drawLine(cx, cy, cx - len * 0.68f, cy, dashPaint)
        canvas.drawLine(cx, cy, cx + len * 0.52f, cy - len * 0.40f, dashPaint)

        // Solid positive axes
        canvas.drawLine(cx, cy, zEndX, zEndY, axisPaint)
        canvas.drawLine(cx, cy, yEndX, yEndY, axisPaint)
        canvas.drawLine(cx, cy, xEndX, xEndY, axisPaint)

        drawArrowHead(canvas, zEndX, zEndY, 0f, -1f, arrowSize, axisPaint)
        drawArrowHead(canvas, yEndX, yEndY, 1f, 0f, arrowSize, axisPaint)
        drawArrowHead(canvas, xEndX, xEndY, xEndX - cx, xEndY - cy, arrowSize, axisPaint)

        canvas.drawText("z", zEndX + m * 0.03f, zEndY + labelPaint.textSize * 0.6f, labelPaint)
        canvas.drawText("y", yEndX - labelPaint.textSize * 0.5f, yEndY - m * 0.04f, labelPaint)
        canvas.drawText("x", xEndX - labelPaint.textSize * 0.65f, xEndY + labelPaint.textSize * 0.75f, labelPaint)
        labelPaint.textSize *= 0.8f
        canvas.drawText("O", cx - labelPaint.textSize * 0.9f, cy - m * 0.025f, labelPaint)
    }

    private fun drawUnitCircle(canvas: Canvas, w: Float, h: Float) {
        val m = min(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val radius = m * 0.34f
        val strokeW = (m * 0.015f).coerceIn(1.2f, 3.6f)

        val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF64748B.toInt()
            style = Paint.Style.STROKE
            strokeWidth = strokeW * 0.85f
            strokeCap = Paint.Cap.ROUND
        }
        val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1E293B.toInt()
            style = Paint.Style.STROKE
            strokeWidth = strokeW * 1.1f
        }
        val vectorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF2563EB.toInt()
            style = Paint.Style.STROKE
            strokeWidth = strokeW * 1.25f
            strokeCap = Paint.Cap.ROUND
        }
        val projPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFDC2626.toInt()
            style = Paint.Style.STROKE
            strokeWidth = strokeW * 0.95f
            pathEffect = DashPathEffect(floatArrayOf(m * 0.025f, m * 0.02f), 0f)
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x1A2563EB
            style = Paint.Style.FILL
        }

        // Axes
        val ext = radius * 1.32f
        val arrowSize = (m * 0.048f).coerceIn(3.5f, 14f)
        canvas.drawLine(cx - ext, cy, cx + ext, cy, axisPaint)
        canvas.drawLine(cx, cy + ext, cx, cy - ext, axisPaint)
        drawArrowHead(canvas, cx + ext, cy, 1f, 0f, arrowSize, axisPaint)
        drawArrowHead(canvas, cx, cy - ext, 0f, -1f, arrowSize, axisPaint)

        // Circle
        canvas.drawCircle(cx, cy, radius, circlePaint)

        // Sample angle theta = 38°
        val angleRad = Math.toRadians(38.0)
        val px = cx + (radius * cos(angleRad)).toFloat()
        val py = cy - (radius * sin(angleRad)).toFloat()

        // Angle arc fill + stroke
        val arcR = radius * 0.28f
        val arcRect = RectF(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
        canvas.drawArc(arcRect, -38f, 38f, true, fillPaint)
        canvas.drawArc(arcRect, -38f, 38f, false, vectorPaint)

        // Radius & projections
        canvas.drawLine(px, py, px, cy, projPaint)
        canvas.drawLine(cx, cy, px, py, vectorPaint)

        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF2563EB.toInt()
            style = Paint.Style.FILL
        }
        canvas.drawCircle(px, py, strokeW * 2.1f, dotPaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF2563EB.toInt()
            textSize = (m * 0.095f).coerceIn(8f, 28f)
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        }
        canvas.drawText("θ", cx + arcR * 1.12f, cy - arcR * 0.22f, labelPaint)
        labelPaint.color = 0xFF475569.toInt()
        labelPaint.textSize = (m * 0.075f).coerceIn(7f, 22f)
        labelPaint.typeface = Typeface.DEFAULT
        canvas.drawText("1", cx + radius + m * 0.02f, cy + labelPaint.textSize * 0.95f, labelPaint)
        canvas.drawText("1", cx + m * 0.025f, cy - radius - m * 0.018f, labelPaint)
    }

    private fun drawNumberLine(canvas: Canvas, w: Float, h: Float) {
        val padX = w * 0.06f
        val cy = h * 0.52f
        val strokeW = (h * 0.042f).coerceIn(1.2f, 3.8f)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1E293B.toInt()
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val arrowSize = (min(w * 0.06f, h * 0.28f)).coerceIn(4f, 16f)
        canvas.drawLine(padX, cy, w - padX, cy, paint)
        drawArrowHead(canvas, w - padX, cy, 1f, 0f, arrowSize, paint)
        drawArrowHead(canvas, padX, cy, -1f, 0f, arrowSize, paint)

        val innerStart = padX + (w - padX * 2f) * 0.10f
        val innerEnd = w - padX - (w - padX * 2f) * 0.10f
        val step = (innerEnd - innerStart) / 6f
        val tickHalf = h * 0.14f

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1E293B.toInt()
            textSize = (h * 0.28f).coerceIn(7f, 24f)
            textAlign = Paint.Align.CENTER
        }
        val originDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF2563EB.toInt()
            style = Paint.Style.FILL
        }

        for (i in 0..6) {
            val x = innerStart + step * i
            val value = i - 3
            val isOrigin = value == 0
            canvas.drawLine(x, cy - tickHalf, x, cy + tickHalf, paint)
            if (isOrigin) {
                canvas.drawCircle(x, cy, strokeW * 1.9f, originDotPaint)
            }
            if (h >= 36f || value % 2 == 0) {
                canvas.drawText(value.toString(), x, cy + tickHalf + textPaint.textSize * 0.95f, textPaint)
            }
        }
    }

    private fun drawBellCurve(canvas: Canvas, w: Float, h: Float) {
        val padX = w * 0.07f
        val padTop = h * 0.14f
        val baseY = h * 0.78f
        val curveH = baseY - padTop
        val spanW = w - padX * 2f
        val strokeW = (min(w, h) * 0.02f).coerceIn(1.2f, 3.6f)

        val curvePath = Path()
        val fillPath = Path()
        val samples = 64
        for (i in 0..samples) {
            val t = i.toFloat() / samples
            val x = padX + spanW * t
            val z = (t - 0.5f) * 6f
            val y = baseY - (exp(-0.5f * z * z) * curveH)
            if (i == 0) {
                curvePath.moveTo(x, y)
                fillPath.moveTo(x, baseY)
                fillPath.lineTo(x, y)
            } else {
                curvePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(padX + spanW, baseY)
        fillPath.close()

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x262563EB
            style = Paint.Style.FILL
        }
        val curvePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF2563EB.toInt()
            style = Paint.Style.STROKE
            strokeWidth = strokeW * 1.15f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1E293B.toInt()
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeCap = Paint.Cap.ROUND
        }
        val meanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF475569.toInt()
            style = Paint.Style.STROKE
            strokeWidth = strokeW * 0.85f
            pathEffect = DashPathEffect(floatArrayOf(curveH * 0.08f, curveH * 0.06f), 0f)
        }

        canvas.drawPath(fillPath, fillPaint)
        canvas.drawLine(w * 0.5f, padTop, w * 0.5f, baseY, meanPaint)
        canvas.drawPath(curvePath, curvePaint)
        canvas.drawLine(padX, baseY, w - padX, baseY, axisPaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1E293B.toInt()
            textSize = (h * 0.14f).coerceIn(8f, 24f)
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        }
        canvas.drawText("μ", w * 0.5f, baseY + labelPaint.textSize * 1.05f, labelPaint)
    }

    private fun drawStickyNote(
        canvas: Canvas,
        w: Float,
        h: Float,
        bodyColor: Int,
        headerColor: Int,
        foldColor: Int,
    ) {
        val m = min(w, h)
        val pad = m * 0.05f
        val left = pad
        val top = pad
        val right = w - pad
        val bottom = h - pad
        val nw = right - left
        val nh = bottom - top
        val fold = min(nw, nh) * 0.18f
        val corner = min(nw, nh) * 0.05f

        // Soft drop shadow
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x1D000000
            style = Paint.Style.FILL
        }
        val shadowPath = Path().apply {
            moveTo(left + corner, top + m * 0.025f)
            lineTo(right, top + m * 0.025f)
            lineTo(right, bottom - fold + m * 0.025f)
            lineTo(right - fold, bottom + m * 0.025f)
            lineTo(left, bottom + m * 0.025f)
            close()
        }
        canvas.drawPath(shadowPath, shadowPaint)

        // Sticky note body with folded bottom-right corner
        val bodyPath = Path().apply {
            moveTo(left, top)
            lineTo(right, top)
            lineTo(right, bottom - fold)
            lineTo(right - fold, bottom)
            lineTo(left, bottom)
            close()
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bodyColor
            style = Paint.Style.FILL
        }
        canvas.drawPath(bodyPath, bodyPaint)

        // Subtle darker adhesive top strip
        val stripPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = headerColor
            style = Paint.Style.FILL
        }
        canvas.drawRect(left, top, right, top + nh * 0.15f, stripPaint)

        // Folded corner flap
        val foldPath = Path().apply {
            moveTo(right - fold, bottom)
            lineTo(right - fold, bottom - fold)
            lineTo(right, bottom - fold)
            close()
        }
        val foldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = foldColor
            style = Paint.Style.FILL
        }
        canvas.drawPath(foldPath, foldPaint)

        // Crisp subtle outline
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x1A000000
            style = Paint.Style.STROKE
            strokeWidth = (m * 0.01f).coerceIn(1f, 2.2f)
        }
        canvas.drawPath(bodyPath, borderPaint)
    }

    private fun drawPillBadge(
        canvas: Canvas,
        w: Float,
        h: Float,
        bgColor: Int,
        textColor: Int,
        label: String,
        icon: String?,
    ) {
        val pad = min(w, h) * 0.06f
        val rect = RectF(pad, pad, w - pad, h - pad)
        val radius = rect.height() * 0.5f

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x22000000
            style = Paint.Style.FILL
        }
        val shadowRect = RectF(rect.left, rect.top + pad * 0.55f, rect.right, rect.bottom + pad * 0.55f)
        canvas.drawRoundRect(shadowRect, radius, radius, shadowPaint)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bgColor
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(rect, radius, radius, bgPaint)

        val display = if (icon != null) "$icon  $label" else label
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = rect.height() * 0.44f
        }
        val maxTextW = rect.width() * 0.84f
        val measured = textPaint.measureText(display)
        if (measured > maxTextW && measured > 1f) {
            textPaint.textSize *= (maxTextW / measured)
        }
        val fm = textPaint.fontMetrics
        val baseline = rect.centerY() - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(display, rect.centerX(), baseline, textPaint)
    }

    private fun drawCalloutCircle(
        canvas: Canvas,
        w: Float,
        h: Float,
        bgColor: Int,
        isCheck: Boolean,
    ) {
        val m = min(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = m * 0.42f

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x24000000
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy + m * 0.03f, r, shadowPaint)

        val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bgColor
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, r, circlePaint)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = (r * 0.24f).coerceIn(2f, 12f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        if (isCheck) {
            val checkPath = Path().apply {
                moveTo(cx - r * 0.38f, cy + r * 0.02f)
                lineTo(cx - r * 0.10f, cy + r * 0.32f)
                lineTo(cx + r * 0.42f, cy - r * 0.28f)
            }
            canvas.drawPath(checkPath, strokePaint)
        } else {
            canvas.drawLine(cx, cy - r * 0.40f, cx, cy + r * 0.08f, strokePaint)
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            canvas.drawCircle(cx, cy + r * 0.38f, (r * 0.14f).coerceIn(1.5f, 7f), dotPaint)
        }
    }
}
