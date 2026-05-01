package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.PageInfo

/**
 * 용지 배경 렌더링 전담 클래스
 *
 * 책임:
 * - 그림자, 용지, 테두리 렌더링
 * - 다중 페이지 배경 렌더링 (DOCUNOTE-115 Stage 6)
 * - Paint 객체 캐싱 (클래스 레벨)
 * - 단일 책임: 배경 렌더링만
 *
 * DRY 원칙 준수:
 * - RenderingPipeline과 TextLayer에서 공통으로 사용
 * - 배경 렌더링 로직이 이 클래스에만 존재
 *
 * GC 최적화:
 * - Paint 객체를 클래스 레벨로 캐싱
 * - 매 프레임 Paint 생성 제거 (360개/초 → 0개/초)
 *
 * Thread-Safety:
 * - 불필요: UI Thread에서만 호출됨
 *
 * 다중 페이지 렌더링 (DOCUNOTE-115 Stage 6):
 * - LayoutEngine.getPages()에서 PageInfo 목록을 받아 각 페이지마다 배경 렌더링
 * - Phase 1에서는 gap 없이 연속 렌더링 (테두리/그림자로 페이지 구분)
 * - 문서 좌표(EMU)와 렌더링 좌표(Pixel)가 동일하게 유지됨
 * - 각 페이지 하단에 페이지 번호 표시 ("N / Total" 형태)
 *
 * @property positionCalculator 좌표 변환기 (DPI 조회용)
 */
class BackgroundRenderer(
    private val positionCalculator: PositionCalculator
) {
    companion object {
        private const val TAG = "BackgroundRenderer"
    }

    /**
     * 실제 화면 DPI
     *
     * DOCUNOTE-146 Stage 2: `PositionCalculator.getDPI()` 인터페이스 활용.
     * cast 패턴 제거 (DIP 충실). default implementation 이 fallback 보장.
     */
    private val actualDPI: Float by lazy {
        positionCalculator.getDPI()
    }

    /**
     * 그림자 Paint (캐싱)
     */
    private val shadowPaint = Paint().apply {
        color = Color.parseColor("#CCCCCC")
        style = Paint.Style.FILL
    }

    /**
     * 용지 Paint (캐싱)
     */
    private val pagePaint = Paint().apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    /**
     * 테두리 Paint (캐싱)
     */
    private val borderPaint = Paint().apply {
        color = Color.parseColor("#DDDDDD")
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }

    /**
     * 페이지 번호 텍스트 Paint (캐싱)
     *
     * DOCUNOTE-115 Stage 6: 각 페이지 하단에 페이지 번호 표시용
     */
    private val pageNumberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#AAAAAA")
        textSize = 24f
        textAlign = Paint.Align.CENTER
    }

    /**
     * 다중 페이지 배경 렌더링
     *
     * 모든 페이지에 대해 그림자 + 용지 + 테두리를 렌더링한다.
     * Phase 1에서는 gap 없이 연속 렌더링하며, 테두리/그림자로 페이지를 구분한다.
     *
     * 좌표계 설계 (Planning 7.2):
     * - 문서 좌표(EMU)에 gap을 포함하지 않는다.
     * - 문서 좌표와 렌더링 좌표가 완전히 동일하다 (변환 로직 불필요).
     * - hit test, 커서 계산에 gap 보정이 불필요하다.
     *
     * @param canvas 렌더링 대상
     * @param pages 페이지 정보 목록 (LayoutEngine.getPages())
     * @param pageWidthEMU 페이지 너비 (EMU)
     */
    fun renderMultiPageBackground(
        canvas: Canvas,
        pages: List<PageInfo>,
        pageWidthEMU: Int
    ) {
        if (pages.isEmpty()) return

        val pageWidthPx = CoordinateSystem.emuToPixel(pageWidthEMU, actualDPI)
        val pageLeft = 0f
        val shadowOffset = 4f
        val totalPageCount = pages.last().pageNumber

        for (page in pages) {
            val pageTopPx = CoordinateSystem.emuToPixel(page.pageOffsetY, actualDPI)
            val pageHeightPx = CoordinateSystem.emuToPixel(page.pageHeight, actualDPI)

            // 1. 그림자
            canvas.drawRect(
                pageLeft + shadowOffset,
                pageTopPx + shadowOffset,
                pageLeft + pageWidthPx + shadowOffset,
                pageTopPx + pageHeightPx + shadowOffset,
                shadowPaint
            )

            // 2. 흰색 용지
            canvas.drawRect(
                pageLeft,
                pageTopPx,
                pageLeft + pageWidthPx,
                pageTopPx + pageHeightPx,
                pagePaint
            )

            // 3. 테두리
            canvas.drawRect(
                pageLeft,
                pageTopPx,
                pageLeft + pageWidthPx,
                pageTopPx + pageHeightPx,
                borderPaint
            )

            // 4. 페이지 번호 표시 (페이지 하단 중앙, 여백 영역)
            val pageNumberText = "${page.pageNumber} / $totalPageCount"
            val bottomMarginPx = pageTopPx + pageHeightPx
            val pageNumberY = bottomMarginPx - 8f  // 하단 여백 안쪽 8px 위
            val pageNumberX = pageLeft + pageWidthPx / 2f
            canvas.drawText(pageNumberText, pageNumberX, pageNumberY, pageNumberPaint)
        }

        Log.d(TAG, "renderMultiPageBackground() - ${pages.size} pages rendered (total=$totalPageCount)")
    }

    /**
     * 용지 배경 렌더링
     *
     * 회색 배경 위에 흰색 A4 용지를 렌더링합니다.
     *
     * @param canvas 렌더링 대상
     * @param document 문서 (PageSettings 조회용)
     *
     * 렌더링 순서:
     * 1. 그림자 (용지 아래 약간 오른쪽 아래)
     * 2. 흰색 용지
     * 3. 용지 테두리
     */
    fun renderPageBackground(canvas: Canvas, document: Document) {
        val section = document.sections.firstOrNull() ?: return
        val pageSettings = section.pageSettings

        // EMU → Pixel 변환
        val pageWidthPx = CoordinateSystem.emuToPixel(pageSettings.pageWidth, actualDPI)
        val pageHeightPx = CoordinateSystem.emuToPixel(pageSettings.pageHeight, actualDPI)

        // 용지 시작 위치 (MVP: 왼쪽 정렬)
        val pageLeft = 0f
        val pageTop = 0f
        val shadowOffset = 4f

        // 1. 그림자 렌더링
        canvas.drawRect(
            pageLeft + shadowOffset,
            pageTop + shadowOffset,
            pageLeft + pageWidthPx + shadowOffset,
            pageTop + pageHeightPx + shadowOffset,
            shadowPaint
        )

        // 2. 흰색 용지 렌더링
        canvas.drawRect(
            pageLeft,
            pageTop,
            pageLeft + pageWidthPx,
            pageTop + pageHeightPx,
            pagePaint
        )

        // 3. 용지 테두리 렌더링
        canvas.drawRect(
            pageLeft,
            pageTop,
            pageLeft + pageWidthPx,
            pageTop + pageHeightPx,
            borderPaint
        )

        Log.d(TAG, "renderPageBackground() - rendered ${pageWidthPx}x${pageHeightPx}px (DPI=$actualDPI)")
    }
}
