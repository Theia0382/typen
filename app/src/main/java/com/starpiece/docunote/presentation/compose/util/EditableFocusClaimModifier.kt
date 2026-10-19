package com.starpiece.docunote.presentation.compose.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged

/**
 * 양보(claim) 신호를 내는 두 관용구의 단일 진실 공급원이다 —
 * [editableFocusClaim](focus 실전이형, 여백·용지 mm 필드 · HOME 탭 줄 간격 칸)과 [EditableFocusClaimHold](컴포지션
 * 수명형, 별도 focus 창 — 색상 팔레트 모달 창 · 수식 편집 패널 창).
 *
 * [editableFocusClaim] 은 편집형 필드의 양보 신호다 — focus 실전이에서만 발화하고, dispose 시
 * stale claim 을 해제한다. [onLoseFocus] 는 focus 상실 시 claim 해제 **뒤에** 이어서 부를
 * 후처리다(mm 필드 · 줄 간격 칸의 값 커밋).
 *
 * 두 일을 한 `FocusEventModifierNode` 안에 두는 것이 계약이다 — 노드를 둘로 쪼개면 Compose 의
 * focus event 전파 순서에 claim 해제와 커밋의 선후가 맡겨진다.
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

/**
 * 편집형 필드가 아닌 생산자의 양보(claim) 신호 — 이 컴포저블이 컴포지션에 존재하는 동안 내내
 * 양보 1을 쥔다(진입 시 획득, 이탈 시 해제). [editableFocusClaim] 이 focus 실전이에서만
 * 토글하는 것과 달리 **컴포지션 수명**으로 발화한다 — 별도 focus 창(전체 창 팝업)은 활동 창의
 * Compose focus 트리 밖에 있어 활동 창의 focus 실전이로는 열림·닫힘을 알릴 수 없기 때문이다.
 *
 * 양보 신호를 받는 편집 화면은 양보가 걸린 동안 문서 IME 세션을 끝내되 텍스트 선택은 보존하고
 * (그 표면에서 고른 서식의 적용 대상), 양보가 모두 풀리면 그 선택을 접는다. 이탈 시 해제는
 * 마지막 컴포지션이 넘긴 콜백으로 간다(최신 참조 유지).
 */
@Composable
internal fun EditableFocusClaimHold(onFocusClaimChanged: (Boolean) -> Unit) {
    val currentOnFocusClaimChanged = rememberUpdatedState(onFocusClaimChanged)
    DisposableEffect(Unit) {
        currentOnFocusClaimChanged.value(true)
        onDispose { currentOnFocusClaimChanged.value(false) }
    }
}
