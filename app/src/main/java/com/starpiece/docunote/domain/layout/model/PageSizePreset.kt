package com.starpiece.docunote.domain.layout.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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
 * # 보정 이력
 *
 * ## DOCUNOTE-99 Stage 1 (D12 옵션 B) — A4 / A5 EMU 보정
 * v0.x 까지는 A4=11,906,000/16,838,000, A5=8,391,000/11,906,000 EMU 였으나,
 * DOCUNOTE-99 (PDF Export) 와 함께 ISO 216 정확값으로 보정되었습니다.
 *
 * ## DOCUNOTE-146 Stage 4 (D4) — B5 / LETTER / LEGAL ISO 216 / ANSI A 보정
 *
 * 보정 전후 비교:
 * | Preset  | 보정 전 EMU                  | 보정 후 EMU                   | 보정 사유 |
 * |---------|------------------------------|-------------------------------|----------|
 * | B5      | 9,842,000 × 13,919,000       | 6,336,000 × 9,000,000         | ISO 216 (176 × 250 mm) — 약 1.55× 큼 |
 * | LETTER  | 10,972,800 × 14,198,400      | 7,772,400 × 10,058,400        | ANSI A (8.5 × 11 inch) — 약 1.41× 큼 |
 * | LEGAL   | 10,972,800 × 18,288,000      | 7,772,400 × 12,801,600        | ANSI A (8.5 × 14 inch) — 약 1.41× 큼 |
 *
 * ### 호환성 정책 (기존 .dnote)
 *
 * `.dnote` 직렬화 형식은 [com.starpiece.docunote.domain.document.model.PageSettings] 의
 * `pageWidth`, `pageHeight` (Int EMU) 와 `preset` (enum SerialName) 을 모두 저장합니다.
 *
 * **시나리오**: 보정 전 LETTER preset 으로 만든 .dnote 가 보정 후 코드에서 로딩되는 경우
 * 1. 직렬화된 `pageWidth = 10,972,800`, `pageHeight = 14,198,400` 은 Int 그대로 복원됨
 * 2. 직렬화된 `preset = "LETTER"` enum 은 enum 값 그대로 복원됨 (SerialName 매칭)
 * 3. **단**: `PageSizePreset.LETTER.widthEMU` 는 보정 후 7,772,400 으로 변경되었으므로
 *    `pageWidth` 와 `preset.widthEMU` 가 불일치하는 상태 발생
 * 4. 이 불일치는 `preset` 필드를 SSoT 로 신뢰하는 코드와 `pageWidth/pageHeight` 를
 *    SSoT 로 신뢰하는 코드에서 다른 결과를 낼 수 있음 (Investigation §8.3 권장: pageWidth/Height SSoT)
 *
 * **권장 방어 패턴** (호출자 책임):
 * - 페이지 크기 계산 시 `PageSettings.pageWidth/pageHeight` 를 우선 사용
 * - `PageSettings.preset` 은 UI 표시 라벨 / preset 변경 감지 용도로 한정
 * - 또는 [fromDimensions] 로 EMU 기반 preset 자동 감지 → 보정 전 EMU 는 [CUSTOM] 으로 fallback
 *
 * **시각적 영향**:
 * - 신규 .dnote: 정확한 ISO/ANSI 값으로 저장 → 정상
 * - 기존 .dnote (LETTER/LEGAL/B5 사용): `pageWidth/pageHeight` 가 SSoT 인 경우 페이지 크기 동일 보존
 *   (단, [fromDimensions] 호출 시 [CUSTOM] 반환 — 시각 결과는 동일)
 * - 사용자가 명시적으로 LETTER/LEGAL/B5 preset 재선택 시에만 정확한 ISO/ANSI 값으로 변경됨
 *
 * # 향후 작업
 *
 * 주의: EMU 값은 .docx 표준의 Twip 단위(1/20 point)와 다릅니다.
 * .docx 직렬화 시 Twip 변환이 필요합니다 (1 Twip = 635 EMU).
 *
 * @property displayName 사용자에게 표시할 이름 (한국어/영어 혼용)
 * @property widthEMU Portrait 기준 너비 (EMU)
 * @property heightEMU Portrait 기준 높이 (EMU)
 * @property widthMM 너비 (mm, UI 표시용)
 * @property heightMM 높이 (mm, UI 표시용)
 *
 * @see com.starpiece.docunote.domain.document.model.PageSettings
 * @see com.starpiece.docunote.domain.layout.CoordinateSystem
 */
