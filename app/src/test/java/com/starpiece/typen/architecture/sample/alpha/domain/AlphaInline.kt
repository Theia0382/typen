package com.starpiece.typen.architecture.sample.alpha.domain

/** 공개 최상위 인라인 함수 — 부르는 쪽에 호출이 남지 않으므로 선언 자체가 최상위 함수 규칙의 위반이다. */
inline fun doubledInline(value: Int): Int = value * 2

/** 접근자가 인라인인 공개 확장 속성도 같다. */
inline val Int.halfInline: Int get() = this / 2

/** 파일 안에서만 쓰는 인라인 함수는 괜찮다. */
private inline fun tripledInline(value: Int): Int = value * 3

/** 같은 파일 안에서 부른다. */
class AlphaInlineUser {
    fun run(): Int = tripledInline(1) + doubledInline(2) + 3.halfInline
}
