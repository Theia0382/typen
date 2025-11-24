package com.starpiece.docunote.domain.handwriting.model

import kotlinx.serialization.Serializable

/**
 * 스트로크 포인트 (필압 정보 포함)
 *
 * 각 터치 이벤트에서 하나의 StrokePoint가 생성됩니다.
 * EMU 좌표계로 저장되며, 필압 정보를 포함합니다.
 *
 * MVP Phase 2:
 * - 기본 구조 (x, y, pressure, timestamp)
 * - 필압 기반 실제 굵기 계산
 *
 * Phase 3+:
 * - 속도 정보 추가 (velocity)
 * - 터치 반경 정보 (touchRadius)
 * - 기울기 정보 (tilt)
 *
 * @property x EMU 좌표 X
 * @property y EMU 좌표 Y
 * @property pressure 필압 값 (0.0 ~ 1.0)
 * @property timestamp 생성 시각 (milliseconds)
 */
@Serializable
data class StrokePoint(
    val x: Int,          // EMU 좌표
    val y: Int,          // EMU 좌표
    val pressure: Float, // 0.0 ~ 1.0
    val timestamp: Long = System.currentTimeMillis()
) {
    /**
     * 필압을 고려한 실제 선 굵기 계산
     *
     * PenType에 따라 필압을 다르게 적용합니다:
     * - PEN: 일정한 굵기 (필압 무시)
     * - PRESSURE_PEN: 필압에 비례한 굵기 (0.5배 ~ 1.5배)
     * - HIGHLIGHTER: 일정한 굵기 (필압 무시)
     *
     * @param baseWidth 기본 선 굵기 (Points 단위)
     * @param penType 펜 타입
     * @return 실제 선 굵기 (Points 단위)
     */
    fun getEffectiveWidth(baseWidth: Float, penType: PenType): Float {
        return when (penType) {
            PenType.PEN -> baseWidth  // 일정한 굵기
            PenType.PRESSURE_PEN -> {
                // 필압에 비례한 굵기 (50% ~ 150%)
                val minFactor = 0.5f
                val maxFactor = 1.5f
                val factor = minFactor + (maxFactor - minFactor) * pressure
                baseWidth * factor
            }
            PenType.HIGHLIGHTER -> baseWidth  // 형광펜은 일정한 굵기
            PenType.ERASER -> baseWidth  // 지우개는 일정한 굵기
        }
    }

    /**
     * StrokePoint 유효성 검증
     *
     * @return 유효하면 true
     */
    fun validate(): Boolean {
        return pressure in 0.0f..1.0f
    }
}
