package com.starpiece.docunote.presentation.input

/**
 * 에디터 입력 모드.
 *
 * ## State Ownership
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
 * TextInput, HandwritingInput, ShapeDrawing, ElementSelect 순서로 구현.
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

    /** 도형 그리기 모드 (직선, 다각형, 화살표 등) */
    object ShapeDrawing : InputMode()

    /**
     * 요소(도형/이미지) 선택·조작 모드.
     *
     * element 의 선택, 이동, 크기 조절, 회전, longpress context menu 신호를 전담합니다. 본 모드
     * 진입 시점은 [ShapeDrawing] 과 동형으로 PointerType 무관하게 모든 down 입력을 element 조작
     * path 로 흡수합니다 — 손글씨가 필요하면 사용자가 [HandwritingInput] 으로 전환합니다.
     */
    object ElementSelect : InputMode()

    /**
     * 사용자 친화적 표시 이름.
     *
     * @return 한글 모드 이름
     */
    fun displayName(): String = when (this) {
        TextInput -> "텍스트 입력"
        HandwritingInput -> "손글씨"
        ShapeDrawing -> "도형 그리기"
        ElementSelect -> "요소 선택"
    }
}
