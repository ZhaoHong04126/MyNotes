package com.example.mynotes.ui.editor

import com.example.mynotes.domain.model.TextBlock
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.InkColorPalette
import com.example.mynotes.engine.ink.WorldPoint

/**
 * Outcome of committing an active [InlineTextEditorState] session onto a page snapshot.
 */
sealed class InlineTextCommitResult {
    /** Nothing changed (e.g., blank new draft cancelled, or existing block unchanged). */
    data object NoChange : InlineTextCommitResult()

    /** A brand-new [TextBlock] should be appended to the page. */
    data class Create(val block: TextBlock) : InlineTextCommitResult()

    /** An existing [TextBlock] should be replaced with [block]. */
    data class Update(val block: TextBlock) : InlineTextCommitResult()

    /** An existing [TextBlock] was cleared to blank text and should be removed. */
    data class Delete(val blockId: String) : InlineTextCommitResult()
}

/**
 * Pure-Kotlin geometry and commit rules for the direct on-canvas Text Tool (`ToolType.TEXT`).
 */
object InlineTextEditorLogic {

    const val INSERT_MARGIN_WORLD = 24f
    const val MIN_INITIAL_BOX_WIDTH_WORLD = 160f

    fun clampFontSize(fontSize: Float): Float =
        fontSize.coerceIn(MIN_TEXT_FONT_SIZE, MAX_TEXT_FONT_SIZE)

    fun stepFontSize(current: Float, deltaSteps: Int): Float =
        clampFontSize(current + deltaSteps * TEXT_FONT_SIZE_STEP)

    /**
     * Clamps a tapped page-local coordinate so a newly opened inline text box always stays
     * comfortably readable inside the A4 sheet with space to type across.
     */
    fun clampInsertionPoint(
        localX: Float,
        localY: Float,
        fontSize: Float = DEFAULT_TEXT_FONT_SIZE,
    ): WorldPoint {
        val safeFont = clampFontSize(fontSize)
        val maxX = (DocumentLayout.PAGE_WIDTH_WORLD - MIN_INITIAL_BOX_WIDTH_WORLD - INSERT_MARGIN_WORLD)
            .coerceAtLeast(INSERT_MARGIN_WORLD)
        val maxY = (DocumentLayout.PAGE_HEIGHT_WORLD - safeFont * 1.4f - INSERT_MARGIN_WORLD)
            .coerceAtLeast(INSERT_MARGIN_WORLD)
        return WorldPoint(
            x = localX.coerceIn(INSERT_MARGIN_WORLD, maxX),
            y = localY.coerceIn(INSERT_MARGIN_WORLD, maxY),
        )
    }

    /**
     * Resolves what page mutation (if any) committing [editor] produces given optional [existing] block.
     */
    fun resolveCommit(
        editor: InlineTextEditorState,
        existing: TextBlock?,
        newIdProvider: () -> String,
    ): InlineTextCommitResult {
        val trimmed = editor.draftText.trim()
        val resolvedColor = InkColorPalette.toOpaqueArgb(editor.colorArgb)
        val resolvedFontSize = clampFontSize(editor.fontSize)

        if (existing == null) {
            if (trimmed.isEmpty()) return InlineTextCommitResult.NoChange
            val maxWidth = (DocumentLayout.PAGE_WIDTH_WORLD - editor.localX - INSERT_MARGIN_WORLD)
                .coerceAtLeast(64f)
            val measured = TextBlockSizeEstimator.estimateWorldSize(
                content = trimmed,
                fontSizeWorld = resolvedFontSize,
                maxWidthWorld = maxWidth,
            )
            val created = TextBlock(
                id = newIdProvider(),
                pageId = editor.pageId,
                text = trimmed,
                x = editor.localX.coerceIn(0f, (DocumentLayout.PAGE_WIDTH_WORLD - 48f).coerceAtLeast(0f)),
                y = editor.localY.coerceIn(0f, (DocumentLayout.PAGE_HEIGHT_WORLD - 32f).coerceAtLeast(0f)),
                width = measured.widthWorld,
                height = measured.heightWorld,
                fontSize = resolvedFontSize,
                color = resolvedColor,
                colorSpans = emptyList(),
            )
            return InlineTextCommitResult.Create(created)
        }

        if (trimmed.isEmpty()) {
            return InlineTextCommitResult.Delete(existing.id)
        }

        val textChanged = trimmed != existing.text
        val colorChanged = resolvedColor != existing.color
        val fontChanged = resolvedFontSize != existing.fontSize
        if (!textChanged && !colorChanged && !fontChanged) {
            return InlineTextCommitResult.NoChange
        }

        val maxWidth = (DocumentLayout.PAGE_WIDTH_WORLD - existing.x)
            .coerceAtLeast(64f)
        val measured = if (textChanged || fontChanged) {
            TextBlockSizeEstimator.estimateWorldSize(
                content = trimmed,
                fontSizeWorld = resolvedFontSize,
                maxWidthWorld = maxWidth,
            )
        } else {
            null
        }

        val updated = existing.copy(
            text = trimmed,
            color = resolvedColor,
            fontSize = resolvedFontSize,
            // Clear stale per-word ink color spans when text or unified color was explicitly edited
            colorSpans = if (textChanged || colorChanged) emptyList() else existing.colorSpans,
            width = measured?.widthWorld ?: existing.width,
            height = measured?.heightWorld ?: existing.height,
        )
        return InlineTextCommitResult.Update(updated)
    }

    /**
     * Finds the topmost [TextBlock] containing [tapLocal] (with slight minimum hit area).
     */
    fun hitTestTextBlock(blocks: List<TextBlock>, tapLocal: WorldPoint): TextBlock? =
        blocks.lastOrNull { b ->
            tapLocal.x in b.x..(b.x + b.width.coerceAtLeast(48f)) &&
                tapLocal.y in b.y..(b.y + b.height.coerceAtLeast(32f))
        }
}
