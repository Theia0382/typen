package com.starpiece.docunote.presentation.compose.screens.editor

import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.DeletePageTarget
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.PreparedPaste
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.application.viewmodel.element.ContextMenuRequest
import com.starpiece.docunote.application.viewmodel.element.LassoKind
import com.starpiece.docunote.domain.document.OverlayReorder
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.ParagraphFormatPatch
import com.starpiece.docunote.domain.editor.TextFormatPatch
import com.starpiece.docunote.domain.editor.TextFormatToggle
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.layout.ViewportHoldAnchor
import com.starpiece.docunote.domain.model.FontSizePresets
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.screens.model.ImageStyleTarget
import com.starpiece.docunote.presentation.compose.screens.model.SelectedElementDeleteTarget
import com.starpiece.docunote.presentation.compose.screens.model.ShapeStyleTarget
import com.starpiece.docunote.presentation.compose.screens.model.TextContextMenuAction
import com.starpiece.docunote.presentation.compose.screens.model.resolveImageStyleTarget
import com.starpiece.docunote.presentation.compose.screens.model.resolveSelectedElementDeleteTarget
import com.starpiece.docunote.presentation.compose.screens.model.resolveShapeStyleTarget
import com.starpiece.docunote.presentation.compose.toolbar.resolvePenConfigChange
import com.starpiece.docunote.presentation.compose.toolbar.toggledLassoKinds
import com.starpiece.docunote.presentation.compose.util.ImeInputCoordinator
import com.starpiece.docunote.presentation.compose.util.applyToolbarTextFormat
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.logging.AndroidLogger

/**
 * 텍스트 클립보드 동작 — 편집 진입 호스트가 클립보드 host 에 결선해 화면에 내린 콜백 묶음(UI 조립 Spec §4.5).
 *
 * @property cut 잘라내기.
 * @property copy 복사.
 * @property paste 붙여넣기.
 * @property delete 선택 삭제.
 */
internal class EditorClipboardActions(
    val cut: () -> Unit,
    val copy: () -> Unit,
    val paste: () -> Unit,
    val delete: () -> Unit,
)

/**
 * 편집 화면의 명령 허브 — 툴바(HOME · DRAW · INSERT · LAYOUT) 콜백과 선택 element · 텍스트 컨텍스트 메뉴 명령을 편집 ·
 * 보조 ViewModel 호출로 옮긴다(UI 조립 Spec §12.2). 문서 변이는 전부 ViewModel 의 dispatch 경로로 간다(UI-INV1).
 *
 * 입력의 읽기 시점은 호출부 결선과 같게 둔다 — 화면이 composition 에서 읽어 둔 값(배치 모드 여부 · LAYOUT 탭이 표시한 기준
 * 페이지 설정 · 메뉴 신호 · 선택 element 값)은 메서드 인자로 받고, 호출 순간의 값이 필요한 상태(도구 상태 · ViewModel 의
 * StateFlow 값)만 허브가 그 자리에서 읽는다.
 *
 * @param editorViewModel 편집 세션 ViewModel.
 * @param shapeViewModel 도형 ViewModel.
 * @param imageViewModel 이미지 ViewModel.
 * @param toolState 입력 모드 · 손가락 펜 · 펜 설정 · 도구별 기억.
 * @param imeSession IME 세션 상태기계 — 도형 도구 선택이 세션을 끈다.
 * @param imeCoordinator 조합 버퍼 소유자 — 조합 중 서식 적용 · 문단 서식의 재기준선 dispatch 와 텍스트 메뉴의 조합 확정 · 버퍼 초기화.
 * @param clipboard 호출 시점의 클립보드 동작 묶음(화면 인자가 바뀌면 최신 묶음).
 * @param diagnostics DEBUG 로그의 "inputMode=… collapsedBefore=…" 문면 공급.
 * @param elementPasteAtCaret Caret 메뉴의 붙여넣기를 element 클립 붙여넣기로 처리했으면 true — 아니면 텍스트 붙여넣기다.
 */
