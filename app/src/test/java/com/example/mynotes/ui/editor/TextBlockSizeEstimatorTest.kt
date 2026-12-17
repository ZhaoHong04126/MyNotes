package com.example.mynotes.ui.editor

import org.junit.Assert.assertTrue
import org.junit.Test

class TextBlockSizeEstimatorTest {

    @Test
    fun estimateWorldSize_mixedIntegralContent_isCompactAndTallEnoughForIntegral() {
        val fontSize = 42f
        val size = TextBlockSizeEstimator.estimateWorldSize(
            content = """積分 $\int f(x)\,dx$""",
            fontSizeWorld = fontSize,
            maxWidthWorld = 800f,
        )

        // Should comfortably fit "積分" + integral formula without huge trailing blank space
        assertTrue("Expected width > 180f, got ${size.widthWorld}", size.widthWorld > 180f)
        assertTrue("Expected compact width < 480f, got ${size.widthWorld}", size.widthWorld < 480f)
        // Tall integral operator should produce taller height than single-line plain text
        val plainSize = TextBlockSizeEstimator.estimateWorldSize(
            content = "積分",
            fontSizeWorld = fontSize,
            maxWidthWorld = 800f,
        )
        assertTrue(
            "Expected integral height (${size.heightWorld}) > plain text height (${plainSize.heightWorld})",
            size.heightWorld > plainSize.heightWorld,
        )
    }

    @Test
    fun estimateWorldSize_shorterText_producesNarrowerBounds() {
        val fontSize = 40f
        val shortSize = TextBlockSizeEstimator.estimateWorldSize(
            content = "積分",
            fontSizeWorld = fontSize,
            maxWidthWorld = 800f,
        )
        val longSize = TextBlockSizeEstimator.estimateWorldSize(
            content = "微積分基本定理與不定積分公式",
            fontSizeWorld = fontSize,
            maxWidthWorld = 800f,
        )

        assertTrue(
            "Expected short width (${shortSize.widthWorld}) < long width (${longSize.widthWorld})",
            shortSize.widthWorld < longSize.widthWorld,
        )
        assertTrue("Expected short width < 160f, got ${shortSize.widthWorld}", shortSize.widthWorld < 160f)
    }

    @Test
    fun estimateWorldSize_respectsMaxWidthAndWrapsVertically() {
        val fontSize = 40f
        val singleLine = TextBlockSizeEstimator.estimateWorldSize(
            content = "第一行文字",
            fontSizeWorld = fontSize,
            maxWidthWorld = 600f,
        )
        val wrapped = TextBlockSizeEstimator.estimateWorldSize(
            content = "這是一段非常長的中文測試句子用來驗證自動換行後的高度計算",
            fontSizeWorld = fontSize,
            maxWidthWorld = 240f,
        )

        assertTrue("Expected wrapped width <= 240f, got ${wrapped.widthWorld}", wrapped.widthWorld <= 240f)
        assertTrue(
            "Expected wrapped height (${wrapped.heightWorld}) > single line (${singleLine.heightWorld})",
            wrapped.heightWorld > singleLine.heightWorld * 2f,
        )
    }

    @Test
    fun estimateWorldSize_explicitNewlines_increaseHeight() {
        val fontSize = 36f
        val oneLine = TextBlockSizeEstimator.estimateWorldSize(
            content = "第一行",
            fontSizeWorld = fontSize,
        )
        val twoLines = TextBlockSizeEstimator.estimateWorldSize(
            content = "第一行\n第二行",
            fontSizeWorld = fontSize,
        )

        assertTrue(
            "Expected two-line height (${twoLines.heightWorld}) > one-line (${oneLine.heightWorld})",
            twoLines.heightWorld > oneLine.heightWorld * 1.6f,
        )
    }
}
