package com.starpiece.docunote.domain.document.model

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
 *
 * @see <a href="https://docs.microsoft.com/en-us/dotnet/api/documentformat.openxml.wordprocessing.paragraphproperties">Office Open XML w:pPr</a>
 */
@Serializable
data class ParagraphFormat(
    val alignment: TextAlignment = TextAlignment.LEFT,
    val leftIndent: Int = 0, // EMU 단위
    val rightIndent: Int = 0, // EMU 단위
    val firstLineIndent: Int = 0, // EMU 단위 (음수 가능: 내어쓰기)
    val lineSpacing: Float = 1.0f // 배수 (1.0 = 단일 간격)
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
    LEFT,

    /**
     * 가운데 정렬
     */
    CENTER,

    /**
     * 오른쪽 정렬
     */
    RIGHT,

    /**
     * 양쪽 정렬
     * MVP에서는 LEFT와 동일하게 동작하며 Phase 2에서 구현됩니다.
     */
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
 * - A4 가로(210mm) = 11,906,000 EMU
 * - A4 세로(297mm) = 16,838,000 EMU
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
 */
@Serializable
data class PageSettings(
    val pageWidth: Int = 11_906_000, // A4 가로 (210mm)
    val pageHeight: Int = 16_838_000, // A4 세로 (297mm)
    val marginTop: Int = 1_440_000, // 1 inch (25.4mm)
    val marginBottom: Int = 1_440_000, // 1 inch
    val marginLeft: Int = 1_440_000, // 1 inch
    val marginRight: Int = 1_440_000, // 1 inch
    val orientation: PageOrientation = PageOrientation.PORTRAIT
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
    PORTRAIT,

    /**
     * 가로 방향 (Landscape)
     */
    LANDSCAPE
}
