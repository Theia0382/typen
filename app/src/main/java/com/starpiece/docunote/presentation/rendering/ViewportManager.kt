package com.starpiece.docunote.presentation.rendering

import android.graphics.Rect
import android.graphics.RectF
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * 뷰포트 관리자
 *
 * 책임:
 * - 현재 화면 영역(뷰포트) 관리
 * - Paragraph 가시성 판단
 * - 가시 Paragraph 목록 조회
 *
 * MVP Phase 1 간소화:
 * - 단순 Rect 교차 검사
 * - 순차 탐색 (공간 인덱싱 없음)
 * - 고정 DPI (160) 사용
 *
 * Phase 2+ 추가:
 * - 줌 레벨 고려
 * - 마진 추가 (viewport 외곽 영역도 일부 렌더링)
 *
 * Phase 3 최적화:
 * - R-Tree 공간 인덱싱
 * - 이진 탐색
 * - 실시간 DPI 변경 지원
 *
 * 사용 예:
 * ```kotlin
 * val viewportManager = ViewportManager()
 * viewportManager.setViewport(Rect(0, 0, screenWidth, screenHeight))
 * val visibleParagraphs = viewportManager.getVisibleParagraphs(document, layoutEngine)
 * ```
 *
 * @see RenderingPipeline
 * @see TextRenderer
 */
class ViewportManager {

    // 현재 화면 영역 (픽셀 좌표)
    private var currentViewport: Rect = Rect(0, 0, 0, 0)

    // 화면 DPI (MVP: 고정값, Phase 3: 동적)
    private val dpi: Float = CoordinateSystem.DEFAULT_DPI

    /**
     * 뷰포트 설정
     *
     * 화면 영역을 업데이트합니다.
     * 일반적으로 스크롤 시 호출됩니다.
     *
     * @param viewport 화면 영역 (픽셀 좌표)
     *
     * MVP 간소화:
     * - 단순 Rect 교체
     * - 이벤트 발행 없음
     *
     * Phase 2+:
     * - 뷰포트 변경 이벤트 발행
     * - 줌 레벨 적용
     * - 마진 영역 추가 (viewport 확장)
     */
    fun setViewport(viewport: Rect) {
        currentViewport = viewport
    }

    /**
     * 현재 뷰포트 조회
     *
     * @return 현재 화면 영역 (픽셀 좌표)
     */
    fun getViewport(): Rect = currentViewport

    /**
     * 특정 영역이 화면에 보이는지 확인
     *
     * 주어진 EMU 좌표 영역이 현재 뷰포트와 교차하는지 판단합니다.
     *
     * @param bounds EMU 좌표계 경계
     * @return 가시 여부 (true: 화면에 보임, false: 화면 밖)
     *
     * MVP 간소화:
     * - 단순 교차 검사 (Rect.intersects)
     * - 고정 DPI 사용
     *
     * Phase 2+:
     * - 줌 레벨 고려
     * - 마진 영역 포함 (viewport 확장)
     * - 부분 가시성 판단 (전체 vs 일부)
     *
     * 주의:
     * - EMU → Pixel 변환 후 교차 검사
     * - 빈 bounds는 invisible로 처리
     */
    fun isVisible(bounds: RectEMU): Boolean {
        // 빈 영역은 invisible
        if (bounds.isEmpty()) {
            return false
        }

        // EMU → Pixel 변환
        val left = CoordinateSystem.emuToPixel(bounds.left, dpi)
        val top = CoordinateSystem.emuToPixel(bounds.top, dpi)
        val right = CoordinateSystem.emuToPixel(bounds.right, dpi)
        val bottom = CoordinateSystem.emuToPixel(bounds.bottom, dpi)

        val boundsPixel = RectF(left, top, right, bottom)

        // 뷰포트와 교차 여부 확인
        return currentViewport.intersects(
            boundsPixel.left.toInt(),
            boundsPixel.top.toInt(),
            boundsPixel.right.toInt(),
            boundsPixel.bottom.toInt()
        )
    }

    /**
     * 가시 Paragraph 목록 조회
     *
     * 문서에서 현재 화면에 보이는 모든 Paragraph를 찾아 반환합니다.
     * RenderingPipeline에서 렌더링할 Paragraph를 결정하는 데 사용됩니다.
     *
     * @param document 대상 문서
     * @param getParagraphBounds Paragraph bounds 조회 함수 (LayoutEngine 대용)
     * @return 화면에 보이는 Paragraph 목록
     *
     * MVP 간소화:
     * - 순차 탐색 (O(n))
     * - 모든 Section, 모든 Paragraph 검사
     * - 레이아웃 미계산 Paragraph는 스킵
     *
     * Phase 3 최적화:
     * - 공간 인덱싱 (R-Tree) 사용 → O(log n)
     * - 이진 탐색 (Y 좌표 기준)
     * - 캐싱 (viewport 변경 시에만 재계산)
     *
     * 주의:
     * - getParagraphBounds가 RectEMU.empty()를 반환하면 해당 Paragraph는 스킵
     * - 반환 순서는 문서 순서와 동일 (Section → Paragraph 순)
     */
    fun getVisibleParagraphs(
        document: Document,
        getParagraphBounds: (Paragraph) -> RectEMU
    ): List<Paragraph> {
        val visibleParagraphs = mutableListOf<Paragraph>()

        // 모든 Section 순회
        for (section in document.sections) {
            // 각 Section의 모든 Paragraph 순회
            for (paragraph in section.paragraphs) {
                // Paragraph bounds 조회
                val bounds = getParagraphBounds(paragraph)

                // 레이아웃 미계산 시 스킵
                if (bounds.isEmpty()) {
                    continue
                }

                // 가시성 확인
                if (isVisible(bounds)) {
                    visibleParagraphs.add(paragraph)
                }
            }
        }

        return visibleParagraphs
    }

    /**
     * 뷰포트 크기 반환
     *
     * @return 화면 크기 (너비, 높이) in pixels
     */
    fun getViewportSize(): Pair<Int, Int> {
        return Pair(currentViewport.width(), currentViewport.height())
    }

    /**
     * 뷰포트가 빈 영역인지 확인
     *
     * @return true if empty, false otherwise
     */
    fun isEmpty(): Boolean {
        return currentViewport.isEmpty
    }

    /**
     * 뷰포트 리셋 (0, 0, 0, 0)
     *
     * 용도:
     * - Activity 일시 정지 시
     * - 문서 닫기 시
     */
    fun reset() {
        currentViewport = Rect(0, 0, 0, 0)
    }
}

/**
 * Viewport 확장 함수 (Phase 2+)
 *
 * Viewport에 마진을 추가하여 확장합니다.
 * 스크롤 시 미리 주변 영역을 렌더링하여 부드러운 UX 제공합니다.
 *
 * @param margin 마진 크기 (픽셀)
 * @return 확장된 Viewport
 */
fun Rect.expand(margin: Int): Rect {
    return Rect(
        left - margin,
        top - margin,
        right + margin,
        bottom + margin
    )
}
