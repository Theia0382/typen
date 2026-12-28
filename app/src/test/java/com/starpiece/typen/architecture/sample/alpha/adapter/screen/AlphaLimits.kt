package com.starpiece.typen.architecture.sample.alpha.adapter.screen

import com.starpiece.typen.architecture.sample.beta.BetaLimits
import com.starpiece.typen.architecture.sample.beta.BetaTools

/** object 의 const val 과 중첩 타입만 쓴다 — 전역 객체 규칙의 위반이 아니다. */
class AlphaLimits {
    fun limit(): Int = BetaTools.LIMIT + BetaLimits.MAX

    fun range(): BetaTools.Range = BetaTools.Range(BetaTools.LIMIT)
}
