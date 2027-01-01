package com.starpiece.typen.typography.adapter.android

/**
 * 정준 DPI advance 카나리아(G6)의 리터럴 원장 — 2차 Investigation §12.1 실기기(API 36) 채록값.
 *
 * [DEVICE] 는 세 글리프('J'·'1'·'가')를 11pt(정준 72 기준 텍스트 크기)로 3 DPI(72/160/280)
 * × 2 등급(LINEAR/DEFAULT)에서 측정한 `getTextWidths`(1~9번째 폭 / 10번째 폭) 와
 * `breakText`(200자 반복에서 대응하는 `maxWidthPx` 안에 들어가는 글자 수) 값이다.
 * 허용 오차는 [TOLERANCE] = 1/256 px.
 *
 * **기기값 — 고정, 덮어쓰기 금지.** [CanonicalDpiAdvanceNativeTwinTest] 가 이 값을 NATIVE
 * (Robolectric) 호스트에서 재현하는지 확인한다 — `LINEAR@72`(텍스트 크기 정확히 11.0px, FreeType
 * 26.6 고정소수점 표현이 정확해 순수 정수 산술이 되는 유일한 조합)만 FreeType/HarfBuzz 세대와
 * 무관하게 항상 일치할 것이 보장된다(R3). 그 외 행에서 호스트가 다른 값을 내면 [DEVICE] 를 고치지
 * 않고 [hostObserved] 에 그 값을 추가해 원장을 보존한 채 대조 기준을 갈아 끼운다.
 */
internal object CanonicalDpiAdvanceLiterals {

    /** Paint 텍스트 플래그 등급 — [PaintPoolRole] 과 별개로, 원장은 두 등급만 구분한다. */
    enum class Grade { LINEAR, DEFAULT }

    enum class Glyph(val char: Char) { J('J'), ONE('1'), GA('가') }

    /** 정준 DPI 72 기준 텍스트 크기(px) = 11pt × dpi/72. */
    val TEXT_SIZE_PX: Map<Int, Float> = mapOf(72 to 11.0f, 160 to 24.4444f, 280 to 42.7778f)

    /** `breakText` 대조에 쓰는 200자 반복의 최대 폭(px) — 원 spike 의 `maxWidthPx`. */
    val MAX_WIDTH_PX: Map<Int, Float> = mapOf(72 to 368.5039f, 160 to 818.8976f, 280 to 1433.0709f)

    /** `getTextWidths` 10회 반복 중 1~9번째 폭과 10번째 폭, `breakText` 글자 수 1행. */
    data class TextWidthsRow(val first9: Float, val tenth: Float, val breakTextCount: Int)

    private fun uniform(value: Float, breakTextCount: Int) = TextWidthsRow(value, value, breakTextCount)

    data class Key(val grade: Grade, val dpi: Int, val glyph: Glyph)

    /** 허용 오차 — 1/256 px. */
    const val TOLERANCE: Float = 1f / 256f

    val DEVICE: Map<Key, TextWidthsRow> = mapOf(
        Key(Grade.LINEAR, 72, Glyph.J) to TextWidthsRow(5.3867f, 5.8828f, 68),
        Key(Grade.LINEAR, 72, Glyph.ONE) to uniform(6.1016f, 60),
        Key(Grade.LINEAR, 72, Glyph.GA) to uniform(10.1172f, 36),

        Key(Grade.LINEAR, 160, Glyph.J) to TextWidthsRow(11.9688f, 13.0703f, 68),
        Key(Grade.LINEAR, 160, Glyph.ONE) to uniform(13.5625f, 60),
        Key(Grade.LINEAR, 160, Glyph.GA) to uniform(22.4805f, 36),

        Key(Grade.LINEAR, 280, Glyph.J) to TextWidthsRow(20.9531f, 22.8789f, 68),
        Key(Grade.LINEAR, 280, Glyph.ONE) to uniform(23.7344f, 60),
        Key(Grade.LINEAR, 280, Glyph.GA) to uniform(39.3438f, 36),

        Key(Grade.DEFAULT, 72, Glyph.J) to TextWidthsRow(5.5039f, 6.0000f, 66),
        Key(Grade.DEFAULT, 72, Glyph.ONE) to uniform(6.0000f, 61),
        Key(Grade.DEFAULT, 72, Glyph.GA) to uniform(10.0000f, 36),

        Key(Grade.DEFAULT, 160, Glyph.J) to TextWidthsRow(11.9219f, 13.0000f, 68),
        Key(Grade.DEFAULT, 160, Glyph.ONE) to uniform(13.0000f, 62),
        Key(Grade.DEFAULT, 160, Glyph.GA) to uniform(22.0000f, 37),

        Key(Grade.DEFAULT, 280, Glyph.J) to TextWidthsRow(20.1094f, 22.0000f, 71),
        Key(Grade.DEFAULT, 280, Glyph.ONE) to uniform(23.0000f, 62),
        Key(Grade.DEFAULT, 280, Glyph.GA) to uniform(39.0000f, 36)
    )

    /** `fontMetrics` ascent/descent — T(텍스트 크기 px) 배수, 3 DPI·전 등급 공통. */
    const val ASCENT_PER_T: Float = -1.16f
    const val DESCENT_PER_T: Float = 0.288f

    /**
     * `measureText("1")` @ LINEAR·72 — Java 층 `Math.ceil` 이 한 번 더 올림한 값. [DEVICE] 의
     * `Key(LINEAR, 72, ONE).first9`(비올림 `getRunAdvance`, 6.1016) 와의 차이가 P13(측정을
     * `getRunAdvance` 로 교체한 근거)을 봉인한다.
     */
    const val MEASURE_TEXT_ONE_LINEAR_72_CEIL: Float = 7.0f

    /**
     * NATIVE(Robolectric) 호스트가 [DEVICE] 와 다른 값을 낼 때만 채우는 관측 열. [DEVICE] 는
     * 절대 덮어쓰지 않는다 — 불일치는 여기 추가하고 이 KDoc 에 그 사실을 남긴다.
     *
     * NATIVE 호스트 관측: `DEFAULT@160` 의 'J' widths[0] 한 값만 [TOLERANCE] 를 벗어난다 —
     * 기기값 11.9219 대 호스트 11.917969(차 0.003931px). 이 차는 FreeType 26.6 고정소수점의
     * 정확히 한 눈금(호스트 3051/256 = 11.91796875 대 기기 3052/256 = 11.921875, 1/256 =
     * 0.00390625px) 에 기기 원장의 4자리 반올림 잔차(0.000025px) 가 더해진 값이라 [TOLERANCE]
     * (1/256px) 를 근소하게 넘는다 — 원장 리터럴 정밀도의 산물이며 허용 오차는 넓히지 않는다.
     * 그 행의 widths[9]=13.0·breakText=68 과 나머지 17행(51값)은 전부 [DEVICE] 와 일치한다 —
     * hinting 이 관여하는 비-`LINEAR@72` 행이라 FreeType 세대 차가 있을 수 있다는 R3/R-8 의
     * 예상 그대로다.
     */
    val hostObserved: Map<Key, TextWidthsRow> = mapOf(
        Key(Grade.DEFAULT, 160, Glyph.J) to TextWidthsRow(11.917969f, 13.0000f, 68)
    )
}
