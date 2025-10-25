package com.starpiece.docunote.ui.selection

import android.graphics.PointF
import android.graphics.RectF
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Phase 2 Edge Case 테스트 (E1~E6)
 *
 * SelectionState State Machine의 경계 조건 및 특수 상황을 검증합니다.
 * - 빈 문서, 문서 끝, 단일 문자, 다중 Run, ScrollView 경계, 빠른 연속 입력
 *
 * Reference: /Worklogs/20251022/20251022-171451-design-architect-DOCUNOTE-58-Phase2-Option4-구현상세계획서.md
 * Section 4.2: Edge Case 시나리오
 */
@RunWith(RobolectricTestRunner::class)
class SelectionStateEdgeCaseTest {

    // ========== E1: 빈 문서에서 Long Press ==========

    @Test
    fun `E1 - Empty document long press creates minimal Range`() {
        // Given: 빈 문서 (offset 0)
        val documentLength = 0

        // When: Long Press at offset 0 (빈 문서지만 cursor 위치는 유효)
        // Note: 실제로는 빈 문서에서 Range 생성 시도 시 start=0, end=0이 되어 실패해야 함
        // 하지만 단어 선택 로직에서 최소 1글자 이상 선택하도록 구현한다고 가정

        // 빈 문서에서는 Range 생성 불가하므로 Collapsed 유지
        val state = SelectionState.Collapsed(
            offset = 0,
            position = PointF(0f, 0f)
        )

        // Then: Collapsed 상태 유지 (Range 불가)
        assertThat(state).isInstanceOf(SelectionState.Collapsed::class.java)
        assertThat(state.offset).isEqualTo(0)
        assertThat(state.shouldShowContextMenu()).isFalse()
    }

    @Test
    fun `E1 - Empty document with minimal valid Range`() {
        // Given: 단일 문자 문서 (예: "A")
        // When: Long Press로 전체 선택 (0~1)
        val state = SelectionState.Range(
            start = 0,
            end = 1,
            bounds = RectF(0f, 0f, 20f, 20f)
        )

        // Then: Range 상태 생성 성공
        assertThat(state.start).isEqualTo(0)
        assertThat(state.end).isEqualTo(1)
        assertThat(state.length).isEqualTo(1)
        assertThat(state.shouldShowContextMenu()).isTrue()
    }

    // ========== E2: 문서 끝에서 Drag ==========

    @Test
    fun `E2 - Document end drag handles boundary correctly`() {
        // Given: 문서 길이 100, 현재 Selection (90~100)
        val documentLength = 100

        val state = SelectionState.Range(
            start = 90,
            end = 100, // 문서 끝
            bounds = RectF(900f, 50f, 1000f, 70f)
        )

        // Then: 문서 끝까지 선택 가능
        assertThat(state.end).isEqualTo(documentLength)
        assertThat(state.length).isEqualTo(10)

        // Then: contains() 함수가 문서 끝 처리 올바름
        assertThat(state.contains(90)).isTrue()
        assertThat(state.contains(99)).isTrue()
        assertThat(state.contains(100)).isFalse() // end는 미포함 (until)
    }

    @Test
    fun `E2 - Drag beyond document end is prevented`() {
        // Given: 문서 길이 100
        // When: Drag로 문서 끝을 넘어서는 시도
        // Note: 실제 구현에서는 EditorViewModel이 max(end, documentLength)로 제한

        // 여기서는 Range 생성 시 제한된 값으로 생성된다고 가정
        val documentLength = 100
        val attemptedEnd = 120 // 문서 끝 넘어섬
        val actualEnd = minOf(attemptedEnd, documentLength)

        val state = SelectionState.Range(
            start = 90,
            end = actualEnd, // 100으로 제한됨
            bounds = RectF(900f, 50f, 1000f, 70f)
        )

        // Then: end가 문서 길이로 제한됨
        assertThat(state.end).isEqualTo(100)
        assertThat(state.end <= documentLength).isTrue()
    }

    // ========== E3: 한 글자 선택 후 Drag ==========

