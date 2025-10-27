package com.starpiece.docunote.ui.contextmenu.model

import android.graphics.PointF

/**
 * Context Menu의 상태 정보를 담는 데이터 클래스
 *
 * 이 클래스는 Context Menu의 가시성, 위치, 항목 리스트, 선택 상태 등을
 * 불변(immutable) 형태로 관리합니다.
 *
 * Clean Architecture의 단일 책임 원칙(SRP)을 따라 상태 정보만 담당하며,
 * 상태 변경은 복사(copy)를 통해 새로운 인스턴스를 생성하는 방식으로 처리됩니다.
 *
 * @property isVisible 메뉴의 가시성 여부
 * @property position 메뉴의 화면 좌표 (픽셀)
 * @property menuItems 표시할 메뉴 항목 리스트
 * @property selectedItem 현재 선택된 메뉴 항목 (null이면 선택 없음)
 *
 * @since DOCUNOTE-33 Phase 1
 */
data class ContextMenuState(
    val isVisible: Boolean = false,
    val position: PointF = PointF(0f, 0f),
    val menuItems: List<ContextMenuItem> = emptyList(),
    val selectedItem: ContextMenuItem? = null
) {
    companion object {
        /**
         * 초기 상태 (비가시 상태)를 생성합니다.
         *
         * @return 모든 속성이 기본값으로 설정된 초기 상태
         */
        fun initial() = ContextMenuState()
    }
}
