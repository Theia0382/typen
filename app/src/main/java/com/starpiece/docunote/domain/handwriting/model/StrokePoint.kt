package com.starpiece.docunote.domain.handwriting.model

import kotlinx.serialization.Serializable

/**
 * 스트로크 포인트 (필압 정보 포함)
 *
 * 각 터치 이벤트에서 하나의 StrokePoint가 생성됩니다. 필압 정보를 포함합니다.
 *
 * x / y 는 Long EMU 이고, 어느 좌표 공간인지는 이 값을 담는 쪽이 정한다 — 진행 중 획 · `.dnote` wire
 * (dnote-format-spec §6.6.2)는 page-local 절대 EMU, 획 원본
 * ([com.starpiece.docunote.domain.document.body.StrokeBody])은 그 획 element 원점 기준 상대 EMU 다.
 *
 * 향후 확장 예정:
 * - 속도 정보 추가 (velocity)
 * - 터치 반경 정보 (touchRadius)
 * - 기울기 정보 (tilt)
 *
 * @property x EMU 좌표 X (Long, [Long.MIN_VALUE] ~ [Long.MAX_VALUE]) — 공간은 담는 쪽이 정한다
 * @property y EMU 좌표 Y (Long)
 * @property pressure 필압 값 (0.0 ~ 1.0)
 * @property timestamp 생성 시각 (milliseconds, Long)
 */
@Serializable
data class StrokePoint(
    val x: Long,         // EMU 좌표 X
    val y: Long,         // EMU 좌표 Y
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
