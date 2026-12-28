package com.starpiece.typen.architecture.sample.beta

/** 루트에 둔, 함수를 가진 object — 루트 내용 규칙의 위반이고, 부르면 전역 객체 규칙의 위반이다. */
object BetaTools {
    const val LIMIT = 5

    fun twice(value: Int): Int = value * 2

    /** object 안의 중첩 타입 — 쓰는 것은 object 를 부르는 것이 아니다. */
    data class Range(val max: Int)
}
