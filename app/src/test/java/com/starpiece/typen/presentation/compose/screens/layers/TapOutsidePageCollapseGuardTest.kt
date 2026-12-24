package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.ui.input.pointer.PointerType
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.BaseTest
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.domain.document.model.Document
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.layout.PageFlowAxis
import com.starpiece.typen.domain.layout.TransformState
import com.starpiece.typen.domain.layout.model.PointEMU
import com.starpiece.typen.presentation.compose.screens.editor.PageNavigationGuardHarness
import com.starpiece.typen.presentation.compose.screens.input.dispatchTapAtScreenPixel
import com.starpiece.typen.presentation.rendering.InputCoordinateResolver
import com.starpiece.typen.presentation.rendering.PageLocalHit
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test

/**
 * [dispatchTapAtScreenPixel] 의 여백(페이지 밖, `hit == null`) tap 소거 결선 + 페이지 사각형 밖
 * (editor Spec §24.5 ①, `hit` 는 성립하되 좌우 회색) tap 소거 결선 단위 검증 — `EditorInputLayer` pointer pump
 * 전체를 호스팅하지 않고, resolver 를 stub 해 이 함수 하나만 관측한다([SelectWordAtDispatchTest]
 * 동형).
 *
 * fixture 는 [PageNavigationGuardHarness.buildStaticDocument] 1페이지(400×900px, dpi 160 —
 * widthEmu = 2_286_000)를 그대로 쓴다 — 페이지 사각형 X 판정이 `Document.findPage` 로 실 페이지
 * 폭을 조회하므로 빈 pages 문서로는 hit 케이스를 구성할 수 없다.
 *
 * 대조군(`hit resolved dispatches MoveCursor and does not collapse`)은 무조건 호출로의
 * 과결선(hit 유무 불문 collapse 호출)을 잡는다.
 */
class TapOutsidePageCollapseGuardTest : BaseTest() {

    private val dpi = 160f
    private val document: Document = PageNavigationGuardHarness.buildStaticDocument(1)
    private val pageId = document.pages.first().id
    private val pageWidthEmu = document.pages.first().pageSettings.pageSize.widthEmu

    @Test
    fun `hit miss collapses selection and dispatches nothing`() {
        val resolver = mockk<InputCoordinateResolver>()
        every { resolver.axis } returns PageFlowAxis.VERTICAL
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every {
            resolver.screenPixelToPageLocalEMU(
                document = document,
                screenX = any(),
                screenY = any(),
                dpi = dpi,
                transformStateProvider = any(),
                transformOriginScreenXProvider = any(),
                transformOriginScreenYProvider = any()
            )
        } returns null

        var onTapDispatchedCalls = 0
        var onTapOutsidePageCalls = 0

        dispatchTapAtScreenPixel(
            documentProvider = { document },
            editorViewModel = editorViewModel,
            inputCoordinateResolver = resolver,
            transformStateProvider = { TransformState.IDENTITY },
            transformOriginScreenXProvider = { 0f },
            transformOriginScreenYProvider = { 0f },
            dpi = dpi,
            screenX = 999f,
            screenY = 999f,
            pointerType = PointerType.Touch,
            onTapDispatched = { onTapDispatchedCalls++ },
            onTapOutsidePage = { onTapOutsidePageCalls++ },
            resumesEditing = false
        )

        verify(exactly = 1) { editorViewModel.collapseSelectionIfActive() }
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertThat(onTapDispatchedCalls).isEqualTo(0)
        assertThat(onTapOutsidePageCalls).isEqualTo(1)
    }

    @Test
    fun `hit resolved dispatches MoveCursor and does not collapse`() {
        val expectedPoint = PointEMU(123_000L, 456_000L)
        val resolver = mockk<InputCoordinateResolver>()
        every { resolver.axis } returns PageFlowAxis.VERTICAL
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every {
            resolver.screenPixelToPageLocalEMU(
                document = document,
                screenX = 40f,
                screenY = 50f,
                dpi = dpi,
                transformStateProvider = any(),
                transformOriginScreenXProvider = any(),
                transformOriginScreenYProvider = any()
            )
        } returns PageLocalHit(pageId, expectedPoint)
        every {
            resolver.screenPixelToOwnerPageLocalEMU(
                document = document,
                screenX = 40f,
                screenY = 50f,
                ownerPageId = pageId,
                dpi = dpi,
                transformStateProvider = any(),
                transformOriginScreenXProvider = any(),
                transformOriginScreenYProvider = any()
            )
        } returns PointEMU(123_000L, 456_000L)

        var onTapDispatchedCalls = 0
        var onTapOutsidePageCalls = 0

        dispatchTapAtScreenPixel(
            documentProvider = { document },
            editorViewModel = editorViewModel,
            inputCoordinateResolver = resolver,
            transformStateProvider = { TransformState.IDENTITY },
            transformOriginScreenXProvider = { 0f },
            transformOriginScreenYProvider = { 0f },
            dpi = dpi,
            screenX = 40f,
            screenY = 50f,
            pointerType = PointerType.Touch,
            onTapDispatched = { onTapDispatchedCalls++ },
            onTapOutsidePage = { onTapOutsidePageCalls++ },
            resumesEditing = false
        )

        verify(exactly = 1) {
            editorViewModel.dispatch(
                EditorCommand.MoveCursor(
                    target = CursorTarget.Coordinate(pageId = pageId, pointPageLocal = expectedPoint)
                )
            )
        }
        verify(exactly = 0) { editorViewModel.collapseSelectionIfActive() }
        assertThat(onTapDispatchedCalls).isEqualTo(1)
        assertThat(onTapOutsidePageCalls).isEqualTo(0)
    }

