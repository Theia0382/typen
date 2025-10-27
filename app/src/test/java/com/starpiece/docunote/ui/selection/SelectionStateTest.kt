package com.starpiece.docunote.ui.selection

import android.graphics.PointF
import android.graphics.RectF
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Phase 2 상태 전이 매트릭스 테스트 (T1~T8)
 *
 * SelectionState State Machine의 핵심 동작을 검증합니다.
 * - 각 상태의 생성 및 속성 검증
 * - 상태별 helper 함수 동작 검증
 * - 상태 전이 시뮬레이션 검증
 *
 * Reference: /Worklogs/20251022/20251022-171451-design-architect-DOCUNOTE-58-Phase2-Option4-구현상세계획서.md
 * Section 4.1: 상태 전이 매트릭스 테스트
 */
@RunWith(RobolectricTestRunner::class)
class SelectionStateTest {

    // ========== T1: None → Collapsed (Tap) ==========

    @Test
    fun `T1 - None state initial properties`() {
        // Given: None 상태 생성
        val noneState = SelectionState.None

        // Then: Context Menu 표시 안 함
        assertThat(noneState.shouldShowContextMenu()).isFalse()

        // Then: Selection Highlight 표시 안 함
        assertThat(noneState.shouldShowSelectionHighlight()).isFalse()

        // Then: Selection Handles 표시 안 함
        assertThat(noneState.shouldShowSelectionHandles()).isFalse()

        // Then: toString으로 디버깅 정보 확인
        assertThat(noneState.toString()).contains("None")
    }

    @Test
    fun `T1 - None to Collapsed transition simulation`() {
        // Given: None 상태에서 시작
        val initialState: SelectionState = SelectionState.None

        // When: Tap 이벤트로 Collapsed 상태로 전이 (시뮬레이션)
        val newState = SelectionState.Collapsed(
            offset = 10,
            position = PointF(100f, 50f)
        )

        // Then: 새 상태는 Collapsed
        assertThat(newState).isInstanceOf(SelectionState.Collapsed::class.java)
        assertThat(newState.offset).isEqualTo(10)
        assertThat(newState.position.x).isEqualTo(100f)
        assertThat(newState.position.y).isEqualTo(50f)

        // Then: Context Menu 표시 안 함 (Collapsed 상태)
        assertThat(newState.shouldShowContextMenu()).isFalse()

        // Then: Selection Highlight 표시 안 함
        assertThat(newState.shouldShowSelectionHighlight()).isFalse()
    }

    // ========== T2: Collapsed → Collapsed (Tap) ==========

    @Test
    fun `T2 - Collapsed state properties`() {
        // Given: Collapsed 상태 생성
        val collapsedState = SelectionState.Collapsed(
            offset = 15,
            position = PointF(150f, 75f)
        )

        // Then: offset과 position 검증
        assertThat(collapsedState.offset).isEqualTo(15)
        assertThat(collapsedState.position.x).isEqualTo(150f)
        assertThat(collapsedState.position.y).isEqualTo(75f)

        // Then: Context Menu 표시 안 함
        assertThat(collapsedState.shouldShowContextMenu()).isFalse()

        // Then: Selection Highlight 표시 안 함
        assertThat(collapsedState.shouldShowSelectionHighlight()).isFalse()

        // Then: toString 검증
        assertThat(collapsedState.toString()).contains("Collapsed")
        assertThat(collapsedState.toString()).contains("offset=15")
    }

    @Test
    fun `T2 - Collapsed to Collapsed transition (different position)`() {
        // Given: Collapsed 상태 (offset=10)
        val initialState = SelectionState.Collapsed(
            offset = 10,
            position = PointF(100f, 50f)
        )

        // When: 다른 위치로 Tap (Collapsed → Collapsed)
        val newState = SelectionState.Collapsed(
            offset = 20,
            position = PointF(200f, 50f)
        )

        // Then: 새로운 offset으로 업데이트
        assertThat(newState.offset).isEqualTo(20)
        assertThat(newState.position.x).isEqualTo(200f)

        // Then: 여전히 Context Menu 표시 안 함
        assertThat(newState.shouldShowContextMenu()).isFalse()
    }

    @Test(expected = IllegalArgumentException::class)
    fun `T2 - Collapsed with negative offset throws exception`() {
        // When: 음수 offset으로 Collapsed 생성 시도
        SelectionState.Collapsed(
            offset = -1,
            position = PointF(100f, 50f)
        )

        // Then: IllegalArgumentException 발생 (init 검증)
    }

