package com.starpiece.typen.architecture.sample

import androidx.compose.runtime.Composable
import com.starpiece.typen.architecture.sample.alpha.adapter.screen.AlphaScreen
import com.starpiece.typen.architecture.sample.beta.BetaPort
import org.koin.compose.koinInject

/** 진입점 — DI 컨테이너를 불러 화면에 넘긴다. */
@Composable
fun SampleEntry() {
    val port: BetaPort = koinInject()
    AlphaScreen(port)
}