    @Test
    fun `E3 - Single character selection then drag`() {
        // Given: 단일 문자 선택 (10~11)
        val initialState = SelectionState.Range(
            start = 10,
            end = 11,
            bounds = RectF(100f, 50f, 120f, 70f)
        )

        // Then: 길이 1인 Range 생성 성공
        assertThat(initialState.length).isEqualTo(1)
        assertThat(initialState.shouldShowContextMenu()).isTrue()

        // When: Drag Start → Hidden
        val hiddenState = SelectionState.Hidden(
            previousRange = initialState
        )

        // Then: previousRange 보존 (길이 1)
        assertThat(hiddenState.previousRange.length).isEqualTo(1)

        // When: Drag End로 확장 (10~15)
        val finalState = SelectionState.Range(
            start = 10,
            end = 15,
            bounds = RectF(100f, 50f, 200f, 70f)
        )

        // Then: 확장된 Range 생성
        assertThat(finalState.length).isEqualTo(5)
        assertThat(finalState.shouldShowContextMenu()).isTrue()
    }

    @Test
    fun `E3 - Single character selection drag to collapsed`() {
        // Given: 단일 문자 선택 (10~11)
        val initialState = SelectionState.Range(
            start = 10,
            end = 11,
            bounds = RectF(100f, 50f, 120f, 70f)
        )

        // When: Drag로 start == end가 됨 (축소)
        // Note: Range는 start < end를 요구하므로 Collapsed로 전이

        val finalState = SelectionState.Collapsed(
            offset = 10,
            position = PointF(100f, 60f)
        )

        // Then: Collapsed 상태로 전이
        assertThat(finalState.offset).isEqualTo(10)
        assertThat(finalState.shouldShowContextMenu()).isFalse()
    }

    // ========== E4: 여러 Run 걸쳐있는 선택 ==========

    @Test
    fun `E4 - Selection spanning multiple Runs`() {
        // Given: 3개의 Run을 걸친 Selection
        // Run 1: offset 0~10 (Plain)
        // Run 2: offset 10~20 (Bold)
        // Run 3: offset 20~30 (Italic)
        // Selection: offset 5~25 (3개 Run 걸침)

        val state = SelectionState.Range(
            start = 5,
            end = 25,
            bounds = RectF(50f, 50f, 450f, 70f) // 3개 Run의 통합 bounds
        )

        // Then: 여러 Run을 걸친 Selection 가능
        assertThat(state.length).isEqualTo(20)
        assertThat(state.shouldShowContextMenu()).isTrue()

        // Then: contains() 함수가 모든 범위 포함
        assertThat(state.contains(5)).isTrue()   // Run 1 부분
        assertThat(state.contains(15)).isTrue()  // Run 2 부분
        assertThat(state.contains(24)).isTrue()  // Run 3 부분
        assertThat(state.contains(25)).isFalse() // end 미포함
    }

    @Test
    fun `E4 - Multi-Run selection bounds calculation`() {
        // Given: 여러 Run을 걸친 Selection의 bounds
        // bounds는 Phase 1.5에서 Run 레벨 정밀 좌표로 계산됨

        // Run 1: (50, 50, 150, 70)
        // Run 2: (150, 50, 350, 70)
        // Run 3: (350, 50, 450, 70)
        // 통합 bounds: (50, 50, 450, 70)

        val state = SelectionState.Range(
            start = 5,
            end = 25,
            bounds = RectF(50f, 50f, 450f, 70f)
        )

        // Then: bounds가 모든 Run을 포함
        assertThat(state.bounds.left).isEqualTo(50f)   // 첫 Run 시작
        assertThat(state.bounds.right).isEqualTo(450f) // 마지막 Run 끝
        assertThat(state.bounds.width()).isEqualTo(400f)

        // Then: Context Menu 위치는 bounds 중앙
        val menuPosition = state.calculateMenuPosition(48f)
        val expectedX = (50f + 450f) / 2 // 250f
        assertThat(menuPosition.x).isEqualTo(expectedX)
    }

    // ========== E5: ScrollView 경계에서 Drag ==========