    // ========== T3: Collapsed → Range (Long Press) ==========

    @Test
    fun `T3 - Collapsed to Range transition simulation`() {
        // Given: Collapsed 상태
        val initialState = SelectionState.Collapsed(
            offset = 10,
            position = PointF(100f, 50f)
        )

        // When: Long Press로 Range 상태로 전이
        val newState = SelectionState.Range(
            start = 10,
            end = 15,
            bounds = RectF(100f, 50f, 200f, 70f)
        )

        // Then: Range 상태로 전이 성공
        assertThat(newState).isInstanceOf(SelectionState.Range::class.java)
        assertThat(newState.start).isEqualTo(10)
        assertThat(newState.end).isEqualTo(15)
        assertThat(newState.length).isEqualTo(5)

        // Then: Context Menu 표시 (Range 상태)
        assertThat(newState.shouldShowContextMenu()).isTrue()

        // Then: Selection Highlight 표시
        assertThat(newState.shouldShowSelectionHighlight()).isTrue()

        // Then: Selection Handles 표시
        assertThat(newState.shouldShowSelectionHandles()).isTrue()
    }

    // ========== T4: Range → Collapsed (Tap inside) ==========

    @Test
    fun `T4 - Range state properties`() {
        // Given: Range 상태 생성
        val rangeState = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )

        // Then: start, end, length 검증
        assertThat(rangeState.start).isEqualTo(10)
        assertThat(rangeState.end).isEqualTo(20)
        assertThat(rangeState.length).isEqualTo(10)

        // Then: bounds 검증
        assertThat(rangeState.bounds.left).isEqualTo(100f)
        assertThat(rangeState.bounds.top).isEqualTo(50f)
        assertThat(rangeState.bounds.right).isEqualTo(300f)
        assertThat(rangeState.bounds.bottom).isEqualTo(70f)

        // Then: Context Menu 표시
        assertThat(rangeState.shouldShowContextMenu()).isTrue()

        // Then: Selection Highlight 표시
        assertThat(rangeState.shouldShowSelectionHighlight()).isTrue()

