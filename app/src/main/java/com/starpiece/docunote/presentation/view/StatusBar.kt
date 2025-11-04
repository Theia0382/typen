package com.starpiece.docunote.presentation.view

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout

/**
 * 하단 상태바 (Phase 2)
 *
 * 책임:
 * - 페이지 번호 표시 (현재/전체)
 * - 줌 레벨 표시
 * - 단어 수 표시
 *
 * MVP Phase 1: 구조만 준비, 기능은 Phase 2에 구현
 * - visibility="gone"으로 숨김
 * - 기본 구조만 제공
 *
 * Phase 2 구현 예정 기능:
 * - 페이지 정보 실시간 업데이트
 * - 줌 레벨 표시 및 클릭 시 줌 다이얼로그
 * - 단어 수 계산 및 표시
 *
 * 사용 예시:
 * ```xml
 * <com.starpiece.docunote.presentation.viewmodel.view.StatusBar
 *     android:id="@+id/status_bar"
 *     android:layout_width="match_parent"
 *     android:layout_height="24dp"
 *     android:visibility="gone" />
 * ```
 */
class StatusBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    init {
        // MVP Phase 1: 구조만 준비
        orientation = HORIZONTAL
        // Phase 2: TextView 초기화
    }

    /**
     * 페이지 정보 업데이트 (Phase 2)
     *
     * @param currentPage 현재 페이지 번호
     * @param totalPages 전체 페이지 수
     */
    fun updatePageInfo(currentPage: Int, totalPages: Int) {
        // Phase 2: "Page 1 of 3" 표시
    }

    /**
     * 줌 레벨 업데이트 (Phase 2)
     *
     * @param zoomLevel 현재 줌 레벨 (%)
     */
    fun updateZoomLevel(zoomLevel: Int) {
        // Phase 2: "100%" 표시
    }

    /**
     * 단어 수 업데이트 (Phase 2)
     *
     * @param wordCount 현재 문서의 단어 수
     */
    fun updateWordCount(wordCount: Int) {
        // Phase 2: "1,234 words" 표시
    }
}
