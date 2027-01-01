package com.starpiece.typen.document
import kotlinx.serialization.SerialName

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToInt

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
    @Serializable(with = FontFamily.Serializer::class)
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
    fun getFontSizeInPoints(): Pt {
        return Pt(fontSize / 2.0f)
    }

    /**
     * 수식 자리 표지([FormulaPiece.placeholderText])를 재고 그리는 서식 — 이 서식 중 글자 크기만 잇고 나머지는 기본값이다.
     *
     * 수식에 쓰는 문자 서식은 글자 크기 · 색뿐이라(ADR-0281) 수식 Run 의 굵게 · 글꼴 등이 자리 표지 폭을 바꾸지 않는다.
     * 렌더는 이 서식에 오류 색 · 밑줄만 얹는다(밑줄은 폭에 영향이 없다).
     */
    fun placeholderFormat(): TextFormat = TextFormat(fontSize = fontSize)

    companion object {
        // 글자 크기 프리셋 · 범위 · 변환 — MS Word 스타일 프리셋(8pt ~ 72pt), 포인트 ↔ half-points(ISO/IEC 29500 .docx)

        /**
         * 기본 폰트 크기 (12pt)
         *
         * 새 문서 또는 기본 서식의 폰트 크기입니다. [DOCUMENT_DEFAULT] 가 초기화 때 읽으므로 그보다 앞에 선언한다.
         */
        val DEFAULT_FONT_SIZE: Pt = Pt(12f)

        /**
         * 최소 허용 폰트 크기 (1pt)
         *
         * 이 값 미만의 폰트 크기는 유효하지 않습니다.
         */
        val MIN_FONT_SIZE: Pt = Pt(1f)

        /**
         * 최대 허용 폰트 크기 (96pt)
         *
         * 이 값 초과의 폰트 크기는 유효하지 않습니다.
         * MS Word의 일반적인 최대값과 동일합니다.
         */
        val MAX_FONT_SIZE: Pt = Pt(96f)

        /**
         * 문서 기본 문자 서식 SSoT — 12pt (TextFormat.DEFAULT_FONT_SIZE). bare TextFormat() 폴백 금지.
         */
        val DOCUMENT_DEFAULT: TextFormat = TextFormat(fontSize = TextFormat.fontSizeToHalfPoints(TextFormat.DEFAULT_FONT_SIZE))

        /**
         * 포인트 단위 폰트 크기로 TextFormat 생성
         *
         * @param points 폰트 크기 (pt 단위)
         * @return 새로운 TextFormat 객체
         */
        fun withFontSizeInPoints(points: Pt): TextFormat {
            return TextFormat(fontSize = (points.value * 2).toInt())
        }

        /*
         * 표준 폰트 크기 프리셋 (MS Word 스타일) — 15개 표준 크기의 포인트 수, 오름차순.
         *
         * 원시 배열로 담고 [fontSizePreset] 으로 한 칸씩 [Pt] 로 내준다 — `List<Pt>` 는 원소마다 값 타입을 감싼다.
         */
        private val fontSizePresets: FloatArray = floatArrayOf(
            8f, 9f, 10f, 11f, 12f,   // 작은 크기
            14f, 16f, 18f, 20f,      // 중간 크기
            24f, 28f, 32f, 36f,      // 큰 크기
            48f, 72f                 // 제목/헤드라인
        )

        /** 표준 폰트 크기 프리셋의 수 — UI 의 폰트 크기 선택 드롭다운이 [fontSizePreset] 과 함께 쓴다. */
        val fontSizePresetCount: Int get() = fontSizePresets.size

        /**
         * [index] 번째 표준 폰트 크기 프리셋 (MS Word 스타일, 오름차순).
         *
         * @param index 0 ~ [fontSizePresetCount] − 1
         * @throws IndexOutOfBoundsException index 가 범위 밖인 경우
         */
        fun fontSizePreset(index: Int): Pt = Pt(fontSizePresets[index])

        /**
         * 포인트를 half-points로 변환
         *
         * .docx 표준 (ISO/IEC 29500)에서 fontSize는 half-points 단위입니다.
         * 저장 시 호출됩니다.
         *
         * @param pt 포인트 값 (예: 12pt)
         * @return half-points 값 (예: 24)
         */
        fun fontSizeToHalfPoints(pt: Pt): Int = (pt.value * 2).toInt()

        /**
         * half-points를 포인트로 변환
         *
         * .docx 파일 로딩 시 호출됩니다.
         *
         * @param halfPoints half-points 값 (예: 24)
         * @return 포인트 값 (예: 12pt)
         */
        fun fontSizeFromHalfPoints(halfPoints: Int): Pt = Pt(halfPoints / 2f)

        /**
         * 가장 가까운 프리셋 찾기
         *
         * 입력값에 가장 가까운 표준 프리셋을 반환합니다.
         * UI에서 사용자 지정 크기를 프리셋으로 반올림할 때 사용합니다.
         *
         * @param pt 포인트 값
         * @return 가장 가까운 프리셋 값
         */
        fun findNearestFontSize(pt: Pt): Pt =
            Pt(fontSizePresets.minByOrNull { abs(it - pt.value) } ?: DEFAULT_FONT_SIZE.value)

        /**
         * 폰트 크기 유효성 검증
         *
         * 폰트 크기가 허용 범위 (MIN_FONT_SIZE ~ MAX_FONT_SIZE) 내에 있는지 확인합니다.
         *
         * @param pt 포인트 값
         * @return 유효하면 true
         */
        fun isValidFontSize(pt: Pt): Boolean = pt.value in MIN_FONT_SIZE.value..MAX_FONT_SIZE.value

        /**
         * 폰트 크기 값 클램핑
         *
         * 폰트 크기를 허용 범위 내로 제한합니다.
         *
         * @param pt 포인트 값
         * @return MIN과 MAX_FONT_SIZE 사이로 제한된 값
         */
        fun clampFontSize(pt: Pt): Pt = Pt(pt.value.coerceIn(MIN_FONT_SIZE.value, MAX_FONT_SIZE.value))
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
    val leftIndent: Emu = Emu.ZERO,
    val rightIndent: Emu = Emu.ZERO,
    val firstLineIndent: Emu = Emu.ZERO, // 음수 가능: 내어쓰기
    val lineSpacing: Float = ParagraphFormat.DEFAULT_LINE_SPACING, // 배수 (1.0 = 단일 간격)
    val spaceBefore: Emu = Emu.ZERO,
    val spaceAfter: Emu = Emu.ZERO
) {

    companion object {
        // 문단 줄 간격 배수의 프리셋 · 범위 — 줄 간격 값의 단일 정의. 1.0 = 글자 높이 그대로. 툴바의 줄 간격 콤보가
        // [lineSpacingPresets] 를 메뉴로 보이고, 직접 입력값은 [normalizeLineSpacing] 으로 접는다. 줄바꿈기도 [MIN_LINE_SPACING] 을 배수 하한으로 쓴다.

        /** 줄 간격 콤보 메뉴의 프리셋 (배수, 오름차순). */
        val lineSpacingPresets: List<Float> = listOf(1.0f, 1.15f, 1.5f, 2.0f, 2.5f, 3.0f)

        /** 기본 줄 간격 (배수) — [com.starpiece.typen.document.ParagraphFormat.lineSpacing] 의 기본값. */
        const val DEFAULT_LINE_SPACING: Float = 1.0f

        /** 줄 간격 배수 하한 — 이보다 작은 값은 줄바꿈기가 이 값으로 계산하고, 직접 입력은 이 값으로 접는다. */
        const val MIN_LINE_SPACING: Float = 0.5f

        /** 직접 입력 줄 간격 배수 상한. */
        const val MAX_LINE_SPACING: Float = 5.0f

        /**
         * 직접 입력 배수를 [MIN_LINE_SPACING] ~ [MAX_LINE_SPACING] 로 접고 0.01 단위로 반올림한다.
         *
         * @param value 입력 배수
         * @return 범위 안 · 소수 둘째 자리까지의 배수
         */
        fun normalizeLineSpacing(value: Float): Float = (value.coerceIn(MIN_LINE_SPACING, MAX_LINE_SPACING) * 100f).roundToInt() / 100f
    }
}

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
