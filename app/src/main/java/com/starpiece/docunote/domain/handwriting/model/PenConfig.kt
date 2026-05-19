package com.starpiece.docunote.domain.handwriting.model

/**
 * 펜 설정
 *
 * 손글씨 입력 시 사용할 펜의 설정을 정의합니다.
 * Immutable data class로 구현되어 설정 변경 시 새 인스턴스를 생성합니다.
 *
 * MVP Phase 2:
 * - 기본 펜 설정 (타입, 색상, 굵기)
 * - 필압 범위 설정 (최소/최대 굵기)
 * - 투명도 설정
 *
 * Phase 3+:
 * - 질감 효과 설정
 * - 필압 곡선 커스터마이징
 * - 펜 프리셋 저장/불러오기
 *
 * @property penType 펜 타입
 * @property color 색상 (ARGB 형식)
 * @property baseWidth 기본 선 굵기 (Points 단위)
 * @property minWidth PRESSURE_PEN 최소 굵기 (Points 단위)
 * @property maxWidth PRESSURE_PEN 최대 굵기 (Points 단위)
 * @property alpha 투명도 (0 ~ 255)
 */
data class PenConfig(
    val penType: PenType = PenType.PEN,
    val color: Int = 0xFF000000.toInt(),  // ARGB, 기본값: 검정
    val baseWidth: Float = 2.0f,          // Points 단위
    val minWidth: Float = 1.0f,           // PRESSURE_PEN 최소 굵기
    val maxWidth: Float = 4.0f,           // PRESSURE_PEN 최대 굵기
    val alpha: Int = 255                  // 0 ~ 255
) {
    /**
     * 설정 유효성 검증
     *
     * 모든 설정 값이 유효한 범위 내에 있는지 확인합니다.
     *
     * @return 모든 설정이 유효하면 true
     */
    fun validate(): Boolean {
        return baseWidth > 0 &&
                minWidth > 0 &&
                maxWidth >= minWidth &&  // >= 허용 (highlighter처럼 고정 굵기 지원)
                alpha in 0..255
    }

    /**
     * 색상 변경
     *
     * 새 색상으로 설정된 PenConfig 인스턴스를 반환합니다.
     *
     * @param newColor 새 색상 (ARGB 형식)
     * @return 새 PenConfig 인스턴스
     */
    fun withColor(newColor: Int): PenConfig {
        return copy(color = newColor)
    }

    /**
     * 펜 타입 변경
     *
     * 펜 타입을 변경하고, 해당 타입의 기본값으로 설정된 PenConfig 인스턴스를 반환합니다.
     *
     * @param newType 새 펜 타입
     * @return 새 PenConfig 인스턴스 (기본 굵기, 투명도 적용)
     */
    fun withPenType(newType: PenType): PenConfig {
        return copy(
            penType = newType,
            baseWidth = newType.getDefaultWidth(),
            minWidth = newType.getDefaultMinWidth(),
            maxWidth = newType.getDefaultMaxWidth(),
            alpha = newType.getAlpha()
        )
    }

    /**
     * 굵기 변경
     *
     * 기본 선 굵기를 변경한 PenConfig 인스턴스를 반환합니다.
     *
     * @param newWidth 새 굵기 (Points 단위)
     * @return 새 PenConfig 인스턴스
     */
    fun withWidth(newWidth: Float): PenConfig {
        return copy(baseWidth = newWidth)
    }

    /**
     * 투명도 변경
     *
     * @param newAlpha 새 투명도 (0 ~ 255)
     * @return 새 PenConfig 인스턴스
     */
    fun withAlpha(newAlpha: Int): PenConfig {
        require(newAlpha in 0..255) { "Alpha must be in range 0..255" }
        return copy(alpha = newAlpha)
    }

    /**
     * ARGB alpha 를 0.0 ~ 1.0 Float 으로 변환.
     *
     * # DOCUNOTE-158 Iteration 10 Stage 0 신설
     * - **UDQ_ITER10-13 = D** 정합 — 도메인 메서드 캡슐화 (DRY / SSoT).
     * - hardcoded `alpha / 255f` 폐기.
     *
     * @return alpha / [ALPHA_MAX] — 0.0 ~ 1.0 Float
     */
    fun alphaFloat(): Float = alpha.toFloat() / ALPHA_MAX

    companion object {
        /**
         * ARGB ALPHA_MAX (8-bit 표준).
         *
         * # DOCUNOTE-158 Iteration 10 Stage 0 신설
         * - **UDQ_ITER10-13 = D** 정합 — Domain Layer SSoT.
         */
        const val ALPHA_MAX: Float = 255f

        /**
         * 기본 펜 설정
         *
         * PEN 타입의 기본 설정을 반환합니다.
         * baseWidth, minWidth, maxWidth, alpha는 PenType.PEN의 SSoT 값을 참조합니다.
         *
         * @return 기본 PenConfig 인스턴스
         */
        fun default(): PenConfig {
            val type = PenType.PEN
            return PenConfig(
                penType = type,
                color = 0xFF000000.toInt(),
                baseWidth = type.getDefaultWidth(),
                minWidth = type.getDefaultMinWidth(),
                maxWidth = type.getDefaultMaxWidth(),
                alpha = type.getAlpha()
            )
        }

        /**
         * 형광펜 설정 프리셋
         *
         * baseWidth, minWidth, maxWidth, alpha는 PenType.HIGHLIGHTER의 SSoT 값을 참조합니다.
         *
         * @param color 형광펜 색상 (기본값: 노랑)
         * @return 형광펜 PenConfig 인스턴스
         */
        fun highlighter(color: Int = HighlighterColors.YELLOW): PenConfig {
            val type = PenType.HIGHLIGHTER
            return PenConfig(
                penType = type,
                color = color,
                baseWidth = type.getDefaultWidth(),
                minWidth = type.getDefaultMinWidth(),
                maxWidth = type.getDefaultMaxWidth(),
                alpha = type.getAlpha()
            )
        }

        /**
         * 압력 펜 설정 프리셋
         *
         * baseWidth, minWidth, maxWidth, alpha는 PenType.PRESSURE_PEN의 SSoT 값을 참조합니다.
         *
         * @param color 펜 색상 (기본값: 검정)
         * @return 압력 펜 PenConfig 인스턴스
         */
        fun pressurePen(color: Int = 0xFF000000.toInt()): PenConfig {
            val type = PenType.PRESSURE_PEN
            return PenConfig(
                penType = type,
                color = color,
                baseWidth = type.getDefaultWidth(),
                minWidth = type.getDefaultMinWidth(),
                maxWidth = type.getDefaultMaxWidth(),
                alpha = type.getAlpha()
            )
        }

        /**
         * 지우개 설정 프리셋
         *
         * 지우개의 기본 설정을 반환합니다.
         * 색상은 사용되지 않으므로 검정으로 고정되어 있습니다.
         * baseWidth, minWidth, maxWidth, alpha는 PenType.ERASER의 SSoT 값을 참조합니다.
         *
         * @return 지우개 PenConfig 인스턴스
         */
        fun eraser(): PenConfig {
            val type = PenType.ERASER
            return PenConfig(
                penType = type,
                color = 0xFF000000.toInt(),  // 색상 미사용, 검정으로 고정
                baseWidth = type.getDefaultWidth(),
                minWidth = type.getDefaultMinWidth(),
                maxWidth = type.getDefaultMaxWidth(),
                alpha = type.getAlpha()
            )
        }
    }
}
