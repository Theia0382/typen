package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.presentation.compose.screens.model.selectionHandleDrawSpec
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.fixtures.RenderingFixtures
import com.starpiece.docunote.domain.editor.SelectionEdge
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * [computeSelectionHandleCenters] 좌표 산식(리터럴 오라클) + [SelectionHandleLayer] 단독
 * 호스팅 가드.
 *
 * anchor→중심 변환은 `positionCalculator` 항등 스텁(EMU 값을 그대로 pixel 로 반환)으로
 * isolate 한다 — 실 [com.starpiece.docunote.domain.layout.PositionCalculatorImpl] 의 DPI
 * 변환 산식과는 무관하게 이 파일이 검증하는 것은 anchor→중심 합성 산식 자체다.
 */
@RunWith(RobolectricTestRunner::class)
class SelectionHandleLayerTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val identityPositionCalculator = object : PositionCalculator {
        override fun documentToScreenPixel(emuX: Long, emuY: Long): PointPx = PointPx(emuX.toFloat(), emuY.toFloat())
        override fun documentToScreenRect(rect: RectEMU): RectPx =
            RectPx(rect.left.toFloat(), rect.top.toFloat(), rect.right.toFloat(), rect.bottom.toFloat())
    }

    /**
     * 단일 page, rect `(10,20,50,30)`(EMU 스케일 입력) · pageTop=100 · sizePx=12.5(반지름
     * 6.25). 시작 anchor(좌하)=(10,30)→pageTop 가산(10,130)→중심 Start=(10−6.25,130+6.25).
     * 끝 anchor(우하)=(50,30)→(50,130)→중심 End=(50+6.25,130+6.25)(손계산).
     */
    @Test
    fun `computeSelectionHandleCenters converts anchor to content px center with pageTop offset`() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 1)
        val pageId = document.pages[0].id
        val fragment = SelectionFragment(pageId = pageId, rects = listOf(RectEMU(10L, 20L, 50L, 30L)))
        val pageViewport = PageViewport(page = document.pages[0], pageOriginContentPx = PointPx(0f, 100f))

        val centers = computeSelectionHandleCenters(
            fragments = listOf(fragment),
            pageViewports = listOf(pageViewport),
            positionCalculator = identityPositionCalculator,
            sizePx = 12.5f
        )

        assertThat(centers).isNotNull()
        val start = requireNotNull(requireNotNull(centers).start)
        val end = requireNotNull(requireNotNull(centers).end)
        assertThat(start.x).isWithin(0.001f).of(3.75f)
        assertThat(start.y).isWithin(0.001f).of(136.25f)
        assertThat(end.x).isWithin(0.001f).of(56.25f)
        assertThat(end.y).isWithin(0.001f).of(136.25f)

        val startRadius = selectionHandleDrawSpec(start, SelectionEdge.Start, 12.5f).radiusPx
        assertThat(startRadius).isWithin(0.001f).of(6.25f)
    }

    /**
     * 원점 x 가 0 이 아니면(`PointPx(37f, 100f)`) 핸들 중심 X 에도 가산된다 — 스칼라 pageTop
     * 시절(Y 만 가산)과의 축 구분을 봉인한다. 같은 fixture(rect `(10,20,50,30)`) 에 원점만
     * 바꾼 leg — 시작 anchor(10,30)+원점(37,100)=(47,130)→중심 Start=(47−6.25,136.25),
     * 끝 anchor(50,30)+원점=(87,130)→중심 End=(87+6.25,136.25)(손계산).
     */
    @Test
    fun `computeSelectionHandleCenters adds page origin x to handle centers`() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 1)
        val pageId = document.pages[0].id
        val fragment = SelectionFragment(pageId = pageId, rects = listOf(RectEMU(10L, 20L, 50L, 30L)))
        val pageViewport = PageViewport(page = document.pages[0], pageOriginContentPx = PointPx(37f, 100f))

        val centers = computeSelectionHandleCenters(
            fragments = listOf(fragment),
            pageViewports = listOf(pageViewport),
            positionCalculator = identityPositionCalculator,
            sizePx = 12.5f
        )

        assertThat(centers).isNotNull()
        val start = requireNotNull(requireNotNull(centers).start)
        val end = requireNotNull(requireNotNull(centers).end)
        assertThat(start.x).isWithin(0.001f).of(40.75f)
        assertThat(start.y).isWithin(0.001f).of(136.25f)
        assertThat(end.x).isWithin(0.001f).of(93.25f)
        assertThat(end.y).isWithin(0.001f).of(136.25f)
    }

    /**
     * [selectionHandleDrawSpecs] 의 배율 역보정(`handleSizePx / scale`) 자체를 재는 leg —
     * 위 테스트와 같은 fixture(rect `(10,20,50,30)` · pageTop=100)에 `handleSizePx=25`·
     * `scale=2` 를 주면 실제 그릴 크기는 `25 / 2 = 12.5`(반지름 6.25)로 위 leg 와 같은 중심
     * 값에 수렴한다 — 이 나눗셈이 빠지면(`handleSizePx` 그대로 25 사용) 반지름이 12.5 가 되어
     * 이 값들과 어긋난다.
     */
    @Test
    fun `selectionHandleDrawSpecs divides handleSizePx by scale before computing draw specs`() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 1)
        val pageId = document.pages[0].id
        val fragment = SelectionFragment(pageId = pageId, rects = listOf(RectEMU(10L, 20L, 50L, 30L)))
        val pageViewport = PageViewport(page = document.pages[0], pageOriginContentPx = PointPx(0f, 100f))

        val scaled = selectionHandleDrawSpecs(
            fragments = listOf(fragment),
            pageViewports = listOf(pageViewport),
            positionCalculator = identityPositionCalculator,
            handleSizePx = 25f,
            scale = 2f
        )
        val scaledStart = requireNotNull(scaled.start)
        val scaledEnd = requireNotNull(scaled.end)
        assertThat(scaledStart.radiusPx).isWithin(0.001f).of(6.25f)
        assertThat(scaledStart.circleCenter.x).isWithin(0.001f).of(3.75f)
        assertThat(scaledStart.circleCenter.y).isWithin(0.001f).of(136.25f)
        assertThat(scaledEnd.radiusPx).isWithin(0.001f).of(6.25f)
        assertThat(scaledEnd.circleCenter.x).isWithin(0.001f).of(56.25f)
        assertThat(scaledEnd.circleCenter.y).isWithin(0.001f).of(136.25f)

        // 대조 leg — scale=1 이면 나눗셈이 no-op 이라 반지름이 handleSizePx 그대로(12.5)다.
        val unscaled = selectionHandleDrawSpecs(
            fragments = listOf(fragment),
            pageViewports = listOf(pageViewport),
            positionCalculator = identityPositionCalculator,
            handleSizePx = 25f,
            scale = 1f
        )
        val unscaledStart = requireNotNull(unscaled.start)
        val unscaledEnd = requireNotNull(unscaled.end)
        assertThat(unscaledStart.radiusPx).isWithin(0.001f).of(12.5f)
        assertThat(unscaledStart.circleCenter.x).isWithin(0.001f).of(-2.5f)
        assertThat(unscaledStart.circleCenter.y).isWithin(0.001f).of(142.5f)
        assertThat(unscaledEnd.radiusPx).isWithin(0.001f).of(12.5f)
        assertThat(unscaledEnd.circleCenter.x).isWithin(0.001f).of(62.5f)
        assertThat(unscaledEnd.circleCenter.y).isWithin(0.001f).of(142.5f)
    }

    /**
     * culling leg — 두 page 에 걸친 fragment 2개 중 마지막 page(`pB`)의 [PageViewport] 가
     * 없으면 끝 핸들 중심만 `null`(미표시). EMU anchor 는 `pB` 의 rect 우하단이며, 화면 px 로
     * 이미 변환된 목록의 "마지막 rect" 로 대체되지 않는다(culling 오지목 방지).
     */
    @Test
    fun `computeSelectionHandleCenters culls end handle when its page has no viewport`() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 2)
        val pageA = document.pages[0].id
        val pageB = document.pages[1].id
        val fragments = listOf(
            SelectionFragment(pageId = pageA, rects = listOf(RectEMU(10L, 20L, 50L, 30L))),
            SelectionFragment(pageId = pageB, rects = listOf(RectEMU(0L, 0L, 100L, 100L)))
        )
        val pageViewports = listOf(PageViewport(page = document.pages[0], pageOriginContentPx = PointPx.ORIGIN))

        val centers = computeSelectionHandleCenters(
            fragments = fragments,
            pageViewports = pageViewports,
            positionCalculator = identityPositionCalculator,
            sizePx = 12.5f
        )

        assertThat(centers).isNotNull()
        assertThat(requireNotNull(centers).start).isNotNull()
        assertThat(requireNotNull(centers).end).isNull()
    }

    /**
     * 단독 호스팅 — 선택이 비어 있어(fragments 0) 핸들이 하나도 그려지지 않는 프레임에도
     * [SelectionHandleLayerTestTags.HANDLE_CANVAS] 노드는 존재한다(Canvas 자체는 항상
     * placement 된다).
     */
    @Test
    fun `standalone hosting composes HANDLE_CANVAS node even when no handle is drawn`() {
        composeTestRule.setContent {
            SelectionHandleLayer(
                fragments = emptyList(),
                pageViewports = emptyList(),
                positionCalculator = identityPositionCalculator,
                scaleProvider = { 1f }
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(SelectionHandleLayerTestTags.HANDLE_CANVAS).assertExists()
    }
}
