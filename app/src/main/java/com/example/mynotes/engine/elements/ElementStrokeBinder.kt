package com.example.mynotes.engine.elements

import androidx.ink.strokes.Stroke
import com.example.mynotes.domain.model.ElementBlock
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.LassoSelectionManager
import com.example.mynotes.engine.ink.PageStrokeClipper
import java.util.IdentityHashMap
import java.util.UUID

/**
 * Result of a unified mutation affecting both a page's [strokes] and its [elementBlocks].
 */
data class ElementStrokeMutationResult(
    val strokes: List<Stroke>,
    val elementBlocks: List<ElementBlock>,
    val targetElementId: String? = null,
)

/**
 * Keeps strokes written on top of a sticky note / diagram [ElementBlock] bound together as one
 * unified object across drawing, erasing, moving, resizing, duplicating, and deleting.
 */
object ElementStrokeBinder {

    /**
     * Returns the valid set of stroke indices attached to [element].
     */
    fun attachedIndicesFor(element: ElementBlock, strokeCount: Int): Set<Int> {
        if (element.attachedStrokeIndices.isEmpty() || strokeCount <= 0) return emptySet()
        return element.attachedStrokeIndices.filterTo(LinkedHashSet()) { it in 0 until strokeCount }
    }

    /**
     * Returns all valid stroke indices attached to the element with [elementId] in [elements].
     */
    fun attachedIndicesForElementId(
        elements: List<ElementBlock>,
        elementId: String?,
        strokeCount: Int,
    ): Set<Int> {
        if (elementId.isNullOrEmpty() || elements.isEmpty() || strokeCount <= 0) return emptySet()
        val element = elements.firstOrNull { it.id == elementId } ?: return emptySet()
        return attachedIndicesFor(element, strokeCount)
    }

    /**
     * Checks whether `(x, y)` in page-local coordinates falls inside [element] (with optional [padding]).
     */
    fun isPointInsideElement(
        x: Float,
        y: Float,
        element: ElementBlock,
        padding: Float = 0f,
    ): Boolean = x >= (element.x - padding) &&
        x <= (element.x + element.width + padding) &&
        y >= (element.y - padding) &&
        y <= (element.y + element.height + padding)

    /**
     * Returns the index of the topmost (last) element in [elements] whose bounds contain `(x, y)`,
     * or `-1` if none match.
     */
    fun findTopmostContainingElementIndex(
        elements: List<ElementBlock>,
        x: Float,
        y: Float,
        padding: Float = 0f,
    ): Int {
        for (elIdx in elements.indices.reversed()) {
            if (isPointInsideElement(x, y, elements[elIdx], padding)) {
                return elIdx
            }
        }
        return -1
    }

    /**
     * Checks whether a stroke's bounding box center falls inside [element] (with a small padding
     * so strokes touching the inner edge of a sticky note still attach cleanly).
     */
    fun isStrokeCenterInsideElement(
        stroke: Stroke,
        element: ElementBlock,
        padding: Float = 0f,
    ): Boolean {
        val box = stroke.shape.computeBoundingBox() ?: return false
        val cx = (box.xMin + box.xMax) * 0.5f
        val cy = (box.yMin + box.yMax) * 0.5f
        return isPointInsideElement(cx, cy, element, padding)
    }

    /**
     * Attaches each newly finished stroke in [newStrokes] (appended starting at [startIndex]) to
     * the topmost [ElementBlock] whose bounds contain that stroke's bounding-box center.
     */
    fun attachNewStrokes(
        elements: List<ElementBlock>,
        newStrokes: List<Stroke>,
        startIndex: Int,
    ): List<ElementBlock> {
        if (elements.isEmpty() || newStrokes.isEmpty()) return elements

        val additionsByElementIndex = HashMap<Int, MutableList<Int>>()
        newStrokes.forEachIndexed { offset, stroke ->
            val strokeIndex = startIndex + offset
            val box = stroke.shape.computeBoundingBox() ?: return@forEachIndexed
            val cx = (box.xMin + box.xMax) * 0.5f
            val cy = (box.yMin + box.yMax) * 0.5f
            val elIdx = findTopmostContainingElementIndex(elements, cx, cy)
            if (elIdx >= 0) {
                additionsByElementIndex.getOrPut(elIdx) { ArrayList() }.add(strokeIndex)
            }
        }
        if (additionsByElementIndex.isEmpty()) return elements

        return elements.mapIndexed { idx, el ->
            val added = additionsByElementIndex[idx] ?: return@mapIndexed el
            val merged = LinkedHashSet<Int>(el.attachedStrokeIndices.size + added.size)
            merged.addAll(el.attachedStrokeIndices)
            merged.addAll(added)
            el.copy(attachedStrokeIndices = merged.toList())
        }
    }

