package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag

/** 스포이드 카드. */
@Composable
internal fun EyedropperCard(
    snapshot: DocumentColorSnapshot,
    onPicked: (rgb: Int) -> Unit,
    onCancel: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .testTag(EyedropperCardTestTags.CARD)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    onPicked(0)
                }
            }
    )
}

/** [EyedropperCard] 의 테스트 태그. */
internal object EyedropperCardTestTags {
    const val CARD = "eyedropperCard"
    const val LOUPE = "eyedropperLoupe"
}
