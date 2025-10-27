package com.starpiece.docunote.ui.contextmenu.view

import android.graphics.PointF
import com.starpiece.docunote.ui.contextmenu.model.ContextMenuItem

/**
 * Context Menu View 인터페이스
 *
 * MVP Pattern의 View 계층을 담당하는 인터페이스로, Context Menu의
 * UI 생성, 표시, 이벤트 처리를 책임집니다.
 *
 * Clean Architecture의 의존성 역전 원칙(DIP)을 따라 구체적인 구현체가 아닌
 * 인터페이스에 의존하도록 설계되었습니다.
 *
 * 책임:
 * - 메뉴 UI 생성 및 표시
 * - 메뉴 항목 클릭 이벤트 처리
 * - 메뉴 애니메이션 관리
 *
 * 구현체:
 * - PopupWindowContextMenuView (PopupWindow 기반, Phase 3에서 구현)
 *
 * @since DOCUNOTE-33 Phase 1
 */
interface ContextMenuView {
    /**
     * 지정된 위치에 Context Menu를 표시합니다.
     *
     * 이 메서드는 화면 경계 검사가 완료된 최종 위치를 전달받아
     * Context Menu를 화면에 표시합니다.
     *
     * @param items 표시할 메뉴 항목 리스트
     * @param position 메뉴를 표시할 화면 픽셀 좌표
     */
    fun show(items: List<ContextMenuItem>, position: PointF)

    /**
     * Context Menu를 닫습니다.
     *
     * 이 메서드는 PopupWindow를 dismiss하고 관련 리소스를 정리합니다.
     */
    fun dismiss()

    /**
     * 메뉴 항목 리스트를 업데이트합니다.
     *
     * 메뉴가 표시된 상태에서 항목 리스트를 동적으로 변경할 때 사용합니다.
     *
     * @param items 새로운 메뉴 항목 리스트
     */
    fun updateItems(items: List<ContextMenuItem>)

    /**
     * 메뉴 항목 클릭 리스너를 설정합니다.
     *
     * @param listener 메뉴 항목이 클릭되었을 때 호출될 리스너
     */
    fun setOnItemClickListener(listener: (ContextMenuItem) -> Unit)
}
