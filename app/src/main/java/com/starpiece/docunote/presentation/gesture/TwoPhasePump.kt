package com.starpiece.docunote.presentation.gesture

/**
 * 시뮬레이터 입력 토큰 — 합성 완료된 [GestureEvent] 또는 어댑터 wall-clock deadline 경과 신호.
 *
 * 어댑터(`EditorInputLayer`)의 `classifyPumpEvent` 가 Compose 포인터를 [GestureEvent] 로 합성하는
 * 단계는 androidx 확장(`calculateCentroid`/`Zoom`/`Pan`/`toPointPx`) 혼재로 본 추출 범위 밖이다 —
 * 시뮬레이터는 *합성 완료된* 토큰을 받아 2-펌프 인계만 순수 결정한다.
 */
sealed interface PumpToken {

    /** 합성 완료된 입력 이벤트. */
    data class Event(val event: GestureEvent) : PumpToken

    /**
     * 어댑터 wall-clock deadline 경과 — 시뮬레이터가 `Timeout(LONG_PRESS, pos = downPos)` 로 사상한다.
     *
     * 어댑터 `withTimeoutOrNull(longPressTimeoutMillis)` 의 null 분기에 대응하며,
     * first-pump 의 `SingleTouch.downPos` 를 `Timeout.pos` 로 사상한다(호출자 누출 없음).
     */
    data object Deadline : PumpToken
}

/** [simulateTwoPhasePump] 의 종결 결과 — 최종 상태 + 산출 액션 순서(검증용 trace). */
data class TwoPhasePumpResult(
    val finalState: GestureState,
    val emittedActions: List<List<GestureAction>>
)

/**
 * 어댑터 종료조건([shouldExitPump])의 순수 SSoT 이자 AC1 입증용 2-펌프 순수 모델 — wall-clock 없이
 * 토큰 시퀀스로 2-펌프 인계를 결정한다.
 *
 * 부작용(`awaitPointerEvent` / `executeActions(consume)`)은 본 함수에 포함하지 않는다 — 토큰 공급과
 * 효과 적용은 콜백으로 주입받고, 함수 자신은 `engine.process` + state 전이 + 종료판정 +
 * `Deadline`→`Timeout(LONG_PRESS)` 사상만 순수 수행한다. 콜백 타입은 Kotlin stdlib + gesture
 * 어휘만 사용하므로 androidx 누수가 없다(어댑터의 `awaitPointerEvent` 호출은 [awaitGestureEvent]
 * 람다 *내부* 에 잔류한다).
 *
 * 본 함수는 AC1(long-press deadline 결함/Fix 구별)의 순수 SSoT 로, 토큰 시퀀스를 받아 2-펌프 인계를
 * 부작용 없이 시뮬레이트한다. 어댑터(`EditorInputLayer`)의 step5/step6 제어흐름은 어댑터에 잔류한다 —
 * Compose `AwaitPointerEventScope.awaitPointerEvent` 호출이 `@RestrictsSuspension` 수신자에 묶여
 * androidx-free suspend 콜백 경계로 분리할 수 없기 때문이다(suspend 경계 미달). 따라서 어댑터-시뮬레이터
 * 공유 표면은 종료조건 [shouldExitPump] 단일이며, AC1 두 핸드오프 분기(PointerMove-drag / MultiFingerMove)는
 * 토큰 시퀀스 차이로만 구별된다 — 시뮬레이터는 `engine.process` 일반 dispatch 로 분기-무관 처리하고
 * 분기 전수는 `TwoPhasePumpTest` 책임이다.
 *
 * @param engine 순수 엔진(SAM).
 * @param ctx down 시점 baking 컨텍스트.
 * @param initial 첫 펌프 진입 상태(SingleTouch).
 * @param awaitGestureEvent 다음 토큰의 [GestureEvent] 를 await — `null` 이면 wall-clock deadline
 *   경과(어댑터 `withTimeoutOrNull` null 분기)로 해석해 [PumpToken.Deadline] 으로 처리한다.
 * @param applyActions 산출 액션을 즉시 적용하는 효과 콜백(어댑터 `executeActions(consume)` 잔류).
 * @param exitPredicate 종료판정 주입. 기본값은 종료조건 SSoT [shouldExitPump] — 프로덕션은 기본값만
 *   사용(동작 무변경). AC1 결함 RED 는 test source 에서 결함 술어를 주입해 모델링한다.
 * @return 종결 상태 + 액션 trace.
 */
suspend fun simulateTwoPhasePump(
    engine: GestureEngine,
    ctx: GestureContext,
    initial: GestureState,
    awaitGestureEvent: suspend () -> GestureEvent?,
    applyActions: (List<GestureAction>, GestureState) -> Unit,
    exitPredicate: (GestureState, PumpPhase) -> Boolean = ::shouldExitPump
): TwoPhasePumpResult {
    var phase = PumpPhase.FirstDeadlineBounded
    var state: GestureState = initial
    val trace = mutableListOf<List<GestureAction>>()

    while (true) {
        // 토큰 await — null 은 wall-clock deadline 경과(Deadline 토큰)로 사상.
        val awaited = awaitGestureEvent()
        val token: PumpToken = if (awaited != null) PumpToken.Event(awaited) else PumpToken.Deadline

        val transition: GestureTransition? = when (token) {
            is PumpToken.Event -> engine.process(state, token.event, ctx)
            PumpToken.Deadline -> {
                // Deadline 은 first-pump 에서만 유효하고 그 진입 state 는 항상 SingleTouch.
                // 비-SingleTouch 에서 수신하면 무효(no-op, first-pump 불변식 위반 입력).
                val current = state
                if (current is GestureState.SingleTouch) {
                    engine.process(
                        current,
                        GestureEvent.Timeout(TimeoutKind.LONG_PRESS, current.downPos),
                        ctx
                    )
                } else {
                    null
                }
            }
        }

        if (transition != null) {
            trace += transition.actions
            applyActions(transition.actions, transition.newState)
            state = transition.newState
        }

        // 종료판정 — 첫 펌프 비-Idle 이탈은 둘째 펌프로 인계, Idle 은 종결.
        if (exitPredicate(state, phase)) {
            if (phase == PumpPhase.FirstDeadlineBounded && state !is GestureState.Idle) {
                phase = PumpPhase.SecondUnbounded
            } else {
                break
            }
        }
    }

    return TwoPhasePumpResult(finalState = state, emittedActions = trace)
}
