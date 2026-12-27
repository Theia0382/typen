package com.starpiece.typen.presentation.compose.screens.input

import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import com.starpiece.typen.BuildConfig
import com.starpiece.typen.domain.layout.model.PointPx
import com.starpiece.typen.platform.logging.android.AndroidLogger
import com.starpiece.typen.presentation.compose.util.isSystemPointerCancel
import com.starpiece.typen.presentation.gesture.GestureAction
import com.starpiece.typen.presentation.gesture.GestureContext
import com.starpiece.typen.presentation.gesture.GestureEngine
import com.starpiece.typen.presentation.gesture.GestureEvent
import com.starpiece.typen.presentation.gesture.GestureState
import com.starpiece.typen.presentation.gesture.PumpPhase
import com.starpiece.typen.presentation.gesture.shouldExitPump
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 단일 입력 펌프 — `awaitPointerEvent` → [GestureEvent] 생성 → [GestureEngine.process] →
 * [GestureActionRouter.execute] → 상태 갱신. [GestureState.Idle] 도달 시 종료.
 *
 * 좌표 변환(Compose `Offset` → [PointPx])과 손가락 개수 분기(다중 포인터 셈법 `PointerTally.kt`)는 어댑터
 * 디테일이다. 입력 어휘 [GestureEvent.MultiFingerMove] 자체는 손가락 수로 명명되지만, 엔진이 산출하는
 * `ViewportTransform` 은 배율·이동·중심만 담아 몇 손가락에서 왔는지를 싣지 않는다 — 출력에서만
 * 입력-소스 중립이 성립한다. [GestureState.ZoomPan] 에서 조기 종료하지 않는다 — 세는 Touch 포인터가 1개 이하로 줄면
 * [classifyGestureEvent] 가 [GestureEvent.PointerMove] 로 분류해 무시되고, 남은 포인터가 0 이 되어야(눌린 Touch
 * 포인터도, 눌린 추적 포인터도 없다) [GestureEvent.PointerUp] 이 들어와 엔진이 [GestureState.Idle] 로 종료한다.
 *
 * # long-press deadline 생명주기 — [phase]
 *
 * long-press 절대 deadline([withTimeoutOrNull])은 [GestureState.SingleTouch] *잔류* 구간에만 적용되어야
 * 한다. SingleTouch 를 떠난 뒤(drag → pan / element 조작 / pinch zoom)의 펌프는 deadline 밖에서
 * 진행해야 하며, 그렇지 않으면 deadline(Android 기본 ~400ms)을 넘기는 일상적 drag / pan / zoom 이
 * deadline 으로 강제 취소되고 stale long-press 가 발화한다.
 *
 * [phase] 가 [PumpPhase.FirstDeadlineBounded] 이면 펌프는 상태가 [GestureState.SingleTouch] 가 아니게
 * 되는 즉시(또는 [GestureState.Idle] 도달 시) 반환한다 — 이 펌프만 deadline 으로 감싸고, 반환된 비-Idle
 * 상태는 호출자가 deadline 밖 둘째 펌프([PumpPhase.SecondUnbounded])로 이어 종료([GestureState.Idle])
 * 시킨다. [PumpPhase.SecondUnbounded] 이면 [GestureState.Idle] 도달 시에만 반환한다(drag / pan / zoom
 * 전담). 종료조건 자체는 [shouldExitPump] 가 SSoT 로 판정한다.
 *
 * # 다음 프레임을 정하는 순서
 *
 * 1. **이미 받은 프레임**([firstEvent]) — 첫 반복이 기다리지 않고 분류한다
 * 2. **선택 드래그의 중단**([SelectionDragSignal.takeAbort]) — 새 이벤트를 기다리지 않고 [GestureEvent.Cancel] 을 넣는다. 취소를
 *    이렇게 넣는 자리는 여기뿐이다
 * 3. **가장자리 자동 스크롤**([SelectionDragSignal.edgeTickPointer]) — 실 이벤트를 [TextSelectionEdgeScroll.TICK_MS] 까지만 기다리고,
 *    오지 않으면 직전 포인터 위치의 [GestureEvent.PointerMove] 를 다시 넣는다. 엔진이 [GestureAction.SelectionDragTo] 를 내므로
 *    멈춘 손가락에서도 같은 실행 경로가 돈다 — 어댑터는 이벤트만 넣고 액션을 만들지 않는다. 이 시간은 깨어나는 상한일 뿐이고
 *    스크롤 거리는 실제 경과로 정한다
 * 4. 그 밖에는 기다린다
 *
 * 2 와 3 은 새 포인터 change 가 없으므로 드래그의 직전 change([GestureSession.lastDragChange])로 실행한다.
 *
 * @param phase [PumpPhase.FirstDeadlineBounded] 면 SingleTouch 이탈 즉시 반환(deadline 으로 감쌀 첫 펌프),
 *   [PumpPhase.SecondUnbounded] 면 [GestureState.Idle] 까지 진행(deadline 밖 둘째 펌프).
 * @param trackedId 이 gesture 의 추적 포인터(첫 down) — 분류가 위치 · 필압 · 손 뗌을 이 포인터에서 읽는다.
 * @param firstEvent 이미 받은 프레임(그리기 경로 핸드오프 · 첫 프레임 동시 두 손가락). null 이면 기다린다.
 * @return 종료 시점 상태. [phase] 가 [PumpPhase.FirstDeadlineBounded] 인 첫 펌프가 SingleTouch 에 머문 채
 *   타임아웃되면 호출자([withTimeoutOrNull])가 null 을 받고 long-press 를 발화한다. SingleTouch 이탈로
 *   반환되면 비-Idle 상태이며, 그 외 정상 종료는 [GestureState.Idle] 이다.
 */
