package com.example.mynotes.engine.shape

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Geometric primitives recognized by the offline pure-Kotlin [ShapeRecognizer].
 */
sealed interface RecognizedShape {
    /** Ordered geometric outline points in the same coordinate space as the input stroke. */
    val outlinePoints: List<Offset>

    /** Whether [outlinePoints] forms a closed contour (with last point matching first). */
    val isClosed: Boolean

    data class StraightLine(
        val start: Offset,
        val end: Offset,
        val isAxisSnapped: Boolean,
        override val outlinePoints: List<Offset>,
    ) : RecognizedShape {
        override val isClosed: Boolean = false
    }

    data class Triangle(
        val vertices: List<Offset>,
        override val outlinePoints: List<Offset>,
    ) : RecognizedShape {
        override val isClosed: Boolean = true
    }

    data class Rectangle(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val isSquare: Boolean,
        override val outlinePoints: List<Offset>,
    ) : RecognizedShape {
        override val isClosed: Boolean = true
    }

    data class CircleOrEllipse(
        val center: Offset,
        val radiusX: Float,
        val radiusY: Float,
        val isCircle: Boolean,
        override val outlinePoints: List<Offset>,
    ) : RecognizedShape {
        override val isClosed: Boolean = true
    }

    data class Star(
        val center: Offset,
        val outerRadius: Float,
        val innerRadius: Float,
        val rotationRad: Float,
        val isPentagramInput: Boolean,
        override val outlinePoints: List<Offset>,
    ) : RecognizedShape {
        override val isClosed: Boolean = true
    }
}

/**
 * 100% offline, zero-dependency pure-Kotlin geometric shape recognizer operating on a single
 * hand-drawn stroke (`List<Offset>`).
 *
 * Supported shapes:
 * - [RecognizedShape.StraightLine] — open stroke with optional `±5°` horizontal/vertical snap
 * - [RecognizedShape.Star] (5-pointed star via 1-stroke pentagram OR 10-vertex outline)
 * - [RecognizedShape.Triangle] (3 dominant vertices)
 * - [RecognizedShape.Rectangle] (4 near-right-angle vertices; snaps to Square within `0.85..1.15`)
 * - [RecognizedShape.CircleOrEllipse] (smooth closed curve; snaps to Circle within `0.82..1.22`)
 */
object ShapeRecognizer {

    const val CLOSED_DISTANCE_RATIO = 0.28f
    const val LINE_PERPENDICULAR_DISTANCE_RATIO = 0.08f
    const val LINE_AXIS_SNAP_DEGREES = 5f
    const val SQUARE_RATIO_MIN = 0.85f
    const val SQUARE_RATIO_MAX = 1.15f
    const val CIRCLE_RATIO_MIN = 0.82f
    const val CIRCLE_RATIO_MAX = 1.22f

    private const val MIN_RAW_POINTS = 4
    private const val MIN_BOUNDING_DIAGONAL = 18f
    private const val MIN_PATH_LENGTH = 20f
    private const val DEDUPE_MIN_DIST = 0.5f
    private const val RESAMPLE_COUNT = 96
    private const val STAR_OUTLINE_RESAMPLE_COUNT = 120
    private const val ELLIPSE_OUTPUT_SEGMENTS = 72

    /** Regular 5-pointed star inner-to-outer radius ratio: `sin(18°) / sin(54°) ≈ 0.381966`. */
    private const val STAR_INNER_RADIUS_RATIO = 0.381966f

