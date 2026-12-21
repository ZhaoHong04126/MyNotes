package com.example.mynotes.data.local

import com.example.mynotes.domain.model.ElementAsset
import com.example.mynotes.domain.model.ElementAssetType
import com.example.mynotes.domain.model.ElementBlock
import com.example.mynotes.domain.model.ElementCollection
import com.example.mynotes.domain.model.ElementCollectionTree
import com.example.mynotes.engine.elements.BuiltinElementPresets
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ElementStorageAndPresetsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun elementBlockJsonRoundTripPreservesAllFields() {
        val original = listOf(
            ElementBlock(
                id = "el-1",
                assetId = "preset_math_axes_2d",
                filePath = null,
                presetKey = BuiltinElementPresets.MATH_AXES_2D,
                x = 120.5f,
                y = 240.25f,
                width = 300f,
                height = 300f,
                rotation = 0f,
            ),
            ElementBlock(
                id = "el-2",
                assetId = "custom_img",
                filePath = "/data/user/0/com.example.mynotes/files/elements/sticker \"1\".png",
                presetKey = null,
                x = 40f,
                y = 80f,
                width = 220f,
                height = 180f,
                rotation = 12.5f,
            ),
        )

        val encoded = ElementBlockJsonCodec.encode(original)
        val decoded = ElementBlockJsonCodec.decode(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun elementBlockFileStorageSavesLoadsAndDeletesAtomically() = runTest {
        val dir = tempFolder.newFolder("strokes")
        val storage = ElementBlockFileStorage(dir)
        val blocks = listOf(
            ElementBlock(
                id = "b-1",
                assetId = "preset_sticky_yellow",
                presetKey = BuiltinElementPresets.STICKY_YELLOW,
                x = 50f,
                y = 100f,
                width = 240f,
                height = 220f,
            ),
        )

        storage.saveElementBlocks("page-1", blocks)
        val loaded = storage.loadElementBlocks("page-1")
        assertEquals(blocks, loaded)

        storage.deleteElementBlocks("page-1")
        assertTrue(storage.loadElementBlocks("page-1").isEmpty())
    }

    @Test
    fun elementLibraryJsonRoundTripPreservesCustomAssetsAndRecents() {
        val assets = listOf(
            ElementAsset(
                id = "custom_1",
                name = "手繪公式框",
                collectionId = ElementAsset.COLLECTION_CUSTOM,
                type = ElementAssetType.IMAGE_FILE,
                filePath = "/files/elements/custom_1.png",
                presetKey = null,
                defaultWidth = 280f,
                defaultHeight = 140f,
            ),
        )
        val decodedAssets = ElementLibraryJsonCodec.decodeAssets(ElementLibraryJsonCodec.encodeAssets(assets))
        assertEquals(assets, decodedAssets)

        val recents = listOf("preset_math_axes_2d", "custom_1", "preset_sticky_yellow")
        val decodedRecents = ElementLibraryJsonCodec.decodeStringList(ElementLibraryJsonCodec.encodeStringList(recents))
        assertEquals(recents, decodedRecents)
    }

    @Test
    fun elementCollectionsJsonRoundTripPreservesUserCategories() {
        val collections = listOf(
            ElementCollection(id = "col_1", name = "物理圖表"),
            ElementCollection(id = "col_2", name = "力學", parentId = "col_1"),
            ElementCollection(id = "col_3", name = "印章 \"常用\"", parentId = "col_2"),
        )
        val encoded = ElementLibraryJsonCodec.encodeCollections(collections)
        val decoded = ElementLibraryJsonCodec.decodeCollections(encoded)
        assertEquals(collections, decoded)

        assertEquals(listOf("col_1"), ElementCollectionTree.rootCollections(decoded).map { it.id })
        assertEquals(listOf("col_2"), ElementCollectionTree.childrenOf(decoded, "col_1").map { it.id })
        assertEquals(listOf("col_1", "col_2", "col_3"), ElementCollectionTree.breadcrumbs(decoded, "col_3").map { it.id })
        assertEquals(setOf("col_1", "col_2", "col_3"), ElementCollectionTree.descendantIdsIncludingSelf(decoded, "col_1"))
        val flat = ElementCollectionTree.flattenedTree(decoded)
        assertEquals(listOf(0, 1, 2), flat.map { it.depth })
    }

    @Test
    fun builtinPresetsContainOnlyThreeStickyNotes() {
        assertTrue(BuiltinElementPresets.mathAssets.isEmpty())
        assertTrue(BuiltinElementPresets.stickerAssets.isEmpty())
        val systemKeys = BuiltinElementPresets.systemAssets.map { it.presetKey }.toSet()
        assertEquals(
            setOf(
                BuiltinElementPresets.STICKY_YELLOW,
                BuiltinElementPresets.STICKY_PINK,
                BuiltinElementPresets.STICKY_BLUE,
            ),
            systemKeys,
        )
        assertTrue(BuiltinElementPresets.systemAssets.all { it.collectionId == ElementAsset.COLLECTION_SYSTEM })
        assertTrue(BuiltinElementPresets.systemAssets.all { it.subCollection == "便條" })
        assertEquals(3, BuiltinElementPresets.all.size)
    }
}
