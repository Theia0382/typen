package com.starpiece.typen.architecture.sample.alpha.adapter.screen

import androidx.compose.runtime.Composable
import com.starpiece.typen.architecture.sample.beta.BetaDefault
import com.starpiece.typen.architecture.sample.beta.BetaPort
import com.starpiece.typen.architecture.sample.beta.BetaTools
import org.koin.compose.koinInject

/**
 * 화면이 DI 컨테이너를 부르고, 함수를 가진 object(BetaTools · 위임한 BetaDefault)를 쓰고, 다른 파일의 Composable(AlphaBadge)을
 * 함수만 가져다 부른다. 같은 파일의 private Composable(AlphaFrame)을 부르는 것은 괜찮다.
 */
@Composable
fun AlphaScreen(fallback: BetaPort) {
    val port: BetaPort = koinInject()
    AlphaBadge(BetaTools.twice(port.value().raw))
    val other: BetaPort = BetaDefault
    AlphaFrame(other.value().raw + fallback.value().raw)
}

@Composable
private fun AlphaFrame(count: Int) {
    AlphaBadge(count)
}
