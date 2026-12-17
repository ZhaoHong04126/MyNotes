package com.example.mynotes.engine.ink

import androidx.ink.strokes.Stroke
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.TextBlock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ClipboardContentKind {
    STROKES,
    MATH_BLOCK,
    TEXT_BLOCK,
}

/**
 * Snapshot of a [MathBlock] or [TextBlock] placed on the in-app clipboard via Cut or Copy.
 */
sealed class CopiedBlockPayload {
    abstract val sourcePageId: String
    abstract val boundsLocal: WorldBounds
    abstract val wasCut: Boolean
    abstract val pasteCount: Int

    data class Math(
        val block: MathBlock,
        override val sourcePageId: String,
        override val wasCut: Boolean,
        override val pasteCount: Int = 0,
    ) : CopiedBlockPayload() {
        override val boundsLocal: WorldBounds
            get() = WorldBounds(
                left = block.x,
                top = block.y,
                right = block.x + block.width,
                bottom = block.y + block.height,
            )
    }

    data class Text(
        val block: TextBlock,
        override val sourcePageId: String,
        override val wasCut: Boolean,
        override val pasteCount: Int = 0,
    ) : CopiedBlockPayload() {
        override val boundsLocal: WorldBounds
            get() = WorldBounds(
                left = block.x,
                top = block.y,
                right = block.x + block.width,
                bottom = block.y + block.height,
            )
    }
}

/**
 * Process-scoped in-memory clipboard for [MathBlock] and [TextBlock] items, coordinated with
 * [StrokeClipboardStore] via [lastCopiedKind] so Paste always inserts the most recently
 * cut or copied element (strokes, formula, or text).
 */
object BlockClipboardStore {
    private val _payload = MutableStateFlow<CopiedBlockPayload?>(null)
    val payload: StateFlow<CopiedBlockPayload?> = _payload.asStateFlow()

    val current: CopiedBlockPayload?
        get() = _payload.value

    val hasContent: Boolean
        get() = _payload.value != null

    fun putMath(
        block: MathBlock,
        sourcePageId: String,
        wasCut: Boolean,
    ) {
        _payload.value = CopiedBlockPayload.Math(
            block = block,
            sourcePageId = sourcePageId,
            wasCut = wasCut,
            pasteCount = 0,
        )
        StrokeClipboardStore.markLastCopiedKind(ClipboardContentKind.MATH_BLOCK)
    }

    fun putText(
        block: TextBlock,
        sourcePageId: String,
        wasCut: Boolean,
    ) {
        _payload.value = CopiedBlockPayload.Text(
            block = block,
            sourcePageId = sourcePageId,
            wasCut = wasCut,
            pasteCount = 0,
        )
        StrokeClipboardStore.markLastCopiedKind(ClipboardContentKind.TEXT_BLOCK)
    }

    fun incrementPasteCount() {
        _payload.update { current ->
            when (current) {
                is CopiedBlockPayload.Math -> current.copy(pasteCount = current.pasteCount + 1)
                is CopiedBlockPayload.Text -> current.copy(pasteCount = current.pasteCount + 1)
                null -> null
            }
        }
    }

    fun clear() {
        _payload.value = null
    }
}

/**
 * Snapshot of vector ink strokes (and optionally lasso-selected math/text blocks) placed on the
 * in-app clipboard via Cut or Copy.
 */
data class CopiedStrokesPayload(
    val strokes: List<Stroke>,
    val boundsLocal: WorldBounds,
    val sourcePageId: String,
    val wasCut: Boolean,
    val pasteCount: Int = 0,
    val mathBlocks: List<MathBlock> = emptyList(),
    val textBlocks: List<TextBlock> = emptyList(),
) {
    val isNotEmpty: Boolean
        get() = strokes.isNotEmpty() || mathBlocks.isNotEmpty() || textBlocks.isNotEmpty()
}

/**
 * Process-scoped in-memory clipboard for vector [Stroke] selections so users can cut/copy
 * strokes on one page (or notebook) and paste them onto any page.
 */
object StrokeClipboardStore {
    private val _payload = MutableStateFlow<CopiedStrokesPayload?>(null)
    val payload: StateFlow<CopiedStrokesPayload?> = _payload.asStateFlow()

    private val _lastCopiedKind = MutableStateFlow<ClipboardContentKind?>(null)
    val lastCopiedKind: StateFlow<ClipboardContentKind?> = _lastCopiedKind.asStateFlow()

    val current: CopiedStrokesPayload?
        get() = _payload.value

    val hasContent: Boolean
        get() = _payload.value?.isNotEmpty == true

    val hasAnyContent: Boolean
        get() = hasContent || BlockClipboardStore.hasContent

    fun resolvedActiveKind(): ClipboardContentKind? {
        val preferred = _lastCopiedKind.value
        return when (preferred) {
            ClipboardContentKind.STROKES -> if (hasContent) ClipboardContentKind.STROKES else fallbackKind()
            ClipboardContentKind.MATH_BLOCK -> if (BlockClipboardStore.current is CopiedBlockPayload.Math) ClipboardContentKind.MATH_BLOCK else fallbackKind()
            ClipboardContentKind.TEXT_BLOCK -> if (BlockClipboardStore.current is CopiedBlockPayload.Text) ClipboardContentKind.TEXT_BLOCK else fallbackKind()
            null -> fallbackKind()
        }
    }

