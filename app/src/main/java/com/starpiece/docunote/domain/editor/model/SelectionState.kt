package com.starpiece.docunote.domain.editor.model

import com.starpiece.docunote.domain.layout.model.Point2D
import com.starpiece.docunote.domain.layout.model.Rectangle2D

/**
 * 텍스트 Selection 상태를 나타내는 Sealed Class (재설계 v2.0 - SSoT)
 *
 * Clean Architecture (DOCUNOTE-149 Stage 3, D5 + UDQ-3):
 * - Domain Layer 도메인 모델 — Platform-agnostic (Rectangle2D / Point2D 사용)
 * - 이전 위치 (`presentation/compose/selection/SelectionState.kt`) 에서 Domain 으로 이관
 * - bounds 타입: `android.graphics.RectF` → `Rectangle2D`
 * - 좌표 타입: `android.graphics.PointF` → `Point2D`
 * - Compose / Canvas API 변환은 Presentation Layer 의 [com.starpiece.docunote.presentation.layout.toAndroidRectF]
 *   / [com.starpiece.docunote.presentation.layout.toAndroidPointF] 사용
 *
 * 책임:
 * - 선택 영역 상태 관리 (Range, MultiRange)
 * - Context Menu 표시 여부 결정
 * - Selection Highlight 렌더링 정보 제공
 *
 * 커서 위치는 SelectionState에 저장하지 않음.
 * 항상 TextEditorEngine.getCursorPosition()에서 조회.
 *
 * ## 상태 전이 규칙 (재설계)
 * - None → Range: Long Press (단일 Paragraph 선택)
 * - None → MultiRange: Multi Paragraph 선택
 * - Range → Hidden: Handle Drag Start / Scroll Start
 * - MultiRange → Hidden: Handle Drag Start / Scroll Start
 * - Hidden → Range: Handle Drag End / Scroll End (start != end, 단일 Paragraph)
 * - Hidden → MultiRange: Handle Drag End / Scroll End (멀티 Paragraph)
 * - Hidden → None: Handle Drag End (start == end)
 * - Range → None: Tap (selection 해제)
 * - MultiRange → None: Tap (selection 해제)
 *
 * @see com.starpiece.docunote.domain.editor.SelectionManager
 * @see com.starpiece.docunote.domain.editor.TextEditorEngine (커서 위치 SSoT)
 */
sealed class SelectionState {

    /**
     * None: Selection이 없는 상태
     *
     * - Context Menu 표시 안 함
     * - Selection Highlight 없음
     * - Selection Handle 없음
     * - 커서는 표시됨 (TextEditorEngine 기준)
     *
     * ## 진입 조건
     * - 앱 시작 시 (초기 상태)
     * - Selection 영역 밖 Tap (Selection 해제)
     * - Text Change 이벤트
     * - Handle Drag 완료 후 start == end (Hidden → None)
     */
    data object None : SelectionState()

    /**
     * Range: 텍스트가 선택된 상태 (Selection 길이 > 0, 단일 Paragraph)
     *
     * - Context Menu 표시 (위 중앙)
     * - Selection Highlight 표시
     * - Selection Handles 표시 (양쪽)
     *
     * ## 진입 조건
     * - Long Press 후 텍스트 선택 (None → Range)
     * - Handle Drag 완료 후 start != end, 단일 Paragraph (Hidden → Range)
     * - Scroll 완료 후 start != end, 단일 Paragraph (Hidden → Range)
     *
     * @param start Selection 시작 offset (절대 offset)
     * @param end Selection 끝 offset (절대 offset)
     * @param bounds Selection 영역의 bounds (Run 레벨 정밀 좌표, Platform-agnostic)
     */
    data class Range(
        val start: Int,
        val end: Int,
        val bounds: Rectangle2D
    ) : SelectionState() {
        init {
            require(start >= 0) { "Range start must be >= 0, got $start" }
            require(end >= 0) { "Range end must be >= 0, got $end" }
            require(start < end) { "Range state requires start < end, got start=$start end=$end" }
        }

        /**
         * Selection 길이 (문자 수)
         */
        val length: Int get() = end - start

        /**
         * Context Menu를 표시할 위치 계산
         *
         * @param menuHeight Context Menu의 높이
         * @return Context Menu 좌상단 좌표 (Platform-agnostic Point2D)
         */
        fun calculateMenuPosition(menuHeight: Float): Point2D {
            return Point2D(
                x = bounds.centerX,            // Selection 가로 중앙
                y = bounds.top - menuHeight    // Selection 위쪽
            )
        }
    }

