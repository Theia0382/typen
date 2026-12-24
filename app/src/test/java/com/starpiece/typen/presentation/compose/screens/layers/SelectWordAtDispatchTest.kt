package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.ui.input.pointer.PointerType
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.BaseTest
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.domain.document.model.Document
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.TextSelectionUnit
import com.starpiece.typen.domain.layout.PageFlowAxis
import com.starpiece.typen.domain.layout.TransformState
import com.starpiece.typen.domain.layout.model.PointEMU
import com.starpiece.typen.presentation.compose.screens.editor.PageNavigationGuardHarness
import com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer
import com.starpiece.typen.presentation.compose.screens.input.dispatchSelectTextAtScreenPixel
import com.starpiece.typen.presentation.rendering.InputCoordinateResolver
import com.starpiece.typen.presentation.rendering.PageLocalHit
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Test

/**
 * [dispatchSelectTextAtScreenPixel] 단위 검증(G31, `unit = Word` 개명 호출) —
 * `EditorInputLayer` pointer pump 전체를 호스팅하지 않고, resolver 를 stub 해 이 함수 하나만
 * 관측한다.
 *
 * `onTapDispatched` 미호출 단언은 이 함수가 그 파라미터 자체를 갖지 않으므로 여기 두지 않는다
 * (그 단언이 항상 참이 되는 vacuous 오라클을 피한다) — P10 검증은
 * [TextLongPressExecuteGuardTest](실 [EditorInputLayer] 호스팅)가 봉인한다.
 *
 * fixture 는 [PageNavigationGuardHarness.buildStaticDocument] 1페이지(400×900px, dpi 160 —
 * widthEmu = 2_286_000)를 그대로 쓴다([TapOutsidePageCollapseGuardTest] 동형) — 페이지 사각형
 * 밖 long-press 무시(editor Spec §18.8) 판정이 `Document.findPage` 로 실 페이지 폭을 조회한다.
 */
class SelectWordAtDispatchTest : BaseTest() {

    private val dpi = 160f
    private val document: Document = PageNavigationGuardHarness.buildStaticDocument(1)
    private val pageId = document.pages.first().id

    /** G31 — hit 성립 시 반환값이 `lastOutcome.value`(mock: WordSelected)다. */
    @Test
    fun `hit resolved dispatches SelectWordAt with literal pageId and point then returns lastOutcome`() {
        val expectedPoint = PointEMU(123_000L, 456_000L)
        val resolver = mockk<InputCoordinateResolver>()
        every { resolver.axis } returns PageFlowAxis.VERTICAL
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.lastOutcome } returns
            MutableStateFlow<ExecutionOutcome>(ExecutionOutcome.WordSelected).asStateFlow()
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

        var onDispatchedCalls = 0

        val outcome = dispatchSelectTextAtScreenPixel(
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
            unit = TextSelectionUnit.Word,
            onDispatched = { onDispatchedCalls++ }
        )

        verify(exactly = 1) {
            editorViewModel.dispatch(
                EditorCommand.SelectWordAt(pageId = pageId, pointPageLocal = expectedPoint)
            )
        }
        assertThat(onDispatchedCalls).isEqualTo(1)
        assertThat(outcome).isEqualTo(ExecutionOutcome.WordSelected)
    }

    /**
     * G31 — `unit = Sentence`/`Paragraph`(Word 가 아닌 나머지)는 `SelectWordAt` 이 아니라
     * `SelectTextUnitAt(pageId, point, unit)` 을 dispatch 한다(더블탭·트리플탭 escalation 의
     * 실제 dispatch 어휘 — editor Spec §24.10 · ADR-0116).
     */
    @Test
    fun `sentence unit dispatches SelectTextUnitAt with sentence literal`() {
        val expectedPoint = PointEMU(123_000L, 456_000L)
        val resolver = mockk<InputCoordinateResolver>()
        every { resolver.axis } returns PageFlowAxis.VERTICAL
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.lastOutcome } returns
            MutableStateFlow<ExecutionOutcome>(ExecutionOutcome.Success).asStateFlow()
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

        var onDispatchedCalls = 0

        val outcome = dispatchSelectTextAtScreenPixel(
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
            unit = TextSelectionUnit.Sentence,
            onDispatched = { onDispatchedCalls++ }
        )

        verify(exactly = 1) {
            editorViewModel.dispatch(
                EditorCommand.SelectTextUnitAt(
                    pageId = pageId,
                    pointPageLocal = expectedPoint,
                    unit = TextSelectionUnit.Sentence
                )
            )
        }
        verify(exactly = 0) { editorViewModel.dispatch(match { it is EditorCommand.SelectWordAt }) }
        assertThat(onDispatchedCalls).isEqualTo(1)
        assertThat(outcome).isEqualTo(ExecutionOutcome.Success)
    }

    /** G31 — `unit = Paragraph` 도 같은 어휘로 `SelectTextUnitAt` 을 dispatch 한다. */
    @Test
    fun `paragraph unit dispatches SelectTextUnitAt with paragraph literal`() {
        val expectedPoint = PointEMU(123_000L, 456_000L)
        val resolver = mockk<InputCoordinateResolver>()
        every { resolver.axis } returns PageFlowAxis.VERTICAL
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.lastOutcome } returns
            MutableStateFlow<ExecutionOutcome>(ExecutionOutcome.Success).asStateFlow()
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

        var onDispatchedCalls = 0

        val outcome = dispatchSelectTextAtScreenPixel(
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
            unit = TextSelectionUnit.Paragraph,
            onDispatched = { onDispatchedCalls++ }
        )

        verify(exactly = 1) {
            editorViewModel.dispatch(
                EditorCommand.SelectTextUnitAt(
                    pageId = pageId,
                    pointPageLocal = expectedPoint,
                    unit = TextSelectionUnit.Paragraph
                )
            )
        }
        verify(exactly = 0) { editorViewModel.dispatch(match { it is EditorCommand.SelectWordAt }) }
        assertThat(onDispatchedCalls).isEqualTo(1)
        assertThat(outcome).isEqualTo(ExecutionOutcome.Success)
    }

    /** G31 — hit null(미발생) 이면 반환값이 null 이고 dispatch 0. */
    @Test
    fun `hit miss dispatches nothing and returns null`() {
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

        var onDispatchedCalls = 0

        val outcome = dispatchSelectTextAtScreenPixel(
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
            unit = TextSelectionUnit.Word,
            onDispatched = { onDispatchedCalls++ }
        )

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertThat(onDispatchedCalls).isEqualTo(0)
        assertThat(outcome).isNull()
    }

    /** G31 — 254 페이지 사각형 밖(hit 성립·owner-local X 밖) 이면 반환값이 null 이고 dispatch 0. */
    @Test
    fun `hit resolved but owner-local X outside page rect dispatches nothing and returns null`() {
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

        var onDispatchedCalls = 0

        val outcome = dispatchSelectTextAtScreenPixel(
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
            unit = TextSelectionUnit.Word,
            onDispatched = { onDispatchedCalls++ }
        )

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertThat(onDispatchedCalls).isEqualTo(0)
        assertThat(outcome).isNull()
    }
}
