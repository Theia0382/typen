package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.Selection as SelectionModel
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.domain.layout.model.Rectangle2D
import com.starpiece.docunote.presentation.compose.selection.SelectionState
import com.starpiece.docunote.presentation.compose.selection.getActiveRange
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * SelectionManager 구현
 *
 * TextEditorEngine과 협력하여 선택 영역을 관리합니다.
 *
 * **State Machine을 Single Source of Truth (SSoT)로 사용**:
 * - SelectionState: UI 상태 관리 (None, Collapsed, Range, Hidden)
 * - currentParagraph: Domain 작업용 Paragraph 컨텍스트
 *
 * 설계 문서: DOCUNOTE-33 선택 영역 구현 계획 Section 2.2.1
 * - Phase 2 (DOCUNOTE-58): SelectionState State Machine 통합
 * - Phase 1-6 (DOCUNOTE-62): State Machine SSoT 마이그레이션 완료
 *
 * @property textEditorEngine 텍스트 편집 엔진 (의존성)
 * @property layoutEngine 레이아웃 엔진 (Paragraph bounds 계산용)
 *
 * 사용 예시:
 * ```kotlin
 * val textEditorEngine = TextEditorEngineImpl(...)
 * val layoutEngine = LayoutEngineImpl(...)
 * val selectionManager = SelectionManagerImpl(textEditorEngine, layoutEngine)
 *
 * // State Machine 기반 Selection 생성
 * selectionManager.transitionToRange(paragraph, 0, 5, bounds)
 *
 * // State Machine 상태 확인
 * val state = selectionManager.selectionState.value
 * if (state.shouldShowContextMenu()) {
 *     // Show context menu
 * }
 *
 * // Selection 작업
 * if (selectionManager.hasSelection()) {
 *     selectionManager.deleteSelection()
 *     selectionManager.copySelection()
 *     selectionManager.applyFormatToSelection(TextFormat(bold = true))
 * }
 * ```
 */
