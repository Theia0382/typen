package com.starpiece.docunote.presentation.compose.screens

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [computeCurrentPageIndex] / [CurrentPageIndexCache] 소실 정책 축 가드 (renderer Spec §16.5,
 * D2=B). 순수 JVM — Android 의존 0. leg f/g 는 캐시 인스턴스의 `resolve` 를 시퀀스로 호출해
 * 보유 갱신(write-back)이 실 배선을 구동하는지 확인한다(replica 아님).
 */
class CurrentPageIndexMappingTest {

    /** [Document.createEmpty] 의 단일 [PermanentPage] 를 복제해 서로 다른 id 를 가진 페이지를 만든다. */
    private fun page(): PermanentPage {
        val base = Document.createEmpty().pages.first() as PermanentPage
        return PermanentPage(
            id = PageId.generate(),
            pageSettings = base.pageSettings,
            overlays = base.overlays,
            flow = base.flow,
            ephemeralPageIds = base.ephemeralPageIds
        )
    }

    private fun pagesOf(count: Int): List<Page> = List(count) { page() }

    @Test
    fun `leg a - currentPageId null resolves to 1`() {
        val pages = pagesOf(3)
        assertEquals(1, computeCurrentPageIndex(pages, null, lastValidIndex = 0))
    }

    @Test
    fun `leg b - found id resolves to flat index plus 1`() {
        val pages = pagesOf(3)
        val target = pages[1].id
        assertEquals(2, computeCurrentPageIndex(pages, target, lastValidIndex = 0))
    }

    @Test
    fun `leg c - not found with valid lastValidIndex retains it`() {
        val pages = pagesOf(3)
        val missing = PageId.generate()
        assertEquals(2, computeCurrentPageIndex(pages, missing, lastValidIndex = 2))
    }

    @Test
    fun `leg d - not found with lastValidIndex beyond page count clamps to page count`() {
        val pages = pagesOf(2)
        val missing = PageId.generate()
        assertEquals(2, computeCurrentPageIndex(pages, missing, lastValidIndex = 5))
    }

    @Test
    fun `leg e - not found with lastValidIndex 0 (first composition) resolves to 1`() {
        val pages = pagesOf(3)
        val missing = PageId.generate()
        assertEquals(1, computeCurrentPageIndex(pages, missing, lastValidIndex = 0))
    }

    @Test
    fun `leg f - cache retains last valid index across a skew replay`() {
        val cache = CurrentPageIndexCache()
        val pagesWithA = pagesOf(3)
        val idA = pagesWithA[2].id
        val n = cache.resolve(pagesWithA, idA)
        assertEquals(3, n)

        // 스큐 프레임 재현: 새 document (idA 부재, 페이지 수는 clamp 를 유발하지 않게 유지) ×
        // 구 currentPageId(idA) — Investigation §3.1 step 3.
        val pagesWithoutA = pagesOf(3)
        val result = cache.resolve(pagesWithoutA, idA)
        assertEquals(n, result)
    }

    @Test
    fun `leg g - resolve is idempotent for repeated identical arguments`() {
        val cache = CurrentPageIndexCache()
        val pages = pagesOf(3)
        cache.resolve(pages, pages[1].id) // lastValidIndex 시드 = 2

        val missing = PageId.generate()
        val first = cache.resolve(pages, missing)
        // 절대 기대값 고정 — 상대 비교만 두면 미발견 분기가 항상 상수 1 을 돌려주는 회귀에서도
        //   두 호출이 같아 GREEN 이 된다.
        assertEquals(2, first)
        val second = cache.resolve(pages, missing)
        assertEquals(first, second)
    }
}
