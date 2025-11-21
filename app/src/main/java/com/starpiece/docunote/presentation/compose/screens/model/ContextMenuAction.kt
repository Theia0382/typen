package com.starpiece.docunote.presentation.compose.contextmenu.model

/**
 * Context Menu에서 수행할 수 있는 액션을 정의하는 sealed class
 *
 * Sealed class를 사용하여 타입 안전성을 보장하고, when 표현식에서
 * 모든 케이스를 처리했는지 컴파일 타임에 검증할 수 있습니다.
 *
 * Clean Architecture의 개방-폐쇄 원칙(OCP)을 따라 새로운 액션을 추가할 때
 * 기존 코드를 수정하지 않고 확장할 수 있도록 설계되었습니다.
 *
 * @since DOCUNOTE-33 Phase 1
 */
sealed class ContextMenuAction {
    /**
     * 선택된 텍스트를 클립보드에 복사하고 삭제합니다.
     * (Stage 34-35: DOCUNOTE-90)
     */
    object Cut : ContextMenuAction()

    /**
     * 선택된 텍스트를 클립보드에 복사합니다.
     */
    object Copy : ContextMenuAction()

    /**
     * 클립보드의 내용을 현재 커서 위치에 붙여넣습니다.
     */
    object Paste : ContextMenuAction()

    /**
     * 선택된 텍스트를 삭제합니다.
     */
    object Delete : ContextMenuAction()

    /**
     * 서식을 적용합니다.
     *
     * @property formatType 적용할 서식 타입
     */
    data class ApplyFormat(val formatType: FormatType) : ContextMenuAction()
}

/**
 * 적용 가능한 텍스트 서식 타입
 *
 * @since DOCUNOTE-33 Phase 1
 */
enum class FormatType {
    /**
     * 굵게 (Bold)
     */
    BOLD,

    /**
     * 기울임 (Italic)
     */
    ITALIC,

    /**
     * 밑줄 (Underline)
     */
    UNDERLINE,

    /**
     * 취소선 (Strikethrough)
     */
    STRIKETHROUGH
}
