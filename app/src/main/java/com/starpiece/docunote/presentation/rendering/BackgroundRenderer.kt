package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl

/**
 * 용지 배경 렌더링 전담 클래스
 *
 * 책임:
 * - 그림자, 용지, 테두리 렌더링
 * - Paint 객체 캐싱 (클래스 레벨)
 * - 단일 책임: 배경 렌더링만
 *
 * DRY 원칙 준수:
 * - RenderingPipeline과 TextLayer에서 공통으로 사용
 * - 배경 렌더링 로직이 이 클래스에만 존재
 *
 * GC 최적화:
 * - Paint 객체 3개를 클래스 레벨로 캐싱
 * - 매 프레임 Paint 생성 제거 (360개/초 → 0개/초)
 *
 * Thread-Safety:
 * - 불필요: UI Thread에서만 호출됨
 *
 * 확장 계획:
 * - Phase 3+: 다크모드 지원
 * - Phase 3+: 줄 가이드, 격자 렌더링
 * - Phase 3+: 다중 페이지 렌더링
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
     */
    private val actualDPI: Float by lazy {
        (positionCalculator as? PositionCalculatorImpl)?.getDPI()
            ?: CoordinateSystem.DEFAULT_DPI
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