internal suspend fun AwaitPointerEventScope.pumpLoop(
    initial: GestureState,
    engine: GestureEngine,
    ctx: GestureContext,
    router: GestureActionRouter,
    session: GestureSession,
    trackedId: PointerId,
    phase: PumpPhase,
    firstEvent: PointerEvent?
): GestureState {
    val drag: SelectionDragSignal = session.selectionDrag
    var state = initial
    var pending = firstEvent
    while (true) {
        val received = pending
        pending = null
        val lastDragChange = session.lastDragChange

        val event: PointerEvent?
        val change: PointerInputChange
        val gestureEvent: GestureEvent
        if (received == null && drag.takeAbort()) {
            // 중단은 드래그 프레임이 세우므로 직전 change 가 반드시 있다.
            change = lastDragChange ?: continue
            event = null
            gestureEvent = GestureEvent.Cancel
        } else {
            val tickPointer = if (received == null && lastDragChange != null) edgeTickPointer(state, drag) else null
            val awaited = received ?: if (tickPointer != null) {
                withTimeoutOrNull(TextSelectionEdgeScroll.TICK_MS) { awaitPointerEvent(PointerEventPass.Main) }
            } else {
                awaitPointerEvent(PointerEventPass.Main)
            }
            if (awaited != null) {
                val classified = classifyGestureEvent(awaited, trackedId)
                change = classified.first
                event = awaited
                gestureEvent = classified.second
            } else {
                // 시한을 둔 대기만 null 을 낸다 — tick 이다.
                change = checkNotNull(lastDragChange)
                event = null
                gestureEvent = GestureEvent.PointerMove(checkNotNull(tickPointer))
            }
        }

        if (BuildConfig.DEBUG && event != null && gestureEvent is GestureEvent.Cancel) {
            // 실 이벤트가 취소로 분류된 프레임 = 시스템 터치 취소(선택 드래그 중단의 합성 Cancel 은 event == null).
            AndroidLogger.debug(INPUT_LOG_TAG, "classify system cancel state=${state::class.simpleName}")
        }
        val transition = engine.process(state, gestureEvent, ctx)
        router.execute(transition.actions, ActionFrame(change, event, trackedId), ctx, session)
        state = transition.newState

        if (shouldExitPump(state, phase)) {
            return state
        }
    }
}