    /**
     * Analyzes [rawPoints] from a single hand-drawn stroke and returns the cleanest matching
     * [RecognizedShape], or `null` if the stroke does not confidently match a geometric primitive.
     */
    fun recognize(rawPoints: List<Offset>): RecognizedShape? {
        if (rawPoints.size < MIN_RAW_POINTS) return null

        val cleaned = deduplicatePoints(rawPoints)
        if (cleaned.size < MIN_RAW_POINTS) return null

        val bounds = computeBounds(cleaned)
        if (bounds.diagonal < MIN_BOUNDING_DIAGONAL) return null

        val pathLength = computePathLength(cleaned)
        if (pathLength < MIN_PATH_LENGTH) return null

        val startEndDist = distance(cleaned.first(), cleaned.last())
        val closedContour = extractClosedContourOrNull(cleaned, bounds, pathLength, startEndDist)
            ?: return recognizeStraightLine(cleaned, pathLength)

        // 2. Closed stroke -> Resample evenly for consistent geometry analysis
        val closedBounds = computeBounds(closedContour)
        if (closedBounds.diagonal < MIN_BOUNDING_DIAGONAL) return null
        val resampled = resampleEvenly(closedContour, RESAMPLE_COUNT)

        // 3. 5-Pointed Star (check first: handles both 1-stroke pentagram and 10-vertex outline)
        recognizeStar(closedContour, resampled, closedBounds)?.let { return it }

        // 4. Cyclic RDP corner extraction for polygons
        val simplifiedPrimary = simplifyClosedPolygon(
            points = resampled,
            epsilon = closedBounds.diagonal * 0.055f,
            mergeThreshold = closedBounds.diagonal * 0.10f,
            minTurnDegrees = 24f,
        )

        // 5. Triangle (3 dominant vertices)
        recognizeTriangle(simplifiedPrimary, resampled, closedBounds)?.let { return it }

        // Fallback triangle check if a slightly rounded corner produced a 4th very wide vertex
        if (simplifiedPrimary.size == 4) {
            val simplifiedCoarse = simplifyClosedPolygon(
                points = resampled,
                epsilon = closedBounds.diagonal * 0.078f,
                mergeThreshold = closedBounds.diagonal * 0.12f,
                minTurnDegrees = 30f,
            )
            if (simplifiedCoarse.size == 3) {
                recognizeTriangle(simplifiedCoarse, resampled, closedBounds)?.let { return it }
            }
        }

        // 6. Compare Rectangle/Square vs Circle/Ellipse candidates using normalized edge fit
        val rectCandidate = evaluateRectangleCandidate(simplifiedPrimary, resampled, closedBounds)
        val ellipseCandidate = evaluateCircleOrEllipseCandidate(resampled, closedBounds)

        return when {
            rectCandidate != null && ellipseCandidate != null -> {
                if (rectCandidate.fitError <= ellipseCandidate.fitError * 1.08f) {
                    rectCandidate.shape
                } else {
                    ellipseCandidate.shape
                }
            }
            rectCandidate != null -> rectCandidate.shape
            ellipseCandidate != null -> ellipseCandidate.shape
            else -> null
        }
    }

    // -------------------------------------------------------------------------
    // Stage 1: Straight Line (Open Stroke)
    // -------------------------------------------------------------------------

    private fun recognizeStraightLine(
        points: List<Offset>,
        pathLength: Float,
    ): RecognizedShape.StraightLine? {
        val start = points.first()
        val rawEnd = points.last()
        val length = distance(start, rawEnd)
        if (length < MIN_BOUNDING_DIAGONAL) return null

        // Reject folded/doubled-back strokes whose path length far exceeds start-to-end distance
        if (pathLength > length * 1.18f) return null

        var maxPerpendicularDist = 0f
        for (i in 1 until points.lastIndex) {
            val d = pointToSegmentDistance(points[i], start, rawEnd)
            if (d > maxPerpendicularDist) maxPerpendicularDist = d
        }
        if (maxPerpendicularDist >= length * LINE_PERPENDICULAR_DISTANCE_RATIO) return null

        val dx = rawEnd.x - start.x
        val dy = rawEnd.y - start.y
        val angleFromHorizontalDeg = Math.toDegrees(atan2(abs(dy).toDouble(), abs(dx).toDouble())).toFloat()

        val [snappedEnd, axisSnapped] = when {
            angleFromHorizontalDeg <= LINE_AXIS_SNAP_DEGREES -> {
                Offset(rawEnd.x, start.y) to true
            }
            angleFromHorizontalDeg >= 90f - LINE_AXIS_SNAP_DEGREES -> {
                Offset(start.x, rawEnd.y) to true
            }
            else -> rawEnd to false
        }

        return RecognizedShape.StraightLine(
            start = start,
            end = snappedEnd,
            isAxisSnapped = axisSnapped,
            outlinePoints = listOf(start, snappedEnd),
        )
    }

    // -------------------------------------------------------------------------
    // Stage 2: Closedness Detection (with minor end-overshoot trimming)
    // -------------------------------------------------------------------------

    private fun extractClosedContourOrNull(
        points: List<Offset>,
        bounds: Bounds,
        pathLength: Float,
        startEndDist: Float,
    ): List<Offset>? {
        // Primary closedness check: distance(first, last) < boundingBoxDiagonal * 0.28f
        if (startEndDist < bounds.diagonal * CLOSED_DISTANCE_RATIO) {
            return points
        }

        // Secondary minor-overshoot check: user closed the loop and trailed slightly past start
        if (startEndDist < bounds.diagonal * 0.42f && pathLength > bounds.diagonal * 2.2f) {
            val searchStart = (points.size * 0.78f).toInt().coerceAtLeast(3)
            var bestIdx = -1
            var bestDist = bounds.diagonal * 0.15f
            val first = points.first()
            for (i in searchStart until points.size) {
                val d = distance(first, points[i])
                if (d < bestDist) {
                    bestDist = d
                    bestIdx = i
                }
            }
            if (bestIdx >= 3) {
                return points.subList(0, bestIdx + 1)
            }
        }
        return null
    }

