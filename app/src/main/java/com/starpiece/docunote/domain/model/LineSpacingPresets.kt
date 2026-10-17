package com.starpiece.docunote.domain.model

import kotlin.math.roundToInt

/**
 * 문단 줄 간격 배수의 프리셋 · 범위 — 줄 간격 값의 단일 정의.
 *
 * 줄 간격은 [com.starpiece.docunote.domain.document.model.ParagraphFormat.lineSpacing] 의 배수다
 * (1.0 = 글자 높이 그대로). 툴바의 줄 간격 콤보가 [values] 를 메뉴로 보이고, 직접 입력값은
 * [normalize] 로 [MIN] ~ [MAX] 범위 · 0.01 단위로 접는다. 줄바꿈기도 [MIN] 을 배수 하한으로 쓴다.
 */
object LineSpacingPresets {

    /** 줄 간격 콤보 메뉴의 프리셋 (배수, 오름차순). */
    val values: List<Float> = listOf(1.0f, 1.15f, 1.5f, 2.0f, 2.5f, 3.0f)

    /** 기본 줄 간격 (배수) — [com.starpiece.docunote.domain.document.model.ParagraphFormat.lineSpacing] 의 기본값. */
    const val DEFAULT: Float = 1.0f

    /** 줄 간격 배수 하한 — 이보다 작은 값은 줄바꿈기가 이 값으로 계산하고, 직접 입력은 이 값으로 접는다. */
    const val MIN: Float = 0.5f

    /** 직접 입력 줄 간격 배수 상한. */
    const val MAX: Float = 5.0f

    /**
     * 직접 입력 배수를 [MIN] ~ [MAX] 로 접고 0.01 단위로 반올림한다.
     *
     * @param value 입력 배수
     * @return 범위 안 · 소수 둘째 자리까지의 배수
     */
    fun normalize(value: Float): Float = (value.coerceIn(MIN, MAX) * 100f).roundToInt() / 100f
}
