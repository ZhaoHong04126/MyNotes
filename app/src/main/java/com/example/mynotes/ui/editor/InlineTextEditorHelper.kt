package com.example.mynotes.ui.editor

import com.example.mynotes.domain.model.TextBlock
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.InkColorPalette
import com.example.mynotes.engine.ink.WorldPoint
import kotlin.math.hypot
import kotlin.math.min

/**
 * Outcome of committing an active [InlineTextEditorState] session onto a page snapshot.
 */
sealed class InlineTextCommitResult {
    /** Nothing changed (e.g., blank new draft cancelled, or existing block unchanged). */
    data object NoChange : InlineTextCommitResult()

    /** One or more brand-new [TextBlock] units should be appended to the page. */
    data class Create(val blocks: List<TextBlock>) : InlineTextCommitResult()

    /** An existing [TextBlock] should be updated in-place with [block]. */
    data class Update(val block: TextBlock) : InlineTextCommitResult()

    /** An existing [TextBlock] should be replaced by multiple split [blocks]. */
    data class Replace(val oldBlockId: String, val blocks: List<TextBlock>) : InlineTextCommitResult()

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
     * Multi-character CJK phrases and multi-word English input are automatically split into
     * individual movable [TextBlock] units via [TextUnitSplitter] (MyScript Notes style).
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
            val originX = editor.localX.coerceIn(0f, (DocumentLayout.PAGE_WIDTH_WORLD - 48f).coerceAtLeast(0f))
            val originY = editor.localY.coerceIn(0f, (DocumentLayout.PAGE_HEIGHT_WORLD - 32f).coerceAtLeast(0f))
            val maxWidth = (DocumentLayout.PAGE_WIDTH_WORLD - originX - INSERT_MARGIN_WORLD)
                .coerceAtLeast(64f)
            val units = TextUnitSplitter.splitIntoBlocks(
                pageId = editor.pageId,
                text = trimmed,
                originX = originX,
                originY = originY,
                fontSize = resolvedFontSize,
                defaultColorArgb = resolvedColor,
                maxWidthWorld = maxWidth,
                idProvider = newIdProvider,
            )
            return if (units.isEmpty()) {
                InlineTextCommitResult.NoChange
            } else {
                InlineTextCommitResult.Create(units)
            }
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

        // When editing text into multiple CJK chars / English words, split seamlessly in-place.
        if (textChanged && TextUnitSplitter.canSplit(trimmed)) {
            val units = TextUnitSplitter.splitIntoBlocks(
                pageId = existing.pageId,
                text = trimmed,
                originX = existing.x,
                originY = existing.y,
                fontSize = resolvedFontSize,
                defaultColorArgb = resolvedColor,
                maxWidthWorld = maxWidth,
                idProvider = newIdProvider,
            )
            if (units.size >= 2) {
                return InlineTextCommitResult.Replace(existing.id, units)
            }
        }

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
     * Finds the best matching [TextBlock] containing [tapLocal].
     * Prefers blocks whose inner unpadded text glyph bounds contain the tap, and breaks ties
     * by nearest center so tightly spaced individual CJK characters select cleanly.
     */
    fun hitTestTextBlock(blocks: List<TextBlock>, tapLocal: WorldPoint): TextBlock? {
        if (blocks.isEmpty()) return null

        var bestInner: TextBlock? = null
        var bestInnerDist = Float.POSITIVE_INFINITY
        var bestOuter: TextBlock? = null
        var bestOuterDist = Float.POSITIVE_INFINITY

        for (b in blocks) {
            val w = b.width.coerceAtLeast(24f)
            val h = b.height.coerceAtLeast(24f)
            val cx = b.x + w * 0.5f
            val cy = b.y + h * 0.5f
            val dist = hypot(tapLocal.x - cx, tapLocal.y - cy)

            val padH = min(TEXT_BLOCK_PAD_H_WORLD, w * 0.25f)
            val padV = min(TEXT_BLOCK_PAD_V_WORLD, h * 0.25f)
            val inInner = tapLocal.x in (b.x + padH)..(b.x + w - padH) &&
                tapLocal.y in (b.y + padV)..(b.y + h - padV)
            if (inInner && dist <= bestInnerDist) {
                bestInnerDist = dist
                bestInner = b
            }

            val inOuter = tapLocal.x in b.x..(b.x + w) &&
                tapLocal.y in b.y..(b.y + h)
            if (inOuter && dist <= bestOuterDist) {
                bestOuterDist = dist
                bestOuter = b
            }
        }
        return bestInner ?: bestOuter
    }
}