    // -------------------------------------------------------------------------
    // Stage 3: 5-Pointed Star (1-Stroke Pentagram OR 10-Vertex Outline)
    // -------------------------------------------------------------------------

    private fun recognizeStar(
        closedContour: List<Offset>,
        resampled: List<Offset>,
        bounds: Bounds,
    ): RecognizedShape.Star? {
        // Case A: Self-intersecting 5-segment 1-stroke pentagram
        recognizePentagramStar(resampled, bounds)?.let { return it }

        // Case B: Alternating outer/inner radial peaks (~10-vertex outline star)
        val denseResampled = resampleEvenly(closedContour, STAR_OUTLINE_RESAMPLE_COUNT)
        recognizeOutlineStar(denseResampled, bounds)?.let { return it }

        return null
    }

    private fun recognizePentagramStar(
        resampled: List<Offset>,
        bounds: Bounds,
    ): RecognizedShape.Star? {
        val candidates = listOf(0.055f, 0.072f, 0.042f)
        for (epsFactor in candidates) {
            val vertices = simplifyClosedPolygon(
                points = resampled,
                epsilon = bounds.diagonal * epsFactor,
                mergeThreshold = bounds.diagonal * 0.13f,
                minTurnDegrees = 25f,
            )
            if (vertices.size != 5) continue

            val intersections = countCyclicProperIntersections(vertices)
            if (intersections < 4) continue

            // Every pentagram tip should have a sharp acute interior angle (< 82°)
            var sharpTipCount = 0
            for (i in 0 until 5) {
                val prev = vertices[(i + 4) % 5]
                val curr = vertices[i]
                val next = vertices[(i + 1) % 5]
                val interiorDeg = interiorAngleDegrees(prev, curr, next)
                if (interiorDeg < 82f) {
                    sharpTipCount++
                }
            }
            if (sharpTipCount < 4) continue

            val center = averagePoint(vertices)
            val radii = vertices.map { distance(it, center) }
            val meanR = radii.average().toFloat()
            if (meanR < bounds.diagonal * 0.25f) continue
            if (radii.any { it < meanR * 0.45f }) continue

            if (!hasFiveWellDistributedAngles(vertices, center)) continue

            return buildSymmetricStar(
                outerTips = vertices,
                isPentagramInput = true,
            )
        }
        return null
    }

    private fun recognizeOutlineStar(
        resampled: List<Offset>,
        bounds: Bounds,
    ): RecognizedShape.Star? {
        // Guard: an outline star should not have heavy self-intersections
        val coarseVertices = simplifyClosedPolygon(
            points = resampled,
            epsilon = bounds.diagonal * 0.032f,
            mergeThreshold = bounds.diagonal * 0.06f,
            minTurnDegrees = 20f,
        )

        // Subcase B1: RDP directly found ~10 alternating outer/inner vertices
        if (coarseVertices.size == 10 && countCyclicProperIntersections(coarseVertices) <= 1) {
            val center = averagePoint(coarseVertices)
            val evenRadii = (0 until 10 step 2).map { distance(coarseVertices[it], center) }
            val oddRadii = (1 until 10 step 2).map { distance(coarseVertices[it], center) }
            val evenMean = evenRadii.average().toFloat()
            val oddMean = oddRadii.average().toFloat()

            val [outerIndices, innerMean, outerMean] = if (evenMean > oddMean) {
                Triple((0 until 10 step 2).toList(), oddMean, evenMean)
            } else {
                Triple((1 until 10 step 2).toList(), evenMean, oddMean)
            }

            val ratio = if (outerMean > 1e-3f) innerMean / outerMean else 1f
            if (ratio in 0.20f..0.72f) {
                val outerTips = outerIndices.map { coarseVertices[it] }
                val innerValleys = (0 until 10).filter { it !in outerIndices }.map { coarseVertices[it] }
                val strictlyAlternating = outerTips.minOf { distance(it, center) } >
                    innerValleys.maxOf { distance(it, center) } * 0.92f
                if (strictlyAlternating && hasFiveWellDistributedAngles(outerTips, center)) {
                    return buildSymmetricStar(
                        outerTips = outerTips,
                        isPentagramInput = false,
                    )
                }
            }
        }

        // Subcase B2: Smooth radial peak/valley detector (resilient to slightly rounded star points)
        val n = resampled.size
        if (n < 40) return null
        val center = averagePoint(resampled)
        val rawRadii = FloatArray(n) { i -> distance(resampled[i], center) }
        val smoothRadii = FloatArray(n) { i ->
            (rawRadii[(i - 2 + n) % n] +
                2f * rawRadii[(i - 1 + n) % n] +
                3f * rawRadii[i] +
                2f * rawRadii[(i + 1) % n] +
                rawRadii[(i + 2) % n]) / 9f
        }

        val meanR = smoothRadii.average().toFloat()
        if (meanR < bounds.diagonal * 0.18f) return null

        val minSeparation = (n / 14).coerceAtLeast(4)
        val maxima = findCyclicLocalExtrema(smoothRadii, isMax = true, minSeparation = minSeparation)
        val minima = findCyclicLocalExtrema(smoothRadii, isMax = false, minSeparation = minSeparation)

        if (maxima.size == 5 && minima.size == 5) {
            val outerTips = maxima.map { resampled[it] }
            val outerMean = maxima.map { smoothRadii[it] }.average().toFloat()
            val innerMean = minima.map { smoothRadii[it] }.average().toFloat()
            val ratio = if (outerMean > 1e-3f) innerMean / outerMean else 1f

            if (
                ratio in 0.22f..0.70f &&
                maxima.minOf { smoothRadii[it] } > minima.maxOf { smoothRadii[it] } * 1.05f &&
                hasFiveWellDistributedAngles(outerTips, center)
            ) {
                return buildSymmetricStar(
                    outerTips = outerTips,
                    isPentagramInput = false,
                )
            }
        }

        return null
    }

