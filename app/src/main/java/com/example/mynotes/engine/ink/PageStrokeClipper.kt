package com.example.mynotes.engine.ink

import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Pure-Kotlin sampled stroke point used by [PageStrokeClipper] so geometric trimming and
 * splitting logic can be unit-tested cleanly on JVM without native Android dependencies.
 */
data class TrimmablePoint(
    val x: Float,
    val y: Float,
    val elapsedTimeMillis: Long = 0L,
    val toolType: InputToolType = InputToolType.STYLUS,
    val strokeUnitLengthCm: Float = StrokeInput.NO_STROKE_UNIT_LENGTH,
    val pressure: Float = StrokeInput.NO_PRESSURE,
    val tiltRadians: Float = StrokeInput.NO_TILT,
    val orientationRadians: Float = StrokeInput.NO_ORIENTATION,
)

/**
 * Vector stroke trimmer that permanently cuts and deletes any portion of a `Stroke` extending
 * outside the page bounds (`[0..PAGE_WIDTH_WORLD, 0..PAGE_HEIGHT_WORLD]`).
 *
 * Uses parametric line-rectangle clipping on consecutive stroke input segments, interpolating
 * boundary intersection coordinates, pressure, tilt, orientation, and timestamps, and splitting
 * a stroke into multiple clean sub-strokes if it leaves the page and re-enters later.
 */
object PageStrokeClipper {
    private const val EPS = 1e-4f

    /**
     * Trims [stroke] against the page rectangle `[minX..maxX, minY..maxY]`.
     *
     * - Returns `listOf(stroke)` unchanged (zero allocation) if already fully inside.
     * - Returns `emptyList()` if completely outside the page.
     * - Returns 1 or more trimmed [Stroke]s strictly inside the page bounds if clipped.
     */
    fun trimStrokeToPage(
        stroke: Stroke,
        minX: Float = 0f,
        minY: Float = 0f,
        maxX: Float = DocumentLayout.PAGE_WIDTH_WORLD,
        maxY: Float = DocumentLayout.PAGE_HEIGHT_WORLD,
    ): List<Stroke> {
        val inputs = stroke.inputs
        if (inputs.size == 0) return emptyList()

        // Fast path: check stroke bounding box first
        val box = stroke.shape.computeBoundingBox()
        if (box != null && box.xMin >= minX && box.xMax <= maxX && box.yMin >= minY && box.yMax <= maxY) {
            return listOf(stroke)
        }
        if (box != null && (box.xMax < minX || box.xMin > maxX || box.yMax < minY || box.yMin > maxY)) {
            return emptyList()
        }

        val scratch = StrokeInput()
        val points = ArrayList<TrimmablePoint>(inputs.size)
        for (i in 0 until inputs.size) {
            inputs.populate(i, scratch)
            points.add(
                TrimmablePoint(
                    x = scratch.x,
                    y = scratch.y,
                    elapsedTimeMillis = scratch.elapsedTimeMillis,
                    toolType = scratch.toolType,
                    strokeUnitLengthCm = scratch.strokeUnitLengthCm,
                    pressure = scratch.pressure,
                    tiltRadians = scratch.tiltRadians,
                    orientationRadians = scratch.orientationRadians,
                ),
            )
        }

        val trimmedSubPaths = trimPolylineToRect(points, minX, minY, maxX, maxY)
        if (trimmedSubPaths.isEmpty()) return emptyList()

        return trimmedSubPaths.mapNotNull { subPath ->
            buildStrokeFromPoints(stroke, subPath)
        }
    }

    /**
     * Pure-Kotlin parametric polyline clipper splitting [points] into zero or more sub-polylines
     * strictly contained within `[minX..maxX, minY..maxY]`.
     */
    fun trimPolylineToRect(
        points: List<TrimmablePoint>,
        minX: Float = 0f,
        minY: Float = 0f,
        maxX: Float = DocumentLayout.PAGE_WIDTH_WORLD,
        maxY: Float = DocumentLayout.PAGE_HEIGHT_WORLD,
    ): List<List<TrimmablePoint>> {
        if (points.isEmpty()) return emptyList()

        if (points.size == 1) {
            val p = points[0]
            return if (isInside(p.x, p.y, minX, minY, maxX, maxY)) {
                listOf(listOf(p))
            } else {
                emptyList()
            }
        }

        val result = ArrayList<List<TrimmablePoint>>()
        var current = ArrayList<TrimmablePoint>()

        for (i in 0 until points.lastIndex) {
            val a = points[i]
            val b = points[i + 1]
            val clipped = clipSegmentToRect(a.x, a.y, b.x, b.y, minX, minY, maxX, maxY)

            if (clipped == null) {
                if (current.isNotEmpty()) {
                    result.add(current)
                    current = ArrayList()
                }
                continue
            }

            val [t0, t1] = clipped
            val startPt = if (t0 <= EPS) a else interpolate(a, b, t0, minX, minY, maxX, maxY)
            val endPt = if (t1 >= 1f - EPS) b else interpolate(a, b, t1, minX, minY, maxX, maxY)

            if (t0 > EPS) {
                // Re-entered page from outside: flush any previous disconnected sub-path
                if (current.isNotEmpty()) {
                    result.add(current)
                    current = ArrayList()
                }
                current.add(startPt)
            } else if (current.isEmpty()) {
                current.add(startPt)
            }

            val last = current.lastOrNull()
            if (last == null || !isSamePosition(last, endPt)) {
                current.add(endPt)
            }

            if (t1 < 1f - EPS) {
                // Exited page: close this sub-path right on the boundary
                if (current.isNotEmpty()) {
                    result.add(current)
                    current = ArrayList()
                }
            }
        }

        if (current.isNotEmpty()) {
            result.add(current)
        }
        return result
    }

