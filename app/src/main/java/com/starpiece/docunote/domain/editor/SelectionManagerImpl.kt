package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.Selection as SelectionModel
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.domain.editor.model.SelectionState
import com.starpiece.docunote.domain.editor.model.getActiveRange
import com.starpiece.docunote.domain.layout.model.Rectangle2D
// DOCUNOTE-149 Stage 3 (D5): SelectionState Domain 이관 완료
// → SelectionState.Range/MultiRange.bounds 가 Rectangle2D 를 직접 보유 (이전 RectF)
// → Stage 1 임시 잔존 `presentation.layout.toAndroidRectF` import 제거
// → Domain Layer Android Framework 의존 0 회복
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

    /**
     * 멀티 Paragraph 선택 정보 (DOCUNOTE-35 Stage 5)
     *
     * 여러 Paragraph에 걸친 선택을 관리합니다.
     * null이면 멀티 선택이 아님을 의미합니다.
     */
    private var multiSelection: SelectionModel.Multi? = null

    /**
     * 문서의 모든 Paragraph 목록 (멀티 선택 시 사용)
     *
     * DOCUNOTE-35 Stage 5: 멀티 선택 시 Paragraph 순서 확인용
     */
    private var documentParagraphs: List<Paragraph> = emptyList()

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
        // DOCUNOTE-149 Stage 3 (D5): SelectionState.Range.bounds 가 Rectangle2D 를 직접 보유
        // → bounds.toAndroidRectF() 변환 불필요
        val newState = SelectionState.Range(start, end, bounds)

        logStateTransition(currentState, newState, "Long Press / Handle Drag End")
        _selectionState.value = newState

        // DOCUNOTE-62 Phase 1: Paragraph 컨텍스트 저장
        currentParagraph = paragraph
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "transitionToRange: paragraph=${paragraph.id}, start=$start, end=$end")
        }
    }

    /**
     * Range/MultiRange → Hidden: Handle Drag 시작 또는 Scroll 시작 (DOCUNOTE-63 Stage 2, DOCUNOTE-48 Stage 4)
     *
     * Menu를 임시로 숨기되 Selection 정보는 보존합니다.
     *
     * DOCUNOTE-48 Stage 4: MultiRange 지원 추가
     * - Range → Hidden (previousRange 보존)
     * - MultiRange → Hidden (previousMultiRange 보존)
     * - Hidden → Hidden (기존 previous 정보 유지)
     *
     * @param preserveRange Hidden 상태로 전환 전의 Range 정보 (SelectionState.Range의 bounds는 RectF)
     *                     (null이면 현재 상태에서 추출)
     * @param preserveMultiRange Hidden 상태로 전환 전의 MultiRange 정보
     *                          (null이면 현재 상태에서 추출)
     */
    fun transitionToHidden(
        preserveRange: SelectionState.Range? = null,
        preserveMultiRange: SelectionState.MultiRange? = null
    ) {
        val currentState = _selectionState.value

        // DOCUNOTE-48 Stage 4: Range 또는 MultiRange 결정
        val (rangeToPreserve, multiRangeToPreserve) = when {
            // 1. 인자로 받은 경우: 인자 우선
            preserveRange != null -> Pair(preserveRange, null)
            preserveMultiRange != null -> Pair(null, preserveMultiRange)

            // 2. 현재 상태에서 추출
            currentState is SelectionState.Range -> Pair(currentState, null)
            currentState is SelectionState.MultiRange -> Pair(null, currentState)
            currentState is SelectionState.Hidden -> Pair(currentState.previousRange, currentState.previousMultiRange)

            else -> {
                logger.warning(TAG, "Cannot transition ${currentState::class.simpleName} → Hidden (SSoT: only Range/MultiRange can transition to Hidden)")
                return
            }
        }

        // previousRange 또는 previousMultiRange 중 하나는 반드시 non-null이어야 함
        if (rangeToPreserve == null && multiRangeToPreserve == null) {
            logger.warning(TAG, "transitionToHidden: both previousRange and previousMultiRange are null, cannot create Hidden state")
            return
        }

        val newState = SelectionState.Hidden(
            previousRange = rangeToPreserve,
            previousMultiRange = multiRangeToPreserve
        )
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
     * 선택 영역 해제 (DOCUNOTE-63 Stage 2, DOCUNOTE-35 Stage 5 업데이트)
     *
     * Selection을 None 상태로 전이합니다.
     * SSoT redesign: Collapsed 상태 제거 후 clearSelection()이 None 전이 전용 메서드가 됨.
     *
     * DOCUNOTE-35 Stage 5: 멀티 선택 정보도 초기화합니다.
     */
    override fun clearSelection() {
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "clearSelection: Transitioning to None (SSoT redesign)")
        }
        // DOCUNOTE-35 Stage 5: 멀티 선택 정보 초기화
        multiSelection = null
        documentParagraphs = emptyList()

        transitionToNone("clearSelection")
    }

    /**
     * 선택 영역 존재 여부 확인 (DOCUNOTE-62 Phase 2, DOCUNOTE-35 Stage 14)
     *
     * State Machine의 Range 또는 MultiRange 상태를 확인합니다.
     * Domain Selection이 아닌 State Machine을 SSoT로 사용합니다.
     *
     * @return Range 또는 MultiRange 상태일 때 true, 그 외 false
     */
    override fun hasSelection(): Boolean {
        val state = _selectionState.value
        val hasSelection = state is SelectionState.Range || state is SelectionState.MultiRange
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "[Stage 14] hasSelection: $hasSelection (state=${state::class.simpleName})")
        }
        return hasSelection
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

    // ========== DOCUNOTE-35 Stage 5: 멀티 Paragraph 선택 API ==========

    /**
     * 현재 선택 영역을 Selection 모델로 반환 (DOCUNOTE-35 Stage 5)
     *
     * Single 또는 Multi Selection을 반환합니다.
     * 멀티 선택이 활성화되었으면 Multi를 반환하고,
     * 그렇지 않으면 currentParagraph와 State Machine의 Range 정보로 Single을 생성합니다.
     *
     * @return 현재 Selection (Single 또는 Multi) 또는 null (선택 없음)
     */
    override fun getSelectionV2(): SelectionModel? {
        // 멀티 선택 우선 반환
        if (multiSelection != null) {
            if (BuildConfig.DEBUG) {
                logger.debug(TAG, "getSelectionV2: Returning Multi selection")
            }
            return multiSelection
        }

        // 단일 선택: State Machine Range와 currentParagraph로 Single 생성
        val rangeState = _selectionState.value.getActiveRange() ?: return null
        val paragraph = currentParagraph ?: return null

        val single = SelectionModel.Single(paragraph, rangeState.start, rangeState.end)
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "getSelectionV2: Returning Single selection (paragraph=${paragraph.id})")
        }
        return single
    }

    /**
     * 멀티 Paragraph 선택 설정 (DOCUNOTE-35 Stage 5)
     *
     * startParagraph의 startOffset에서 endParagraph의 endOffset까지
     * 여러 Paragraph에 걸친 선택을 설정합니다.
     *
     * DOCUNOTE-35 Stage 8: SelectionState.MultiRange 상태로 전환
     * - boundsPerParagraph 계산: 각 Paragraph의 선택 범위에 대한 bounds
     * - State Machine을 MultiRange 상태로 업데이트
     *
     * DOCUNOTE-35 Stage 12: positionCalculator 파라미터 추가
     * - calculateMultiRangeBounds()에 전달하여 viewport offset 적용
     *
     * @param startParagraph 선택 시작 Paragraph
     * @param startOffset 선택 시작 offset (startParagraph 기준)
     * @param endParagraph 선택 종료 Paragraph
     * @param endOffset 선택 종료 offset (endParagraph 기준)
     * @param documentParagraphs 문서의 모든 Paragraph 목록 (순서 확인용)
     * @param positionCalculator 좌표 변환기 (viewport offset 적용용, null이면 기본 변환만 수행)
     */
    override fun setSelectionMulti(
        startParagraph: Paragraph,
        startOffset: Int,
        endParagraph: Paragraph,
        endOffset: Int,
        documentParagraphs: List<Paragraph>,
        positionCalculator: com.starpiece.docunote.domain.layout.PositionCalculator?
    ) {
        // 입력 검증
        require(startOffset >= 0) { "startOffset must be non-negative: $startOffset" }
        require(endOffset >= 0) { "endOffset must be non-negative: $endOffset" }
        require(startParagraph != endParagraph) {
            "Multi selection requires different paragraphs. Use Single selection for same paragraph."
        }

        // 문서 Paragraph 목록 저장
        this.documentParagraphs = documentParagraphs

        // Multi Selection 객체 생성
        multiSelection = SelectionModel.Multi(
            startParagraph = startParagraph,
            startOffset = startOffset,
            endParagraph = endParagraph,
            endOffset = endOffset,
            documentParagraphs = documentParagraphs
        )

        // 시작 Paragraph를 currentParagraph로 설정 (Domain 작업용)
        currentParagraph = startParagraph

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "setSelectionMulti: " +
                "start=${startParagraph.id}@$startOffset, " +
                "end=${endParagraph.id}@$endOffset, " +
                "paragraphCount=${documentParagraphs.size}")
        }

        // DOCUNOTE-35 Stage 8: SelectionState.MultiRange 상태로 전환
        // boundsPerParagraph 계산: 각 Paragraph의 선택 범위에 대한 bounds
        // DOCUNOTE-35 Stage 12: positionCalculator 전달
        val boundsPerParagraph = calculateMultiRangeBounds(
            startParagraph = startParagraph,
            startOffset = startOffset,
            endParagraph = endParagraph,
            endOffset = endOffset,
            documentParagraphs = documentParagraphs,
            positionCalculator = positionCalculator
        )

        val newState = SelectionState.MultiRange(
            startParagraphId = startParagraph.id,
            startOffset = startOffset,
            endParagraphId = endParagraph.id,
            endOffset = endOffset,
            boundsPerParagraph = boundsPerParagraph
        )

        val currentState = _selectionState.value
        logStateTransition(currentState, newState, "Multi Paragraph Selection")
        _selectionState.value = newState

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "setSelectionMulti: Transitioned to MultiRange state with " +
                "${boundsPerParagraph.size} paragraphs")
        }
    }

    /**
     * 멀티 Paragraph 선택의 boundsPerParagraph 계산 (DOCUNOTE-35 Stage 8)
     *
     * 선택된 각 Paragraph의 선택 범위에 대한 bounds를 계산합니다.
     * 각 Paragraph는 문서 좌표계 기준의 RectF로 표현됩니다.
     *
     * 알고리즘:
     * 1. startParagraph: startOffset ~ 끝까지의 bounds
     * 2. 중간 Paragraphs: 0 ~ 끝까지의 bounds (전체 줄)
     * 3. endParagraph: 0 ~ endOffset까지의 bounds
     *
     * DOCUNOTE-35 Stage 12: positionCalculator 사용하여 viewport offset 적용
     * - positionCalculator.documentToScreenRect() 사용 (viewport 변환 포함)
     * - null이면 기본 CoordinateSystem.emuToPixel() 사용 (fallback)
     *
     * @param startParagraph 선택 시작 Paragraph
     * @param startOffset 선택 시작 offset (startParagraph 기준)
     * @param endParagraph 선택 끝 Paragraph
     * @param endOffset 선택 끝 offset (endParagraph 기준)
     * @param documentParagraphs 문서의 모든 Paragraph 목록
     * @param positionCalculator 좌표 변환기 (viewport offset 적용용)
     * @return Paragraph ID → Rectangle2D (화면 좌표, Platform-agnostic) 매핑
     *
     * DOCUNOTE-149 Stage 3 (D5): 반환 타입 `Map<String, android.graphics.RectF>` →
     * `Map<String, Rectangle2D>` 로 변경. SelectionState.MultiRange.boundsPerParagraph 와 동일 타입.
     */
    private fun calculateMultiRangeBounds(
        startParagraph: Paragraph,
        startOffset: Int,
        endParagraph: Paragraph,
        endOffset: Int,
        documentParagraphs: List<Paragraph>,
        positionCalculator: com.starpiece.docunote.domain.layout.PositionCalculator?
    ): Map<String, Rectangle2D> {
        val boundsPerParagraph = mutableMapOf<String, Rectangle2D>()

        if (layoutEngine == null) {
            logger.warning(TAG, "calculateMultiRangeBounds: layoutEngine is null, returning empty bounds")
            return boundsPerParagraph
        }

        // startParagraph과 endParagraph 사이의 Paragraph 목록 추출
        val startIdx = documentParagraphs.indexOfFirst { it.id == startParagraph.id }
        val endIdx = documentParagraphs.indexOfFirst { it.id == endParagraph.id }

        if (startIdx < 0 || endIdx < 0 || startIdx >= endIdx) {
            logger.error(TAG, "calculateMultiRangeBounds: Invalid paragraph indices " +
                "startIdx=$startIdx, endIdx=$endIdx")
            return boundsPerParagraph
        }

        // 선택 범위에 포함된 Paragraph 순회
        for (idx in startIdx..endIdx) {
            val paragraph = documentParagraphs[idx]

            val (rangeStart, rangeEnd) = when {
                idx == startIdx -> {
                    // 시작 Paragraph: startOffset ~ 끝까지
                    startOffset to paragraph.getTextLength()
                }
                idx == endIdx -> {
                    // 끝 Paragraph: 0 ~ endOffset까지
                    0 to endOffset
                }
                else -> {
                    // 중간 Paragraph: 0 ~ 끝까지 (전체)
                    0 to paragraph.getTextLength()
                }
            }

            // LayoutEngine으로 bounds 계산 (EMU 좌표)
            val boundsEMU = layoutEngine.getSelectionBounds(
                paragraph = paragraph,
                startOffset = rangeStart,
                endOffset = rangeEnd
            )

            if (boundsEMU != null) {
                // DOCUNOTE-35 Stage 12: positionCalculator 사용하여 viewport offset 적용
                // DOCUNOTE-149 Stage 3 (D5): Rectangle2D 직접 보유 — RectF 변환 제거
                val rect2d: Rectangle2D = if (positionCalculator != null) {
                    // PositionCalculator.documentToScreenRect() 는 Rectangle2D 반환
                    positionCalculator.documentToScreenRect(boundsEMU)
                } else {
                    // Fallback: 기본 CoordinateSystem.emuToPixel() 사용 → Rectangle2D 직접 생성
                    val dpi = CoordinateSystem.DEFAULT_DPI
                    Rectangle2D(
                        left = CoordinateSystem.emuToPixel(boundsEMU.left, dpi),
                        top = CoordinateSystem.emuToPixel(boundsEMU.top, dpi),
                        right = CoordinateSystem.emuToPixel(boundsEMU.right, dpi),
                        bottom = CoordinateSystem.emuToPixel(boundsEMU.bottom, dpi)
                    )
                }

                boundsPerParagraph[paragraph.id] = rect2d

                if (BuildConfig.DEBUG) {
                    val method = if (positionCalculator != null) "PositionCalculator" else "CoordinateSystem"
                    logger.debug(TAG, "calculateMultiRangeBounds: " +
                        "paragraph=${paragraph.id} range[$rangeStart, $rangeEnd) " +
                        "boundsEMU=$boundsEMU → boundsPixel=$rect2d (method=$method)")
                }
            } else {
                logger.warning(TAG, "calculateMultiRangeBounds: " +
                    "Failed to calculate bounds for paragraph ${paragraph.id}")
            }
        }

        return boundsPerParagraph
    }

    /**
     * 멀티 Paragraph 선택 여부 확인 (DOCUNOTE-35 Stage 5)
     *
     * 현재 선택이 여러 Paragraph에 걸쳐있는지 확인합니다.
     *
     * @return 멀티 Paragraph 선택이 활성화되어 있으면 true
     */
    override fun isMultiParagraphSelection(): Boolean {
        val isMulti = multiSelection != null
        if (BuildConfig.DEBUG && isMulti) {
            logger.debug(TAG, "isMultiParagraphSelection: true")
        }
        return isMulti
    }

    /**
     * 선택된 Paragraph 목록 반환 (DOCUNOTE-35 Stage 5)
     *
     * 멀티 Paragraph 선택 시, 선택된 모든 Paragraph를 반환합니다.
     * 단일 선택 시, 선택된 Paragraph를 포함한 리스트를 반환합니다.
     * 선택이 없으면 빈 리스트를 반환합니다.
     *
     * @return 선택된 Paragraph 목록, 선택이 없으면 빈 리스트
     */
    override fun getSelectedParagraphs(): List<Paragraph> {
        // 멀티 선택이 활성화되어 있으면 Multi에서 반환
        if (multiSelection != null) {
            val selectedParagraphs = multiSelection!!.getSelectedParagraphs()
            if (BuildConfig.DEBUG) {
                logger.debug(TAG, "getSelectedParagraphs: Multi selection, count=${selectedParagraphs.size}")
            }
            return selectedParagraphs
        }

        // 단일 선택이거나 선택이 없으면 currentParagraph로 판단
        val paragraph = currentParagraph
        if (paragraph != null && hasSelection()) {
            if (BuildConfig.DEBUG) {
                logger.debug(TAG, "getSelectedParagraphs: Single selection (paragraph=${paragraph.id})")
            }
            return listOf(paragraph)
        }

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "getSelectedParagraphs: No selection, returning empty list")
        }
        return emptyList()
    }

    // ========== DOCUNOTE-35 Stage 6: 멀티 Paragraph 선택 편집 연산 ==========

    /**
     * 멀티 Paragraph 선택 삭제 케이스 분류 (DOCUNOTE-35 Stage 17)
     *
     * 시작/끝 Paragraph의 선택 범위에 따라 4가지 케이스로 분류합니다.
     */
    private enum class MultiDeleteCase {
        FULLY_SELECTED,      // Case 1: 양쪽 모두 완전 선택 (startOffset==0, endOffset==endParagraph.length)
        START_FULLY_SELECTED, // Case 2: 시작만 완전 선택 (startOffset==0, endOffset<endParagraph.length)
        END_FULLY_SELECTED,   // Case 3: 끝만 완전 선택 (startOffset>0, endOffset==endParagraph.length)
        PARTIALLY_SELECTED    // Case 4: 부분 선택 (startOffset>0, endOffset<endParagraph.length)
    }

    /**
     * 멀티 선택 삭제 케이스 판별 (DOCUNOTE-35 Stage 17)
     *
     * @param startParagraph 시작 Paragraph
     * @param startOffset 시작 offset
     * @param endParagraph 끝 Paragraph
     * @param endOffset 끝 offset
     * @return 삭제 케이스
     */
    private fun classifyMultiDeleteCase(
        startParagraph: Paragraph,
        startOffset: Int,
        endParagraph: Paragraph,
        endOffset: Int
    ): MultiDeleteCase {
        val isStartFully = (startOffset == 0)
        val isEndFully = (endOffset == endParagraph.getTextLength())

        return when {
            isStartFully && isEndFully -> MultiDeleteCase.FULLY_SELECTED
            isStartFully -> MultiDeleteCase.START_FULLY_SELECTED
            isEndFully -> MultiDeleteCase.END_FULLY_SELECTED
            else -> MultiDeleteCase.PARTIALLY_SELECTED
        }
    }

    /**
     * 멀티 Paragraph 선택 삭제 (DOCUNOTE-35 Stage 6, Stage 17 리팩토링)
     *
     * 선택된 여러 Paragraph의 텍스트를 삭제하고 Paragraph를 병합합니다.
     *
     * Stage 17: 케이스 분류 로직 추가
     * - Case 1: 양쪽 모두 완전 선택 → deleteFullySelectedParagraphs()
     * - Case 2: 시작만 완전 선택 → TODO (Stage 18)
     * - Case 3: 끝만 완전 선택 → TODO (Stage 18)
     * - Case 4: 부분 선택 → TODO (Stage 19)
     */
    override fun deleteMultiSelection(): Boolean {
        val selection = multiSelection
        if (selection == null) {
            logger.warning(TAG, "deleteMultiSelection: No multi selection")
            return false
        }

        val startParagraph = selection.startParagraph
        val endParagraph = selection.endParagraph
        val startOffset = selection.startOffset
        val endOffset = selection.endOffset
        val selectedParagraphs = selection.getSelectedParagraphs()

        if (selectedParagraphs.isEmpty()) {
            logger.error(TAG, "deleteMultiSelection: Selected paragraphs list is empty!")
            return false
        }

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "deleteMultiSelection: " +
                "start=${startParagraph.id}@$startOffset, " +
                "end=${endParagraph.id}@$endOffset, " +
                "paragraphCount=${selectedParagraphs.size}")
        }

        // DOCUNOTE-35 Stage 17: 케이스 분류
        val deleteCase = classifyMultiDeleteCase(startParagraph, startOffset, endParagraph, endOffset)
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "[Stage 17] deleteMultiSelection: Case=$deleteCase")
        }

        // 케이스별 처리
        when (deleteCase) {
            MultiDeleteCase.FULLY_SELECTED -> {
                // Case 1: 양쪽 모두 완전 선택 - Stage 17에서 구현
                deleteFullySelectedParagraphs(startParagraph, endParagraph, selectedParagraphs)
            }
            MultiDeleteCase.START_FULLY_SELECTED -> {
                // Case 2: 시작만 완전 선택 - Stage 18에서 구현
                val section = startParagraph.parentSection
                if (section == null) {
                    logger.error(TAG, "[Stage 18] deleteMultiSelection (Case 2): startParagraph has no parent section")
                    return false
                }
                deleteStartFullySelected(section, startParagraph, endParagraph, endOffset, selectedParagraphs)
            }
            MultiDeleteCase.END_FULLY_SELECTED -> {
                // Case 3: 끝만 완전 선택 - Stage 18에서 구현
                val section = startParagraph.parentSection
                if (section == null) {
                    logger.error(TAG, "[Stage 18] deleteMultiSelection (Case 3): startParagraph has no parent section")
                    return false
                }
                deleteEndFullySelected(section, startParagraph, startOffset, endParagraph, selectedParagraphs)
            }
            MultiDeleteCase.PARTIALLY_SELECTED -> {
                // Case 4: 부분 선택 - Stage 19에서 구현
                val section = startParagraph.parentSection
                if (section == null) {
                    logger.error(TAG, "[Stage 19] deleteMultiSelection (Case 4): startParagraph has no parent section")
                    return false
                }
                deletePartiallySelected(section, startParagraph, startOffset, endParagraph, endOffset, selectedParagraphs)
            }
        }

        return true
    }

    /**
     * Case 1: 양쪽 모두 완전 선택 - 모든 선택된 Paragraph 삭제 (DOCUNOTE-35 Stage 17)
     *
     * 알고리즘:
     * 1. 선택된 모든 Paragraph를 역순으로 삭제 (인덱스 안정성 보장)
     * 2. Section이 비면 빈 Paragraph 생성
     * 3. 커서를 삭제된 위치의 다음 또는 이전 Paragraph로 이동
     *    - 다음 Paragraph 있으면 → 다음 Paragraph의 offset 0
     *    - 다음 Paragraph 없으면 → 이전 Paragraph의 끝
     *    - 둘 다 없으면 (Section 비어있음) → 새로 생성된 빈 Paragraph의 offset 0
     *
     * @param startParagraph 시작 Paragraph
     * @param endParagraph 끝 Paragraph
     * @param selectedParagraphs 선택된 모든 Paragraph 목록
     */
    private fun deleteFullySelectedParagraphs(
        startParagraph: Paragraph,
        endParagraph: Paragraph,
        selectedParagraphs: List<Paragraph>
    ) {
        val section = startParagraph.parentSection
        if (section == null) {
            logger.error(TAG, "[Stage 17] deleteFullySelectedParagraphs: startParagraph has no parent section")
            return
        }

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "[Stage 17] deleteFullySelectedParagraphs: " +
                "Deleting ${selectedParagraphs.size} paragraphs completely")
        }

        // 삭제 전 시작 Paragraph의 인덱스 저장 (커서 이동용)
        val startIndex = section.paragraphs.indexOf(startParagraph)
        if (startIndex < 0) {
            logger.error(TAG, "[Stage 17] deleteFullySelectedParagraphs: startParagraph not found in section")
            return
        }

        // Step 1: 선택된 모든 Paragraph를 역순으로 삭제 (인덱스 안정성)
        for (paragraph in selectedParagraphs.asReversed()) {
            section.removeParagraph(paragraph)
            if (BuildConfig.DEBUG) {
                logger.debug(TAG, "[Stage 17] deleteFullySelectedParagraphs: Removed paragraph ${paragraph.id}")
            }
        }

        // Step 2: Section이 비어있으면 빈 Paragraph 생성
        if (section.paragraphs.isEmpty()) {
            val emptyParagraph = Paragraph(format = com.starpiece.docunote.domain.document.model.ParagraphFormat())
            section.addParagraph(emptyParagraph)
            if (BuildConfig.DEBUG) {
                logger.debug(TAG, "[Stage 17] deleteFullySelectedParagraphs: Section was empty, created empty paragraph")
            }

            // 커서를 새로 생성된 빈 Paragraph의 offset 0으로 이동
            setCursorAndClearSelection(emptyParagraph, 0)
            return
        }

        // Step 3: 커서 이동
        // - 다음 Paragraph 있으면 → 다음 Paragraph의 offset 0
        // - 다음 Paragraph 없으면 → 이전 Paragraph의 끝
        val nextParagraph = findNextParagraph(section, startIndex - 1) // startIndex는 삭제 전 기준, 삭제 후엔 -1
        if (nextParagraph != null) {
            // 다음 Paragraph가 있음
            setCursorAndClearSelection(nextParagraph, 0)
            if (BuildConfig.DEBUG) {
                logger.debug(TAG, "[Stage 17] deleteFullySelectedParagraphs: Moved cursor to next paragraph ${nextParagraph.id} at offset 0")
            }
        } else {
            // 다음 Paragraph 없음 → 이전 Paragraph의 끝으로 이동
            val prevParagraph = findPrevParagraph(section, startIndex)
            if (prevParagraph != null) {
                val endOffset = prevParagraph.getTextLength()
                setCursorAndClearSelection(prevParagraph, endOffset)
                if (BuildConfig.DEBUG) {
                    logger.debug(TAG, "[Stage 17] deleteFullySelectedParagraphs: Moved cursor to prev paragraph ${prevParagraph.id} at offset $endOffset")
                }
            } else {
                // 이론상 여기 도달 불가 (Step 2에서 빈 Paragraph 생성했으므로)
                logger.error(TAG, "[Stage 17] deleteFullySelectedParagraphs: No paragraphs available after deletion!")
            }
        }
    }

    /**
     * 멀티 Paragraph 선택 복사 (DOCUNOTE-35 Stage 6)
     */
    override fun copyMultiSelection(): String? {
        val selection = multiSelection
        if (selection == null) {
            logger.warning(TAG, "copyMultiSelection: No multi selection")
            return null
        }

        val selectedText = selection.getSelectedText()

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "copyMultiSelection: Copied ${selectedText.length} characters")
        }

        return selectedText
    }

    /**
     * 멀티 Paragraph 선택에 서식 적용 (DOCUNOTE-35 Stage 6)
     */
    override fun applyFormatToMultiSelection(format: TextFormat): Boolean {
        val selection = multiSelection
        if (selection == null) {
            logger.warning(TAG, "applyFormatToMultiSelection: No multi selection")
            return false
        }

        val selectedParagraphs = selection.getSelectedParagraphs()
        if (selectedParagraphs.isEmpty()) {
            logger.error(TAG, "applyFormatToMultiSelection: Selected paragraphs list is empty!")
            return false
        }

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "applyFormatToMultiSelection: " +
                "paragraphCount=${selectedParagraphs.size}, format=$format")
        }

        // 각 Paragraph의 선택 범위에 서식 적용
        for ((index, paragraph) in selectedParagraphs.withIndex()) {
            val rangeStart = when {
                index == 0 -> selection.startOffset  // 첫 Paragraph: startOffset부터
                else -> 0  // 중간/마지막: 처음부터
            }

            val rangeEnd = when {
                index == selectedParagraphs.lastIndex -> selection.endOffset  // 마지막: endOffset까지
                else -> paragraph.getTextLength()  // 중간: 끝까지
            }

            if (rangeStart < rangeEnd) {
                textEditorEngine.applyFormatToRange(paragraph, rangeStart, rangeEnd, format)
                if (BuildConfig.DEBUG) {
                    logger.debug(TAG, "applyFormatToMultiSelection: Applied format to " +
                        "paragraph ${paragraph.id} range[$rangeStart, $rangeEnd)")
                }
            }
        }

        return true
    }

    /**
     * Single/Multi 통합 텍스트 추출 (DOCUNOTE-35 Stage 6)
     */
    override fun getSelectedTextV2(): String? {
        // 멀티 선택이 활성화되어 있으면 멀티 복사 사용
        if (multiSelection != null) {
            return copyMultiSelection()
        }

        // 단일 선택이면 기존 복사 사용
        if (hasSelection()) {
            return copySelection()
        }

        return null
    }

    /**
     * 두 Paragraph 병합 (멀티 선택 삭제 시 사용)
     *
     * endParagraph의 모든 Run을 startParagraph로 이동하고,
     * endParagraph를 문서에서 제거합니다.
     *
     * @param startParagraph 유지할 Paragraph
     * @param endParagraph 병합될 Paragraph (제거됨)
     */
    private fun mergeParagraphs(startParagraph: Paragraph, endParagraph: Paragraph) {
        // endParagraph의 모든 Run을 startParagraph로 이동
        val endElements = endParagraph.elements.toList()
        for (element in endElements) {
            endParagraph.removeElement(element)
            startParagraph.addElement(element)
        }

        // endParagraph를 Section에서 제거
        endParagraph.parentSection?.removeParagraph(endParagraph)

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "mergeParagraphs: Merged ${endParagraph.id} into ${startParagraph.id}")
        }
    }

    // ========== DOCUNOTE-35 Stage 16: 헬퍼 메서드 ==========

    /**
     * 주어진 Section 내에서 특정 인덱스 다음의 Paragraph를 찾습니다.
     *
     * @param section 검색 대상 Section
     * @param afterIndex 기준 인덱스 (이 인덱스 다음의 Paragraph를 찾음)
     * @return 다음 Paragraph, 없으면 null
     */
    private fun findNextParagraph(section: com.starpiece.docunote.domain.document.model.Section, afterIndex: Int): Paragraph? {
        val paragraphs = section.paragraphs
        val nextIndex = afterIndex + 1

        if (nextIndex < paragraphs.size) {
            val nextParagraph = paragraphs[nextIndex]
            if (BuildConfig.DEBUG) {
                logger.debug(TAG, "findNextParagraph: Found paragraph at index $nextIndex (id=${nextParagraph.id})")
            }
            return nextParagraph
        }

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "findNextParagraph: No paragraph after index $afterIndex (section has ${paragraphs.size} paragraphs)")
        }
        return null
    }

    /**
     * 주어진 Section 내에서 특정 인덱스 이전의 Paragraph를 찾습니다.
     *
     * @param section 검색 대상 Section
     * @param beforeIndex 기준 인덱스 (이 인덱스 이전의 Paragraph를 찾음)
     * @return 이전 Paragraph, 없으면 null
     */
    private fun findPrevParagraph(section: com.starpiece.docunote.domain.document.model.Section, beforeIndex: Int): Paragraph? {
        val prevIndex = beforeIndex - 1

        if (prevIndex >= 0) {
            val paragraphs = section.paragraphs
            if (prevIndex < paragraphs.size) {
                val prevParagraph = paragraphs[prevIndex]
                if (BuildConfig.DEBUG) {
                    logger.debug(TAG, "findPrevParagraph: Found paragraph at index $prevIndex (id=${prevParagraph.id})")
                }
                return prevParagraph
            }
        }

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "findPrevParagraph: No paragraph before index $beforeIndex")
        }
        return null
    }

    /**
     * Case 2: 시작만 완전 선택 삭제 (DOCUNOTE-35 Stage 18)
     *
     * 시작 Paragraph는 완전히 선택되고 (startOffset == 0),
     * 끝 Paragraph는 부분적으로 선택된 경우 (endOffset < endParagraph.length).
     *
     * 알고리즘:
     * 1. 끝 Paragraph의 앞부분 (0 ~ endOffset) 삭제
     * 2. 중간 Paragraph 역순 삭제 (끝에서 시작으로)
     * 3. 시작 Paragraph 전체 삭제
     * 4. 커서를 끝 Paragraph의 offset 0으로 이동
     *
     * 병합 불필요: 시작 Paragraph가 완전히 삭제되므로 병합할 대상 없음
     *
     * @param section 작업 대상 Section
     * @param startParagraph 시작 Paragraph
     * @param endParagraph 끝 Paragraph
     * @param endOffset 끝 Paragraph의 선택 종료 offset
     * @param selectedParagraphs 선택된 모든 Paragraph 목록
     */
    private fun deleteStartFullySelected(
        section: com.starpiece.docunote.domain.document.model.Section,
        startParagraph: Paragraph,
        endParagraph: Paragraph,
        endOffset: Int,
        selectedParagraphs: List<Paragraph>
    ) {
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "[Stage 18] deleteStartFullySelected: " +
                "startParagraph=${startParagraph.id}, " +
                "endParagraph=${endParagraph.id}@$endOffset, " +
                "paragraphCount=${selectedParagraphs.size}")
        }

        // Step 1: 끝 Paragraph의 앞부분 (0 ~ endOffset) 삭제
        textEditorEngine.deleteRange(endParagraph, 0, endOffset)
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "[Stage 18] deleteStartFullySelected: Deleted front part of endParagraph [0, $endOffset)")
        }

        // Step 2: 중간 Paragraph 역순 삭제 (끝에서 시작으로, endParagraph 제외)
        // selectedParagraphs는 [startParagraph, middle..., endParagraph] 순서
        val middleParagraphs = selectedParagraphs.filterNot { it == startParagraph || it == endParagraph }
        for (paragraph in middleParagraphs.asReversed()) {
            section.removeParagraph(paragraph)
            if (BuildConfig.DEBUG) {
                logger.debug(TAG, "[Stage 18] deleteStartFullySelected: Removed middle paragraph ${paragraph.id}")
            }
        }

        // Step 3: 시작 Paragraph 전체 삭제
        section.removeParagraph(startParagraph)
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "[Stage 18] deleteStartFullySelected: Removed startParagraph ${startParagraph.id}")
        }

        // Step 4: 커서를 끝 Paragraph의 offset 0으로 이동
        setCursorAndClearSelection(endParagraph, 0)
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "[Stage 18] deleteStartFullySelected: Set cursor to endParagraph ${endParagraph.id} at offset 0")
        }
    }

    /**
     * Case 3: 끝만 완전 선택 삭제 (DOCUNOTE-35 Stage 18)
     *
     * 시작 Paragraph는 부분적으로 선택되고 (startOffset > 0),
     * 끝 Paragraph는 완전히 선택된 경우 (endOffset == endParagraph.length).
     *
     * 알고리즘:
     * 1. 끝 Paragraph 전체 삭제
     * 2. 중간 Paragraph 역순 삭제 (끝에서 시작으로)
     * 3. 시작 Paragraph의 뒷부분 (startOffset ~ end) 삭제
     * 4. 커서를 시작 Paragraph의 startOffset 위치로 이동
     *
     * 병합 불필요: 끝 Paragraph가 완전히 삭제되므로 병합할 대상 없음
     *
     * @param section 작업 대상 Section
     * @param startParagraph 시작 Paragraph
     * @param startOffset 시작 Paragraph의 선택 시작 offset
     * @param endParagraph 끝 Paragraph
     * @param selectedParagraphs 선택된 모든 Paragraph 목록
     */
    private fun deleteEndFullySelected(
        section: com.starpiece.docunote.domain.document.model.Section,
        startParagraph: Paragraph,
        startOffset: Int,
        endParagraph: Paragraph,
        selectedParagraphs: List<Paragraph>
    ) {
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "[Stage 18] deleteEndFullySelected: " +
                "startParagraph=${startParagraph.id}@$startOffset, " +
                "endParagraph=${endParagraph.id}, " +
                "paragraphCount=${selectedParagraphs.size}")
        }

        // Step 1: 끝 Paragraph 전체 삭제
        section.removeParagraph(endParagraph)
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "[Stage 18] deleteEndFullySelected: Removed endParagraph ${endParagraph.id}")
        }

        // Step 2: 중간 Paragraph 역순 삭제 (끝에서 시작으로, startParagraph 제외)
        // selectedParagraphs는 [startParagraph, middle..., endParagraph] 순서
        val middleParagraphs = selectedParagraphs.filterNot { it == startParagraph || it == endParagraph }
        for (paragraph in middleParagraphs.asReversed()) {
            section.removeParagraph(paragraph)
            if (BuildConfig.DEBUG) {
                logger.debug(TAG, "[Stage 18] deleteEndFullySelected: Removed middle paragraph ${paragraph.id}")
            }
        }

        // Step 3: 시작 Paragraph의 뒷부분 (startOffset ~ end) 삭제
        val startParagraphLength = startParagraph.getTextLength()
        textEditorEngine.deleteRange(startParagraph, startOffset, startParagraphLength)
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "[Stage 18] deleteEndFullySelected: Deleted back part of startParagraph [$startOffset, $startParagraphLength)")
        }

        // Step 4: 커서를 시작 Paragraph의 startOffset 위치로 이동
        setCursorAndClearSelection(startParagraph, startOffset)
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "[Stage 18] deleteEndFullySelected: Set cursor to startParagraph ${startParagraph.id} at offset $startOffset")
        }
    }

    /**
     * Case 4: 양쪽 모두 부분 선택 삭제 (DOCUNOTE-35 Stage 19)
     *
     * 시작 Paragraph도 부분적으로 선택되고 (startOffset > 0),
     * 끝 Paragraph도 부분적으로 선택된 경우 (endOffset < endParagraph.length).
     *
     * 알고리즘:
     * 1. 중간 Paragraph들 역순 삭제
     * 2. 끝 Paragraph의 앞부분 (0 ~ endOffset) 삭제
     * 3. 시작 Paragraph의 뒷부분 (startOffset ~ end) 삭제
     * 4. 시작 Paragraph와 끝 Paragraph 병합 (기존 mergeParagraphs 사용)
     * 5. 커서를 병합 지점 (startOffset)으로 이동
     *
     * @param section 작업 대상 Section
     * @param startParagraph 시작 Paragraph
     * @param startOffset 시작 Paragraph의 선택 시작 offset
     * @param endParagraph 끝 Paragraph
     * @param endOffset 끝 Paragraph의 선택 종료 offset
     * @param selectedParagraphs 선택된 모든 Paragraph 목록
     */
    private fun deletePartiallySelected(
        section: com.starpiece.docunote.domain.document.model.Section,
        startParagraph: Paragraph,
        startOffset: Int,
        endParagraph: Paragraph,
        endOffset: Int,
        selectedParagraphs: List<Paragraph>
    ) {
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "[Stage 19] deletePartiallySelected: " +
                "startParagraph=${startParagraph.id}@$startOffset, " +
                "endParagraph=${endParagraph.id}@$endOffset, " +
                "paragraphCount=${selectedParagraphs.size}")
        }

        // Step 1: 중간 Paragraph들 역순 삭제
        // selectedParagraphs는 [startParagraph, middle..., endParagraph] 순서
        val middleParagraphs = selectedParagraphs.filterNot { it == startParagraph || it == endParagraph }
        for (paragraph in middleParagraphs.asReversed()) {
            section.removeParagraph(paragraph)
            if (BuildConfig.DEBUG) {
                logger.debug(TAG, "[Stage 19] deletePartiallySelected: Removed middle paragraph ${paragraph.id}")
            }
        }

        // Step 2: 끝 Paragraph의 앞부분 (0 ~ endOffset) 삭제
        textEditorEngine.deleteRange(endParagraph, 0, endOffset)
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "[Stage 19] deletePartiallySelected: Deleted front part of endParagraph [0, $endOffset)")
        }

        // Step 3: 시작 Paragraph의 뒷부분 (startOffset ~ end) 삭제
        val startParagraphLength = startParagraph.getTextLength()
        textEditorEngine.deleteRange(startParagraph, startOffset, startParagraphLength)
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "[Stage 19] deletePartiallySelected: Deleted back part of startParagraph [$startOffset, $startParagraphLength)")
        }

        // Step 4: 시작 Paragraph와 끝 Paragraph 병합
        mergeParagraphs(startParagraph, endParagraph)
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "[Stage 19] deletePartiallySelected: Merged endParagraph ${endParagraph.id} into startParagraph ${startParagraph.id}")
        }

        // Step 5: 커서를 병합 지점 (startOffset)으로 이동
        setCursorAndClearSelection(startParagraph, startOffset)
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "[Stage 19] deletePartiallySelected: Set cursor to startParagraph ${startParagraph.id} at offset $startOffset")
        }
    }

    /**
     * 커서를 지정된 위치로 설정하고 선택을 해제합니다.
     *
     * 삭제 연산 후 일관된 커서 위치 설정에 사용됩니다.
     *
     * @param paragraph 커서를 설정할 Paragraph
     * @param offset 커서 offset (Paragraph 기준)
     */
    private fun setCursorAndClearSelection(paragraph: Paragraph, offset: Int) {
        val section = paragraph.parentSection
        if (section == null) {
            logger.error(TAG, "setCursorAndClearSelection: Paragraph has no parent section")
            return
        }

        // Paragraph offset → (Run, Run offset) 매핑
        val (run, _) = paragraph.mapToRun(offset)
        val cursorPosition = DocumentPosition(
            section = section,
            paragraph = paragraph,
            run = run,
            offset = offset
        )

        // 커서 설정
        textEditorEngine.setCursorPosition(cursorPosition)

        // 선택 해제
        clearSelection()

        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "setCursorAndClearSelection: Set cursor to paragraph=${paragraph.id}, offset=$offset")
        }
    }

    companion object {
        private const val TAG = "SelectionManager"
    }
}
