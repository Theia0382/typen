package com.starpiece.docunote.presentation.rendering

import android.graphics.Path
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.layout.CoordinateSystem

/**
 * Page-First Domain Model v2 의 [StrokeElement] (좌표 + 필압) 를 Android [Path] 로 변환하는
 * 컨버터 (DOCUNOTE-158 Stage 2 — Tier B-1 Stroke v2 마이그레이션).
 *
 * # 책임 (DeterministicBrush 알고리즘 보존)
 *
 * Domain Layer 의 [StrokeElement] 는 좌표 데이터 + 펜 속성 만 가지고 있고, Presentation
 * Layer 에서 렌더링을 위해 [Path] 로 변환합니다. 이를 통해 Domain Layer 의 Android
 * Framework 의존성을 제거합니다 (Clean Architecture 정합).
 *
 * 본 변환기는 단순 직선 연결 (lineTo) 방식의 *중심선* Path 를 생성합니다 — PEN /
 * HIGHLIGHTER / ERASER 의 균일 굵기 렌더링용. 가변 굵기 (PRESSURE_PEN) 의 Outline Path
 * 생성은 [StrokePathGenerator] 가 담당합니다 (Catmull-Rom Spline 보간 + variable-width
 * outline + tangent-continuous caps).
 *
 * # v1 → v2 마이그레이션 정합 (DOCUNOTE-158 Stage 2)
 *
 * v1 `Stroke` (`handwriting/model/Stroke.kt`) 는 폐기되었으며, 본 변환기는 v2
 * [StrokeElement] (PageElement sealed 자식 1/3) 의 `points: List<StrokePoint>` 를 직접
 * 사용합니다. [StrokePoint] 자체의 좌표 / 필압 / timestamp 시그니처는 v1 / v2 동일.
 *
 * @see StrokeElement
 * @see StrokePathGenerator
 */
object StrokePathConverter {
    /**
     * [StrokeElement] 를 Android [Path] 로 변환 (단순 lineTo 시퀀스).
     *
     * EMU 좌표계로 저장된 `points` 를 픽셀 단위 Path 로 변환합니다. DPI 를 고려하여
     * 좌표를 변환합니다 ([CoordinateSystem.emuToPixel] SSoT).
     *
     * @param element 변환할 [StrokeElement] (Domain v2 Page overlay element).
     * @param dpi 화면 DPI (EMU → Pixel 변환 스칼라).
     * @return Android [Path] 객체 (렌더링 용도, 중심선).
     */
    fun toPath(element: StrokeElement, dpi: Float): Path {
        val path = Path()

        if (element.points.isEmpty()) {
            return path
        }

        // 첫 포인트로 이동
        // NOTE: StrokePoint.x/y(Int) → emuToPixel(Long) 호환을 위한 .toLong() 임시 변환 (164 영역에서 StrokePoint Long 격상 시 자연 해소).
        val firstPoint = element.points.first()
        val firstX = CoordinateSystem.emuToPixel(firstPoint.x.toLong(), dpi)
        val firstY = CoordinateSystem.emuToPixel(firstPoint.y.toLong(), dpi)
        path.moveTo(firstX, firstY)

        // 나머지 포인트들을 직선으로 연결
        for (i in 1 until element.points.size) {
            val point = element.points[i]
            val x = CoordinateSystem.emuToPixel(point.x.toLong(), dpi)
            val y = CoordinateSystem.emuToPixel(point.y.toLong(), dpi)
            path.lineTo(x, y)
        }

        return path
    }

    /**
     * 여러 [StrokeElement] 들을 [Path] 들로 변환 (배치 변환).
     *
     * @param elements 변환할 [StrokeElement] 리스트.
     * @param dpi 화면 DPI.
     * @return [Path] 리스트 (입력 순서 보존).
     */
    fun toPaths(elements: List<StrokeElement>, dpi: Float): List<Path> {
        return elements.map { toPath(it, dpi) }
    }
}
