package com.starpiece.docunote.domain.document.model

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
 *
 * 지원 속성:
 * - 텍스트 정렬 (좌, 중앙, 우, 양쪽)
 * - 들여쓰기 (좌, 우, 첫 줄)
 * - 줄 간격 (배수)
 * - 단락 간격 (spaceBefore, spaceAfter)
 *
 * Phase 2 추가 예정:
 * - 테두리, 음영
 * - 탭 정지
 * - 번호 매기기/글머리 기호
 *
 * @property alignment 텍스트 정렬 방식
 * @property leftIndent 왼쪽 들여쓰기 (EMU 단위)
 * @property rightIndent 오른쪽 들여쓰기 (EMU 단위)
 * @property firstLineIndent 첫 줄 들여쓰기 (EMU 단위, 음수 가능)
 * @property lineSpacing 줄 간격 배수 (1.0 = 100%, 1.5 = 150%)
 * @property spaceBefore 단락 앞 간격 (EMU 단위, 0 이상). spec v0.3 section 3.3 paraHeightTotal 산출에 사용.
 * @property spaceAfter 단락 뒤 간격 (EMU 단위, 0 이상). spec v0.3 section 3.3 paraHeightTotal 산출에 사용.
 *
 * @see <a href="https://docs.microsoft.com/en-us/dotnet/api/documentformat.openxml.wordprocessing.paragraphproperties">Office Open XML w:pPr</a>
 */
@Serializable
data class ParagraphFormat(
    val alignment: TextAlignment = TextAlignment.LEFT,
    val leftIndent: Long = 0L, // EMU 단위 (DOCUNOTE-163 Phase 3 Stage 10, D6=A)
    val rightIndent: Long = 0L, // EMU 단위 (DOCUNOTE-163 Phase 3 Stage 10, D6=A)
    val firstLineIndent: Long = 0L, // EMU 단위 (음수 가능: 내어쓰기, DOCUNOTE-163 Phase 3 Stage 10, D6=A)
    val lineSpacing: Float = 1.0f, // 배수 (1.0 = 단일 간격)
    val spaceBefore: Long = 0L, // EMU 단위 (DOCUNOTE-165 Stage 1)
    val spaceAfter: Long = 0L // EMU 단위 (DOCUNOTE-165 Stage 1)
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

// NOTE (DOCUNOTE-150 Stage 5):
//   v1 의 PageSettings / PageOrientation 정의는 본 파일에서 제거되었습니다.
//   - v2 [PageSettings] / [PageSize] / [PageMargins] / [Orientation] 은
//     동일 패키지의 PageSettings.kt 에 신규 정의됩니다.
//   - 기존 외부 import (presentation / application / test 영역) 는 동일 패키지 / 동일
//     이름이므로 자동 정정 (단 시그니처 차이로 사용처에서 컴파일 break 가 누적되며,
//     이는 sub-branch refactor/DOCUNOTE-150-domain-model-v2 의 단계적 정책에 따라
//     후속 Stage / 후속 자식 이슈 (DOCUNOTE-151 외) 에서 흡수됩니다.
//   - v1 PageOrientation enum 은 v1 사용처가 빈약 (LayoutTab.kt 1 곳, 테스트 1 곳)
//     하나, v2 [Orientation] 과 이름이 다르므로 충돌 없음. 본 정의는 본 파일에서 제거
//     되며, 사용처는 v2 [Orientation] 으로 마이그레이션됩니다 (후속 Stage).
