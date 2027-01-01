package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.ui.input.pointer.PointerType
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.rendering.InputCoordinateResolver
import com.starpiece.typen.core.rendering.PageLocalHit
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.LayoutBasis
import com.starpiece.typen.domain.editor.TextSelectionUnit
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.presentation.compose.screens.editor.PageNavigationGuardHarness
import com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer
import com.starpiece.typen.presentation.compose.screens.input.TapSession
import com.starpiece.typen.presentation.compose.screens.input.TextInputHandler
import com.starpiece.typen.presentation.compose.screens.input.handleAnchorsAt
import com.starpiece.typen.presentation.compose.screens.input.recordingEditor
import com.starpiece.typen.presentation.compose.screens.input.testMapping
import com.starpiece.typen.presentation.compose.screens.input.testTextInputCallbacks
import com.starpiece.typen.presentation.compose.screens.input.testTextInputHandler
import com.starpiece.typen.presentation.compose.screens.input.touchUpAt
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test

/**
 * 지점 선택의 명령 — long-press 의 단어 선택([TextInputHandler.longPress])과 다중 tap 의 문장 · 문단 선택
 * ([TextInputHandler.multiTap]). 입력 레이어를 띄우지 않고 resolver 를 stub 해 처리기만 관측한다. long-press 가
 * `onTapDispatched` 를 부르지 않는 것은 [TextLongPressExecuteGuardTest] 가 실 [EditorInputLayer] 로 고정한다.
 *
 * 페이지 밖 테스트는 마지막 명령의 결과를 `WordSelected` 로, 핸들을 떠 있게 둔다 — 명령을 보내지 않고 지난 결과를 읽으면 드래그가 열려 드러난다.
 *
 * fixture 는 [PageNavigationGuardHarness.buildStaticDocument] 1페이지(400×900px, dpi 160 —
 * widthEmu = 2_286_000)를 그대로 쓴다([TapOutsidePageCollapseGuardTest] 동형) — 페이지 사각형
 * 밖 long-press 무시(editor Spec §18.8) 판정이 `Document.findPage` 로 실 페이지 폭을 조회한다.
 */
class SelectWordAtDispatchTest : BaseTest() {

    private val dpi = 160f
    private val document: Document = PageNavigationGuardHarness.buildStaticDocument(1)
    private val pageId = document.pages.first().id

    /** G31 — hit 성립 시 단어 선택을 보낸다. 이어지는 드래그가 열리는 것은 실 좌표 변환을 쓰는 [TapOutsidePageRectRealResolverTest] 가 본다. */
    @Test
    fun `hit resolved dispatches SelectWordAt with literal pageId and point`() {
        val expectedPoint = PointEMU(Emu(123_000L), Emu(456_000L))
        val resolver = mockk<InputCoordinateResolver>()
        every { resolver.axis } returns PageFlowAxis.VERTICAL
        val editorViewModel = recordingEditor(ExecutionOutcome.WordSelected)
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

        var onDispatchedCalls = 0

        val text = testTextInputHandler(
            mapping = testMapping({ document }, resolver, dpi),
            editing = editorViewModel,
            callbacks = testTextInputCallbacks(onTextSelectionDispatched = { onDispatchedCalls++ })
        )
        text.longPress(PointPx(Px(40f), Px(50f)), PointerType.Touch, tapCount = 1, TapSession(), text.newDrag(PointPx(Px(40f), Px(50f))))

        verify(exactly = 1) {
            editorViewModel.dispatch(
                EditorCommand.SelectWordAt(pageId = pageId, pointPageLocal = expectedPoint, basis = LayoutBasis(document))
            )
        }
        assertThat(onDispatchedCalls).isEqualTo(1)
    }

    /**
     * G31 — `unit = Sentence`/`Paragraph`(Word 가 아닌 나머지)는 `SelectWordAt` 이 아니라
     * `SelectTextUnitAt(pageId, point, unit)` 을 dispatch 한다(더블탭·트리플탭 escalation 의
     * 실제 dispatch 어휘 — editor Spec §24.10 · ADR-0116).
     */
    @Test
    fun `sentence unit dispatches SelectTextUnitAt with sentence literal`() {
        val expectedPoint = PointEMU(Emu(123_000L), Emu(456_000L))
        val resolver = mockk<InputCoordinateResolver>()
        every { resolver.axis } returns PageFlowAxis.VERTICAL
        val editorViewModel = recordingEditor(ExecutionOutcome.Success)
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

        var onDispatchedCalls = 0

        val text = testTextInputHandler(
            mapping = testMapping({ document }, resolver, dpi),
            editing = editorViewModel,
            callbacks = testTextInputCallbacks(onTextSelectionDispatched = { onDispatchedCalls++ }),
            anchors = { handleAnchorsAt(pageId, PointEMU(Emu(0L), Emu(0L))) }
        )
        val tap = TapSession()
        text.multiTap(PointPx(Px(40f), Px(50f)), count = 2, touchUpAt(PointPx(Px(40f), Px(50f))), tap)

        verify(exactly = 1) {
            editorViewModel.dispatch(
                EditorCommand.SelectTextUnitAt(
                    pageId = pageId,
                    pointPageLocal = expectedPoint,
                    unit = TextSelectionUnit.Sentence,
                    basis = LayoutBasis(document)
                )
            )
        }
        verify(exactly = 0) { editorViewModel.dispatch(match { it is EditorCommand.SelectWordAt }) }
        assertThat(onDispatchedCalls).isEqualTo(1)
        assertThat(tap.tapNote).isNotNull()
    }