    /**
     * Remaps every element's `attachedStrokeIndices` after [oldStrokes] transforms into
     * [newStrokes] (e.g. after erasing, partial stroke splitting, or lasso edits).
     *
     * Uses object identity (`IdentityHashMap`) first so untouched strokes ALWAYS stay bound to
     * their original element, even if dragged over another element. Brand-new stroke pieces
     * (e.g. produced by partial erasing) re-bind to the topmost element that previously owned
     * strokes covering that center.
     */
    fun remapAfterStrokeListChange(
        oldStrokes: List<Stroke>,
        oldElements: List<ElementBlock>,
        newStrokes: List<Stroke>,
        allowRebindNewPieces: Boolean = true,
    ): List<ElementBlock> {
        if (oldElements.isEmpty()) return oldElements

        val elementIdByOldStroke = IdentityHashMap<Stroke, String>()
        val elementsWithBindings = LinkedHashSet<String>()
        for ([id, _, _, _, _, _, _, _, _, attachedStrokeIndices] in oldElements) {
            for (idx in attachedStrokeIndices) {
                val stroke = oldStrokes.getOrNull(idx) ?: continue
                elementIdByOldStroke[stroke] = id
                elementsWithBindings.add(id)
            }
        }
        if (elementIdByOldStroke.isEmpty()) return oldElements

        val newIndicesByElementId = HashMap<String, MutableList<Int>>()
        newStrokes.forEachIndexed { newIdx, stroke ->
            val exactOwnerId = elementIdByOldStroke[stroke]
            if (exactOwnerId != null) {
                newIndicesByElementId.getOrPut(exactOwnerId) { ArrayList() }.add(newIdx)
            } else if (allowRebindNewPieces) {
                // Only rebind split pieces to elements that actually had attached strokes before
                for (elIdx in oldElements.indices.reversed()) {
                    val el = oldElements[elIdx]
                    if (el.id in elementsWithBindings && isStrokeCenterInsideElement(stroke, el)) {
                        newIndicesByElementId.getOrPut(el.id) { ArrayList() }.add(newIdx)
                        break
                    }
                }
            }
        }

        return oldElements.map { el ->
            val updated = newIndicesByElementId[el.id].orEmpty()
            if (updated == el.attachedStrokeIndices) el else el.copy(attachedStrokeIndices = updated)
        }
    }

    /**
     * Moves [elementId] and all its attached strokes together by the exact same clamped `(dx, dy)`
     * so the element and its handwriting always stay locked 1:1.
     */
    fun moveElementAndAttachedStrokes(
        strokes: List<Stroke>,
        elements: List<ElementBlock>,
        elementId: String,
        targetLocalX: Float,
        targetLocalY: Float,
    ): ElementStrokeMutationResult? {
        val target = elements.firstOrNull { it.id == elementId } ?: return null
        val clampedX = targetLocalX.coerceIn(0f, (DocumentLayout.PAGE_WIDTH_WORLD - target.width).coerceAtLeast(0f))
        val clampedY = targetLocalY.coerceIn(0f, (DocumentLayout.PAGE_HEIGHT_WORLD - target.height).coerceAtLeast(0f))
        val dx = clampedX - target.x
        val dy = clampedY - target.y
        if (kotlin.math.abs(dx) < 0.5f && kotlin.math.abs(dy) < 0.5f) return null

        val attachedSet = attachedIndicesFor(target, strokes.size)
        val newStrokes = if (attachedSet.isEmpty()) {
            strokes
        } else {
            strokes.mapIndexed { idx, stroke ->
                if (idx in attachedSet) {
                    LassoSelectionManager.translateStroke(stroke, dx, dy)
                } else {
                    stroke
                }
            }
        }

        val newElements = elements.map { el ->
            if (el.id == elementId) {
                el.copy(x = clampedX, y = clampedY)
            } else {
                el
            }
        }
        return ElementStrokeMutationResult(
            strokes = newStrokes,
            elementBlocks = newElements,
            targetElementId = elementId,
        )
    }

