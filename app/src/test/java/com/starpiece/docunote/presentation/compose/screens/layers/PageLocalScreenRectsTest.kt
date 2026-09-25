package com.starpiece.docunote.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.fixtures.RenderingFixtures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * [computePageLocalScreenRects] 좌표 산식 검증(리터럴 오라클) — [SelectionLayer] 가 쓰는 page
 * culling·`pageOriginContentPx` 가산 산식의 단일 소유처.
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
        val page1Viewport = PageViewport(page = document.pages[0], pageOriginContentPx = PointPx.ORIGIN)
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
     * 두 번째 page rect 는 `pageOriginContentPx` 가산으로 `top`/`bottom` 이 그만큼 밀린다 — pageTop
     * 가산 관측을 첫 page 결과와의 y 차이로 별도 단언한다.
     */
    @Test
    fun `adds pageOriginContentPx y for second page rects`() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 2)
        val pageTop = 1000f
        val pageViewports = listOf(
            PageViewport(page = document.pages[0], pageOriginContentPx = PointPx.ORIGIN),
            PageViewport(page = document.pages[1], pageOriginContentPx = PointPx(0f, pageTop))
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

        // left/right 는 page-local 좌표라 y 전용 pageTop 가산 대상이 아님 — 두 결과가 동일
        // (원점 x 가 0 인 fixture 라 이 leg 는 y 전용 가산만 관측한다 — x 가산은 아래
        // `adds pageOriginContentPx xy on all four edges` 가 별도로 봉인).
        assertThat(rect2.left).isWithin(0.01f).of(rect1.left)
        assertThat(rect2.right).isWithin(0.01f).of(rect1.right)
    }

    /**
     * 원점 x·y 가 모두 0 이 아니면(`PointPx(37f, 500f)`) 네 변(left/top/right/bottom) 전부에
     * 가산된다 — left/right 는 page 내부 좌표라 top/bottom 만 가산되던 구 산식(스칼라 pageTop)
     * 과의 축 구분을 봉인한다.
     */
    @Test
    fun `adds pageOriginContentPx xy on all four edges`() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 1)
        val origin = PointPx(37f, 500f)
        val pageViewport = PageViewport(page = document.pages[0], pageOriginContentPx = origin)
        val rect = RectEMU(left = 0L, top = 0L, right = 1_000_000L, bottom = 500_000L)

        val result = computePageLocalScreenRects(
            pageId = document.pages[0].id,
            rects = listOf(rect),
            pageViewports = listOf(pageViewport),
            positionCalculator = positionCalculator
        )

        assertThat(result).hasSize(1)
        val screenRect = result.single()
        assertThat(screenRect.left).isWithin(0.01f).of(37f)
        assertThat(screenRect.top).isWithin(0.01f).of(500f)
        assertThat(screenRect.right).isWithin(0.01f).of(rightPx + 37f)
        assertThat(screenRect.bottom).isWithin(0.01f).of(bottomPx + 500f)
    }

    @Test
    fun `returns empty list when pageId is not in pageViewports`() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 1)
        val page1Viewport = PageViewport(page = document.pages[0], pageOriginContentPx = PointPx.ORIGIN)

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
        val page1Viewport = PageViewport(page = document.pages[0], pageOriginContentPx = PointPx.ORIGIN)

        val result = computePageLocalScreenRects(
            pageId = document.pages[0].id,
            rects = emptyList(),
            pageViewports = listOf(page1Viewport),
            positionCalculator = positionCalculator
        )

        assertThat(result).isEmpty()
    }
}