    private fun buildSymmetricStar(
        outerTips: List<Offset>,
        isPentagramInput: Boolean,
    ): RecognizedShape.Star {
        val tipBounds = computeBounds(outerTips)
        val center = Offset(
            x = (tipBounds.minX + tipBounds.maxX) * 0.5f,
            y = (tipBounds.minY + tipBounds.maxY) * 0.5f,
        )
        val outerRadius = outerTips.map { distance(it, center) }.average().toFloat()
        val innerRadius = outerRadius * STAR_INNER_RADIUS_RATIO

        // Align rotation to the drawn tip closest to 12 o'clock (-90°), snapping upright within ±22°
        val topAngle = (-PI / 2.0).toFloat()
        var bestTipAngle = topAngle
        var bestAngleDiff = Float.MAX_VALUE
        for (tip in outerTips) {
            val a = atan2(tip.y - center.y, tip.x - center.x)
            val diff = abs(normalizeAngleRad(a - topAngle))
            if (diff < bestAngleDiff) {
                bestAngleDiff = diff
                bestTipAngle = a
            }
        }
        val uprightSnapRad = Math.toRadians(22.0).toFloat()
        val rotationRad = if (bestAngleDiff <= uprightSnapRad) topAngle else bestTipAngle

        val outline = ArrayList<Offset>(11)
        val stepRad = (PI / 5.0).toFloat() // 36° between alternating outer and inner vertices
        for (i in 0 until 10) {
            val angle = rotationRad + i * stepRad
            val r = if (i % 2 == 0) outerRadius else innerRadius
            outline.add(
                Offset(
                    x = center.x + cos(angle) * r,
                    y = center.y + sin(angle) * r,
                ),
            )
        }
        outline.add(outline.first())

        return RecognizedShape.Star(
            center = center,
            outerRadius = outerRadius,
            innerRadius = innerRadius,
            rotationRad = rotationRad,
            isPentagramInput = isPentagramInput,
            outlinePoints = outline,
        )
    }

    private fun hasFiveWellDistributedAngles(tips: List<Offset>, center: Offset): Boolean {
        if (tips.size != 5) return false
        val angles = tips
            .map { atan2((it.y - center.y).toDouble(), (it.x - center.x).toDouble()) }
            .sorted()
        val twoPi = 2.0 * PI
        var minGapDeg = Double.MAX_VALUE
        var maxGapDeg = 0.0
        for (i in 0 until 5) {
            val next = if (i == 4) angles[0] + twoPi else angles[i + 1]
            val gapDeg = Math.toDegrees(next - angles[i])
            if (gapDeg < minGapDeg) minGapDeg = gapDeg
            if (gapDeg > maxGapDeg) maxGapDeg = gapDeg
        }
        return minGapDeg >= 28.0 && maxGapDeg <= 130.0
    }

    // -------------------------------------------------------------------------
    // Stage 4: Triangle (3 Dominant Vertices)
    // -------------------------------------------------------------------------

