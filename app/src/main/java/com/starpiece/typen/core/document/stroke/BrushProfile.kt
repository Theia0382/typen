package com.starpiece.typen.core.document.stroke

import com.starpiece.typen.core.document.geometry.CoordinateSystem

/**
 * 펜 타입별 Brush 프로파일
 *
 * 각 PenType에 대한 결정론적 렌더링 파라미터를 정의합니다.
 * 동일한 입력(pressure, baseWidth)에 대해 항상 동일한 출력(effectiveWidth)을
 * 보장하기 위한 SSoT(Single Source of Truth) 역할을 합니다.
 *
 * IEEE 754 기본 산술(+, -, *)만 사용하여 크로스 플랫폼 결정론성을 보장합니다.
 *
 * 직렬화 불필요: PenType에서 결정론적으로 도출 가능 (SSoT).
 * Stroke 직렬화 시 penType만 저장하면 BrushProfile은 항상 복원 가능합니다.
 *
 * @property minWidthFactor 최소 필압(pressure=0.0) 시 적용되는 baseWidth 배율
 * @property maxWidthFactor 최대 필압(pressure=1.0) 시 적용되는 baseWidth 배율
 * @property widthMultiplier baseWidth에 적용되는 추가 배율 (예: 형광펜 3.0x)
 * @property alpha 투명도 (0 ~ 255, 0=완전 투명, 255=완전 불투명)
 * @property usePressure 필압에 따른 가변 굵기 사용 여부
 * @throws IllegalArgumentException Validation 규칙 위반 시
 */
data class BrushProfile(
    val minWidthFactor: Float,
    val maxWidthFactor: Float,
    val widthMultiplier: Float,
    val alpha: Int,
    val usePressure: Boolean
) {
    init {
        require(minWidthFactor > 0f) {
            "minWidthFactor must be positive: $minWidthFactor"
        }
        require(maxWidthFactor >= minWidthFactor) {
            "maxWidthFactor ($maxWidthFactor) must be >= minWidthFactor ($minWidthFactor)"
        }
        require(widthMultiplier > 0f) {
            "widthMultiplier must be positive: $widthMultiplier"
        }
        require(alpha in 0..255) {
            "alpha must be in 0..255: $alpha"
        }
    }

    /**
     * 결정론적 선 굵기 계산 (포인트 단위) — 손글씨 굵기 산식의 유일한 정의.
     *
     * 동일한 입력에 대해 항상 동일한 선 굵기를 낸다 — IEEE 754 기본 산술(+, -, *)만 쓰고 Float 정밀도로 충분하다(플랫폼 ·
     * 기기 독립적 결과).
     *
     * 수식:
     * ```
     * effectiveWidth = baseWidth * widthFactor * widthMultiplier
     *
     * widthFactor =
     *     if (usePressure) minWidthFactor + (maxWidthFactor - minWidthFactor) * pressure
     *     else 1.0
     * ```
     *
     * 사용 예: `PenType.PRESSURE_PEN.profile.calculateWidth(baseWidth = 2.0f, pressure = 0.7f)`
     *
     * @param baseWidth 기본 선 굵기 (Points 단위, >= 0)
     * @param pressure 필압 값 (0.0 ~ 1.0)
     * @return 실제 선 굵기 (Points 단위)
     * @throws IllegalArgumentException baseWidth < 0 또는 pressure 범위 초과 시
     */
    fun calculateWidth(baseWidth: Float, pressure: Float): Float {
        require(baseWidth >= 0f) {
            "baseWidth must be non-negative: $baseWidth"
        }
        require(pressure in 0.0f..1.0f) {
            "pressure must be in 0.0..1.0: $pressure"
        }
        val widthFactor = if (usePressure) {
            minWidthFactor + (maxWidthFactor - minWidthFactor) * pressure
        } else {
            1.0f
        }
        return baseWidth * widthFactor * widthMultiplier
    }

    /**
     * 스트로크 전체의 대표 선 굵기 계산 (평균 필압 기반)
     *
     * Path 기반 폴백 렌더링에서 스트로크 단위 균일 굵기를 설정할 때 사용합니다.
     * 포인트별 가변 굵기가 아닌, 스트로크 전체의 대표값입니다.
     *
     * @param baseWidth 기본 선 굵기 (Points 단위, >= 0)
     * @param averagePressure 스트로크 평균 필압 (0.0 ~ 1.0)
     * @return 대표 선 굵기 (Points 단위)
     * @throws IllegalArgumentException baseWidth < 0 또는 averagePressure 범위 초과 시
     */
    fun calculateStrokeWidth(baseWidth: Float, averagePressure: Float): Float = calculateWidth(baseWidth, averagePressure)

    /**
     * 바운딩 박스 계산용 최대 선 굵기 조회
     *
     * pressure=1.0일 때의 최대 effectiveWidth를 반환합니다.
     *
     * @param baseWidth 기본 선 굵기 (Points 단위, >= 0)
     * @return 최대 선 굵기 (Points 단위)
     * @throws IllegalArgumentException baseWidth < 0 시
     */
    fun calculateMaxWidth(baseWidth: Float): Float {
        require(baseWidth >= 0f) {
            "baseWidth must be non-negative: $baseWidth"
        }
        return baseWidth * maxWidthFactor * widthMultiplier
    }

    /**
     * 점 하나의 잉크 반폭(EMU) — 중심선에서 보이는 잉크 가장자리까지의 거리.
     *
     * 굵기 산식은 [calculateWidth] 하나다. 렌더(외곽선 반폭 = 점마다 `calculateWidth(baseWidth, pressure) / 2`)와 같은 함수를
     * 같은 인자로 불러 단위만 EMU 로 바꾼다 — 지우개 히트가 "원이 보이는 잉크에 닿으면 지운다" 를 판정할 때 그 잉크가 화면에
     * 그려진 굵기와 같다. 필압은 0..1 로 잘라 쓴다 — 저장된 획의 필압이 범위 밖이어도(외부에서 만든 파일 등) 굵기 산식이
     * 예외를 던지지 않는다.
     *
     * @param baseWidth 획의 기본 굵기 (pt, 0 이상).
     * @param pressure 그 점의 필압. 0..1 밖이면 잘라 쓴다.
     * @return 잉크 반폭 (EMU).
     */
    fun halfWidthEmu(baseWidth: Float, pressure: Float): Long =
        CoordinateSystem.pointToEMU(calculateWidth(baseWidth, pressure.coerceIn(0f, 1f)) / 2f)

    /**
     * 획 전체의 잉크 반폭 상한(EMU) — 필압 1.0 기준 굵기의 절반. 점마다의 반폭은 이 값을 넘지 않는다.
     *
     * @param baseWidth 획의 기본 굵기 (pt, 0 이상).
     * @return 잉크 반폭 상한 (EMU).
     */
    fun maxHalfWidthEmu(baseWidth: Float): Long = CoordinateSystem.pointToEMU(calculateMaxWidth(baseWidth) / 2f)
}
