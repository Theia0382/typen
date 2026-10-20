package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.application.viewmodel.element.ContextMenuRequest
import com.starpiece.docunote.application.viewmodel.element.ElementClipboardController
import com.starpiece.docunote.application.viewmodel.element.LassoSelectionController
import com.starpiece.docunote.application.viewmodel.element.PastedElements
import com.starpiece.docunote.domain.document.findOwnerPageId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.compose.screens.model.BundleMenuAction
import com.starpiece.docunote.presentation.compose.screens.model.PageAnchoredPoint
import com.starpiece.docunote.presentation.input.InputMode

/**
 * element 잘라내기 · 복사 · 붙여넣기 · 삭제의 화면 실행 — 묶음 메뉴 · 단일 선택 메뉴 · Caret 메뉴 · 올가미 붙여넣기 메뉴 ·
 * 키가 함께 쓴다(editor Spec §38, ADR-0301).
 *
 * # 선택 대상
 *
 * 묶음 선택(올가미)과 단일 선택(도형 · 이미지)은 함께 서지 않는다 — 묶음이 있으면 묶음, 아니면 단일 선택. 단일 선택의 잘라내기 ·
 * 삭제는 메뉴 "삭제" 와 같은 경로([deleteSelectedElement] — 해제 hook · 단건 제거, Undo 하나)이고 잘라내기는 복사가 성공한 뒤
 * 부른다.
 *
 * # 붙여넣기와 결과 선택
 *
 * 붙인 결과는 올가미 모드에서 선택한다(도형 · 이미지 하나면 단일 선택, 그 밖은 묶음). 올가미 모드가 아니면 먼저 모드를 바꾸고,
 * 결과 선택은 그 전환이 선택 수명 정책에 반영된 뒤([onInputModeApplied]) 적용한다 — 정책의 모드 진입 처분이 같은 프레임에 만든
 * 단일 선택을 푸는 것을 피한다.
 *
 * # 올가미 붙여넣기 메뉴
 *
 * 올가미 모드에서 손가락으로 길게 누르면 element 클립이 시스템 클립보드의 최신일 때만 그 점에 "붙여넣기" 메뉴를 띄운다
 * ([pasteMenuAt] — Compose 상태).
 *
 * @param editorViewModel 문서 · 하이라이트 페이지 · Caret 누른 점.
 * @param shapeViewModel 단일 선택 도형 id.
 * @param imageViewModel 단일 선택 이미지 id.
 * @param lasso 묶음 선택.
 * @param clipboard element 클립보드.
 * @param toolState 입력 모드.
 */
