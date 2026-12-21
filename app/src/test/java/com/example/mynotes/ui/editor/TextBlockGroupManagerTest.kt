package com.example.mynotes.ui.editor

import com.example.mynotes.data.local.TextBlockJsonCodec
import com.example.mynotes.domain.model.TextBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextBlockGroupManagerTest {

    @Test
    fun areAdjacentOrSameLine_detectsSameLineCloseAndRejectsDistantOrDifferentLine() {
        val ni = TextBlock("a", "p1", "你", x = 100f, y = 200f, width = 58f, height = 58f, fontSize = 42f)
        val hao = TextBlock("b", "p1", "好", x = 144f, y = 202f, width = 58f, height = 58f, fontSize = 42f)
        val farRight = TextBlock("c", "p1", "遠", x = 420f, y = 200f, width = 58f, height = 58f, fontSize = 42f)
        val nextLine = TextBlock("d", "p1", "下", x = 100f, y = 320f, width = 58f, height = 58f, fontSize = 42f)
        val overlapping = TextBlock("e", "p1", "疊", x = 115f, y = 225f, width = 58f, height = 58f, fontSize = 42f)

        assertTrue(TextBlockGroupManager.areAdjacentOrSameLine(ni, hao))
        assertTrue(TextBlockGroupManager.areAdjacentOrSameLine(ni, overlapping))
        assertFalse(TextBlockGroupManager.areAdjacentOrSameLine(ni, farRight))
        assertFalse(TextBlockGroupManager.areAdjacentOrSameLine(ni, nextLine))
    }

    @Test
    fun regroupAfterMove_movingBlockNextToAnotherGroupsBothAndTransitiveLine() {
        val ni = TextBlock("1", "p1", "你", x = 100f, y = 200f, width = 58f, height = 58f, fontSize = 42f)
        val hao = TextBlock("2", "p1", "好", x = 144f, y = 200f, width = 58f, height = 58f, fontSize = 42f)
        // Moved "嗎" right beside "好" on the same line
        val ma = TextBlock("3", "p1", "嗎", x = 188f, y = 200f, width = 58f, height = 58f, fontSize = 42f)
        // Unrelated distant block stays ungrouped
        val other = TextBlock("4", "p1", "遠", x = 600f, y = 600f, width = 58f, height = 58f, fontSize = 42f)

        val result = TextBlockGroupManager.regroupAfterMove(
            blocks = listOf(ni, hao, ma, other),
            movedIds = setOf("3"),
            newGroupIdProvider = { "g1" },
        )
        val byId = result.associateBy { it.id }
        assertEquals("g1", byId["1"]?.groupId)
        assertEquals("g1", byId["2"]?.groupId)
        assertEquals("g1", byId["3"]?.groupId)
        assertNull(byId["4"]?.groupId)

        val members = TextBlockGroupManager.getGroupMembers(result, "1")
        assertEquals(listOf("1", "2", "3"), members.map { it.id })
    }

    @Test
    fun regroupAfterMove_movingOutToEmptySpaceDetachesAndCleansSingletonGroup() {
        val ni = TextBlock("1", "p1", "你", x = 100f, y = 200f, width = 58f, height = 58f, fontSize = 42f, groupId = "g1")
        // Moved "好" far away into empty space
        val hao = TextBlock("2", "p1", "好", x = 500f, y = 600f, width = 58f, height = 58f, fontSize = 42f, groupId = "g1")

        val result = TextBlockGroupManager.regroupAfterMove(
            blocks = listOf(ni, hao),
            movedIds = setOf("2"),
            newGroupIdProvider = { "g2" },
        )
        val byId = result.associateBy { it.id }
        assertNull(byId["1"]?.groupId)
        assertNull(byId["2"]?.groupId)
        assertEquals(1, TextBlockGroupManager.getGroupMembers(result, "1").size)
    }

    @Test
    fun regroupAfterMove_movingWordIntoExistingGroupedLineReusesExistingGroupId() {
        val ni = TextBlock("1", "p1", "你", x = 100f, y = 200f, width = 58f, height = 58f, fontSize = 42f, groupId = "grpA")
        val hao = TextBlock("2", "p1", "好", x = 144f, y = 200f, width = 58f, height = 58f, fontSize = 42f, groupId = "grpA")
        val world = TextBlock("3", "p1", "World", x = 210f, y = 200f, width = 120f, height = 58f, fontSize = 42f, groupId = null)

        val result = TextBlockGroupManager.regroupAfterMove(
            blocks = listOf(ni, hao, world),
            movedIds = setOf("3"),
            newGroupIdProvider = { "newGrp" },
        )
        assertEquals(setOf("grpA"), result.map { it.groupId }.toSet())
    }

    @Test
    fun regroupAfterMove_separatedMultiBlockMoveDoesNotFalselyGroupThem() {
        val a = TextBlock("1", "p1", "甲", x = 100f, y = 100f, width = 58f, height = 58f, fontSize = 42f)
        val b = TextBlock("2", "p1", "乙", x = 600f, y = 800f, width = 58f, height = 58f, fontSize = 42f)

        val result = TextBlockGroupManager.regroupAfterMove(
            blocks = listOf(a, b),
            movedIds = setOf("1", "2"),
            newGroupIdProvider = { "g1" },
        )
        assertNull(result[0].groupId)
        assertNull(result[1].groupId)
    }

    @Test
    fun ungroupBlocks_clearsGroupIdsForSelectedBlocksAndSingletons() {
        val blocks = listOf(
            TextBlock("1", "p1", "你", x = 100f, y = 200f, width = 58f, height = 58f, groupId = "g1"),
            TextBlock("2", "p1", "好", x = 144f, y = 200f, width = 58f, height = 58f, groupId = "g1"),
            TextBlock("3", "p1", "嗎", x = 188f, y = 200f, width = 58f, height = 58f, groupId = "g1"),
        )
        val result = TextBlockGroupManager.ungroupBlocks(blocks, setOf("1", "2"))
        assertTrue(result.all { it.groupId == null })
    }

    @Test
    fun jsonCodec_roundTripsOptionalGroupIdAndRemainsBackwardCompatible() {
        val grouped = TextBlock("1", "p1", "你", 10f, 20f, 50f, 50f, groupId = "grp-42")
        val standalone = TextBlock("2", "p1", "好", 60f, 20f, 50f, 50f, groupId = null)

        val encoded = TextBlockJsonCodec.encode(listOf(grouped, standalone))
        val decoded = TextBlockJsonCodec.decode(encoded, fallbackPageId = "p1")

        assertEquals(2, decoded.size)
        assertEquals("grp-42", decoded[0].groupId)
        assertNull(decoded[1].groupId)

        val legacyJson = """{"version":1,"blocks":[{"id":"old","pageId":"p1","text":"舊","x":10,"y":20,"width":50,"height":50,"fontSize":42,"color":-16777216}]}"""
        val legacyDecoded = TextBlockJsonCodec.decode(legacyJson, fallbackPageId = "p1")
        assertNotNull(legacyDecoded.single())
        assertNull(legacyDecoded.single().groupId)
    }
}
