package com.starpiece.docunote.presentation.ui.input

/**
 * 입력 모드 정의
 *
 * Phase 1: TextInput만 사용
 * Phase 2: HandwritingInput 추가
 * Phase 3: ShapeDrawing 추가
 */
sealed class InputMode {
    object TextInput : InputMode()
    object HandwritingInput : InputMode()
    object ShapeDrawing : InputMode()

    fun displayName(): String = when (this) {
        TextInput -> "텍스트 입력"
        HandwritingInput -> "손글씨"
        ShapeDrawing -> "도형 그리기"
    }
}
