package com.starpiece.docunote.presentation.view

import android.content.Context
import android.util.AttributeSet
import android.view.View

/**
 * 좌측 페이지 썸네일 패널 (Phase 2)
 *
 * 책임:
 * - 페이지 썸네일 목록 표시
 * - 페이지 선택 및 네비게이션
 * - 썸네일 이미지 생성 및 캐싱
 *
 * MVP Phase 1: 구조만 준비, 기능은 Phase 2에 구현
 * - visibility="gone"으로 숨김
 * - 기본 구조만 제공
 *
 * Phase 2 구현 예정 기능:
 * - RecyclerView 기반 썸네일 목록
 * - 썸네일 이미지 생성 (Bitmap 캐싱)
 * - 페이지 클릭 → EditorView 이동
 * - 현재 페이지 하이라이트
 *
 * 사용 예시:
 * ```xml
 * <com.starpiece.docunote.presentation.viewmodel.view.PageThumbnailPanel
 *     android:id="@+id/page_thumbnail_panel"
 *     android:layout_width="120dp"
 *     android:layout_height="match_parent"
 *     android:visibility="gone" />
 * ```
 */
class PageThumbnailPanel @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    init {
        // MVP Phase 1: 구조만 준비
        // Phase 2: RecyclerView 초기화, Adapter 설정
    }

    /**
     * 페이지 목록 업데이트 (Phase 2)
     *
     * @param pageCount 총 페이지 수
     */
    fun updatePages(pageCount: Int) {
        // Phase 2: 썸네일 목록 업데이트
    }

    /**
     * 현재 페이지 선택 (Phase 2)
     *
     * @param pageIndex 선택할 페이지 인덱스
     */
    fun selectPage(pageIndex: Int) {
        // Phase 2: 선택된 페이지 하이라이트
    }

    /**
     * 썸네일 이미지 업데이트 (Phase 2)
     *
     * @param pageIndex 페이지 인덱스
     */
    fun refreshThumbnail(pageIndex: Int) {
        // Phase 2: 썸네일 재생성 및 캐시 업데이트
    }
}
