package org.catrobat.catroid.common.atlas

data class AtlasItem(val key: String, val width: Int, val height: Int)

data class AtlasSlot(val x: Int, val y: Int, val width: Int, val height: Int)

data class AtlasPage(val width: Int, val height: Int, val slots: Map<String, AtlasSlot>)

data class AtlasResult(val pages: List<AtlasPage>, val unplaced: List<String>, val skipped: List<String>)

class AtlasPacker(
    private val maxPageSize: Int = 4096,
    private val padding: Int = 2
) {
    init {
        require(maxPageSize > 0) { "maxPageSize must be positive" }
        require(padding >= 0) { "padding must be non-negative" }
    }

    private class Row(val y: Int, val height: Int, var nextX: Int, val maxX: Int)

    private class PageBuilder(private val size: Int) {
        private val rows = mutableListOf<Row>()
        val slots = LinkedHashMap<String, AtlasSlot>()
        var usedHeight = 0
            private set

        fun place(key: String, width: Int, height: Int, slotWidth: Int, slotHeight: Int): Boolean {
            for (row in rows) {
                if (row.height >= slotHeight && row.nextX + slotWidth <= row.maxX) {
                    slots[key] = AtlasSlot(row.nextX, row.y, width, height)
                    row.nextX += slotWidth
                    return true
                }
            }
            if (usedHeight + slotHeight > size) {
                return false
            }
            val row = Row(usedHeight, slotHeight, slotWidth, size)
            slots[key] = AtlasSlot(0, row.y, width, height)
            rows += row
            usedHeight += slotHeight
            return true
        }

        fun toPage(): AtlasPage = AtlasPage(size, usedHeight, slots)
    }

    fun pack(items: List<AtlasItem>): AtlasResult {
        val skipped = mutableListOf<String>()
        val valid = mutableListOf<AtlasItem>()
        for (item in items) {
            if (item.width <= 0 || item.height <= 0) {
                skipped += item.key
            } else {
                valid += item
            }
        }
        val ordered = valid.sortedWith(
            compareByDescending<AtlasItem> { it.height }
                .thenByDescending { it.width }
                .thenBy { it.key }
        )
        val pages = mutableListOf<PageBuilder>()
        val unplaced = mutableListOf<String>()
        for (item in ordered) {
            val slotWidth = item.width + padding
            val slotHeight = item.height + padding
            if (slotWidth > maxPageSize || slotHeight > maxPageSize) {
                unplaced += item.key
                continue
            }
            var placed = false
            for (page in pages) {
                if (page.place(item.key, item.width, item.height, slotWidth, slotHeight)) {
                    placed = true
                    break
                }
            }
            if (!placed) {
                val page = PageBuilder(maxPageSize)
                if (page.place(item.key, item.width, item.height, slotWidth, slotHeight)) {
                    pages += page
                } else {
                    unplaced += item.key
                }
            }
        }
        return AtlasResult(pages.map { it.toPage() }, unplaced, skipped)
    }
}