    /** G31 — `unit = Paragraph` 도 같은 어휘로 `SelectTextUnitAt` 을 dispatch 한다. */
    @Test
    fun `paragraph unit dispatches SelectTextUnitAt with paragraph literal`() {
        val expectedPoint = PointEMU(Emu(123_000L), Emu(456_000L))
        val resolver = mockk<InputCoordinateResolver>()
        every { resolver.axis } returns PageFlowAxis.VERTICAL
        val editorViewModel = recordingEditor(ExecutionOutcome.Success)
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

        var onDispatchedCalls = 0

        val text = testTextInputHandler(
            mapping = testMapping({ document }, resolver, dpi),
            editing = editorViewModel,
            callbacks = testTextInputCallbacks(onTextSelectionDispatched = { onDispatchedCalls++ }),
            anchors = { handleAnchorsAt(pageId, PointEMU(Emu(0L), Emu(0L))) }
        )
        val tap = TapSession()
        text.multiTap(PointPx(Px(40f), Px(50f)), count = 3, touchUpAt(PointPx(Px(40f), Px(50f))), tap)

        verify(exactly = 1) {
            editorViewModel.dispatch(
                EditorCommand.SelectTextUnitAt(
                    pageId = pageId,
                    pointPageLocal = expectedPoint,
                    unit = TextSelectionUnit.Paragraph,
                    basis = LayoutBasis(document)
                )
            )
        }
        verify(exactly = 0) { editorViewModel.dispatch(match { it is EditorCommand.SelectWordAt }) }
        assertThat(onDispatchedCalls).isEqualTo(1)
        assertThat(tap.tapNote).isNotNull()
    }

    /** G31 — hit null(미발생) 이면 명령도 드래그도 없다. */
    @Test
    fun `hit miss dispatches nothing and opens no drag`() {
        val resolver = mockk<InputCoordinateResolver>()
        every { resolver.axis } returns PageFlowAxis.VERTICAL
        val editorViewModel = recordingEditor(ExecutionOutcome.WordSelected)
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

        val text = testTextInputHandler(
            mapping = testMapping({ document }, resolver, dpi),
            editing = editorViewModel,
            callbacks = testTextInputCallbacks(onTextSelectionDispatched = { onDispatchedCalls++ }),
            anchors = { handleAnchorsAt(pageId, PointEMU(Emu(0L), Emu(0L))) }
        )
        val drag = text.newDrag(downPx = PointPx(Px(999f), Px(999f)))
        text.longPress(PointPx(Px(999f), Px(999f)), PointerType.Touch, tapCount = 1, TapSession(), drag)

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertThat(onDispatchedCalls).isEqualTo(0)
        assertThat(drag.dragActive).isFalse()
    }

    /** G31 — 254 페이지 사각형 밖(hit 성립·owner-local X 밖) 이면 명령도 드래그도 없다. */
    @Test
    fun `hit resolved but owner-local X outside page rect dispatches nothing and opens no drag`() {
        val resolver = mockk<InputCoordinateResolver>()
        every { resolver.axis } returns PageFlowAxis.VERTICAL
        val editorViewModel = recordingEditor(ExecutionOutcome.WordSelected)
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

        var onDispatchedCalls = 0

        val text = testTextInputHandler(
            mapping = testMapping({ document }, resolver, dpi),
            editing = editorViewModel,
            callbacks = testTextInputCallbacks(onTextSelectionDispatched = { onDispatchedCalls++ }),
            anchors = { handleAnchorsAt(pageId, PointEMU(Emu(0L), Emu(0L))) }
        )
        val drag = text.newDrag(downPx = PointPx(Px(-10f), Px(100f)))
        text.longPress(PointPx(Px(-10f), Px(100f)), PointerType.Touch, tapCount = 1, TapSession(), drag)

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertThat(onDispatchedCalls).isEqualTo(0)
        assertThat(drag.dragActive).isFalse()
    }
}