    private fun recognizeTriangle(
        vertices: List<Offset>,
        resampled: List<Offset>,
        bounds: Bounds,
    ): RecognizedShape.Triangle? {
        if (vertices.size != 3) return null

        val a = vertices[0]
        val b = vertices[1]
        val c = vertices[2]

        val minSide = minOf(distance(a, b), distance(b, c), distance(c, a))
        if (minSide < bounds.diagonal * 0.18f) return null

        val area = abs((b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)) * 0.5f
        val boundingBoxArea = (bounds.width * bounds.height).coerceAtLeast(1f)
        if (area < boundingBoxArea * 0.12f) return null

        val closedPoly = listOf(a, b, c, a)
        val [meanDist, maxDist] = polygonFitDistances(resampled, closedPoly)
        if (meanDist > bounds.diagonal * 0.068f || maxDist > bounds.diagonal * 0.16f) {
            return null
        }

        return RecognizedShape.Triangle(
            vertices = listOf(a, b, c),
            outlinePoints = closedPoly,
        )
    }

    // -------------------------------------------------------------------------
    // Stage 5: Rectangle / Square vs Circle / Ellipse
    // -------------------------------------------------------------------------

    private data class ScoredShape(
        val shape: RecognizedShape,
        val fitError: Float,
    )

    private fun evaluateRectangleCandidate(
        simplifiedPrimary: List<Offset>,
        resampled: List<Offset>,
        bounds: Bounds,
    ): ScoredShape? {
        val candidateVertexSets = buildList {
            if (simplifiedPrimary.size == 4) add(simplifiedPrimary)
            if (simplifiedPrimary.size in 5..6) {
                val coarser = simplifyClosedPolygon(
                    points = resampled,
                    epsilon = bounds.diagonal * 0.075f,
                    mergeThreshold = bounds.diagonal * 0.12f,
                    minTurnDegrees = 28f,
                )
                if (coarser.size == 4) add(coarser)
            }
        }

        for (vertices in candidateVertexSets) {
            if (countCyclicProperIntersections(vertices) > 0) continue

            // All 4 interior angles should be roughly near 90°
            var angleErrorSum = 0f
            var anglesValid = true
            for (i in 0 until 4) {
                val angle = interiorAngleDegrees(vertices[(i + 3) % 4], vertices[i], vertices[(i + 1) % 4])
                val err = abs(angle - 90f)
                if (err > 32f) {
                    anglesValid = false
                    break
                }
                angleErrorSum += err
            }
            if (!anglesValid || (angleErrorSum / 4f) > 19f) continue

            // Verify edges are non-degenerate and stroke tightly hugs the 4-sided quad
            val quadClosed = listOf(vertices[0], vertices[1], vertices[2], vertices[3], vertices[0])
            val [quadMeanDist, quadMaxDist] = polygonFitDistances(resampled, quadClosed)
            if (quadMeanDist > bounds.diagonal * 0.068f || quadMaxDist > bounds.diagonal * 0.16f) {
                continue
            }

            val rectBounds = computeBounds(vertices)
            val rawW = rectBounds.width
            val rawH = rectBounds.height
            if (rawW < 10f || rawH < 10f) continue

            val aspectRatio = rawW / rawH
            val isSquare = aspectRatio in SQUARE_RATIO_MIN..SQUARE_RATIO_MAX
            val cx = (rectBounds.minX + rectBounds.maxX) * 0.5f
            val cy = (rectBounds.minY + rectBounds.maxY) * 0.5f

            val halfW = if (isSquare) (rawW + rawH) * 0.25f else rawW * 0.5f
            val halfH = if (isSquare) halfW else rawH * 0.5f

            val left = cx - halfW
            val top = cy - halfH
            val right = cx + halfW
            val bottom = cy + halfH

            val outline = listOf(
                Offset(left, top),
                Offset(right, top),
                Offset(right, bottom),
                Offset(left, bottom),
                Offset(left, top),
            )
            return ScoredShape(
                shape = RecognizedShape.Rectangle(
                    left = left,
                    top = top,
                    right = right,
                    bottom = bottom,
                    isSquare = isSquare,
                    outlinePoints = outline,
                ),
                fitError = quadMeanDist / bounds.diagonal,
            )
        }
        return null
    }

