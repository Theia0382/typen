package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.ui.input.pointer.PointerType
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.LayoutBasis
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.presentation.compose.screens.editor.PageNavigationGuardHarness
import com.starpiece.typen.presentation.compose.screens.input.PlacementInputHandler
import com.starpiece.typen.presentation.compose.screens.input.TapSession
import com.starpiece.typen.presentation.compose.screens.input.TextInputHandler
import com.starpiece.typen.presentation.compose.screens.input.handleAnchorsAt
import com.starpiece.typen.presentation.compose.screens.input.isPageLocalOutsideSpan
import com.starpiece.typen.presentation.compose.screens.input.recordingEditor
import com.starpiece.typen.presentation.compose.screens.input.testMapping
import com.starpiece.typen.presentation.compose.screens.input.testPlacementHandler
import com.starpiece.typen.presentation.compose.screens.input.testTextInputCallbacks
import com.starpiece.typen.presentation.compose.screens.input.testTextInputHandler
import com.starpiece.typen.presentation.compose.screens.input.touchUpAt
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import com.starpiece.typen.document.Emu

/**
 * [TextInputHandler.tap] · [TextInputHandler.longPress] · [PlacementInputHandler.startPoint] 의 페이지
 * 사각형 밖
 * (editor Spec §18.8·§24.5 — 문서 세로 extent 밖 또는 페이지 안이나 좌우 회색) 판정을 실
 * [ViewportManagerImpl] 좌표 변환으로
 * 검증한다([TapOutsidePageCollapseGuardTest]/[SelectWordAtDispatchTest] 는 resolver 를 stub 해
 * 판정 함수 자체를 단위 검증하는 반면, 이 클래스는 `screenPixelToPageLocalEMU` +
 * `screenPixelToOwnerPageLocalEMU` 두 실 변환의 합성이 fixture 기하에서 실제로 정합하는지
 * end-to-end 로 확인한다).
 *
 * fixture — [PageNavigationGuardHarness.buildStaticDocument] 1페이지(400×900px, dpi 160,
 * margins 0 — widthEmu = 2_286_000). `TransformState.IDENTITY` + pivot (0,0)(무변형 — content
 * pixel == screen pixel).
 */
class TapOutsidePageRectRealResolverTest : BaseTest() {

    private val dpi = 160f
    private val document: Document = PageNavigationGuardHarness.buildStaticDocument(1)
    private val resolver = ViewportManagerImpl(PageFlowAxis.VERTICAL)

    private fun tap(screenX: Float, screenY: Float): TapResult {
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        var onTapDispatchedCalls = 0
        var onTapOutsidePageCalls = 0
        testTextInputHandler(
            mapping = testMapping({ document }, resolver, dpi),
            editing = editorViewModel,
            callbacks = testTextInputCallbacks(
                onTapDispatched = { onTapDispatchedCalls++ },
                onTapOutsidePage = { onTapOutsidePageCalls++ }
            )
        ).tap(PointPx(Px(screenX), Px(screenY)), touchUpAt(PointPx(Px(screenX), Px(screenY))), TapSession())
        return TapResult(editorViewModel, onTapDispatchedCalls, onTapOutsidePageCalls)
    }

    private data class TapResult(
        val editorViewModel: EditorViewModel,
        val onTapDispatchedCalls: Int,
        val onTapOutsidePageCalls: Int
    )

    private fun assertOutsideTap(screenX: Float, screenY: Float) {
        val result = tap(screenX, screenY)
        verify(exactly = 1) { result.editorViewModel.collapseSelectionIfActive() }
        verify(exactly = 0) { result.editorViewModel.dispatch(any()) }
        assertThat(result.onTapDispatchedCalls).isEqualTo(0)
        assertThat(result.onTapOutsidePageCalls).isEqualTo(1)
    }

    private fun assertInsideTap(screenX: Float, screenY: Float, expected: PointEMU) {
        val result = tap(screenX, screenY)
        verify(exactly = 1) {
            result.editorViewModel.dispatch(
                EditorCommand.MoveCursor(CursorTarget.Coordinate(document.pages.first().id, expected, basis = LayoutBasis(document)))
            )
        }
        assertThat(result.onTapDispatchedCalls).isEqualTo(1)
        assertThat(result.onTapOutsidePageCalls).isEqualTo(0)
    }

    @Test
    fun `tap outside page rect collapses and notifies onTapOutsidePage`() {
        assertOutsideTap(-10f, 100f)
        assertOutsideTap(410f, 100f)
        assertOutsideTap(200f, -5f)
        assertOutsideTap(200f, 905f)
    }

