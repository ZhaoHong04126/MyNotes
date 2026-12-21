package com.example.mynotes.domain.model

/**
 * Type of reusable GoodNotes-style element stored in the offline Elements library.
 */
enum class ElementAssetType {
    IMAGE_FILE,
    VECTOR_PRESET,
}

/**
 * User-created custom collection/category for organizing reusable elements in both the Home
 * Elements Library and the Editor Elements popover (supports nested subcategories via [parentId]).
 */
data class ElementCollection(
    val id: String,
    val name: String,
    val parentId: String? = null,
)

/**
 * Cycle-safe tree helper for nested [ElementCollection] categories & subcategories.
 */
object ElementCollectionTree {
    data class TreeNode(
        val collection: ElementCollection,
        val depth: Int,
    )

    fun rootCollections(collections: List<ElementCollection>): List<ElementCollection> {
        val validIds = collections.map { it.id }.toSet()
        return collections.filter { it.parentId == null || it.parentId !in validIds || it.parentId == it.id }
    }

    fun childrenOf(collections: List<ElementCollection>, parentId: String): List<ElementCollection> =
        collections.filter { it.parentId == parentId && it.id != parentId }

    fun breadcrumbs(collections: List<ElementCollection>, collectionId: String): List<ElementCollection> {
        val byId = collections.associateBy { it.id }
        val chain = ArrayList<ElementCollection>()
        val seen = HashSet<String>()
        var cursor: String? = collectionId
        while (cursor != null && seen.add(cursor)) {
            val col = byId[cursor] ?: break
            chain.add(col)
            cursor = col.parentId
        }
        return chain.asReversed()
    }

    fun descendantIdsIncludingSelf(collections: List<ElementCollection>, rootId: String): Set<String> {
        val result = LinkedHashSet<String>()
        val childrenByParent = collections.groupBy { it.parentId }
        fun visit(id: String) {
            if (!result.add(id)) return
            childrenByParent[id].orEmpty().forEach { visit(it.id) }
        }
        visit(rootId)
        return result
    }

    fun flattenedTree(collections: List<ElementCollection>): List<TreeNode> {
        val validIds = collections.map { it.id }.toSet()
        val childrenByParent = collections.groupBy { col ->
            col.parentId?.takeIf { it in validIds && it != col.id }
        }
        val out = ArrayList<TreeNode>(collections.size)
        val visited = HashSet<String>()
        fun append(parentId: String?, depth: Int) {
            childrenByParent[parentId].orEmpty().forEach { col ->
                if (!visited.add(col.id)) return@forEach
                out.add(TreeNode(col, depth))
                append(col.id, depth + 1)
            }
        }
        append(null, 0)
        return out
    }
}

/**
 * Reusable asset stored in the offline Elements library (`recents`, `system`, `custom`,
 * or any user-created [ElementCollection.id]).
 */
data class ElementAsset(
    val id: String,
    val name: String,
    val collectionId: String,
    val type: ElementAssetType,
    val filePath: String? = null,
    val presetKey: String? = null,
    val defaultWidth: Float = 260f,
    val defaultHeight: Float = 260f,
    val subCollection: String? = null,
) {
    companion object {
        const val COLLECTION_RECENTS = "recents"
        const val COLLECTION_MATH = "math"
        const val COLLECTION_STICKERS = "stickers"
        const val COLLECTION_SYSTEM = "system"
        const val COLLECTION_CUSTOM = "custom"
    }
}

/**
 * Placed element instance on a note page in page-local A4 world coordinates (`0..1000 x 0..1414`),
 * persisted per page as `{pageId}.elements.json`.
 */
data class ElementBlock(
    val id: String,
    val assetId: String,
    val filePath: String? = null,
    val presetKey: String? = null,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotation: Float = 0f,
    val attachedStrokeIndices: List<Int> = emptyList(),
)
