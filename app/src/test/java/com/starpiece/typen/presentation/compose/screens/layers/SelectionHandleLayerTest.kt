package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.document.SelectionFragment
import com.starpiece.typen.core.rendering.PageViewport
import com.starpiece.typen.core.rendering.testing.RenderingFixtures
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.presentation.compose.screens.model.selectionHandleDrawSpec
import com.starpiece.typen.domain.editor.SelectionEdge
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.starpiece.typen.document.Px

/**
 * [computeSelectionHandleCenters] 좌표 산식(리터럴 오라클) + [SelectionHandleLayer] 단독
 * 호스팅 가드.
 *
 * anchor 좌표는 [pxRect] 로 만든다 — dpi 72 에서 1 px = 12,700 EMU 이므로 입력 숫자가 곧 page-local
 * px 이고(float32 로 정확 — 10 · 20 · 30 · 50 · 100 px 를 재현 확인), 이 파일이 검증하는 것은 그 위의
 * anchor→중심 합성 산식 자체다.
 */
@RunWith(RobolectricTestRunner::class)
class SelectionHandleLayerTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** dpi 72 — 1 px = 914,400 EMU ÷ 72 = 12,700 EMU. */
    private val dpi = 72f

    /** page-local px 숫자를 dpi 72 의 EMU 사각형으로 — `(l, t, r, b)` px 가 그대로 환산 결과가 된다. */
    private fun pxRect(left: Long, top: Long, right: Long, bottom: Long): RectEMU =
        RectEMU(Emu(left * EMU_PER_PX), Emu(top * EMU_PER_PX), Emu(right * EMU_PER_PX), Emu(bottom * EMU_PER_PX))

    /**
     * 단일 page, rect `(10,20,50,30)` px([pxRect]) · pageTop=100 · sizePx=12.5(반지름
     * 6.25). 시작 anchor(좌하)=(10,30)→pageTop 가산(10,130)→중심 Start=(10−6.25,130+6.25).
     * 끝 anchor(우하)=(50,30)→(50,130)→중심 End=(50+6.25,130+6.25)(손계산).
     */
    @Test
    fun `computeSelectionHandleCenters converts anchor to content px center with pageTop offset`() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 1)
        val pageId = document.pages[0].id
        val fragment = SelectionFragment(pageId = pageId, rects = listOf(pxRect(10L, 20L, 50L, 30L)))
        val pageViewport = PageViewport(page = document.pages[0], pageOriginContentPx = PointPx(Px(0f), Px(100f)))

        val centers = computeSelectionHandleCenters(
            fragments = listOf(fragment),
            pageViewports = listOf(pageViewport),
            dpi = dpi,
            sizePx = Px(12.5f)
        )

        assertThat(centers).isNotNull()
        val start = requireNotNull(requireNotNull(centers).start)
        val end = requireNotNull(requireNotNull(centers).end)
        assertThat(start.x).isWithin(0.001f).of(3.75f)
        assertThat(start.y).isWithin(0.001f).of(136.25f)
        assertThat(end.x).isWithin(0.001f).of(56.25f)
        assertThat(end.y).isWithin(0.001f).of(136.25f)

        val startRadius = selectionHandleDrawSpec(start, SelectionEdge.Start, Px(12.5f)).radiusPx.value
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
        val fragment = SelectionFragment(pageId = pageId, rects = listOf(pxRect(10L, 20L, 50L, 30L)))
        val pageViewport = PageViewport(page = document.pages[0], pageOriginContentPx = PointPx(Px(37f), Px(100f)))

        val centers = computeSelectionHandleCenters(
            fragments = listOf(fragment),
            pageViewports = listOf(pageViewport),
            dpi = dpi,
            sizePx = Px(12.5f)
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
        val fragment = SelectionFragment(pageId = pageId, rects = listOf(pxRect(10L, 20L, 50L, 30L)))
        val pageViewport = PageViewport(page = document.pages[0], pageOriginContentPx = PointPx(Px(0f), Px(100f)))

        val scaled = selectionHandleDrawSpecs(
            fragments = listOf(fragment),
            pageViewports = listOf(pageViewport),
            dpi = dpi,
            handleSizePx = Px(25f),
            scale = 2f
        )
        val scaledStart = requireNotNull(scaled.start)
        val scaledEnd = requireNotNull(scaled.end)
        assertThat(scaledStart.radiusPx.value).isWithin(0.001f).of(6.25f)
        assertThat(scaledStart.circleCenter.x).isWithin(0.001f).of(3.75f)
        assertThat(scaledStart.circleCenter.y).isWithin(0.001f).of(136.25f)
        assertThat(scaledEnd.radiusPx.value).isWithin(0.001f).of(6.25f)
        assertThat(scaledEnd.circleCenter.x).isWithin(0.001f).of(56.25f)
        assertThat(scaledEnd.circleCenter.y).isWithin(0.001f).of(136.25f)

        // 대조 leg — scale=1 이면 나눗셈이 no-op 이라 반지름이 handleSizePx 그대로(12.5)다.
        val unscaled = selectionHandleDrawSpecs(
            fragments = listOf(fragment),
            pageViewports = listOf(pageViewport),
            dpi = dpi,
            handleSizePx = Px(25f),
            scale = 1f
        )
        val unscaledStart = requireNotNull(unscaled.start)
        val unscaledEnd = requireNotNull(unscaled.end)
        assertThat(unscaledStart.radiusPx.value).isWithin(0.001f).of(12.5f)
        assertThat(unscaledStart.circleCenter.x).isWithin(0.001f).of(-2.5f)
        assertThat(unscaledStart.circleCenter.y).isWithin(0.001f).of(142.5f)
        assertThat(unscaledEnd.radiusPx.value).isWithin(0.001f).of(12.5f)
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
            SelectionFragment(pageId = pageA, rects = listOf(pxRect(10L, 20L, 50L, 30L))),
            SelectionFragment(pageId = pageB, rects = listOf(pxRect(0L, 0L, 100L, 100L)))
        )
        val pageViewports = listOf(PageViewport(page = document.pages[0], pageOriginContentPx = PointPx.ORIGIN))

        val centers = computeSelectionHandleCenters(
            fragments = fragments,
            pageViewports = pageViewports,
            dpi = dpi,
            sizePx = Px(12.5f)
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
                dpi = dpi,
                scaleProvider = { 1f }
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(SelectionHandleLayerTestTags.HANDLE_CANVAS).assertExists()
    }
}

private const val EMU_PER_PX = 12_700L
