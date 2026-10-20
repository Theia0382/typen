package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.runtime.mutableStateOf
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.application.viewmodel.element.BundleSelection
import com.starpiece.docunote.application.viewmodel.element.ElementClipboardController
import com.starpiece.docunote.application.viewmodel.element.LassoKind
import com.starpiece.docunote.application.viewmodel.element.LassoSelectionController
import com.starpiece.docunote.application.viewmodel.element.PastedElements
import com.starpiece.docunote.application.viewmodel.text.CaretPress
import com.starpiece.docunote.application.viewmodel.text.TextContextMenuController
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.compose.screens.model.BundleMenuAction
import com.starpiece.docunote.presentation.compose.screens.model.PageAnchoredPoint
import com.starpiece.docunote.presentation.compose.toolbar.PenToolMemory
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.fixtures.RenderingFixtures
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Test

/**
 * [ElementEditActions] — 선택 대상(묶음 · 단일) 갈림, 잘라내기의 "복사 성공 뒤 삭제", 붙여넣기 결과 선택의 순서(올가미 모드
 * 전환이 선택 수명 정책에 반영된 뒤), 올가미 붙여넣기 메뉴 · Caret 누른 점.
 *
 * 올가미 · 클립보드 controller 는 mock 이다 — 각자의 계약은 `LassoSelectionControllerTest` · `ElementClipboardControllerTest` 가
 * 잰다. 여기서는 어느 연산을 어떤 인자 · 순서로 부르는지만 본다.
 */
class ElementEditActionsTest : BaseTest() {

    private val shape = RenderingFixtures.buildShapeOverlay(zOrder = 0)
    private val document: Document = RenderingFixtures.buildSinglePagePermanentDocument(overlays = listOf(shape))
    private val pageId: PageId = document.pages.first().id
    private val textMenu = TextContextMenuController()

    private val editorViewModel = mockk<EditorViewModel>(relaxed = true).also {
        every { it.document } returns MutableStateFlow(document).asStateFlow()
        every { it.highlightedPageId } returns MutableStateFlow(pageId).asStateFlow()
        every { it.textContextMenu } returns textMenu
    }
    private val shapeSelected = MutableStateFlow<ElementId?>(null)
    private val shapeViewModel = mockk<ShapeViewModel>(relaxed = true).also {
        every { it.transformController.selectedId } returns shapeSelected.asStateFlow()
    }
    private val imageViewModel = mockk<ImageViewModel>(relaxed = true).also {
        every { it.transformController.selectedId } returns MutableStateFlow<ElementId?>(null).asStateFlow()
    }
    private val bundle = MutableStateFlow<BundleSelection?>(null)
    private val lasso = mockk<LassoSelectionController>(relaxed = true).also {
        every { it.selection } returns bundle.asStateFlow()
    }
    private var latestClip = true
    private val clipboard = mockk<ElementClipboardController>(relaxed = true).also {
        every { it.hasLatestClip() } answers { latestClip }
    }
    private val toolState = EditorToolState(
        inputMode = mutableStateOf(InputMode.TextInput),
        fingerAsPenEnabled = mutableStateOf(false),
        penConfig = mutableStateOf(PenConfig.default()),
        penToolMemory = mutableStateOf(PenToolMemory.default()),
        lassoKinds = mutableStateOf(LassoKind.entries.toSet()),
    )

    private val actions = ElementEditActions(
        editorViewModel = editorViewModel,
        shapeViewModel = shapeViewModel,
        imageViewModel = imageViewModel,
        lasso = lasso,
        clipboard = clipboard,
        toolState = toolState,
    )

    private val pasted = PastedElements(pageId, listOf(ElementId("n1"), ElementId("n2")))

    // ------------------------------------------------------------------ 붙여넣기 결과 선택 순서

    @Test
    fun `pasting outside lasso mode switches to lasso and selects only after the mode is applied`() {
        every { clipboard.paste(pageId, null) } returns pasted

        assertThat(actions.pasteAtCurrentPage()).isTrue()

        assertThat(toolState.inputMode).isEqualTo(InputMode.Lasso)
        verify(exactly = 0) { lasso.select(any(), any()) }

        actions.onInputModeApplied(InputMode.Lasso)
        verify(exactly = 1) { lasso.select(pageId, listOf(ElementId("n1"), ElementId("n2"))) }

        // 한 번만 적용된다.
        actions.onInputModeApplied(InputMode.Lasso)
        verify(exactly = 1) { lasso.select(any(), any()) }
    }

    @Test
    fun `pasting in lasso mode selects at once`() {
        toolState.inputMode = InputMode.Lasso
        every { clipboard.paste(pageId, null) } returns pasted

        actions.pasteAtCurrentPage()

        verify(exactly = 1) { lasso.select(pageId, pasted.elementIds) }
    }

    @Test
    fun `a pending selection is dropped when the applied mode is not lasso`() {
        every { clipboard.paste(pageId, null) } returns pasted
        actions.pasteAtCurrentPage()

        actions.onInputModeApplied(InputMode.TextInput)

        verify(exactly = 0) { lasso.select(any(), any()) }
    }

