package com.kevinput.ime.service

data class CandidatePageSlice(
    val startIndex: Int,
    val items: List<String>,
    val maxItemWidthPx: Float
)

/**
 * Pure-Kotlin dynamic width-based paginator and page history stack.
 * Computes the exact slice of whole candidates that fit inside [availableWidthPx]
 * so the right edge never clips half a word, while capping ultra-long words at 60% width.
 */
class CandidatePaginator {

    var currentStartIndex: Int = 0
        private set

    var currentPageSize: Int = 0
        private set

    private val pageStartStack = ArrayDeque<Int>()

    fun currentPageNumber(): Int = pageStartStack.size + 1

    fun hasPrevPage(): Boolean = pageStartStack.isNotEmpty()

    fun reset() {
        currentStartIndex = 0
        currentPageSize = 0
        pageStartStack.clear()
    }

    fun computePage(
        candidates: List<String>,
        availableWidthPx: Float,
        maxPerPage: Int,
        itemExtraWidthPx: Float,
        prefixProvider: (localIndex: Int) -> String,
        measureTextPx: (String) -> Float
    ): CandidatePageSlice {
        if (candidates.isEmpty() || currentStartIndex >= candidates.size) {
            currentPageSize = 0
            return CandidatePageSlice(currentStartIndex, emptyList(), availableWidthPx * MAX_ITEM_WIDTH_RATIO)
        }

        val safeAvailable = availableWidthPx.coerceAtLeast(1f)
        val maxItemWidth = (safeAvailable * MAX_ITEM_WIDTH_RATIO).coerceAtLeast(1f)
        val limit = minOf(maxPerPage.coerceAtLeast(1), candidates.size - currentStartIndex)

        val result = ArrayList<String>(limit)
        var usedWidth = 0f

        for (localIdx in 0 until limit) {
            val word = candidates[currentStartIndex + localIdx]
            val prefix = prefixProvider(localIdx)
            val measured = measureTextPx(prefix + word) + itemExtraWidthPx
            val itemWidth = minOf(measured, maxItemWidth)

            if (result.isNotEmpty() && usedWidth + itemWidth > safeAvailable) {
                break
            }
            result.add(word)
            usedWidth += itemWidth
        }

        currentPageSize = result.size
        return CandidatePageSlice(
            startIndex = currentStartIndex,
            items = result,
            maxItemWidthPx = maxItemWidth
        )
    }

    fun nextPage(totalCandidates: Int): Boolean {
        if (currentPageSize <= 0) return false
        val nextStart = currentStartIndex + currentPageSize
        if (nextStart >= totalCandidates) return false
        pageStartStack.addLast(currentStartIndex)
        currentStartIndex = nextStart
        return true
    }

    fun prevPage(): Boolean {
        if (pageStartStack.isEmpty()) return false
        currentStartIndex = pageStartStack.removeLast()
        return true
    }

    companion object {
        const val MAX_ITEM_WIDTH_RATIO = 0.6f
    }
}
