package com.starpiece.typen.architecture.sample.alpha.adapter.screen

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable

/** 다른 파일이 불러도 되는 Composable. */
@Composable
fun AlphaBadge(count: Int) {
    BasicText(count.toString())
}
