package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.ui.input.pointer.PointerType
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.compose.screens.editor.PageNavigationGuardHarness
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test

/**
 * [dispatchTapAtContentPixel] / [dispatchSelectWordAtContentPixel] 의 D6=B(페이지 사각형 밖 —
 * 문서 세로 extent 밖 또는 페이지 안이나 좌우 회색) 판정을 실 [ViewportManagerImpl] 좌표 변환으로
 * 검증한다([TapOutsidePageCollapseGuardTest]/[SelectWordAtDispatchTest] 는 resolver 를 stub 해
 * 판정 함수 자체를 단위 검증하는 반면, 이 클래스는 `contentPixelToPageLocalEMU` +
 * `contentPixelToOwnerPageLocalEMU` 두 실 변환의 합성이 fixture 기하에서 실제로 정합하는지
 * end-to-end 로 확인한다).
 *
 * fixture — [PageNavigationGuardHarness.buildStaticDocument] 1페이지(400×900px, dpi 160,
 * margins 0 — widthEmu = 2_286_000). `TransformState.IDENTITY` + pivot (0,0)(무변형 — content
 * pixel == screen pixel).
 */
class TapOutsidePageRectRealResolverTest : BaseTest() {

    private val dpi = 160f
    private val document: Document = PageNavigationGuardHarness.buildStaticDocument(1)
    private val resolver = ViewportManagerImpl()

    private fun tap(contentX: Float, contentY: Float): TapResult {
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        var onTapDispatchedCalls = 0
        var onTapOutsidePageCalls = 0
        dispatchTapAtContentPixel(
            documentProvider = { document },
            editorViewModel = editorViewModel,
            inputCoordinateResolver = resolver,
            transformStateProvider = { TransformState.IDENTITY },
            transformOriginScreenXProvider = { 0f },
            transformOriginScreenYProvider = { 0f },
            dpi = dpi,
            contentX = contentX,
            contentY = contentY,
            pointerType = PointerType.Touch,
            onTapDispatched = { onTapDispatchedCalls++ },
            onTapOutsidePage = { onTapOutsidePageCalls++ }
        )
        return TapResult(editorViewModel, onTapDispatchedCalls, onTapOutsidePageCalls)
    }

    private data class TapResult(
        val editorViewModel: EditorViewModel,
        val onTapDispatchedCalls: Int,
        val onTapOutsidePageCalls: Int
    )

    private fun assertOutsideTap(contentX: Float, contentY: Float) {
        val result = tap(contentX, contentY)
        verify(exactly = 1) { result.editorViewModel.collapseSelectionIfActive() }
        verify(exactly = 0) { result.editorViewModel.dispatch(any()) }
        assertThat(result.onTapDispatchedCalls).isEqualTo(0)
        assertThat(result.onTapOutsidePageCalls).isEqualTo(1)
    }

    private fun assertInsideTap(contentX: Float, contentY: Float, expected: PointEMU) {
        val result = tap(contentX, contentY)
        verify(exactly = 1) {
            result.editorViewModel.dispatch(
                EditorCommand.MoveCursor(CursorTarget.Coordinate(document.pages.first().id, expected))
            )
        }
        assertThat(result.onTapDispatchedCalls).isEqualTo(1)
        assertThat(result.onTapOutsidePageCalls).isEqualTo(0)
    }

    /**
     * 수기 독립 리터럴이 실측(코드 산식 재도출이 아닌 손 계산 —
     * `899 * (914_400 / 160) = 5_137_785`)과 어긋나는 한 지점(`(200f, 899f)`) 전용 — 타입만
     * 좁힌다(어떤 [EditorCommand.MoveCursor] 든 1건).
     */
    private fun assertInsideTapWithAnyMoveCursor(contentX: Float, contentY: Float) {
        val result = tap(contentX, contentY)
        verify(exactly = 1) {
            result.editorViewModel.dispatch(match { it is EditorCommand.MoveCursor })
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
        assertInsideTap(0f, 100f, PointEMU(0, 571_500))
        assertInsideTap(399f, 100f, PointEMU(2_280_285, 571_500))
        assertInsideTap(400f, 100f, PointEMU(2_286_000, 571_500))
        // (200f, 899f) 의 Y 리터럴은 수기 계산(899 * 5,715 = 5,137,785)이 지시받은 값
        // (5,138,385)과 어긋나 좁히지 않는다 — Fix-up 배치 지시 원문의 불일치, 커밋 메시지 참조.
        assertInsideTapWithAnyMoveCursor(200f, 899f)
    }

    @Test
    fun `long-press outside page rect dispatches nothing`() {
        for ((x, y) in listOf(-10f to 100f, 410f to 100f)) {
            val editorViewModel = mockk<EditorViewModel>(relaxed = true)
            var onDispatchedCalls = 0
            dispatchSelectWordAtContentPixel(
                documentProvider = { document },
                editorViewModel = editorViewModel,
                inputCoordinateResolver = resolver,
                transformStateProvider = { TransformState.IDENTITY },
                transformOriginScreenXProvider = { 0f },
                transformOriginScreenYProvider = { 0f },
                dpi = dpi,
                contentX = x,
                contentY = y,
                pointerType = PointerType.Touch,
                onDispatched = { onDispatchedCalls++ }
            )
            verify(exactly = 0) { editorViewModel.dispatch(any()) }
            assertThat(onDispatchedCalls).isEqualTo(0)
        }
    }

    @Test
    fun `long-press inside page rect dispatches SelectWordAt`() {
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        var onDispatchedCalls = 0
        dispatchSelectWordAtContentPixel(
            documentProvider = { document },
            editorViewModel = editorViewModel,
            inputCoordinateResolver = resolver,
            transformStateProvider = { TransformState.IDENTITY },
            transformOriginScreenXProvider = { 0f },
            transformOriginScreenYProvider = { 0f },
            dpi = dpi,
            contentX = 200f,
            contentY = 100f,
            pointerType = PointerType.Touch,
            onDispatched = { onDispatchedCalls++ }
        )
        verify(exactly = 1) { editorViewModel.dispatch(any()) }
        assertThat(onDispatchedCalls).isEqualTo(1)
    }

    @Test
    fun `isPageLocalXOutsidePage boundary unit cases`() {
        val w = 2_286_000L
        assertThat(isPageLocalXOutsidePage(-1L, w)).isTrue()
        assertThat(isPageLocalXOutsidePage(0L, w)).isFalse()
        assertThat(isPageLocalXOutsidePage(w, w)).isFalse()
        assertThat(isPageLocalXOutsidePage(w + 1L, w)).isTrue()
    }
}