    /**
     * MultiRange: 여러 Paragraph에 걸친 텍스트 선택 상태
     *
     * - Context Menu 표시 (선택 영역 위 중앙)
     * - Selection Highlight 표시 (모든 Paragraph에 걸쳐)
     * - Selection Handles 표시 (시작/끝 위치)
     *
     * ## 진입 조건
     * - Long Press 후 여러 Paragraph 텍스트 선택 (None → MultiRange)
     * - Handle Drag 완료 후 start != end, 여러 Paragraph (Hidden → MultiRange)
     * - Scroll 완료 후 start != end, 여러 Paragraph (Hidden → MultiRange)
     *
     * ## 데이터 구조
     * - startParagraphId: 선택 시작 Paragraph ID
     * - startOffset: 시작 Paragraph 내 offset (0부터)
     * - endParagraphId: 선택 끝 Paragraph ID
     * - endOffset: 끝 Paragraph 내 offset (0부터)
     * - boundsPerParagraph: Paragraph별 선택 영역 bounds
     *
     * @param startParagraphId 시작 Paragraph의 ID (UUID string)
     * @param startOffset 시작 Paragraph 내 offset (Paragraph 텍스트 기준)
     * @param endParagraphId 끝 Paragraph의 ID (UUID string)
     * @param endOffset 끝 Paragraph 내 offset (Paragraph 텍스트 기준)
     * @param boundsPerParagraph Paragraph ID → 선택 영역 bounds 매핑 (화면 좌표, Platform-agnostic)
     */
    data class MultiRange(
        val startParagraphId: String,
        val startOffset: Int,
        val endParagraphId: String,
        val endOffset: Int,
        val boundsPerParagraph: Map<String, Rectangle2D>
    ) : SelectionState() {
        init {
            require(startParagraphId.isNotBlank()) { "startParagraphId must not be blank" }
            require(endParagraphId.isNotBlank()) { "endParagraphId must not be blank" }
            require(startOffset >= 0) { "startOffset must be >= 0, got $startOffset" }
            require(endOffset >= 0) { "endOffset must be >= 0, got $endOffset" }
            require(boundsPerParagraph.isNotEmpty()) { "boundsPerParagraph must not be empty" }
        }

        /**
         * 전체 선택 영역의 통합 bounds (모든 Paragraph bounds 통합)
         *
         * 모든 선택된 Paragraph의 bounds를 포함하는 최소 경계 사각형을 계산합니다.
         * Selection Highlight의 전체 영역을 나타냅니다.
         */
        val totalBounds: Rectangle2D
            get() {
                if (boundsPerParagraph.isEmpty()) return Rectangle2D.EMPTY
                var left = Float.MAX_VALUE
                var top = Float.MAX_VALUE
                var right = Float.MIN_VALUE
                var bottom = Float.MIN_VALUE
                boundsPerParagraph.values.forEach { rect ->
                    left = minOf(left, rect.left)
                    top = minOf(top, rect.top)
                    right = maxOf(right, rect.right)
                    bottom = maxOf(bottom, rect.bottom)
                }
                return Rectangle2D(left, top, right, bottom)
            }

        /**
         * 특정 Paragraph의 선택 영역 bounds 반환
         *
         * @param paragraphId 대상 Paragraph ID
         * @return 해당 Paragraph의 bounds, 없으면 null
         */
        fun getBoundsForParagraph(paragraphId: String): Rectangle2D? {
            return boundsPerParagraph[paragraphId]
        }

        /**
         * 선택된 Paragraph ID 목록 반환
         *
         * @return 선택된 모든 Paragraph의 ID 집합 (순서 보장 안 함)
         */
        fun getSelectedParagraphIds(): Set<String> {
            return boundsPerParagraph.keys
        }

        /**
         * Context Menu를 표시할 위치 계산
         *
         * 전체 선택 영역의 중앙 상단을 기준으로 계산합니다.
         *
         * @param menuHeight Context Menu의 높이
         * @return Context Menu 좌상단 좌표 (Platform-agnostic Point2D)
         */
        fun calculateMenuPosition(menuHeight: Float): Point2D {
            val bounds = totalBounds
            return Point2D(
                x = bounds.centerX,            // 전체 선택 영역 가로 중앙
                y = bounds.top - menuHeight    // 전체 선택 영역 위쪽
            )
        }
    }

