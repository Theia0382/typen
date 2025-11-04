package com.starpiece.docunote.presentation.view

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout

/**
 * 중앙 상단 편집 툴바 (Phase 2)
 *
 * 책임:
 * - 편집 모드 전환 (선택, 텍스트, 펜, 지우개)
 * - Undo/Redo 버튼
 * - 줌 제어 (확대/축소/100%)
 *
 * MVP Phase 1: 구조만 준비, 기능은 Phase 2에 구현
 * - visibility="gone"으로 숨김
 * - 기본 구조만 제공
 *
 * Phase 2 구현 예정 기능:
 * - 편집 모드 버튼 (선택/텍스트/펜/지우개)
 * - Undo/Redo 스택 연동
 * - 줌 레벨 제어
 * - 버튼 상태 관리
 *
 * 사용 예시:
 * ```xml
 * <com.starpiece.docunote.presentation.viewmodel.view.EditorToolbar
 *     android:id="@+id/editor_toolbar"
 *     android:layout_width="match_parent"
 *     android:layout_height="48dp"
 *     android:visibility="gone" />
 * ```
 */
class EditorToolbar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    init {
        // MVP Phase 1: 구조만 준비
        orientation = HORIZONTAL
        // Phase 2: 버튼 초기화 및 리스너 설정
    }

    /**
     * 편집 모드 업데이트 (Phase 2)
     *
     * @param mode 현재 편집 모드
     */
    fun updateMode(mode: String) {
        // Phase 2: 모드에 따라 버튼 활성화 상태 변경
    }

    /**
     * Undo/Redo 가능 여부 업데이트 (Phase 2)
     *
     * @param canUndo Undo 가능 여부
     * @param canRedo Redo 가능 여부
     */
    fun updateUndoRedoState(canUndo: Boolean, canRedo: Boolean) {
        // Phase 2: Undo/Redo 버튼 활성화/비활성화
    }

    /**
     * 줌 레벨 업데이트 (Phase 2)
     *
     * @param zoomLevel 현재 줌 레벨 (%)
     */
    fun updateZoomLevel(zoomLevel: Int) {
        // Phase 2: 줌 레벨 표시 업데이트
    }
}
