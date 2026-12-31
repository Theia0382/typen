package com.starpiece.typen.domain.handwriting.model

import com.starpiece.typen.document.model.domain.geometry.CoordinateSystem

/**
 * 지우개 크기 산식 — 크기 값(pt, 지우개를 고른 [PenConfig.baseWidth])에서 반경 · 지름 · 필압 반경을 낸다.
 *
 * 지우개의 크기를 쓰는 곳은 모두 이 객체를 부른다 — 지우기 히트 반경과 시각 커서 반경(입력 경로가 한 번 계산해 둘에
 * 같은 값을 넘긴다), DRAW 탭의 크기 라벨(원의 지름). 산식을 소비처마다 다시 쓰면 커서 원과 실제로 지워지는 범위,
 * 라벨 숫자가 서로 어긋날 수 있으므로 여기 한 곳에만 둔다.
 *
 * - 반경(pt) = 크기 값 × [RADIUS_PER_SIZE]. 기본 크기 15 → 반경 30pt, 지름 60pt.
 * - 필압을 반영하면 반경에 필압 계수를 곱한다 — 필압 0 이면 [MIN_PRESSURE_FACTOR], 필압 1 이면 1.0, 그 사이는 선형.
 *   필압은 0..1 로 잘라 쓴다(입력 장치가 범위 밖 값을 보내도 반경이 설정 크기를 넘거나 음수가 되지 않는다).
 *
 * 필압 계수의 하한 0.2 는 압력 펜 굵기 프로필과 같은 수지만 지우개 고유 상수다 — 펜 프로필을 바꿔도 지우개는 따라
 * 바뀌지 않는다.
 */
object EraserSize {

    /** 반경(pt) = 크기 값 × 이 값. */
    const val RADIUS_PER_SIZE: Float = 2f

    /** 필압 0 일 때의 반경 계수. 필압 1 이면 1.0 이고 그 사이는 선형이다. */
    const val MIN_PRESSURE_FACTOR: Float = 0.2f

    /**
     * 필압을 반영하지 않은 지우개 반경.
     *
     * @param size 지우개 크기 값 (pt, 0 이상).
     * @return 반경 (pt).
     */
    fun radiusPt(size: Float): Float = size * RADIUS_PER_SIZE

    /**
     * 필압을 반영하지 않은 지우개 원의 지름 — DRAW 탭 크기 라벨이 보이는 숫자.
     *
     * @param size 지우개 크기 값 (pt, 0 이상).
     * @return 지름 (pt).
     */
    fun diameterPt(size: Float): Float = radiusPt(size) * 2f

    /**
     * 지우기 히트와 시각 커서가 함께 쓰는 반경(EMU).
     *
     * @param size 지우개 크기 값 (pt, 0 이상).
     * @param pressure 이 프레임의 필압. `null` 이면 필압을 반영하지 않는다. 0..1 밖이면 잘라 쓴다.
     * @return 반경 (EMU).
     */
    fun radiusEmu(size: Float, pressure: Float?): Long {
        val factor = if (pressure == null) {
            1f
        } else {
            MIN_PRESSURE_FACTOR + (1f - MIN_PRESSURE_FACTOR) * pressure.coerceIn(0f, 1f)
        }
        return CoordinateSystem.pointToEMU(radiusPt(size) * factor)
    }
}
