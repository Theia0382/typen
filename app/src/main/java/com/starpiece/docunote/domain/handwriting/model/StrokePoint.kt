package com.starpiece.docunote.domain.handwriting.model

import kotlinx.serialization.Serializable

/**
 * 스트로크 포인트 (필압 정보 포함)
 *
 * 각 터치 이벤트에서 하나의 StrokePoint가 생성됩니다.
 * Page-local EMU 좌표계로 저장되며, 필압 정보를 포함합니다.
 *
 * dnote-format-spec v2.4 §6.6.2 정합 — x / y 는 Long EMU.
 *
 * Phase 3+ 확장 영역:
 * - 속도 정보 추가 (velocity)
 * - 터치 반경 정보 (touchRadius)
 * - 기울기 정보 (tilt)
 *
 * @property x Page-local EMU 좌표 X (Long, [Long.MIN_VALUE] ~ [Long.MAX_VALUE])
 * @property y Page-local EMU 좌표 Y (Long)
 * @property pressure 필압 값 (0.0 ~ 1.0)
 * @property timestamp 생성 시각 (milliseconds, Long)
 */
@Serializable
data class StrokePoint(
    val x: Long,         // Page-local EMU 좌표 X
    val y: Long,         // Page-local EMU 좌표 Y
    val pressure: Float, // 0.0 ~ 1.0
    val timestamp: Long = System.currentTimeMillis()
) {
    /**
     * StrokePoint 유효성 검증
     *
     * @return 유효하면 true
     */
    fun validate(): Boolean {
        return pressure in 0.0f..1.0f
    }
}
