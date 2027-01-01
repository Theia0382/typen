package com.starpiece.typen.application.viewmodel

import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.PointEMU
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt

/**
 * [HandwritingViewModel] 손글씨 생성(creation) owner SSoT 단위 가드 — 획 시작이 각인한 owner 가 확정 dispatch 의 대상이다.
 *
 * # 검증 축
 *
 * [HandwritingViewModel.startLiveStroke] 이 각인한 owner([LiveStrokeState.ownerPageId])만이
 * [HandwritingViewModel.endLiveStroke] 의 [EditorCommand.AddOverlay] dispatch target 으로 흐름을
 * 봉인한다. [com.starpiece.typen.presentation.compose.screens.layers.ElementCreationAttributionTest]
 * 가 실 `EditorInputLayer` pointer pump 로 "owner=band 각인" 원천을 봉인하는 것과 달리, 본 test 는
 * owner 를 시작에서 각인하고 확정에서는 page 인자를 받지 않는 구조가 만드는 seam — "각인된 상태 owner 가 커밋 dispatch 까지 실제로
 * 흐르는가" — 을 ViewModel 단위로 봉인한다. [ShapeViewModelCommitOwnerTest] 의 도형 축 대칭.
 *
 * 같은 ViewModel 이 보유한 두 번째 진행 중 상태 — ERASER 시각 커서([EraserCursorState]) — 의 상태
 * 전이(update / clear) 도 본 test 가 다룬다. 각인 seam(EditorInputLayer)과 draw 본체
 * seam([com.starpiece.typen.presentation.compose.screens.layers.drawEraserCursorContent])
 * 사이의 상태 보유 계층이라, 이 전이가 봉인되지 않으면 두 끝만 검증되고 가운데가 비게 된다.
 *
 * 점 누적도 본 test 가 다룬다 — [HandwritingViewModel.continueLiveStroke] 가 점마다 목록 전체를 복사하지 않고
 * (점 100,000 개 규모 · 시간 제한), 이미 내보낸 상태의 점 목록이 뒤의 덧붙임에 바뀌지 않는다.
 *
 * # 비검증 영역
 *
 * [HandwritingViewModelEraserTest] 가 다루는 eraseStrokeElementsAt path(교차 판정 + RemoveOverlay
 * dispatch)는 본 test 영역 밖 — stroke 생성 path(startLiveStroke / continueLiveStroke /
 * endLiveStroke / cancelLiveStroke → AddOverlay)와 ERASER 커서 상태 전이만 다룬다. 커서가 실제
 * 화면에 그려지는 draw 축은
 * [com.starpiece.typen.presentation.compose.screens.layers.ElementLayerOwnerPageTopRenderTest]
 * 소관이다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HandwritingViewModelLiveStrokeTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private lateinit var handwritingViewModel: HandwritingViewModel

    private val pageId: PageId = PageId.generate()

    @Before
    fun setUp() {
        // viewModelScope (Dispatchers.Main) → UnconfinedTestDispatcher 로 교체.
        Dispatchers.setMain(UnconfinedTestDispatcher())

        editorViewModel = mockk(relaxed = true)
        documentFlow = MutableStateFlow(emptyDocument())
        every { editorViewModel.document } returns documentFlow.asStateFlow()
        // 획 원본은 테스트 공용 저장소에서 찾고 고정한다.
        every { editorViewModel.bodies } returns TestBodies.store
        every { editorViewModel.bodyPinning } returns TestBodies.store

        handwritingViewModel = HandwritingViewModel(editorViewModel)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * startLiveStroke(ownerPageId, …) 으로 각인한 owner 가 endLiveStroke() 의 AddOverlay dispatch
     * target 으로 그대로 흐른다 — targetPageId 인자 없는 endLiveStroke 이 각인된 상태만을 소비함을
     * 봉인한다.
     */
    @Test
    fun `startLiveStroke 각인 owner 로 endLiveStroke 이 AddOverlay dispatch`() {
        val ownerPageId = PageId.generate()

        handwritingViewModel.startLiveStroke(ownerPageId, strokePoint(0L, 0L))
        handwritingViewModel.continueLiveStroke(strokePoint(100L, 100L))

        val captured = slot<EditorCommand.AddOverlay>()
        every { editorViewModel.dispatch(capture(captured)) } returns Unit

        val element = handwritingViewModel.endLiveStroke(
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = Pt(2.0f)
        )

        verify(exactly = 1) { editorViewModel.dispatch(match { it is EditorCommand.AddOverlay }) }
        assertEquals(EditorCommand.AddOverlay.Target.Page(ownerPageId), captured.captured.target)
        assertEquals(element, captured.captured.element)
        // 종료 후 상태 reset.
        assertNull(handwritingViewModel.liveStroke.value)
    }

    /**
     * 두 번 연속 그리기(owner 가 다른 page 로 바뀌는 시나리오) — 매 endLiveStroke 이 그 회차의
     * startLiveStroke 각인값만을 소비하고 이전 각인값이 잔존하지 않음을 봉인한다.
     */
    @Test
    fun `연속 그리기 — 각 endLiveStroke 은 직전 startLiveStroke 각인값만 소비`() {
        val firstOwner = PageId.generate()
        val secondOwner = PageId.generate()

        val captured = mutableListOf<EditorCommand.AddOverlay>()
        every { editorViewModel.dispatch(match { it is EditorCommand.AddOverlay }) } answers {
            captured.add(firstArg<EditorCommand.AddOverlay>())
        }

        handwritingViewModel.startLiveStroke(firstOwner, strokePoint(0L, 0L))
        handwritingViewModel.continueLiveStroke(strokePoint(100L, 100L))
        handwritingViewModel.endLiveStroke(PenType.PEN, 0xFF000000.toInt(), Pt(2.0f))

        handwritingViewModel.startLiveStroke(secondOwner, strokePoint(0L, 0L))
        handwritingViewModel.continueLiveStroke(strokePoint(100L, 100L))
        handwritingViewModel.endLiveStroke(PenType.PEN, 0xFF000000.toInt(), Pt(2.0f))

        assertEquals(2, captured.size)
        assertEquals(EditorCommand.AddOverlay.Target.Page(firstOwner), captured[0].target)
        assertEquals(EditorCommand.AddOverlay.Target.Page(secondOwner), captured[1].target)
    }

    /**
     * startLiveStroke 없이 endLiveStroke() 호출 시 dispatch 0 — 상태 null 이면 no-op(현행 보존).
     */
    @Test
    fun `startLiveStroke 없이 endLiveStroke 호출 시 dispatch 0`() {
        val element = handwritingViewModel.endLiveStroke(PenType.PEN, 0xFF000000.toInt(), Pt(2.0f))

        verify(exactly = 0) { editorViewModel.dispatch(match { it is EditorCommand.AddOverlay }) }
        assertNull(element)
    }

    /**
     * cancelLiveStroke 후 endLiveStroke 은 상태가 이미 null 이므로 dispatch 0 + null 반환.
     */
    @Test
    fun `cancelLiveStroke 후 endLiveStroke 은 null 반환`() {
        handwritingViewModel.startLiveStroke(PageId.generate(), strokePoint(0L, 0L))
        handwritingViewModel.continueLiveStroke(strokePoint(100L, 100L))
        handwritingViewModel.cancelLiveStroke()

        val element = handwritingViewModel.endLiveStroke(PenType.PEN, 0xFF000000.toInt(), Pt(2.0f))

        verify(exactly = 0) { editorViewModel.dispatch(match { it is EditorCommand.AddOverlay }) }
        assertNull(element)
        assertNull(handwritingViewModel.liveStroke.value)
    }

    /**
     * point 수(2) 미만인 채 endLiveStroke 호출 시 무효 stroke 로 폐기 — dispatch 0 + 상태 reset.
     */
    @Test
    fun `point 1개 stroke 는 endLiveStroke 시 폐기`() {
        handwritingViewModel.startLiveStroke(PageId.generate(), strokePoint(0L, 0L))

        val element = handwritingViewModel.endLiveStroke(PenType.PEN, 0xFF000000.toInt(), Pt(2.0f))

        verify(exactly = 0) { editorViewModel.dispatch(match { it is EditorCommand.AddOverlay }) }
        assertNull(element)
        assertNull(handwritingViewModel.liveStroke.value)
    }

    /**
     * startLiveStroke 없는 continueLiveStroke 는 no-op — owner 없는 point 축적이 상태 null 유지로
     * 구조적으로 불가능함을 봉인한다(HandwritingViewModel.kt continueLiveStroke KDoc 계약).
     */
    @Test
    fun `startLiveStroke 없이 continueLiveStroke 호출 시 no-op`() {
        handwritingViewModel.continueLiveStroke(strokePoint(0L, 0L))

        assertNull(handwritingViewModel.liveStroke.value)
    }

    // ========================================
    // ERASER 시각 커서 상태 전이 (시각 커서가 실제 지우기와 같은 값을 쓰는 계약의 ViewModel 단위 seam)
    // ========================================

    /**
     * [HandwritingViewModel.updateEraserCursor] 가 인자 3항(owner / center / radiusEmu)을 변형 없이
     * [EraserCursorState] 로 각인하고, drag 다음 프레임 재호출 시 3항 전부가 새 값으로 대체됨을
     * 봉인한다. 특히 `radiusEmu` 는 caller 가 [HandwritingViewModel.eraseStrokeElementsAt] 에 넘긴
     * 바로 그 값이므로, 여기서 재계산·보정이 끼어들면 "시각 원 = 실제 히트 범위" SSoT 가 깨진다.
     */
    @Test
    fun `updateEraserCursor 는 인자 3항을 그대로 각인하고 재호출 시 전량 갱신`() {
        assertNull(handwritingViewModel.eraserCursor.value)

        val firstOwner = PageId.generate()
        handwritingViewModel.updateEraserCursor(
            ownerPageId = firstOwner,
            center = PointEMU(Emu(500_000L), Emu(300_000L)),
            radiusEmu = Emu(101_600L)
        )

        val first = handwritingViewModel.eraserCursor.value
        assertNotNull(first)
        assertEquals(firstOwner, first!!.ownerPageId)
        assertEquals(PointEMU(Emu(500_000L), Emu(300_000L)), first.center)
        assertEquals(Emu(101_600L), first.radiusEmu)

        // drag 다음 프레임 — owner / center / radius 전부 새 값으로 대체(이전 값 잔존 0).
        val secondOwner = PageId.generate()
        handwritingViewModel.updateEraserCursor(
            ownerPageId = secondOwner,
            center = PointEMU(Emu(700_000L), Emu(900_000L)),
            radiusEmu = Emu(203_200L)
        )

        val second = handwritingViewModel.eraserCursor.value
        assertNotNull(second)
        assertEquals(secondOwner, second!!.ownerPageId)
        assertEquals(PointEMU(Emu(700_000L), Emu(900_000L)), second.center)
        assertEquals(Emu(203_200L), second.radiusEmu)
    }

    /**
     * [HandwritingViewModel.clearEraserCursor] 가 커서만 `null` 로 되돌리고 진행 중
     * [LiveStrokeState] 수명에 간섭하지 않음을 봉인한다 — 두 상태는 독립 수명이라는
     * [EraserCursorState] KDoc 계약의 양방향 가드다(커서 숨김이 stroke 를 지우지 않고, stroke 취소가
     * 커서를 되살리지 않는다).
     */
    @Test
    fun `clearEraserCursor 는 커서만 null 로 되돌리고 liveStroke 수명과 독립`() {
        handwritingViewModel.startLiveStroke(PageId.generate(), strokePoint(0L, 0L))
        handwritingViewModel.updateEraserCursor(PageId.generate(), PointEMU(Emu(0L), Emu(0L)), Emu(101_600L))
        assertNotNull(handwritingViewModel.eraserCursor.value)

        handwritingViewModel.clearEraserCursor()

        assertNull(handwritingViewModel.eraserCursor.value)
        assertNotNull(handwritingViewModel.liveStroke.value)

        // 역방향 — stroke 취소가 커서를 되살리거나 지우지 않는다.
        handwritingViewModel.updateEraserCursor(PageId.generate(), PointEMU(Emu(0L), Emu(0L)), Emu(101_600L))
        handwritingViewModel.cancelLiveStroke()

        assertNull(handwritingViewModel.liveStroke.value)
        assertNotNull(handwritingViewModel.eraserCursor.value)
    }

    // ========================================
    // 놓음 횟수 · 거둠 — IME 세션 비활성 계기의 원천
    // ========================================

    // 획 놓음(strokeReleases)은 진행 중 획의 확정(폐기 포함) · 취소에서만 1 늘고, 판정이 그리기가 아니라고 정해 거둔 획은
    //   늘리지 않는다. 지우개 커서 소멸(eraserReleases)은 보이던 커서가 사라질 때만 늘고 거둔 커서는 늘리지 않는다.

    @Test
    fun `획을 확정하면 놓음이 1 늘어난다`() {
        handwritingViewModel.startLiveStroke(pageId, strokePoint(0L, 0L))
        handwritingViewModel.continueLiveStroke(strokePoint(10L, 10L))

        handwritingViewModel.endLiveStroke(PenType.PEN, color = 0, baseWidth = Pt(2f))

        assertEquals(1L, handwritingViewModel.strokeReleases.value)
    }

    @Test
    fun `점이 모자라 폐기된 획도 놓음이 1 늘어난다`() {
        handwritingViewModel.startLiveStroke(pageId, strokePoint(0L, 0L))

        handwritingViewModel.endLiveStroke(PenType.PEN, color = 0, baseWidth = Pt(2f))

        assertEquals(1L, handwritingViewModel.strokeReleases.value)
    }

    @Test
    fun `진행 중 획을 취소하면 놓음이 1 늘고 진행 중 획이 없으면 늘지 않는다`() {
        handwritingViewModel.startLiveStroke(pageId, strokePoint(0L, 0L))
        handwritingViewModel.cancelLiveStroke()
        assertEquals(1L, handwritingViewModel.strokeReleases.value)

        handwritingViewModel.cancelLiveStroke()
        handwritingViewModel.endLiveStroke(PenType.PEN, color = 0, baseWidth = Pt(2f))

        assertEquals(1L, handwritingViewModel.strokeReleases.value)
    }

    @Test
    fun `거둔 획은 놓음이 아니고 문서에 아무것도 더하지 않는다`() {
        handwritingViewModel.startLiveStroke(pageId, strokePoint(0L, 0L))
        handwritingViewModel.continueLiveStroke(strokePoint(10L, 10L))

        handwritingViewModel.withdrawLiveStroke()

        assertNull(handwritingViewModel.liveStroke.value)
        assertEquals(0L, handwritingViewModel.strokeReleases.value)
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    @Test
    fun `보이던 지우개 커서가 사라지면 소멸이 1 늘고 없던 커서를 지우면 늘지 않는다`() {
        handwritingViewModel.updateEraserCursor(pageId, PointEMU(Emu(0L), Emu(0L)), Emu(101_600L))
        handwritingViewModel.clearEraserCursor()
        assertEquals(1L, handwritingViewModel.eraserReleases.value)

        handwritingViewModel.clearEraserCursor()

        assertEquals(1L, handwritingViewModel.eraserReleases.value)
    }

    @Test
    fun `거둔 지우개 커서는 소멸이 아니다`() {
        handwritingViewModel.updateEraserCursor(pageId, PointEMU(Emu(0L), Emu(0L)), Emu(101_600L))

        handwritingViewModel.withdrawEraserCursor()

        assertNull(handwritingViewModel.eraserCursor.value)
        assertEquals(0L, handwritingViewModel.eraserReleases.value)
    }

    // ========================================
    // 점 누적 비용 · 내보낸 목록 불변
    // ========================================

    /**
     * 점을 더할 때마다 목록 전체를 복사하면 점 100,000 개 획은 원소 복사 약 5 × 10⁹ 번이라 제한 시간을 넘는다.
     * 덧붙이기 전용 누적이면 복사는 용량을 늘릴 때뿐이다.
     */
    @Test(timeout = 3_000)
    fun `점 100,000 개 누적이 목록 전체 복사 없이 끝난다`() {
        handwritingViewModel.startLiveStroke(pageId, strokePoint(0L, 0L))
        for (i in 1L until 100_000L) {
            handwritingViewModel.continueLiveStroke(strokePoint(i, i * 2))
        }

        val points = handwritingViewModel.liveStroke.value!!.points
        assertEquals(100_000, points.size)
        assertEquals(Emu(0L), points.first().x)
        assertEquals(Emu(0L), points.first().y)
        assertEquals(Emu(99_999L), points.last().x)
        assertEquals(Emu(199_998L), points.last().y)
    }

    /** 이미 내보낸 상태의 점 목록은 그 뒤 점을 더해도 바뀌지 않는다. */
    @Test
    fun `내보낸 점 목록은 뒤에 점을 더해도 바뀌지 않는다`() {
        val p0 = strokePoint(0L, 0L)
        val p1 = strokePoint(10L, 10L)
        val p2 = strokePoint(20L, 20L)
        handwritingViewModel.startLiveStroke(pageId, p0)
        handwritingViewModel.continueLiveStroke(p1)
        handwritingViewModel.continueLiveStroke(p2)
        val published = handwritingViewModel.liveStroke.value!!.points

        handwritingViewModel.continueLiveStroke(strokePoint(30L, 30L))
        handwritingViewModel.continueLiveStroke(strokePoint(40L, 40L))

        assertEquals(3, published.size)
        assertEquals(listOf(p0, p1, p2), published)
        assertEquals(5, handwritingViewModel.liveStroke.value!!.points.size)
    }

    // ========================================
    // Fixture helpers
    // ========================================

    private fun strokePoint(x: Long, y: Long): StrokePoint =
        StrokePoint(x = Emu(x), y = Emu(y), pressure = 1.0f)

    private fun emptyDocument(): Document {
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        val page = PermanentPage(
            id = pageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(page), metadata = null)
    }
}