/**
 * 가장자리 자동 스크롤로 다시 넣을 포인터 위치 — 선택 드래그 상태에서만 낸다. 드래그가 두 번째 손가락으로 끝나도 무장과 마지막 위치는
 * gesture 에 남으므로, 상태를 함께 보지 않으면 핀치 줌 중에도 tick 이 돈다.
 */
internal fun edgeTickPointer(state: GestureState, drag: SelectionDragSignal): PointPx? =
    if (state is GestureState.SelectionDragging) drag.edgeTickPointer() else null

/**
 * 실 포인터 이벤트를 [GestureEvent] 로 분류하는 공용 산식 — 정상 펌프 프레임과 가장자리 tick
 * race 중 실 이벤트가 도착한 프레임이 이 함수 하나를 공유한다(DRY, 두 경로가 같은 규칙으로
 * 분류돼야 한다).
 *
 * 시스템 터치 취소([isSystemPointerCancel] — 모든 포인터가 떨어졌고 그 떨어짐이 이미 소비됨)는 손 뗌보다
 * 먼저 [GestureEvent.Cancel] 로 분류한다 — 엔진의 취소 전이가 진행 중 조작을 확정 대신 끝낸다(배치 끌기는
 * 고스트만 거둠, element 변형은 원복, tap 대기는 무동작). 손 뗌으로 분류하면 시스템이 끊은 조작이 그
 * 자리에서 확정된다. 이 노드는 hit 경로의 맨 아래(자식 없음)이고 상위 노드에 pointer input 이 없으며 Main
 * pass 에서 받으므로, 실제 손 뗌의 떨어짐을 이 판정보다 먼저 소비하는 노드가 없다 — 그래서 소비 표지로
 * 취소를 가를 수 있다.
 *
 * 그 밖은 다중 포인터 셈법(`PointerTally.kt`)으로 가른다 — 세는 Touch 포인터([countedTouchCount] — 추적 포인터가
 * 스타일러스 · 지우개 입력으로 눌린 동안은 0)가 2개 이상이면
 * [GestureEvent.MultiFingerMove](배율 · 이동 · 중심은 Touch 포인터만으로), 남은 포인터가 0 이면(눌린 Touch 포인터도,
 * 눌린 추적 포인터도 없다) [GestureEvent.PointerUp], 그 밖은 [GestureEvent.PointerMove]. 위치는 추적 포인터
 * [trackedId] 에서 읽고, 돌려주는 change 도 추적 포인터의 것이다. 손가락 조작 중 닿은 스타일러스는 Touch 가 아니라 세지
 * 않고, 스타일러스 · 지우개 입력이 추적이면 그것이 눌린 동안 닿은 손가락도 세지 않는다(배치 모드 스타일러스 끌기 · 그리기 시작
 * 게이트를 못 넘은 스타일러스의 잔여 대기 포함 — 마우스 추적 중 손가락은 센다). 배치 모드의 스타일러스 · 마우스 끌기는 그
 * 포인터가 눌려 있는 동안 손 뗌이 아니다.
 */
internal fun classifyGestureEvent(
    awaited: PointerEvent,
    trackedId: PointerId
): Pair<PointerInputChange, GestureEvent> {
    val change = awaited.trackedChange(trackedId)
    val gestureEvent = when {
        awaited.isSystemPointerCancel() -> GestureEvent.Cancel
        awaited.countedTouchCount(trackedId) >= 2 -> {
            val touches = awaited.touchPointersOnly()
            GestureEvent.MultiFingerMove(
                centroid = touches.calculateCentroid(useCurrent = true).toPointPx(),
                zoomChange = touches.calculateZoom(),
                panChange = touches.calculatePan().toPointPx()
            )
        }
        awaited.remainingPointerCount(trackedId) == 0 -> GestureEvent.PointerUp(change.position.toPointPx())
        else -> GestureEvent.PointerMove(change.position.toPointPx())
    }
    return change to gestureEvent
}
