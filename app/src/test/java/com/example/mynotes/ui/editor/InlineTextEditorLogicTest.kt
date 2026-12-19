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
    fun resolveCommit_newDraftCreatesTextBlockWithMeasuredSize() {
        val editor = InlineTextEditorState(
            pageId = "p1",
            existingBlockId = null,
            localX = 120f,
            localY = 180f,
            draftText = "  你好世界 Hello  ",
            fontSize = 44f,
            colorArgb = 0x1565C0, // RGB without alpha -> should become opaque
        )
        val result = InlineTextEditorLogic.resolveCommit(editor, existing = null) { "created-1" }
        assertTrue(result is InlineTextCommitResult.Create)
        val created = (result as InlineTextCommitResult.Create).block
        assertEquals("created-1", created.id)
        assertEquals("p1", created.pageId)
        assertEquals("你好世界 Hello", created.text)
        assertEquals(44f, created.fontSize, 0.01f)
        assertEquals(0xFF1565C0.toInt(), created.color)
        assertTrue(created.width > 64f)
        assertTrue(created.height > 32f)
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
    fun hitTestTextBlock_returnsTopmostMatchingBlockOrNull() {
        val bottom = TextBlock("b1", "p1", "底層", x = 100f, y = 100f, width = 200f, height = 80f)
        val top = TextBlock("b2", "p1", "頂層", x = 150f, y = 120f, width = 200f, height = 80f)
        val hit = InlineTextEditorLogic.hitTestTextBlock(listOf(bottom, top), WorldPoint(180f, 140f))
        assertNotNull(hit)
        assertEquals("b2", hit!!.id)

        val miss = InlineTextEditorLogic.hitTestTextBlock(listOf(bottom, top), WorldPoint(20f, 20f))
        assertNull(miss)
    }
}