    private fun evaluateCircleOrEllipseCandidate(
        resampled: List<Offset>,
        bounds: Bounds,
    ): ScoredShape? {
        val rxRaw = bounds.width * 0.5f
        val ryRaw = bounds.height * 0.5f
        if (rxRaw < 8f || ryRaw < 8f) return null

        val aspectRatio = rxRaw / ryRaw
        if (aspectRatio !in 0.28f..3.5f) return null

        val center = Offset(
            x = (bounds.minX + bounds.maxX) * 0.5f,
            y = (bounds.minY + bounds.maxY) * 0.5f,
        )

        // Ensure stroke sweeps roughly one full revolution (~360°), rejecting spirals & figure-8s
        val totalSweepDeg = abs(computeSignedAngularSweepDegrees(resampled, center))
        if (totalSweepDeg !in 275f..475f) return null

        // Normalized elliptical radial distance: 1.0 everywhere on a true ellipse
        val normalizedDistances = FloatArray(resampled.size) { i ->
            val nx = (resampled[i].x - center.x) / rxRaw
            val ny = (resampled[i].y - center.y) / ryRaw
            hypot(nx, ny)
        }

        val meanD = normalizedDistances.average().toFloat()
        if (meanD !in 0.78f..1.20f) return null

        var sumSq = 0f
        var maxDev = 0f
        var euclideanErrSum = 0f
        for (i in resampled.indices) {
            val d = normalizedDistances[i]
            val dev = abs(d - meanD)
            if (dev > maxDev) maxDev = dev
            sumSq += dev * dev

            // Approximate Euclidean distance to ellipse perimeter
            val p = resampled[i]
            val angle = atan2(
                ((p.y - center.y) / ryRaw).toDouble(),
                ((p.x - center.x) / rxRaw).toDouble(),
            )
            val onEllipse = Offset(
                x = center.x + (cos(angle) * rxRaw).toFloat(),
                y = center.y + (sin(angle) * ryRaw).toFloat(),
            )
            euclideanErrSum += distance(p, onEllipse)
        }

        val stdD = sqrt(sumSq / resampled.size)
        val cv = stdD / meanD
        if (cv > 0.145f || maxDev > 0.32f) return null

        val isCircle = aspectRatio in CIRCLE_RATIO_MIN..CIRCLE_RATIO_MAX
        val radiusX = if (isCircle) (rxRaw + ryRaw) * 0.5f else rxRaw
        val radiusY = if (isCircle) radiusX else ryRaw

        val outline = ArrayList<Offset>(ELLIPSE_OUTPUT_SEGMENTS + 1)
        val stepRad = (2.0 * PI) / ELLIPSE_OUTPUT_SEGMENTS
        for (i in 0..ELLIPSE_OUTPUT_SEGMENTS) {
            val angle = i * stepRad
            outline.add(
                Offset(
                    x = center.x + (cos(angle) * radiusX).toFloat(),
                    y = center.y + (sin(angle) * radiusY).toFloat(),
                ),
            )
        }

        val meanEuclideanErr = euclideanErrSum / resampled.size
        return ScoredShape(
            shape = RecognizedShape.CircleOrEllipse(
                center = center,
                radiusX = radiusX,
                radiusY = radiusY,
                isCircle = isCircle,
                outlinePoints = outline,
            ),
            fitError = meanEuclideanErr / bounds.diagonal,
        )
    }

    // -------------------------------------------------------------------------
    // Geometry & Polyline Helpers
    // -------------------------------------------------------------------------

    private data class Bounds(
        val minX: Float,
        val minY: Float,
        val maxX: Float,
        val maxY: Float,
    ) {
        val width: Float get() = maxX - minX
        val height: Float get() = maxY - minY
        val diagonal: Float get() = hypot(width, height)
    }

    private fun computeBounds(points: List<Offset>): Bounds {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (p in points) {
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
        }
        return Bounds(minX, minY, maxX, maxY)
    }

    private fun deduplicatePoints(rawPoints: List<Offset>): List<Offset> {
        val result = ArrayList<Offset>(rawPoints.size)
        for (p in rawPoints) {
            if (p.x.isNaN() || p.y.isNaN() || p.x.isInfinite() || p.y.isInfinite()) continue
            val last = result.lastOrNull()
            if (last == null || distance(last, p) >= DEDUPE_MIN_DIST) {
                result.add(p)
            }
        }
        return result
    }

    private fun computePathLength(points: List<Offset>): Float {
        var sum = 0f
        for (i in 1 until points.size) {
            sum += distance(points[i - 1], points[i])
        }
        return sum
    }

    private fun resampleEvenly(points: List<Offset>, targetCount: Int): List<Offset> {
        if (points.size < 2 || targetCount < 2) return points
        val totalLen = computePathLength(points)
        if (totalLen < 1e-4f) return points

        val step = totalLen / (targetCount - 1)
        val out = ArrayList<Offset>(targetCount)
        out.add(points.first())

        var accumulated = 0f
        var prev = points.first()
        var idx = 1
        while (idx < points.size && out.size < targetCount) {
            val curr = points[idx]
            val segLen = distance(prev, curr)
            if (accumulated + segLen >= step && segLen > 1e-6f) {
                val remain = step - accumulated
                val t = (remain / segLen).coerceIn(0f, 1f)
                val interpolated = Offset(
                    x = prev.x + (curr.x - prev.x) * t,
                    y = prev.y + (curr.y - prev.y) * t,
                )
                out.add(interpolated)
                prev = interpolated
                accumulated = 0f
            } else {
                accumulated += segLen
                prev = curr
                idx++
            }
        }
        while (out.size < targetCount) {
            out.add(points.last())
        }
        return out
    }

