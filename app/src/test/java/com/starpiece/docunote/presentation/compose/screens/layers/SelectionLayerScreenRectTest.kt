package com.starpiece.docunote.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.fixtures.RenderingFixtures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * T-P4 — [computeSelectionScreenRects] 좌표 산식 검증(리터럴 오라클).
 *
 * `PositionCalculatorImpl` 는 실 프로덕션 구현을 그대로 쓰되(변환 산식 재유도 금지 대상은
 * `ViewportManager` 의 cumulativeTop 산출부다), 기대 픽셀 값은 dpi 160 전제 하에서 미리 계산한
 * 상수로 고정한다 — `160 / 914_400`(EMU_PER_INCH) = pixelPerEMU, `emu * pixelPerEMU` = px.
 */
@RunWith(RobolectricTestRunner::class)
class SelectionLayerScreenRectTest : BaseTest() {

    private val positionCalculator = PositionCalculatorImpl(screenDensity = 1.0f)

    /** 1,000,000 EMU / 500,000 EMU 를 dpi 160 으로 미리 계산한 리터럴(허용 오차 0.01px). */
    private val rightPx = 174.97813f
    private val bottomPx = 87.48906f

    @Test
    fun `computeSelectionScreenRects converts single fragment on first page with zero pageTop`() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 2)
        val page1Viewport = PageViewport(page = document.pages[0], pageOriginContentPx = PointPx.ORIGIN)
        val fragment = SelectionFragment(
            pageId = document.pages[0].id,
            rects = listOf(RectEMU(left = 0L, top = 0L, right = 1_000_000L, bottom = 500_000L))
        )

        val result = computeSelectionScreenRects(
            fragments = listOf(fragment),
            pageViewports = listOf(page1Viewport),
            positionCalculator = positionCalculator
        )

        assertThat(result).hasSize(1)
        val rect = result.single()
        assertThat(rect.left).isWithin(0.01f).of(0f)
        assertThat(rect.top).isWithin(0.01f).of(0f)
        assertThat(rect.right).isWithin(0.01f).of(rightPx)
        assertThat(rect.bottom).isWithin(0.01f).of(bottomPx)
    }

    /**
     * 두 번째 page fragment 는 `pageOriginContentPx` 가산으로 `top`/`bottom` 이 그만큼 밀린다 —
     * 원점 가산 관측을 첫 page 결과와의 y 차이로 별도 단언한다.
     */
    @Test
    fun `computeSelectionScreenRects adds pageOriginContentPx for second page fragment`() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 2)
        val pageTop = 1000f
        val pageViewports = listOf(
            PageViewport(page = document.pages[0], pageOriginContentPx = PointPx.ORIGIN),
            PageViewport(page = document.pages[1], pageOriginContentPx = PointPx(0f, pageTop))
        )
        val sameRect = RectEMU(left = 0L, top = 0L, right = 1_000_000L, bottom = 500_000L)
        val fragmentOnPage1 = SelectionFragment(pageId = document.pages[0].id, rects = listOf(sameRect))
        val fragmentOnPage2 = SelectionFragment(pageId = document.pages[1].id, rects = listOf(sameRect))

        val result = computeSelectionScreenRects(
            fragments = listOf(fragmentOnPage1, fragmentOnPage2),
            pageViewports = pageViewports,
            positionCalculator = positionCalculator
        )

        assertThat(result).hasSize(2)
        val (rect1, rect2) = result

        // 리터럴: page1 은 pageTop=0 이므로 그대로, page2 는 top/bottom 에 pageTop 가산.
        assertThat(rect1.top).isWithin(0.01f).of(0f)
        assertThat(rect1.bottom).isWithin(0.01f).of(bottomPx)
        assertThat(rect2.top).isWithin(0.01f).of(pageTop)
        assertThat(rect2.bottom).isWithin(0.01f).of(bottomPx + pageTop)

        // pageTop 가산 관측 — 두 결과의 y 차이가 pageTop 과 일치.
        assertThat(rect2.top - rect1.top).isWithin(0.01f).of(pageTop)
        assertThat(rect2.bottom - rect1.bottom).isWithin(0.01f).of(pageTop)

        // left/right 는 page-local 좌표라 pageTop 가산 대상이 아님 — 두 결과가 동일
        // (원점 x 가 0 인 fixture 라 이 leg 는 y 전용 가산만 관측한다 — x 가산은 아래
        // `computeSelectionScreenRects adds pageOriginContentPx xy on all four edges` 가 별도로 봉인).
        assertThat(rect2.left).isWithin(0.01f).of(rect1.left)
        assertThat(rect2.right).isWithin(0.01f).of(rect1.right)
    }

    /**
     * 원점 x·y 가 모두 0 이 아니면(`PointPx(37f, 500f)`) 네 변 전부에 가산된다 — 스칼라 pageTop
     * 시절(top/bottom 만 가산)과의 축 구분을 봉인한다.
     */
    @Test
    fun `computeSelectionScreenRects adds pageOriginContentPx xy on all four edges`() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 1)
        val origin = PointPx(37f, 500f)
        val pageViewport = PageViewport(page = document.pages[0], pageOriginContentPx = origin)
        val fragment = SelectionFragment(
            pageId = document.pages[0].id,
            rects = listOf(RectEMU(left = 0L, top = 0L, right = 1_000_000L, bottom = 500_000L))
        )

        val result = computeSelectionScreenRects(
            fragments = listOf(fragment),
            pageViewports = listOf(pageViewport),
            positionCalculator = positionCalculator
        )

        assertThat(result).hasSize(1)
        val rect = result.single()
        assertThat(rect.left).isWithin(0.01f).of(37f)
        assertThat(rect.top).isWithin(0.01f).of(500f)
        assertThat(rect.right).isWithin(0.01f).of(rightPx + 37f)
        assertThat(rect.bottom).isWithin(0.01f).of(bottomPx + 500f)
    }

    @Test
    fun `computeSelectionScreenRects skips fragment whose pageId is not in pageViewports`() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 1)
        val page1Viewport = PageViewport(page = document.pages[0], pageOriginContentPx = PointPx.ORIGIN)
        val fragmentOffViewport = SelectionFragment(
            pageId = PageId.generate(), // pageViewports 에 없는 pageId
            rects = listOf(RectEMU(left = 0L, top = 0L, right = 1_000_000L, bottom = 500_000L))
        )

        val result = computeSelectionScreenRects(
            fragments = listOf(fragmentOffViewport),
            pageViewports = listOf(page1Viewport),
            positionCalculator = positionCalculator
        )

        assertThat(result).isEmpty()
    }

    @Test
    fun `computeSelectionScreenRects returns empty list for empty fragments`() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 1)
        val page1Viewport = PageViewport(page = document.pages[0], pageOriginContentPx = PointPx.ORIGIN)

        val result = computeSelectionScreenRects(
            fragments = emptyList(),
            pageViewports = listOf(page1Viewport),
            positionCalculator = positionCalculator
        )

        assertThat(result).isEmpty()
    }
}
