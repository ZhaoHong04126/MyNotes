package com.example.mynotes.engine.ink

import com.example.mynotes.data.local.TextBlockJsonCodec
import com.example.mynotes.domain.model.ColoredTextSpan
import com.example.mynotes.domain.model.TextBlock
import com.example.mynotes.engine.ocr.LatexDrawableRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StrokeColorAnalyzerTest {

    @Test
    fun dominantColorFollowsWeightedInkLengthAndDetectsMultiColor() {
        val blue = InkColorPalette.BLUE_ARGB
        val black = InkColorPalette.BLACK_ARGB

        val analysis = StrokeColorAnalyzer.analyzeWeightedSamples(
            listOf(
                WeightedColorSample(colorArgb = black, weight = 12f),
                WeightedColorSample(colorArgb = blue, weight = 180f),
                WeightedColorSample(colorArgb = black, weight = 90f),
                WeightedColorSample(colorArgb = blue, weight = 140f),
            ),
        )

        assertEquals(blue, analysis.dominantColorArgb)
        assertTrue(analysis.isMultiColor)
        assertEquals(listOf(blue, black), analysis.detectedColors)
    }

    @Test
    fun singleColorSelectionReportsNotMultiColorAndNormalizesAlpha() {
        val pencilBlue = 0xB81565C0.toInt()
        val analysis = StrokeColorAnalyzer.analyzeWeightedSamples(
            listOf(
                WeightedColorSample(colorArgb = pencilBlue, weight = 100f),
                WeightedColorSample(colorArgb = InkColorPalette.BLUE_ARGB, weight = 50f),
            ),
        )

        assertEquals(InkColorPalette.BLUE_ARGB, analysis.dominantColorArgb)
        assertFalse(analysis.isMultiColor)
        assertEquals(listOf(InkColorPalette.BLUE_ARGB), analysis.detectedColors)
    }

    @Test
    fun ignoresNearWhiteStrokesWhenDarkerInkExistsAndFallsBackToBlackOtherwise() {
        val nearWhite = 0xFFFAFAFA.toInt()
        val red = InkColorPalette.RED_ARGB

        val mixed = StrokeColorAnalyzer.analyzeWeightedSamples(
            listOf(
                WeightedColorSample(colorArgb = nearWhite, weight = 500f),
                WeightedColorSample(colorArgb = red, weight = 60f),
            ),
        )
        assertEquals(red, mixed.dominantColorArgb)
        assertEquals(listOf(red), mixed.detectedColors)

        val onlyWhite = StrokeColorAnalyzer.analyzeWeightedSamples(
            listOf(WeightedColorSample(colorArgb = nearWhite, weight = 200f)),
        )
        assertEquals(InkColorPalette.BLACK_ARGB, onlyWhite.dominantColorArgb)
    }

    @Test
    fun latexColorMacroNormalizationSupportsHexHtmlAndRgbSyntax() {
        assertEquals(
            """\textcolor{#1565C0}{\int_a^b} + \textcolor{#C62828}{dx}""",
            LatexDrawableRenderer.normalizeColorMacros(
                """\textcolor{#1565c0}{\int_a^b} + \textcolor[HTML]{c62828}{dx}""",
            ),
        )
        assertEquals(
            """\textcolor{#1565C0}{f(x,y)}""",
            LatexDrawableRenderer.normalizeColorMacros(
                """\textcolor[RGB]{21, 101, 192}{f(x,y)}""",
            ),
        )
    }

    @Test
    fun segmentStrokesForTextAndAssemblePreservesExactPerWordColors() {
        val black = InkColorPalette.BLACK_ARGB
        val blue = InkColorPalette.BLUE_ARGB

        // Simulates "My" (black), "name" (blue), "is" (black), "Henry" (blue)
        val strokes = listOf(
            PositionedColorStroke(0, black, WorldBounds(50f, 100f, 95f, 180f)),   // M
            PositionedColorStroke(1, black, WorldBounds(100f, 130f, 130f, 200f)), // y
            PositionedColorStroke(2, blue, WorldBounds(185f, 135f, 220f, 175f)),  // n
            PositionedColorStroke(3, blue, WorldBounds(225f, 135f, 305f, 175f)),  // ame
            PositionedColorStroke(4, black, WorldBounds(355f, 130f, 365f, 175f)), // i
            PositionedColorStroke(5, black, WorldBounds(372f, 135f, 402f, 175f)), // s
            PositionedColorStroke(6, blue, WorldBounds(465f, 100f, 515f, 180f)),  // H
            PositionedColorStroke(7, blue, WorldBounds(520f, 130f, 625f, 205f)),  // enry
        )

        val clusters = StrokeColorAnalyzer.segmentStrokesForText(strokes)
        assertEquals(4, clusters.size)
        assertEquals(listOf(black, blue, black, blue), clusters.map { it.colorArgb })
        assertEquals(listOf(0, 1), clusters[0].strokeIndices)
        assertEquals(listOf(2, 3), clusters[1].strokeIndices)
        assertEquals(listOf(4, 5), clusters[2].strokeIndices)
        assertEquals(listOf(6, 7), clusters[3].strokeIndices)

        val assembly = StrokeColorAnalyzer.assembleColoredText(
            fragments = listOf(
                clusters[0] to "My",
                clusters[1] to "name",
                clusters[2] to "is",
                clusters[3] to "Henry",
            ),
            referenceLineHeight = 60f,
        )

        assertEquals("My name is Henry", assembly.text)
        assertEquals(
            listOf(
                ColoredTextSpan(0, 2, black),
                ColoredTextSpan(3, 7, blue),
                ColoredTextSpan(8, 10, black),
                ColoredTextSpan(11, 16, blue),
            ),
            assembly.spans,
        )

        // Editing a typo preserves every word's original color
        val remapped = StrokeColorAnalyzer.remapSpansOnEdit(
            oldText = "My name is Herry",
            oldSpans = assembly.spans,
            newText = "My name is Henry",
            fallbackColorArgb = blue,
        )
        assertEquals(assembly.spans, remapped)
    }

    @Test
    fun segmentStrokesForMathSeparatesHorizontalColorRunsAndProtectsStackedFractions() {
        val blue = InkColorPalette.BLUE_ARGB
        val black = InkColorPalette.BLACK_ARGB

        // Horizontally separable: Blue \int_a^b | Black \int_c^d f(x,y) dy | Blue dx
        val integral = listOf(
            PositionedColorStroke(0, blue, WorldBounds(50f, 100f, 110f, 220f)),
            PositionedColorStroke(1, black, WorldBounds(130f, 100f, 470f, 220f)),
            PositionedColorStroke(2, blue, WorldBounds(495f, 120f, 580f, 200f)),
        )
        val integralSeg = StrokeColorAnalyzer.segmentStrokesForMath(integral)
        assertTrue(integralSeg.isHorizontallySeparable)
        assertEquals(3, integralSeg.clusters.size)
        assertEquals(listOf(blue, black, blue), integralSeg.clusters.map { it.colorArgb })

        // Vertically stacked fraction: Blue numerator directly over Black denominator
        val fraction = listOf(
            PositionedColorStroke(0, blue, WorldBounds(120f, 100f, 260f, 150f)),
            PositionedColorStroke(1, black, WorldBounds(100f, 165f, 280f, 230f)),
        )
        val fractionSeg = StrokeColorAnalyzer.segmentStrokesForMath(fraction)
        assertFalse(fractionSeg.isHorizontallySeparable)
    }

    @Test
    fun textBlockJsonCodecRoundTripsPerWordColorSpans() {
        val black = InkColorPalette.BLACK_ARGB
        val blue = InkColorPalette.BLUE_ARGB
        val blocks = listOf(
            TextBlock(
                id = "tb-multi",
                pageId = "page-1",
                text = "My name is Henry",
                x = 50f,
                y = 100f,
                width = 580f,
                height = 100f,
                fontSize = 46f,
                color = blue,
                colorSpans = listOf(
                    ColoredTextSpan(0, 2, black),
                    ColoredTextSpan(3, 7, blue),
                    ColoredTextSpan(8, 10, black),
                    ColoredTextSpan(11, 16, blue),
                ),
            ),
        )
        val encoded = TextBlockJsonCodec.encode(blocks)
        val decoded = TextBlockJsonCodec.decode(encoded, fallbackPageId = "page-1")
        assertEquals(blocks, decoded)
    }
}
