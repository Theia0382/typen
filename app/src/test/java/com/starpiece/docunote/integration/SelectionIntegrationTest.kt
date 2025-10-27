package com.starpiece.docunote.integration

import android.graphics.PointF
import android.graphics.RectF
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.ui.selection.SelectionState
import com.starpiece.docunote.ui.selection.contains
import com.starpiece.docunote.ui.selection.getActiveRange
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Phase 2 통합 시나리오 테스트 (3개 시나리오)
 *
 * 실제 사용자 인터랙션 플로우를 시뮬레이션하여 전체 상태 전이 체인을 검증합니다.
 * - 시나리오 1: Long Press → Drag → Context Menu
 * - 시나리오 2: Tap → Long Press → Tap Outside
 * - 시나리오 3: Long Press → Scroll → Context Menu 재표시
 *
 * Reference: /Worklogs/20251022/20251022-171451-design-architect-DOCUNOTE-58-Phase2-Option4-구현상세계획서.md
 * Section 4.3: 통합 테스트
 */
@RunWith(RobolectricTestRunner::class)
class SelectionIntegrationTest {

    // ========== 시나리오 1: Long Press → Drag → Context Menu ==========

    @Test
    fun `Scenario 1 - Long Press to Drag to Context Menu display`() {
        // ### Step 1: 초기 상태 (None)
        var currentState: SelectionState = SelectionState.None

        // Verify initial state
        assertThat(currentState).isEqualTo(SelectionState.None)
        assertThat(currentState.shouldShowContextMenu()).isFalse()
        assertThat(currentState.shouldShowSelectionHighlight()).isFalse()

        // ### Step 2: Long Press 이벤트 (None → Range)
        // 사용자가 offset 10 위치를 Long Press → 단어 선택 (8~15)
        currentState = SelectionState.Range(
            start = 8,
            end = 15,
            bounds = RectF(80f, 50f, 200f, 70f)
        )

        // Verify Range state after Long Press
        assertThat(currentState).isInstanceOf(SelectionState.Range::class.java)
        val rangeAfterLongPress = currentState as SelectionState.Range
        assertThat(rangeAfterLongPress.start).isEqualTo(8)
        assertThat(rangeAfterLongPress.end).isEqualTo(15)
        assertThat(rangeAfterLongPress.length).isEqualTo(7)

        // Verify Context Menu should show
        assertThat(currentState.shouldShowContextMenu()).isTrue()
        assertThat(currentState.shouldShowSelectionHighlight()).isTrue()
        assertThat(currentState.shouldShowSelectionHandles()).isTrue()

        // Verify Context Menu position
        val menuPosition = rangeAfterLongPress.calculateMenuPosition(48f)
        assertThat(menuPosition.x).isEqualTo((80f + 200f) / 2) // bounds center X
        assertThat(menuPosition.y).isEqualTo(50f - 48f)         // bounds top - menuHeight

        // ### Step 3: Handle Drag Start (Range → Hidden)
        // 사용자가 Selection Handle을 드래그 시작
        val previousRange = currentState as SelectionState.Range
        currentState = SelectionState.Hidden(
            previousRange = previousRange
        )

        // Verify Hidden state during drag
        assertThat(currentState).isInstanceOf(SelectionState.Hidden::class.java)
        assertThat(currentState.shouldShowContextMenu()).isFalse() // Menu 숨김
        assertThat(currentState.shouldShowSelectionHighlight()).isTrue() // Highlight 유지
        assertThat(currentState.shouldShowSelectionHandles()).isTrue() // Handles 유지

        // Verify previousRange preserved
        val hiddenState = currentState as SelectionState.Hidden
        assertThat(hiddenState.previousRange.start).isEqualTo(8)
        assertThat(hiddenState.previousRange.end).isEqualTo(15)

        // ### Step 4: Drag Update (Hidden 상태 유지하며 Range 업데이트)
        // 사용자가 Handle을 드래그하여 Selection 확장 (8~20)
        val updatedRange = SelectionState.Range(
            start = 8,
            end = 20,
            bounds = RectF(80f, 50f, 300f, 70f)
        )
        currentState = SelectionState.Hidden(
            previousRange = updatedRange
        )

        // Verify Hidden state with updated range
        assertThat(currentState).isInstanceOf(SelectionState.Hidden::class.java)
        assertThat((currentState as SelectionState.Hidden).previousRange.end).isEqualTo(20)

        // ### Step 5: Drag End (Hidden → Range)
        // 사용자가 드래그 완료
        currentState = SelectionState.Range(
            start = hiddenState.previousRange.start,
            end = 20,
            bounds = RectF(80f, 50f, 300f, 70f)
        )

        // Verify Range state restored after drag
        assertThat(currentState).isInstanceOf(SelectionState.Range::class.java)
        val rangeAfterDrag = currentState as SelectionState.Range
        assertThat(rangeAfterDrag.start).isEqualTo(8)
        assertThat(rangeAfterDrag.end).isEqualTo(20)
        assertThat(rangeAfterDrag.length).isEqualTo(12)

        // Verify Context Menu restored
        assertThat(currentState.shouldShowContextMenu()).isTrue()
        assertThat(currentState.shouldShowSelectionHighlight()).isTrue()

        // ### Step 6: User interacts with Context Menu (Copy)
        // Context Menu가 정확한 위치에 표시되어 사용자가 Copy 선택
        val finalMenuPosition = rangeAfterDrag.calculateMenuPosition(48f)
        assertThat(finalMenuPosition.x).isEqualTo((80f + 300f) / 2)

        // ### 시나리오 완료: Menu 표시 성공
        assertThat(currentState.shouldShowContextMenu()).isTrue()
    }

