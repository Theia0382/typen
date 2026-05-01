package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.domain.layout.model.PageSizePreset
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 텍스트 서식
 *
 * Run 요소의 텍스트 스타일을 정의합니다.
 * MVP Phase 1에서는 기본 서식만 지원합니다.
 *
 * MVP 포함:
 * - 폰트 패밀리, 크기
 * - 굵게, 기울임, 밑줄, 취소선
 * - 색상 (ARGB)
 *
 * Phase 2 추가:
 * - 위첨자/아래첨자
 * - 음영, 테두리
 * - 밑줄 스타일 (단선, 이중선, 점선 등)
 *
 * @property fontFamily 폰트 패밀리 (Sans Serif, Serif, Monospace)
 * @property fontSize 폰트 크기 (Half-points 단위: 220 = 11pt)
 * @property bold 굵게 여부
 * @property italic 기울임 여부
 * @property underline 밑줄 여부
 * @property strikethrough 취소선 여부
 * @property color ARGB 색상 값 (예: 0xFF000000.toInt() = 검정)
 *
 * @see <a href="https://docs.microsoft.com/en-us/dotnet/api/documentformat.openxml.wordprocessing.run">Office Open XML w:rPr</a>
 */
@Serializable
data class TextFormat(
    @Serializable(with = com.starpiece.docunote.data.serializer.FontFamilySerializer::class)
    val fontFamily: FontFamily = FontFamily.SANS_SERIF,
    val fontSize: Int = 22, // Half-points: 22 = 11pt
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val color: Int = 0xFF000000.toInt() // ARGB: 검정색
) {
    /**
     * 폰트 크기를 포인트 단위로 반환 (UI 표시용)
     *
     * .docx 표준은 half-points를 사용하므로 2로 나눕니다.
     *
     * @return 포인트 단위 폰트 크기 (예: 11.0 pt)
     */
    fun getFontSizeInPoints(): Float {
        return fontSize / 2.0f
    }

    companion object {
        /**
         * 포인트 단위 폰트 크기로 TextFormat 생성
         *
         * @param points 폰트 크기 (pt 단위)
         * @return 새로운 TextFormat 객체
         */
        fun withFontSizeInPoints(points: Float): TextFormat {
            return TextFormat(fontSize = (points * 2).toInt())
        }
    }
}

/**
 * 단락 서식
 *
 * Paragraph의 레이아웃 속성을 정의합니다.
 * MVP Phase 1에서는 기본 정렬과 들여쓰기만 지원합니다.
 *
 * MVP 포함:
 * - 텍스트 정렬 (좌, 중앙, 우, 양쪽)
 * - 들여쓰기 (좌, 우, 첫 줄)
 * - 줄 간격 (배수)
 * - 수동 Page Break (DOCUNOTE-119)
 *
 * Phase 2 추가:
 * - 테두리, 음영
 * - 탭 정지
 * - 번호 매기기/글머리 기호
 *
 * @property alignment 텍스트 정렬 방식
 * @property leftIndent 왼쪽 들여쓰기 (EMU 단위)
 * @property rightIndent 오른쪽 들여쓰기 (EMU 단위)
 * @property firstLineIndent 첫 줄 들여쓰기 (EMU 단위, 음수 가능)
 * @property lineSpacing 줄 간격 배수 (1.0 = 100%, 1.5 = 150%)
 * @property pageBreakBefore 이 단락 앞에서 페이지 나누기 (true = 강제 새 페이지 시작)
 *
 * @see <a href="https://docs.microsoft.com/en-us/dotnet/api/documentformat.openxml.wordprocessing.paragraphproperties">Office Open XML w:pPr</a>
 */
@Serializable
data class ParagraphFormat(
    val alignment: TextAlignment = TextAlignment.LEFT,
    val leftIndent: Int = 0, // EMU 단위
    val rightIndent: Int = 0, // EMU 단위
    val firstLineIndent: Int = 0, // EMU 단위 (음수 가능: 내어쓰기)
    val lineSpacing: Float = 1.0f, // 배수 (1.0 = 단일 간격)
    val pageBreakBefore: Boolean = false // DOCUNOTE-119: 수동 페이지 나누기 (.docx w:pageBreakBefore 매핑)
)

/**
 * 텍스트 정렬 방식
 *
 * Paragraph의 가로 정렬 옵션입니다.
 */
@Serializable
enum class TextAlignment {
    /**
     * 왼쪽 정렬 (기본값)
     */
    @SerialName("LEFT")
    LEFT,

    /**
     * 가운데 정렬
     */
    @SerialName("CENTER")
    CENTER,

