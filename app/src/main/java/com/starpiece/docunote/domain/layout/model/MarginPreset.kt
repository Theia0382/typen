package com.starpiece.docunote.domain.layout.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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
 * @property displayName 사용자에게 표시할 이름 (한국어)
 * @property topEMU 상단 여백 (EMU)
 * @property bottomEMU 하단 여백 (EMU)
 * @property leftEMU 좌측 여백 (EMU)
 * @property rightEMU 우측 여백 (EMU)
 * @property descriptionMM mm 단위 설명 (UI 표시용)
 */
@Serializable
enum class MarginPreset(
    val displayName: String,
    val topEMU: Int,
    val bottomEMU: Int,
    val leftEMU: Int,
    val rightEMU: Int,
    val descriptionMM: String
) {
    /** 보통: 사방 40mm (1,440,000 EMU) - 기본값, 기존 PageSettings 기본값과 동일 */
    @SerialName("NORMAL")
    NORMAL(
        "보통",
        1_440_000, 1_440_000, 1_440_000, 1_440_000,
        "상하좌우 40mm"
    ),

    /** 좁게: 사방 12.7mm (0.5 inch = 457,200 EMU) */
    @SerialName("NARROW")
    NARROW(
        "좁게",
        457_200, 457_200, 457_200, 457_200,
        "상하좌우 12.7mm"
    ),

    /** 넓게: 상하 40mm, 좌우 38.1mm (좌우 1.5 inch = 1,371,600 EMU) */
    @SerialName("WIDE")
    WIDE(
        "넓게",
        1_440_000, 1_440_000, 1_371_600, 1_371_600,
        "상하 40mm, 좌우 38.1mm"
    ),

    /** 사용자 정의 - EMU 값은 사용하지 않음 (0으로 설정) */
    @SerialName("CUSTOM")
    CUSTOM(
        "사용자 정의",
        0, 0, 0, 0,
        ""
    );

    companion object {
        /**
         * EMU 여백 값으로 프리셋을 역추정합니다.
         *
         * @param top 상단 여백 (EMU)
         * @param bottom 하단 여백 (EMU)
         * @param left 좌측 여백 (EMU)
         * @param right 우측 여백 (EMU)
         * @return 매칭된 MarginPreset, 없으면 CUSTOM
         */
        fun fromMargins(top: Int, bottom: Int, left: Int, right: Int): MarginPreset {
            return entries.firstOrNull { preset ->
                preset != CUSTOM &&
                    preset.topEMU == top &&
                    preset.bottomEMU == bottom &&
                    preset.leftEMU == left &&
                    preset.rightEMU == right
            } ?: CUSTOM
        }
    }
}
