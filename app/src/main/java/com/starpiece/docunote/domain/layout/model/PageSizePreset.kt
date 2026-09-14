package com.starpiece.docunote.domain.layout.model

/**
 * 용지 크기 프리셋
 *
 * ISO 216 (A 시리즈, B 시리즈) 및 북미 표준 (ANSI A — Letter, Legal) 규격을 정의합니다.
 * EMU (English Metric Unit, ISO/IEC 29500) 단위로 저장하며, UI 표시용 mm 값을 함께 제공합니다.
 *
 * # EMU 변환 공식
 *
 * EMU 변환의 단일 진실 공급원 (SSoT) 은 [com.starpiece.docunote.domain.layout.CoordinateSystem]:
 * - `1 inch = CoordinateSystem.EMU_PER_INCH = 914,400 EMU`
 * - `1 cm   = CoordinateSystem.EMU_PER_CM   = 360,000 EMU`
 * - `1 mm   = CoordinateSystem.EMU_PER_CM / 10 = 36,000 EMU`
 *
 * 본 enum 의 EMU 값은 위 SSoT 로부터 수동 산출된 정확값입니다 (compile-time const 제약상 직접 참조 불가).
 *
 * # 표준 출처별 EMU 산출
 *
 * ## ISO 216 A 시리즈 (mm 기반)
 * - **A4**: 210 × 297 mm = 7,560,000 × 10,692,000 EMU
 * - **A5**: 148 × 210 mm = 5,328,000 × 7,560,000 EMU
 *
 * ## ISO 216 B 시리즈 (mm 기반)
 * - **B5**: 176 × 250 mm = 6,336,000 × 9,000,000 EMU
 *
 * ## ANSI A (북미 표준, inch 기반)
 * - **LETTER**: 8.5 × 11 inch = 7,772,400 × 10,058,400 EMU
 * - **LEGAL**: 8.5 × 14 inch = 7,772,400 × 12,801,600 EMU
 *
 * # 비영속 정책 (v2 는 preset 을 저장하지 않는다)
 *
 * `.dnote` 직렬화 형식(v2)은 **페이지 크기에 관해서는**
 * [com.starpiece.docunote.domain.document.model.PageSettings] 의 `pageSize.widthEmu` /
 * `pageSize.heightEmu` (Long EMU) 만 저장하며, 본 enum 을 가리키는 `preset` 필드는
 * `PageSettings` 시그니처에 존재하지 않습니다 (`margins` 는 별개 필드로 정상 영속됩니다 —
 * 이 절의 비영속 주장은 preset 한정입니다). preset 선택은 문서에 영속되지 않고,
 * Presentation 이 로드 시점마다 [fromDimensions] 로 현재 크기와 일치하는 라벨을
 * 다시 판정합니다 (재로드하면 파생 판정으로 되돌아감).
 *
 * 저장된 `pageSize` 가 어떤 프리셋의 EMU 와도 일치하지 않으면 [fromDimensions] 는
 * [CUSTOM] 으로 fallback 합니다.
 *
 * **시각적 영향**:
 * - 신규 .dnote: 정확한 ISO/ANSI 값으로 저장 → 정상
 * - 기존 .dnote (LETTER/LEGAL/B5 사용): `pageSize.widthEmu/heightEmu` 가 항상 그대로 보존되므로
 *   페이지 크기 자체는 동일 (단, [fromDimensions] 가 [CUSTOM] 을 반환하면 표시 라벨만 바뀜)
 * - 사용자가 명시적으로 LETTER/LEGAL/B5 preset 재선택 시 정확한 ISO/ANSI 값이 적용됨
 *
 * # 향후 작업
 *
 * 주의: EMU 값은 .docx 표준의 Twip 단위(1/20 point)와 다릅니다.
 * .docx 직렬화 시 Twip 변환이 필요합니다 (1 Twip = 635 EMU).
 *
 * @property displayName 사용자에게 표시할 이름 (한국어/영어 혼용)
 * @property widthEMU 카탈로그 치수 — 짧은 변 (EMU). 실효 페이지 치수는
 *   [com.starpiece.docunote.domain.document.model.PageSize] 가 보유한다.
 * @property heightEMU 카탈로그 치수 — 긴 변 (EMU). 실효 페이지 치수는
 *   [com.starpiece.docunote.domain.document.model.PageSize] 가 보유한다.
 * @property widthMM 너비 (mm, UI 표시용)
 * @property heightMM 높이 (mm, UI 표시용)
 *
 * @see com.starpiece.docunote.domain.document.model.PageSettings
 * @see com.starpiece.docunote.domain.layout.CoordinateSystem
 */