    /**
     * 오른쪽 정렬
     */
    @SerialName("RIGHT")
    RIGHT,

    /**
     * 양쪽 정렬
     * MVP에서는 LEFT와 동일하게 동작하며 Phase 2에서 구현됩니다.
     */
    @SerialName("JUSTIFY")
    JUSTIFY
}

/**
 * 페이지 설정
 *
 * Section의 페이지 레이아웃 속성을 정의합니다.
 * MVP Phase 1에서는 A4 기본값만 사용합니다.
 *
 * EMU (English Metric Unit) 좌표계:
 * - 1 inch = 914,400 EMU
 * - 1 cm = 360,000 EMU
 * - 1 mm = 36,000 EMU
 * - ISO 216 표준 A4 — 210 × 297 mm = 7,560,000 × 10,692,000 EMU
 *
 * # DOCUNOTE-99 Stage 1 (D12 옵션 B) — 기본값 보정
 *
 * v0.x 까지는 기본값이 11,906,000 / 16,838,000 EMU 였으나,
 * DOCUNOTE-99 (PDF Export) 와 함께 ISO 216 표준 EMU (1 mm = 36,000 EMU) 로 보정되었습니다.
 *
 * **호환성 정책 (§12.3 신규 파일만 보정)**:
 * - `encodeDefaults = true` 로 인해 기존 .dnote 파일은 11,906,000 / 16,838,000 을 명시적으로
 *   직렬화한 상태 → 로드 시 기존 값이 그대로 보존됨 (default 적용 안 됨).
 * - 새로 생성하는 Document → 보정된 7,560,000 / 10,692,000 EMU 적용.
 * - PDF Export 의 EMU → point 변환은 첫 Section 의 PageSettings 값을 그대로 사용하므로
 *   기존 / 신규 문서 모두 정상 동작.
 *
 * @property pageWidth 페이지 너비 (EMU)
 * @property pageHeight 페이지 높이 (EMU)
 * @property marginTop 상단 여백 (EMU)
 * @property marginBottom 하단 여백 (EMU)
 * @property marginLeft 왼쪽 여백 (EMU)
 * @property marginRight 오른쪽 여백 (EMU)
 * @property orientation 페이지 방향
 *
 * @see <a href="https://docs.microsoft.com/en-us/dotnet/api/documentformat.openxml.wordprocessing.sectionproperties">Office Open XML w:sectPr</a>
 * @see PageSizePreset (DOCUNOTE-99 Stage 1: A4/A5 EMU 동기 보정)
 */
