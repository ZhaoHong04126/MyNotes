package com.example.mynotes.engine.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DigitalInkTextRecognizerTest {

    @Test
    fun timestampSanitizerNormalizesNonZeroBaseAndDuplicateTimestamps() {
        val raw = listOf(100L, 100L, 108L, 108L, 120L)
        val normalized = InkTimestampSanitizer.normalizeStrokeTimestamps(raw)

        assertEquals(listOf(0L, 1L, 8L, 9L, 20L), normalized)
    }

    @Test
    fun timestampSanitizerAssignsFallbackStepForZeroDurationStrokes() {
        val raw = listOf(0L, 0L, 0L, 0L)
        val normalized = InkTimestampSanitizer.normalizeStrokeTimestamps(raw)

        assertEquals(listOf(0L, 12L, 24L, 36L), normalized)
    }

    @Test
    fun autoSelectorPicksEnglishWhenChineseModelOutputsTruncatedLatin() {
        val selection = TextRecognitionLanguageSelector.chooseBest(
            zhCandidates = listOf("ey", "ery"),
            enCandidates = listOf("Henry", "Henny"),
        )
        assertEquals("Henry", selection.text)
        assertEquals(TextRecognitionLanguage.EN_US, selection.chosenLanguage)
        assertTrue(selection.candidates.contains("Henry"))
        assertTrue(selection.candidates.contains("ey"))
    }

    @Test
    fun autoSelectorPicksEnglishWhenChineseModelGarblesMixedLatinAndCjk() {
        val selection = TextRecognitionLanguageSelector.chooseBest(
            zhCandidates = listOf("Hen了"),
            enCandidates = listOf("Henry", "Heny"),
        )
        assertEquals("Henry", selection.text)
        assertEquals(TextRecognitionLanguage.EN_US, selection.chosenLanguage)
    }

    @Test
    fun autoSelectorPreservesGenuineTraditionalChineseText() {
        val selection = TextRecognitionLanguageSelector.chooseBest(
            zhCandidates = listOf("微積分", "微積份"),
            enCandidates = listOf("1k1", "tkf"),
        )
        assertEquals("微積分", selection.text)
        assertEquals(TextRecognitionLanguage.ZH_HANT, selection.chosenLanguage)
    }

    @Test
    fun autoSelectorPreservesMixedChineseAndDigits() {
        val selection = TextRecognitionLanguageSelector.chooseBest(
            zhCandidates = listOf("第1章"),
            enCandidates = listOf("1#", "1*"),
        )
        assertEquals("第1章", selection.text)
        assertEquals(TextRecognitionLanguage.ZH_HANT, selection.chosenLanguage)
    }

    @Test
    fun containsCjkScriptAccuratelyDistinguishesHanAndLatin() {
        assertTrue(TextRecognitionLanguageSelector.containsCjkScript("筆記本"))
        assertTrue(TextRecognitionLanguageSelector.containsCjkScript("第1章"))
        assertFalse(TextRecognitionLanguageSelector.containsCjkScript("Henry"))
        assertFalse(TextRecognitionLanguageSelector.containsCjkScript("ey"))
    }
}
