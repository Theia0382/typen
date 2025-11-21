package com.starpiece.docunote.presentation.compose.contextmenu.model

/**
 * Context Menu의 개별 메뉴 항목을 나타내는 데이터 클래스
 *
 * 각 메뉴 항목은 고유 ID, 표시 텍스트, 아이콘, 액션, 활성화 상태를 포함합니다.
 * 이 클래스는 불변(immutable) 객체로 설계되어 상태 변경 시 새로운 인스턴스를 생성합니다.
 *
 * @property id 메뉴 항목의 고유 식별자 (문자열)
 * @property title 메뉴 항목에 표시할 텍스트
 * @property iconResId 메뉴 항목의 아이콘 리소스 ID (선택사항)
 * @property isEnabled 메뉴 항목의 활성화 여부 (false면 클릭 불가)
 * @property action 메뉴 항목 선택 시 실행할 액션
 *
 * @since DOCUNOTE-33 Phase 1
 */
data class ContextMenuItem(
    val id: String,
    val title: String,
    val iconResId: Int? = null,
    val isEnabled: Boolean = true,
    val action: ContextMenuAction
) {
    companion object {
        /**
         * 복사 메뉴 항목을 생성합니다.
         *
         * @param isEnabled 활성화 여부 (기본값: true)
         * @return 복사 액션을 수행하는 메뉴 항목
         */
        fun copy(isEnabled: Boolean = true) = ContextMenuItem(
            id = "copy",
            title = "복사",
            isEnabled = isEnabled,
            action = ContextMenuAction.Copy
        )

        /**
         * 붙여넣기 메뉴 항목을 생성합니다.
         *
         * @param isEnabled 활성화 여부 (기본값: true)
         * @return 붙여넣기 액션을 수행하는 메뉴 항목
         */
        fun paste(isEnabled: Boolean = true) = ContextMenuItem(
            id = "paste",
            title = "붙여넣기",
            isEnabled = isEnabled,
            action = ContextMenuAction.Paste
        )

        /**
         * 삭제 메뉴 항목을 생성합니다.
         *
         * @param isEnabled 활성화 여부 (기본값: true)
         * @return 삭제 액션을 수행하는 메뉴 항목
         */
        fun delete(isEnabled: Boolean = true) = ContextMenuItem(
            id = "delete",
            title = "삭제",
            isEnabled = isEnabled,
            action = ContextMenuAction.Delete
        )
    }
}
