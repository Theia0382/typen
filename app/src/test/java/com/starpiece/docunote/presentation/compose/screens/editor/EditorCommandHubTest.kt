package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.runtime.mutableStateOf
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.application.viewmodel.DeletePageTarget
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.ParagraphFormatPatch
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.layout.TextViewportAnchor
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.ViewportHoldAnchor
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.compose.screens.model.TextContextMenuAction
import com.starpiece.docunote.presentation.compose.toolbar.PenToolMemory
import com.starpiece.docunote.presentation.compose.util.ImeInputCoordinator
import com.starpiece.docunote.presentation.input.InputMode
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import com.starpiece.docunote.application.viewmodel.element.LassoKind
import com.starpiece.docunote.domain.handwriting.model.PenType

/**
 * [EditorCommandHub] 의 두 분기 표 가드 — 텍스트 메뉴 동작의 IME 프롤로그 · 에필로그 순서와 페이지 삭제 요청의 세 갈래 —
 * 와 문단 서식 두 메서드(정렬 · 줄 간격)가 바꾼 필드 하나만 채운 문단 서식 명령을 보내는지. 나머지 허브 메서드는
 * ViewModel 호출 한 줄 위임이라 결선 소스 게이트가 덮는다.
 *
 * 텍스트 메뉴 동작 표(editor Spec §24.4 · §24.5 · §24.7 — 기대값은 수기로 옮겼다):
 *
 * | 동작 | 조합 확정(먼저) | 실행 | 선택 접기 | 버퍼 초기화(끝) |
 * |---|---|---|---|---|
 * | 전체 선택 | ● | `SelectPageText` dispatch | — | ● |
 * | 복사 | — | 클립보드 복사 | ● | — |
 * | 잘라내기 · 붙여넣기 · 삭제 | — | 클립보드 동작 | ● | ● |
 *
 * 페이지 삭제 요청 표:
 *
 * | 하이라이트 페이지 | 반환 | 바로 삭제 | 앵커 조회 |
 * |---|---|---|---|
 * | 없음 | null | — | — |
 * | 빈 페이지 | null | ●(페이지 앵커만) | ● |
 * | 내용 있음 | 대상 | — | — |
 */
class EditorCommandHubTest {

    private val calls = mutableListOf<String>()

    /** IME 세션 비활성화 횟수 — 비활성화는 언제나 선택 접기를 부른다(편집형 claim 제외). */
    private var imeDeactivations = 0

    private val imageViewModel: ImageViewModel = mockk(relaxed = true)

    private val pageTarget = MutableStateFlow<DeletePageTarget?>(null)

    private val editorViewModel: EditorViewModel = mockk(relaxed = true) {
        every { dispatch(any()) } answers { calls += "dispatch:${firstArg<EditorCommand>()::class.simpleName}" }
        every { collapseSelectionIfActive() } answers { calls += "collapse" }
        every { deletePageTarget } returns pageTarget
        every { deletePage(any(), any()) } answers { calls += "deletePage" }
    }

    private val imeCoordinator: ImeInputCoordinator = mockk(relaxed = true) {
        every { finalizeComposingIfActive() } answers { calls += "finalize" }
        every { resetBuffer() } answers { calls += "reset" }
    }

    private val toolState = EditorToolState(
        inputMode = mutableStateOf(InputMode.TextInput),
        fingerAsPenEnabled = mutableStateOf(false),
        penConfig = mutableStateOf(PenConfig.default()),
        penToolMemory = mutableStateOf(PenToolMemory.default()),
        lassoKinds = mutableStateOf(LassoKind.entries.toSet()),
    )

    private val hub = EditorCommandHub(
        editorViewModel = editorViewModel,
        shapeViewModel = mockk<ShapeViewModel>(relaxed = true),
        imageViewModel = imageViewModel,
        toolState = toolState,
        imeSession = ImeSessionController(
            finalizeComposing = {},
            collapseSelection = { imeDeactivations++ },
            initialStrokeReleases = 0L,
            initialEraserReleases = 0L,
        ),
        imeCoordinator = imeCoordinator,
        clipboard = {
            EditorClipboardActions(
                cut = { calls += "cut" },
                copy = { calls += "copy" },
                paste = { calls += "paste" },
                delete = { calls += "delete" },
            )
        },
        diagnostics = { "" },
        elementPasteAtCaret = { calls += "elementPaste?"; elementPasteHandled },
    )
    private var elementPasteHandled = false

    private val anchor = ViewportHoldAnchor(
        page = ViewportAnchor(pageId = PageId("p2"), pageIndex = 1, point = PointEMU(10L, 20L)),
        text = TextViewportAnchor(
            paragraphId = ParagraphId("para"),
            charOffset = 3,
            affinity = CursorAffinity.Downstream,
            offsetFromCaret = PointEMU(0L, 0L),
        ),
    )
    private var anchorReads = 0
    private val anchorProvider: () -> ViewportHoldAnchor? = { anchorReads++; anchor }

    @Test
    fun `올가미 도구를 고르면 올가미 모드가 되고 그 모드에서 펜 종류를 고르면 텍스트 입력으로 돌아간다`() {
        hub.onLassoToolSelected(placementActive = false)
        assertThat(toolState.inputMode).isEqualTo(InputMode.Lasso)

        hub.onPenConfigChanged(PenConfig.default().withPenType(PenType.HIGHLIGHTER), placementActive = false)

        assertThat(toolState.inputMode).isEqualTo(InputMode.TextInput)
        assertThat(toolState.penConfig.penType).isEqualTo(PenType.HIGHLIGHTER)
    }

