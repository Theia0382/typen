package com.starpiece.docunote.presentation.handwriting.compose

import android.util.Log
import androidx.ink.brush.Brush
import androidx.ink.brush.StockBrushes
import com.starpiece.docunote.domain.handwriting.model.PenType

/**
 * Brush 생성 팩토리 (펜 타입별)
 *
 * Phase 3: Android Ink API 통합
 *
 * PenType에 따라 적절한 Android Ink Brush를 생성합니다.
 * 각 펜 타입의 시각적 특성을 Brush 속성으로 매핑합니다.
 *
 * **지원되는 펜 타입**:
 * - PEN: 일반 펜 (균일한 굵기, 불투명) → MarkerLatest
 * - PRESSURE_PEN: 필압 펜 (필압에 따른 굵기 변화, 불투명) → PressurePenLatest
 * - HIGHLIGHTER: 형광펜 (3배 굵기, 반투명) → HighlighterLatest
 * - ERASER: 지우개 (획 삭제, 불투명) → MarkerLatest
 *
 * **Brush 속성 매핑**:
 * - family: BrushFamily (StockBrushes에서 제공)
 * - colorIntArgb: ARGB 형식 색상
 * - size: 선 굵기 (Pixels)
 * - epsilon: 스무딩 강도 (낮을수록 부드러움, 기본 0.1f)
 *
 * @see androidx.ink.brush.Brush
 * @see androidx.ink.brush.StockBrushes
 * @see com.starpiece.docunote.domain.handwriting.model.PenType
 */
object BrushFactory {

    /**
     * PenType → Brush 변환
     *
     * 펜 타입에 따라 적절한 Ink Brush를 생성합니다.
     * 색상과 굵기를 고려하여 Brush 속성을 설정합니다.
     *
     * @param penType 펜 타입
     * @param color 색상 (ARGB 형식)
     * @param width 선 굵기 (Points 단위, 이미 Pixels로 변환된 값 전달)
     * @return Android Ink Brush
     * @throws IllegalArgumentException width가 유효하지 않은 경우
     */
    fun createBrush(penType: PenType, color: Int, width: Float): Brush {
        require(width > 0f) {
            "Brush width must be positive: $width"
        }

        return when (penType) {
            PenType.PEN -> createPenBrush(color, width)
            PenType.PRESSURE_PEN -> createPressurePenBrush(color, width)
            PenType.HIGHLIGHTER -> createHighlighterBrush(color, width)
            PenType.ERASER -> createEraserBrush(width)
        }
    }

    /**
     * 일반 펜 Brush 생성
     *
     * 특성:
     * - 균일한 선 굵기 (필압 무시)
     * - 불투명 (alpha 255)
     * - MarkerLatest family 사용
     * - 낮은 스무딩 (epsilon 0.1f)
     *
     * @param color 색상 (ARGB)
     * @param width 선 굵기 (Pixels)
     * @return 일반 펜 Brush
     */
    private fun createPenBrush(color: Int, width: Float): Brush {
        return Brush.createWithColorIntArgb(
            family = StockBrushes.markerLatest,
            colorIntArgb = color,
            size = width,
            epsilon = 0.1f  // 스무딩 강도 (낮을수록 부드러움)
        )
    }

    /**
     * 필압 펜 Brush 생성
     *
     * 특성:
     * - 필압에 따른 굵기 변화
     * - 불투명 (alpha 255)
     * - PressurePenLatest family 사용 (내장 필압 범위 포함)
     * - 낮은 스무딩 (epsilon 0.1f)
     *
     * @param color 색상 (ARGB)
     * @param width 기본 선 굵기 (Pixels)
     * @return 필압 펜 Brush
     */
    private fun createPressurePenBrush(color: Int, width: Float): Brush {
        // Stage 17: Pressure 디버그 로그
        Log.d("PressureDebug", "Creating PRESSURE_PEN brush: baseWidth=$width, color=$color")

        return Brush.createWithColorIntArgb(
            family = StockBrushes.pressurePenLatest,  // 필압 범위는 family에 내장
            colorIntArgb = color,
            size = width,
            epsilon = 0.1f
        )
    }

    /**
     * 형광펜 Brush 생성
     *
     * 특성:
     * - 3배 굵기 (기본 굵기 * 3.0)
     * - 반투명 (alpha 128, 50%)
     * - HighlighterLatest family 사용
     * - 낮은 스무딩 (epsilon 0.1f)
     *
     * 색상 처리:
     * - 입력 색상의 RGB는 유지
     * - Alpha 채널을 50% (0x80)로 고정
     *
     * @param color 색상 (ARGB)
     * @param width 기본 선 굵기 (Pixels)
     * @return 형광펜 Brush
     */
    private fun createHighlighterBrush(color: Int, width: Float): Brush {
        // 50% 투명도 적용 (Alpha 채널을 0x80으로 설정)
        val alphaColor = (color and 0x00FFFFFF) or 0x80000000.toInt()

        return Brush.createWithColorIntArgb(
            family = StockBrushes.highlighterLatest,
            colorIntArgb = alphaColor,
            size = width * 3.0f,  // 3배 굵기
            epsilon = 0.1f
        )
    }

    /**
     * 지우개 Brush 생성
     *
     * 특성:
     * - 균일한 선 굵기 (필압 무시)
     * - 불투명 (alpha 255)
     * - MarkerLatest family 사용
     * - 낮은 스무딩 (epsilon 0.1f)
     * - 색상: 흰색 (지우개는 시각적으로 표시되지 않음, 실제 삭제는 HitTest 기반)
     *
     * @param width 지우개 팁 크기 (Pixels)
     * @return 지우개 Brush
     */
    private fun createEraserBrush(width: Float): Brush {
        // 지우개 색상: 흰색 (시각적 표시용, 실제 삭제는 HitTest 기반)
        val eraserColor = 0xFFFFFFFF.toInt()

        return Brush.createWithColorIntArgb(
            family = StockBrushes.markerLatest,
            colorIntArgb = eraserColor,
            size = width,
            epsilon = 0.1f
        )
    }
}
