package com.starpiece.typen.architecture.sample.beta

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable

/** 루트에 둔 Composable — 루트에는 데이터와 인터페이스만 두므로 루트 내용 규칙의 위반이다. */
@Composable
fun BetaBadge(count: Int) {
    BasicText(count.toString())
}
