package com.example.mynotes.engine.ai

import com.example.mynotes.engine.ink.WorldBounds
import com.example.mynotes.engine.ocr.SegmentStrokeGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiTutorLineGrouperTest {

    @Test
    fun emptyInput_returnsEmptyList() {
        assertTrue(AiTutorLineGrouper.groupLineGeometries(emptyList()).isEmpty())
    }

    @Test
    fun multiLineProof_ordersTopToBottomAndPreservesOriginalPageIndices() {
        // Deliberately supply strokes out of order with non-contiguous page indices
        val items = listOf(
            SegmentStrokeGeometry(strokeIndex = 31, bounds = WorldBounds(100f, 340f, 150f, 380f)),
            SegmentStrokeGeometry(strokeIndex = 30, bounds = WorldBounds(160f, 342f, 220f, 378f)),
            SegmentStrokeGeometry(strokeIndex = 5, bounds = WorldBounds(100f, 100f, 140f, 138f)),
            SegmentStrokeGeometry(strokeIndex = 7, bounds = WorldBounds(150f, 102f, 210f, 140f)),
            SegmentStrokeGeometry(strokeIndex = 19, bounds = WorldBounds(100f, 220f, 180f, 260f)),
            SegmentStrokeGeometry(strokeIndex = 12, bounds = WorldBounds(190f, 222f, 250f, 258f)),
        )

        val lines = AiTutorLineGrouper.groupLineGeometries(items)

        assertEquals(3, lines.size)
        assertEquals(listOf(1, 2, 3), lines.map { it.lineId })
        assertEquals(listOf(5, 7), lines[0].pageStrokeIndices)
        assertEquals(listOf(12, 19), lines[1].pageStrokeIndices)
        assertEquals(listOf(30, 31), lines[2].pageStrokeIndices)
        assertTrue(lines[0].worldBounds.bottom < lines[1].worldBounds.top)
        assertTrue(lines[1].worldBounds.bottom < lines[2].worldBounds.top)
    }

    @Test
    fun fractionExpression_staysGroupedOnSingleLine() {
        val items = listOf(
            // Adjacent equals/lhs on line 1
            SegmentStrokeGeometry(strokeIndex = 1, bounds = WorldBounds(60f, 128f, 92f, 134f)),
            SegmentStrokeGeometry(strokeIndex = 2, bounds = WorldBounds(60f, 142f, 92f, 148f)),
            // Fraction numerator
            SegmentStrokeGeometry(strokeIndex = 3, bounds = WorldBounds(118f, 92f, 162f, 122f)),
            // Horizontal fraction bar
            SegmentStrokeGeometry(strokeIndex = 4, bounds = WorldBounds(106f, 132f, 178f, 136f)),
            // Fraction denominator (separated below bar)
            SegmentStrokeGeometry(strokeIndex = 5, bounds = WorldBounds(120f, 152f, 160f, 184f)),
            // Second distinct proof line well below
            SegmentStrokeGeometry(strokeIndex = 10, bounds = WorldBounds(60f, 260f, 110f, 294f)),
            SegmentStrokeGeometry(strokeIndex = 11, bounds = WorldBounds(120f, 262f, 180f, 292f)),
        )

        val lines = AiTutorLineGrouper.groupLineGeometries(items)

        assertEquals(2, lines.size)
        assertEquals(listOf(1, 2, 3, 4, 5), lines[0].pageStrokeIndices)
        assertEquals(listOf(10, 11), lines[1].pageStrokeIndices)
    }

    @Test
    fun summationWithUpperAndLowerLimits_staysOnSingleLine() {
        val items = listOf(
            // Upper limit (∞)
            SegmentStrokeGeometry(strokeIndex = 1, bounds = WorldBounds(112f, 80f, 148f, 98f)),
            // Tall Σ operator
            SegmentStrokeGeometry(strokeIndex = 2, bounds = WorldBounds(100f, 108f, 156f, 188f)),
            // Lower limit (n=1)
            SegmentStrokeGeometry(strokeIndex = 3, bounds = WorldBounds(108f, 198f, 152f, 218f)),
            // Summand a_n
            SegmentStrokeGeometry(strokeIndex = 4, bounds = WorldBounds(170f, 132f, 200f, 164f)),
            SegmentStrokeGeometry(strokeIndex = 5, bounds = WorldBounds(204f, 148f, 224f, 170f)),
            // Separate line below
            SegmentStrokeGeometry(strokeIndex = 9, bounds = WorldBounds(100f, 300f, 140f, 334f)),
            SegmentStrokeGeometry(strokeIndex = 10, bounds = WorldBounds(150f, 302f, 200f, 332f)),
        )

        val lines = AiTutorLineGrouper.groupLineGeometries(items)

        assertEquals(2, lines.size)
        assertEquals(listOf(1, 2, 3, 4, 5), lines[0].pageStrokeIndices)
        assertEquals(listOf(9, 10), lines[1].pageStrokeIndices)
    }

    @Test
    fun matrixWithTallBrackets_staysOnSingleLine() {
        val items = listOf(
            // Left tall bracket [
            SegmentStrokeGeometry(strokeIndex = 1, bounds = WorldBounds(80f, 100f, 92f, 230f)),
            // Row 1 entries
            SegmentStrokeGeometry(strokeIndex = 2, bounds = WorldBounds(108f, 112f, 130f, 144f)),
            SegmentStrokeGeometry(strokeIndex = 3, bounds = WorldBounds(150f, 112f, 174f, 144f)),
            // Row 2 entries
            SegmentStrokeGeometry(strokeIndex = 4, bounds = WorldBounds(108f, 184f, 132f, 216f)),
            SegmentStrokeGeometry(strokeIndex = 5, bounds = WorldBounds(150f, 184f, 174f, 216f)),
            // Right tall bracket ]
            SegmentStrokeGeometry(strokeIndex = 6, bounds = WorldBounds(188f, 100f, 200f, 230f)),
            // Separate next line below
            SegmentStrokeGeometry(strokeIndex = 20, bounds = WorldBounds(80f, 320f, 120f, 354f)),
            SegmentStrokeGeometry(strokeIndex = 21, bounds = WorldBounds(130f, 320f, 180f, 354f)),
        )

        val lines = AiTutorLineGrouper.groupLineGeometries(items)

        assertEquals(2, lines.size)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), lines[0].pageStrokeIndices)
        assertEquals(listOf(20, 21), lines[1].pageStrokeIndices)
    }
}
