package com.starpiece.docunote.domain.editor

import android.graphics.PointF
import android.graphics.RectF
import android.util.Log
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.Selection as SelectionModel
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.ui.selection.SelectionState
import com.starpiece.docunote.ui.selection.getActiveRange
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * SelectionManager 구현
 *
 * TextEditorEngine과 협력하여 선택 영역을 관리합니다.
 *
 * 설계 문서: DOCUNOTE-33 선택 영역 구현 계획 Section 2.2.1
 * Phase 2 (DOCUNOTE-58): SelectionState State Machine 통합
 *
 * @property textEditorEngine 텍스트 편집 엔진 (의존성)
 * @property layoutEngine 레이아웃 엔진 (Paragraph bounds 계산용, Phase 2 추가)
 *
 * 사용 예시:
 * ```kotlin
 * val textEditorEngine = TextEditorEngineImpl(...)
 * val layoutEngine = LayoutEngineImpl(...)
 * val selectionManager = SelectionManagerImpl(textEditorEngine, layoutEngine)
 *
 * // 선택 영역 설정
 * selectionManager.setSelection(paragraph, 0, 5)
 *
 * // 선택 영역 삭제
 * selectionManager.deleteSelection()
 *
 * // 서식 적용
 * selectionManager.applyFormatToSelection(TextFormat(bold = true))
 *
 * // 선택 영역 bounds 가져오기 (Phase 2)
 * val bounds = selectionManager.getSelectionBounds()
 *
 * // Phase 2: State Machine 사용
 * val state = selectionManager.selectionState.value
 * if (state.shouldShowContextMenu()) {
 *     // Show context menu
 * }
 * ```
 */
