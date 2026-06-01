package com.starpiece.docunote.presentation.input

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [ModeSelectionGuard] 모드 전환 선택 가드 정책 단위 테스트.
 *
 * # 검증 영역
 *
 * - **TextInput 진입 시 선택 보존**: element 선택·조작이 일어나는 모드이므로 해제하지 않음.
 * - **비-TextInput 진입 시 해제**: HandwritingInput / ShapeDrawing 은 element 선택을 다루지
 *   않으므로 stale 선택 누수를 막기 위해 해제 대상.
 * - **전수 정합**: [InputMode] sealed 3-arm 전체에 대해 정책이 일관.
 */
class ModeSelectionGuardTest {

    @Test
    fun `TextInput 진입은 선택을 보존한다 (해제 false)`() {
        assertFalse(
            "TextInput 은 element 선택·조작 모드이므로 해제 대상이 아니다",
            ModeSelectionGuard.shouldDeselectOnEnter(InputMode.TextInput)
        )
    }

    @Test
    fun `HandwritingInput 진입은 stale 선택을 해제한다 (해제 true)`() {
        assertTrue(
            "HandwritingInput 은 element 선택을 다루지 않으므로 해제 대상이다",
            ModeSelectionGuard.shouldDeselectOnEnter(InputMode.HandwritingInput)
        )
    }

    @Test
    fun `ShapeDrawing 진입은 stale 선택을 해제한다 (해제 true)`() {
        assertTrue(
            "ShapeDrawing 은 element 선택을 다루지 않으므로 해제 대상이다",
            ModeSelectionGuard.shouldDeselectOnEnter(InputMode.ShapeDrawing)
        )
    }

    @Test
    fun `정확히 TextInput 만 선택을 보존한다 (3-arm 전수)`() {
        // TextInput 만 false, 나머지 전부 true 인지 전수 확인.
        val modes = listOf(
            InputMode.TextInput,
            InputMode.HandwritingInput,
            InputMode.ShapeDrawing
        )
        val preserved = modes.filterNot { ModeSelectionGuard.shouldDeselectOnEnter(it) }
        assertTrue(
            "선택을 보존하는 모드는 TextInput 하나뿐이어야 한다",
            preserved == listOf<InputMode>(InputMode.TextInput)
        )
    }
}