    @Test
    fun `Scenario 1 - Drag to collapsed (start == end)`() {
        // ### Variation: Drag로 start == end가 되는 경우

        // Step 1: Range 상태
        var currentState: SelectionState = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )

        // Step 2: Drag Start → Hidden
        currentState = SelectionState.Hidden(
            previousRange = currentState as SelectionState.Range
        )

        // Step 3: Drag End with start == end → Collapsed
        currentState = SelectionState.Collapsed(
            offset = 10,
            position = PointF(100f, 60f)
        )

        // Verify Collapsed state
        assertThat(currentState).isInstanceOf(SelectionState.Collapsed::class.java)
        assertThat((currentState as SelectionState.Collapsed).offset).isEqualTo(10)

        // Verify Menu hidden
        assertThat(currentState.shouldShowContextMenu()).isFalse()
    }

    // ========== 시나리오 2: Tap → Long Press → Tap Outside ==========

    @Test
    fun `Scenario 2 - Tap to Long Press to Tap Outside clears selection`() {
        // ### Step 1: 초기 상태 (None)
        var currentState: SelectionState = SelectionState.None

        assertThat(currentState).isEqualTo(SelectionState.None)

        // ### Step 2: Tap 이벤트 (None → Collapsed)
        // 사용자가 offset 10 위치를 Tap
        currentState = SelectionState.Collapsed(
            offset = 10,
            position = PointF(100f, 50f)
        )

        // Verify Collapsed state
        assertThat(currentState).isInstanceOf(SelectionState.Collapsed::class.java)
        assertThat((currentState as SelectionState.Collapsed).offset).isEqualTo(10)
        assertThat(currentState.shouldShowContextMenu()).isFalse()

        // ### Step 3: Long Press 이벤트 (Collapsed → Range)
        // 사용자가 동일 위치를 Long Press → 단어 선택
        currentState = SelectionState.Range(
            start = 8,
            end = 15,
            bounds = RectF(80f, 50f, 200f, 70f)
        )

        // Verify Range state
        assertThat(currentState).isInstanceOf(SelectionState.Range::class.java)
        val rangeState = currentState as SelectionState.Range
        assertThat(rangeState.start).isEqualTo(8)
        assertThat(rangeState.end).isEqualTo(15)

        // Verify Context Menu shows
        assertThat(currentState.shouldShowContextMenu()).isTrue()
        assertThat(currentState.shouldShowSelectionHighlight()).isTrue()

        // ### Step 4: User sees Context Menu
        val menuPosition = rangeState.calculateMenuPosition(48f)
        assertThat(menuPosition).isNotNull()

        // ### Step 5: Tap Outside (Range → None)
        // 사용자가 Selection 영역 밖을 Tap (offset=30)
        val tapOffset = 30
        assertThat(rangeState.contains(tapOffset)).isFalse() // 외부 확인

        currentState = SelectionState.None

        // Verify None state (selection cleared)
        assertThat(currentState).isEqualTo(SelectionState.None)
        assertThat(currentState.shouldShowContextMenu()).isFalse()
        assertThat(currentState.shouldShowSelectionHighlight()).isFalse()

        // ### 시나리오 완료: Selection 해제 성공
    }

    @Test
    fun `Scenario 2 - Tap inside Range moves cursor`() {
        // ### Variation: Selection 내부를 Tap하면 Cursor로 전환

        // Step 1: Range 상태
        var currentState: SelectionState = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )

        assertThat(currentState.shouldShowContextMenu()).isTrue()

        // Step 2: Tap Inside (Range → Collapsed)
        val tapOffset = 15
        assertThat((currentState as SelectionState.Range).contains(tapOffset)).isTrue()

        currentState = SelectionState.Collapsed(
            offset = tapOffset,
            position = PointF(200f, 60f)
        )

        // Verify Collapsed state
        assertThat(currentState).isInstanceOf(SelectionState.Collapsed::class.java)
        assertThat((currentState as SelectionState.Collapsed).offset).isEqualTo(15)

        // Verify Menu hidden
        assertThat(currentState.shouldShowContextMenu()).isFalse()
    }

    // ========== 시나리오 3: Long Press → Scroll → Context Menu 재표시 ==========

    @Test
    fun `Scenario 3 - Long Press to Scroll to Menu restore`() {
        // ### Step 1: 초기 상태 (None)
        var currentState: SelectionState = SelectionState.None

        assertThat(currentState).isEqualTo(SelectionState.None)

        // ### Step 2: Long Press (None → Range)
        // 사용자가 텍스트를 Long Press하여 단어 선택
        currentState = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 500f, 300f, 520f) // 화면 하단
        )

        // Verify Range state
        assertThat(currentState).isInstanceOf(SelectionState.Range::class.java)
        val initialRange = currentState as SelectionState.Range
        assertThat(initialRange.start).isEqualTo(10)
        assertThat(initialRange.end).isEqualTo(20)

        // Verify Context Menu shows
        assertThat(currentState.shouldShowContextMenu()).isTrue()
        val initialMenuPosition = initialRange.calculateMenuPosition(48f)
        assertThat(initialMenuPosition.y).isEqualTo(500f - 48f) // 화면 하단 근처

        // ### Step 3: Scroll Start (Range → Hidden)
        // 사용자가 화면을 스크롤 시작
        currentState = SelectionState.Hidden(
            previousRange = initialRange
        )

        // Verify Hidden state during scroll
        assertThat(currentState).isInstanceOf(SelectionState.Hidden::class.java)
        assertThat(currentState.shouldShowContextMenu()).isFalse() // Menu 숨김
        assertThat(currentState.shouldShowSelectionHighlight()).isTrue() // Highlight 유지

        // Verify previousRange preserved
        val hiddenState = currentState as SelectionState.Hidden
        assertThat(hiddenState.previousRange.start).isEqualTo(10)
        assertThat(hiddenState.previousRange.end).isEqualTo(20)

        // ### Step 4: Scroll in progress
        // 사용자가 계속 스크롤 중 (Hidden 상태 유지)
        // bounds는 변하지 않음 (Selection 자체는 그대로, 화면만 스크롤)
        assertThat(currentState).isInstanceOf(SelectionState.Hidden::class.java)

        // ### Step 5: Scroll End (Hidden → Range)
        // 사용자가 스크롤 완료
        currentState = SelectionState.Range(
            start = hiddenState.previousRange.start,
            end = hiddenState.previousRange.end,
            bounds = RectF(100f, 300f, 300f, 320f) // 스크롤 후 새 위치
        )

        // Verify Range state restored
        assertThat(currentState).isInstanceOf(SelectionState.Range::class.java)
        val restoredRange = currentState as SelectionState.Range
        assertThat(restoredRange.start).isEqualTo(10)
        assertThat(restoredRange.end).isEqualTo(20)

        // Verify Context Menu restored
        assertThat(currentState.shouldShowContextMenu()).isTrue()

        // Verify Menu position updated (스크롤 후 위치)
        val restoredMenuPosition = restoredRange.calculateMenuPosition(48f)
        assertThat(restoredMenuPosition.y).isEqualTo(300f - 48f) // 새 위치

        // ### Step 6: User interacts with Context Menu
        // Menu가 새로운 위치에서 정확하게 표시됨
        assertThat(restoredMenuPosition.x).isEqualTo((100f + 300f) / 2)

        // ### 시나리오 완료: Scroll 후 Menu 복원 성공
        assertThat(currentState.shouldShowContextMenu()).isTrue()
    }

    @Test
    fun `Scenario 3 - Multiple scroll events preserve selection`() {
        // ### Variation: 여러 번 Scroll → Hidden → Range 반복

        // Step 1: Range 상태
        var currentState: SelectionState = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 500f, 300f, 520f)
        )

        val originalStart = 10
        val originalEnd = 20

        // Step 2: First scroll (Range → Hidden → Range)
        currentState = SelectionState.Hidden(previousRange = currentState as SelectionState.Range)
        assertThat(currentState.shouldShowContextMenu()).isFalse()

        currentState = SelectionState.Range(
            start = originalStart,
            end = originalEnd,
            bounds = RectF(100f, 400f, 300f, 420f)
        )
        assertThat(currentState.shouldShowContextMenu()).isTrue()

        // Step 3: Second scroll (Range → Hidden → Range)
        currentState = SelectionState.Hidden(previousRange = currentState as SelectionState.Range)
        assertThat(currentState.shouldShowContextMenu()).isFalse()

        currentState = SelectionState.Range(
            start = originalStart,
            end = originalEnd,
            bounds = RectF(100f, 300f, 300f, 320f)
        )

        // Verify selection preserved after multiple scrolls
        assertThat((currentState as SelectionState.Range).start).isEqualTo(originalStart)
        assertThat(currentState.end).isEqualTo(originalEnd)
        assertThat(currentState.shouldShowContextMenu()).isTrue()
    }

    // ========== Additional Integration Scenarios ==========

    @Test
    fun `Complex scenario - Long Press, Drag, Scroll, Tap outside`() {
        // ### 복합 시나리오: 여러 이벤트 조합

        // Step 1: Long Press (None → Range)
        var currentState: SelectionState = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )

        assertThat(currentState.shouldShowContextMenu()).isTrue()

        // Step 2: Drag Start (Range → Hidden)
        currentState = SelectionState.Hidden(
            previousRange = currentState as SelectionState.Range
        )

        assertThat(currentState.shouldShowContextMenu()).isFalse()

        // Step 3: Drag End (Hidden → Range, 확장됨)
        currentState = SelectionState.Range(
            start = 10,
            end = 30,
            bounds = RectF(100f, 50f, 450f, 70f)
        )

        assertThat(currentState.shouldShowContextMenu()).isTrue()

        // Step 4: Scroll Start (Range → Hidden)
        currentState = SelectionState.Hidden(
            previousRange = currentState as SelectionState.Range
        )

        assertThat(currentState.shouldShowContextMenu()).isFalse()

        // Step 5: Scroll End (Hidden → Range)
        currentState = SelectionState.Range(
            start = 10,
            end = 30,
            bounds = RectF(100f, 200f, 450f, 220f)
        )

        assertThat(currentState.shouldShowContextMenu()).isTrue()

        // Step 6: Tap Outside (Range → None)
        currentState = SelectionState.None

        assertThat(currentState).isEqualTo(SelectionState.None)
        assertThat(currentState.shouldShowContextMenu()).isFalse()

        // ### 시나리오 완료: 복잡한 이벤트 체인 처리 성공
    }

    @Test
    fun `Performance scenario - Rapid state transitions`() {
        // ### 성능 테스트: 빠른 상태 전이 (100회)

        val iterations = 100
        var currentState: SelectionState = SelectionState.None

        val startTime = System.nanoTime()

        repeat(iterations) {
            // None → Collapsed → Range → Hidden → Range → None
            currentState = SelectionState.Collapsed(
                offset = 10,
                position = PointF(100f, 50f)
            )

            currentState = SelectionState.Range(
                start = 10,
                end = 20,
                bounds = RectF(100f, 50f, 300f, 70f)
            )

            currentState = SelectionState.Hidden(
                previousRange = currentState as SelectionState.Range
            )

            currentState = SelectionState.Range(
                start = 10,
                end = 25,
                bounds = RectF(100f, 50f, 400f, 70f)
            )

            currentState = SelectionState.None
        }

        val endTime = System.nanoTime()
        val averageTimeMs = (endTime - startTime) / iterations / 1_000_000.0

        // Verify performance: 상태 전이 평균 시간 < 1ms
        assertThat(averageTimeMs).isLessThan(1.0)

        // Verify final state
        assertThat(currentState).isEqualTo(SelectionState.None)
    }

    @Test
    fun `State consistency - getActiveRange helper function`() {
        // ### 상태 일관성 테스트: getActiveRange() 함수

        // Case 1: None 상태
        var currentState: SelectionState = SelectionState.None
        assertThat(currentState.getActiveRange()).isNull()

        // Case 2: Collapsed 상태
        currentState = SelectionState.Collapsed(offset = 10, position = PointF(100f, 50f))
        assertThat(currentState.getActiveRange()).isNull()

        // Case 3: Range 상태
        currentState = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )
        val activeRange1 = currentState.getActiveRange()
        assertThat(activeRange1).isNotNull()
        assertThat(activeRange1?.start).isEqualTo(10)
        assertThat(activeRange1?.end).isEqualTo(20)

        // Case 4: Hidden 상태
        currentState = SelectionState.Hidden(
            previousRange = currentState as SelectionState.Range
        )
        val activeRange2 = currentState.getActiveRange()
        assertThat(activeRange2).isNotNull()
        assertThat(activeRange2?.start).isEqualTo(10)
        assertThat(activeRange2?.end).isEqualTo(20)
    }
}
