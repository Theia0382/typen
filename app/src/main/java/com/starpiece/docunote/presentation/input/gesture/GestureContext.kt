package com.starpiece.docunote.presentation.input.gesture

import androidx.compose.ui.input.pointer.PointerType
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.presentation.input.InputMode

/**
 * 제스처 전이 결정에 필요한 컨텍스트 정보.
 *
 * [GestureManager]가 올바른 상태 전이를 결정하기 위해 필요한 외부 정보를 캡슐화합니다.
 * 이 정보는 현재 앱 상태와 사용자 입력 방식을 반영합니다.
 *
 * ## 사용 예시
 * ```kotlin
 * val context = GestureContext(
 *     inputMode = InputMode.TextInput,
 *     penType = PenType.PEN,
 *     handleHitResult = HandleType.START,  // 핸들 터치 시
 *     pointerType = PointerType.Touch
 * )
 *
 * val result = gestureManager.processEvent(event, context)
 * ```
 *
 * ## 전이 결정 로직
 *
 * 1. **handleHitResult**: 핸들 터치 시 HandleDragging 상태로 전이
 * 2. **pointerType**:
 *    - Touch + TextInput: SingleTouch -> Tap/LongPress/Drag
 *    - Touch + HandwritingInput: Handwriting
 *    - Stylus: Handwriting (penType이 ERASER가 아닌 경우)
 *    - Eraser: Erasing
 * 3. **penType**: Eraser 타입이면 Stylus도 Erasing으로 전이
 * 4. **inputMode**: TextInput vs HandwritingInput 분기
 *
 * @property inputMode 현재 입력 모드 (TextInput, HandwritingInput, ShapeDrawing)
 * @property penType 현재 펜 타입 (PEN, PRESSURE_PEN, HIGHLIGHTER, ERASER)
 * @property handleHitResult 핸들 히트 테스트 결과 (START, END, 또는 null)
 * @property pointerType 입력 장치 타입 (Touch, Stylus, Eraser, Mouse)
 *
 * @see GestureManager 상태 머신 인터페이스
 * @see InputMode 입력 모드 열거형
 * @see PenType 펜 타입 열거형
 * @see HandleType 핸들 타입 열거형
 */
data class GestureContext(
    val inputMode: InputMode,
    val penType: PenType,
    val handleHitResult: HandleType?,
    val pointerType: PointerType
) {
    /**
     * 현재 컨텍스트가 지우개 모드인지 확인합니다.
     *
     * 다음 조건 중 하나라도 만족하면 지우개 모드입니다:
     * - pointerType이 Eraser (스타일러스 뒷면)
     * - penType이 ERASER (지우개 도구 선택)
     *
     * @return 지우개 모드이면 true
     */
    fun isEraserMode(): Boolean {
        return pointerType == PointerType.Eraser || penType == PenType.ERASER
    }

    /**
     * 현재 컨텍스트가 텍스트 입력 모드인지 확인합니다.
     *
     * @return TextInput 모드이면 true
     */
    fun isTextInputMode(): Boolean {
        return inputMode is InputMode.TextInput
    }

    /**
     * 현재 컨텍스트가 손글씨 입력 모드인지 확인합니다.
     *
     * @return HandwritingInput 모드이면 true
     */
    fun isHandwritingMode(): Boolean {
        return inputMode is InputMode.HandwritingInput
    }

    /**
     * 현재 컨텍스트가 도형 그리기 모드인지 확인합니다.
     *
     * @return ShapeDrawing 모드이면 true
     */
    fun isShapeDrawingMode(): Boolean {
        return inputMode is InputMode.ShapeDrawing
    }

    /**
     * 현재 입력이 스타일러스인지 확인합니다.
     *
     * @return Stylus 또는 Eraser 타입이면 true
     */
    fun isStylusInput(): Boolean {
        return pointerType == PointerType.Stylus || pointerType == PointerType.Eraser
    }

    /**
     * 핸들이 터치되었는지 확인합니다.
     *
     * @return 핸들 히트 테스트 결과가 있으면 true
     */
    fun hasHandleHit(): Boolean {
        return handleHitResult != null
    }
}
