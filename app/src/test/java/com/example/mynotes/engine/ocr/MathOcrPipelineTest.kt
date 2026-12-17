package com.example.mynotes.engine.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MathOcrPipelineTest {

    @Test
    fun tokenizerLoadsRealPix2TextTokenizerJsonAndDecodesByteLevelLatex() {
        val tokenizerFile = File("src/main/assets/math_ocr/tokenizer.json")
        assertTrue(
            "Expected tokenizer.json at ${tokenizerFile.absolutePath}",
            tokenizerFile.exists(),
        )

        val tokenizer = ByteLevelBpeTokenizer.fromTokenizerJson(tokenizerFile.readText(Charsets.UTF_8))
        assertEquals(1868, tokenizer.vocabSize)
        assertEquals(0, tokenizer.padTokenId)
        assertEquals(1, tokenizer.bosTokenId)
        assertEquals(2, tokenizer.eosTokenId)

        // Verify ByteLevel decoding of sample token IDs from tokenizer.json:
        // 1 = <s> (special, skipped), 510 = "Ġ7" (" 7"), 15 = "+", 516 = "Ġ9" (" 9"), 2 = </s> (skipped)
        val decoded = tokenizer.decode(listOf(1, 510, 15, 516, 2), skipSpecialTokens = true)
        assertEquals(" 7+ 9", decoded)
    }

    @Test
    fun preprocessorProducesNormalizedNchwPlanesWithWhiteAlphaComposite() {
        // 2x2 test image:
        // (0,0) opaque black -> (-1, -1, -1)
        // (1,0) opaque white -> (+1, +1, +1)
        // (0,1) opaque red   -> (+1, -1, -1)
        // (1,1) fully transparent black -> composited onto white -> (+1, +1, +1)
        val pixels = intArrayOf(
            0xFF000000.toInt(),
            0xFFFFFFFF.toInt(),
            0xFFFF0000.toInt(),
            0x00000000,
        )

        val tensor = MathImagePreprocessor.argbPixelsToNormalizedNchw(pixels, width = 2, height = 2)
        assertEquals(3 * 4, tensor.size)

        // R plane (indices 0..3)
        assertEquals(-1f, tensor[0], 1e-4f)
        assertEquals(1f, tensor[1], 1e-4f)
        assertEquals(1f, tensor[2], 1e-4f)
        assertEquals(1f, tensor[3], 1e-4f)

        // G plane (indices 4..7)
        assertEquals(-1f, tensor[4], 1e-4f)
        assertEquals(1f, tensor[5], 1e-4f)
        assertEquals(-1f, tensor[6], 1e-4f)
        assertEquals(1f, tensor[7], 1e-4f)

        // B plane (indices 8..11)
        assertEquals(-1f, tensor[8], 1e-4f)
        assertEquals(1f, tensor[9], 1e-4f)
        assertEquals(-1f, tensor[10], 1e-4f)
        assertEquals(1f, tensor[11], 1e-4f)
    }

    @Test
    fun postProcessorCleansRawPix2TextLatex() {
        val raw = """ \frac { a + b } { c } ^ { 2 } \hat{} \quad """
        val cleaned = MathLatexPostProcessor.postProcess(raw)
        assertEquals("""\frac{a+b}{c}^{2}""", cleaned)
    }

    @Test
    fun postProcessorHandlesLeadingScriptAndTrailingSpaces() {
        val raw = """^{ x + 1 } \, """
        val cleaned = MathLatexPostProcessor.postProcess(raw)
        assertEquals("""x+1""", cleaned)
    }

    @Test
    fun texletTokenizerLoadsReal732AtomVocabAndDecodesIntegralFormula() {
        val metaFile = File("src/main/assets/math_ocr_texlet/tokenizer_meta.json")
        assertTrue(
            "Expected TeXlet tokenizer_meta.json at ${metaFile.absolutePath}",
            metaFile.exists(),
        )
        val tokenizer = TexletAtomTokenizer.fromTokenizerMetaJson(metaFile.readText(Charsets.UTF_8))
        assertEquals(732, tokenizer.vocabSize)
        assertEquals(0, tokenizer.bosTokenId)
        assertEquals(1, tokenizer.padTokenId)
        assertEquals(2, tokenizer.eosTokenId)

        // Find IDs for \int, \sin, x, d, x and verify clean decoding + post-processing
        val tokenToId = (0 until tokenizer.vocabSize).associateBy { tokenizer.tokenForId(it) ?: "" }
        val ids = listOf(
            tokenizer.bosTokenId,
            tokenToId.getValue("\\int"),
            tokenToId.getValue("\\sin"),
            tokenToId.getValue("x"),
            tokenToId.getValue("d"),
            tokenToId.getValue("x"),
            tokenizer.eosTokenId,
        )
        val raw = tokenizer.decode(ids, skipSpecialTokens = true)
        assertEquals("""\int \sin x d x""", raw)
        assertEquals("""\int \sin x d x""", MathLatexPostProcessor.postProcess(raw))
    }

    @Test
    fun texletPreprocessorPreservesAspectRatioWithBlackPadAndUnimernetStats() {
        // 40x20 white image with a wide 20x4 black bar in the center (aspect 5:1)
        val w = 40
        val h = 20
        val pixels = IntArray(w * h) { 0xFFFFFFFF.toInt() }
        for (y in 8 until 12) {
            for (x in 10 until 30) {
                pixels[y * w + x] = 0xFF000000.toInt()
            }
        }

        val targetSize = 40
        val tensor = TexletImagePreprocessor.preprocessArgbPixels(
            argbPixels = pixels,
            width = w,
            height = h,
            targetSize = targetSize,
        )
        assertEquals(targetSize * targetSize, tensor.size)

        // Top row (y = 0) must be black pad_fill = 0 -> normalized (0 - 0.7931) / 0.1738
        val expectedBlackNorm = (0f - TexletImagePreprocessor.IMAGE_MEAN) / TexletImagePreprocessor.IMAGE_STD
        assertEquals(expectedBlackNorm, tensor[0], 1e-3f)
        // Center pixel (y = 20, x = 20) inside the cropped black bar must also be black
        assertEquals(expectedBlackNorm, tensor[20 * targetSize + 20], 1e-3f)
    }

    @Test
    fun strokeWidthNormalizationClampsExtremeThinAndThickStrokes() {
        val thinWorld = StrokeBitmapRenderer.computeNormalizedStrokeWorldSize(
            originalWorldSize = 0.5f,
            renderScale = 1.0f,
        )
        assertEquals(StrokeBitmapRenderer.MIN_RENDERED_STROKE_PX, thinWorld, 1e-3f)

        val thickWorld = StrokeBitmapRenderer.computeNormalizedStrokeWorldSize(
            originalWorldSize = 30f,
            renderScale = 1.0f,
        )
        assertEquals(StrokeBitmapRenderer.MAX_RENDERED_STROKE_PX, thickWorld, 1e-3f)
    }

    @Test
    fun postProcessorFixesCommonHandwritingHallucinationsAndPreservesValidInverseTrig() {
        assertEquals(
            """\int \sin x dx""",
            MathLatexPostProcessor.postProcess("""\int \sin^{-} x d\varkappa"""),
        )
        assertEquals(
            """\sin^{-1} x""",
            MathLatexPostProcessor.postProcess("""\sin^{-1} x"""),
        )
        assertEquals(
            """\frac{a+b}{c}""",
            MathLatexPostProcessor.postProcess("""\frac { a + b } { c"""),
        )
        assertEquals(
            """(x+1)""",
            MathLatexPostProcessor.postProcess("""\left ( x + 1 )"""),
        )
    }

    @Test
    fun beamSearchUtilsRanksDeduplicatesAndPrefersRenderableCandidates() {
        val logits = floatArrayOf(0.1f, 3.0f, 1.5f, -2.0f)
        val top2 = MathBeamSearchUtils.topKLogSoftmax(logits, offset = 0, vocabSize = 4, k = 2)
        assertEquals(2, top2.size)
        assertEquals(1, top2[0].tokenId)
        assertEquals(2, top2[1].tokenId)
        assertTrue(top2[0].logProb > top2[1].logProb)

        val hyps = listOf(
            MathBeamSearchUtils.RawBeamHypothesis(tokenIds = listOf(1), logProbSum = -0.1, stepCount = 2),
            MathBeamSearchUtils.RawBeamHypothesis(tokenIds = listOf(2), logProbSum = -0.3, stepCount = 2),
            MathBeamSearchUtils.RawBeamHypothesis(tokenIds = listOf(3), logProbSum = -0.4, stepCount = 2),
            MathBeamSearchUtils.RawBeamHypothesis(tokenIds = listOf(4), logProbSum = -0.6, stepCount = 2),
        )
        val map = mapOf(
            1 to """\invalidmacro{""",
            2 to """\int \sin x dx""",
            3 to """\int \sin x d x""", // distinct spacing before postProcess; wait - keep distinct
            4 to """\int \sin x d\varkappa""", // post-processes to same as #2 -> deduplicated!
        )
        val candidates = MathBeamSearchUtils.finalizeCandidates(
            hypotheses = hyps,
            decodeTokens = { ids -> map.getValue(ids.first()) },
            isRenderable = { latex -> !latex.contains("invalidmacro") },
            maxCandidates = 3,
        )
        assertEquals(2, candidates.size)
        assertEquals("""\int \sin x dx""", candidates[0].latex)
        assertEquals("""\int \sin x d x""", candidates[1].latex)
    }
}