    @Test
    fun `올가미 도구 선택은 배치 모드를 취소하고 IME 세션을 끄며 이미 올가미 모드면 아무것도 하지 않는다`() {
        hub.onLassoToolSelected(placementActive = true)

        assertThat(toolState.inputMode).isEqualTo(InputMode.Lasso)
        verify(exactly = 1) { imageViewModel.cancelPlacement() }
        assertThat(imeDeactivations).isEqualTo(1)

        hub.onLassoToolSelected(placementActive = true)

        verify(exactly = 1) { imageViewModel.cancelPlacement() }
        assertThat(imeDeactivations).isEqualTo(1)
    }

    @Test
    fun `도형 도구 무장 중 펜 설정 변경은 입력 모드를 건드리지 않는다`() {
        toolState.inputMode = InputMode.ShapeDrawing

        hub.onPenConfigChanged(PenConfig.default().withPenType(PenType.HIGHLIGHTER), placementActive = false)

        assertThat(toolState.inputMode).isEqualTo(InputMode.ShapeDrawing)
    }

    @Test
    fun `올가미 종류 칸 토글은 마지막 하나를 끄지 않는다`() {
        hub.onLassoKindToggled(LassoKind.SHAPE)
        hub.onLassoKindToggled(LassoKind.IMAGE)
        assertThat(toolState.lassoKinds).containsExactly(LassoKind.HANDWRITING)

        hub.onLassoKindToggled(LassoKind.HANDWRITING)
        assertThat(toolState.lassoKinds).containsExactly(LassoKind.HANDWRITING)

        hub.onLassoKindToggled(LassoKind.IMAGE)
        assertThat(toolState.lassoKinds).containsExactly(LassoKind.HANDWRITING, LassoKind.IMAGE)
    }

    @Test
    fun `전체 선택은 조합을 먼저 확정하고 SelectPageText 를 보낸 뒤 선택을 남긴 채 버퍼를 초기화한다`() {
        hub.onTextContextMenuAction(TextContextMenuAction.SelectAll)

        assertThat(calls).containsExactly("finalize", "dispatch:SelectPageText", "reset").inOrder()
    }

    @Test
    fun `복사는 조합 확정 · 버퍼 초기화 없이 복사 후 선택을 접는다`() {
        hub.onTextContextMenuAction(TextContextMenuAction.Copy)

        assertThat(calls).containsExactly("copy", "collapse").inOrder()
    }

    @Test
    fun `잘라내기 · 붙여넣기 · 삭제는 동작 뒤 선택을 접고 버퍼를 초기화한다`() {
        hub.onTextContextMenuAction(TextContextMenuAction.Cut)
        hub.onTextContextMenuAction(TextContextMenuAction.Paste)
        hub.onTextContextMenuAction(TextContextMenuAction.Delete)

        assertThat(calls).containsExactly(
            "cut", "collapse", "reset",
            "elementPaste?", "paste", "collapse", "reset",
            "delete", "collapse", "reset",
        ).inOrder()
    }

    @Test
    fun `Caret 메뉴 붙여넣기를 element 붙여넣기가 처리하면 텍스트 붙여넣기는 부르지 않고 같은 마무리를 한다`() {
        elementPasteHandled = true

        hub.onTextContextMenuAction(TextContextMenuAction.Paste)

        assertThat(calls).containsExactly("elementPaste?", "collapse", "reset").inOrder()
    }

    @Test
    fun `정렬과 줄 간격은 바꾼 필드 하나만 채운 문단 서식 명령을 조합 버퍼 소유자의 재기준선 dispatch 로 보낸다`() {
        hub.onAlignmentChanged(TextAlignment.JUSTIFY)
        hub.onLineSpacingChanged(1.5f)

        verify(exactly = 1) {
            imeCoordinator.dispatchTextNeutral(
                EditorCommand.ApplyParagraphFormat(ParagraphFormatPatch(alignment = TextAlignment.JUSTIFY))
            )
        }
        verify(exactly = 1) {
            imeCoordinator.dispatchTextNeutral(EditorCommand.ApplyParagraphFormat(ParagraphFormatPatch(lineSpacing = 1.5f)))
        }
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
    }

    @Test
    fun `하이라이트 페이지가 없으면 페이지 삭제 요청은 무동작이다`() {
        pageTarget.value = null

        val result = hub.onPageDeleteRequested(anchorProvider)

        assertThat(result).isNull()
        assertThat(calls).isEmpty()
        assertThat(anchorReads).isEqualTo(0)
    }

    @Test
    fun `빈 페이지는 확인 없이 페이지 앵커만 실어 바로 지운다`() {
        pageTarget.value = DeletePageTarget(pageId = PageId("p2"), pageNumber = 2, contentEmpty = true)

        val result = hub.onPageDeleteRequested(anchorProvider)

        assertThat(result).isNull()
        verify(exactly = 1) {
            editorViewModel.deletePage(PageId("p2"), ViewportHoldAnchor(page = anchor.page, text = null))
        }
        assertThat(anchorReads).isEqualTo(1)
    }

    @Test
    fun `내용이 있는 페이지는 지우지 않고 확인할 대상을 돌려주며 확정 때 페이지 앵커만 실어 지운다`() {
        val target = DeletePageTarget(pageId = PageId("p3"), pageNumber = 3, contentEmpty = false)
        pageTarget.value = target

        val result = hub.onPageDeleteRequested(anchorProvider)

        assertThat(result).isEqualTo(target)
        assertThat(calls).isEmpty()
        assertThat(anchorReads).isEqualTo(0)

        hub.confirmPageDelete(target, anchorProvider)

        verify(exactly = 1) {
            editorViewModel.deletePage(PageId("p3"), ViewportHoldAnchor(page = anchor.page, text = null))
        }
        assertThat(anchorReads).isEqualTo(1)
    }
}
