package com.starpiece.typen.architecture.sample.beta

import com.starpiece.typen.architecture.sample.beta.adapter.two.TwoAdapter

/** 구현을 위임한 object — 본문에 fun 이 없어도 함수를 가진 object 다. */
object BetaDefault : BetaPort by TwoAdapter()
