package com.starpiece.typen.architecture.sample.di

import com.starpiece.typen.architecture.sample.alpha.domain.double
import com.starpiece.typen.architecture.sample.beta.BetaPort
import com.starpiece.typen.architecture.sample.beta.BetaTools
import com.starpiece.typen.architecture.sample.beta.adapter.two.TwoAdapter
import com.starpiece.typen.architecture.sample.doc.model.Note
import org.koin.dsl.module

/**
 * 앱의 di — 모듈의 구현을 엮는다. 다른 모듈의 안쪽(TwoAdapter), 함수를 가진 object(BetaTools), 다른 파일의 최상위 함수(double)를
 * 써도 위반이 아니다. 엔티티 규칙에서는 빠지지 않아 Note 를 쓰는 것은 위반이다.
 */
class SampleWiring {
    val module = module { single<BetaPort> { TwoAdapter() } }

    fun seed(): Int = BetaTools.twice(double(1))

    fun title(note: Note): String = note.title
}
