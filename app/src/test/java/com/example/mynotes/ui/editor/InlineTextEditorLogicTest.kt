package com.example.mynotes.ui.editor

import com.example.mynotes.domain.model.ColoredTextSpan
import com.example.mynotes.domain.model.TextBlock
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.WorldPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InlineTextEditorLogicTest {

    @Test
    fun clampInsertionPoint_keepsBoxInsidePageMargins() {
        val nearEdge = InlineTextEditorLogic.clampInsertionPoint(
            localX = 995f,
            localY = 1410f,
            fontSize = 48f,
        )
        assertTrue(nearEdge.x <= DocumentLayout.PAGE_WIDTH_WORLD - InlineTextEditorLogic.MIN_INITIAL_BOX_WIDTH_WORLD)
        assertTrue(nearEdge.y < DocumentLayout.PAGE_HEIGHT_WORLD - 48f)

        val negative = InlineTextEditorLogic.clampInsertionPoint(
            localX = -20f,
            localY = -50f,
            fontSize = 42f,
        )
        assertEquals(InlineTextEditorLogic.INSERT_MARGIN_WORLD, negative.x, 0.01f)
        assertEquals(InlineTextEditorLogic.INSERT_MARGIN_WORLD, negative.y, 0.01f)
    }

    @Test
    fun stepFontSize_clampsWithinValidBounds() {
        assertEquals(MIN_TEXT_FONT_SIZE, InlineTextEditorLogic.stepFontSize(16f, -1), 0.01f)
        assertEquals(MAX_TEXT_FONT_SIZE, InlineTextEditorLogic.stepFontSize(120f, 1), 0.01f)
        assertEquals(46f, InlineTextEditorLogic.stepFontSize(42f, 1), 0.01f)
        assertEquals(38f, InlineTextEditorLogic.stepFontSize(42f, -1), 0.01f)
    }

    @Test
    fun resolveCommit_blankNewDraftReturnsNoChange() {
        val editor = InlineTextEditorState(
            pageId = "p1",
            existingBlockId = null,
            localX = 120f,
            localY = 180f,
            draftText = "   \n  ",
        )
        val result = InlineTextEditorLogic.resolveCommit(editor, existing = null) { "new-id" }
        assertEquals(InlineTextCommitResult.NoChange, result)
    }

    @Test
    fun resolveCommit_newDraftCreatesSplitTextBlocksWithMeasuredSize() {
        val editor = InlineTextEditorState(
            pageId = "p1",
            existingBlockId = null,
            localX = 120f,
            localY = 180f,
            draftText = "  你好 Hello  ",
            fontSize = 44f,
            colorArgb = 0x1565C0, // RGB without alpha -> should become opaque
        )
        var counter = 0
        val result = InlineTextEditorLogic.resolveCommit(editor, existing = null) { "created-${counter++}" }
        assertTrue(result is InlineTextCommitResult.Create)
        val created = (result as InlineTextCommitResult.Create).blocks
        assertEquals(listOf("你", "好", "Hello"), created.map { it.text })
        assertEquals("created-0", created[0].id)
        assertEquals("p1", created[0].pageId)
        assertEquals(44f, created[0].fontSize, 0.01f)
        assertEquals(0xFF1565C0.toInt(), created[0].color)
        assertTrue(created[0].width > 24f)
        assertTrue(created[0].height > 32f)
    }

    @Test
    fun resolveCommit_editingSingleBlockIntoMultipleUnitsReturnsReplace() {
        val existing = TextBlock(
            id = "b1",
            pageId = "p1",
            text = "水",
            x = 100f,
            y = 100f,
            width = 58f,
            height = 58f,
        )
        val editor = InlineTextEditorState(
            pageId = "p1",
            existingBlockId = "b1",
            localX = 100f,
            localY = 100f,
            draftText = "水晶",
        )
        var counter = 0
        val result = InlineTextEditorLogic.resolveCommit(editor, existing = existing) { "r${counter++}" }
        assertTrue(result is InlineTextCommitResult.Replace)
        val replaced = result as InlineTextCommitResult.Replace
        assertEquals("b1", replaced.oldBlockId)
        assertEquals(listOf("水", "晶"), replaced.blocks.map { it.text })
    }

    @Test
    fun resolveCommit_clearedExistingBlockReturnsDelete() {
        val existing = TextBlock(
            id = "b1",
            pageId = "p1",
            text = "舊文字",
            x = 100f,
            y = 100f,
            width = 160f,
            height = 56f,
        )
        val editor = InlineTextEditorState(
            pageId = "p1",
            existingBlockId = "b1",
            localX = 100f,
            localY = 100f,
            draftText = "   ",
        )
        val result = InlineTextEditorLogic.resolveCommit(editor, existing = existing) { "unused" }
        assertEquals(InlineTextCommitResult.Delete("b1"), result)
    }

    @Test
    fun resolveCommit_unchangedExistingBlockReturnsNoChange() {
        val existing = TextBlock(
            id = "b1",
            pageId = "p1",
            text = "保持不變",
            x = 100f,
            y = 100f,
            width = 180f,
            height = 56f,
            fontSize = 42f,
            color = 0xFF1C1F26.toInt(),
        )
        val editor = InlineTextEditorState(
            pageId = "p1",
            existingBlockId = "b1",
            localX = 100f,
            localY = 100f,
            draftText = "保持不變",
            fontSize = 42f,
            colorArgb = 0xFF1C1F26.toInt(),
        )
        val result = InlineTextEditorLogic.resolveCommit(editor, existing = existing) { "unused" }
        assertEquals(InlineTextCommitResult.NoChange, result)
    }

    @Test
    fun resolveCommit_updatingColorOrTextClearsStaleColorSpans() {
        val existing = TextBlock(
            id = "b1",
            pageId = "p1",
            text = "彩色文字",
            x = 100f,
            y = 100f,
            width = 180f,
            height = 56f,
            fontSize = 42f,
            color = 0xFF1C1F26.toInt(),
            colorSpans = listOf(ColoredTextSpan(0, 2, 0xFFC62828.toInt())),
        )
        val editor = InlineTextEditorState(
            pageId = "p1",
            existingBlockId = "b1",
            localX = 100f,
            localY = 100f,
            draftText = "彩色文字",
            fontSize = 42f,
            colorArgb = 0xFF1565C0.toInt(),
        )
        val result = InlineTextEditorLogic.resolveCommit(editor, existing = existing) { "unused" }
        assertTrue(result is InlineTextCommitResult.Update)
        val updated = (result as InlineTextCommitResult.Update).block
        assertEquals(0xFF1565C0.toInt(), updated.color)
        assertTrue(updated.colorSpans.isEmpty())
    }

    @Test
    fun hitTestTextBlock_returnsClosestInnerMatchingBlockOrNull() {
        val bottom = TextBlock("b1", "p1", "底", x = 100f, y = 100f, width = 58f, height = 58f)
        val top = TextBlock("b2", "p1", "頂", x = 142f, y = 100f, width = 58f, height = 58f)
        // Inside first character's center
        val hitFirst = InlineTextEditorLogic.hitTestTextBlock(listOf(bottom, top), WorldPoint(124f, 129f))
        assertNotNull(hitFirst)
        assertEquals("b1", hitFirst!!.id)

        // Inside second character's center
        val hitSecond = InlineTextEditorLogic.hitTestTextBlock(listOf(bottom, top), WorldPoint(171f, 129f))
        assertNotNull(hitSecond)
        assertEquals("b2", hitSecond!!.id)

        val miss = InlineTextEditorLogic.hitTestTextBlock(listOf(bottom, top), WorldPoint(20f, 20f))
        assertNull(miss)
    }
}