    /**
     * Resizes [elementId] and all its attached strokes proportionally around `(anchorX, anchorY)`
     * by the exact same effective scale factor so ink stays perfectly aligned with the sticky note.
     */
    fun resizeElementAndAttachedStrokes(
        strokes: List<Stroke>,
        elements: List<ElementBlock>,
        elementId: String,
        anchorX: Float,
        anchorY: Float,
        requestedScale: Float,
    ): ElementStrokeMutationResult? {
        val target = elements.firstOrNull { it.id == elementId } ?: return null
        val safeScale = requestedScale.coerceIn(0.2f, 5f)
        val newW = (target.width * safeScale).coerceIn(40f, DocumentLayout.PAGE_WIDTH_WORLD)
        val newH = (target.height * safeScale).coerceIn(40f, DocumentLayout.PAGE_HEIGHT_WORLD)
        // Use the actual clamped width ratio as effective scale so strokes never diverge from card bounds
        val effectiveScale = if (target.width > 0f) newW / target.width else safeScale
        val rawX = anchorX + (target.x - anchorX) * effectiveScale
        val rawY = anchorY + (target.y - anchorY) * effectiveScale
        val clampedX = rawX.coerceIn(0f, (DocumentLayout.PAGE_WIDTH_WORLD - newW).coerceAtLeast(0f))
        val clampedY = rawY.coerceIn(0f, (DocumentLayout.PAGE_HEIGHT_WORLD - newH).coerceAtLeast(0f))
        val clampShiftX = clampedX - rawX
        val clampShiftY = clampedY - rawY

        val attachedSet = attachedIndicesFor(target, strokes.size)
        val newStrokes = if (attachedSet.isEmpty()) {
            strokes
        } else {
            strokes.mapIndexed { idx, stroke ->
                if (idx in attachedSet) {
                    val scaled = LassoSelectionManager.scaleStroke(stroke, anchorX, anchorY, effectiveScale)
                    if (clampShiftX != 0f || clampShiftY != 0f) {
                        LassoSelectionManager.translateStroke(scaled, clampShiftX, clampShiftY)
                    } else {
                        scaled
                    }
                } else {
                    stroke
                }
            }
        }

        val newElements = elements.map { el ->
            if (el.id == elementId) {
                el.copy(x = clampedX, y = clampedY, width = newW, height = newH)
            } else {
                el
            }
        }
        return ElementStrokeMutationResult(
            strokes = newStrokes,
            elementBlocks = newElements,
            targetElementId = elementId,
        )
    }

    /**
     * Duplicates [elementId] together with copies of all its attached strokes offset by `copyOffset`.
     */
    fun duplicateElementAndAttachedStrokes(
        strokes: List<Stroke>,
        elements: List<ElementBlock>,
        elementId: String,
        copyOffset: Float = 28f,
        idProvider: () -> String = { UUID.randomUUID().toString() },
    ): ElementStrokeMutationResult? {
        val target = elements.firstOrNull { it.id == elementId } ?: return null
        val newX = (target.x + copyOffset).coerceIn(0f, (DocumentLayout.PAGE_WIDTH_WORLD - target.width).coerceAtLeast(0f))
        val newY = (target.y + copyOffset).coerceIn(0f, (DocumentLayout.PAGE_HEIGHT_WORLD - target.height).coerceAtLeast(0f))
        val dx = newX - target.x
        val dy = newY - target.y

        val attachedSet = attachedIndicesFor(target, strokes.size)
        val newStrokes = ArrayList<Stroke>(strokes.size + attachedSet.size)
        newStrokes.addAll(strokes)
        val duplicatedIndices = ArrayList<Int>(attachedSet.size)

        for (idx in attachedSet) {
            val original = strokes.getOrNull(idx) ?: continue
            val copied = LassoSelectionManager.translateStroke(original, dx, dy)
            val trimmed = PageStrokeClipper.trimStrokeToPage(copied)
            for (piece in trimmed) {
                duplicatedIndices.add(newStrokes.size)
                newStrokes.add(piece)
            }
        }

        val duplicatedElement = target.copy(
            id = idProvider(),
            x = newX,
            y = newY,
            attachedStrokeIndices = duplicatedIndices,
        )
        return ElementStrokeMutationResult(
            strokes = newStrokes,
            elementBlocks = elements + duplicatedElement,
            targetElementId = duplicatedElement.id,
        )
    }

    /**
     * Deletes [elementId] along with all its attached strokes and accurately remaps every
     * remaining element's `attachedStrokeIndices`.
     */
    fun deleteElementAndAttachedStrokes(
        strokes: List<Stroke>,
        elements: List<ElementBlock>,
        elementId: String,
    ): ElementStrokeMutationResult? {
        val target = elements.firstOrNull { it.id == elementId } ?: return null
        val attachedSet = attachedIndicesFor(target, strokes.size)
        val remainingElements = elements.filterNot { it.id == elementId }
        if (attachedSet.isEmpty()) {
            return ElementStrokeMutationResult(
                strokes = strokes,
                elementBlocks = remainingElements,
                targetElementId = null,
            )
        }

        val newStrokes = strokes.filterIndexed { idx, _ -> idx !in attachedSet }
        val remappedElements = remapAfterStrokeListChange(
            oldStrokes = strokes,
            oldElements = remainingElements,
            newStrokes = newStrokes,
            allowRebindNewPieces = false,
        )
        return ElementStrokeMutationResult(
            strokes = newStrokes,
            elementBlocks = remappedElements,
            targetElementId = null,
        )
    }
}
