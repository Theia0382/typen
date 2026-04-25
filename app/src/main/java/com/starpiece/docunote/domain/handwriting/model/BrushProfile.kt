package com.starpiece.docunote.domain.handwriting.model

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
}
