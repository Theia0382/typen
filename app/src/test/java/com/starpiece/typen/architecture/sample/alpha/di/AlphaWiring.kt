package com.starpiece.typen.architecture.sample.alpha.di

import com.starpiece.typen.architecture.sample.alpha.adapter.screen.AlphaLimits
import com.starpiece.typen.architecture.sample.alpha.domain.double
import com.starpiece.typen.architecture.sample.beta.BetaTools
import com.starpiece.typen.architecture.sample.beta.adapter.one.OneAdapter
import com.starpiece.typen.architecture.sample.beta.adapter.two.TwoAdapter
import org.koin.dsl.module

/**
 * 모듈의 di 는 자기 모듈의 안쪽(AlphaLimits)을 쓸 수 있고, 다른 모듈의 안쪽(OneAdapter · TwoAdapter)은 쓰지 못한다. 함수를 가진
 * object(BetaTools) · 다른 파일의 최상위 함수(double) · DI 컨테이너(Koin)는 써도 된다.
 */
class AlphaWiring {
    val module = module { single { AlphaLimits() } }

    fun limits(): AlphaLimits = AlphaLimits()

    fun adapter(): OneAdapter = OneAdapter(TwoAdapter())

    fun seed(): Int = BetaTools.twice(double(1))
}
