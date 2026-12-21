package com.example.mynotes.ui.editor

import com.example.mynotes.domain.model.ColoredTextSpan
import com.example.mynotes.domain.model.TextBlock
import com.example.mynotes.engine.ink.LassoSelectionManager
import com.example.mynotes.engine.ink.WorldPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextUnitSplitterTest {

    @Test
    fun tokenize_splitsChinesePerCharacterAndEnglishPerWord() {
        val tokens = TextUnitSplitter.tokenize("你好世界 Hello world")
            .filterNot { it.isWhitespace }
            .map { it.text }
        assertEquals(listOf("你", "好", "世", "界", "Hello", "world"), tokens)
    }

    @Test
    fun tokenize_preservesContractionsHyphenatedWordsAndDecimals() {
        val tokens = TextUnitSplitter.tokenize("don't stop well-known 3.14")
            .filterNot { it.isWhitespace }
            .map { it.text }
        assertEquals(listOf("don't", "stop", "well-known", "3.14"), tokens)
    }

    @Test
    fun tokenize_preservesInlineMathIntact() {
        val tokens = TextUnitSplitter.tokenize("面積 \$A = \\pi r^2\$ 的公式")
            .filterNot { it.isWhitespace }
            .map { it.text }
        assertEquals(listOf("面", "積", "\$A = \\pi r^2\$", "的", "公", "式"), tokens)
    }

    @Test
    fun canSplit_detectsSingleVsMultipleUnits() {
        assertFalse(TextUnitSplitter.canSplit(""))
        assertFalse(TextUnitSplitter.canSplit("水"))
        assertFalse(TextUnitSplitter.canSplit("Hello"))
        assertFalse(TextUnitSplitter.canSplit("\$x^2 + 1\$"))
        assertTrue(TextUnitSplitter.canSplit("你好"))
        assertTrue(TextUnitSplitter.canSplit("Hello world"))
        assertTrue(TextUnitSplitter.canSplit("水A"))
    }

    @Test
    fun splitIntoBlocks_positionsUnitsSeamlesslyWithoutExtraPaddingGaps() {
        var nextId = 0
        val blocks = TextUnitSplitter.splitIntoBlocks(
            pageId = "p1",
            text = "你好",
            originX = 100f,
            originY = 200f,
            fontSize = 40f,
            defaultColorArgb = 0xFF1C1F26.toInt(),
            idProvider = { "u${nextId++}" },
        )
        assertEquals(2, blocks.size)
        assertEquals("你", blocks[0].text)
        assertEquals("好", blocks[1].text)
        // Visual start of first block is originX + padH, so block.x == originX
        assertEquals(100f, blocks[0].x, 0.01f)
        // Second glyph should advance by exactly the first glyph's ink width (no extra 2*padH gap)
        val firstInkWidth = blocks[0].width - TEXT_BLOCK_PAD_H_WORLD * 2f
        assertEquals(100f + firstInkWidth, blocks[1].x, 0.5f)
        assertEquals(200f, blocks[0].y, 0.01f)
        assertEquals(200f, blocks[1].y, 0.01f)
    }

    @Test
    fun splitIntoBlocks_handlesNewlinesAndPreservesColorSpans() {
        var nextId = 0
        val text = "紅藍\nHello"
        val blocks = TextUnitSplitter.splitIntoBlocks(
            pageId = "p1",
            text = text,
            originX = 80f,
            originY = 120f,
            fontSize = 40f,
            defaultColorArgb = 0xFF1C1F26.toInt(),
            colorSpans = listOf(
                ColoredTextSpan(0, 1, 0xFFC62828.toInt()),
                ColoredTextSpan(1, 2, 0xFF1565C0.toInt()),
            ),
            idProvider = { "u${nextId++}" },
        )
        assertEquals(listOf("紅", "藍", "Hello"), blocks.map { it.text })
        assertEquals(0xFFC62828.toInt(), blocks[0].color)
        assertEquals(0xFF1565C0.toInt(), blocks[1].color)
        assertEquals(0xFF1C1F26.toInt(), blocks[2].color)
        // "Hello" sits on line 2 below "紅"
        assertTrue(blocks[2].y > blocks[0].y + 40f)
        assertEquals(80f, blocks[2].x, 0.01f)
    }

    @Test
    fun splitExistingBlock_splitsMultiUnitAndLeavesSingleUnitUnchanged() {
        val single = TextBlock("s1", "p1", "Hello", x = 100f, y = 100f, width = 120f, height = 56f)
        assertEquals(listOf(single), TextUnitSplitter.splitExistingBlock(single) { "x" })

        var nextId = 0
        val sentence = TextBlock("s2", "p1", "中文字 test", x = 100f, y = 100f, width = 300f, height = 56f)
        val split = TextUnitSplitter.splitExistingBlock(sentence) { "n${nextId++}" }
        assertEquals(listOf("中", "文", "字", "test"), split.map { it.text })
    }

    @Test
    fun lassoSelection_insetsPaddingSoAdjacentCharactersSelectIndependently() {
        var nextId = 0
        val blocks = TextUnitSplitter.splitIntoBlocks(
            pageId = "p1",
            text = "你好",
            originX = 100f,
            originY = 100f,
            fontSize = 42f,
            defaultColorArgb = 0xFF1C1F26.toInt(),
            idProvider = { "c${nextId++}" },
        )
        val first = blocks[0]
        val innerLeft = first.x + TEXT_BLOCK_PAD_H_WORLD + 2f
        val innerRight = first.x + first.width - TEXT_BLOCK_PAD_H_WORLD - 2f
        val polyAroundFirst = listOf(
            WorldPoint(innerLeft, first.y),
            WorldPoint(innerRight, first.y),
            WorldPoint(innerRight, first.y + first.height),
            WorldPoint(innerLeft, first.y + first.height),
        )
        val selected = LassoSelectionManager.findSelectedTextBlockIds(blocks, polyAroundFirst)
        assertEquals(setOf(first.id), selected)
    }
}
