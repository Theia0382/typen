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
 * - Activity 재생성 시 복원 필요 (시스템 글꼴 크기 · 언어 · 야간 모드 · density 변경 등 — 회전 ·
 *   하드웨어 키보드 연결 · 키보드 숨김 · navigation 축은 Activity 가 자체 처리해 재생성하지 않는다,
 *   ui-assembly Spec §4.3)
 * - ViewModel에 저장 시 불필요한 복잡도 증가
 * - Compose State Hoisting 패턴 준수
 *
 * ## Usage Example
 *
 * 아래 예시는 축약형이다 — 현행 필수 파라미터 `onFocusClaimChanged` / `onTabSelected` 를
 * 싣지 않는다.
 *
 * ```kotlin
 * @Composable
 * fun EditorScreen() {
 *     // State Hoisting: 편집 화면의 도구 상태가 소유(화면 재생성에 보존)
 *     val toolState = rememberEditorToolState(initialInputMode = InputMode.TextInput)
 *
 *     // State를 자식에 전달
 *     EditorCanvas(inputMode = toolState.inputMode)
 *     ToolbarPanel(currentInputMode = toolState.inputMode)
 * }
 * ```
 *
 * ## Lifecycle
 *
 * TextInput, ShapeDrawing, Lasso 세 모드로 구성됩니다. [TextInput] 에서는 element(도형/이미지) 선택·조작을 별도 모드
 * 없이 hit 우선(hit-first) 판정으로 흡수합니다 — Touch 가 element 위에 내려오면 제스처 엔진이 선택·이동·크기 조절·회전·
 * context menu 신호로 라우팅합니다. [Lasso] 에서는 선택이 올가미 결과로만 생깁니다 — 스타일러스 · 한 손가락이 올가미를
 * 그리고, 현재 선택 위 손가락만 그 선택을 조작합니다.
 *
 * @see com.starpiece.docunote.presentation.compose.screens.editor.EditorToolState State Hoisting 구현
 * @see com.starpiece.docunote.presentation.compose.screens.EditorCanvas inputMode 파라미터 사용
 * @see com.starpiece.docunote.presentation.compose.toolbar.ToolbarPanel currentInputMode 파라미터 사용
 */
sealed class InputMode {
    /** 텍스트 입력 모드 (키보드, 선택, 편집) */
    object TextInput : InputMode()

    /** 도형 그리기 모드 (직선, 다각형, 화살표 등) */
    object ShapeDrawing : InputMode()

    /** 올가미 모드 — 자유 곡선으로 손글씨 · 도형 · 이미지를 골라 묶음으로 다룬다(DRAW 탭 도구, 다른 도구를 고를 때까지 유지). */
    object Lasso : InputMode()

    /**
     * 사용자 친화적 표시 이름.
     *
     * @return 한글 모드 이름
     */
    fun displayName(): String = when (this) {
        TextInput -> "텍스트 입력"
        ShapeDrawing -> "도형 그리기"
        Lasso -> "올가미"
    }
}
