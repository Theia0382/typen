package com.starpiece.typen.architecture.sample.alpha.domain

import com.starpiece.typen.architecture.sample.beta.BetaValue

/** 다른 파일이 부르면 최상위 함수 규칙의 위반이다. */
fun double(value: Int): Int = value * 2

/** 확장 함수도 같다. */
fun Int.triple(): Int = this * 3

/** 계산하는 확장 속성도 같다. */
val Int.half: Int get() = this / 2

/** 값 타입 인자(이름에 해시가 붙는다)와 기본 인자($default)를 가진 함수. */
fun scaled(value: BetaValue, factor: Int = 2): Int = value.raw * factor

/** 최상위 상수 — 함수가 아니다. */
val ORIGIN = 0

/** 컴파일하면 값으로 박히는 상수. */
const val STEP = 9

private fun local(): Int = double(1)

/** 같은 파일 안에서 부르는 것은 괜찮다. */
class AlphaSameFile {
    fun run(): Int = local() + 1.triple()
}
