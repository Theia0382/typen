package com.starpiece.typen.presentation.compose.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import com.starpiece.typen.core.ui.util.isSystemPointerCancel

/**
 * 끌기 컨트롤 **바깥**에서 포인터 제스처의 끝을 관찰해, 컨트롤의 끝 콜백이 시스템 터치 취소로 온 것인지 가르는
 * 래치 — 이벤트를 소비하지 않는다.
 *
 * Material3 `Slider` 처럼 끌기 끝과 취소를 같은 콜백(`onValueChangeFinished`)으로 알리는 컨트롤에서, 그
 * 콜백이 [takeCancelled] 로 "이번 끝이 시스템 취소인가" 를 읽어 커밋을 건너뛰게 한다.
 *
 * # 판별 — 배달 순서에 기대지 않는다
 *
 * [modifier] 를 컨트롤의 `modifier` 인자 맨 앞에 붙이면 컨트롤 내부의 누르기 · 끌기 노드보다 바깥 노드가 된다.
 *
 * - **실제 손 뗌**: 플랫폼 이벤트는 Initial pass 에서 바깥 노드부터 배달되므로, 이 관찰자가 "모든 포인터가
 *   떨어짐" 을 컨트롤보다 먼저 보고 제스처를 끝낸다. 그 뒤에 오는 끝 콜백은 제스처 밖에서 온다 → 커밋.
 * - **시스템 취소**: Compose 는 취소를 hit 경로의 자식 노드부터 배달한다. 컨트롤의 끝 콜백이 이 관찰자보다
 *   먼저 오면 그 콜백은 "아직 진행 중인 제스처" 안에서 온다 → 취소. 끝 콜백이 이 관찰자보다 늦게 오면
 *   관찰자가 먼저 본 취소([isSystemPointerCancel])가 표시를 남긴다 → 취소. 어느 순서든 커밋하지 않는다.
 * - **포인터 없는 끝**(접근성 `SetProgress` 등): 진행 중 제스처도 취소 표시도 없다 → 커밋.
 *
 * 결선 지점의 실노드 테스트("끌기 → 취소 → 커밋 0" 과 "끌기 → 손 뗌 → 커밋 1")는 그 실행 환경에서 나오는 한
 * 배달 순서만 지난다. 두 순서 각각의 판별은 래치 단독 테스트가 끝 콜백 시점(관찰자가 취소를 보기 전 · 본 뒤)을
 * 직접 골라 고정한다.
 *
 * # 남는 경로
 *
 * 끌지 않고 누르기만 한 제스처가 취소되면 컨트롤은 끝 콜백을 부르지 않고, 관찰자는 진행 중 제스처에서 취소를
 * 보아 표시를 남긴다. 표시는 다음 누름에서 지워지므로, 그 사이에 오는 포인터 없는 끝(접근성 조작 등) 한 번이
 * 커밋 없이 끝날 수 있다.
 *
 * 취소 판정은 [isSystemPointerCancel] 하나만 쓴다.
 */
@Stable
internal class SystemPointerCancelLatch {

    /** 관찰자가 본 포인터 제스처가 아직 끝나지 않았다(누른 뒤 손 뗌 · 취소를 보기 전). */
    private var gestureInProgress = false

    /** 관찰자가 시스템 취소를 끝 콜백보다 먼저 봤다 — 뒤이은 끝 콜백 한 번을 취소로 본다. */
    private var cancelSeen = false

    /** 진행 중 제스처 안에서 끝 콜백이 이미 취소로 처리됐다 — 뒤이어 관찰자가 볼 취소는 표시를 남기지 않는다. */
    private var cancelConsumedEarly = false

    /** 컨트롤의 `modifier` 인자 맨 앞에 붙인다. */
    val modifier: Modifier = Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                when {
                    event.changes.any { it.changedToDownIgnoreConsumed() } -> {
                        gestureInProgress = true
                        cancelSeen = false
                        cancelConsumedEarly = false
                    }
                    event.isSystemPointerCancel() -> {
                        if (gestureInProgress && !cancelConsumedEarly) cancelSeen = true
                        gestureInProgress = false
                        cancelConsumedEarly = false
                    }
                    event.changes.all { !it.pressed } -> gestureInProgress = false
                }
            }
        }
    }

    /**
     * 컨트롤의 끝 콜백에서 부른다 — 이번 끝이 시스템 취소면 true(커밋을 건너뛴다).
     */
    fun takeCancelled(): Boolean {
        if (gestureInProgress) {
            // 관찰자가 손 뗌을 보기 전에 끝났다 = 자식부터 배달된 시스템 취소.
            cancelConsumedEarly = true
            return true
        }
        return cancelSeen.also { cancelSeen = false }
    }
}

/** 컴포지션에 묶인 [SystemPointerCancelLatch] 하나를 돌려준다. */
@Composable
internal fun rememberSystemPointerCancelLatch(): SystemPointerCancelLatch = remember { SystemPointerCancelLatch() }