        // Then: Selection Handles 표시
        assertThat(rangeState.shouldShowSelectionHandles()).isTrue()
    }

    @Test
    fun `T4 - Range to Collapsed transition (tap inside selection)`() {
        // Given: Range 상태 (10~20 선택됨)
        val initialState = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )

        // When: Selection 내부(offset=15)를 Tap → Collapsed
        val tapOffset = 15
        assertThat(initialState.contains(tapOffset)).isTrue()

        val newState = SelectionState.Collapsed(
            offset = tapOffset,
            position = PointF(200f, 60f)
        )

        // Then: Collapsed 상태로 전이
        assertThat(newState).isInstanceOf(SelectionState.Collapsed::class.java)
        assertThat(newState.offset).isEqualTo(15)

        // Then: Context Menu 사라짐
        assertThat(newState.shouldShowContextMenu()).isFalse()
    }

    @Test
    fun `T4 - Range contains function verification`() {
        // Given: Range 상태 (10~20)
        val rangeState = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )

        // Then: contains() 함수 동작 검증
        assertThat(rangeState.contains(10)).isTrue()  // start 포함
        assertThat(rangeState.contains(15)).isTrue()  // 중간 포함
        assertThat(rangeState.contains(19)).isTrue()  // end-1 포함
        assertThat(rangeState.contains(20)).isFalse() // end 미포함 (until)
        assertThat(rangeState.contains(9)).isFalse()  // start 이전 미포함
        assertThat(rangeState.contains(21)).isFalse() // end 이후 미포함
    }

    @Test(expected = IllegalArgumentException::class)
    fun `T4 - Range with start equals end throws exception`() {
        // When: start == end로 Range 생성 시도
        SelectionState.Range(
            start = 10,
            end = 10,
            bounds = RectF(100f, 50f, 200f, 70f)
        )

        // Then: IllegalArgumentException 발생 (require(start < end))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `T4 - Range with start greater than end throws exception`() {
        // When: start > end로 Range 생성 시도
        SelectionState.Range(
            start = 20,
            end = 10,
            bounds = RectF(100f, 50f, 200f, 70f)
        )

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `T4 - Range with negative start throws exception`() {
        // When: 음수 start로 Range 생성 시도
        SelectionState.Range(
            start = -1,
            end = 10,
            bounds = RectF(100f, 50f, 200f, 70f)
        )

        // Then: IllegalArgumentException 발생
    }

    // ========== T5: Range → None (Tap outside) ==========

    @Test
    fun `T5 - Range to None transition (tap outside selection)`() {
        // Given: Range 상태 (10~20 선택됨)
        val initialState = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )

        // When: Selection 외부(offset=25)를 Tap → None
        val tapOffset = 25
        assertThat(initialState.contains(tapOffset)).isFalse()

        val newState: SelectionState = SelectionState.None

        // Then: None 상태로 전이
        assertThat(newState).isEqualTo(SelectionState.None)

        // Then: Context Menu 사라짐
        assertThat(newState.shouldShowContextMenu()).isFalse()

        // Then: Selection Highlight 사라짐
        assertThat(newState.shouldShowSelectionHighlight()).isFalse()
    }

    // ========== T6: Range → Hidden (Drag/Scroll Start) ==========

    @Test
    fun `T6 - Range to Hidden transition (drag start)`() {
        // Given: Range 상태
        val initialState = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )

        // When: Handle Drag Start → Hidden
        val newState = SelectionState.Hidden(
            previousRange = initialState
        )

        // Then: Hidden 상태로 전이
        assertThat(newState).isInstanceOf(SelectionState.Hidden::class.java)

        // Then: previousRange 정보 보존
        assertThat(newState.previousRange.start).isEqualTo(10)
        assertThat(newState.previousRange.end).isEqualTo(20)

        // Then: Context Menu 숨김
        assertThat(newState.shouldShowContextMenu()).isFalse()

        // Then: Selection Highlight 유지
        assertThat(newState.shouldShowSelectionHighlight()).isTrue()

        // Then: Selection Handles 유지
        assertThat(newState.shouldShowSelectionHandles()).isTrue()
    }

    @Test
    fun `T6 - Range to Hidden transition (scroll start)`() {
        // Given: Range 상태
        val initialState = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )

        // When: Scroll Start → Hidden (동일한 전이)
        val newState = SelectionState.Hidden(
            previousRange = initialState
        )

        // Then: Hidden 상태로 전이
        assertThat(newState).isInstanceOf(SelectionState.Hidden::class.java)

        // Then: previousRange 보존
        assertThat(newState.previousRange).isEqualTo(initialState)

        // Then: Context Menu 숨김 (Scroll 중)
        assertThat(newState.shouldShowContextMenu()).isFalse()
    }

    // ========== T7: Hidden → Range/Collapsed (Drag/Scroll End) ==========

    @Test
    fun `T7 - Hidden to Range transition (drag end with range)`() {
        // Given: Hidden 상태
        val initialRange = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )
        val hiddenState = SelectionState.Hidden(
            previousRange = initialRange
        )

        // When: Drag End (start != end) → Range 복원
        val newState = SelectionState.Range(
            start = 10,
            end = 25, // 확장됨
            bounds = RectF(100f, 50f, 400f, 70f)
        )

        // Then: Range 상태로 복원
        assertThat(newState).isInstanceOf(SelectionState.Range::class.java)
        assertThat(newState.start).isEqualTo(10)
        assertThat(newState.end).isEqualTo(25)

        // Then: Context Menu 복원
        assertThat(newState.shouldShowContextMenu()).isTrue()
    }

    @Test
    fun `T7 - Hidden to Collapsed transition (drag end with collapsed)`() {
        // Given: Hidden 상태
        val initialRange = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )
        val hiddenState = SelectionState.Hidden(
            previousRange = initialRange
        )

        // When: Drag End (start == end) → Collapsed
        // Note: 실제로는 start == end면 Range 생성 불가하므로 Collapsed 생성
        val newState = SelectionState.Collapsed(
            offset = 10,
            position = PointF(100f, 60f)
        )

        // Then: Collapsed 상태로 전이
        assertThat(newState).isInstanceOf(SelectionState.Collapsed::class.java)
        assertThat(newState.offset).isEqualTo(10)

        // Then: Context Menu 표시 안 함
        assertThat(newState.shouldShowContextMenu()).isFalse()
    }

    @Test
    fun `T7 - Hidden to Range transition (scroll end)`() {
        // Given: Hidden 상태 (Scroll로 인해)
        val initialRange = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )
        val hiddenState = SelectionState.Hidden(
            previousRange = initialRange
        )

        // When: Scroll End → Range 복원 (동일한 Range)
        val newState = SelectionState.Range(
            start = initialRange.start,
            end = initialRange.end,
            bounds = initialRange.bounds
        )

        // Then: 원래 Range 상태로 복원
        assertThat(newState.start).isEqualTo(10)
        assertThat(newState.end).isEqualTo(20)

        // Then: Context Menu 복원
        assertThat(newState.shouldShowContextMenu()).isTrue()
    }

    // ========== T8: Any → None (Clear selection) ==========

    @Test
    fun `T8 - Collapsed to None transition`() {
        // Given: Collapsed 상태
        val initialState = SelectionState.Collapsed(
            offset = 10,
            position = PointF(100f, 50f)
        )

        // When: Clear selection (Text Change 등) → None
        val newState: SelectionState = SelectionState.None

        // Then: None 상태로 전이
        assertThat(newState).isEqualTo(SelectionState.None)

        // Then: 모든 UI 요소 사라짐
        assertThat(newState.shouldShowContextMenu()).isFalse()
        assertThat(newState.shouldShowSelectionHighlight()).isFalse()
        assertThat(newState.shouldShowSelectionHandles()).isFalse()
    }

    @Test
    fun `T8 - Range to None transition`() {
        // Given: Range 상태
        val initialState = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )

        // When: Clear selection → None
        val newState: SelectionState = SelectionState.None

        // Then: None 상태로 전이
        assertThat(newState).isEqualTo(SelectionState.None)

        // Then: Context Menu 사라짐
        assertThat(newState.shouldShowContextMenu()).isFalse()
    }

    @Test
    fun `T8 - Hidden to None transition`() {
        // Given: Hidden 상태
        val initialRange = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )
        val initialState = SelectionState.Hidden(
            previousRange = initialRange
        )

        // When: Clear selection (Drag 취소) → None
        val newState: SelectionState = SelectionState.None

        // Then: None 상태로 전이
        assertThat(newState).isEqualTo(SelectionState.None)

        // Then: 모든 UI 요소 사라짐
        assertThat(newState.shouldShowContextMenu()).isFalse()
        assertThat(newState.shouldShowSelectionHighlight()).isFalse()
    }

    // ========== Helper Functions Test ==========

    @Test
    fun `getActiveRange returns Range for Range state`() {
        // Given: Range 상태
        val rangeState: SelectionState = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )

        // When: getActiveRange() 호출
        val activeRange = rangeState.getActiveRange()

        // Then: Range 자체 반환
        assertThat(activeRange).isNotNull()
        assertThat(activeRange?.start).isEqualTo(10)
        assertThat(activeRange?.end).isEqualTo(20)
    }

    @Test
    fun `getActiveRange returns previousRange for Hidden state`() {
        // Given: Hidden 상태
        val initialRange = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )
        val hiddenState: SelectionState = SelectionState.Hidden(
            previousRange = initialRange
        )

        // When: getActiveRange() 호출
        val activeRange = hiddenState.getActiveRange()

        // Then: previousRange 반환
        assertThat(activeRange).isNotNull()
        assertThat(activeRange?.start).isEqualTo(10)
        assertThat(activeRange?.end).isEqualTo(20)
    }

    @Test
    fun `getActiveRange returns null for None state`() {
        // Given: None 상태
        val noneState: SelectionState = SelectionState.None

        // When: getActiveRange() 호출
        val activeRange = noneState.getActiveRange()

        // Then: null 반환
        assertThat(activeRange).isNull()
    }

    @Test
    fun `getActiveRange returns null for Collapsed state`() {
        // Given: Collapsed 상태
        val collapsedState: SelectionState = SelectionState.Collapsed(
            offset = 10,
            position = PointF(100f, 50f)
        )

        // When: getActiveRange() 호출
        val activeRange = collapsedState.getActiveRange()

        // Then: null 반환
        assertThat(activeRange).isNull()
    }

    @Test
    fun `Range calculateMenuPosition returns correct position`() {
        // Given: Range 상태
        val rangeState = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )

        // When: Context Menu 위치 계산 (메뉴 높이 48f)
        val menuHeight = 48f
        val menuPosition = rangeState.calculateMenuPosition(menuHeight)

        // Then: bounds 위 중앙에 위치
        val expectedX = (100f + 300f) / 2 // bounds.centerX()
        val expectedY = 50f - menuHeight   // bounds.top - menuHeight

        assertThat(menuPosition.x).isEqualTo(expectedX)
        assertThat(menuPosition.y).isEqualTo(expectedY)
    }
}
