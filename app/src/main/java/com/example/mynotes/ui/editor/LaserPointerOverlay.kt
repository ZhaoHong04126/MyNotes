package com.example.mynotes.ui.editor

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke as ComposeStroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import com.example.mynotes.engine.ink.CanvasViewportTransform
import com.example.mynotes.engine.ink.LaserPointerColorMode
import com.example.mynotes.engine.ink.LaserPointerMath
import com.example.mynotes.engine.ink.LaserPointerSettings
import com.example.mynotes.engine.ink.LaserPointerStyle
import com.example.mynotes.engine.ink.LaserStroke
import com.example.mynotes.engine.ink.WorldPoint

/**
 * Full-canvas translucent overlay for the Reading Mode Laser Pointer:
 * - Renders smooth 60/120fps fading glowing laser trails ([LaserPointerStyle.SOLID_LINE],
 *   [LaserPointerStyle.HOLLOW_LINE]) or a luminous laser dot ([LaserPointerStyle.DOT])
 *   in either [LaserPointerColorMode.RAINBOW] or [LaserPointerColorMode.SINGLE_COLOR].
 * - Stores points in document world coordinates so fading trails stay anchored to the page
 *   if the user zooms or pans.
 * - Supports S Pen (`Stylus`/`Eraser`), Mouse, and single-finger laser pointing while preserving
 *   strict S Pen palm rejection and seamless 2-finger pan & pinch-to-zoom.
 */