    @Test
    fun `tap inside page rect dispatches MoveCursor and does not notify onTapOutsidePage`() {
        // 수기 독립 리터럴(1px = 5,715 EMU = 914,400 / 160, margins 0, page 1 top = 0).
        assertInsideTap(0f, 100f, PointEMU(Emu(0), Emu(571_500)))
        assertInsideTap(399f, 100f, PointEMU(Emu(2_280_285), Emu(571_500)))
        assertInsideTap(400f, 100f, PointEMU(Emu(2_286_000), Emu(571_500)))
        // 세로 하단 경계 직전 — 899 * 5,715 = 5,137,785 (page height 5,143,500 미만, clamp 비적용).
        assertInsideTap(200f, 899f, PointEMU(Emu(1_143_000), Emu(5_137_785)))
    }

    @Test
    fun `long-press outside page rect dispatches nothing`() {
        for ((x, y) in listOf(-10f to 100f, 410f to 100f)) {
            val editorViewModel = recordingEditor(ExecutionOutcome.WordSelected)
            var onDispatchedCalls = 0
            val text = testTextInputHandler(
                mapping = testMapping({ document }, resolver, dpi),
                editing = editorViewModel,
                callbacks = testTextInputCallbacks(onTextSelectionDispatched = { onDispatchedCalls++ }),
                anchors = { handleAnchorsAt(document.pages.first().id, PointEMU(Emu(0L), Emu(0L))) }
            )
            val drag = text.newDrag(downPx = PointPx(Px(x), Px(y)))
            text.longPress(PointPx(Px(x), Px(y)), PointerType.Touch, tapCount = 1, TapSession(), drag)
            verify(exactly = 0) { editorViewModel.dispatch(any()) }
            assertThat(onDispatchedCalls).isEqualTo(0)
            assertThat(drag.dragActive).isFalse()
        }
    }

    @Test
    fun `long-press inside page rect dispatches SelectWordAt`() {
        val editorViewModel = recordingEditor(ExecutionOutcome.WordSelected)
        var onDispatchedCalls = 0
        val text = testTextInputHandler(
            mapping = testMapping({ document }, resolver, dpi),
            editing = editorViewModel,
            callbacks = testTextInputCallbacks(onTextSelectionDispatched = { onDispatchedCalls++ }),
            anchors = { handleAnchorsAt(document.pages.first().id, PointEMU(Emu(0L), Emu(0L))) }
        )
        val drag = text.newDrag(downPx = PointPx(Px(200f), Px(100f)))
        text.longPress(PointPx(Px(200f), Px(100f)), PointerType.Touch, tapCount = 1, TapSession(), drag)
        // 수기 독립 리터럴 — (200px, 100px) × 5,715 EMU/px = (1,143,000, 571,500), page 1(margins 0).
        verify(exactly = 1) {
            editorViewModel.dispatch(
                EditorCommand.SelectWordAt(document.pages.first().id, PointEMU(Emu(1_143_000), Emu(571_500)), LayoutBasis(document))
            )
        }
        assertThat(onDispatchedCalls).isEqualTo(1)
        assertThat(drag.dragActive).isTrue()
    }

    @Test
    fun `long-press that selects no word opens no drag even with handles showing`() {
        val text = testTextInputHandler(
            mapping = testMapping({ document }, resolver, dpi),
            editing = recordingEditor(ExecutionOutcome.WordAbsentCaretPlaced),
            anchors = { handleAnchorsAt(document.pages.first().id, PointEMU(Emu(0L), Emu(0L))) }
        )
        val drag = text.newDrag(downPx = PointPx(Px(200f), Px(100f)))
        text.longPress(PointPx(Px(200f), Px(100f)), PointerType.Touch, tapCount = 1, TapSession(), drag)
        assertThat(drag.dragActive).isFalse()
    }

    // ============================================================
    // G6 — 페이지 사이 간격(주축 사각형 밖)
    // ============================================================
    //
    // 2 페이지 문서(각 400×900px, dpi 160): 간격 1.5 mm = 54,000 EMU = 54,000 / 5,715 = 9.4488 px 라 간격은
    // y [900, 909.4488), 중간점 904.7244, 2 쪽 원점 909.4488. y 902 는 1 쪽 띠 · 907 은 2 쪽 띠의 간격 안이다(수기
    // 독립 리터럴 — 구현 상수 미사용).

