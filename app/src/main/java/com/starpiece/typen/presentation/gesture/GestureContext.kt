package com.starpiece.typen.presentation.gesture

import com.starpiece.typen.document.Px
import com.starpiece.typen.presentation.input.InputMode

/**
 * down 시점에 1회 baking 되는 제스처 판정 컨텍스트.
 *
 * 엔진은 이 컨텍스트와 [GestureEvent], 직전 [GestureState] 만으로 다음 전이를 결정한다.
 * [inputMode] 는 엔진의 **유일한** presentation 의존이며, 엔진이 presentation 계층 안에 있으므로
 * 동위 참조다(도메인화하지 않는다).
 *
 * @property inputMode 현재 입력 모드 (presentation/input — 엔진과 동위)
 * @property fingerAsPenEnabled 손가락을 펜으로 사용하는 설정 활성 여부 — 켜져 있으면 Touch 의 `Idle` down 은 손글씨다. 단
 *   [hitTarget] 이 텍스트 선택 핸들 · 선택된 element 이면([FingerPenTouch.routesToEngine]) 의도 미확정 대기다
 * @property shapeAvailable 도형 그리기 가능 여부 (어댑터 shapeViewModel != null baking)
 * @property hitTarget down 시점 hit 판정 결과 (grab base 전용 page-local 좌표 포함)
 * @property touchSlop 이동 판정 임계 (화면 px 물리 거리)
 * @property tapCount 이 down 이 속한 tap 사슬의 누적 탭 횟수 (어댑터 baking, 기본 1)
 * @property placementActive 이미지 배치 모드 여부 (어댑터 baking, 기본 false) — true 면 down 이 포인터
 *   종류와 무관하게 배치 고스트 끌기([GestureState.ImagePlacing])를 시작한다
 * @property cropSessionActive 이미지 자르기 세션 여부 (어댑터 baking, 기본 false) — true 면 자르는 이미지(선택 element —
 *   [HitTarget.Element.selected])의 long-press 가 메뉴를 내지 않고 의도 미확정 대기를 잇는다(끌면 그 조작, 떼면 tap).
 *   다른 element 의 long-press 는 자르기 세션 밖과 같다
 */
data class GestureContext(
    val inputMode: InputMode,
    val fingerAsPenEnabled: Boolean,
    val shapeAvailable: Boolean,
    val hitTarget: HitTarget,
    val touchSlop: Px,
    val tapCount: Int = 1,
    val placementActive: Boolean = false,
    val cropSessionActive: Boolean = false
)
