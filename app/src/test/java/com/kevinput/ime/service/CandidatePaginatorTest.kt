package com.kevinput.ime.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidatePaginatorTest {

    // Deterministic measurer: 20px per character
    private val fixedCharWidth: (String) -> Float = { text -> text.length * 20f }

    @Test
    fun packsOnlyWholeCandidatesThatFitWithinAvailableWidth() {
        val paginator = CandidatePaginator()
        val candidates = listOf("天气", "天启", "添气", "田七", "天齐", "甜气")
        // Each item: "Q.天气" = 4 chars * 20 = 80px + 20px extra = 100px
        // Available width = 350px -> fits 3 items (300px), 4th would be 400px > 350px
        val page1 = paginator.computePage(
            candidates = candidates,
            availableWidthPx = 350f,
            maxPerPage = 9,
            itemExtraWidthPx = 20f,
            prefixProvider = { i -> "${i + 1}." },
            measureTextPx = fixedCharWidth
        )

        assertEquals(0, page1.startIndex)
        assertEquals(listOf("天气", "天启", "添气"), page1.items)
        assertEquals(1, paginator.currentPageNumber())
    }

    @Test
    fun nextPageAndPrevPageUseExactHistoryStackWithZeroSkipOrDuplicate() {
        val paginator = CandidatePaginator()
        val candidates = listOf("一", "二", "三", "四字成语", "五字长短语", "六", "七")
        val prefix: (Int) -> String = { i -> "${i + 1}." }

        val p1 = paginator.computePage(candidates, 240f, 9, 10f, prefix, fixedCharWidth)
        // "1.一"=60+10=70, "2.二"=70, "3.三"=70 -> total 210 <= 240; "4.四字成语"=120+10=130 -> overflow!
        assertEquals(listOf("一", "二", "三"), p1.items)

        assertTrue(paginator.nextPage(candidates.size))
        val p2 = paginator.computePage(candidates, 240f, 9, 10f, prefix, fixedCharWidth)
        // Starts at index 3 ("四字成语"), never skips or repeats index 2
        assertEquals(3, p2.startIndex)
        assertEquals(listOf("四字成语"), p2.items)
        assertEquals(2, paginator.currentPageNumber())

        assertTrue(paginator.nextPage(candidates.size))
        val p3 = paginator.computePage(candidates, 240f, 9, 10f, prefix, fixedCharWidth)
        assertEquals(4, p3.startIndex)

        // Prev page pops back to exact startIndex 3, then 0
        assertTrue(paginator.prevPage())
        assertEquals(3, paginator.currentStartIndex)
        assertTrue(paginator.prevPage())
        assertEquals(0, paginator.currentStartIndex)
        assertFalse(paginator.prevPage())
    }

    @Test
    fun ultraLongCandidateIsCappedAt60PercentWidthAndNeverLoops() {
        val paginator = CandidatePaginator()
        val candidates = listOf("这是一个非常非常长不可能放进窄屏幕的超长候选词", "短")
        val page = paginator.computePage(
            candidates = candidates,
            availableWidthPx = 300f,
            maxPerPage = 9,
            itemExtraWidthPx = 10f,
            prefixProvider = { i -> "${i + 1}." },
            measureTextPx = fixedCharWidth
        )

        // First item capped at 300 * 0.6 = 180px, second item "2.短" = 70px -> 180+70=250 <= 300!
        assertEquals(180f, page.maxItemWidthPx, 0.01f)
        assertEquals(listOf("这是一个非常非常长不可能放进窄屏幕的超长候选词", "短"), page.items)
    }

    @Test
    fun alwaysPacksAtLeastOneCandidateEvenWhenNarrowerThanSingleItem() {
        val paginator = CandidatePaginator()
        val candidates = listOf("超长词", "次词")
        val page = paginator.computePage(
            candidates = candidates,
            availableWidthPx = 50f,
            maxPerPage = 9,
            itemExtraWidthPx = 20f,
            prefixProvider = { i -> "${i + 1}." },
            measureTextPx = fixedCharWidth
        )

        assertEquals(1, page.items.size)
        assertEquals("超长词", page.items.first())
    }
}
