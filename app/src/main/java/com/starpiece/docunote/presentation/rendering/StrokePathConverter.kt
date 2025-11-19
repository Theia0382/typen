package com.starpiece.docunote.presentation.rendering

import android.graphics.Path
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.layout.CoordinateSystem

/**
 * Domain Stroke (좌표 리스트)를 Android Path로 변환하는 컨버터
 *
 * Domain 레이어 (Stroke)는 좌표 데이터만 가지고 있고,
 * Presentation 레이어에서 렌더링을 위해 Path로 변환합니다.
 * 이를 통해 domain 레이어의 Android Framework 의존성을 제거합니다.
 *
 * MVP Phase 2: 단순 직선 연결
 * Phase 3+: Bézier Curve 보간
 */
object StrokePathConverter {
    /**
     * Stroke를 Android Path로 변환
     *
     * EMU 좌표계로 저장된 스트로크를 픽셀 단위 Path로 변환합니다.
     * DPI를 고려하여 좌표를 변환합니다.
     *
     * @param stroke 변환할 Stroke (Domain 객체)
     * @param dpi 화면 DPI
     * @return Android Path 객체 (렌더링 용도)
     */
    fun toPath(stroke: Stroke, dpi: Float): Path {
        val path = Path()

        if (stroke.points.isEmpty()) {
            return path
        }

        // 첫 포인트로 이동
        val firstPoint = stroke.points.first()
        val firstX = CoordinateSystem.emuToPixel(firstPoint.x, dpi)
        val firstY = CoordinateSystem.emuToPixel(firstPoint.y, dpi)
        path.moveTo(firstX, firstY)

        // 나머지 포인트들을 직선으로 연결
        for (i in 1 until stroke.points.size) {
            val point = stroke.points[i]
            val x = CoordinateSystem.emuToPixel(point.x, dpi)
            val y = CoordinateSystem.emuToPixel(point.y, dpi)
            path.lineTo(x, y)
        }

        return path
    }

    /**
     * 여러 Stroke들을 Path들로 변환 (배치 변환)
     *
     * @param strokes 변환할 Stroke 리스트
     * @param dpi 화면 DPI
     * @return Path 리스트
     */
    fun toPaths(strokes: List<Stroke>, dpi: Float): List<Path> {
        return strokes.map { toPath(it, dpi) }
    }
}
