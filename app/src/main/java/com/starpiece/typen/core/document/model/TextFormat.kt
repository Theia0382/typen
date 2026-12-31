package com.starpiece.typen.core.document.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 텍스트 서식
 *
 * Run 요소의 텍스트 스타일을 정의합니다.
 * 현재 기본 서식을 지원합니다.
 *
 * MVP 포함:
 * - 폰트 패밀리, 크기
 * - 굵게, 기울임, 밑줄, 취소선
 * - 색상 (ARGB)
 *
 * 향후 추가 예정:
 * - 위첨자/아래첨자
 * - 음영, 테두리
 * - 밑줄 스타일 (단선, 이중선, 점선 등)
 *
 * @property fontFamily 폰트 패밀리 (Sans Serif, Serif, Monospace)
 * @property fontSize 폰트 크기 (Half-points 단위: 22 = 11pt)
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
    @Serializable(with = FontFamilySerializer::class)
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

    /**
     * 수식 자리 표지([FormulaPiece.placeholderText])를 재고 그리는 서식 — 이 서식 중 글자 크기만 잇고 나머지는 기본값이다.
     *
     * 수식에 쓰는 문자 서식은 글자 크기 · 색뿐이라(ADR-0281) 수식 Run 의 굵게 · 글꼴 등이 자리 표지 폭을 바꾸지 않는다.
     * 렌더는 이 서식에 오류 색 · 밑줄만 얹는다(밑줄은 폭에 영향이 없다).
     */
    fun placeholderFormat(): TextFormat = TextFormat(fontSize = fontSize)

    companion object {
        /**
         * 문서 기본 문자 서식 SSoT — 12pt (FontSizePresets.DEFAULT). bare TextFormat() 폴백 금지.
         */
        val DOCUMENT_DEFAULT: TextFormat = TextFormat(fontSize = FontSizePresets.toHalfPoints(FontSizePresets.DEFAULT))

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
 *
 * 지원 속성:
 * - 텍스트 정렬 (좌, 중앙, 우, 양쪽)
 * - 들여쓰기 (좌, 우, 첫 줄)
 * - 줄 간격 (배수)
 * - 단락 간격 (spaceBefore, spaceAfter)
 *
 * 향후 추가 예정:
 * - 테두리, 음영
 * - 탭 정지
 * - 번호 매기기/글머리 기호
 *
 * @property alignment 텍스트 정렬 방식
 * @property leftIndent 왼쪽 들여쓰기 (EMU 단위)
 * @property rightIndent 오른쪽 들여쓰기 (EMU 단위)
 * @property firstLineIndent 첫 줄 들여쓰기 (EMU 단위, 음수 가능)
 * @property lineSpacing 줄 간격 배수 (1.0 = 100%, 1.5 = 150%)
 * @property spaceBefore 단락 앞 간격 (EMU 단위, 0 이상). spec section 3.3 paraHeightTotal 산출에 사용.
 * @property spaceAfter 단락 뒤 간격 (EMU 단위, 0 이상). spec section 3.3 paraHeightTotal 산출에 사용.
 *
 * @see <a href="https://docs.microsoft.com/en-us/dotnet/api/documentformat.openxml.wordprocessing.paragraphproperties">Office Open XML w:pPr</a>
 */
@Serializable
data class ParagraphFormat(
    val alignment: TextAlignment = TextAlignment.LEFT,
    val leftIndent: Long = 0L, // EMU 단위
    val rightIndent: Long = 0L, // EMU 단위
    val firstLineIndent: Long = 0L, // EMU 단위 (음수 가능: 내어쓰기)
    val lineSpacing: Float = LineSpacingPresets.DEFAULT, // 배수 (1.0 = 단일 간격)
    val spaceBefore: Long = 0L, // EMU 단위
    val spaceAfter: Long = 0L // EMU 단위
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
     * 양쪽 정렬 — 문단의 마지막 줄을 뺀 각 줄의 남는 폭을 글자(분배 단위) 사이에 똑같이 나눠
     * 줄 양끝을 본문 좌우 끝에 맞춘다. 마지막 줄은 왼쪽 정렬과 같다.
     */
    @SerialName("JUSTIFY")
    JUSTIFY
}

// PageSettings / PageSize / PageMargins 는 동일 패키지의 PageSettings.kt 에 정의됩니다.
