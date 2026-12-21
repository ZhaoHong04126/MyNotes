package com.example.mynotes.engine.elements

import com.example.mynotes.data.local.ElementBlockJsonCodec
import com.example.mynotes.domain.model.ElementBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ElementStrokeBinderTest {

    @Test
    fun findTopmostContainingElementIndexPrefersFrontmostElement() {
        val noteBottom = ElementBlock(
            id = "n1",
            assetId = "sticky_yellow",
            presetKey = BuiltinElementPresets.STICKY_YELLOW,
            x = 100f,
            y = 100f,
            width = 200f,
            height = 200f,
        )
        val noteTop = ElementBlock(
            id = "n2",
            assetId = "sticky_pink",
            presetKey = BuiltinElementPresets.STICKY_PINK,
            x = 200f,
            y = 150f,
            width = 200f,
            height = 200f,
        )
        val elements = listOf(noteBottom, noteTop)

        // Outside both
        assertEquals(-1, ElementStrokeBinder.findTopmostContainingElementIndex(elements, 40f, 40f))
        // Inside bottom only
        assertEquals(0, ElementStrokeBinder.findTopmostContainingElementIndex(elements, 140f, 140f))
        // Inside overlapping region -> frontmost (index 1)
        assertEquals(1, ElementStrokeBinder.findTopmostContainingElementIndex(elements, 250f, 200f))
        // Boundary check
        assertTrue(ElementStrokeBinder.isPointInsideElement(100f, 300f, noteBottom))
        assertFalse(ElementStrokeBinder.isPointInsideElement(99f, 300f, noteBottom))
    }

    @Test
    fun attachedIndicesFiltersOutOfBoundsEntriesSafely() {
        val note = ElementBlock(
            id = "n1",
            assetId = "sticky_yellow",
            x = 100f,
            y = 100f,
            width = 200f,
            height = 200f,
            attachedStrokeIndices = listOf(-1, 0, 2, 2, 5, 99),
        )
        assertEquals(setOf(0, 2, 5), ElementStrokeBinder.attachedIndicesFor(note, strokeCount = 6))
        assertEquals(setOf(0, 2), ElementStrokeBinder.attachedIndicesForElementId(listOf(note), "n1", strokeCount = 4))
        assertTrue(ElementStrokeBinder.attachedIndicesForElementId(listOf(note), "missing", strokeCount = 10).isEmpty())
    }

    @Test
    fun elementBlockJsonSupportsAttachedStrokeIndicesAndOldSchemaFallback() {
        val withAttached = listOf(
            ElementBlock(
                id = "el-1",
                assetId = "sticky_yellow",
                presetKey = BuiltinElementPresets.STICKY_YELLOW,
                x = 10f,
                y = 20f,
                width = 240f,
                height = 220f,
                attachedStrokeIndices = listOf(0, 2, 5),
            ),
        )
        val decoded = ElementBlockJsonCodec.decode(ElementBlockJsonCodec.encode(withAttached))
        assertEquals(listOf(0, 2, 5), decoded[0].attachedStrokeIndices)

        // Legacy JSON without attachedStrokeIndices key
        val legacyJson = """{"version":1,"blocks":[{"id":"el-old","assetId":"sticky_yellow","filePath":null,"presetKey":"sticky_yellow","x":10,"y":20,"width":240,"height":220,"rotation":0}]}"""
        val decodedLegacy = ElementBlockJsonCodec.decode(legacyJson)
        assertEquals(1, decodedLegacy.size)
        assertTrue(decodedLegacy[0].attachedStrokeIndices.isEmpty())
    }
}
