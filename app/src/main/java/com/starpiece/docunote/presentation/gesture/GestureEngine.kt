package com.starpiece.docunote.presentation.gesture

/**
 * 통합 순수 제스처 엔진 — raw 포인터 의미를 FSM 으로 판정한다.
 *
 * **순수 함수 계약**: 동일한 `(prev, event, ctx)` 입력은 항상 동일한 [GestureTransition] 을 반환한다
 * (참조 투명성). 부작용은 가지지 않는다 — consume / timer / dispatch / `TransformState` 변이를
 * 절대 수행하지 않으며, androidx 타입을 import 하지 않는다. 부작용·경계 변환은 어댑터
 * (`EditorInputLayer`)가 전담한다.
 *
 * 기본 구현은 [process] 본문(전이 규칙 + 진행 조작 종료)을 제공하는 별도 클래스에서 채워진다.
 */
fun interface GestureEngine {

    /**
     * 직전 상태와 입력 이벤트, 컨텍스트로부터 다음 전이를 판정한다.
     *
     * @param prev 직전 FSM 상태
     * @param event 입력 이벤트
     * @param ctx down 시점 baking 된 판정 컨텍스트
     * @return 다음 상태 + 산출 액션
     */
    fun process(prev: GestureState, event: GestureEvent, ctx: GestureContext): GestureTransition
}