internal class ElementEditActions(
    private val editorViewModel: EditorViewModel,
    private val shapeViewModel: ShapeViewModel,
    private val imageViewModel: ImageViewModel,
    private val lasso: LassoSelectionController,
    private val clipboard: ElementClipboardController,
    private val toolState: EditorToolState,
) {
    private var pendingPasteSelection: PastedElements? = null

    /** 올가미 붙여넣기 메뉴의 위치(없으면 메뉴 없음). */
    var pasteMenuAt: PageAnchoredPoint? by mutableStateOf(null)
        private set

    /** element 선택(묶음 또는 단일)이 있는가. */
    fun hasSelection(): Boolean = lasso.selection.value != null || singleSelection() != null

    /** element 클립이 시스템 클립보드의 최신 클립인가. */
    fun hasLatestClip(): Boolean = clipboard.hasLatestClip()

    // ------------------------------------------------------------------ 묶음 메뉴

    /** 묶음 메뉴 항목 실행 — 메뉴를 닫고 그 동작을 한다. */
    fun onBundleMenuAction(action: BundleMenuAction) {
        lasso.dismissMenu()
        when (action) {
            BundleMenuAction.Cut -> cutSelection()
            BundleMenuAction.Copy -> copySelection()
            BundleMenuAction.Delete -> deleteSelection()
        }
    }

    // ------------------------------------------------------------------ 선택 공통 (메뉴 · 키)

    /** 선택을 복사한다. 선택이 없으면 false. */
    fun copySelection(): Boolean {
        val bundle = lasso.selection.value
        if (bundle != null) {
            clipboard.copy(bundle.ownerPageId, bundle.elementIds)
            return true
        }
        val single = singleSelection() ?: return false
        dismissSelectedElementMenus(shapeViewModel, imageViewModel)
        clipboard.copy(single.pageId, listOf(single.elementId))
        return true
    }

    /** 선택을 잘라낸다 — 복사가 성공한 뒤 그 선택이 그대로면 지운다. 선택이 없으면 false. */
    fun cutSelection(): Boolean {
        val bundle = lasso.selection.value
        if (bundle != null) {
            clipboard.copy(bundle.ownerPageId, bundle.elementIds) {
                if (lasso.selection.value == bundle) lasso.delete()
            }
            return true
        }
        val single = singleSelection() ?: return false
        dismissSelectedElementMenus(shapeViewModel, imageViewModel)
        clipboard.copy(single.pageId, listOf(single.elementId)) {
            if (singleSelection() == single) deleteSelectedElement(shapeViewModel, imageViewModel, single.shapeRequest, single.imageRequest)
        }
        return true
    }

    /** 선택을 지운다. 선택이 없으면 false. */
    fun deleteSelection(): Boolean {
        if (lasso.selection.value != null) {
            lasso.delete()
            return true
        }
        val single = singleSelection() ?: return false
        deleteSelectedElement(shapeViewModel, imageViewModel, single.shapeRequest, single.imageRequest)
        return true
    }

    // ------------------------------------------------------------------ 붙여넣기

    /**
     * 키 붙여넣기 — 누른 점이 없으므로 하이라이트 페이지(페이지 명령 대상)의 가운데에 붙인다. element 클립이 최신이 아니면 false
     * (호출자가 텍스트 붙여넣기로 보낸다).
     */
    fun pasteAtCurrentPage(): Boolean {
        if (!hasLatestClip()) return false
        paste(editorViewModel.highlightedPageId.value, point = null)
        return true
    }

    /**
     * Caret 메뉴의 붙여넣기 — element 클립이 최신이고 Caret 신호의 누른 점이 있으면 그 점에 붙이고 true, 아니면 false(텍스트
     * 붙여넣기).
     */
    fun pasteAtCaret(): Boolean {
        if (!hasLatestClip()) return false
        val press = editorViewModel.textContextMenu.caretPress ?: return false
        paste(press.pageId, press.point)
        return true
    }

    /** 올가미 모드 손가락 길게 누르기 — element 클립이 최신일 때만 그 점에 붙여넣기 메뉴를 띄운다. */
    fun onLassoLongPress(pageId: PageId, point: PointEMU) {
        if (hasLatestClip()) pasteMenuAt = PageAnchoredPoint(pageId, point)
    }

    /** 올가미 붙여넣기 메뉴의 "붙여넣기". */
    fun onPasteMenuPaste() {
        val at = pasteMenuAt ?: return
        pasteMenuAt = null
        paste(at.pageId, at.point)
    }

    /** 올가미 붙여넣기 메뉴 닫기. */
    fun onPasteMenuDismiss() {
        pasteMenuAt = null
    }

    /**
     * 선택 수명 정책이 입력 모드 전환을 반영한 뒤 — 올가미 모드로 바꾸며 미뤄 둔 붙여넣기 결과를 선택한다.
     */
    fun onInputModeApplied(mode: InputMode) {
        val pending = pendingPasteSelection ?: return
        pendingPasteSelection = null
        if (mode is InputMode.Lasso) lasso.select(pending.pageId, pending.elementIds)
    }

    private fun paste(pageId: PageId, point: PointEMU?) {
        val pasted = clipboard.paste(pageId, point) ?: return
        if (toolState.inputMode is InputMode.Lasso) {
            lasso.select(pasted.pageId, pasted.elementIds)
        } else {
            pendingPasteSelection = pasted
            toolState.inputMode = InputMode.Lasso
        }
    }

    /** 단일 선택 — 도형 또는 이미지 id 와 그 소유 페이지, 삭제 경로의 메뉴 신호 입력. */
    private data class SingleSelection(
        val pageId: PageId,
        val elementId: ElementId,
        val shapeRequest: ContextMenuRequest?,
        val imageRequest: ContextMenuRequest?,
    )

    private fun singleSelection(): SingleSelection? {
        val document = editorViewModel.document.value
        shapeViewModel.transformController.selectedId.value?.let { id ->
            val page = document.findOwnerPageId(id) ?: return null
            return SingleSelection(page, id, ContextMenuRequest(id), null)
        }
        imageViewModel.transformController.selectedId.value?.let { id ->
            val page = document.findOwnerPageId(id) ?: return null
            return SingleSelection(page, id, null, ContextMenuRequest(id))
        }
        return null
    }
}
