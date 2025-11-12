package com.starpiece.docunote.ui.contextmenu

import android.graphics.PointF
import android.graphics.RectF
import android.util.Log
import android.view.View
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.ui.contextmenu.model.ContextMenuAction
import com.starpiece.docunote.ui.contextmenu.model.ContextMenuItem
import com.starpiece.docunote.ui.contextmenu.view.ContextMenuView
import com.starpiece.docunote.ui.contextmenu.view.PopupWindowContextMenuView

/**
 * ContextMenuManager 구현체 (DOCUNOTE-33 Phase 3)
 *
 * PopupWindow 기반 Context Menu 관리:
 * - ContextMenuPresenter를 통한 위치 계산
 * - PopupWindowContextMenuView 생성 및 관리
 * - 메뉴 생명주기 관리
 * - 메뉴 항목 클릭 이벤트 처리
 *
 * MVP Pattern에서 Manager는 Presenter와 View를 연결하는
 * Controller 역할을 수행합니다.
 *
 * 사용 예시:
 * ```kotlin
 * val manager = ContextMenuManagerImpl(presenter, parent)
 * manager.showContextMenu(
 *     anchor = view,
 *     x = 100f,
 *     y = 200f,
 *     selectionBounds = RectF(50f, 50f, 150f, 100f),
 *     menuItems = listOf(...),
 *     onAction = { action ->
 *         when (action) {
 *             ContextMenuAction.COPY -> handleCopy()
 *             ContextMenuAction.PASTE -> handlePaste()
 *             ContextMenuAction.DELETE -> handleDelete()
 *         }
 *     }
 * )
 * ```
 *
 * @property presenter 메뉴 위치 계산 및 비즈니스 로직 담당
 * @property parent 메뉴를 표시할 부모 View
 *
 * @since DOCUNOTE-33 Phase 3
 */
class ContextMenuManagerImpl(
    private val presenter: ContextMenuPresenter,
    private val parent: View
) : ContextMenuManager {

    private var contextMenuView: ContextMenuView? = null

    /**
     * Context Menu를 표시합니다.
     *
     * 위치 계산 알고리즘:
     * 1. Presenter를 통해 메뉴 표시 위치 계산 (화면 경계 검사 포함)
     * 2. PopupWindowContextMenuView 생성
     * 3. 메뉴 항목 클릭 리스너 설정
     * 4. 지정된 위치에 메뉴 표시
     *
     * @param anchor Context Menu를 표시할 기준 View (MainEditorView)
     * @param x 터치 이벤트의 화면 X 좌표 (현재 미사용, 추후 확장용)
     * @param y 터치 이벤트의 화면 Y 좌표 (현재 미사용, 추후 확장용)
     * @param selectionBounds 선택 영역의 화면 좌표 bounds (RectF, 픽셀)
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
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "showContextMenu() called: x=$x, y=$y, bounds=$selectionBounds, menuItems=${menuItems.size}")
        }
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "showContextMenu: anchor=$anchor, parent=$parent")
        }

        // Context Menu View 생성 (없으면)
        if (contextMenuView == null) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "showContextMenu: creating new PopupWindowContextMenuView")
            }
            contextMenuView = PopupWindowContextMenuView(anchor.context, parent)
        } else {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "showContextMenu: reusing existing contextMenuView")
            }
        }

        // Stage 22: 메뉴 크기 추정 개선
        // 메뉴 크기: 아이템 개수에 따라 동적 계산
        val itemHeightDp = 48  // Material Design 권장 높이
        val menuWidthDp = 200  // 고정 너비 (최장 텍스트 기준)
        val menuHeightDp = itemHeightDp * menuItems.size

        // dp → px 변환
        val menuWidthPx = dpToPx(menuWidthDp)
        val menuHeightPx = dpToPx(menuHeightDp)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "[Stage 22] showContextMenu: menuSize=${menuWidthDp}dp x ${menuHeightDp}dp (${menuItems.size} items)")
            Log.d(TAG, "[Stage 22]   menuSizePx=${menuWidthPx}px x ${menuHeightPx}px")
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "showContextMenu: calling presenter.calculateMenuPosition()")
        }
        val position = presenter.calculateMenuPosition(
            selectionBounds = selectionBounds,
            menuWidth = menuWidthPx,
            menuHeight = menuHeightPx,
            screenWidth = parent.width,
            screenHeight = parent.height
        )

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Menu position calculated: $position")
        }

        // 메뉴 항목 클릭 리스너 설정
        contextMenuView?.setOnItemClickListener { item ->
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Menu item clicked: ${item.id}")
            }
            onAction(item.action)
        }

        // Context Menu 표시
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "showContextMenu: calling contextMenuView.show()")
        }
        contextMenuView?.show(menuItems, position)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "showContextMenu: contextMenuView.show() returned")
        }
    }

    /**
     * Context Menu를 닫습니다.
     *
     * PopupWindow를 dismiss하고 관련 리소스를 정리합니다.
     */
    override fun dismissContextMenu() {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "dismissContextMenu")
        }
        contextMenuView?.dismiss()
    }

    /**
     * Context Menu 표시 여부를 반환합니다.
     *
     * @return Context Menu가 표시 중이면 true, 아니면 false
     *
     * Note: Phase 4에서 PopupWindowContextMenuView에 isShowing() 추가 필요
     */
    override fun isShowing(): Boolean {
        // TODO: Phase 4에서 PopupWindowContextMenuView.isShowing() 구현 후 연동
        return false
    }

    /**
     * dp를 px로 변환합니다.
     *
     * @param dp 변환할 dp 값
     * @return px 값
     */
    private fun dpToPx(dp: Int): Int {
        val density = parent.context.resources.displayMetrics.density
        return (dp * density).toInt()
    }

    companion object {
        private const val TAG = "ContextMenuManager"
    }
}
