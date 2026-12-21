package com.example.mynotes.ui.editor

import com.example.mynotes.domain.model.TextBlock
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin grouping manager that links moved [TextBlock] units (individual CJK characters,
 * English words, or sentences) whenever they are placed on the same line next to or overlapping
 * other text blocks.
 *
 * - Individual blocks remain separate [TextBlock] entities under the hood so **Lasso** can still
 *   select and pull out a single character or word at any time.
 * - Blocks sharing a non-null [TextBlock.groupId] behave as a single unified block when **tapped**:
 *   pressing any member selects the entire group for unified moving, resizing, recoloring, copying,
 *   or deletion.
 */
object TextBlockGroupManager {

    private const val OVERLAP_TOLERANCE_WORLD = 6f
    private const val MIN_SAME_LINE_CENTER_DIFF_WORLD = 18f
    private const val MIN_HORIZONTAL_GAP_WORLD = 34f

    private data class InnerRect(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    ) {
        val height: Float get() = (bottom - top).coerceAtLeast(1f)
        val centerY: Float get() = (top + bottom) * 0.5f
    }

    private fun innerRect(block: TextBlock): InnerRect {
        val w = block.width.coerceAtLeast(1f)
        val h = block.height.coerceAtLeast(1f)
        val padH = min(TEXT_BLOCK_PAD_H_WORLD, w * 0.25f)
        val padV = min(TEXT_BLOCK_PAD_V_WORLD, h * 0.25f)
        val left = block.x + padH
        val top = block.y + padV
        val right = (block.x + w - padH).coerceAtLeast(left + 1f)
        val bottom = (block.y + h - padV).coerceAtLeast(top + 1f)
        return InnerRect(left = left, top = top, right = right, bottom = bottom)
    }

    /**
     * Returns true when [a] and [b] either directly overlap/touch OR sit on the same visual line
     * within a natural horizontal spacing gap (CJK kerning or English word spacing).
     */
    fun areAdjacentOrSameLine(a: TextBlock, b: TextBlock): Boolean {
        val ra = innerRect(a)
        val rb = innerRect(b)

        // Rule A: Direct overlap or touching within tolerance
        val overlapsX = ra.left <= rb.right + OVERLAP_TOLERANCE_WORLD &&
            rb.left <= ra.right + OVERLAP_TOLERANCE_WORLD
        val overlapsY = ra.top <= rb.bottom + OVERLAP_TOLERANCE_WORLD &&
            rb.top <= ra.bottom + OVERLAP_TOLERANCE_WORLD
        if (overlapsX && overlapsY) return true

        // Rule B: Same line & horizontally close
        val avgFont = (a.fontSize + b.fontSize) * 0.5f
        val overlapY = min(ra.bottom, rb.bottom) - max(ra.top, rb.top)
        val minHeight = min(ra.height, rb.height)
        val centerDiffY = abs(ra.centerY - rb.centerY)
        val isSameLine = overlapY >= minHeight * 0.4f ||
            centerDiffY <= max(avgFont * 0.55f, MIN_SAME_LINE_CENTER_DIFF_WORLD)
        if (!isSameLine) return false

        val gapX = max(0f, max(ra.left - rb.right, rb.left - ra.right))
        val maxGapX = max(avgFont * 1.1f, MIN_HORIZONTAL_GAP_WORLD)
        return gapX <= maxGapX
    }

    /**
     * Returns all [TextBlock]s belonging to the same group as [blockId].
     * If the block is ungrouped (`groupId == null`), returns a singleton list containing only it.
     */
    fun getGroupMembers(blocks: List<TextBlock>, blockId: String): List<TextBlock> {
        val target = blocks.firstOrNull { it.id == blockId } ?: return emptyList()
        val gid = target.groupId
        if (gid.isNullOrEmpty()) return listOf(target)
        val members = blocks.filter { it.groupId == gid }
        return if (members.isNotEmpty()) members else listOf(target)
    }