    /**
     * Parametric clipping for segment `P(t) = A + t * (B - A)`, `t in [0, 1]`.
     * Returns `(t0, t1)` if any part lies inside `[minX..maxX, minY..maxY]`, or `null` if outside.
     */
    private fun clipSegmentToRect(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
    ): Pair<Float, Float>? {
        val dx = x1 - x0
        val dy = y1 - y0
        var t0 = 0f
        var t1 = 1f

        val p = floatArrayOf(-dx, dx, -dy, dy)
        val q = floatArrayOf(x0 - minX, maxX - x0, y0 - minY, maxY - y0)

        for (i in 0 until 4) {
            if (abs(p[i]) < 1e-8f) {
                if (q[i] < 0f) return null
            } else {
                val r = q[i] / p[i]
                if (p[i] < 0f) {
                    if (r > t1) return null
                    if (r > t0) t0 = r
                } else {
                    if (r < t0) return null
                    if (r < t1) t1 = r
                }
            }
        }
        return if (t0 <= t1) t0 to t1 else null
    }

    private fun interpolate(
        a: TrimmablePoint,
        b: TrimmablePoint,
        t: Float,
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
    ): TrimmablePoint {
        val clampedT = t.coerceIn(0f, 1f)
        val x = (a.x + (b.x - a.x) * clampedT).coerceIn(minX, maxX)
        val y = (a.y + (b.y - a.y) * clampedT).coerceIn(minY, maxY)
        val elapsed = a.elapsedTimeMillis + ((b.elapsedTimeMillis - a.elapsedTimeMillis) * clampedT).roundToLong()
        val pressure = interpolateOptional(a.pressure, b.pressure, clampedT, StrokeInput.NO_PRESSURE)
        val tilt = interpolateOptional(a.tiltRadians, b.tiltRadians, clampedT, StrokeInput.NO_TILT)
        val orientation = interpolateOptional(a.orientationRadians, b.orientationRadians, clampedT, StrokeInput.NO_ORIENTATION)
        return TrimmablePoint(
            x = x,
            y = y,
            elapsedTimeMillis = elapsed.coerceAtLeast(a.elapsedTimeMillis),
            toolType = a.toolType,
            strokeUnitLengthCm = a.strokeUnitLengthCm,
            pressure = pressure,
            tiltRadians = tilt,
            orientationRadians = orientation,
        )
    }

    private fun interpolateOptional(a: Float, b: Float, t: Float, sentinel: Float): Float {
        if (a == sentinel || b == sentinel) return a
        return a + (b - a) * t
    }

    private fun isInside(x: Float, y: Float, minX: Float, minY: Float, maxX: Float, maxY: Float): Boolean =
        x in minX..maxX && y in minY..maxY

    private fun isSamePosition(a: TrimmablePoint, b: TrimmablePoint): Boolean =
        abs(a.x - b.x) < EPS && abs(a.y - b.y) < EPS

    private fun buildStrokeFromPoints(original: Stroke, points: List<TrimmablePoint>): Stroke? {
        if (points.isEmpty()) return null
        val batch = MutableStrokeInputBatch()
        val baseTime = points.first().elapsedTimeMillis
        var lastTime = -1L

        for ([x, y, elapsedTimeMillis, toolType, strokeUnitLengthCm, pressure, tiltRadians, orientationRadians] in points) {
            val normalizedTime = (elapsedTimeMillis - baseTime).coerceAtLeast(0L)
            val monotonicTime = if (normalizedTime < lastTime) lastTime else normalizedTime
            lastTime = monotonicTime
            batch.add(
                type = toolType,
                x = x,
                y = y,
                elapsedTimeMillis = monotonicTime,
                strokeUnitLengthCm = strokeUnitLengthCm,
                pressure = pressure,
                tiltRadians = tiltRadians,
                orientationRadians = orientationRadians,
            )
        }
        return if (batch.size > 0) {
            Stroke(brush = original.brush, inputs = batch)
        } else {
            null
        }
    }
}