@Serializable
data class PageSettings(
    val pageWidth: Int = DEFAULT_PAGE_WIDTH,        // A4 가로 (210mm) — DOCUNOTE-146 Stage 5 (D8) SSoT 위임
    val pageHeight: Int = DEFAULT_PAGE_HEIGHT,      // A4 세로 (297mm) — DOCUNOTE-146 Stage 5 (D8) SSoT 위임
    val marginTop: Int = DEFAULT_MARGIN,            // 40mm — DOCUNOTE-146 Stage 5 (D8) SSoT 위임
    val marginBottom: Int = DEFAULT_MARGIN,         // 40mm — DOCUNOTE-146 Stage 5 (D8) SSoT 위임
    val marginLeft: Int = DEFAULT_MARGIN,           // 40mm — DOCUNOTE-146 Stage 5 (D8) SSoT 위임
    val marginRight: Int = DEFAULT_MARGIN,          // 40mm — DOCUNOTE-146 Stage 5 (D8) SSoT 위임
    val orientation: PageOrientation = PageOrientation.PORTRAIT,
    val preset: PageSizePreset = PageSizePreset.A4,
    val marginPreset: MarginPreset = MarginPreset.NORMAL
) {
    /**
     * 콘텐츠 영역 너비 계산 (여백 제외)
     *
     * @return 콘텐츠 영역 너비 (EMU)
     */
    fun getContentWidth(): Int {
        return pageWidth - marginLeft - marginRight
    }

    /**
     * 콘텐츠 영역 높이 계산 (여백 제외)
     *
     * @return 콘텐츠 영역 높이 (EMU)
     */
    fun getContentHeight(): Int {
        return pageHeight - marginTop - marginBottom
    }

    /**
     * 용지 크기 프리셋 적용
     *
     * 프리셋의 EMU 값을 pageWidth/pageHeight에 반영합니다.
     * CUSTOM 프리셋인 경우 preset 필드만 변경하고 크기는 유지합니다.
     * 현재 orientation에 따라 width/height를 swap합니다.
     *
     * @param newPreset 적용할 용지 크기 프리셋
     * @return 프리셋이 적용된 새 PageSettings
     */
    fun withPreset(newPreset: PageSizePreset): PageSettings {
        if (newPreset == PageSizePreset.CUSTOM) {
            return this.copy(preset = newPreset)
        }
        val (w, h) = if (orientation == PageOrientation.LANDSCAPE) {
            newPreset.heightEMU to newPreset.widthEMU
        } else {
            newPreset.widthEMU to newPreset.heightEMU
        }
        return this.copy(
            pageWidth = w,
            pageHeight = h,
            preset = newPreset
        )
    }

    /**
     * 페이지 방향 전환
     *
     * Portrait <-> Landscape 전환 시 width/height를 swap합니다.
     * 동일한 방향이면 변경 없이 반환합니다.
     *
     * @param newOrientation 새 페이지 방향
     * @return 방향이 변경된 새 PageSettings
     */
    fun withOrientation(newOrientation: PageOrientation): PageSettings {
        if (newOrientation == orientation) return this
        return this.copy(
            pageWidth = pageHeight,
            pageHeight = pageWidth,
            orientation = newOrientation
        )
    }

    /**
     * 여백 프리셋 적용
     *
     * 프리셋의 EMU 값을 margin 4면에 반영합니다.
     * CUSTOM 프리셋인 경우 marginPreset 필드만 변경하고 여백은 유지합니다.
     *
     * @param newMarginPreset 적용할 여백 프리셋
     * @return 여백이 변경된 새 PageSettings
     */
    fun withMarginPreset(newMarginPreset: MarginPreset): PageSettings {
        if (newMarginPreset == MarginPreset.CUSTOM) {
            return this.copy(marginPreset = newMarginPreset)
        }
        return this.copy(
            marginTop = newMarginPreset.topEMU,
            marginBottom = newMarginPreset.bottomEMU,
            marginLeft = newMarginPreset.leftEMU,
            marginRight = newMarginPreset.rightEMU,
            marginPreset = newMarginPreset
        )
    }

    /**
     * 개별 여백 변경
     *
     * 특정 면의 여백을 EMU 단위로 변경합니다.
     * 변경 결과가 기존 프리셋과 일치하면 해당 프리셋으로 자동 감지하고,
     * 일치하지 않으면 CUSTOM으로 설정합니다.
     *
     * @param top 상단 여백 (EMU, null이면 기존값 유지)
     * @param bottom 하단 여백 (EMU, null이면 기존값 유지)
     * @param left 좌측 여백 (EMU, null이면 기존값 유지)
     * @param right 우측 여백 (EMU, null이면 기존값 유지)
     * @return 여백이 변경된 새 PageSettings
     */
    fun withMargins(
        top: Int? = null,
        bottom: Int? = null,
        left: Int? = null,
        right: Int? = null
    ): PageSettings {
        val newTop = top ?: marginTop
        val newBottom = bottom ?: marginBottom
        val newLeft = left ?: marginLeft
        val newRight = right ?: marginRight
        val detectedPreset = MarginPreset.fromMargins(newTop, newBottom, newLeft, newRight)
        return this.copy(
            marginTop = newTop,
            marginBottom = newBottom,
            marginLeft = newLeft,
            marginRight = newRight,
            marginPreset = detectedPreset
        )
    }

    /**
     * 사용자 정의 용지 크기 설정 (EMU 단위)
     *
     * CUSTOM 프리셋으로 변경하고 지정된 크기를 적용합니다.
     *
     * @param widthEMU 용지 너비 (EMU)
     * @param heightEMU 용지 높이 (EMU)
     * @return 크기가 변경된 새 PageSettings
     */
    fun withCustomSize(widthEMU: Int, heightEMU: Int): PageSettings {
        return this.copy(
            pageWidth = widthEMU,
            pageHeight = heightEMU,
            preset = PageSizePreset.CUSTOM
        )
    }

    companion object {
        /**
         * 기본 페이지 너비 (EMU) — A4 (210mm)
         *
         * # SSoT 정책 (DOCUNOTE-146 Stage 5, D8)
         *
         * [com.starpiece.docunote.domain.layout.model.PageSizePreset.A4] 의 `widthEMU` 와
         * 동일 값 (`7_560_000`) 을 미러링한다. enum entry 의 property 는 compile-time const 가
         * 아니어서 data class default value 로 직접 사용 불가하므로, 본 const 가 그 값을
         * 미러링하여 default value 표현을 가능하게 한다.
         *
         * **단일 변경점**: `PageSizePreset.A4.widthEMU` 보정 시 본 const 도 동시 보정 필수.
         * 두 위치 sync 보장은 단위 테스트 (`PageSettingsCompanionTest`) 로 강제한다.
         *
         * @see com.starpiece.docunote.domain.layout.model.PageSizePreset.A4
         */
        const val DEFAULT_PAGE_WIDTH: Int = 7_560_000  // = PageSizePreset.A4.widthEMU

        /**
         * 기본 페이지 높이 (EMU) — A4 (297mm)
         *
         * [com.starpiece.docunote.domain.layout.model.PageSizePreset.A4] 의 `heightEMU` 미러링.
         * 단일 변경점 정책은 [DEFAULT_PAGE_WIDTH] 와 동일.
         *
         * @see com.starpiece.docunote.domain.layout.model.PageSizePreset.A4
         */
        const val DEFAULT_PAGE_HEIGHT: Int = 10_692_000  // = PageSizePreset.A4.heightEMU

        /**
         * 기본 여백 (EMU) — 40mm (사방)
         *
         * [com.starpiece.docunote.domain.layout.model.MarginPreset.NORMAL] 의 `topEMU` /
         * `bottomEMU` / `leftEMU` / `rightEMU` (모두 동일 값 `1_440_000`) 미러링.
         *
         * **단일 변경점**: `MarginPreset.NORMAL` 보정 시 본 const 도 동시 보정 필수.
         * sync 보장은 단위 테스트로 강제.
         *
         * @see com.starpiece.docunote.domain.layout.model.MarginPreset.NORMAL
         */
        const val DEFAULT_MARGIN: Int = 1_440_000  // = MarginPreset.NORMAL.topEMU (40mm)

        /** 여백 최소값: 0mm (EMU) */
        const val MIN_MARGIN_EMU = 0

        /** 여백 최대값: 100mm = 3,600,000 EMU */
        const val MAX_MARGIN_EMU = 3_600_000

        /** 사용자 정의 용지 최소 크기: 50mm = 1,800,000 EMU */
        const val MIN_PAGE_SIZE_EMU = 1_800_000

        /** 사용자 정의 용지 최대 크기: 1000mm = 36,000,000 EMU */
        const val MAX_PAGE_SIZE_EMU = 36_000_000

        /**
         * EMU <-> mm 변환 계수: 1mm = 36,000 EMU
         *
         * # SSoT 정책 (DOCUNOTE-146 Stage 8)
         *
         * [com.starpiece.docunote.domain.layout.CoordinateSystem.EMU_PER_MM] 를 직접 위임한다.
         * Stage 8 에서 EMU SSoT 통합 일환으로, 본 const 는 자체 magic 36_000 을 보유하지 않고
         * [CoordinateSystem.EMU_PER_MM] 의 값을 컴파일 타임 const 위임 받아 사용한다.
         *
         * **단일 변경점**: ISO/IEC 29500 EMU 표준이 변경되면 [CoordinateSystem.EMU_PER_CM]
         * (= 360_000) 만 수정하면 본 const 도 자동 sync 된다 ([CoordinateSystem.EMU_PER_MM]
         * 가 `EMU_PER_CM / 10` 로 산출되므로).
         *
         * **하드코딩 금지**: `36_000` 또는 `36000` 직접 사용 금지. 본 const 또는
         * [CoordinateSystem.EMU_PER_MM] 를 통해서만 참조.
         *
         * @see com.starpiece.docunote.domain.layout.CoordinateSystem.EMU_PER_MM
         */
        const val EMU_PER_MM: Int = CoordinateSystem.EMU_PER_MM

        /**
         * EMU를 mm로 변환 (UI 표시용)
         *
         * @param emu EMU 값
         * @return mm 값 (소수점 첫째 자리까지)
         */
        fun emuToMm(emu: Int): Float = emu.toFloat() / EMU_PER_MM

        /**
         * mm를 EMU로 변환 (사용자 입력 -> 내부 저장)
         *
         * @param mm mm 값
         * @return EMU 값
         */
        fun mmToEmu(mm: Float): Int = (mm * EMU_PER_MM).toInt()
    }
}

/**
 * 페이지 방향
 *
 * 문서 페이지의 세로/가로 방향을 정의합니다.
 * 주의: 앱 UI는 가로 방향이지만 문서 페이지는 세로 방향이 기본입니다.
 */
@Serializable
enum class PageOrientation {
    /**
     * 세로 방향 (Portrait)
     * MVP 기본값
     */
    @SerialName("PORTRAIT")
    PORTRAIT,

    /**
     * 가로 방향 (Landscape)
     */
    @SerialName("LANDSCAPE")
    LANDSCAPE
}
