package com.starpiece.docunote.presentation.handwriting.compose

import android.util.Log
import androidx.ink.brush.Brush
import androidx.ink.brush.InputToolType
import androidx.ink.strokes.Stroke as InkStroke
import androidx.ink.strokes.MutableStrokeInputBatch
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.layout.CoordinateSystem

/**
 * Legacy Stroke ↔ Ink Stroke 변환기
 *
 * Phase 3: Android Ink API 통합
 *
 * Domain 모델인 Stroke를 Android Ink API의 InkStroke로 변환하고 역변환을 처리합니다.
 * EMU 좌표계와 Pixel 좌표계 간의 변환을 수행하며, .docx 호환성을 유지합니다.
 *
 * **변환 흐름**:
 * 1. Legacy Stroke (EMU, Domain) → Ink Stroke (Pixel, Presentation)
 * 2. Ink Stroke (Pixel, Presentation) → Legacy Stroke (EMU, Domain)
 *
 * **좌표 변환**:
 * - toInkStroke: EMU → Pixel (CoordinateSystem.emuToPixel)
 * - fromInkStroke: Pixel → EMU (CoordinateSystem.pixelToEmu)
 *
 * **필압 보존**:
 * - StrokePoint.pressure → StrokeInput.pressure (0.0 ~ 1.0)
 *
 * @see androidx.ink.strokes.Stroke
 * @see androidx.ink.strokes.MutableStrokeInputBatch
 * @see com.starpiece.docunote.domain.handwriting.model.Stroke
 */
object InkStrokeConverter {

    /**
     * Legacy Stroke → Ink Stroke 변환 (파라미터 2개: Brush 내부 생성)
     *
     * @param stroke Legacy Stroke (domain model, EMU 좌표계)
     * @param dpi 화면 DPI (EMU → Pixel 변환용)
     * @return Ink Stroke (Android Ink API, Pixel 좌표계)
     */
    fun toInkStroke(
        stroke: Stroke,
        dpi: Float
    ): InkStroke {
        require(stroke.points.isNotEmpty()) {
            "Cannot convert empty stroke to InkStroke"
        }

        // Brush 생성 (BrushFactory 사용)
        val strokeWidthPixel = CoordinateSystem.pointToPixel(stroke.baseWidth, dpi)
        val brush = BrushFactory.createBrush(stroke.penType, stroke.color, strokeWidthPixel)
        // 디버그 로그: Document 렌더링 Brush
        Log.d("BrushDebug", "[DOC] stroke.baseWidth=${stroke.baseWidth}, dpi=$dpi, widthPixel=$strokeWidthPixel, brush.size=${brush.size}")

        // MutableStrokeInputBatch 생성
        val inputBatch = MutableStrokeInputBatch()

        // StrokePoint → StrokeInput 변환 (EMU → Pixel)
        stroke.points.forEachIndexed { index, point ->
            inputBatch.addOrThrow(
                type = InputToolType.STYLUS,
                x = CoordinateSystem.emuToPixel(point.x, dpi),
                y = CoordinateSystem.emuToPixel(point.y, dpi),
                elapsedTimeMillis = index * 16L,  // 60fps 가정 (16ms 간격)
                pressure = point.pressure
            )
        }

        // Ink Stroke 생성
        return InkStroke(brush, inputBatch)
    }

    /**
     * Legacy Stroke → Ink Stroke 변환 (파라미터 3개: Brush 외부 전달)
     *
     * @param stroke Legacy Stroke (domain model, EMU 좌표계)
     * @param brush Ink Brush (스타일 정보)
     * @param dpi 화면 DPI (EMU → Pixel 변환용)
     * @return Ink Stroke (Android Ink API, Pixel 좌표계)
     */
    fun toInkStroke(
        stroke: Stroke,
        brush: Brush,
        dpi: Float
    ): InkStroke {
        require(stroke.points.isNotEmpty()) {
            "Cannot convert empty stroke to InkStroke"
        }

        // MutableStrokeInputBatch 생성
        val inputBatch = MutableStrokeInputBatch()

        // StrokePoint → StrokeInput 변환 (EMU → Pixel)
        stroke.points.forEachIndexed { index, point ->
            inputBatch.addOrThrow(
                type = InputToolType.STYLUS,
                x = CoordinateSystem.emuToPixel(point.x, dpi),
                y = CoordinateSystem.emuToPixel(point.y, dpi),
                elapsedTimeMillis = index * 16L,  // 60fps 가정 (16ms 간격)
                pressure = point.pressure
            )
        }

        // Ink Stroke 생성
        return InkStroke(brush, inputBatch)
    }

    /**
     * Ink Stroke → Legacy Stroke 변환 (역변환)
     *
     * Android Ink API의 InkStroke를 Domain 모델인 Stroke로 변환합니다.
     * Pixel 좌표계를 EMU 좌표계로 변환하여 .docx 호환성을 유지합니다.
     *
     * **변환 과정**:
     * 1. InkStroke의 inputs에서 각 StrokeInput 추출
     * 2. 좌표를 Pixel → EMU로 변환
     * 3. 필압 정보를 그대로 전달
     * 4. StrokePoint 리스트 생성
     * 5. 메타데이터(id, penType, color, baseWidth)와 함께 Legacy Stroke 생성
     *
     * @param inkStroke Ink Stroke (Android Ink API, Pixel 좌표계)
     * @param dpi 화면 DPI (Pixel → EMU 변환용)
     * @param id Stroke ID (고유 식별자)
     * @param penType 펜 타입
     * @param color 색상 (ARGB 형식)
     * @param baseWidth 기본 굵기 (Points 단위)
     * @return Legacy Stroke (domain model, EMU 좌표계)
     * @throws IllegalArgumentException 입력이 비어있거나 유효하지 않은 경우
     */
    fun fromInkStroke(
        inkStroke: InkStroke,
        dpi: Float,
        id: String,
        penType: PenType,
        color: Int,
        baseWidth: Float
    ): Stroke {
        val inputs = inkStroke.inputs
        require(!inputs.isEmpty()) {
            "Cannot convert empty InkStroke to Stroke"
        }

        // StrokeInput → StrokePoint 변환 (Pixel → EMU)
        val points = mutableListOf<StrokePoint>()
        for (i in 0 until inputs.size) {
            val input = inputs.get(i)
            points.add(
                StrokePoint(
                    x = CoordinateSystem.pixelToEMU(input.x, dpi),
                    y = CoordinateSystem.pixelToEMU(input.y, dpi),
                    pressure = input.pressure
                )
            )
        }

        // Legacy Stroke 생성
        return Stroke(
            id = id,
            penType = penType,
            color = color,
            baseWidth = baseWidth,
            _points = points
        )
    }
}