    /**
     * Updates `groupId` assignments after the blocks in [movedIds] have been repositioned:
     * 1. Collects every block transitively adjacent/same-line to any moved block (and any
     *    existing group mates of those neighbors).
     * 2. If the moved block(s) now touch or share a line with at least one other block, assigns
     *    all connected blocks a shared `groupId` (reusing an existing groupId when present).
     * 3. If the moved block(s) moved away into empty space, clears their `groupId` so they become
     *    standalone again (or keeps their internal group if multiple moved together).
     * 4. Cleans up any leftover singleton groups (a `groupId` held by only 1 block becomes `null`).
     */
    fun regroupAfterMove(
        blocks: List<TextBlock>,
        movedIds: Set<String>,
        newGroupIdProvider: () -> String,
    ): List<TextBlock> {
        if (blocks.isEmpty() || movedIds.isEmpty()) return blocks
        val validMovedIds = movedIds.filterTo(LinkedHashSet()) { id -> blocks.any { it.id == id } }
        if (validMovedIds.isEmpty()) return blocks

        val byId = blocks.associateBy { it.id }
        val affectedOldGroupIds = LinkedHashSet<String>()
        for (id in validMovedIds) {
            byId[id]?.groupId?.takeIf { it.isNotEmpty() }?.let(affectedOldGroupIds::add)
        }

        // Process each connected component formed by moved blocks independently so moving
        // two unrelated distant blocks together does not falsely group them.
        val visitedGlobal = LinkedHashSet<String>()
        val assignedGroupById = HashMap<String, String?>()

        for (seedId in validMovedIds) {
            if (seedId in visitedGlobal) continue
            val connectedIds = LinkedHashSet<String>()
            val queue = ArrayDeque<String>()
            connectedIds.add(seedId)
            queue.add(seedId)

            while (queue.isNotEmpty()) {
                val currentId = queue.removeFirst()
                val currentBlock = byId[currentId] ?: continue

                for (candidate in blocks) {
                    if (candidate.id in connectedIds || candidate.id in visitedGlobal) continue
                    if (areAdjacentOrSameLine(currentBlock, candidate)) {
                        connectedIds.add(candidate.id)
                        queue.add(candidate.id)
                        // Pull in any existing members of candidate's group (so moving into a grouped
                        // line merges with the entire line, not just the edge character).
                        val candGid = candidate.groupId
                        if (!candGid.isNullOrEmpty() && candGid !in affectedOldGroupIds) {
                            for (mate in blocks) {
                                if (mate.groupId == candGid &&
                                    mate.id !in visitedGlobal &&
                                    connectedIds.add(mate.id)
                                ) {
                                    queue.add(mate.id)
                                }
                            }
                        } else if (!candGid.isNullOrEmpty() && candidate.id !in validMovedIds) {
                            for (mate in blocks) {
                                if (mate.id !in validMovedIds &&
                                    mate.id !in visitedGlobal &&
                                    mate.groupId == candGid &&
                                    areAdjacentOrSameLine(candidate, mate) &&
                                    connectedIds.add(mate.id)
                                ) {
                                    queue.add(mate.id)
                                }
                            }
                        }
                    }
                }
            }

            visitedGlobal.addAll(connectedIds)

            val resolvedGroupId: String? = if (connectedIds.size < 2) {
                null
            } else {
                val neighborGid = connectedIds
                    .asSequence()
                    .filter { it !in validMovedIds }
                    .mapNotNull { byId[it]?.groupId?.takeIf(String::isNotEmpty) }
                    .firstOrNull()
                val movedGid = connectedIds
                    .asSequence()
                    .filter { it in validMovedIds }
                    .mapNotNull { byId[it]?.groupId?.takeIf(String::isNotEmpty) }
                    .firstOrNull()
                neighborGid ?: movedGid ?: newGroupIdProvider()
            }

            for (id in connectedIds) {
                assignedGroupById[id] = resolvedGroupId
            }
        }

        val updated = blocks.map { block ->
            if (block.id in assignedGroupById) {
                val nextGid = assignedGroupById[block.id]
                if (block.groupId == nextGid) block else block.copy(groupId = nextGid)
            } else {
                block
            }
        }

        return cleanupSingletonGroups(updated)
    }

    /**
     * Clears `groupId` on any block that is the sole remaining member of its group.
     */
    fun cleanupSingletonGroups(blocks: List<TextBlock>): List<TextBlock> {
        if (blocks.isEmpty()) return blocks
        val counts = HashMap<String, Int>()
        for (block in blocks) {
            val gid = block.groupId
            if (!gid.isNullOrEmpty()) {
                counts[gid] = (counts[gid] ?: 0) + 1
            }
        }
        var anyChanged = false
        val cleaned = blocks.map { block ->
            val gid = block.groupId
            if (!gid.isNullOrEmpty() && (counts[gid] ?: 0) <= 1) {
                anyChanged = true
                block.copy(groupId = null)
            } else {
                block
            }
        }
        return if (anyChanged) cleaned else blocks
    }

    /**
     * Clears `groupId` for all blocks whose ids are in [blockIds], then cleans up any leftover
     * singleton groups on the page.
     */
    fun ungroupBlocks(blocks: List<TextBlock>, blockIds: Set<String>): List<TextBlock> {
        if (blocks.isEmpty() || blockIds.isEmpty()) return blocks
        val ungrouped = blocks.map { block ->
            if (block.id in blockIds && block.groupId != null) {
                block.copy(groupId = null)
            } else {
                block
            }
        }
        return cleanupSingletonGroups(ungrouped)
    }

    /**
     * Returns true when [selectedIds] contains at least 2 blocks that share a non-null `groupId`.
     */
    fun hasGroupedSelection(blocks: List<TextBlock>, selectedIds: Set<String>): Boolean {
        if (selectedIds.size < 2) return false
        return blocks.any { it.id in selectedIds && !it.groupId.isNullOrEmpty() }
    }
}
