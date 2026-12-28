package com.starpiece.typen.architecture.sample.alpha.domain

import com.starpiece.typen.architecture.sample.beta.BetaValue

/** 다른 파일의 최상위 함수 · 확장 함수 · 계산하는 속성을 부른다. 상수(ORIGIN · STEP)는 괜찮다. */
class AlphaCalc {
    fun run(value: BetaValue): Int = double(1) + 2.triple() + 4.half + scaled(value) + ORIGIN + STEP
}
