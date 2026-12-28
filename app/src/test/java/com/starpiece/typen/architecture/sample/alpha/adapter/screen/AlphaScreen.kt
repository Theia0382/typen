package com.starpiece.typen.architecture.sample.alpha.adapter.screen

import androidx.compose.runtime.Composable
import com.starpiece.typen.architecture.sample.beta.BetaDefault
import com.starpiece.typen.architecture.sample.beta.BetaPort
import com.starpiece.typen.architecture.sample.beta.BetaTools
import org.koin.compose.koinInject

/** 화면이 DI 컨테이너를 부르고, 함수를 가진 object(BetaTools · 위임한 BetaDefault)를 쓴다. Composable 은 불러도 된다. */
@Composable
fun AlphaScreen(fallback: BetaPort) {
    val port: BetaPort = koinInject()
    AlphaBadge(BetaTools.twice(port.value().raw))
    val other: BetaPort = BetaDefault
    AlphaBadge(other.value().raw + fallback.value().raw)
}
