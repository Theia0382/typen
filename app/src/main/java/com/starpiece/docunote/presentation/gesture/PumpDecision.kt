package com.starpiece.docunote.presentation.gesture

/**
 * 2-펌프 중 어느 단계인지를 의미화하는 2-arm — 어댑터 `pumpLoop` 의 두 호출 컨텍스트와 1:1 대응한다.
 */
enum class PumpPhase {
    /** 첫 펌프 — deadline 으로 감싸지며 SingleTouch 이탈 즉시 반환한다. */
    FirstDeadlineBounded,

    /** 둘째 펌프 — deadline 밖, Idle 도달로만 종료한다. */
    SecondUnbounded
}

/**
 * 펌프 루프가 현재 [state] 에서 반환해야 하는지 여부 — 어댑터 `pumpLoop` 종료조건의 순수 SSoT.
 *
 * 어댑터 종료조건의 두 술어 OR 와 의미가 동일하다:
 *  - `state is Idle`                                       ⟹ 무조건 종료
 *  - `phase == FirstDeadlineBounded && state !is SingleTouch` ⟹ SingleTouch 이탈 종료
 *
 * 순수 함수 — [GestureState] 어휘만 사용하며 androidx 의존이 없다.
 *
 * 본 술어는 `pumpLoop` body 종료조건의 SSoT 다. 어댑터 step6 둘째-펌프 진입 가드(`state !is Idle`)는
 * 본 술어의 부정형을 재사용한 어댑터 잔류 분기일 뿐 별도 결정 지점이 아니다(발산 0, SSoT 표면 밖).
 *
 * @param state 펌프 루프가 도달한 현재 상태.
 * @param phase 현재 펌프 단계.
 * @return 루프가 반환(종료)해야 하면 `true`.
 */
fun shouldExitPump(state: GestureState, phase: PumpPhase): Boolean =
    state is GestureState.Idle ||
        (phase == PumpPhase.FirstDeadlineBounded && state !is GestureState.SingleTouch)
