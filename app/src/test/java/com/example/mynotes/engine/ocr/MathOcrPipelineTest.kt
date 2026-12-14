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
}
