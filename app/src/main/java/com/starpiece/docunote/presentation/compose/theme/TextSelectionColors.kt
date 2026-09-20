package com.starpiece.docunote.presentation.compose.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * 텍스트 선택 하이라이트·핸들의 색상 토큰 — [MaterialTheme.colorScheme] 의 `primary` 역할을
 * 밑절로 한 단일 정의처.
 *
 * 선택 하이라이트(`SelectionLayer`)와 선택 핸들(`SelectionHandleLayer`)이 이 객체 하나만을
 * 색 원천으로 삼는다 — 어느 소비자도 `primary` 나 alpha 값을 직접 인라인하지 않는다.
 */
internal object TextSelectionColors {
    /** 선택 하이라이트 사각형의 alpha. */
    const val HIGHLIGHT_ALPHA: Float = 0.35f

    /** 선택 하이라이트 색 — `primary` 를 [HIGHLIGHT_ALPHA] 로 반투명화. */
    @Composable
    fun highlight(): Color = MaterialTheme.colorScheme.primary.copy(alpha = HIGHLIGHT_ALPHA)

    /** 선택 핸들 색 — 불투명 `primary`. */
    @Composable
    fun handle(): Color = MaterialTheme.colorScheme.primary
}
