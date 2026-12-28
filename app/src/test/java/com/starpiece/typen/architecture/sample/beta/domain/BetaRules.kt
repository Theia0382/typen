package com.starpiece.typen.architecture.sample.beta.domain

import com.starpiece.typen.architecture.sample.beta.adapter.two.TwoAdapter

/** 엔티티 층이 어댑터를 쓴다 — 층 규칙의 위반이다. */
class BetaRules(private val adapter: TwoAdapter) {
    fun current(): Int = adapter.value().raw
}
