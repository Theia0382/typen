package com.starpiece.docunote.presentation.input

/**
 * 에디터 입력 모드.
 *
 * ## State Ownership (DOCUNOTE-88 Phase 5 완료)
 *
 * **UI 레이어에서 관리**:
 * - EditorScreen이 Single Source of Truth
 * - ViewModel에서 관리하지 않음 (UI-only state)
 * - rememberSaveable을 통해 자동 직렬화 가능 (Custom Saver 사용)
 *
 * **Design Rationale**:
 * - InputMode는 순수한 UI state (비즈니스 로직 아님)
 * - Configuration change 시 복원 필요 (화면 회전)
 * - ViewModel에 저장 시 불필요한 복잡도 증가
 * - Compose State Hoisting 패턴 준수
 *
 * ## Usage Example
 *
 * ```kotlin
 * @Composable
 * fun EditorScreen() {
 *     // State Hoisting: EditorScreen이 소유
 *     var inputMode by rememberSaveable(stateSaver = InputModeSaver) {
 *         mutableStateOf(InputMode.TextInput)
 *     }
 *
 *     // State를 자식에 전달
 *     EditorCanvas(inputMode = inputMode)
 *     ToolbarPanel(
 *         currentInputMode = inputMode,
 *         onInputModeChanged = { mode -> inputMode = mode }  // Callback으로 업데이트
 *     )
 * }
 * ```
 *
 * ## Lifecycle
 *
 * - Phase 1: TextInput만 사용
 * - Phase 2: HandwritingInput 추가
 * - Phase 3: ShapeDrawing 추가
 *
 * @see com.starpiece.docunote.ui.editor.EditorScreen State Hoisting 구현
 * @see com.starpiece.docunote.ui.editor.EditorCanvas inputMode 파라미터 사용
 * @see com.starpiece.docunote.ui.toolbar.ToolbarPanel currentInputMode 파라미터 사용
 */
sealed class InputMode {
    /** 텍스트 입력 모드 (키보드, 선택, 편집) */
    object TextInput : InputMode()

    /** 손글씨 입력 모드 (스타일러스 펜 드로잉) */
    object HandwritingInput : InputMode()

    /** 도형 그리기 모드 (직선, 다각형, 화살표 등) - Phase 3 계획 */
    object ShapeDrawing : InputMode()

    /**
     * 사용자 친화적 표시 이름.
     *
     * @return 한글 모드 이름
     */
    fun displayName(): String = when (this) {
        TextInput -> "텍스트 입력"
        HandwritingInput -> "손글씨"
        ShapeDrawing -> "도형 그리기"
    }
}
