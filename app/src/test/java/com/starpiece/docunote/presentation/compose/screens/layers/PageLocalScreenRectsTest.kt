package com.starpiece.docunote.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.fixtures.RenderingFixtures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * [computePageLocalScreenRects] 좌표 산식 검증(리터럴 오라클) — [SelectionLayer] 와
 * [RevealHighlightLayer] 가 공유하는 page culling·`pageTopContentPx` 가산 산식의 단일 소유처.
 *
 * `PositionCalculatorImpl` 는 실 프로덕션 구현을 그대로 쓰되, 기대 픽셀 값은 dpi 160 전제
 * 하에서 미리 계산한 상수로 고정한다 — `SelectionLayerScreenRectTest`(`computeSelectionScreenRects`
 * 가 본 함수로 위임하기 전부터 있던 동형 리터럴 오라클)와 같은 기하·리터럴을 쓴다.
 */
@RunWith(RobolectricTestRunner::class)
class PageLocalScreenRectsTest : BaseTest() {

    private val positionCalculator = PositionCalculatorImpl(screenDensity = 1.0f)

    /** 1,000,000 EMU / 500,000 EMU 를 dpi 160 으로 미리 계산한 리터럴(허용 오차 0.01px). */
    private val rightPx = 174.97813f
    private val bottomPx = 87.48906f

    @Test
    fun `converts rects on first page with zero pageTop`() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 2)
        val page1Viewport = PageViewport(page = document.pages[0], pageTopContentPx = 0f)
        val rect = RectEMU(left = 0L, top = 0L, right = 1_000_000L, bottom = 500_000L)

        val result = computePageLocalScreenRects(
            pageId = document.pages[0].id,
            rects = listOf(rect),
            pageViewports = listOf(page1Viewport),
            positionCalculator = positionCalculator
        )

        assertThat(result).hasSize(1)
        val screenRect = result.single()
        assertThat(screenRect.left).isWithin(0.01f).of(0f)
        assertThat(screenRect.top).isWithin(0.01f).of(0f)
        assertThat(screenRect.right).isWithin(0.01f).of(rightPx)
        assertThat(screenRect.bottom).isWithin(0.01f).of(bottomPx)
    }

    /**
     * 두 번째 page rect 는 `pageTopContentPx` 가산으로 `top`/`bottom` 이 그만큼 밀린다 — pageTop
     * 가산 관측을 첫 page 결과와의 y 차이로 별도 단언한다.
     */
    @Test
    fun `adds pageTopContentPx for second page rects`() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 2)
        val pageTop = 1000f
        val pageViewports = listOf(
            PageViewport(page = document.pages[0], pageTopContentPx = 0f),
            PageViewport(page = document.pages[1], pageTopContentPx = pageTop)
        )
        val sameRect = RectEMU(left = 0L, top = 0L, right = 1_000_000L, bottom = 500_000L)

        val resultPage1 = computePageLocalScreenRects(
            pageId = document.pages[0].id,
            rects = listOf(sameRect),
            pageViewports = pageViewports,
            positionCalculator = positionCalculator
        )
        val resultPage2 = computePageLocalScreenRects(
            pageId = document.pages[1].id,
            rects = listOf(sameRect),
            pageViewports = pageViewports,
            positionCalculator = positionCalculator
        )

        assertThat(resultPage1).hasSize(1)
        assertThat(resultPage2).hasSize(1)
        val rect1 = resultPage1.single()
        val rect2 = resultPage2.single()

        assertThat(rect1.top).isWithin(0.01f).of(0f)
        assertThat(rect1.bottom).isWithin(0.01f).of(bottomPx)
        assertThat(rect2.top).isWithin(0.01f).of(pageTop)
        assertThat(rect2.bottom).isWithin(0.01f).of(bottomPx + pageTop)

        // pageTop 가산 관측 — 두 결과의 y 차이가 pageTop 과 일치.
        assertThat(rect2.top - rect1.top).isWithin(0.01f).of(pageTop)
        assertThat(rect2.bottom - rect1.bottom).isWithin(0.01f).of(pageTop)

        // left/right 는 page-local 좌표라 pageTop 가산 대상이 아님 — 두 결과가 동일.
        assertThat(rect2.left).isWithin(0.01f).of(rect1.left)
        assertThat(rect2.right).isWithin(0.01f).of(rect1.right)
    }

    @Test
    fun `returns empty list when pageId is not in pageViewports`() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 1)
        val page1Viewport = PageViewport(page = document.pages[0], pageTopContentPx = 0f)

        val result = computePageLocalScreenRects(
            pageId = PageId.generate(), // pageViewports 에 없는 pageId
            rects = listOf(RectEMU(left = 0L, top = 0L, right = 1_000_000L, bottom = 500_000L)),
            pageViewports = listOf(page1Viewport),
            positionCalculator = positionCalculator
        )

        assertThat(result).isEmpty()
    }

    @Test
    fun `returns empty list for empty rects`() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 1)
        val page1Viewport = PageViewport(page = document.pages[0], pageTopContentPx = 0f)

        val result = computePageLocalScreenRects(
            pageId = document.pages[0].id,
            rects = emptyList(),
            pageViewports = listOf(page1Viewport),
            positionCalculator = positionCalculator
        )

        assertThat(result).isEmpty()
    }
}
