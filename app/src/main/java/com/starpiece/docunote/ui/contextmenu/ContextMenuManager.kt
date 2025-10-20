package com.starpiece.docunote.ui.contextmenu

import android.graphics.PointF
import android.graphics.RectF
import android.view.View
import com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction
import com.starpiece.docunote.ui.contextmenu.model.ContextMenuItem

/**
 * Context Menu 관리 인터페이스
 *
 * Clean Architecture의 인터페이스 분리 원칙(ISP)을 따라 Context Menu의
 * 생성, 표시, 생명주기 관리를 담당하는 인터페이스입니다.
 *
 * 책임:
 * - Context Menu 생성 및 표시
 * - 메뉴 생명주기 관리
 * - 메뉴 상태 추적
 *
 * 구현체:
 * - ContextMenuManagerImpl (MVP Pattern 기반)
 *
 * @since DOCUNOTE-33 Phase 1
 */
interface ContextMenuManager {
    /**
     * Context Menu를 표시합니다.
     *
     * 이 메서드는 선택 영역의 bounds를 기준으로 Context Menu를 화면에 표시합니다.
     * 메뉴 위치는 내부적으로 PositionCalculator를 통해 계산되며,
     * 화면 경계를 벗어나지 않도록 자동 조정됩니다.
     *
     * @param anchor Context Menu를 표시할 기준 View (일반적으로 MainEditorView)
     * @param x 터치 이벤트의 화면 X 좌표 (픽셀)
     * @param y 터치 이벤트의 화면 Y 좌표 (픽셀)
     * @param selectionBounds 선택 영역의 화면 좌표 bounds (픽셀)
     * @param menuItems 표시할 메뉴 항목 리스트
     * @param onAction 메뉴 항목 선택 시 실행할 콜백
     */
    fun showContextMenu(
        anchor: View,
        x: Float,
        y: Float,
        selectionBounds: RectF,
        menuItems: List<ContextMenuItem>,
        onAction: (ContextMenuAction) -> Unit
    )

    /**
     * 현재 표시 중인 Context Menu를 닫습니다.
     *
     * 이 메서드는 PopupWindow를 dismiss하고 관련 리소스를 정리합니다.
     */
    fun dismissContextMenu()

    /**
     * Context Menu의 표시 여부를 확인합니다.
     *
     * @return true if Context Menu is currently showing, false otherwise
     */
    fun isShowing(): Boolean
}
