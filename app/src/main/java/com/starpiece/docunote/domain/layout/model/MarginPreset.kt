package com.starpiece.docunote.domain.layout.model

/**
 * 여백 프리셋
 *
 * 일반적인 여백 설정을 사전 정의합니다.
 * MS Word의 여백 프리셋과 유사한 값을 사용합니다.
 *
 * EMU 기준:
 * - 1 inch = 914,400 EMU
 * - 0.5 inch = 457,200 EMU
 * - 1.5 inch = 1,371,600 EMU
 *
 * 주의: NORMAL 여백은 기존 PageSettings 기본값(사방 1,440,000 EMU = 40mm)과
 * 일치하도록 설정합니다. 이는 기존 문서와의 호환성을 보장합니다.
 *
 * # 4면 필드 순서 SSoT
 *
 * 4면 필드 순서는 `left, top, right, bottom` 으로 통일됩니다. 이는 Android Framework
 * (`Rect` / `RectF`) 와 본 모듈의 [RectEMU] / [RectPx] / [com.starpiece.docunote
 * .domain.document.model.PageMargins] 의 필드 순서와 일관됩니다.
 * 모든 호출 site 는 named argument 사용을 강제합니다.
 *
 * # 비영속 정책 (v2 는 preset 을 저장하지 않는다)
 *
 * `PageSettings` 시그니처에는 본 enum 을 가리키는 `preset` 필드가 없다 — 여백 프리셋 선택은
 * 문서에 영속되지 않고, Presentation 이 `margins` 값으로부터 [fromMargins] 로 매 번 다시
 * 판정한다.
 *
 * @property displayName 사용자에게 표시할 이름 (한국어)
 * @property leftEMU 좌측 여백 (EMU)
 * @property topEMU 상단 여백 (EMU)
 * @property rightEMU 우측 여백 (EMU)
 * @property bottomEMU 하단 여백 (EMU)
 * @property descriptionMM mm 단위 설명 (UI 표시용)
 */
enum class MarginPreset(
    val displayName: String,
    val leftEMU: Int,
    val topEMU: Int,
    val rightEMU: Int,
    val bottomEMU: Int,
    val descriptionMM: String
) {
    /** 보통: 사방 40mm (1,440,000 EMU) - 기본값, 기존 PageSettings 기본값과 동일 */
    NORMAL(
        "보통",
        1_440_000, 1_440_000, 1_440_000, 1_440_000,
        "상하좌우 40mm"
    ),

    /** 좁게: 사방 12.7mm (0.5 inch = 457,200 EMU) */
    NARROW(
        "좁게",
        457_200, 457_200, 457_200, 457_200,
        "상하좌우 12.7mm"
    ),

    /**
     * 넓게: 상하 40mm (1,440,000 EMU), 좌우 38.1mm (1.5 inch = 1,371,600 EMU)
     *
     * 위치 인자 순서는 (leftEMU, topEMU, rightEMU, bottomEMU).
     * 비대칭 entry 이므로 위치 정합 단위 테스트로 강제 검증됩니다.
     */
    WIDE(
        "넓게",
        1_371_600, 1_440_000, 1_371_600, 1_440_000,
        "상하 40mm, 좌우 38.1mm"
    ),

    /** 사용자 정의 - EMU 값은 사용하지 않음 (0으로 설정) */
    CUSTOM(
        "사용자 정의",
        0, 0, 0, 0,
        ""
    );

    companion object {
        /**
         * EMU 여백 값으로 프리셋을 역추정합니다.
         *
         * 4면 인자 순서는 `left, top, right, bottom` 으로 통일됩니다.
         *
         * @param left 좌측 여백 (EMU)
         * @param top 상단 여백 (EMU)
         * @param right 우측 여백 (EMU)
         * @param bottom 하단 여백 (EMU)
         * @return 매칭된 MarginPreset, 없으면 CUSTOM
         */
        fun fromMargins(left: Int, top: Int, right: Int, bottom: Int): MarginPreset {
            return entries.firstOrNull { preset ->
                preset != CUSTOM &&
                    preset.leftEMU == left &&
                    preset.topEMU == top &&
                    preset.rightEMU == right &&
                    preset.bottomEMU == bottom
            } ?: CUSTOM
        }

        /**
         * [fromMargins] 의 `Long` 오버로드 — `Int` 로 좁히지 않고 EMU 를 직접 비교한다.
         * 좁힘 위험은 [com.starpiece.docunote.domain.layout.model.PageSizePreset
         * .fromDimensions] 의 `Long` 오버로드와 동형이다.
         */
        fun fromMargins(left: Long, top: Long, right: Long, bottom: Long): MarginPreset {
            return entries.firstOrNull { preset ->
                preset != CUSTOM &&
                    preset.leftEMU.toLong() == left &&
                    preset.topEMU.toLong() == top &&
                    preset.rightEMU.toLong() == right &&
                    preset.bottomEMU.toLong() == bottom
            } ?: CUSTOM
        }
    }
}
