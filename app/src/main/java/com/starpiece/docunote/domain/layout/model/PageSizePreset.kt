package com.starpiece.docunote.domain.layout.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 용지 크기 프리셋
 *
 * ISO/IEC 29500 표준 및 일반적인 용지 규격을 정의합니다.
 * EMU (English Metric Unit) 단위로 저장하며, UI 표시용 mm 값을 함께 제공합니다.
 *
 * EMU 변환:
 * - 1 mm = 36,000 EMU (CoordinateSystem.EMU_PER_CM / 10)
 * - A4: 210mm x 297mm = 7,560,000 x 10,692,000 EMU (ISO 216 정확값)
 * - A5: 148mm x 210mm = 5,328,000 x 7,560,000 EMU (ISO 216 정확값)
 *
 * # DOCUNOTE-99 Stage 1 (D12 옵션 B) — A4 / A5 EMU 보정
 *
 * v0.x 까지는 A4=11,906,000/16,838,000, A5=8,391,000/11,906,000 EMU 였으나,
 * DOCUNOTE-99 (PDF Export) 와 함께 ISO 216 정확값으로 보정되었습니다.
 * B5 / LETTER / LEGAL 은 본 이슈 범위 외 (후속 이슈 예정).
 *
 * 주의: EMU 값은 .docx 표준의 Twip 단위(1/20 point)와 다릅니다.
 * Phase 3 .docx 직렬화 시 Twip 변환이 필요합니다.
 * (1 Twip = 635 EMU)
 *
 * @property displayName 사용자에게 표시할 이름 (한국어)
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
    /** A4 (210 x 297 mm) - ISO 216 국제 표준, 기본값 (DOCUNOTE-99: 7,560,000 × 10,692,000 EMU) */
    @SerialName("A4")
    A4("A4 (210 x 297 mm)", 7_560_000, 10_692_000, 210f, 297f),

    /** A5 (148 x 210 mm) - ISO 216, A4의 절반 (DOCUNOTE-99: 5,328,000 × 7,560,000 EMU) */
    @SerialName("A5")
    A5("A5 (148 x 210 mm)", 5_328_000, 7_560_000, 148f, 210f),

    /** B5 (176 x 250 mm) - ISO 216 (DOCUNOTE-99 범위 외 — 후속 이슈) */
    @SerialName("B5")
    B5("B5 (176 x 250 mm)", 9_842_000, 13_919_000, 176f, 250f),

    /** US Letter (215.9 x 279.4 mm) - 북미 표준 (DOCUNOTE-99 범위 외 — 후속 이슈) */
    @SerialName("LETTER")
    LETTER("Letter (216 x 279 mm)", 10_972_800, 14_198_400, 215.9f, 279.4f),

    /** US Legal (215.9 x 355.6 mm) - 북미 법률 문서 표준 (DOCUNOTE-99 범위 외 — 후속 이슈) */
    @SerialName("LEGAL")
    LEGAL("Legal (216 x 356 mm)", 10_972_800, 18_288_000, 215.9f, 355.6f),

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
         * @param width 페이지 너비 (EMU)
         * @param height 페이지 높이 (EMU)
         * @return 매칭된 PageSizePreset, 없으면 CUSTOM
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