    /**
     * Simplifies a closed stroke via recursive polyline simplification (RDP), merges closely adjacent vertices,
     * and cyclically removes nearly collinear seam points (so shapes started mid-edge still yield
     * exact corner counts).
     */
    private fun simplifyClosedPolygon(
        points: List<Offset>,
        epsilon: Float,
        mergeThreshold: Float,
        minTurnDegrees: Float,
    ): List<Offset> {
        if (points.size < 4) return points

        // Split closed curve at the point farthest from points[0] so RDP works cleanly even when first ≈ last
        val first = points.first()
        var farthestIdx = 1
        var maxDist = -1f
        for (i in 1 until points.lastIndex) {
            val d = distance(first, points[i])
            if (d > maxDist) {
                maxDist = d
                farthestIdx = i
            }
        }

        val part1 = rdpSimplify(points.subList(0, farthestIdx + 1), epsilon)
        val part2 = rdpSimplify(points.subList(farthestIdx, points.size), epsilon)
        val combined = ArrayList<Offset>(part1.size + part2.size)
        combined.addAll(part1)
        for (i in 1 until part2.size) {
            combined.add(part2[i])
        }

        // Remove closing duplicate if close to start
        val ring = combined.toMutableList()
        if (ring.size > 1 && distance(ring.first(), ring.last()) < mergeThreshold * 1.4f) {
            ring.removeAt(ring.lastIndex)
        }

        // Iteratively merge adjacent too-close vertices and prune collinear seam vertices
        var changed = true
        while (changed && ring.size >= 3) {
            changed = false

            // Merge adjacent vertices closer than mergeThreshold
            var i = 0
            while (i < ring.size && ring.size > 3) {
                val nextIdx = (i + 1) % ring.size
                if (distance(ring[i], ring[nextIdx]) < mergeThreshold) {
                    val mid = Offset(
                        x = (ring[i].x + ring[nextIdx].x) * 0.5f,
                        y = (ring[i].y + ring[nextIdx].y) * 0.5f,
                    )
                    ring[i] = mid
                    ring.removeAt(nextIdx)
                    changed = true
                    break
                }
                i++
            }
            if (changed) continue

            // Prune nearly collinear vertices (turn angle < minTurnDegrees, i.e., interior angle near 180°)
            var worstIdx = -1
            var smallestTurn = minTurnDegrees
            for (idx in ring.indices) {
                val prev = ring[(idx - 1 + ring.size) % ring.size]
                val curr = ring[idx]
                val next = ring[(idx + 1) % ring.size]
                val turnDeg = 180f - interiorAngleDegrees(prev, curr, next)
                if (turnDeg < smallestTurn) {
                    smallestTurn = turnDeg
                    worstIdx = idx
                }
            }
            if (worstIdx >= 0 && ring.size > 3) {
                ring.removeAt(worstIdx)
                changed = true
            }
        }
        return ring
    }

    private fun rdpSimplify(points: List<Offset>, epsilon: Float): List<Offset> {
        if (points.size <= 2) return points

        val first = points.first()
        val last = points.last()
        var maxDist = -1f
        var index = 0
        for (i in 1 until points.lastIndex) {
            val d = pointToSegmentDistance(points[i], first, last)
            if (d > maxDist) {
                maxDist = d
                index = i
            }
        }

        return if (maxDist > epsilon && index > 0 && index < points.lastIndex) {
            val left = rdpSimplify(points.subList(0, index + 1), epsilon)
            val right = rdpSimplify(points.subList(index, points.size), epsilon)
            buildList(left.size + right.size - 1) {
                addAll(left.subList(0, left.lastIndex))
                addAll(right)
            }
        } else {
            listOf(first, last)
        }
    }

    private fun polygonFitDistances(
        samplePoints: List<Offset>,
        closedPolygon: List<Offset>,
    ): Pair<Float, Float> {
        if (samplePoints.isEmpty() || closedPolygon.size < 2) return Float.MAX_VALUE to Float.MAX_VALUE
        var sum = 0f
        var maxD = 0f
        for (p in samplePoints) {
            var best = Float.MAX_VALUE
            for (i in 0 until closedPolygon.lastIndex) {
                val d = pointToSegmentDistance(p, closedPolygon[i], closedPolygon[i + 1])
                if (d < best) best = d
            }
            sum += best
            if (best > maxD) maxD = best
        }
        return (sum / samplePoints.size) to maxD
    }

