package com.starpiece.typen.architecture.sample.alpha.adapter.screen

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable

/** 다른 파일이 함수만 가져다 부르면 최상위 함수 규칙의 위반인 Composable. */
@Composable
fun AlphaBadge(count: Int) {
    BasicText(count.toString())
}
