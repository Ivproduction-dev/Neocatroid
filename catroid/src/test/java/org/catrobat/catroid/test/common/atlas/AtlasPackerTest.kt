package org.catrobat.catroid.test.common.atlas

import org.catrobat.catroid.common.atlas.AtlasItem
import org.catrobat.catroid.common.atlas.AtlasPacker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AtlasPackerTest {

    @Test
    fun emptyInputProducesNothing() {
        val result = AtlasPacker(maxPageSize = 64, padding = 2).pack(emptyList())
        assertTrue(result.pages.isEmpty())
        assertTrue(result.unplaced.isEmpty())
        assertTrue(result.skipped.isEmpty())
    }

    @Test
    fun singleItemIsPlacedAtOrigin() {
        val result = AtlasPacker(maxPageSize = 64, padding = 2).pack(listOf(AtlasItem("a", 10, 10)))
        assertEquals(1, result.pages.size)
        val page = result.pages[0]
        assertEquals(64, page.width)
        assertEquals(12, page.height)
        assertEquals(0, page.slots.getValue("a").x)
        assertEquals(0, page.slots.getValue("a").y)
        assertEquals(10, page.slots.getValue("a").width)
        assertEquals(10, page.slots.getValue("a").height)
        assertTrue(result.unplaced.isEmpty())
    }

    @Test
    fun zeroAndNegativeSizesAreSkipped() {
        val items = listOf(
            AtlasItem("zeroW", 0, 10),
            AtlasItem("zeroH", 10, 0),
            AtlasItem("negative", -5, 10),
            AtlasItem("ok", 5, 5)
        )
        val result = AtlasPacker(maxPageSize = 64, padding = 0).pack(items)
        assertEquals(listOf("zeroW", "zeroH", "negative"), result.skipped)
        assertEquals(1, result.pages.size)
        assertTrue(result.pages[0].slots.containsKey("ok"))
        assertTrue(result.unplaced.isEmpty())
    }

    @Test
    fun itemBiggerThanPageIsUnplaced() {
        val result = AtlasPacker(maxPageSize = 64, padding = 2).pack(
            listOf(AtlasItem("huge", 100, 10), AtlasItem("small", 10, 10))
        )
        assertEquals(listOf("huge"), result.unplaced)
        assertEquals(1, result.pages.size)
        assertFalse(result.pages[0].slots.containsKey("huge"))
        assertTrue(result.pages[0].slots.containsKey("small"))
    }

    @Test
    fun itemExactlyPageSizeWithoutPaddingFits() {
        val result = AtlasPacker(maxPageSize = 12, padding = 0).pack(listOf(AtlasItem("exact", 12, 12)))
        assertEquals(1, result.pages.size)
        assertEquals(12, result.pages[0].height)
        assertTrue(result.unplaced.isEmpty())
    }

    @Test
    fun itemExactlyPageSizeWithPaddingDoesNotFit() {
        val result = AtlasPacker(maxPageSize = 12, padding = 2).pack(listOf(AtlasItem("exact", 12, 12)))
        assertTrue(result.pages.isEmpty())
        assertEquals(listOf("exact"), result.unplaced)
    }

    @Test
    fun paddingSeparatesItemsHorizontally() {
        val items = listOf(AtlasItem("a", 10, 10), AtlasItem("b", 10, 10))
        val result = AtlasPacker(maxPageSize = 64, padding = 2).pack(items)
        val page = result.pages[0]
        assertEquals(0, page.slots.getValue("a").x)
        assertEquals(12, page.slots.getValue("b").x)
        assertEquals(0, page.slots.getValue("b").y)
        assertEquals(12, page.height)
    }

    @Test
    fun identicalItemsDoNotOverlap() {
        val items = (0 until 3).map { AtlasItem("i$it", 10, 10) }
        val page = AtlasPacker(maxPageSize = 64, padding = 2).pack(items).pages[0]
        assertEquals(0, page.slots.getValue("i0").x)
        assertEquals(12, page.slots.getValue("i1").x)
        assertEquals(24, page.slots.getValue("i2").x)
        assertEquals(1, page.slots.values.map { it.y }.distinct().size)
    }

    @Test
    fun itemsRollOverToNewPageWhenRowAndPageAreFull() {
        val items = (0 until 5).map { AtlasItem("i$it", 10, 10) }
        val result = AtlasPacker(maxPageSize = 30, padding = 2).pack(items)
        assertEquals(2, result.pages.size)
        assertEquals(4, result.pages[0].slots.size)
        assertEquals(24, result.pages[0].height)
        assertEquals(1, result.pages[1].slots.size)
        assertTrue(result.unplaced.isEmpty())
    }

    @Test
    fun differentSizesFitTogether() {
        val items = listOf(
            AtlasItem("wide", 40, 5),
            AtlasItem("tall", 5, 40),
            AtlasItem("square", 10, 10)
        )
        val result = AtlasPacker(maxPageSize = 128, padding = 2).pack(items)
        assertEquals(1, result.pages.size)
        assertEquals(3, result.pages[0].slots.size)
        assertTrue(result.unplaced.isEmpty())
    }

    @Test
    fun canvasGrowthBeyondPageMovesLookToUnplaced() {
        val packer = AtlasPacker(maxPageSize = 64, padding = 2)
        val before = packer.pack(listOf(AtlasItem("look", 32, 32)))
        assertTrue(before.pages[0].slots.containsKey("look"))

        val after = packer.pack(listOf(AtlasItem("look", 80, 80)))
        assertTrue(after.pages.isEmpty())
        assertEquals(listOf("look"), after.unplaced)
    }

    @Test
    fun canvasShrinkRepacksIntoSmallerSlot() {
        val packer = AtlasPacker(maxPageSize = 64, padding = 2)
        val before = packer.pack(listOf(AtlasItem("look", 40, 40)))
        assertEquals(42, before.pages[0].height)

        val after = packer.pack(listOf(AtlasItem("look", 10, 10)))
        assertEquals(12, after.pages[0].height)
        assertEquals(10, after.pages[0].slots.getValue("look").width)
    }

    @Test
    fun slotsStayInsidePageBounds() {
        val random = Random(1234)
        val items = (0 until 300).map {
            AtlasItem("k$it", random.nextInt(1, 40), random.nextInt(1, 40))
        }
        val result = AtlasPacker(maxPageSize = 128, padding = 2).pack(items)
        assertTrue(result.pages.isNotEmpty())
        for (page in result.pages) {
            for (slot in page.slots.values) {
                assertTrue(slot.x >= 0)
                assertTrue(slot.y >= 0)
                assertTrue(slot.x + slot.width <= page.width)
                assertTrue(slot.y + slot.height <= page.height)
            }
        }
    }

    @Test
    fun slotsNeverOverlap() {
        val random = Random(99)
        val items = (0 until 400).map {
            AtlasItem("k$it", random.nextInt(1, 60), random.nextInt(1, 60))
        }
        val result = AtlasPacker(maxPageSize = 256, padding = 1).pack(items)
        for (page in result.pages) {
            val slots = page.slots.values.toList()
            for (i in slots.indices) {
                for (j in i + 1 until slots.size) {
                    val a = slots[i]
                    val b = slots[j]
                    val separated = a.x + a.width <= b.x ||
                        b.x + b.width <= a.x ||
                        a.y + a.height <= b.y ||
                        b.y + b.height <= a.y
                    assertTrue("Slots overlap: $a and $b", separated)
                }
            }
        }
    }

    @Test
    fun everyItemIsEitherPlacedOnceOrReported() {
        val random = Random(7)
        val items = (0 until 250).map {
            AtlasItem("k$it", random.nextInt(1, 200), random.nextInt(1, 200))
        }
        val result = AtlasPacker(maxPageSize = 128, padding = 2).pack(items)
        val placed = result.pages.flatMap { it.slots.keys }
        assertEquals(placed.size, placed.toSet().size)
        assertTrue(placed.toSet().intersect(result.unplaced.toSet()).isEmpty())
        assertEquals(items.size, placed.size + result.unplaced.size + result.skipped.size)
    }

    @Test
    fun packingIsDeterministicRegardlessOfInputOrder() {
        val items = (0 until 50).map { AtlasItem("k$it", 5 + it % 7, 5 + it % 5) }
        val sorted = AtlasPacker(maxPageSize = 128, padding = 2).pack(items)
        val shuffled = AtlasPacker(maxPageSize = 128, padding = 2).pack(items.shuffled(Random(42)))
        assertEquals(sorted.pages.size, shuffled.pages.size)
        assertEquals(
            sorted.pages.map { it.slots },
            shuffled.pages.map { it.slots }
        )
    }

    @Test
    fun pageHeightEqualsLowestSlotBottom() {
        val random = Random(5)
        val items = (0 until 120).map {
            AtlasItem("k$it", random.nextInt(1, 30), random.nextInt(1, 30))
        }
        val result = AtlasPacker(maxPageSize = 128, padding = 2).pack(items)
        for (page in result.pages) {
            val bottom = page.slots.values.maxOf { it.y + it.height }
            assertTrue(bottom <= page.height)
            assertTrue(page.height <= 128)
        }
    }
}
