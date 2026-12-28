package com.starpiece.typen.architecture.sample.beta.adapter.one

import com.starpiece.typen.architecture.sample.beta.adapter.two.TwoAdapter
import com.starpiece.typen.architecture.sample.beta.domain.BetaRecord

/** 어댑터 one 이 어댑터 two 를 쓴다 — 어댑터 규칙의 위반이다. 엔티티 층을 쓰는 것은 괜찮다. */
class OneAdapter(private val two: TwoAdapter) {
    fun record(): BetaRecord = BetaRecord(two.value().raw)
}