internal class EditorCommandHub(
    private val editorViewModel: EditorViewModel,
    private val shapeViewModel: ShapeViewModel,
    private val imageViewModel: ImageViewModel,
    private val toolState: EditorToolState,
    private val imeSession: ImeSessionController,
    private val imeCoordinator: ImeInputCoordinator,
    private val clipboard: () -> EditorClipboardActions,
    private val diagnostics: () -> String,
    private val elementPasteAtCaret: () -> Boolean = { false },
) {
    // ------------------------------------------------------------------ HOME

    /** 서식 토글 — 조합 중이면 조합 구간에 먼저 적용한다([applyToolbarTextFormat]). */
    fun onFormatToggled(toggle: TextFormatToggle, enabled: Boolean) {
        applyToolbarTextFormat(toggle.patch(enabled), imeCoordinator, editorViewModel::dispatch)
    }

    /** 글자 크기(pt). */
    fun onFontSizeChanged(fontSizePt: Float) {
        applyToolbarTextFormat(
            TextFormatPatch(fontSize = FontSizePresets.toHalfPoints(fontSizePt)),
            imeCoordinator,
            editorViewModel::dispatch
        )
    }

    /** 문단 정렬 — 텍스트 · 커서를 바꾸지 않는 명령이라 조합 버퍼 소유자의 재기준선 경로로 보낸다(조합 유지). */
    fun onAlignmentChanged(alignment: TextAlignment) {
        imeCoordinator.dispatchTextNeutral(EditorCommand.ApplyParagraphFormat(ParagraphFormatPatch(alignment = alignment)))
    }

    /** 문단 줄 간격(배수) — 정렬과 같은 경로. */
    fun onLineSpacingChanged(lineSpacing: Float) {
        imeCoordinator.dispatchTextNeutral(EditorCommand.ApplyParagraphFormat(ParagraphFormatPatch(lineSpacing = lineSpacing)))
    }

    /** 글자 색(ARGB). */
    fun onColorSelected(argbColor: Int) {
        applyToolbarTextFormat(TextFormatPatch(color = argbColor), imeCoordinator, editorViewModel::dispatch)
    }

    // ------------------------------------------------------------------ DRAW

    /**
     * 펜 설정 변경 — 배치 모드면 먼저 취소하고(손글씨 도구로의 전환), 도구별 기억과 함께 새 설정을 확정한다
     * ([resolvePenConfigChange]). DRAW 탭의 펜 종류 · 색 · 두께 변경이 이 상태를 바꾸면 DRAW 탭 표시와 입력 계층(획 경로)의
     * 라이브 획 시작 · 확정에 쓰이는 펜 설정이 함께 바뀐다.
     *
     * @param placementActive 화면이 composition 에서 읽은 배치 모드 여부.
     */
    fun onPenConfigChanged(newConfig: PenConfig, placementActive: Boolean) {
        if (placementActive) imageViewModel.cancelPlacement()
        // 올가미 모드에서 펜 · 지우개를 고르면 그 도구로 돌아간다(올가미 모드에서는 색 · 두께 섹션이 숨겨져 있어 이 변경은 펜 종류
        //   선택뿐이다). 도형 도구 무장 중에는 입력 모드를 건드리지 않는다.
        if (toolState.inputMode is InputMode.Lasso) toolState.inputMode = InputMode.TextInput
        val (resolvedConfig, updatedMemory) =
            resolvePenConfigChange(toolState.penConfig, newConfig, toolState.penToolMemory)
        toolState.penConfig = resolvedConfig
        toolState.penToolMemory = updatedMemory
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                EDITOR_SCREEN_LOG_TAG,
                "PenConfig changed: " +
                    "penType=${resolvedConfig.penType}, color=${resolvedConfig.color}, " +
                    "baseWidth=${resolvedConfig.baseWidth}"
            )
        }
    }

    /**
     * 손가락 펜 전환 — 배치 모드를 취소한다(손가락 입력의 뜻이 바뀐다).
     *
     * @param placementActive 화면이 composition 에서 읽은 배치 모드 여부.
     */
    fun onFingerAsPenEnabledChanged(enabled: Boolean, placementActive: Boolean) {
        if (placementActive) imageViewModel.cancelPlacement()
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                EDITOR_SCREEN_LOG_TAG,
                "fingerAsPenEnabled toggled: " +
                    "old=${toolState.fingerAsPenEnabled} → new=$enabled"
            )
        }
        toolState.fingerAsPenEnabled = enabled
    }

    /**
     * 올가미 도구 선택 — 올가미 모드로 들어가며 IME 세션을 끈다(올가미 모드의 한 손가락은 올가미라 텍스트 입력 위치를 놓을 수
     * 없다). 배치 모드면 먼저 취소한다. 이미 올가미 모드면 아무것도 하지 않는다(펜 · 지우개를 골라야 나간다).
     *
     * @param placementActive 화면이 composition 에서 읽은 배치 모드 여부.
     */
    fun onLassoToolSelected(placementActive: Boolean) {
        if (toolState.inputMode is InputMode.Lasso) return
        if (placementActive) imageViewModel.cancelPlacement()
        toolState.inputMode = InputMode.Lasso
        imeSession.deactivate(ImeSessionTrigger.LASSO_TOOL)
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(EDITOR_SCREEN_LOG_TAG, "InputMode → Lasso")
        }
    }

    /** 올가미 종류 필터 칸 하나를 켜고 끈다 — 마지막 하나는 끌 수 없다([toggledLassoKinds]). */
    fun onLassoKindToggled(kind: LassoKind) {
        toolState.lassoKinds = toggledLassoKinds(toolState.lassoKinds, kind)
    }

    // ------------------------------------------------------------------ INSERT

    /**
     * 도형 도구 선택 — 이미 도형 그리기 모드에서 같은 도구를 다시 고르면 텍스트 입력으로 풀고(토글), 그 밖에는 도구를 바꿔
     * 도형 그리기 모드로 들어가며 IME 세션을 끈다. 배치 모드면 먼저 취소한다.
     *
     * @param placementActive 화면이 composition 에서 읽은 배치 모드 여부.
     */
    fun onShapeTypeChanged(shapeType: ShapeType, placementActive: Boolean) {
        if (placementActive) imageViewModel.cancelPlacement()
        // 판정은 [ShapeViewModel.setShapeType] 호출 *전* 에 한다 — setShapeType 이 selectedShapeType 를 즉시 갱신하므로,
        //   비교를 먼저 하지 않으면 항상 같은 도구 판정으로 잘못 토글된다.
        val isReselectSameTool =
            toolState.inputMode is InputMode.ShapeDrawing &&
                shapeViewModel.selectedShapeType.value == shapeType
        if (isReselectSameTool) {
            // 같은 도구 재선택 → 모드 해제(토글). 도구 종류는 유지해(setShapeType 미호출) 다음 진입 때 같은 도구가 선택돼
            //   있다. INSERT 탭의 도구 강조는 입력 모드 전이로 함께 풀린다.
            toolState.inputMode = InputMode.TextInput
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(
                    EDITOR_SCREEN_LOG_TAG,
                    "ShapeType re-selected: $shapeType, " +
                        "InputMode → TextInput (toggle off)"
                )
            }
        } else {
            shapeViewModel.setShapeType(shapeType)
            toolState.inputMode = InputMode.ShapeDrawing
            imeSession.deactivate(ImeSessionTrigger.SHAPE_TOOL)
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(
                    EDITOR_SCREEN_LOG_TAG,
                    "ShapeType changed: $shapeType, " +
                        "InputMode → ShapeDrawing"
                )
            }
        }
    }

    /**
     * 도형 스타일 — 도형이 선택돼 있으면 그 도형에, 아니면 다음 그리기에 적용한다([resolveShapeStyleTarget]).
     *
     * @param selectedShape 호출 순간의 선택 도형.
     */
    fun onShapeStyleChanged(shapeStyle: ShapeStyle, selectedShape: ShapeElement?) {
        // 판정 1회 바인딩 — when 분기와 DEBUG 로그가 같은 판정값을 쓴다(호출부는 선택 도형 State 를 호출 순간 한 번 읽어 넘긴다).
        val target = resolveShapeStyleTarget(selectedShape)
        when (target) {
            ShapeStyleTarget.SELECTED_ELEMENT -> shapeViewModel.updateSelectedStyle(shapeStyle)
            ShapeStyleTarget.NEXT_DRAW -> shapeViewModel.setStyle(shapeStyle)
        }
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                EDITOR_SCREEN_LOG_TAG,
                "ShapeStyle changed: target=$target, " +
                    "lineColor=${shapeStyle.lineStyle.color}, " +
                    "lineWidth=${shapeStyle.lineStyle.width}"
            )
        }
    }

    /**
     * 이미지 스타일 — 이미지가 선택돼 있을 때만 그 이미지에 적용한다([resolveImageStyleTarget]).
     *
     * @param selectedImage 호출 순간의 선택 이미지.
     */
    fun onImageStyleChanged(imageStyle: ImageStyle, selectedImage: ImageElement?) {
        val target = resolveImageStyleTarget(selectedImage)
        when (target) {
            ImageStyleTarget.SELECTED_ELEMENT -> imageViewModel.updateSelectedImageStyle(imageStyle)
            // 패널 게이트로 정상 도달 불가 — emit↔deselect race 방어.
            ImageStyleTarget.NONE -> Unit
        }
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                EDITOR_SCREEN_LOG_TAG,
                "ImageStyle changed: target=$target, " +
                    "border=${imageStyle.border}"
            )
        }
    }

    /**
     * 새 페이지 삽입 — 대상(하이라이트 페이지의 소유 PermanentPage chain 뒤)은 ViewModel 이 해상한다, 항상 활성. 삽입은 커서를
     * 새 페이지로 옮기므로 화면은 커서 추종으로 따라간다.
     */
    fun onPageInsertRequested() {
        editorViewModel.insertNewPageAfterCurrentPage()
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(EDITOR_SCREEN_LOG_TAG, "insertNewPageAfterCurrentPage dispatched")
        }
    }

    /**
     * 페이지 삭제 요청(파괴적 삭제 + 조건부 확인) — 호출 시점에 삭제 대상(하이라이트 페이지 — VM 파생)을 스냅숏한다. 대상이
     * 없으면 무동작, 빈 페이지면 확인 없이 바로 지우고, 파괴될 내용이 있으면 확인을 받을 대상을 돌려준다(확인 대화상자 상태는
     * 화면 소유 — 확인은 같은 스냅숏의 pageId 로 [confirmPageDelete]). 화면 유지 앵커는 페이지 앵커만 싣는다(text = null) —
     * 화면은 삭제한 슬롯에 남는다.
     *
     * @param viewportAnchor 명령 직전 화면 중앙 자리 — 바로 지울 때만 부른다.
     * @return 확인이 필요한 대상(없으면 null).
     */
    fun onPageDeleteRequested(viewportAnchor: () -> ViewportHoldAnchor?): DeletePageTarget? {
        val target = editorViewModel.deletePageTarget.value
        if (target == null) {
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(EDITOR_SCREEN_LOG_TAG, "deletePage skipped: highlighted page unresolved")
            }
            return null
        }
        if (target.contentEmpty) {
            editorViewModel.deletePage(target.pageId, viewportAnchor()?.copy(text = null))
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(EDITOR_SCREEN_LOG_TAG, "deletePage dispatched (empty page, no confirm) page#=${target.pageNumber}")
            }
            return null
        }
        return target
    }

    /**
     * 확인 대화상자에서 페이지 삭제를 확정한다.
     *
     * @param viewportAnchor 명령 직전 화면 중앙 자리(페이지 앵커만 싣는다).
     */
    fun confirmPageDelete(target: DeletePageTarget, viewportAnchor: () -> ViewportHoldAnchor?) {
        editorViewModel.deletePage(target.pageId, viewportAnchor()?.copy(text = null))
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(EDITOR_SCREEN_LOG_TAG, "deletePage dispatched (confirmed via dialog) page#=${target.pageNumber}")
        }
    }

    // ------------------------------------------------------------------ LAYOUT

    /**
     * LAYOUT 탭의 페이지 설정 적용 — 기준 설정은 탭이 표시한 값(조립 세대)이어야 base 대조가 의미를 갖는다.
     *
     * @param basePageSettings 화면이 composition 에서 읽어 탭에 표시한 기준 페이지 설정.
     * @param viewportHold 명령 직전 화면 중앙 자리.
     */
    fun onPageSettingsChanged(basePageSettings: PageSettings, newPageSettings: PageSettings, viewportHold: ViewportHoldAnchor?) {
        editorViewModel.applyPageSettingsToCurrentPage(
            basePageSettings = basePageSettings,
            newPageSettings = newPageSettings,
            viewportHold = viewportHold
        )
    }

    // ------------------------------------------------------------------ 선택 element 메뉴

    /**
     * 선택 element 삭제 — 메뉴 신호가 가리키는 종류의 선택만 지우고 두 메뉴 신호를 닫는다.
     *
     * @param shapeMenuRequest 호출 순간의 도형 메뉴 신호.
     * @param imageMenuRequest 호출 순간의 이미지 메뉴 신호.
     */
    fun onSelectedElementDelete(shapeMenuRequest: ContextMenuRequest?, imageMenuRequest: ContextMenuRequest?) {
        deleteSelectedElement(shapeViewModel, imageViewModel, shapeMenuRequest, imageMenuRequest)
    }

    /** 선택 이미지 crop 진입 — 메뉴를 닫는다. */
    fun onSelectedElementCrop() {
        imageViewModel.beginImageCrop()
        dismissElementMenus()
    }

    /** 선택 element 겹침 순서 조정(INSERT 탭 "순서" 섹션) — 메뉴는 그대로 둔다. */
    fun onSelectedElementReorder(reorder: OverlayReorder) {
        shapeViewModel.reorderSelectedShape(reorder)
        imageViewModel.reorderSelectedImage(reorder)
    }

    /** 메뉴의 겹침 순서 조정 — 조정 뒤 메뉴를 닫는다. */
    fun onSelectedElementMenuReorder(reorder: OverlayReorder) {
        onSelectedElementReorder(reorder)
        dismissElementMenus()
    }

    /** 선택 element 메뉴 닫기. */
    fun onSelectedElementDismiss() {
        dismissElementMenus()
    }

    // ------------------------------------------------------------------ 텍스트 메뉴

    /**
     * 텍스트 컨텍스트 메뉴 동작 — 클립보드 host 위임 또는 전체 선택 dispatch.
     *
     * 붙여넣기는 Caret 메뉴에서 element 클립이 시스템 클립보드의 최신이면 element 붙여넣기([elementPasteAtCaret])가 먼저다.
     *
     * IME 프롤로그 · 에필로그를 함께 지킨다: 전체 선택은 선택 생산자(I-EE7)라 dispatch 직전 조합을 확정하고(메뉴가 떠 있는
     * 동안 조합이 활성일 수 없다는 추론에 기대지 않는다 — editor Spec §24.7), 복사를 뺀 동작은 실행 직후 IME 버퍼를
     * 초기화한다(잘라내기 · 붙여넣기 · 삭제는 문서를 바꾸고, 전체 선택은 선택을 새로 세운다). 전체 선택을 뺀 동작은 끝에 선택을
     * 접는다 — 전체 선택은 방금 세운 선택을 남긴다.
     */
    fun onTextContextMenuAction(action: TextContextMenuAction) {
        if (action == TextContextMenuAction.SelectAll) imeCoordinator.finalizeComposingIfActive()
        val actions = clipboard()
        // Caret 메뉴에서 element 클립이 최신이면 누른 점에 element 를 붙인다(텍스트 붙여넣기 대신) — 마무리(선택 접기 · 버퍼
        //   초기화)는 텍스트 붙여넣기와 같다.
        val elementPasted = action == TextContextMenuAction.Paste && elementPasteAtCaret()
        if (!elementPasted) when (action) {
            // 클립보드 동작은 편집 진입 호스트의 클립보드 host 에 위임한다. 전체 선택은 클립보드와 무관하다.
            TextContextMenuAction.Cut -> actions.cut()
            TextContextMenuAction.Copy -> actions.copy()
            TextContextMenuAction.Paste -> actions.paste()
            TextContextMenuAction.SelectAll -> editorViewModel.dispatch(EditorCommand.SelectPageText)
            TextContextMenuAction.Delete -> actions.delete()
        }
        log(action.name.lowercase())
        // 전체 선택은 방금 세운 선택을 소거하지 않는다(editor Spec §24.4, editor Spec §24.5 의 유일한 예외) — dispatch 가 동기
        //   완주하므로 이 시점에는 이미 비-collapsed selection 이 서 있고, 조건 없이 collapse 를 부르면 그 선택이 즉시 접힌다.
        if (action != TextContextMenuAction.SelectAll) editorViewModel.collapseSelectionIfActive()
        if (action != TextContextMenuAction.Copy) imeCoordinator.resetBuffer()
    }

    /**
     * 준비가 끝난 흐름 조각 붙여넣기의 적용 — 키 경로의 클립보드 동작과 같은 IME 규율로 감싼다(editor Spec §24.4 · ADR-0295).
     *
     * 적용 직전 조합을 확정하고(준비 중 사용자가 조합을 시작했어도 그 글자가 먼저 문서에 확정된다), 적용 뒤 IME 버퍼를 초기화해
     * 재기준선이 붙여 넣은 문서를 보게 한다 — 이 초기화가 없으면 문서 밖 변경으로 기대 모델이 어긋나 다음 IME 제거 편집이
     * 거부될 수 있다. 메뉴 · 키 경로의 직후 선택 접기 · 버퍼 초기화는 진입(`paste()`) 직후에 이미 돌았다 — 적용은 진입 시점
     * 선택을 쓰므로 그 접힘이 범위 대체를 막지 않는다.
     */
    fun onPreparedPaste(prepared: PreparedPaste) {
        imeCoordinator.finalizeComposingIfActive()
        editorViewModel.applyPreparedPaste(prepared)
        imeCoordinator.resetBuffer()
        log("preparedPaste")
    }

    /** 텍스트 컨텍스트 메뉴 닫기 — 선택을 접는다. */
    fun onTextContextMenuDismiss() {
        log("dismiss")
        editorViewModel.collapseSelectionIfActive()
    }

    /** 메뉴가 열린 동안의 back — element 메뉴를 닫고 텍스트 선택을 접는다(UI 조립 Spec §12.4 back 행). */
    fun onMenuBack() {
        dismissElementMenus()
        log("back")
        editorViewModel.collapseSelectionIfActive()
    }

    private fun dismissElementMenus() {
        dismissSelectedElementMenus(shapeViewModel, imageViewModel)
    }

    private fun log(trigger: String) = logSelectionLifecycleTrigger(trigger, diagnostics)
}