    @Test
    fun `key paste falls back to text when the element clip is not the latest`() {
        latestClip = false

        assertThat(actions.pasteAtCurrentPage()).isFalse()

        verify(exactly = 0) { clipboard.paste(any(), any()) }
        assertThat(toolState.inputMode).isEqualTo(InputMode.TextInput)
    }

    @Test
    fun `failed paste neither switches mode nor selects`() {
        every { clipboard.paste(pageId, null) } returns null

        actions.pasteAtCurrentPage()

        assertThat(toolState.inputMode).isEqualTo(InputMode.TextInput)
        actions.onInputModeApplied(InputMode.Lasso)
        verify(exactly = 0) { lasso.select(any(), any()) }
    }

    // ------------------------------------------------------------------ Caret · 올가미 붙여넣기 메뉴

    @Test
    fun `caret paste uses the long-press point of the caret request`() {
        val point = PointEMU(3_000L, 4_000L)
        textMenu.applyOutcome(
            ExecutionOutcome.WordAbsentCaretPlaced,
            Selection.collapsed(Cursor(document.firstParagraphId(), 0)),
            CaretPress(pageId, point)
        )
        every { clipboard.paste(pageId, point) } returns pasted

        assertThat(actions.pasteAtCaret()).isTrue()

        verify(exactly = 1) { clipboard.paste(pageId, point) }
    }

    @Test
    fun `caret paste without a caret press or latest clip stays on the text path`() {
        assertThat(actions.pasteAtCaret()).isFalse()
        latestClip = false
        assertThat(actions.pasteAtCaret()).isFalse()
        verify(exactly = 0) { clipboard.paste(any(), any()) }
    }

    @Test
    fun `lasso long-press opens the paste menu only for the latest element clip and pastes at the point`() {
        val point = PointEMU(5_000L, 6_000L)
        latestClip = false
        actions.onLassoLongPress(pageId, point)
        assertThat(actions.pasteMenuAt).isNull()

        latestClip = true
        actions.onLassoLongPress(pageId, point)
        assertThat(actions.pasteMenuAt).isEqualTo(PageAnchoredPoint(pageId, point))

        toolState.inputMode = InputMode.Lasso
        every { clipboard.paste(pageId, point) } returns pasted
        actions.onPasteMenuPaste()
        assertThat(actions.pasteMenuAt).isNull()
        verify(exactly = 1) { clipboard.paste(pageId, point) }
        verify(exactly = 1) { lasso.select(pageId, pasted.elementIds) }
    }

    // ------------------------------------------------------------------ 잘라내기 · 복사 · 삭제

    @Test
    fun `bundle cut deletes only after the copy succeeds and only if the selection is unchanged`() {
        val selection = BundleSelection(pageId, listOf(ElementId("a"), ElementId("b")))
        bundle.value = selection
        val onCopied = slot<() -> Unit>()
        every { clipboard.copy(pageId, selection.elementIds, capture(onCopied)) } returns Unit

        actions.onBundleMenuAction(BundleMenuAction.Cut)
        verify(exactly = 1) { lasso.dismissMenu() }
        verify(exactly = 0) { lasso.delete() }

        onCopied.captured()
        verify(exactly = 1) { lasso.delete() }

        // 대조 — 복사가 끝나기 전에 선택이 바뀌었으면 지우지 않는다.
        actions.cutSelection()
        bundle.value = BundleSelection(pageId, listOf(ElementId("c")))
        onCopied.captured()
        verify(exactly = 1) { lasso.delete() }
    }

    @Test
    fun `single shape cut copies its owner page element then deletes through the menu delete path`() {
        shapeSelected.value = shape.id
        val onCopied = slot<() -> Unit>()
        every { clipboard.copy(pageId, listOf(shape.id), capture(onCopied)) } returns Unit

        assertThat(actions.cutSelection()).isTrue()
        verify(exactly = 1) { shapeViewModel.dismissContextMenu() }
        verify(exactly = 0) { shapeViewModel.deleteSelectedShape() }

        onCopied.captured()
        // 메뉴 "삭제" 와 같은 경로 — 도형 선택 삭제 뒤 두 메뉴 신호를 닫는다.
        verify(exactly = 1) { shapeViewModel.deleteSelectedShape() }
        verify(exactly = 0) { imageViewModel.deleteSelectedImage() }
        verify(exactly = 2) { shapeViewModel.dismissContextMenu() }
    }

    @Test
    fun `copy and delete prefer the bundle and report nothing selected`() {
        assertThat(actions.copySelection()).isFalse()
        assertThat(actions.deleteSelection()).isFalse()
        assertThat(actions.hasSelection()).isFalse()

        bundle.value = BundleSelection(pageId, listOf(ElementId("a")))
        shapeSelected.value = shape.id
        assertThat(actions.copySelection()).isTrue()
        verify(exactly = 1) { clipboard.copy(pageId, listOf(ElementId("a")), any()) }
        assertThat(actions.deleteSelection()).isTrue()
        verify(exactly = 1) { lasso.delete() }
        verify(exactly = 0) { shapeViewModel.deleteSelectedShape() }
    }

    private fun Document.firstParagraphId() =
        (pages.first() as com.starpiece.docunote.domain.document.model.PermanentPage).flow.paragraphs.first().id
}