    private fun countCyclicProperIntersections(vertices: List<Offset>): Int {
        val n = vertices.size
        if (n < 4) return 0
        var count = 0
        for (i in 0 until n) {
            val a1 = vertices[i]
            val a2 = vertices[(i + 1) % n]
            for (j in i + 2 until n) {
                if (i == 0 && j == n - 1) continue // adjacent closing pair
                val b1 = vertices[j]
                val b2 = vertices[(j + 1) % n]
                if (segmentsProperlyIntersect(a1, a2, b1, b2)) {
                    count++
                }
            }
        }
        return count
    }

    private fun segmentsProperlyIntersect(
        a1: Offset,
        a2: Offset,
        b1: Offset,
        b2: Offset,
    ): Boolean {
        val o1 = cross(a1, a2, b1)
        val o2 = cross(a1, a2, b2)
        val o3 = cross(b1, b2, a1)
        val o4 = cross(b1, b2, a2)
        val eps = 1e-3f
        return ((o1 > eps && o2 < -eps) || (o1 < -eps && o2 > eps)) &&
            ((o3 > eps && o4 < -eps) || (o3 < -eps && o4 > eps))
    }

    private fun cross(o: Offset, a: Offset, b: Offset): Float =
        (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

    private fun interiorAngleDegrees(prev: Offset, curr: Offset, next: Offset): Float {
        val v1x = prev.x - curr.x
        val v1y = prev.y - curr.y
        val v2x = next.x - curr.x
        val v2y = next.y - curr.y
        val len1 = hypot(v1x, v1y)
        val len2 = hypot(v2x, v2y)
        if (len1 < 1e-4f || len2 < 1e-4f) return 180f
        val cosAngle = ((v1x * v2x + v1y * v2y) / (len1 * len2)).coerceIn(-1f, 1f)
        return Math.toDegrees(acos(cosAngle.toDouble())).toFloat()
    }

    private fun computeSignedAngularSweepDegrees(points: List<Offset>, center: Offset): Float {
        if (points.size < 3) return 0f
        var sweepRad = 0f
        var prevAngle = atan2(points[0].y - center.y, points[0].x - center.x)
        for (i in 1 until points.size) {
            val angle = atan2(points[i].y - center.y, points[i].x - center.x)
            sweepRad += normalizeAngleRad(angle - prevAngle)
            prevAngle = angle
        }
        return Math.toDegrees(sweepRad.toDouble()).toFloat()
    }

    private fun findCyclicLocalExtrema(
        values: FloatArray,
        isMax: Boolean,
        minSeparation: Int,
    ): List<Int> {
        val n = values.size
        val window = max(2, minSeparation / 2)
        val candidates = mutableListOf<Int>()
        for (i in 0 until n) {
            val v = values[i]
            var isExtremum = true
            for (offset in -window..window) {
                if (offset == 0) continue
                val other = values[(i + offset + n) % n]
                if (isMax) {
                    if (other > v || (other == v && offset < 0)) {
                        isExtremum = false
                        break
                    }
                } else {
                    if (other < v || (other == v && offset < 0)) {
                        isExtremum = false
                        break
                    }
                }
            }
            if (isExtremum) candidates.add(i)
        }

        // Greedily merge extrema closer than minSeparation, keeping the stronger extremum
        val sortedByStrength = if (isMax) {
            candidates.sortedByDescending { values[it] }
        } else {
            candidates.sortedBy { values[it] }
        }
        val kept = mutableListOf<Int>()
        for (idx in sortedByStrength) {
            val tooClose = kept.any { existing ->
                val diff = abs(idx - existing)
                min(diff, n - diff) < minSeparation
            }
            if (!tooClose) kept.add(idx)
        }
        return kept.sorted()
    }

    private fun normalizeAngleRad(angleRad: Float): Float {
        var a = angleRad
        val twoPi = (2.0 * PI).toFloat()
        val pi = PI.toFloat()
        while (a > pi) a -= twoPi
        while (a < -pi) a += twoPi
        return a
    }

    private fun averagePoint(points: List<Offset>): Offset {
        var sx = 0f
        var sy = 0f
        for (p in points) {
            sx += p.x
            sy += p.y
        }
        return Offset(sx / points.size, sy / points.size)
    }

    private fun distance(a: Offset, b: Offset): Float = hypot(b.x - a.x, b.y - a.y)

    private fun pointToSegmentDistance(p: Offset, a: Offset, b: Offset): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-6f) return distance(p, a)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        val projX = a.x + t * dx
        val projY = a.y + t * dy
        return hypot(p.x - projX, p.y - projY)
    }
}