    private fun fallbackKind(): ClipboardContentKind? = when {
        hasContent -> ClipboardContentKind.STROKES
        BlockClipboardStore.current is CopiedBlockPayload.Math -> ClipboardContentKind.MATH_BLOCK
        BlockClipboardStore.current is CopiedBlockPayload.Text -> ClipboardContentKind.TEXT_BLOCK
        else -> null
    }

    internal fun markLastCopiedKind(kind: ClipboardContentKind) {
        _lastCopiedKind.value = kind
    }

    fun put(
        strokes: List<Stroke>,
        boundsLocal: WorldBounds,
        sourcePageId: String,
        wasCut: Boolean,
        mathBlocks: List<MathBlock> = emptyList(),
        textBlocks: List<TextBlock> = emptyList(),
    ) {
        if (strokes.isEmpty() && mathBlocks.isEmpty() && textBlocks.isEmpty()) return
        _payload.value = CopiedStrokesPayload(
            strokes = strokes,
            boundsLocal = boundsLocal,
            sourcePageId = sourcePageId,
            wasCut = wasCut,
            pasteCount = 0,
            mathBlocks = mathBlocks,
            textBlocks = textBlocks,
        )
        _lastCopiedKind.value = ClipboardContentKind.STROKES
    }

    fun incrementPasteCount() {
        _payload.update { current ->
            current?.copy(pasteCount = current.pasteCount + 1)
        }
    }

    fun clear() {
        _payload.value = null
        if (_lastCopiedKind.value == ClipboardContentKind.STROKES) {
            _lastCopiedKind.value = null
        }
    }
}

/**
 * Pure-Kotlin geometry calculations for placing pasted strokes cleanly inside a target page's
 * white sheet (`0..PAGE_WIDTH_WORLD` x `0..PAGE_HEIGHT_WORLD`).
 */
object StrokePastePlacement {
    const val PAGE_MARGIN_WORLD: Float = 16f
    const val CASCADE_OFFSET_WORLD: Float = 28f

    /**
     * Computes `(dx, dy)` in page-local coordinates to translate [sourceBounds] so its center
     * lands at [targetCenterLocal], clamped to remain inside the page sheet when it fits.
     */
    fun computeTranslationToCenter(
        sourceBounds: WorldBounds,
        targetCenterLocal: WorldPoint,
        pageWidth: Float = DocumentLayout.PAGE_WIDTH_WORLD,
        pageHeight: Float = DocumentLayout.PAGE_HEIGHT_WORLD,
        margin: Float = PAGE_MARGIN_WORLD,
    ): WorldPoint {
        val rawLeft = targetCenterLocal.x - sourceBounds.width * 0.5f
        val rawTop = targetCenterLocal.y - sourceBounds.height * 0.5f
        val clampedLeft = clampOrigin(rawLeft, sourceBounds.width, pageWidth, margin)
        val clampedTop = clampOrigin(rawTop, sourceBounds.height, pageHeight, margin)
        return WorldPoint(
            x = clampedLeft - sourceBounds.left,
            y = clampedTop - sourceBounds.top,
        )
    }

    /**
     * Computes `(dx, dy)` in page-local coordinates for an automatic Paste action (from the
     * floating action bar or toolbar):
     * - On the same page as the source (when [samePageVisible] is true):
     *   - First paste after a Cut lands at the original position (`0, 0`).
     *   - Copy pastes (and subsequent pastes after a Cut) cascade diagonally by
     *     [CASCADE_OFFSET_WORLD] while staying clamped within the page sheet.
     * - On another page (or when the source location is off-screen):
     *   - Centers the pasted strokes at [fallbackCenterLocal] (typically the visible viewport
     *     center on the target page).
     */
    fun computeAutoPasteTranslation(
        sourceBounds: WorldBounds,
        samePageVisible: Boolean,
        wasCut: Boolean,
        pasteCount: Int,
        fallbackCenterLocal: WorldPoint,
        pageWidth: Float = DocumentLayout.PAGE_WIDTH_WORLD,
        pageHeight: Float = DocumentLayout.PAGE_HEIGHT_WORLD,
        margin: Float = PAGE_MARGIN_WORLD,
    ): WorldPoint {
        if (!samePageVisible) {
            return computeTranslationToCenter(
                sourceBounds = sourceBounds,
                targetCenterLocal = fallbackCenterLocal,
                pageWidth = pageWidth,
                pageHeight = pageHeight,
                margin = margin,
            )
        }

        val stepMultiplier = if (wasCut) pasteCount else pasteCount + 1
        // Wrap cascade depth every 6 pastes so repeated pastes don't pin permanently at the corner
        val wrappedSteps = if (stepMultiplier <= 0) 0 else ((stepMultiplier - 1) % 6) + 1
        val desiredLeft = sourceBounds.left + wrappedSteps * CASCADE_OFFSET_WORLD
        val desiredTop = sourceBounds.top + wrappedSteps * CASCADE_OFFSET_WORLD
        val clampedLeft = clampOrigin(desiredLeft, sourceBounds.width, pageWidth, margin)
        val clampedTop = clampOrigin(desiredTop, sourceBounds.height, pageHeight, margin)
        return WorldPoint(
            x = clampedLeft - sourceBounds.left,
            y = clampedTop - sourceBounds.top,
        )
    }

    private fun clampOrigin(
        desiredOrigin: Float,
        span: Float,
        pageExtent: Float,
        margin: Float,
    ): Float {
        val maxOrigin = pageExtent - margin - span
        return if (maxOrigin < margin) {
            // Selection wider/taller than printable area: anchor nicely at the margin
            margin
        } else {
            desiredOrigin.coerceIn(margin, maxOrigin)
        }
    }
}