/**
 * 선택 element 삭제 — 메뉴 신호가 가리키는 종류의 선택만 지우고 두 메뉴 신호를 닫는다. 메뉴 "삭제"([EditorCommandHub]) 와
 * element 잘라내기 · 키 삭제([ElementEditActions])가 함께 쓰는 단일 경로다.
 *
 * @param shapeMenuRequest 도형 메뉴 신호(키 경로는 선택 id 로 만든 값).
 * @param imageMenuRequest 이미지 메뉴 신호.
 */
internal fun deleteSelectedElement(
    shapeViewModel: ShapeViewModel,
    imageViewModel: ImageViewModel,
    shapeMenuRequest: ContextMenuRequest?,
    imageMenuRequest: ContextMenuRequest?,
) {
    when (resolveSelectedElementDeleteTarget(shapeMenuRequest, imageMenuRequest)) {
        SelectedElementDeleteTarget.SHAPE -> shapeViewModel.deleteSelectedShape()
        SelectedElementDeleteTarget.IMAGE -> imageViewModel.deleteSelectedImage()
        SelectedElementDeleteTarget.NONE -> Unit
    }
    dismissSelectedElementMenus(shapeViewModel, imageViewModel)
}

/** 도형 · 이미지 메뉴 신호를 닫는다(멱등). */
internal fun dismissSelectedElementMenus(shapeViewModel: ShapeViewModel, imageViewModel: ImageViewModel) {
    shapeViewModel.dismissContextMenu()
    imageViewModel.dismissContextMenu()
}