class SelectionManagerImpl(
    private val textEditorEngine: TextEditorEngine,
    private val layoutEngine: com.starpiece.docunote.domain.layout.LayoutEngine? = null
) : SelectionManager {

    // ========== Phase 1/1.5: 기존 Selection 관리 ==========

    /**
     * 현재 선택 영역
     *
     * null이면 선택 영역이 없는 상태입니다.
     * SelectionModel.isEmpty()가 true이면 빈 선택 영역입니다.
     */
    private var currentSelection: SelectionModel? = null

    /**
     * 현재 선택 영역의 Paragraph 컨텍스트
     *
     * State Machine의 Range/Collapsed 상태와 동기화되며,
     * Clipboard 작업 시 참조됩니다.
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
        Log.d(TAG, "State Transition [$event]: ${from::class.simpleName} → ${to::class.simpleName}")
        Log.v(TAG, "  From: $from")
        Log.v(TAG, "  To:   $to")
    }

    /**
     * None → Collapsed: Tap 이벤트로 cursor 이동
     *
     * @param paragraph Cursor가 속한 Paragraph (DOCUNOTE-62 Phase 1)
     * @param offset Cursor 위치 (절대 offset)
     * @param position Cursor의 화면 좌표
     */
    fun transitionToCollapsed(paragraph: Paragraph, offset: Int, position: PointF) {
        val currentState = _selectionState.value
        val newState = SelectionState.Collapsed(offset, position)

        logStateTransition(currentState, newState, "Tap (cursor move)")
        _selectionState.value = newState

        // DOCUNOTE-62 Phase 1: Paragraph 컨텍스트 저장
        currentParagraph = paragraph
        Log.d(TAG, "transitionToCollapsed: paragraph=${paragraph.id}, offset=$offset")

        // 기존 Selection 데이터 업데이트 (호환성)
        // Note: Collapsed 상태에서는 currentSelection을 null로 설정
        // (Phase 1/1.5에서는 선택이 없는 것으로 처리)
        currentSelection = null
    }

    /**
     * None/Collapsed → Range: Long Press 또는 Handle Drag로 텍스트 선택
     *
     * @param paragraph Selection이 속한 Paragraph (DOCUNOTE-62 Phase 1)
     * @param start Selection 시작 offset
     * @param end Selection 끝 offset
     * @param bounds Selection 영역의 bounds (Run 레벨 정밀 좌표, 화면 좌표)
     */
    fun transitionToRange(paragraph: Paragraph, start: Int, end: Int, bounds: RectF) {
        require(start < end) { "transitionToRange requires start < end, got start=$start end=$end" }

        val currentState = _selectionState.value
        val newState = SelectionState.Range(start, end, bounds)

        logStateTransition(currentState, newState, "Long Press / Handle Drag End")
        _selectionState.value = newState

        // DOCUNOTE-62 Phase 1: Paragraph 컨텍스트 저장
        currentParagraph = paragraph
        Log.d(TAG, "transitionToRange: paragraph=${paragraph.id}, start=$start, end=$end")

        // 기존 Selection 데이터 업데이트 (호환성)
        // Note: currentSelection은 null로 유지 (State Machine이 Selection 정보를 관리)
        // 필요 시 getActiveRange()로 Range 정보 추출 가능
    }

    /**
     * Range/Collapsed → Hidden: Handle Drag 시작 또는 Scroll 시작
     *
     * Menu를 임시로 숨기되 Selection 정보는 보존합니다.
     *
     * @param preserveRange Hidden 상태로 전환 전의 Range 정보 (null이면 현재 상태에서 추출)
     */
    fun transitionToHidden(preserveRange: SelectionState.Range? = null) {
        val currentState = _selectionState.value

        // previousRange 결정: 인자로 받거나 현재 상태에서 추출
        val rangeToPreserve = preserveRange ?: when (currentState) {
            is SelectionState.Range -> currentState
            is SelectionState.Hidden -> currentState.previousRange
            is SelectionState.Collapsed -> {
                // Collapsed에서 Hidden으로 전이: Collapsed 정보로 Range 생성
                // bounds는 임시 값 (Drag 중 업데이트됨)
                SelectionState.Range(
                    start = currentState.offset,
                    end = currentState.offset + 1,  // 최소 길이 1 (Range 조건 만족)
                    bounds = RectF(currentState.position.x, currentState.position.y,
                        currentState.position.x + 1f, currentState.position.y + 20f)
                )
            }
            else -> {
                Log.w(TAG, "Cannot transition ${currentState::class.simpleName} → Hidden")
                return
            }
        }

        val newState = SelectionState.Hidden(rangeToPreserve)
        logStateTransition(currentState, newState, "Handle Drag Start / Scroll Start")
        _selectionState.value = newState

        // 기존 Selection 데이터는 유지 (호환성)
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
        Log.d(TAG, "transitionToNone: currentParagraph cleared")

        // 기존 Selection 데이터 초기화 (호환성)
        currentSelection = null
    }

    /**
     * Hidden → Range/Collapsed: Handle Drag 완료 또는 Scroll 완료
     *
     * Drag/Scroll 완료 후 Selection 길이에 따라 Range 또는 Collapsed로 전이합니다.
     *
     * @param paragraph Selection이 속한 Paragraph (DOCUNOTE-62 Phase 1)
     * @param start 최종 Selection 시작 offset
     * @param end 최종 Selection 끝 offset
     * @param bounds 최종 Selection 영역의 bounds
     */
    fun transitionFromHiddenToRangeOrCollapsed(paragraph: Paragraph, start: Int, end: Int, bounds: RectF) {
        val currentState = _selectionState.value

        if (currentState !is SelectionState.Hidden) {
            Log.w(TAG, "transitionFromHiddenToRangeOrCollapsed called but current state is not Hidden")
            // 그래도 처리 (회복 가능)
        }

        if (start == end) {
            // Collapsed 상태로 전이
            transitionToCollapsed(paragraph, start, PointF(bounds.left, bounds.top))
        } else {
            // Range 상태로 전이
            transitionToRange(paragraph, start, end, bounds)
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

    // ========== 기존 메서드 (Phase 1/1.5 호환성 유지) ==========

    override fun getSelection(): SelectionModel? = currentSelection

    override fun setSelection(paragraph: Paragraph, startOffset: Int, endOffset: Int) {
        // 정규화 (역방향 선택 처리)
        val (start, end) = if (startOffset > endOffset) {
            endOffset to startOffset
        } else {
            startOffset to endOffset
        }

        currentSelection = SelectionModel(paragraph, start, end)

        Log.d(TAG, "setSelection() - paragraph=${paragraph.id}, [$start, $end), length=${end - start}")
    }

    override fun clearSelection() {
        currentSelection = null
        Log.d(TAG, "clearSelection()")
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
        Log.d(TAG, "hasSelection: $hasRange (state=${_selectionState.value})")
        return hasRange
    }

    /**
     * 선택 영역 삭제 (DOCUNOTE-62 Phase 3)
     *
     * State Machine Range 상태와 currentParagraph를 사용하여
     * 선택된 텍스트를 삭제합니다.
     *
     * 삭제 후 Collapsed 상태로 전이합니다.
     *
     * @return 삭제 성공 여부
     */
    override fun deleteSelection(): Boolean {
        val state = _selectionState.value
        if (state !is SelectionState.Range) {
            Log.w(TAG, "deleteSelection: No Range state")
            return false
        }

        val paragraph = currentParagraph
        if (paragraph == null) {
            Log.e(TAG, "deleteSelection: currentParagraph is null!")
            return false
        }

        Log.d(TAG, "deleteSelection: paragraph=${paragraph.id}, range=${state.start}-${state.end}")

        // TextEditorEngine에 삭제 위임 (Run 분할/병합 로직 포함)
        textEditorEngine.deleteRange(paragraph, state.start, state.end)

        // Collapsed 상태로 전이 (삭제 후 커서는 시작 위치로 이동)
        transitionToCollapsed(paragraph, state.start, PointF(state.bounds.left, state.bounds.top))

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
            Log.w(TAG, "copySelection: No Range state")
            return null
        }

        val paragraph = currentParagraph
        if (paragraph == null) {
            Log.e(TAG, "copySelection: currentParagraph is null!")
            return null
        }

        // Paragraph 전체 텍스트에서 선택 영역만 추출
        val fullText = paragraph.getText()
        val text = if (state.end <= fullText.length) {
            fullText.substring(state.start, state.end)
        } else {
            Log.w(TAG, "copySelection: Range out of bounds, adjusting")
            fullText.substring(state.start, fullText.length.coerceAtMost(state.end))
        }

        Log.d(TAG, "copySelection: paragraph=${paragraph.id}, text='$text'")

        return text
    }

    override fun pasteAtSelection(text: String) {
        val selection = currentSelection

        if (selection != null && !selection.isEmpty()) {
            // 선택 영역이 있으면 삭제 후 삽입
            deleteSelection()
        }

        // 현재 커서 위치에 텍스트 삽입
        textEditorEngine.insertText(text)

        Log.d(TAG, "pasteAtSelection() - text='$text'")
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
            Log.w(TAG, "applyFormatToSelection: No Range state")
            return false
        }

        val paragraph = currentParagraph
        if (paragraph == null) {
            Log.e(TAG, "applyFormatToSelection: currentParagraph is null!")
            return false
        }

        Log.d(TAG, "applyFormatToSelection: paragraph=${paragraph.id}, format=$format")

        // TextEditorEngine에 서식 적용 위임 (Run 분할/병합 로직 포함)
        textEditorEngine.applyFormatToRange(paragraph, state.start, state.end, format)

        return true
    }

    override fun getSelectionBounds(): com.starpiece.docunote.domain.layout.model.RectEMU? {
        val selection = currentSelection ?: return null
        if (selection.isEmpty()) return null

        // LayoutEngine이 없으면 null 반환 (MVP Phase 2에서는 optional)
        val engine = layoutEngine ?: run {
            Log.w(TAG, "getSelectionBounds() - LayoutEngine not available")
            return null
        }

        // DOCUNOTE-58 Phase 1.5 Phase 2: Run 레벨 정밀 bounds 계산
        // LayoutEngine.getSelectionBounds()를 사용하여 실제 텍스트 폭 측정
        val selectionBounds = engine.getSelectionBounds(
            paragraph = selection.paragraph,
            startOffset = selection.startOffset,
            endOffset = selection.endOffset
        )

        Log.d(TAG, "getSelectionBounds() - paragraph=${selection.paragraph.id}, " +
            "selection=[${selection.startOffset}, ${selection.endOffset}), " +
            "length=${selection.endOffset - selection.startOffset}, " +
            "bounds=$selectionBounds")

        // Phase 1.5 Phase 2: 정밀한 selection bounds 반환
        // TextRenderer를 통해 실제 텍스트 폭이 반영됨 (3158px → ~100-200px)
        return selectionBounds
    }

    companion object {
        private const val TAG = "SelectionManager"
    }
}