enum class PageSizePreset(
    val displayName: String,
    val widthEMU: Int,
    val heightEMU: Int,
    val widthMM: Float,
    val heightMM: Float
) {
    /**
     * A4 (210 × 297 mm) — ISO 216 국제 표준, 기본값
     *
     * - 산출: 210 mm × 36,000 EMU/mm = 7,560,000 EMU / 297 mm × 36,000 EMU/mm = 10,692,000 EMU
     */
    A4("A4 (210 x 297 mm)", 7_560_000, 10_692_000, 210f, 297f),

    /**
     * A5 (148 × 210 mm) — ISO 216, A4 의 절반 (halving rule: A5.heightEMU == A4.widthEMU)
     *
     * - 산출: 148 mm × 36,000 EMU/mm = 5,328,000 EMU / 210 mm × 36,000 EMU/mm = 7,560,000 EMU
     */
    A5("A5 (148 x 210 mm)", 5_328_000, 7_560_000, 148f, 210f),

    /**
     * B5 (176 × 250 mm) — ISO 216 B 시리즈
     *
     * - 산출: 176 mm × 36,000 EMU/mm = 6,336,000 EMU / 250 mm × 36,000 EMU/mm = 9,000,000 EMU
     * - 호환성: 이 EMU 와 다른 값을 가진 .dnote 는 [fromDimensions] 호출 시 [CUSTOM] 으로 fallback
     */
    B5("B5 (176 x 250 mm)", 6_336_000, 9_000_000, 176f, 250f),

    /**
     * US Letter (8.5 × 11 inch = 215.9 × 279.4 mm) — ANSI A 북미 표준
     *
     * - 산출: 8.5 inch × 914,400 EMU/inch = 7,772,400 EMU / 11 inch × 914,400 EMU/inch = 10,058,400 EMU
     * - 호환성: 이 EMU 와 다른 값을 가진 .dnote 는 [fromDimensions] 호출 시 [CUSTOM] 으로 fallback
     */
    LETTER("Letter (216 x 279 mm)", 7_772_400, 10_058_400, 215.9f, 279.4f),

    /**
     * US Legal (8.5 × 14 inch = 215.9 × 355.6 mm) — 북미 법률 문서 표준
     *
     * - 산출: 8.5 inch × 914,400 EMU/inch = 7,772,400 EMU / 14 inch × 914,400 EMU/inch = 12,801,600 EMU
     * - 호환성: 이 EMU 와 다른 값을 가진 .dnote 는 [fromDimensions] 호출 시 [CUSTOM] 으로 fallback
     */
    LEGAL("Legal (216 x 356 mm)", 7_772_400, 12_801_600, 215.9f, 355.6f),

    /** 사용자 정의 - widthEMU/heightEMU는 사용하지 않음 (0으로 설정) */
    CUSTOM("사용자 정의", 0, 0, 0f, 0f);

    companion object {
        /**
         * EMU 너비/높이로 프리셋을 역추정합니다.
         *
         * 기존 문서 로드 시 PageSettings의 width/height에서 프리셋을 감지합니다.
         * 카탈로그 순서와 전치 순서 양쪽을 매칭한다 — 실효 치수가 wide 인 페이지도
         * 같은 프리셋 라벨을 얻는다.
         *
         * # 호환성 노트
         * 어떤 preset 의 EMU 와도 일치하지 않는 .dnote 는 [CUSTOM] 으로 fallback 됩니다.
         *
         * 시각 결과 동일성: 저장된 페이지 크기 값 자체는 그대로 복원되므로 페이지 크기는
         * 동일하고, 본 함수가 [CUSTOM] 을 반환하면 표시 라벨만 "사용자 정의" 가 됩니다.
         *
         * @param width 페이지 너비 (EMU)
         * @param height 페이지 높이 (EMU)
         * @return 매칭된 PageSizePreset, 없으면 [CUSTOM]
         */
        fun fromDimensions(width: Int, height: Int): PageSizePreset {
            return entries.firstOrNull { preset ->
                preset != CUSTOM && (
                    (preset.widthEMU == width && preset.heightEMU == height) ||
                    (preset.heightEMU == width && preset.widthEMU == height)  // 전치 순서
                )
            } ?: CUSTOM
        }

        /**
         * [fromDimensions] 의 `Long` 오버로드 — `Int` 로 좁히지 않고 EMU 를 직접 비교한다.
         *
         * [Int.MAX_VALUE] 를 넘는 손편집 치수를 `Int` 로 좁히면 하위 32비트가 카탈로그
         * EMU 와 우연히 일치해 [CUSTOM] 이 아닌 다른 프리셋으로 오라벨될 수 있다 — 호출부가
         * `Long` 치수를 그대로 넘길 수 있도록 별도 오버로드로 그 좁힘 자체를 없앤다.
         *
         * @param width 페이지 너비 (EMU)
         * @param height 페이지 높이 (EMU)
         * @return 매칭된 PageSizePreset, 없으면 [CUSTOM]
         */
        fun fromDimensions(width: Long, height: Long): PageSizePreset {
            return entries.firstOrNull { preset ->
                preset != CUSTOM && (
                    (preset.widthEMU.toLong() == width && preset.heightEMU.toLong() == height) ||
                    (preset.heightEMU.toLong() == width && preset.widthEMU.toLong() == height)
                )
            } ?: CUSTOM
        }
    }
}
