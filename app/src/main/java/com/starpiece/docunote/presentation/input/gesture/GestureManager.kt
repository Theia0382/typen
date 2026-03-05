package com.starpiece.docunote.presentation.input.gesture

/**
 * 제스처 상태 머신 인터페이스.
 *
 * Pure State Machine 패턴으로 상태와 전이 규칙만 관리합니다.
 * 타이머 관리, 이벤트 수집, 액션 디스패치는 호출자(UnifiedGestureLayer)가 담당합니다.
 *
 * ## 설계 원칙
 * - 순수 함수: 같은 (state, event, context) -> 같은 result
 * - 2-finger 최우선: 어떤 상태에서든 2-finger 감지 시 즉시 ZoomPan 전이
 * - 테스트 용이: 외부 의존성 없음 (타이머, Compose UI 등)
 *
 * ## 사용 예시
 * ```kotlin
 * val gestureManager = DefaultGestureManager()
 * val result = gestureManager.processEvent(
 *     event = GestureEvent.PointerDown(position, pointerType, pointerId),
 *     context = GestureContext(inputMode, penType, handleHitResult, pointerType)
 * )
 *
 * // 결과 처리
 * result.actions.forEach { action ->
 *     when (action) {
 *         is GestureAction.Tap -> onTap(action.position)
 *         is GestureAction.HandwritingStart -> onHandwritingStart(action.position)
 *         // ...
 *     }
 * }
 * ```
 *
 * @see DefaultGestureManager 기본 구현
 * @see GestureContext 전이 결정에 필요한 컨텍스트
 * @see GestureResult 전이 결과
 */
interface GestureManager {

    /**
     * 현재 상태.
     *
     * 읽기 전용으로 외부에서 상태 조회에 사용합니다.
     * 상태 변경은 [processEvent]를 통해서만 가능합니다.
     */
    val currentState: GestureState

    /**
     * 이벤트를 처리하고 상태 전이 결과를 반환합니다.
     *
     * 이 메서드는 순수 함수처럼 동작합니다. 같은 현재 상태, 이벤트, 컨텍스트 조합에 대해
     * 항상 같은 결과를 반환합니다.
     *
     * ## 2-finger 우선순위
     * 어떤 상태에서든 2-finger 제스처가 감지되면 현재 제스처를 종료하고
     * ZoomPan 상태로 전이합니다. 이 동작은 [GestureConflictResolver]가 처리합니다.
     *
     * @param event 처리할 제스처 이벤트
     * @param context 전이 결정에 필요한 컨텍스트 정보
     * @return 새 상태와 발생한 액션 목록을 포함한 결과
     *
     * @see GestureEvent 입력 이벤트 타입
     * @see GestureContext 컨텍스트 정보
     * @see GestureResult 반환 타입
     */
    fun processEvent(
        event: GestureEvent,
        context: GestureContext
    ): GestureResult

    /**
     * 상태를 Idle로 리셋합니다.
     *
     * 다음 상황에서 사용합니다:
     * - 제스처 취소 (예: 화면 밖으로 손가락 이동)
     * - 화면 전환
     * - 입력 모드 변경
     * - 에러 복구
     *
     * 리셋 시 현재 상태에 따른 종료 액션은 발생하지 않습니다.
     * 종료 액션이 필요한 경우 [processEvent]를 사용하세요.
     */
    fun reset()
}
