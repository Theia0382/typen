package com.starpiece.docunote.presentation.compose.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController

/**
 * 이 composition 의 수명주기가 RESUMED 일 때만 [action] 을 실행하는 람다를 돌려준다 — 이동 입력의 재진입 가드.
 *
 * NavHost 안 destination 에서 [LocalLifecycleOwner] 는 그 백 스택 항목이다. 이동이 시작되면 나가는 항목은 전환이
 * 끝날 때까지 합성된 채 탭을 받지만 수명주기는 RESUMED 아래로 내려가고, 들어오는 항목은 진입 전환이 끝나야
 * RESUMED 가 된다. 그래서 같은 이동 입력을 연타해도 첫 입력만 실행된다 — 카드 선택 · 새 문서 · Editor 의 위로
 * 이동이 한 번 조작과 같은 결과가 된다. 시간 상수를 쓰지 않는다.
 *
 * 판정은 람다를 부를 때의 상태다. 사용자 입력이 아닌 단일 사건(상태 보유자가 낸 생성 완료 이동 등)에는 쓰지
 * 않는다 — 사건이 수명주기가 내려간 순간에 오면 이동이 버려진다.
 *
 * @param action RESUMED 일 때 실행할 이동
 * @return 판정을 거친 같은 모양의 람다. 인스턴스는 composition 동안 고정이다
 */
@Composable
fun <T> rememberResumedOnly(action: (T) -> Unit): (T) -> Unit {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentAction by rememberUpdatedState(action)
    return remember(lifecycle) {
        { value: T -> if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) currentAction(value) }
    }
}

/**
 * 인자 없는 이동의 [rememberResumedOnly].
 *
 * @param action RESUMED 일 때 실행할 이동
 * @return 판정을 거친 람다. 인스턴스는 composition 동안 고정이다
 */
@Composable
fun rememberResumedOnly(action: () -> Unit): () -> Unit {
    val guarded = rememberResumedOnly<Unit> { action() }
    return remember(guarded) { { guarded(Unit) } }
}

/**
 * 외부 열기로 등재된 항목의 Editor 를 Library 위로 교체해 연다 — 결과 백 스택은 언제나 `[library, editor(itemId)]`
 * 다(ADR-0242). 보던 Editor 는 백 스택에서 빠지며, 그 편집은 화면 이탈 저장이 반영한다.
 *
 * @param itemId 열 Library 항목 id
 */
fun NavController.openEditorReplacingStack(itemId: String) {
    navigate(AppRoutes.editor(itemId)) {
        popUpTo(AppRoutes.LIBRARY)
    }
}