@Composable
fun LaserPointerOverlay(
    settings: LaserPointerSettings,
    viewport: CanvasViewportTransform,
    onTransformGesture: (centroid: Offset, pan: Offset, zoom: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestSettings by rememberUpdatedState(settings)
    val latestViewport by rememberUpdatedState(viewport)
    val latestOnTransform by rememberUpdatedState(onTransformGesture)

    var strokes by remember { mutableStateOf<List<LaserStroke>>(emptyList()) }
    var hoverWorldPos by remember { mutableStateOf<WorldPoint?>(null) }
    var frameClockMs by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }

    val hasLiveContent = strokes.isNotEmpty() || hoverWorldPos != null

    // Only run the per-frame animation loop while trails or hover dot are visible (0% idle CPU)
    LaunchedEffect(hasLiveContent) {
        if (!hasLiveContent) return@LaunchedEffect
        while (true) {
            withFrameNanos {
                val nowMs = SystemClock.uptimeMillis()
                frameClockMs = nowMs
                if (strokes.isNotEmpty()) {
                    val pruned = LaserPointerMath.pruneExpiredStrokes(strokes, nowMs)
                    if (pruned != strokes) {
                        strokes = pruned
                    }
                }
            }
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(Unit) {
                var nextStrokeId = 1L
                var activePointerId: PointerId? = null
                var activeStrokeId: Long? = null
                var activeStrokeStartedByTouch = false
                var activeStrokeStartMs = 0L
                var lastStylusActivityMs = 0L

                fun finishActiveStroke(nowMs: Long) {
                    val id = activeStrokeId ?: return
                    strokes = strokes.map { s ->
                        if (s.id == id) s.copy(isActive = false, endedAtMs = nowMs) else s
                    }
                    activePointerId = null
                    activeStrokeId = null
                    activeStrokeStartedByTouch = false
                }

                fun cancelActiveStroke() {
                    val id = activeStrokeId ?: return
                    strokes = strokes.filterNot { it.id == id }
                    activePointerId = null
                    activeStrokeId = null
                    activeStrokeStartedByTouch = false
                }

                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val nowMs = SystemClock.uptimeMillis()
                        frameClockMs = nowMs

                        val stylusChanges = event.changes.filter {
                            it.type == PointerType.Stylus || it.type == PointerType.Eraser
                        }
                        if (stylusChanges.isNotEmpty()) {
                            lastStylusActivityMs = nowMs
                        }

                        // Handle S Pen / Mouse hover feedback (e.g. subtle aim dot in DOT mode)
                        if (event.type == PointerEventType.Exit) {
                            if (stylusChanges.isNotEmpty() || event.changes.any { it.type == PointerType.Mouse }) {
                                hoverWorldPos = null
                            }
                            continue
                        }
                        val pressedChanges = event.changes.filter { it.pressed }
                        if (pressedChanges.isEmpty()) {
                            if (activePointerId != null) {
                                finishActiveStroke(nowMs)
                            }
                            val hoverChange = event.changes.firstOrNull {
                                it.type == PointerType.Stylus ||
                                    it.type == PointerType.Eraser ||
                                    it.type == PointerType.Mouse
                            }
                            hoverWorldPos = if (hoverChange != null) {
                                latestViewport.screenToWorld(hoverChange.position.x, hoverChange.position.y)
                            } else {
                                null
                            }
                            continue
                        }

                        // Pointer is pressed — hide hover preview while live laser is drawing
                        hoverWorldPos = null

                        // 1. Prioritize Stylus / Eraser with strict palm rejection
                        val pressedStylus = stylusChanges.firstOrNull { it.pressed }
                        if (pressedStylus != null) {
                            // If a stray touch stroke had started just before stylus landed, drop it
                            if (activeStrokeStartedByTouch) {
                                cancelActiveStroke()
                            }
                            val wp = latestViewport.screenToWorld(pressedStylus.position.x, pressedStylus.position.y)
                            if (activePointerId != pressedStylus.id || activeStrokeId == null) {
                                finishActiveStroke(nowMs)
                                val currentSettings = latestSettings
                                val newId = nextStrokeId++
                                activePointerId = pressedStylus.id
                                activeStrokeId = newId
                                activeStrokeStartedByTouch = false
                                activeStrokeStartMs = nowMs
                                val initialPts = LaserPointerMath.appendPointIfNeeded(
                                    points = emptyList(),
                                    worldX = wp.x,
                                    worldY = wp.y,
                                    nowMs = nowMs,
                                    style = currentSettings.style,
                                )
                                strokes = strokes + LaserStroke(
                                    id = newId,
                                    points = initialPts,
                                    isActive = true,
                                    style = currentSettings.style,
                                    colorMode = currentSettings.colorMode,
                                    singleColorArgb = currentSettings.singleColorArgb,
                                )
                            } else {
                                val id = activeStrokeId
                                strokes = strokes.map { s ->
                                    if (s.id == id) {
                                        s.copy(
                                            points = LaserPointerMath.appendPointIfNeeded(
                                                points = s.points,
                                                worldX = wp.x,
                                                worldY = wp.y,
                                                nowMs = nowMs,
                                                style = s.style,
                                            ),
                                        )
                                    } else {
                                        s
                                    }
                                }
                            }
                            event.changes.forEach { it.consume() }
                            continue
                        }

                        // 2. Two or more fingers -> smooth 2-finger pan & pinch-to-zoom!
                        val pressedTouches = pressedChanges.filter { it.type == PointerType.Touch }
                        if (pressedTouches.size >= 2) {
                            if (activeStrokeStartedByTouch) {
                                if (nowMs - activeStrokeStartMs < MULTI_TOUCH_CANCEL_WINDOW_MS) {
                                    cancelActiveStroke()
                                } else {
                                    finishActiveStroke(nowMs)
                                }
                            }
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = true)
                            if (zoom != 1f || pan != Offset.Zero) {
                                latestOnTransform(centroid, pan, zoom)
                                pressedTouches.forEach { it.consume() }
                            }
                            continue
                        }

                        // 3. Single Mouse or single Finger (only when Stylus is not recently active -> palm rejection)
                        val singlePointer = pressedChanges.firstOrNull {
                            it.type == PointerType.Mouse ||
                                (it.type == PointerType.Touch && (nowMs - lastStylusActivityMs) > STYLUS_PALM_COOLDOWN_MS)
                        }
                        if (singlePointer == null) {
                            // Likely palm touch right after S Pen hover/lift — ignore cleanly
                            if (activePointerId != null && !activeStrokeStartedByTouch) {
                                finishActiveStroke(nowMs)
                            }
                            continue
                        }

                        val wp = latestViewport.screenToWorld(singlePointer.position.x, singlePointer.position.y)
                        if (activePointerId != singlePointer.id || activeStrokeId == null) {
                            finishActiveStroke(nowMs)
                            val currentSettings = latestSettings
                            val newId = nextStrokeId++
                            activePointerId = singlePointer.id
                            activeStrokeId = newId
                            activeStrokeStartedByTouch = singlePointer.type == PointerType.Touch
                            activeStrokeStartMs = nowMs
                            val initialPts = LaserPointerMath.appendPointIfNeeded(
                                points = emptyList(),
                                worldX = wp.x,
                                worldY = wp.y,
                                nowMs = nowMs,
                                style = currentSettings.style,
                            )
                            strokes = strokes + LaserStroke(
                                id = newId,
                                points = initialPts,
                                isActive = true,
                                style = currentSettings.style,
                                colorMode = currentSettings.colorMode,
                                singleColorArgb = currentSettings.singleColorArgb,
                            )
                        } else {
                            val id = activeStrokeId
                            strokes = strokes.map { s ->
                                if (s.id == id) {
                                    s.copy(
                                        points = LaserPointerMath.appendPointIfNeeded(
                                            points = s.points,
                                            worldX = wp.x,
                                            worldY = wp.y,
                                            nowMs = nowMs,
                                            style = s.style,
                                        ),
                                    )
                                } else {
                                    s
                                }
                            }
                        }
                        singlePointer.consume()
                    }
                }
            },
    ) {
        val nowMs = frameClockMs

        // Render all live and fading laser strokes
        for (stroke in strokes) {
            when (stroke.style) {
                LaserPointerStyle.SOLID_LINE -> drawSolidLaserTrail(stroke, viewport, nowMs)
                LaserPointerStyle.HOLLOW_LINE -> drawHollowLaserTrail(stroke, viewport, nowMs)
                LaserPointerStyle.DOT -> drawLaserDotStroke(stroke, viewport, nowMs)
            }
        }

        // Subtle S Pen / Mouse hover aim dot in DOT mode
        val hoverPos = hoverWorldPos
        if (hoverPos != null && settings.style == LaserPointerStyle.DOT) {
            val screenCenter = viewport.worldToScreen(hoverPos.x, hoverPos.y)
            val color = Color(
                LaserPointerMath.resolveColorArgb(
                    colorMode = settings.colorMode,
                    singleColorArgb = settings.singleColorArgb,
                    cumulativeDistWorld = 0f,
                    nowMs = nowMs,
                ),
            )
            drawLaserDotVisual(
                center = screenCenter,
                color = color,
                alpha = 0.55f,
                baseRadiusPx = 6.5f * density,
            )
        }
    }
}