class SelectionManagerImpl(
    private val textEditorEngine: TextEditorEngine,
    private val layoutEngine: com.starpiece.docunote.domain.layout.LayoutEngine? = null,
    private val logger: Logger
) : SelectionManager {

    // ========== State Machine SSoT (DOCUNOTE-62 Phase 1-4) ==========

    /**
     * 현재 선택 영역의 Paragraph 컨텍스트
     *
     * State Machine은 UI 상태(offsets, bounds)만 관리하므로,
     * Domain 작업(복사, 삭제, 서식)에 필요한 Paragraph 참조는 별도 관리합니다.
     *
     * DOCUNOTE-62 Phase 1: Paragraph 컨텍스트 추가
     */
    private var currentParagraph: Paragraph? = null

    // ========== Phase 2: State Machine 추가 (DOCUNOTE-58) ==========

    /**
     * 현재 Selection 상태 (State Machine)
     *
     * Phase 2: Context Menu 표시 여부를 명시적으로 관리하기 위해 추가
     */
    private val _selectionState = MutableStateFlow<SelectionState>(SelectionState.None)

    /**
     * 현재 Selection 상태 관찰용 (UI에서 사용)
     */
    val selectionState: StateFlow<SelectionState> = _selectionState.asStateFlow()

    // ========== 상태 전이 함수 (State Transition API) - Phase 2 ==========

    /**
     * 현재 Selection 상태를 로깅 (디버깅용)
     */
    private fun logStateTransition(from: SelectionState, to: SelectionState, event: String) {
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "State Transition [$event]: ${from::class.simpleName} → ${to::class.simpleName}")
        }
        if (BuildConfig.DEBUG) {
            logger.verbose(TAG, "  From: $from")
        }
        if (BuildConfig.DEBUG) {
            logger.verbose(TAG, "  To:   $to")
        }
    }


    /**
     * None → Range: Long Press 또는 Handle Drag로 텍스트 선택 (DOCUNOTE-63 Stage 2)
     *
     * Domain 규칙:
     * - start < end: 정상 Range 전이
     * - start == end: clearSelection() 자동 라우팅 (빈 선택, Defense in Depth)
     * - start > end: 오류 (호출자 버그)
     *
     * @param paragraph Selection이 속한 Paragraph
     * @param start Selection 시작 offset
     * @param end Selection 끝 offset
     * @param bounds Selection 영역의 bounds (화면 좌표, Platform-independent)
     */
    fun transitionToRange(paragraph: Paragraph, start: Int, end: Int, bounds: Rectangle2D) {
        // ✅ Defense in Depth: start == end auto-routing to None
        if (start == end) {
            if (BuildConfig.DEBUG) {
                logger.debug(TAG, "transitionToRange: start == end, auto-routing to None (SSoT redesign)")
            }
            clearSelection()
            return
        }

        // Domain 규칙: Range는 start < end
        require(start < end) { "transitionToRange requires start < end, got start=$start end=$end" }

        val currentState = _selectionState.value
        val newState = SelectionState.Range(start, end, bounds.toAndroidRectF())

        logStateTransition(currentState, newState, "Long Press / Handle Drag End")
        _selectionState.value = newState

        // DOCUNOTE-62 Phase 1: Paragraph 컨텍스트 저장
        currentParagraph = paragraph
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "transitionToRange: paragraph=${paragraph.id}, start=$start, end=$end")
        }
    }

    /**
     * Range → Hidden: Handle Drag 시작 또는 Scroll 시작 (DOCUNOTE-63 Stage 2)
     *
     * Menu를 임시로 숨기되 Selection 정보는 보존합니다.
     *
     * @param preserveRange Hidden 상태로 전환 전의 Range 정보 (SelectionState.Range의 bounds는 RectF)
     *                     (null이면 현재 상태에서 추출)
     */
    fun transitionToHidden(preserveRange: SelectionState.Range? = null) {
        val currentState = _selectionState.value

        // previousRange 결정: 인자로 받거나 현재 상태에서 추출
        val rangeToPreserve = preserveRange ?: when (currentState) {
            is SelectionState.Range -> currentState
            is SelectionState.Hidden -> currentState.previousRange
            else -> {
                logger.warning(TAG, "Cannot transition ${currentState::class.simpleName} → Hidden (SSoT: only Range can transition to Hidden)")
                return
            }
        }

        val newState = SelectionState.Hidden(rangeToPreserve)
        logStateTransition(currentState, newState, "Handle Drag Start / Scroll Start")
        _selectionState.value = newState
    }

    /**
     * Any → None: Selection 해제 (Tap outside, Text Change)
     */
    fun transitionToNone(reason: String = "Tap outside") {
        val currentState = _selectionState.value

        if (currentState is SelectionState.None) {
            // 이미 None 상태면 무시 (불필요한 로그 방지)
            return
        }

        val newState = SelectionState.None
        logStateTransition(currentState, newState, reason)
        _selectionState.value = newState

        // DOCUNOTE-62 Phase 1: Paragraph 컨텍스트 정리
        currentParagraph = null
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "transitionToNone: currentParagraph cleared")
        }
    }

    /**
     * Hidden → Range/None: Handle Drag 완료 또는 Scroll 완료 (DOCUNOTE-63 Stage 2)
     *
     * Drag/Scroll 완료 후 Selection 길이에 따라 Range 또는 None으로 전이합니다.
     *
     * @param paragraph Selection이 속한 Paragraph (DOCUNOTE-62 Phase 1)
     * @param finalStart 최종 Selection 시작 offset
     * @param finalEnd 최종 Selection 끝 offset
     * @param bounds 최종 Selection 영역의 bounds (Platform-independent)
     */
    fun transitionFromHidden(paragraph: Paragraph, finalStart: Int, finalEnd: Int, bounds: Rectangle2D) {
        val currentState = _selectionState.value

        if (currentState !is SelectionState.Hidden) {
            logger.warning(TAG, "transitionFromHidden called but current state is not Hidden")
            // 그래도 처리 (회복 가능)
        }

        if (finalStart == finalEnd) {
            // None 상태로 전이 (SSoT redesign: no Collapsed state)
            if (BuildConfig.DEBUG) {
                logger.debug(TAG, "transitionFromHidden: finalStart == finalEnd, transitioning to None")
            }
            clearSelection()
        } else {
            // Range 상태로 전이
            transitionToRange(paragraph, finalStart, finalEnd, bounds)
        }
    }

    // ========== Helper 함수 - Phase 2 ==========

    /**
     * 현재 상태가 Context Menu를 표시해야 하는지 여부
     */
    fun shouldShowContextMenu(): Boolean = _selectionState.value.shouldShowContextMenu()

    /**
     * 현재 상태가 Selection Highlight를 표시해야 하는지 여부
     */
    fun shouldShowSelectionHighlight(): Boolean = _selectionState.value.shouldShowSelectionHighlight()

    /**
     * 현재 상태가 Selection Handles를 표시해야 하는지 여부
     */
    fun shouldShowSelectionHandles(): Boolean = _selectionState.value.shouldShowSelectionHandles()

    /**
     * 현재 Range 정보 추출 (Range 또는 Hidden 상태에서)
     */
    fun getActiveRange(): SelectionState.Range? = _selectionState.value.getActiveRange()

    /**
     * 빈 단락 선택 여부 확인 (DOCUNOTE-88 Stage 23)
     *
     * 현재 선택이 커서 상태(start == end)이고
     * 현재 단락이 비어있는지 확인합니다.
     *
     * 사용 시점:
     * - SelectionLayer에서 빈 단락 시각적 피드백 표시
     *
     * @return 빈 단락이 선택되었으면 true
     */
    fun isEmptyParagraphSelected(): Boolean {
        // Range 상태가 아니면 빈 단락 선택 아님
        val rangeState = _selectionState.value.getActiveRange()
        if (rangeState != null && rangeState.start != rangeState.end) {
            // 실제 텍스트 선택 중 (커서 아님)
            return false
        }

        // Paragraph 확인
        val paragraph = currentParagraph ?: return false

        // 단락이 비어있는지
        val isEmpty = paragraph.isEmpty()

        if (BuildConfig.DEBUG && isEmpty) {
            logger.debug(TAG, "[Stage 23] Empty paragraph selected: paragraph=${paragraph.id}")
        }

        return isEmpty
    }

    // ========== Legacy Methods (Interface Contract - Phase 6) ==========
    // These methods remain to satisfy SelectionManager interface contract
    // but are deprecated for direct use. Use State Machine API instead.

    /**
     * 현재 선택 영역 가져오기
     *
     * @deprecated State Machine을 사용하세요. selectionState.value.getActiveRange()로 Range 정보를 얻거나
     * currentParagraph로 Paragraph 컨텍스트를 얻을 수 있습니다.
     */
    @Deprecated(
        message = "Use State Machine instead: selectionState.value and currentParagraph",
        replaceWith = ReplaceWith("selectionState.value.getActiveRange()"),
        level = DeprecationLevel.WARNING
    )
    override fun getSelection(): SelectionModel? {
        logger.warning(TAG, "getSelection() is deprecated. Use selectionState instead.")
        val rangeState = _selectionState.value.getActiveRange() ?: return null
        val paragraph = currentParagraph ?: return null
        return SelectionModel.Single(paragraph, rangeState.start, rangeState.end)
    }

    /**
     * 선택 영역 설정
     *
     * @deprecated State Machine transition을 사용하세요. transitionToRange(paragraph, start, end, bounds)를 호출하세요.
     *
     * DOCUNOTE-90 Stage 25: 이 메서드는 deprecated되었습니다.
     * - TextEditorViewModel에서 아직 사용 중이므로 ERROR가 아닌 WARNING 유지
     * - 추후 ViewModel 리팩토링 시 완전히 제거 예정
     */
    @Deprecated(
        message = "Use State Machine transitions: transitionToRange(paragraph, start, end, bounds) with actual bounds",
        replaceWith = ReplaceWith("transitionToRange(paragraph, startOffset, endOffset, bounds)"),
        level = DeprecationLevel.WARNING
    )
    override fun setSelection(paragraph: Paragraph, startOffset: Int, endOffset: Int) {
        logger.warning(TAG, "setSelection() is deprecated. Use transitionToRange() with actual bounds instead.")

        // 정규화 (역방향 선택 처리)
        val (start, end) = if (startOffset > endOffset) {
            endOffset to startOffset
        } else {
            startOffset to endOffset
        }

        // 임시 호환성: State Machine으로 위임
        // bounds는 placeholder (실제로는 LayoutEngine에서 계산해야 함)
        val bounds = Rectangle2D(0f, 0f, 100f, 20f)
        transitionToRange(paragraph, start, end, bounds)
    }

    /**
     * 선택 영역 해제 (DOCUNOTE-63 Stage 2)
     *
     * Selection을 None 상태로 전이합니다.
     * SSoT redesign: Collapsed 상태 제거 후 clearSelection()이 None 전이 전용 메서드가 됨.
     */
    override fun clearSelection() {
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "clearSelection: Transitioning to None (SSoT redesign)")
        }
        transitionToNone("clearSelection")
    }

    /**
     * 선택 영역 존재 여부 확인 (DOCUNOTE-62 Phase 2)
     *
     * State Machine의 Range 상태를 확인합니다.
     * Domain Selection이 아닌 State Machine을 SSoT로 사용합니다.
     *
     * @return Range 상태일 때 true, 그 외 false
     */
    override fun hasSelection(): Boolean {
        val hasRange = _selectionState.value is SelectionState.Range
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "hasSelection: $hasRange (state=${_selectionState.value})")
        }
        return hasRange
    }

    /**
     * 선택 영역 삭제 (DOCUNOTE-63 Stage 2)
     *
     * State Machine Range 상태와 currentParagraph를 사용하여
     * 선택된 텍스트를 삭제합니다.
     *
     * 삭제 후 None 상태로 전이합니다 (SSoT redesign).
     *
     * @return 삭제 성공 여부
     */
    override fun deleteSelection(): Boolean {
        val state = _selectionState.value
        if (state !is SelectionState.Range) {
            logger.warning(TAG, "deleteSelection: No Range state")
            return false
        }

        val paragraph = currentParagraph
        if (paragraph == null) {
            logger.error(TAG, "deleteSelection: currentParagraph is null!")
            return false
        }

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "deleteSelection: paragraph=${paragraph.id}, range=${state.start}-${state.end}")
        }

        // TextEditorEngine에 삭제 위임 (Run 분할/병합 로직 포함)
        textEditorEngine.deleteRange(paragraph, state.start, state.end)

        // 커서를 삭제 시작 위치로 이동
        val section = paragraph.parentSection
        if (section != null) {
            // Paragraph offset → (Run, Run offset) 매핑
            val (run, _) = paragraph.mapToRun(state.start)
            val cursorPosition = DocumentPosition(
                section = section,
                paragraph = paragraph,
                run = run,
                offset = state.start
            )
            textEditorEngine.setCursorPosition(cursorPosition)
            if (BuildConfig.DEBUG) {
                logger.debug(TAG, "deleteSelection: Moved cursor to position ${state.start}")
            }
        } else {
            logger.warning(TAG, "deleteSelection: Cannot move cursor - paragraph has no parent section")
        }

        // None 상태로 전이 (SSoT redesign: no Collapsed state)
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "deleteSelection: Transitioning to None after deletion")
        }
        clearSelection()

        return true
    }

    /**
     * 선택 영역 복사 (DOCUNOTE-62 Phase 3)
     *
     * State Machine Range 상태와 currentParagraph를 사용하여
     * 선택된 텍스트를 Clipboard에 복사합니다.
     *
     * @return 복사된 텍스트, 없으면 null
     */
    override fun copySelection(): String? {
        val state = _selectionState.value
        if (state !is SelectionState.Range) {
            logger.warning(TAG, "copySelection: No Range state")
            return null
        }

        val paragraph = currentParagraph
        if (paragraph == null) {
            logger.error(TAG, "copySelection: currentParagraph is null!")
            return null
        }

        // Paragraph 전체 텍스트에서 선택 영역만 추출
        val fullText = paragraph.getText()
        val text = if (state.end <= fullText.length) {
            fullText.substring(state.start, state.end)
        } else {
            logger.warning(TAG, "copySelection: Range out of bounds, adjusting")
            fullText.substring(state.start, fullText.length.coerceAtMost(state.end))
        }

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "copySelection: paragraph=${paragraph.id}, text='$text'")
        }

        return text
    }

    override fun pasteAtSelection(text: String) {
        // State Machine 확인 - Range 상태면 선택 영역 삭제
        if (hasSelection()) {
            deleteSelection()
        }

        // 현재 커서 위치에 텍스트 삽입
        textEditorEngine.insertText(text)

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "pasteAtSelection() - text='$text'")
        }
    }

    /**
     * 선택 영역에 포맷 적용 (DOCUNOTE-62 Phase 3)
     *
     * State Machine Range 상태와 currentParagraph를 사용하여
     * 선택된 텍스트에 스타일을 적용합니다.
     *
     * @param format 적용할 TextFormat
     * @return 포맷 적용 성공 여부
     */
    override fun applyFormatToSelection(format: TextFormat): Boolean {
        val state = _selectionState.value
        if (state !is SelectionState.Range) {
            logger.warning(TAG, "applyFormatToSelection: No Range state")
            return false
        }

        val paragraph = currentParagraph
        if (paragraph == null) {
            logger.error(TAG, "applyFormatToSelection: currentParagraph is null!")
            return false
        }

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "applyFormatToSelection: paragraph=${paragraph.id}, format=$format")
        }

        // TextEditorEngine에 서식 적용 위임 (Run 분할/병합 로직 포함)
        textEditorEngine.applyFormatToRange(paragraph, state.start, state.end, format)

        return true
    }

    /**
     * 선택 영역 bounds 가져오기 (DOCUNOTE-62 Phase 4)
     *
     * State Machine Range 상태와 currentParagraph를 사용하여
     * EMU 좌표계의 selection bounds를 계산합니다.
     *
     * @return Selection bounds (EMU 좌표계), 없으면 null
     */
    override fun getSelectionBounds(): com.starpiece.docunote.domain.layout.model.RectEMU? {
        // State Machine에서 Range 추출
        val rangeState = _selectionState.value.getActiveRange() ?: return null

        // Paragraph 컨텍스트 확인
        val paragraph = currentParagraph ?: run {
            logger.warning(TAG, "getSelectionBounds() - No currentParagraph available")
            return null
        }

        // LayoutEngine 확인
        val engine = layoutEngine ?: run {
            logger.warning(TAG, "getSelectionBounds() - LayoutEngine not available")
            return null
        }

        // Run 레벨 정밀 bounds 계산
        val selectionBounds = engine.getSelectionBounds(
            paragraph = paragraph,
            startOffset = rangeState.start,
            endOffset = rangeState.end
        )

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "getSelectionBounds() - paragraph=${paragraph.id}, " +
                "selection=[${rangeState.start}, ${rangeState.end}), " +
                "bounds=$selectionBounds")
        }

        return selectionBounds
    }

    companion object {
        private const val TAG = "SelectionManager"
    }
}