    @Test
    fun `hit resolved but owner-local X outside page rect collapses and does not dispatch MoveCursor`() {
        val resolver = mockk<InputCoordinateResolver>()
        every { resolver.axis } returns PageFlowAxis.VERTICAL
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every {
            resolver.screenPixelToPageLocalEMU(
                document = document,
                screenX = -10f,
                screenY = 100f,
                dpi = dpi,
                transformStateProvider = any(),
                transformOriginScreenXProvider = any(),
                transformOriginScreenYProvider = any()
            )
        } returns PageLocalHit(pageId, PointEMU(0L, 500_000L))
        every {
            resolver.screenPixelToOwnerPageLocalEMU(
                document = document,
                screenX = -10f,
                screenY = 100f,
                ownerPageId = pageId,
                dpi = dpi,
                transformStateProvider = any(),
                transformOriginScreenXProvider = any(),
                transformOriginScreenYProvider = any()
            )
        } returns PointEMU(-57_150L, 500_000L)

        var onTapDispatchedCalls = 0
        var onTapOutsidePageCalls = 0

        dispatchTapAtScreenPixel(
            documentProvider = { document },
            editorViewModel = editorViewModel,
            inputCoordinateResolver = resolver,
            transformStateProvider = { TransformState.IDENTITY },
            transformOriginScreenXProvider = { 0f },
            transformOriginScreenYProvider = { 0f },
            dpi = dpi,
            screenX = -10f,
            screenY = 100f,
            pointerType = PointerType.Touch,
            onTapDispatched = { onTapDispatchedCalls++ },
            onTapOutsidePage = { onTapOutsidePageCalls++ },
            resumesEditing = false
        )

        verify(exactly = 1) { editorViewModel.collapseSelectionIfActive() }
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertThat(onTapDispatchedCalls).isEqualTo(0)
        assertThat(onTapOutsidePageCalls).isEqualTo(1)
    }

    @Test
    fun `hit resolved and owner-local X inside page rect dispatches MoveCursor`() {
        val resolver = mockk<InputCoordinateResolver>()
        every { resolver.axis } returns PageFlowAxis.VERTICAL
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every {
            resolver.screenPixelToPageLocalEMU(
                document = document,
                screenX = 40f,
                screenY = 100f,
                dpi = dpi,
                transformStateProvider = any(),
                transformOriginScreenXProvider = any(),
                transformOriginScreenYProvider = any()
            )
        } returns PageLocalHit(pageId, PointEMU(100_000L, 500_000L))
        every {
            resolver.screenPixelToOwnerPageLocalEMU(
                document = document,
                screenX = 40f,
                screenY = 100f,
                ownerPageId = pageId,
                dpi = dpi,
                transformStateProvider = any(),
                transformOriginScreenXProvider = any(),
                transformOriginScreenYProvider = any()
            )
        } returns PointEMU(100_000L, 500_000L)

        var onTapDispatchedCalls = 0
        var onTapOutsidePageCalls = 0

        dispatchTapAtScreenPixel(
            documentProvider = { document },
            editorViewModel = editorViewModel,
            inputCoordinateResolver = resolver,
            transformStateProvider = { TransformState.IDENTITY },
            transformOriginScreenXProvider = { 0f },
            transformOriginScreenYProvider = { 0f },
            dpi = dpi,
            screenX = 40f,
            screenY = 100f,
            pointerType = PointerType.Touch,
            onTapDispatched = { onTapDispatchedCalls++ },
            onTapOutsidePage = { onTapOutsidePageCalls++ },
            resumesEditing = false
        )

        verify(exactly = 1) {
            editorViewModel.dispatch(
                EditorCommand.MoveCursor(
                    target = CursorTarget.Coordinate(pageId = pageId, pointPageLocal = PointEMU(100_000L, 500_000L))
                )
            )
        }
        verify(exactly = 0) { editorViewModel.collapseSelectionIfActive() }
        assertThat(onTapDispatchedCalls).isEqualTo(1)
        assertThat(onTapOutsidePageCalls).isEqualTo(0)
        assertThat(pageWidthEmu).isEqualTo(2_286_000L)
    }
}
