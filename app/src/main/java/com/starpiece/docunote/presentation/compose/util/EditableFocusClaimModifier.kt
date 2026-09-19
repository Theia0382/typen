package com.starpiece.docunote.presentation.compose.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged

/**
 * 편집형 필드의 양보(claim) 신호 — focus 실전이에서만 발화하고, dispose 시 stale claim 을
 * 해제한다(editor Spec §18.2). [onLoseFocus] 는 focus 상실 시 claim 해제 **뒤에** 이어서 부를
 * 후처리다(mm 필드의 값 커밋, HEX 필드는 미사용).
 *
 * 두 일을 한 `FocusEventModifierNode` 안에 두는 것이 계약이다 — 노드를 둘로 쪼개면 Compose 의
 * focus event 전파 순서에 claim 해제와 커밋의 선후가 맡겨진다. 이 함수는 claim 발화
 * 관용구(실 전이에서만 토글 + dispose 시 stale claim 해제)의 단일 진실 공급원이며, mm 필드와
 * HEX 필드가 복제 없이 공유한다.
 */
@Composable
internal fun Modifier.editableFocusClaim(
    onFocusClaimChanged: (Boolean) -> Unit,
    onLoseFocus: (() -> Unit)? = null,
): Modifier {
    var claiming by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { if (claiming) onFocusClaimChanged(false) } }
    return onFocusChanged { state ->
        if (state.isFocused != claiming) {
            claiming = state.isFocused
            onFocusClaimChanged(state.isFocused)
        }
        if (!state.isFocused) onLoseFocus?.invoke()
    }
}
