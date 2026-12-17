package com.example.mynotes.engine.ocr

import com.example.mynotes.data.local.TextBlockJsonCodec
import com.example.mynotes.domain.model.ColoredTextSpan
import com.example.mynotes.domain.model.InlineContentSegment
import com.example.mynotes.domain.model.InlineMathContentParser
import com.example.mynotes.domain.model.RichTextMathBlock
import com.example.mynotes.engine.ink.WorldBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MixedContentAndInlineMathTest {

    private val blueInkArgb = 0xFF1565C0.toInt()
    private val blackInkArgb = 0xFF1C1F26.toInt()

    // --- InlineMathContentParser & RichTextMathBlock ---

    @Test
    fun parser_pureTextWithoutDollars_returnsSingleTextSegment() {
        val text = "這是一段純繁體中文筆記 Hello 123"
        assertFalse(InlineMathContentParser.containsInlineMath(text))
        val segments = InlineMathContentParser.parse(text)
        assertEquals(1, segments.size)
        assertEquals(InlineContentSegment.Text(text, 0, text.length), segments[0])
    }

    @Test
    fun parser_mixedCjkAndInlineIntegral_splitsCleanly() {
        val content = """積分 $\int f(x)\,dx$"""
        assertTrue(InlineMathContentParser.containsInlineMath(content))
        val segments = InlineMathContentParser.parse(content)
        assertEquals(2, segments.size)
        assertEquals(InlineContentSegment.Text("積分 ", 0, 3), segments[0])
        assertEquals(InlineContentSegment.Math("""\int f(x)\,dx""", 3, content.length), segments[1])
    }

    @Test
    fun parser_multipleInlineFormulasAndEscapedDollar_preservesExactOffsets() {
        val content = "價格 \\\$50，若 \$a > 0\$ 且 \$b < 0\$ 則 \$ab < 0\$"
        assertTrue(InlineMathContentParser.containsInlineMath(content))
        val segments = InlineMathContentParser.parse(content)
        assertEquals(6, segments.size)
        assertEquals("價格 $50，若 ", (segments[0] as InlineContentSegment.Text).text)
        assertEquals("a > 0", (segments[1] as InlineContentSegment.Math).latex)
        assertEquals(" 且 ", (segments[2] as InlineContentSegment.Text).text)
        assertEquals("b < 0", (segments[3] as InlineContentSegment.Math).latex)
        assertEquals(" 則 ", (segments[4] as InlineContentSegment.Text).text)
        assertEquals("ab < 0", (segments[5] as InlineContentSegment.Math).latex)
    }

    @Test
    fun parser_unclosedDollar_fallsBackToPlainText() {
        val content = "成本約 $100 元"
        assertFalse(InlineMathContentParser.containsInlineMath(content))
        val segments = InlineMathContentParser.parse(content)
        assertEquals(1, segments.size)
        assertEquals(content, (segments[0] as InlineContentSegment.Text).text)
    }

    @Test
    fun parser_multiLineMixedContent_preservesOriginalIndicesForColorSpans() {
        val content = "第一行 \$x^2\$\n第二行 \$\\int f(x) dx\$".replace("\\$", "$")
        val lines = InlineMathContentParser.parseLines(content)
        assertEquals(2, lines.size)
        assertEquals(2, lines[0].size)
        assertEquals(2, lines[1].size)
        val line2Math = lines[1][1] as InlineContentSegment.Math
        assertEquals("""\int f(x) dx""", line2Math.latex)
        assertEquals(content.indexOf("""$\int"""), line2Math.startIndex)
        assertEquals(content.length, line2Math.endIndex)

        val span = ColoredTextSpan(line2Math.startIndex, line2Math.endIndex, blueInkArgb)
        assertEquals(
            blueInkArgb,
            InlineMathContentParser.resolveSegmentColorArgb(line2Math, blackInkArgb, listOf(span)),
        )
    }

    @Test
    fun richTextMathBlock_roundTripsThroughTextBlockJsonCodec() {
        val original = RichTextMathBlock(
            id = "rich-1",
            pageId = "page-1",
            content = """積分 $\int f(x)\,dx$""",
            x = 120f,
            y = 340f,
            width = 360f,
            height = 72f,
            fontSize = 44f,
            colorArgb = blueInkArgb,
        )
        val encoded = TextBlockJsonCodec.encode(listOf(original.toTextBlock()))
        val decoded = TextBlockJsonCodec.decode(encoded, fallbackPageId = "page-1")
        assertEquals(1, decoded.size)
        val restored = RichTextMathBlock.fromTextBlock(decoded.first())
        assertEquals(original, restored)
        assertTrue(restored.hasInlineMath)
    }

    // --- MixedContentSegmenter ---

    @Test
    fun segmenter_integralSentenceInBlueInk_splitsCjkTextAndMathFormula() {
        val strokes = mutableListOf<SegmentStrokeGeometry>()
        var idx = 0

        // "積": 12 overlapping strokes inside [100..155, 200..255]
        repeat(12) { s ->
            val dx = (s % 4) * 10f
            val dy = (s / 4) * 14f
            strokes.add(
                SegmentStrokeGeometry(
                    strokeIndex = idx++,
                    bounds = WorldBounds(100f + dx, 200f + dy, 125f + dx, 224f + dy),
                    colorArgb = blueInkArgb,
                ),
            )
        }

        // "分": 4 overlapping strokes inside [162..212, 202..255] (small gap 7f after "積")
        repeat(4) { s ->
            strokes.add(
                SegmentStrokeGeometry(
                    strokeIndex = idx++,
                    bounds = WorldBounds(162f + s * 8f, 202f + s * 6f, 188f + s * 8f, 236f + s * 6f),
                    colorArgb = blueInkArgb,
                ),
            )
        }

        // "∫": 1 tall slender stroke inside [246..266, 186..272] (height 86, width 20)
        strokes.add(
            SegmentStrokeGeometry(
                strokeIndex = idx++,
                bounds = WorldBounds(246f, 186f, 266f, 272f),
                colorArgb = blueInkArgb,
            ),
        )

        // "f(x)": tall f + parens + x inside [284..360]
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(284f, 198f, 304f, 262f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(282f, 224f, 304f, 228f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(310f, 210f, 319f, 250f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(324f, 218f, 344f, 246f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(324f, 218f, 344f, 246f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(348f, 210f, 357f, 250f), blueInkArgb))

        // "dx": separate gap 24f after ")" inside [381..432]
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(381f, 204f, 405f, 252f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(410f, 220f, 432f, 248f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(410f, 220f, 432f, 248f), blueInkArgb))

        val clusters = MixedContentSegmenter.segmentAndClassifyGeometry(strokes)

        assertEquals(2, clusters.size)
        assertEquals(MixedSegmentKind.TEXT, clusters[0].kind)
        assertEquals(16, clusters[0].strokeIndices.size)
        assertEquals(blueInkArgb, clusters[0].colorArgb)

        assertEquals(MixedSegmentKind.MATH, clusters[1].kind)
        assertEquals(10, clusters[1].strokeIndices.size)
        assertEquals(blueInkArgb, clusters[1].colorArgb)

        val assembled = MixedContentSegmenter.assembleMixedContent(
            listOf(
                MixedRecognizedPiece(MixedSegmentKind.TEXT, "積分", blueInkArgb, lineIndex = 0),
                MixedRecognizedPiece(MixedSegmentKind.MATH, """\int f(x)\,dx""", blueInkArgb, lineIndex = 0),
            ),
        )
        assertEquals("""積分 $\int f(x)\,dx$""", assembled.content)
        assertEquals(2, assembled.colorSpans.size)
        assertTrue(assembled.colorSpans.all { it.colorArgb == blueInkArgb })
    }

    @Test
    fun segmenter_cjkWithFractionBar_detectsFractionAsMath() {
        val strokes = mutableListOf<SegmentStrokeGeometry>()
        var idx = 0

        // Dense CJK word (8 strokes in [50..105, 100..155])
        repeat(8) { s ->
            strokes.add(
                SegmentStrokeGeometry(
                    strokeIndex = idx++,
                    bounds = WorldBounds(50f + (s % 3) * 14f, 100f + (s / 3) * 16f, 76f + (s % 3) * 14f, 124f + (s / 3) * 16f),
                ),
            )
        }

        // Fraction a / b at [160..220]: numerator above bar, long horizontal bar, denominator below bar
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(178f, 92f, 200f, 114f))) // numerator
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(160f, 124f, 220f, 128f))) // fraction bar
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(178f, 136f, 200f, 160f))) // denominator

        val clusters = MixedContentSegmenter.segmentAndClassifyGeometry(strokes)
        assertEquals(2, clusters.size)
        assertEquals(MixedSegmentKind.TEXT, clusters[0].kind)
        assertEquals(MixedSegmentKind.MATH, clusters[1].kind)
    }

    @Test
    fun segmenter_realisticJiFenWithHorizontalBarsInZe_doesNotMisclassifyAsFraction() {
        val strokes = mutableListOf<SegmentStrokeGeometry>()
        var idx = 0

        // Exact geometry modeled from real S Pen screenshot "積分 ∫ f(x) dx":
        // 積 left radical "禾": x=[124..156], y=[120..198] (5 strokes)
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(130f, 120f, 152f, 130f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(124f, 144f, 156f, 148f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(138f, 126f, 143f, 198f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(124f, 148f, 140f, 184f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(142f, 154f, 154f, 170f), blueInkArgb))

        // 積 right component "責": x=[161..201], y=[118..198] — has long horizontal bar separating
        // top "龶" from bottom "貝" WITHOUT a vertical stroke crossing down into "貝"!
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(166f, 124f, 196f, 128f), blueInkArgb)) // top bar
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(168f, 136f, 194f, 140f), blueInkArgb)) // mid bar
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(179f, 118f, 183f, 148f), blueInkArgb)) // stem stops at bar
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(161f, 148f, 201f, 152f), blueInkArgb)) // long horizontal bar
        // 貝 below bar: x=[166..196], y=[156..198]
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(166f, 156f, 170f, 186f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(168f, 156f, 196f, 186f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(170f, 166f, 193f, 170f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(170f, 176f, 193f, 180f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(169f, 184f, 194f, 188f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(170f, 190f, 178f, 198f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(186f, 190f, 197f, 198f), blueInkArgb))

        // 分: x=[207..260], y=[122..198] (4 strokes, gap 6px after 積)
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(207f, 128f, 232f, 156f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(230f, 122f, 260f, 154f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(218f, 156f, 254f, 198f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(214f, 158f, 238f, 194f), blueInkArgb))

        // ∫: x=[291..318], y=[112..203] (1 tall slender stroke, gap 31px after 分)
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(291f, 112f, 318f, 203f), blueInkArgb))

        // f(x) dx: x=[331..500]
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(336f, 122f, 360f, 194f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(331f, 152f, 366f, 156f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(369f, 138f, 382f, 186f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(385f, 146f, 412f, 182f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(385f, 146f, 412f, 182f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(414f, 138f, 428f, 186f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(440f, 120f, 467f, 190f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(474f, 148f, 500f, 184f), blueInkArgb))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(474f, 148f, 500f, 184f), blueInkArgb))

        val clusters = MixedContentSegmenter.segmentAndClassifyGeometry(strokes)

        assertEquals(2, clusters.size)
        assertEquals(MixedSegmentKind.TEXT, clusters[0].kind)
        assertEquals(20, clusters[0].strokeIndices.size) // 積(16) + 分(4)
        assertEquals(MixedSegmentKind.MATH, clusters[1].kind)
        assertEquals(10, clusters[1].strokeIndices.size) // ∫(1) + f(2) + ((1) + x(2) + )(1) + d(1) + x(2)
    }

    @Test
    fun segmenter_pureCjkWithNarrowTwoStrokeRadical_staysText() {
        val strokes = mutableListOf<SegmentStrokeGeometry>()
        var idx = 0

        // Character 1: narrow 2-stroke radical 亻 [100..118, 200..252] + 5-stroke right component [122..154, 202..252]
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(100f, 200f, 118f, 228f)))
        strokes.add(SegmentStrokeGeometry(idx++, WorldBounds(108f, 212f, 114f, 252f)))
        repeat(5) { s ->
            strokes.add(
                SegmentStrokeGeometry(
                    strokeIndex = idx++,
                    bounds = WorldBounds(122f + (s % 2) * 10f, 202f + (s / 2) * 15f, 144f + (s % 2) * 10f, 222f + (s / 2) * 15f),
                ),
            )
        }

        // Character 2: 6 strokes in [164..216, 200..252]
        repeat(6) { s ->
            strokes.add(
                SegmentStrokeGeometry(
                    strokeIndex = idx++,
                    bounds = WorldBounds(164f + (s % 3) * 12f, 200f + (s / 3) * 20f, 190f + (s % 3) * 12f, 232f + (s / 3) * 20f),
                ),
            )
        }

        val clusters = MixedContentSegmenter.segmentAndClassifyGeometry(strokes)
        assertEquals(1, clusters.size)
        assertEquals(MixedSegmentKind.TEXT, clusters[0].kind)
    }
}
