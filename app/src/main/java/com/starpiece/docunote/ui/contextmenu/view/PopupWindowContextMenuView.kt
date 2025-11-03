package com.starpiece.docunote.ui.contextmenu.view

import android.content.Context
import android.graphics.PointF
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import android.widget.TextView
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.R
import com.starpiece.docunote.ui.contextmenu.model.ContextMenuItem

/**
 * PopupWindow 기반 Context Menu View 구현 (DOCUNOTE-33 Phase 3)
 *
 * ContextMenuView 인터페이스를 구현하며,
 * PopupWindow를 사용하여 Context Menu를 표시합니다.
 *
 * 책임:
 * - PopupWindow 생성 및 표시
 * - 메뉴 항목 UI 구성
 * - 메뉴 항목 클릭 이벤트 처리
 * - 메뉴 활성화/비활성화 상태 관리
 *
 * 사용 예시:
 * ```kotlin
 * val menuView = PopupWindowContextMenuView(context, parentView)
 * menuView.setOnItemClickListener { item ->
 *     Log.d("Menu", "Clicked: ${item.id}")
 * }
 * menuView.show(items, PointF(100f, 200f))
 * ```
 *
 * @property context Android Context
 * @property parent 메뉴를 표시할 부모 View
 *
 * @since DOCUNOTE-33 Phase 3
 */
class PopupWindowContextMenuView(
    private val context: Context,
    private val parent: View
) : ContextMenuView {

    private var popupWindow: PopupWindow? = null
    private var onItemClickListener: ((ContextMenuItem) -> Unit)? = null

    companion object {
        private const val TAG = "PopupWindowContextMenuView"
    }

    /**
     * Context Menu를 표시합니다.
     *
     * 지정된 위치에 PopupWindow를 생성하고 메뉴 항목을 표시합니다.
     * 이 메서드는 화면 경계 검사가 완료된 최종 위치를 전달받습니다.
     *
     * @param items 표시할 메뉴 항목 리스트
     * @param position 표시 위치 (화면 좌표, 픽셀)
     */
    override fun show(items: List<ContextMenuItem>, position: PointF) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "show() called with items=${items.size}, position=$position")
        }

        try {
            // 기존 PopupWindow가 있으면 닫기
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "show: dismissing existing PopupWindow if any")
            }
            dismiss()

            // 레이아웃 인플레이트
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "show: inflating R.layout.context_menu_selection")
            }
            val inflater = LayoutInflater.from(context)
            val contentView = inflater.inflate(R.layout.context_menu_selection, null)
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "show: contentView inflated successfully")
            }

            // 메뉴 항목 설정
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "show: calling setupMenuItems()")
            }
            setupMenuItems(contentView, items)

            // PopupWindow 생성
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "show: creating PopupWindow")
            }
            popupWindow = PopupWindow(
                contentView,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                true  // focusable
            ).apply {
                elevation = 8f
                isOutsideTouchable = true
                isFocusable = true
            }
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "show: PopupWindow created successfully")
            }

            // 위치 계산 및 표시
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "show: measuring contentView")
            }
            contentView.measure(
                View.MeasureSpec.UNSPECIFIED,
                View.MeasureSpec.UNSPECIFIED
            )
            val measuredWidth = contentView.measuredWidth
            val measuredHeight = contentView.measuredHeight
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "show: measured size - width=$measuredWidth, height=$measuredHeight")
            }

            // parent attached 확인
            val isParentAttached = parent.isAttachedToWindow
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "show: parent.isAttachedToWindow=$isParentAttached")
            }

            if (!isParentAttached) {
                Log.e(TAG, "show: ERROR - parent is not attached to window! Cannot show PopupWindow")
                return
            }

            // PopupWindow 표시
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "show: calling showAtLocation() at position=(${position.x.toInt()}, ${position.y.toInt()})")
            }
            val popup = popupWindow
            if (popup != null) {
                popup.showAtLocation(
                    parent,
                    Gravity.NO_GRAVITY,
                    position.x.toInt(),
                    position.y.toInt()
                )
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "show: showAtLocation() completed, isShowing=${popup.isShowing}")
                }
            } else {
                Log.e(TAG, "show: ERROR - popupWindow is null after creation!")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to show context menu at position (${position.x}, ${position.y})", e)
        }
    }

    /**
     * Context Menu를 닫습니다.
     *
     * PopupWindow를 dismiss하고 관련 리소스를 정리합니다.
     */
    override fun dismiss() {
        popupWindow?.dismiss()
        popupWindow = null
    }

    /**
     * 메뉴 항목 리스트를 업데이트합니다.
     *
     * 메뉴가 표시된 상태에서 항목 리스트를 동적으로 변경할 때 사용합니다.
     * 현재 구현에서는 메뉴를 다시 표시합니다.
     *
     * @param items 새로운 메뉴 항목 리스트
     */
    override fun updateItems(items: List<ContextMenuItem>) {
        // PopupWindow가 표시 중이면 다시 표시
        if (popupWindow?.isShowing == true) {
            val currentPosition = PointF(0f, 0f)  // 현재 위치 유지 (추후 개선)
            dismiss()
            show(items, currentPosition)
        }
    }

    /**
     * 메뉴 항목 클릭 리스너를 설정합니다.
     *
     * @param listener 클릭 리스너
     */
    override fun setOnItemClickListener(listener: (ContextMenuItem) -> Unit) {
        this.onItemClickListener = listener
    }

    /**
     * 메뉴 항목들을 설정합니다.
     *
     * 각 메뉴 항목에 대해:
     * - 활성화/비활성화 상태 설정
     * - 클릭 리스너 설정
     * - 비활성화 시 시각적 피드백 (투명도 조정)
     *
     * @param contentView 메뉴 레이아웃 View
     * @param items 메뉴 항목 리스트
     */
    private fun setupMenuItems(contentView: View, items: List<ContextMenuItem>) {
        // 복사 버튼
        val copyItem = items.find { it.id == "copy" }
        contentView.findViewById<TextView>(R.id.menu_copy)?.apply {
            isEnabled = copyItem?.isEnabled ?: false
            alpha = if (isEnabled) 1.0f else 0.5f
            setOnClickListener {
                copyItem?.let { onItemClickListener?.invoke(it) }
                dismiss()
            }
        }

        // 붙여넣기 버튼
        val pasteItem = items.find { it.id == "paste" }
        contentView.findViewById<TextView>(R.id.menu_paste)?.apply {
            isEnabled = pasteItem?.isEnabled ?: false
            alpha = if (isEnabled) 1.0f else 0.5f
            setOnClickListener {
                pasteItem?.let { onItemClickListener?.invoke(it) }
                dismiss()
            }
        }

        // 삭제 버튼
        val deleteItem = items.find { it.id == "delete" }
        contentView.findViewById<TextView>(R.id.menu_delete)?.apply {
            isEnabled = deleteItem?.isEnabled ?: false
            alpha = if (isEnabled) 1.0f else 0.5f
            setOnClickListener {
                deleteItem?.let { onItemClickListener?.invoke(it) }
                dismiss()
            }
        }
    }
}