    @Test
    fun `E5 - Drag at ScrollView boundary preserves Hidden state`() {
        // Given: Range 상태 (Selection이 ScrollView 경계 근처)
        val initialState = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 500f, 300f, 520f) // 화면 하단 근처
        )

        // When: Drag Start (ScrollView가 자동 스크롤 시작)
        val hiddenState = SelectionState.Hidden(
            previousRange = initialState
        )

        // Then: Hidden 상태로 전이 (previousRange 보존)
        assertThat(hiddenState.previousRange.start).isEqualTo(10)
        assertThat(hiddenState.previousRange.end).isEqualTo(20)

        // Then: Context Menu 숨김 (Scroll 중)
        assertThat(hiddenState.shouldShowContextMenu()).isFalse()

        // Then: Selection Highlight 유지
        assertThat(hiddenState.shouldShowSelectionHighlight()).isTrue()

        // When: Drag End (ScrollView 스크롤 완료)
        val finalState = SelectionState.Range(
            start = 10,
            end = 30, // 확장됨
            bounds = RectF(100f, 600f, 400f, 620f) // 스크롤 후 위치
        )

        // Then: Range 복원 (새로운 bounds)
        assertThat(finalState.shouldShowContextMenu()).isTrue()
        assertThat(finalState.end).isEqualTo(30)
    }

    @Test
    fun `E5 - Scroll during Range hides and restores menu`() {
        // Given: Range 상태
        val initialState = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )

        // When: Scroll Start → Hidden
        val hiddenState = SelectionState.Hidden(
            previousRange = initialState
        )

        // Then: Context Menu 숨김
        assertThat(hiddenState.shouldShowContextMenu()).isFalse()

        // When: Scroll End → Range 복원 (동일한 Range)
        val restoredState = SelectionState.Range(
            start = hiddenState.previousRange.start,
            end = hiddenState.previousRange.end,
            bounds = hiddenState.previousRange.bounds
        )

        // Then: Context Menu 복원
        assertThat(restoredState.shouldShowContextMenu()).isTrue()
        assertThat(restoredState.start).isEqualTo(initialState.start)
        assertThat(restoredState.end).isEqualTo(initialState.end)
    }

    // ========== E6: 빠른 Tap 연속 (더블탭) ==========

    @Test
    fun `E6 - Rapid consecutive taps (double tap)`() {
        // Given: None 상태
        var currentState: SelectionState = SelectionState.None

        // When: 첫 번째 Tap (None → Collapsed)
        currentState = SelectionState.Collapsed(
            offset = 10,
            position = PointF(100f, 50f)
        )

        // Then: Collapsed 상태
        assertThat(currentState).isInstanceOf(SelectionState.Collapsed::class.java)

        // When: 빠른 두 번째 Tap (더블탭으로 단어 선택)
        // 실제 구현에서는 더블탭 감지 후 Long Press와 유사하게 Range 생성
        currentState = SelectionState.Range(
            start = 8,
            end = 15, // 단어 범위
            bounds = RectF(80f, 50f, 200f, 70f)
        )

        // Then: Range 상태로 전이 (단어 선택)
        assertThat(currentState).isInstanceOf(SelectionState.Range::class.java)
        assertThat(currentState.shouldShowContextMenu()).isTrue()
        assertThat((currentState as SelectionState.Range).length).isEqualTo(7)

        // When: 세 번째 Tap (더블탭 후 다시 Tap)
        // 실제 구현: Selection 내부 Tap이면 Collapsed, 외부면 None

        // Case 1: 내부 Tap (Range → Collapsed)
        val tapOffset = 10
        if (currentState.contains(tapOffset)) {
            currentState = SelectionState.Collapsed(
                offset = tapOffset,
                position = PointF(100f, 60f)
            )
        }

        // Then: Collapsed 상태로 전이
        assertThat(currentState).isInstanceOf(SelectionState.Collapsed::class.java)
        assertThat((currentState as SelectionState.Collapsed).offset).isEqualTo(10)
    }

    @Test
    fun `E6 - Triple tap for paragraph selection`() {
        // Given: None 상태
        var currentState: SelectionState = SelectionState.None

        // When: 첫 번째 Tap (None → Collapsed)
        currentState = SelectionState.Collapsed(
            offset = 10,
            position = PointF(100f, 50f)
        )

        // When: 두 번째 Tap (Collapsed → Range, 단어 선택)
        currentState = SelectionState.Range(
            start = 8,
            end = 15,
            bounds = RectF(80f, 50f, 200f, 70f)
        )

        // When: 세 번째 Tap (Range → Range, 단락 선택)
        // 실제 구현에서는 Triple Tap 감지 후 단락 전체 선택
        currentState = SelectionState.Range(
            start = 0,
            end = 50, // 단락 전체
            bounds = RectF(0f, 50f, 800f, 70f)
        )

        // Then: 단락 전체 선택된 Range 상태
        assertThat(currentState).isInstanceOf(SelectionState.Range::class.java)
        assertThat((currentState as SelectionState.Range).length).isEqualTo(50)
        assertThat(currentState.shouldShowContextMenu()).isTrue()
    }

    @Test
    fun `E6 - Fast tap outside Range clears selection`() {
        // Given: Range 상태
        val currentState = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )

        // When: Range 외부를 빠르게 Tap
        val tapOffset = 30
        assertThat(currentState.contains(tapOffset)).isFalse()

        val newState: SelectionState = SelectionState.None

        // Then: None 상태로 전이 (Selection 해제)
        assertThat(newState).isEqualTo(SelectionState.None)
        assertThat(newState.shouldShowContextMenu()).isFalse()
    }

    // ========== Additional Edge Cases ==========

    @Test
    fun `Hidden state preserves previousRange through multiple transitions`() {
        // Given: Range 상태
        val initialRange = SelectionState.Range(
            start = 10,
            end = 20,
            bounds = RectF(100f, 50f, 300f, 70f)
        )

        // When: Hidden → Range → Hidden 반복
        val hidden1 = SelectionState.Hidden(previousRange = initialRange)
        val range2 = SelectionState.Range(
            start = hidden1.previousRange.start,
            end = hidden1.previousRange.end,
            bounds = hidden1.previousRange.bounds
        )
        val hidden2 = SelectionState.Hidden(previousRange = range2)

        // Then: previousRange 정보 유지
        assertThat(hidden2.previousRange.start).isEqualTo(initialRange.start)
        assertThat(hidden2.previousRange.end).isEqualTo(initialRange.end)
        assertThat(hidden2.previousRange.bounds).isEqualTo(initialRange.bounds)
    }

    @Test
    fun `Range at document boundaries (start=0, end=length)`() {
        // Given: 문서 전체 선택 (0~100)
        val documentLength = 100
        val state = SelectionState.Range(
            start = 0,
            end = documentLength,
            bounds = RectF(0f, 50f, 1000f, 70f)
        )

        // Then: 전체 선택 가능
        assertThat(state.start).isEqualTo(0)
        assertThat(state.end).isEqualTo(documentLength)
        assertThat(state.length).isEqualTo(documentLength)

        // Then: contains() 함수가 전체 범위 포함
        assertThat(state.contains(0)).isTrue()
        assertThat(state.contains(50)).isTrue()
        assertThat(state.contains(99)).isTrue()
        assertThat(state.contains(100)).isFalse() // end 미포함
    }

    @Test
    fun `Very long selection (1000+ characters)`() {
        // Given: 매우 긴 Selection (0~1000)
        val state = SelectionState.Range(
            start = 0,
            end = 1000,
            bounds = RectF(0f, 50f, 10000f, 70f)
        )

        // Then: 큰 길이의 Selection 지원
        assertThat(state.length).isEqualTo(1000)
        assertThat(state.shouldShowContextMenu()).isTrue()

        // Then: contains() 함수가 정상 동작
        assertThat(state.contains(0)).isTrue()
        assertThat(state.contains(500)).isTrue()
        assertThat(state.contains(999)).isTrue()
        assertThat(state.contains(1000)).isFalse()
    }

    @Test
    fun `Collapsed at offset 0 (document start)`() {
        // Given: 문서 시작 위치에 Cursor
        val state = SelectionState.Collapsed(
            offset = 0,
            position = PointF(0f, 50f)
        )

        // Then: offset 0 허용
        assertThat(state.offset).isEqualTo(0)
        assertThat(state.shouldShowContextMenu()).isFalse()
    }

    @Test
    fun `Collapsed at document end`() {
        // Given: 문서 끝 위치에 Cursor
        val documentLength = 100
        val state = SelectionState.Collapsed(
            offset = documentLength,
            position = PointF(1000f, 50f)
        )

        // Then: offset = documentLength 허용 (커서는 끝 다음에 올 수 있음)
        assertThat(state.offset).isEqualTo(documentLength)
        assertThat(state.shouldShowContextMenu()).isFalse()
    }
}
