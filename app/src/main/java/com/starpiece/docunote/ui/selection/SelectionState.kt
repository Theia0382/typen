package com.starpiece.docunote.ui.selection

import android.graphics.PointF
import android.graphics.RectF

/**
 * 텍스트 Selection 상태를 나타내는 Sealed Class
 *
 * Context Menu 표시 여부와 위치를 결정하는 State Machine의 핵심 클래스입니다.
 *
 * ## 상태 전이 규칙
 * - None → Collapsed: Tap 이벤트 (cursor 이동)
 * - None → Range: Long Press (텍스트 선택)
 * - Collapsed → Range: Long Press (텍스트 선택)
 * - Collapsed → Hidden: Handle Drag Start
 * - Range → Hidden: Handle Drag Start / Scroll Start
 * - Hidden → Range: Handle Drag End / Scroll End (start != end)
 * - Hidden → Collapsed: Handle Drag End (start == end)
 * - Any → None: Tap (outside) / Text Change
 *
 * @see SelectionManager
 */
sealed class SelectionState {

    /**
     * None: Selection이 없는 상태
     *
     * - Context Menu 표시 안 함
     * - Selection Highlight 없음
     * - Selection Handle 없음
     *
     * ## 진입 조건
     * - 앱 시작 시 (초기 상태)
     * - Selection 영역 밖 Tap (Selection 해제)
     * - Text Change 이벤트
     */
    data object None : SelectionState()

    /**
     * Collapsed: Cursor가 특정 위치에 있는 상태 (Selection 길이 0)
     *
     * - Context Menu 표시 안 함
     * - Cursor 깜빡임 표시
     * - (Optional) Cursor Handle 표시
     *
     * ## 진입 조건
     * - Tap 이벤트로 cursor 이동 (None → Collapsed)
     * - Range 내부 Tap (Range → Collapsed)
     * - Handle Drag 완료 후 start == end (Hidden → Collapsed)
     *
     * @param offset Cursor 위치 (절대 offset, 문서 전체 기준)
     * @param position Cursor의 화면 좌표 (UI 렌더링용)
     */
    data class Collapsed(
        val offset: Int,
        val position: PointF
    ) : SelectionState() {
        init {
            require(offset >= 0) { "Collapsed offset must be >= 0, got $offset" }
        }
    }

    /**
     * Range: 텍스트가 선택된 상태 (Selection 길이 > 0)
     *
     * - Context Menu 표시 (위 중앙)
     * - Selection Highlight 표시
     * - Selection Handles 표시 (양쪽)
     *
     * ## 진입 조건
     * - Long Press 후 텍스트 선택 (None/Collapsed → Range)
     * - Handle Drag 완료 후 start != end (Hidden → Range)
     * - Scroll 완료 후 start != end (Hidden → Range)
     *
     * @param start Selection 시작 offset (절대 offset)
     * @param end Selection 끝 offset (절대 offset)
     * @param bounds Selection 영역의 bounds (Run 레벨 정밀 좌표)
     */
    data class Range(
        val start: Int,
        val end: Int,
        val bounds: RectF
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
         * @return Context Menu 좌상단 좌표
         */
        fun calculateMenuPosition(menuHeight: Float): PointF {
            return PointF(
                bounds.centerX(),  // Selection 가로 중앙
                bounds.top - menuHeight  // Selection 위쪽
            )
        }
    }

    /**
     * Hidden: Range Selection이 있지만 Menu를 임시로 숨긴 상태
     *
     * - Context Menu 표시 안 함
     * - Selection Highlight 유지 (Optional: Dim 처리)
     * - Selection Handles 유지 (Drag 중인 Handle은 움직임)
     *
     * ## 진입 조건
     * - Range 상태에서 Handle Drag Start (Range → Hidden)
     * - Range 상태에서 Scroll Start (Range → Hidden)
     * - Collapsed 상태에서 Handle Drag Start (Collapsed → Hidden)
     *
     * ## 용도
     * - Drag 중 Menu가 손가락을 가리지 않도록 함
     * - Scroll 중 Menu가 화면 밖으로 나가지 않도록 함
     * - previousRange 정보 보존으로 Drag/Scroll 완료 후 복원
     *
     * @param previousRange 숨기기 전의 Range 상태 (복원용)
     */
    data class Hidden(
        val previousRange: Range
    ) : SelectionState()

    /**
     * 현재 상태가 Context Menu를 표시해야 하는지 여부
     */
    fun shouldShowContextMenu(): Boolean = this is Range

    /**
     * 현재 상태가 Selection Highlight를 표시해야 하는지 여부
     */
    fun shouldShowSelectionHighlight(): Boolean = when (this) {
        is None, is Collapsed -> false
        is Range, is Hidden -> true
    }

    /**
     * 현재 상태가 Selection Handles를 표시해야 하는지 여부
     */
    fun shouldShowSelectionHandles(): Boolean = when (this) {
        is None -> false
        is Collapsed -> false  // Or true if cursor handle is desired
        is Range, is Hidden -> true
    }

    /**
     * 현재 상태의 디버깅 정보 출력
     */
    override fun toString(): String = when (this) {
        is None -> "SelectionState.None"
        is Collapsed -> "SelectionState.Collapsed(offset=$offset, pos=$position)"
        is Range -> "SelectionState.Range(start=$start, end=$end, bounds=$bounds)"
        is Hidden -> "SelectionState.Hidden(prevRange=${previousRange.start}..${previousRange.end})"
    }
}

/**
 * SelectionState 확장 함수: Range 상태에서 offset이 Selection 내부에 있는지 확인
 */
fun SelectionState.Range.contains(offset: Int): Boolean = offset in start until end

/**
 * SelectionState 확장 함수: Range 또는 Hidden 상태에서 실제 Range 정보 추출
 */
fun SelectionState.getActiveRange(): SelectionState.Range? = when (this) {
    is SelectionState.Range -> this
    is SelectionState.Hidden -> this.previousRange
    else -> null
}
