package com.starpiece.docunote.presentation.compose.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** 모드 안내 배너. */
@Composable
internal fun ModeHintBanner(
    message: String,
    cancelLabel: String,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
}

/** [ModeHintBanner] 의 테스트 태그. */
internal object ModeHintBannerTestTags {
    const val BANNER = "modeHintBanner"
    const val CANCEL = "modeHintBannerCancel"
}