@Serializable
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
     * - 보정 이력: DOCUNOTE-99 Stage 1 (v0.x 11,906,000 × 16,838,000 → 7,560,000 × 10,692,000)
     */
    @SerialName("A4")
    A4("A4 (210 x 297 mm)", 7_560_000, 10_692_000, 210f, 297f),

    /**
     * A5 (148 × 210 mm) — ISO 216, A4 의 절반 (halving rule: A5.heightEMU == A4.widthEMU)
     *
     * - 산출: 148 mm × 36,000 EMU/mm = 5,328,000 EMU / 210 mm × 36,000 EMU/mm = 7,560,000 EMU
     * - 보정 이력: DOCUNOTE-99 Stage 1 (v0.x 8,391,000 × 11,906,000 → 5,328,000 × 7,560,000)
     */
    @SerialName("A5")
    A5("A5 (148 x 210 mm)", 5_328_000, 7_560_000, 148f, 210f),

    /**
     * B5 (176 × 250 mm) — ISO 216 B 시리즈
     *
     * - 산출: 176 mm × 36,000 EMU/mm = 6,336,000 EMU / 250 mm × 36,000 EMU/mm = 9,000,000 EMU
     * - 보정 이력: DOCUNOTE-146 Stage 4 (이전 9,842,000 × 13,919,000 → 6,336,000 × 9,000,000)
     * - 호환성: 이전 EMU 를 가진 .dnote 는 [fromDimensions] 호출 시 [CUSTOM] 으로 fallback
     */
    @SerialName("B5")
    B5("B5 (176 x 250 mm)", 6_336_000, 9_000_000, 176f, 250f),

    /**
     * US Letter (8.5 × 11 inch = 215.9 × 279.4 mm) — ANSI A 북미 표준
     *
     * - 산출: 8.5 inch × 914,400 EMU/inch = 7,772,400 EMU / 11 inch × 914,400 EMU/inch = 10,058,400 EMU
     * - 보정 이력: DOCUNOTE-146 Stage 4 (이전 10,972,800 × 14,198,400 → 7,772,400 × 10,058,400)
     * - 호환성: 이전 EMU 를 가진 .dnote 는 [fromDimensions] 호출 시 [CUSTOM] 으로 fallback
     */
    @SerialName("LETTER")
    LETTER("Letter (216 x 279 mm)", 7_772_400, 10_058_400, 215.9f, 279.4f),

    /**
     * US Legal (8.5 × 14 inch = 215.9 × 355.6 mm) — 북미 법률 문서 표준
     *
     * - 산출: 8.5 inch × 914,400 EMU/inch = 7,772,400 EMU / 14 inch × 914,400 EMU/inch = 12,801,600 EMU
     * - 보정 이력: DOCUNOTE-146 Stage 4 (이전 10,972,800 × 18,288,000 → 7,772,400 × 12,801,600)
     * - 호환성: 이전 EMU 를 가진 .dnote 는 [fromDimensions] 호출 시 [CUSTOM] 으로 fallback
     */
    @SerialName("LEGAL")
    LEGAL("Legal (216 x 356 mm)", 7_772_400, 12_801_600, 215.9f, 355.6f),

    /** 사용자 정의 - widthEMU/heightEMU는 사용하지 않음 (0으로 설정) */
    @SerialName("CUSTOM")
    CUSTOM("사용자 정의", 0, 0, 0f, 0f);

    companion object {
        /**
         * EMU 너비/높이로 프리셋을 역추정합니다.
         *
         * 기존 문서 로드 시 PageSettings의 width/height에서 프리셋을 감지합니다.
         * Orientation에 관계없이 매칭합니다 (Portrait/Landscape swap 고려).
         *
         * # DOCUNOTE-146 Stage 4 호환성 노트
         * B5 / LETTER / LEGAL ISO 보정 후, 보정 전 EMU 값을 가진 .dnote 는 [CUSTOM] 으로 fallback.
         * - 보정 전 LETTER (10,972,800 × 14,198,400) → [CUSTOM]
         * - 보정 전 LEGAL (10,972,800 × 18,288,000) → [CUSTOM]
         * - 보정 전 B5 (9,842,000 × 13,919,000) → [CUSTOM]
         *
         * 시각 결과 동일성: 호출자가 [com.starpiece.docunote.domain.document.model.PageSettings.pageWidth] /
         * `pageHeight` 를 SSoT 로 사용하면 페이지 크기는 보존됨 (Investigation §8.3).
         *
         * @param width 페이지 너비 (EMU)
         * @param height 페이지 높이 (EMU)
         * @return 매칭된 PageSizePreset, 없으면 [CUSTOM]
         */
        fun fromDimensions(width: Int, height: Int): PageSizePreset {
            return entries.firstOrNull { preset ->
                preset != CUSTOM && (
                    (preset.widthEMU == width && preset.heightEMU == height) ||
                    (preset.heightEMU == width && preset.widthEMU == height)  // Landscape
                )
            } ?: CUSTOM
        }
    }
}
