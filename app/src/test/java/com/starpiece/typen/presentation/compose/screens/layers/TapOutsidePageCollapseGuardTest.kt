package com.starpiece.typen.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.rendering.InputCoordinateResolver
import com.starpiece.typen.core.rendering.PageLocalHit
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.LayoutBasis
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.presentation.compose.screens.editor.PageNavigationGuardHarness
import com.starpiece.typen.presentation.compose.screens.input.TapSession
import com.starpiece.typen.presentation.compose.screens.input.TextInputHandler
import com.starpiece.typen.presentation.compose.screens.input.testMapping
import com.starpiece.typen.presentation.compose.screens.input.testTextInputCallbacks
import com.starpiece.typen.presentation.compose.screens.input.testTextInputHandler
import com.starpiece.typen.presentation.compose.screens.input.touchUpAt
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test

/**
 * [TextInputHandler.tap] 의 여백(페이지 밖, `hit == null`) tap 소거 결선 + 페이지 사각형 밖
 * (editor Spec §24.5 ①, `hit` 는 성립하되 좌우 회색) tap 소거 결선 단위 검증 — `EditorInputLayer` pointer pump
 * 전체를 호스팅하지 않고, resolver 를 stub 해 이 처리기 하나만 관측한다([SelectWordAtDispatchTest]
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

        testTextInputHandler(
            mapping = testMapping({ document }, resolver, dpi),
            editing = editorViewModel,
            callbacks = testTextInputCallbacks(
                onTapDispatched = { onTapDispatchedCalls++ },
                onTapOutsidePage = { onTapOutsidePageCalls++ }
            )
        ).tap(PointPx(Px(999f), Px(999f)), touchUpAt(PointPx(Px(999f), Px(999f))), TapSession())

        verify(exactly = 1) { editorViewModel.collapseSelectionIfActive() }
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertThat(onTapDispatchedCalls).isEqualTo(0)
        assertThat(onTapOutsidePageCalls).isEqualTo(1)
    }

    @Test
    fun `hit resolved dispatches MoveCursor and does not collapse`() {
        val expectedPoint = PointEMU(Emu(123_000L), Emu(456_000L))
        val resolver = mockk<InputCoordinateResolver>()
        every { resolver.axis } returns PageFlowAxis.VERTICAL
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every {
            resolver.screenPixelToPageLocalEMU(
                document = document,
                screenX = Px(40f),
                screenY = Px(50f),
                dpi = dpi,
                transformStateProvider = any(),
                transformOriginScreenXProvider = any(),
                transformOriginScreenYProvider = any()
            )
        } returns PageLocalHit(pageId, expectedPoint)
        every {
            resolver.screenPixelToOwnerPageLocalEMU(
                document = document,
                screenX = Px(40f),
                screenY = Px(50f),
                ownerPageId = pageId,
                dpi = dpi,
                transformStateProvider = any(),
                transformOriginScreenXProvider = any(),
                transformOriginScreenYProvider = any()
            )
        } returns PointEMU(Emu(123_000L), Emu(456_000L))

        var onTapDispatchedCalls = 0
        var onTapOutsidePageCalls = 0

        testTextInputHandler(
            mapping = testMapping({ document }, resolver, dpi),
            editing = editorViewModel,
            callbacks = testTextInputCallbacks(
                onTapDispatched = { onTapDispatchedCalls++ },
                onTapOutsidePage = { onTapOutsidePageCalls++ }
            )
        ).tap(PointPx(Px(40f), Px(50f)), touchUpAt(PointPx(Px(40f), Px(50f))), TapSession())

        verify(exactly = 1) {
            editorViewModel.dispatch(
                EditorCommand.MoveCursor(
                    target = CursorTarget.Coordinate(pageId = pageId, pointPageLocal = expectedPoint, basis = LayoutBasis(document))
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
                screenX = Px(-10f),
                screenY = Px(100f),
                dpi = dpi,
                transformStateProvider = any(),
                transformOriginScreenXProvider = any(),
                transformOriginScreenYProvider = any()
            )
        } returns PageLocalHit(pageId, PointEMU(Emu(0L), Emu(500_000L)))
        every {
            resolver.screenPixelToOwnerPageLocalEMU(
                document = document,
                screenX = Px(-10f),
                screenY = Px(100f),
                ownerPageId = pageId,
                dpi = dpi,
                transformStateProvider = any(),
                transformOriginScreenXProvider = any(),
                transformOriginScreenYProvider = any()
            )
        } returns PointEMU(Emu(-57_150L), Emu(500_000L))

        var onTapDispatchedCalls = 0
        var onTapOutsidePageCalls = 0

        testTextInputHandler(
            mapping = testMapping({ document }, resolver, dpi),
            editing = editorViewModel,
            callbacks = testTextInputCallbacks(
                onTapDispatched = { onTapDispatchedCalls++ },
                onTapOutsidePage = { onTapOutsidePageCalls++ }
            )
        ).tap(PointPx(Px(-10f), Px(100f)), touchUpAt(PointPx(Px(-10f), Px(100f))), TapSession())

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
                screenX = Px(40f),
                screenY = Px(100f),
                dpi = dpi,
                transformStateProvider = any(),
                transformOriginScreenXProvider = any(),
                transformOriginScreenYProvider = any()
            )
        } returns PageLocalHit(pageId, PointEMU(Emu(100_000L), Emu(500_000L)))
        every {
            resolver.screenPixelToOwnerPageLocalEMU(
                document = document,
                screenX = Px(40f),
                screenY = Px(100f),
                ownerPageId = pageId,
                dpi = dpi,
                transformStateProvider = any(),
                transformOriginScreenXProvider = any(),
                transformOriginScreenYProvider = any()
            )
        } returns PointEMU(Emu(100_000L), Emu(500_000L))

        var onTapDispatchedCalls = 0
        var onTapOutsidePageCalls = 0

        testTextInputHandler(
            mapping = testMapping({ document }, resolver, dpi),
            editing = editorViewModel,
            callbacks = testTextInputCallbacks(
                onTapDispatched = { onTapDispatchedCalls++ },
                onTapOutsidePage = { onTapOutsidePageCalls++ }
            )
        ).tap(PointPx(Px(40f), Px(100f)), touchUpAt(PointPx(Px(40f), Px(100f))), TapSession())

        verify(exactly = 1) {
            editorViewModel.dispatch(
                EditorCommand.MoveCursor(
                    target = CursorTarget.Coordinate(pageId = pageId, pointPageLocal = PointEMU(Emu(100_000L), Emu(500_000L)), basis = LayoutBasis(document))
                )
            )
        }
        verify(exactly = 0) { editorViewModel.collapseSelectionIfActive() }
        assertThat(onTapDispatchedCalls).isEqualTo(1)
        assertThat(onTapOutsidePageCalls).isEqualTo(0)
        assertThat(pageWidthEmu.value).isEqualTo(2_286_000L)
    }
}