    private val twoPageDocument: Document = PageNavigationGuardHarness.buildStaticDocument(2)

    private fun tapOnTwoPages(screenX: Float, screenY: Float): TapResult {
        val editorViewModel = recordingEditor(ExecutionOutcome.WordSelected)
        var onTapDispatchedCalls = 0
        var onTapOutsidePageCalls = 0
        testTextInputHandler(
            mapping = testMapping({ twoPageDocument }, resolver, dpi),
            editing = editorViewModel,
            callbacks = testTextInputCallbacks(
                onTapDispatched = { onTapDispatchedCalls++ },
                onTapOutsidePage = { onTapOutsidePageCalls++ }
            )
        ).tap(PointPx(Px(screenX), Px(screenY)), touchUpAt(PointPx(Px(screenX), Px(screenY))), TapSession())
        return TapResult(editorViewModel, onTapDispatchedCalls, onTapOutsidePageCalls)
    }

    @Test
    fun `G6 tap in the gap between pages collapses and notifies onTapOutsidePage without MoveCursor`() {
        for (y in listOf(902f, 907f)) {
            val result = tapOnTwoPages(200f, y)
            verify(exactly = 1) { result.editorViewModel.collapseSelectionIfActive() }
            verify(exactly = 0) { result.editorViewModel.dispatch(any()) }
            assertThat(result.onTapDispatchedCalls).isEqualTo(0)
            assertThat(result.onTapOutsidePageCalls).isEqualTo(1)
        }
    }

    @Test
    fun `G6 contrast - tap just inside the second page dispatches MoveCursor on it`() {
        // 2 쪽 원점 909.4488 → y 920 은 2 쪽 page-local 10.5512 px = 60,300 EMU(10.5512 × 5,715, 정수 절삭 — ±1 허용 위해
        //   x 만 리터럴로 보고 y 는 범위로 본다)
        val result = tapOnTwoPages(200f, 920f)
        verify(exactly = 1) {
            result.editorViewModel.dispatch(match { command ->
                command is EditorCommand.MoveCursor &&
                    (command.target as CursorTarget.Coordinate).pageId == twoPageDocument.pages[1].id &&
                    (command.target as CursorTarget.Coordinate).pointPageLocal.x.value == 1_143_000L &&
                    (command.target as CursorTarget.Coordinate).pointPageLocal.y.value in 60_290L..60_310L
            })
        }
        assertThat(result.onTapOutsidePageCalls).isEqualTo(0)
    }

    @Test
    fun `G6 long-press in the gap dispatches nothing`() {
        for (y in listOf(902f, 907f)) {
            val editorViewModel = recordingEditor(ExecutionOutcome.WordSelected)
            var onDispatchedCalls = 0
            val text = testTextInputHandler(
                mapping = testMapping({ twoPageDocument }, resolver, dpi),
                editing = editorViewModel,
                callbacks = testTextInputCallbacks(onTextSelectionDispatched = { onDispatchedCalls++ }),
                anchors = { handleAnchorsAt(twoPageDocument.pages.first().id, PointEMU(Emu(0L), Emu(0L))) }
            )
            val drag = text.newDrag(downPx = PointPx(Px(200f), Px(y)))
            text.longPress(PointPx(Px(200f), Px(y)), PointerType.Touch, tapCount = 1, TapSession(), drag)
            verify(exactly = 0) { editorViewModel.dispatch(any()) }
            assertThat(onDispatchedCalls).isEqualTo(0)
            assertThat(drag.dragActive).isFalse()
        }
    }

    @Test
    fun `G6 image placement does not start in the gap but starts inside the second page`() {
        fun start(y: Float) = testPlacementHandler(testMapping({ twoPageDocument }, resolver, dpi)).startPoint(PointPx(Px(200f), Px(y)))
        assertThat(start(902f)).isNull()
        assertThat(start(907f)).isNull()
        assertThat(start(920f)?.pageId).isEqualTo(twoPageDocument.pages[1].id)
    }

    @Test
    fun `isPageLocalOutsideSpan boundary unit cases`() {
        val w = 2_286_000L
        assertThat(isPageLocalOutsideSpan(Emu(-1L), Emu(w))).isTrue()
        assertThat(isPageLocalOutsideSpan(Emu(0L), Emu(w))).isFalse()
        assertThat(isPageLocalOutsideSpan(Emu(w), Emu(w))).isFalse()
        assertThat(isPageLocalOutsideSpan(Emu(w + 1L), Emu(w))).isTrue()
    }
}
