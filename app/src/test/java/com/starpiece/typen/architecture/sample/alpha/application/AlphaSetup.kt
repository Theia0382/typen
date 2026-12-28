package com.starpiece.typen.architecture.sample.alpha.application

import com.starpiece.typen.architecture.sample.alpha.di.AlphaWiring

/** 유스케이스 층이 모듈의 di 를 쓴다 — di 는 가장 바깥 층이라 층 규칙의 위반이다. */
class AlphaSetup(private val wiring: AlphaWiring) {
    fun seed(): Int = wiring.seed()
}