private fun DrawScope.drawSolidLaserTrail(
    stroke: LaserStroke,
    viewport: CanvasViewportTransform,
    nowMs: Long,
) {
    val pts = stroke.points
    if (pts.isEmpty()) return
    val alpha = LaserPointerMath.strokeAlpha(stroke, nowMs)
    if (alpha <= 0.01f) return
    val baseWidthPx = 5.0f * density

    if (pts.size == 1) {
        val p = pts.first()
        val center = viewport.worldToScreen(p.worldX, p.worldY)
        val color = Color(
            LaserPointerMath.resolveColorArgb(stroke.colorMode, stroke.singleColorArgb, p.cumulativeDistWorld, nowMs),
        )
        drawCircle(color = color.copy(alpha = alpha * 0.10f), radius = baseWidthPx * 1.15f, center = center)
        drawCircle(color = color.copy(alpha = alpha * 0.24f), radius = baseWidthPx * 0.78f, center = center)
        drawCircle(color = color.copy(alpha = alpha * 0.95f), radius = baseWidthPx * 0.48f, center = center)
        return
    }

    val screenPoints = Array(pts.size) { i -> viewport.worldToScreen(pts[i].worldX, pts[i].worldY) }
    val widthFactor = 0.55f + 0.45f * alpha

    // Pass 1 & 2: Delicate outer aura & tight mid-glow
    for (i in 0 until pts.lastIndex) {
        val segDist = (pts[i].cumulativeDistWorld + pts[i + 1].cumulativeDistWorld) * 0.5f
        val color = Color(
            LaserPointerMath.resolveColorArgb(stroke.colorMode, stroke.singleColorArgb, segDist, nowMs),
        )
        drawLine(
            color = color.copy(alpha = alpha * 0.09f),
            start = screenPoints[i],
            end = screenPoints[i + 1],
            strokeWidth = baseWidthPx * 1.90f * widthFactor,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color.copy(alpha = alpha * 0.22f),
            start = screenPoints[i],
            end = screenPoints[i + 1],
            strokeWidth = baseWidthPx * 1.38f * widthFactor,
            cap = StrokeCap.Round,
        )
    }

    // Pass 3: Crisp solid laser core
    for (i in 0 until pts.lastIndex) {
        val segDist = (pts[i].cumulativeDistWorld + pts[i + 1].cumulativeDistWorld) * 0.5f
        val color = Color(
            LaserPointerMath.resolveColorArgb(stroke.colorMode, stroke.singleColorArgb, segDist, nowMs),
        )
        drawLine(
            color = color.copy(alpha = alpha * 0.95f),
            start = screenPoints[i],
            end = screenPoints[i + 1],
            strokeWidth = baseWidthPx * 0.90f * widthFactor,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawHollowLaserTrail(
    stroke: LaserStroke,
    viewport: CanvasViewportTransform,
    nowMs: Long,
) {
    val pts = stroke.points
    if (pts.isEmpty()) return
    val alpha = LaserPointerMath.strokeAlpha(stroke, nowMs)
    if (alpha <= 0.01f) return
    val baseWidthPx = 5.4f * density

    if (pts.size == 1) {
        val p = pts.first()
        val center = viewport.worldToScreen(p.worldX, p.worldY)
        val color = Color(
            LaserPointerMath.resolveColorArgb(stroke.colorMode, stroke.singleColorArgb, p.cumulativeDistWorld, nowMs),
        )
        drawLaserDotVisual(center = center, color = color, alpha = alpha, baseRadiusPx = baseWidthPx * 0.62f)
        return
    }

    val screenPoints = Array(pts.size) { i -> viewport.worldToScreen(pts[i].worldX, pts[i].worldY) }
    val widthFactor = 0.55f + 0.45f * alpha

    // Pass 1: Subtle outer glow + slim crisp colored rim (white core dominates the beam)
    for (i in 0 until pts.lastIndex) {
        val segDist = (pts[i].cumulativeDistWorld + pts[i + 1].cumulativeDistWorld) * 0.5f
        val color = Color(
            LaserPointerMath.resolveColorArgb(stroke.colorMode, stroke.singleColorArgb, segDist, nowMs),
        )
        drawLine(
            color = color.copy(alpha = alpha * 0.08f),
            start = screenPoints[i],
            end = screenPoints[i + 1],
            strokeWidth = baseWidthPx * 1.90f * widthFactor,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color.copy(alpha = alpha * 0.22f),
            start = screenPoints[i],
            end = screenPoints[i + 1],
            strokeWidth = baseWidthPx * 1.44f * widthFactor,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color.copy(alpha = alpha * 0.86f),
            start = screenPoints[i],
            end = screenPoints[i + 1],
            strokeWidth = baseWidthPx * 1.15f * widthFactor,
            cap = StrokeCap.Round,
        )
    }

    // Pass 2: Seamless, prominent pure-white inner core drawn as one continuous path
    val corePath = Path().apply {
        moveTo(screenPoints[0].x, screenPoints[0].y)
        for (i in 1 until screenPoints.size) {
            lineTo(screenPoints[i].x, screenPoints[i].y)
        }
    }
    drawPath(
        path = corePath,
        color = Color.White.copy(alpha = alpha * 0.99f),
        style = ComposeStroke(
            width = baseWidthPx * 0.80f * widthFactor,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        ),
    )
}

private fun DrawScope.drawLaserDotStroke(
    stroke: LaserStroke,
    viewport: CanvasViewportTransform,
    nowMs: Long,
) {
    val tip = stroke.points.lastOrNull() ?: return
    val alpha = LaserPointerMath.strokeAlpha(stroke, nowMs)
    if (alpha <= 0.01f) return
    val center = viewport.worldToScreen(tip.worldX, tip.worldY)
    val color = Color(
        LaserPointerMath.resolveColorArgb(stroke.colorMode, stroke.singleColorArgb, tip.cumulativeDistWorld, nowMs),
    )
    drawLaserDotVisual(
        center = center,
        color = color,
        alpha = alpha,
        baseRadiusPx = 6.5f * density,
    )
}

private fun DrawScope.drawLaserDotVisual(
    center: Offset,
    color: Color,
    alpha: Float,
    baseRadiusPx: Float,
) {
    val outerRadius = baseRadiusPx * 1.95f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                color.copy(alpha = alpha * 0.34f),
                color.copy(alpha = alpha * 0.10f),
                Color.Transparent,
            ),
            center = center,
            radius = outerRadius,
        ),
        radius = outerRadius,
        center = center,
    )
    drawCircle(
        color = color.copy(alpha = alpha * 0.92f),
        radius = baseRadiusPx * 1.05f,
        center = center,
    )
    drawCircle(
        color = Color.White.copy(alpha = alpha * 0.99f),
        radius = baseRadiusPx * 0.72f,
        center = center,
    )
}

private const val STYLUS_PALM_COOLDOWN_MS = 600L
private const val MULTI_TOUCH_CANCEL_WINDOW_MS = 180L
