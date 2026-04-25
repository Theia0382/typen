package com.starpiece.docunote.domain.handwriting.brush

import com.starpiece.docunote.domain.handwriting.model.BrushProfile
import com.starpiece.docunote.domain.handwriting.model.PenType

/**
 * 결정론적 Brush 알고리즘
 *
 * PenType별 BrushProfile을 기반으로, 동일한 입력에 대해
 * 항상 동일한 선 굵기(effectiveWidth)를 계산합니다.
 *
 * 결정론성 보장:
 * - IEEE 754 기본 산술(+, -, *)만 사용
 * - Float 정밀도로 충분 (Double 불필요)
 * - 플랫폼/기기 독립적 결과
 *
 * 수식 명세:
 * ```
 * effectiveWidth(baseWidth, pressure, profile) =
 *     baseWidth * widthFactor(pressure, profile) * profile.widthMultiplier
 *
 * widthFactor(pressure, profile) =
 *     if (profile.usePressure)
 *         profile.minWidthFactor + (profile.maxWidthFactor - profile.minWidthFactor) * pressure
 *     else
 *         1.0
 * ```
 *
 * 사용 예:
 * ```kotlin
 * val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
 * val width = DeterministicBrush.calculateWidth(profile, baseWidth = 2.0f, pressure = 0.7f)
 * // width = 2.0 * (0.5 + (1.5 - 0.5) * 0.7) * 1.0 = 2.0 * 1.2 = 2.4
 * ```
 *
 * @see BrushProfile
 * @see PenType
 */
object DeterministicBrush {

    /**
     * PenType별 BrushProfile 매핑 (캐시)
     *
     * 매번 새 인스턴스를 생성하지 않도록 미리 생성하여 캐시합니다.
     * PenType enum 값이 변경되지 않으므로 안전합니다.
     */
    private val profiles: Map<PenType, BrushProfile> = mapOf(
        PenType.PEN to BrushProfile(
            minWidthFactor = 1.0f,
            maxWidthFactor = 1.0f,
            widthMultiplier = 1.0f,
            alpha = 255,
            usePressure = false
        ),
        PenType.PRESSURE_PEN to BrushProfile(
            minWidthFactor = 0.5f,
            maxWidthFactor = 1.5f,
            widthMultiplier = 1.0f,
            alpha = 255,
            usePressure = true
        ),
        PenType.HIGHLIGHTER to BrushProfile(
            minWidthFactor = 1.0f,
            maxWidthFactor = 1.0f,
            widthMultiplier = 3.0f,
            alpha = 128,
            usePressure = false
        ),
        PenType.ERASER to BrushProfile(
            minWidthFactor = 1.0f,
            maxWidthFactor = 1.0f,
            widthMultiplier = 1.0f,
            alpha = 255,
            usePressure = false
        )
    )

    /**
     * PenType에 대응하는 BrushProfile 조회
     *
     * @param penType 펜 타입
     * @return BrushProfile (캐시된 인스턴스)
     * @throws IllegalStateException 미등록 PenType인 경우 (발생 불가, 방어적 코딩)
     */
    fun getProfile(penType: PenType): BrushProfile {
        return profiles[penType]
            ?: error("BrushProfile not found for PenType: $penType")
    }

    /**
     * 결정론적 선 굵기 계산 (포인트 단위)
     *
     * 수식:
     * ```
     * effectiveWidth = baseWidth * widthFactor * profile.widthMultiplier
     *
     * widthFactor =
     *     if (usePressure) minWidthFactor + (maxWidthFactor - minWidthFactor) * pressure
     *     else 1.0
     * ```
     *
     * @param profile BrushProfile (getProfile()로 조회)
     * @param baseWidth 기본 선 굵기 (Points 단위, >= 0)
     * @param pressure 필압 값 (0.0 ~ 1.0)
     * @return 실제 선 굵기 (Points 단위)
     * @throws IllegalArgumentException baseWidth < 0 또는 pressure 범위 초과 시
     */
    fun calculateWidth(
        profile: BrushProfile,
        baseWidth: Float,
        pressure: Float
    ): Float {
        require(baseWidth >= 0f) {
            "baseWidth must be non-negative: $baseWidth"
        }
        require(pressure in 0.0f..1.0f) {
            "pressure must be in 0.0..1.0: $pressure"
        }

        val widthFactor = if (profile.usePressure) {
            profile.minWidthFactor +
                (profile.maxWidthFactor - profile.minWidthFactor) * pressure
        } else {
            1.0f
        }

        return baseWidth * widthFactor * profile.widthMultiplier
    }

    /**
     * 스트로크 전체의 대표 선 굵기 계산 (평균 필압 기반)
     *
     * Path 기반 폴백 렌더링에서 스트로크 단위 균일 굵기를 설정할 때 사용합니다.
     * 포인트별 가변 굵기가 아닌, 스트로크 전체의 대표값입니다.
     *
     * @param profile BrushProfile
     * @param baseWidth 기본 선 굵기 (Points 단위, >= 0)
     * @param averagePressure 스트로크 평균 필압 (0.0 ~ 1.0)
     * @return 대표 선 굵기 (Points 단위)
     * @throws IllegalArgumentException baseWidth < 0 또는 averagePressure 범위 초과 시
     */
    fun calculateStrokeWidth(
        profile: BrushProfile,
        baseWidth: Float,
        averagePressure: Float
    ): Float {
        return calculateWidth(profile, baseWidth, averagePressure)
    }

    /**
     * 바운딩 박스 계산용 최대 선 굵기 조회
     *
     * Stroke.getBounds()에서 여백(margin) 계산 시 사용합니다.
     * pressure=1.0일 때의 최대 effectiveWidth를 반환합니다.
     *
     * @param profile BrushProfile
     * @param baseWidth 기본 선 굵기 (Points 단위, >= 0)
     * @return 최대 선 굵기 (Points 단위)
     * @throws IllegalArgumentException baseWidth < 0 시
     */
    fun calculateMaxWidth(
        profile: BrushProfile,
        baseWidth: Float
    ): Float {
        require(baseWidth >= 0f) {
            "baseWidth must be non-negative: $baseWidth"
        }
        return baseWidth * profile.maxWidthFactor * profile.widthMultiplier
    }
}
