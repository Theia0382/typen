package com.starpiece.typen.architecture.sample.beta.adapter.two

import com.starpiece.typen.architecture.sample.beta.BetaPort
import com.starpiece.typen.architecture.sample.beta.BetaValue

/** 어댑터 two — 같은 어댑터의 TwoFormat 을 쓴다. */
class TwoAdapter : BetaPort {
    override fun value(): BetaValue = BetaValue(TwoFormat().base())
}
