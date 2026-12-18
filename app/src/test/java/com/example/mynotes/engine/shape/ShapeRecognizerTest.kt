package com.example.mynotes.engine.shape

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class ShapeRecognizerTest {

    @Test
    fun recognizesStraightLineAndSnapsHorizontalWithin5Degrees() {
        // 3° tilted line -> should snap to exact horizontal (start.y == end.y)
        val start = Offset(100f, 300f)
        val end = Offset(500f, 300f + 400f * kotlin.math.tan(Math.toRadians(3.0)).toFloat())
        val stroke = samplePolyline(listOf(start, end), pointsPerSegment = 24, jitterAmp = 3.5f)

        val result = ShapeRecognizer.recognize(stroke)
        assertTrue("Expected StraightLine, got $result", result is RecognizedShape.StraightLine)
        val line = result as RecognizedShape.StraightLine
        assertTrue(line.isAxisSnapped)
        assertEquals(start.y, line.end.y, 0.01f)
        assertEquals(end.x, line.end.x, 1f)
    }

    @Test
    fun recognizesStraightLineAndSnapsVerticalWithin5Degrees() {
        val start = Offset(250f, 120f)
        val end = Offset(250f + 350f * kotlin.math.tan(Math.toRadians(2.5)).toFloat(), 470f)
        val stroke = samplePolyline(listOf(start, end), pointsPerSegment = 24, jitterAmp = 3f)

        val result = ShapeRecognizer.recognize(stroke)
        assertTrue("Expected StraightLine, got $result", result is RecognizedShape.StraightLine)
        val line = result as RecognizedShape.StraightLine
        assertTrue(line.isAxisSnapped)
        assertEquals(start.x, line.end.x, 0.01f)
    }

    @Test
    fun recognizesDiagonalStraightLineWithoutAxisSnap() {
        val start = Offset(100f, 100f)
        val end = Offset(420f, 360f)
        val stroke = samplePolyline(listOf(start, end), pointsPerSegment = 24, jitterAmp = 3f)

        val result = ShapeRecognizer.recognize(stroke)
        assertTrue("Expected StraightLine, got $result", result is RecognizedShape.StraightLine)
        val line = result as RecognizedShape.StraightLine
        assertFalse(line.isAxisSnapped)
        assertEquals(end.x, line.end.x, 1f)
        assertEquals(end.y, line.end.y, 1f)
    }

    @Test
    fun recognizesHandDrawnTriangleIncludingMidEdgeStart() {
        val a = Offset(300f, 160f)
        val b = Offset(190f, 360f)
        val c = Offset(420f, 355f)
        // Start mid-way along the bottom edge (b -> c) to verify collinear seam pruning
        val midBottom = Offset((b.x + c.x) * 0.5f, (b.y + c.y) * 0.5f)
        val stroke = samplePolyline(
            listOf(midBottom, c, a, b, Offset(midBottom.x - 6f, midBottom.y + 4f)),
            pointsPerSegment = 20,
            jitterAmp = 2.8f,
        )

        val result = ShapeRecognizer.recognize(stroke)
        assertTrue("Expected Triangle, got $result", result is RecognizedShape.Triangle)
        val tri = result as RecognizedShape.Triangle
        assertEquals(3, tri.vertices.size)
        assertEquals(4, tri.outlinePoints.size)
        assertEquals(tri.outlinePoints.first(), tri.outlinePoints.last())
    }

    @Test
    fun recognizesOneStrokePentagramStar() {
        // Classic 1-stroke self-intersecting 5-pointed star (like the tablet screenshot)
        val cx = 560f
        val cy = 260f
        val r = 90f
        val tips = List(5) { k ->
            val angle = -PI / 2.0 + k * (2.0 * PI / 5.0)
            // Add slight realistic hand-drawn imperfection to each tip
            val rJitter = r * (1f + if (k % 2 == 0) 0.05f else -0.04f)
            Offset(
                x = cx + (cos(angle) * rJitter).toFloat(),
                y = cy + (sin(angle) * rJitter).toFloat(),
            )
        }
        // Pentagram traversal order: 0 -> 2 -> 4 -> 1 -> 3 -> 0 (slightly imperfect close)
        val pentagramPath = listOf(
            tips[0],
            tips[2],
            tips[4],
            tips[1],
            tips[3],
            Offset(tips[0].x + 5f, tips[0].y + 8f),
        )
        val stroke = samplePolyline(pentagramPath, pointsPerSegment = 18, jitterAmp = 2.2f)

        val result = ShapeRecognizer.recognize(stroke)
        assertTrue("Expected Star from 1-stroke pentagram, got $result", result is RecognizedShape.Star)
        val star = result as RecognizedShape.Star
        assertTrue(star.isPentagramInput)
        assertEquals(11, star.outlinePoints.size) // 10 alternating vertices + closing point
        assertEquals(star.outlinePoints.first(), star.outlinePoints.last())
        assertEquals(cx, star.center.x, 12f)
        assertEquals(cy, star.center.y, 12f)
    }

    @Test
    fun recognizesTenVertexOutlineStar() {
        val cx = 500f
        val cy = 500f
        val outerR = 110f
        val innerR = 44f
        val outlineVerts = mutableListOf<Offset>()
        for (i in 0 until 10) {
            val angle = -PI / 2.0 + i * (PI / 5.0)
            val rad = if (i % 2 == 0) outerR else innerR
            outlineVerts.add(
                Offset(
                    x = cx + (cos(angle) * rad).toFloat(),
                    y = cy + (sin(angle) * rad).toFloat(),
                ),
            )
        }
        outlineVerts.add(Offset(outlineVerts.first().x + 4f, outlineVerts.first().y + 3f))
        val stroke = samplePolyline(outlineVerts, pointsPerSegment = 10, jitterAmp = 1.8f)

        val result = ShapeRecognizer.recognize(stroke)
        assertTrue("Expected Star from 10-vertex outline, got $result", result is RecognizedShape.Star)
        val star = result as RecognizedShape.Star
        assertFalse(star.isPentagramInput)
        assertEquals(11, star.outlinePoints.size)
        assertTrue(star.innerRadius < star.outerRadius * 0.5f)
    }

    @Test
    fun recognizesHandDrawnRectangleAndSnapsSquare() {
        // Wide rectangle (ratio 2.0) -> Rectangle (isSquare = false)
        val rectPts = samplePolyline(
            listOf(
                Offset(120f, 120f),
                Offset(440f, 126f),
                Offset(435f, 285f),
                Offset(124f, 280f),
                Offset(122f, 128f),
            ),
            pointsPerSegment = 20,
            jitterAmp = 2.5f,
        )
        val rectResult = ShapeRecognizer.recognize(rectPts)
        assertTrue("Expected Rectangle, got $rectResult", rectResult is RecognizedShape.Rectangle)
        val rect = rectResult as RecognizedShape.Rectangle
        assertFalse(rect.isSquare)
        assertEquals(5, rect.outlinePoints.size)

        // Near-square (ratio ~1.06 within 0.85..1.15) -> Rectangle (isSquare = true)
        val sqPts = samplePolyline(
            listOf(
                Offset(200f, 200f),
                Offset(390f, 203f),
                Offset(388f, 380f),
                Offset(204f, 378f),
                Offset(202f, 206f),
            ),
            pointsPerSegment = 20,
            jitterAmp = 2.2f,
        )
        val sqResult = ShapeRecognizer.recognize(sqPts)
        assertTrue("Expected Square Rectangle, got $sqResult", sqResult is RecognizedShape.Rectangle)
        val sq = sqResult as RecognizedShape.Rectangle
        assertTrue(sq.isSquare)
        assertEquals(sq.right - sq.left, sq.bottom - sq.top, 0.05f)
    }

    @Test
    fun recognizesHandDrawnCircleAndEllipse() {
        // Slightly imperfect circle (ratio ~1.08 within 0.82..1.22) -> isCircle = true
        val circleStroke = sampleEllipse(
            cx = 400f,
            cy = 500f,
            rx = 88f,
            ry = 82f,
            steps = 64,
            jitterAmp = 3.2f,
        )
        val circleResult = ShapeRecognizer.recognize(circleStroke)
        assertTrue("Expected CircleOrEllipse, got $circleResult", circleResult is RecognizedShape.CircleOrEllipse)
        val circle = circleResult as RecognizedShape.CircleOrEllipse
        assertTrue(circle.isCircle)
        assertEquals(circle.radiusX, circle.radiusY, 0.01f)
        assertTrue(circle.outlinePoints.size >= 60)

        // Wide ellipse (ratio 1.8) -> isCircle = false
        val ellipseStroke = sampleEllipse(
            cx = 450f,
            cy = 600f,
            rx = 140f,
            ry = 76f,
            steps = 64,
            jitterAmp = 2.5f,
        )
        val ellipseResult = ShapeRecognizer.recognize(ellipseStroke)
        assertTrue("Expected CircleOrEllipse, got $ellipseResult", ellipseResult is RecognizedShape.CircleOrEllipse)
        val ellipse = ellipseResult as RecognizedShape.CircleOrEllipse
        assertFalse(ellipse.isCircle)
        assertTrue(ellipse.radiusX > ellipse.radiusY * 1.5f)
    }

    @Test
    fun rejectsNormalFreehandSquiggleAndTinyDots() {
        // S-shaped cursive handwriting stroke should NOT snap to any shape
        val sCurve = List(48) { i ->
            val t = i / 47f
            Offset(
                x = 200f + sin(t * 2f * PI.toFloat()) * 45f,
                y = 200f + t * 180f,
            )
        }
        assertNull("Cursive S-curve should remain freehand", ShapeRecognizer.recognize(sCurve))

        // Tiny accidental dot
        val tinyDot = listOf(Offset(100f, 100f), Offset(102f, 101f), Offset(103f, 102f), Offset(101f, 103f))
        assertNull("Tiny dot should remain freehand", ShapeRecognizer.recognize(tinyDot))
    }

    @Test
    fun shapeStrokeBuilderResamplesCleanClampedOutlines() {
        val triStroke = samplePolyline(
            listOf(Offset(100f, 100f), Offset(300f, 100f), Offset(200f, 280f), Offset(100f, 100f)),
            pointsPerSegment = 16,
            jitterAmp = 1.5f,
        )
        val shape = ShapeRecognizer.recognize(triStroke)
        assertNotNull(shape)
        val resampled = ShapeStrokeBuilder.resampleOutlineForStroke(shape!!)
        assertTrue(resampled.size >= 20)
        assertTrue(resampled.all { it.x in 0f..1000f && it.y in 0f..1414f })
        assertTrue(abs(hypot(resampled.first().x - resampled.last().x, resampled.first().y - resampled.last().y)) < 2f)
    }

    private fun samplePolyline(
        corners: List<Offset>,
        pointsPerSegment: Int,
        jitterAmp: Float,
    ): List<Offset> {
        val out = mutableListOf<Offset>()
        var globalIdx = 0
        for (i in 0 until corners.lastIndex) {
            val a = corners[i]
            val b = corners[i + 1]
            val startS = if (i == 0) 0 else 1
            for (s in startS..pointsPerSegment) {
                val t = s.toFloat() / pointsPerSegment
                val isEndpoint = (i == 0 && s == 0) || (i == corners.lastIndex - 1 && s == pointsPerSegment)
                val jitterX = if (isEndpoint) 0f else sin(globalIdx * 1.7f) * jitterAmp
                val jitterY = if (isEndpoint) 0f else cos(globalIdx * 2.3f) * jitterAmp
                out.add(
                    Offset(
                        x = a.x + (b.x - a.x) * t + jitterX,
                        y = a.y + (b.y - a.y) * t + jitterY,
                    ),
                )
                globalIdx++
            }
        }
        return out
    }

    private fun sampleEllipse(
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        steps: Int,
        jitterAmp: Float,
    ): List<Offset> {
        val out = mutableListOf<Offset>()
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val angle = t * 2.0 * PI
            val jitter = sin(i * 1.3f) * jitterAmp
            out.add(
                Offset(
                    x = cx + (cos(angle) * (rx + jitter)).toFloat(),
                    y = cy + (sin(angle) * (ry + jitter)).toFloat(),
                ),
            )
        }
        return out
    }
}