    /**
     * Hidden: Selection이 있지만 Menu를 임시로 숨긴 상태
     *
     * - Context Menu 표시 안 함
     * - Selection Highlight 유지 (Optional: Dim 처리)
     * - Selection Handles 유지 (Drag 중인 Handle은 움직임)
     *
     * ## 진입 조건
     * - Range 상태에서 Handle Drag Start (Range → Hidden)
     * - MultiRange 상태에서 Handle Drag Start (MultiRange → Hidden)
     * - Range 상태에서 Scroll Start (Range → Hidden)
     * - MultiRange 상태에서 Scroll Start (MultiRange → Hidden)
     *
     * ## 용도
     * - Drag 중 Menu가 손가락을 가리지 않도록 함
     * - Scroll 중 Menu가 화면 밖으로 나가지 않도록 함
     * - previousRange/previousMultiRange 정보 보존으로 Drag/Scroll 완료 후 복원
     *
     * @param previousRange 숨기기 전의 Range 상태 (복원용, null이면 previousMultiRange 사용)
     * @param previousMultiRange 숨기기 전의 MultiRange 상태 (복원용, null이면 previousRange 사용)
     */
    data class Hidden(
        val previousRange: Range? = null,
        val previousMultiRange: MultiRange? = null
    ) : SelectionState() {
        init {
            require(previousRange != null || previousMultiRange != null) {
                "At least one of previousRange or previousMultiRange must be non-null"
            }
        }
    }

    /**
     * 현재 상태가 Context Menu를 표시해야 하는지 여부
     */
    fun shouldShowContextMenu(): Boolean = this is Range || this is MultiRange

    /**
     * 현재 상태가 Selection Highlight를 표시해야 하는지 여부
     */
    fun shouldShowSelectionHighlight(): Boolean = this is Range || this is MultiRange || this is Hidden

    /**
     * 현재 상태가 Selection Handles를 표시해야 하는지 여부
     */
    fun shouldShowSelectionHandles(): Boolean = this is Range || this is MultiRange || this is Hidden

    /**
     * 현재 상태가 커서를 표시해야 하는지 여부
     *
     * None 상태일 때 커서 표시 (TextEditorEngine에서 위치 조회)
     */
    fun shouldShowCursor(): Boolean = this is None

    /**
     * 현재 상태의 디버깅 정보 출력
     */
    override fun toString(): String = when (this) {
        is None -> "SelectionState.None"
        is Range -> "SelectionState.Range(start=$start, end=$end, bounds=$bounds)"
        is MultiRange -> "SelectionState.MultiRange(start=$startParagraphId:$startOffset, end=$endParagraphId:$endOffset, paragraphs=${boundsPerParagraph.size})"
        is Hidden -> {
            val rangeInfo = if (previousRange != null) {
                "Range(${previousRange.start}..${previousRange.end})"
            } else {
                "MultiRange(${previousMultiRange?.startParagraphId}:${previousMultiRange?.startOffset}..${previousMultiRange?.endParagraphId}:${previousMultiRange?.endOffset})"
            }
            "SelectionState.Hidden(prev=$rangeInfo)"
        }
    }
}

/**
 * SelectionState 확장 함수: Range 상태에서 offset이 Selection 내부에 있는지 확인
 */
fun SelectionState.Range.contains(offset: Int): Boolean = offset in start until end

/**
 * SelectionState 확장 함수: Range 또는 Hidden 상태에서 실제 Range 정보 추출
 *
 * MultiRange는 반환하지 않음 (단일 Paragraph 선택만 처리)
 */
fun SelectionState.getActiveRange(): SelectionState.Range? = when (this) {
    is SelectionState.Range -> this
    is SelectionState.Hidden -> this.previousRange
    else -> null
}

/**
 * SelectionState 확장 함수: MultiRange 또는 Hidden 상태에서 MultiRange 정보 추출
 *
 * Range는 반환하지 않음 (다중 Paragraph 선택만 처리)
 */
fun SelectionState.getActiveMultiRange(): SelectionState.MultiRange? = when (this) {
    is SelectionState.MultiRange -> this
    is SelectionState.Hidden -> this.previousMultiRange
    else -> null
}
