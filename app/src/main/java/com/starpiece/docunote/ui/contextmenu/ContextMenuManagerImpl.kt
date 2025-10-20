package com.starpiece.docunote.ui.contextmenu

import android.graphics.PointF
import android.graphics.RectF
import android.util.Log
import android.view.View
import com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction
import com.starpiece.docunote.ui.contextmenu.model.ContextMenuItem

/**
 * ContextMenuManager 인터페이스의 구현체 (Stub)
 *
 * Phase 1에서는 인터페이스 정의 및 기본 구조 구축에 집중하므로,
 * 실제 구현은 Phase 3 이후에 진행됩니다.
 *
 * 현재는 메서드 호출 로깅만 수행하는 stub 구현입니다.
 *
 * Phase 3+에서 구현 예정:
 * - ContextMenuPresenter와의 연동
 * - PopupWindowContextMenuView 생성 및 관리
 * - 메뉴 생명주기 관리
 *
 * @since DOCUNOTE-33 Phase 1
 */
class ContextMenuManagerImpl : ContextMenuManager {
    private companion object {
        const val TAG = "ContextMenuManager"
    }

    /**
     * Context Menu를 표시합니다. (Stub)
     *
     * Phase 3에서 구현 예정:
     * - ContextMenuPresenter를 통한 위치 계산
     * - PopupWindowContextMenuView 생성 및 표시
     * - 화면 경계 검사 및 위치 조정
     *
     * @param anchor Context Menu를 표시할 기준 View
     * @param x 터치 이벤트의 화면 X 좌표
     * @param y 터치 이벤트의 화면 Y 좌표
     * @param selectionBounds 선택 영역의 화면 좌표 bounds
     * @param menuItems 표시할 메뉴 항목 리스트
     * @param onAction 메뉴 항목 선택 시 실행할 콜백
     */
    override fun showContextMenu(
        anchor: View,
        x: Float,
        y: Float,
        selectionBounds: RectF,
        menuItems: List<ContextMenuItem>,
        onAction: (ContextMenuAction) -> Unit
    ) {
        Log.d(TAG, "showContextMenu called: x=$x, y=$y, selectionBounds=$selectionBounds")
        Log.d(TAG, "menuItems count: ${menuItems.size}")
        // TODO: Phase 3에서 구현
        // - ContextMenuPresenter를 통한 위치 계산
        // - PopupWindowContextMenuView 생성 및 표시
    }

    /**
     * 현재 표시 중인 Context Menu를 닫습니다. (Stub)
     *
     * Phase 3에서 구현 예정:
     * - PopupWindow dismiss
     * - 리소스 정리
     */
    override fun dismissContextMenu() {
        Log.d(TAG, "dismissContextMenu called")
        // TODO: Phase 3에서 구현
    }

    /**
     * Context Menu의 표시 여부를 확인합니다. (Stub)
     *
     * Phase 3에서 구현 예정:
     * - PopupWindow의 isShowing 상태 반환
     *
     * @return 현재는 항상 false 반환 (stub)
     */
    override fun isShowing(): Boolean {
        Log.d(TAG, "isShowing called: returning false (stub)")
        // TODO: Phase 3에서 구현
        return false
    }
}
