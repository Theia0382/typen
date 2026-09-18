package com.starpiece.docunote.presentation.compose.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * 편집형 양보(claim) 카운터 증감 — 순서 무관 net 보존.
 *
 * 같은 focus 트랜잭션 안에서 필드 A 의 해제와 필드 B 의 획득이 순서 미보장으로 발화해도
 * (예: A→false, B→true 또는 그 역순) 최종 settled 값이 보존된다 — composition 은 과도 상태를
 * 읽지 않고 두 갱신이 모두 적용된 이후의 값만 관측하기 때문이다. 하한 0 은 이중 release 방어
 * (belt — 정상 경로는 호출부의 `claiming` 플래그 대조로 이미 방지된다).
 *
 * @param current 갱신 전 claim 카운터.
 * @param focused 이 전이가 획득(true)인지 해제(false)인지.
 * @return 갱신된 claim 카운터 (0 이상).
 */
internal fun applyEditableFocusClaimDelta(current: Int, focused: Boolean): Int =
    (current + if (focused) 1 else -1).coerceAtLeast(0)

/**
 * 편집형 양보(claim) 카운터 보유 — production 소유 SSoT.
 *
 * write 는 [onClaimChanged] 단 1경로다. Boolean 이 아니라 카운터인 이유는
 * [applyEditableFocusClaimDelta] 의 문서를 참조 — 필드 간 focus 이동이 순서 미보장으로
 * 발화해도 settled 값이 보존되기 위함이다.
 */
@Stable
internal class EditableFocusClaimState {
    var claims: Int by mutableIntStateOf(0)
        private set

    fun onClaimChanged(focused: Boolean) {
        claims = applyEditableFocusClaimDelta(claims, focused)
    }
}

/** [EditableFocusClaimState] 를 composition 에 hoist 한다. */
@Composable
internal fun rememberEditableFocusClaimState(): EditableFocusClaimState =
    remember { EditableFocusClaimState() }
