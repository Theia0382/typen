package com.starpiece.docunote.presentation.gesture

import com.starpiece.docunote.domain.layout.model.PointPx

/**
 * 통합 제스처 엔진의 유한 상태 기계(FSM) 상태 — 10개 arm.
 *
 * Idle / SingleTouch / Panning / ZoomPan / Handwriting / ShapeDrawing / ElementManipulating /
 * SelectionDragging / ImagePlacing / Lingering.
 *
 * 상태는 엔진의 다음 전이에 필요한 값만 싣는다. 좌표를 싣는 상태는 [SingleTouch] · [Panning] · [Lingering] 이고 모두
 * 화면 px([PointPx]) 다. 진행 조작의 실행 값(잡은 element · 선택 끝 · 배치 점 · 라이브 획)은 액션과 어댑터의 실행
 * 세션이 원천이다.
 */
sealed interface GestureState {

    /** 대기 상태. */
    data object Idle : GestureState

    /**
     * 단일 손가락 접촉 후 의도 미확정 대기.
     *
     * slop 초과 이동 / long-press deadline / up 중 무엇이 먼저 오는지에 따라 후속 상태가 갈린다.
     *
     * @property downPos 접촉 위치 (화면 px) — slop 판정 · long-press 위치 · 잔여 대기 기준점
     */
    data class SingleTouch(
        val downPos: PointPx
    ) : GestureState

    /**
     * 1-finger Touch pan 진행.
     *
     * @property previousPos 직전 프레임 위치 (화면 px) — pan 증분 산출 기준
     */
    data class Panning(
        val previousPos: PointPx
    ) : GestureState

    /** 2-finger pinch + pan 진행. */
    data object ZoomPan : GestureState

    /**
     * 손글씨 · 지우개 그리기 — 진입 판정 결과이자 두 번째 손가락 핸드오프의 진행 상태.
     *
     * 그리기의 진행(이동 · 손 뗌 · 확정)은 엔진이 아니라 어댑터의 그리기 경로가 소유한다. 엔진에서 이 상태는 2-finger
     * 승격 · 취소만 받고(`StrokeCancel`) 나머지 이벤트는 흡수한다. 펜으로 그릴지 지울지, 손가락 판정을 붙일지는 어댑터가
     * 포인터 종류와 펜 설정으로 고르는 실행 인자다.
     */
    data object Handwriting : GestureState

    /**
     * 도형 그리기 — 진입 판정 결과이자 두 번째 손가락 핸드오프의 진행 상태.
     *
     * 도형의 진행은 어댑터의 도형 그리기 경로가 소유한다. 엔진에서 이 상태는 2-finger 승격 · 취소만 받고
     * (`ShapeDrawCancel`) 나머지 이벤트는 흡수한다.
     */
    data object ShapeDrawing : GestureState

    /**
     * 올가미 그리기 — 올가미 모드의 진입 판정 결과(스타일러스, 또는 현재 선택 밖에 내려온 손가락).
     *
     * 경로의 진행(점 누적 · 손가락 판정 · 손 뗌의 고르기)은 어댑터의 올가미 경로가 소유한다. 엔진에서 이 상태는 2-finger
     * 승격 · 취소만 받고(그리기 시작 창의 양보) 나머지 이벤트는 흡수한다.
     */
    data object Lassoing : GestureState

    /** element 조작(이동 / 리사이즈 / 회전) 진행 — 잡은 element 와 grab base 는 액션과 어댑터의 조작 세션이 싣는다. */
    data object ElementManipulating : GestureState

    /** 텍스트 선택 확장 드래그 진행 — 선택 핸들 grab 또는 long-press 유지 드래그 진입. 잡은 끝은 액션과 어댑터의 선택 세션이 싣는다. */
    data object SelectionDragging : GestureState

    /**
     * 이미지 배치 모드의 고스트 끌기 진행 — 누른 곳에 이미지를 놓을 위치를 고르는 중.
     *
     * 포인터 종류와 무관하게(손가락 · 스타일러스 · 마우스) 이 상태로 들어온다. 손가락 · 마우스로 끄는 중 두 번째 손가락이
     * 닿으면 다른 진행 제스처처럼 종료(`PlacementCancel`)한 뒤 viewport 변형으로 연속된다 — 배치 모드 자체는 엔진 밖(이미지
     * ViewModel 상태)이라 유지된다. 스타일러스 · 지우개 입력으로 끄는 동안은 어댑터가 손가락을 세지 않아 두 손가락 이벤트가
     * 오지 않는다(끌기가 이어진다). 배치 점은 액션(`PlacementStart` · `PlacementMove`)과 어댑터의 배치 세션이 싣는다.
     */
    data object ImagePlacing : GestureState

    /**
     * 잔여 대기 — gesture 의 의도 조작은 끝났는데 손가락이 아직 닿아 있다.
     *
     * long-press 가 빈 곳에서 끝났거나(아무것도 남기지 않음) element 컨텍스트 메뉴를 띄운 뒤, 또는 어댑터가 조작을 일찍
     * 끝낸 뒤(선택 드래그 미성립 · 외부 소거, 그리기 시작 게이트 미통과, 무시한 포인터) 남은 포인터를 받는다. 두 번째
     * 손가락은 다른 상태처럼 viewport 조작으로 승격한다. 한 손가락 잔여 이동은 [panEligible] 일 때만 [anchorPos] 에서
     * slop 을 넘으면 pan 으로 이어지고, 아니면 흡수한다. 손을 떼면 아무 일 없이 [Idle] 로 끝난다(tap 이 아니다).
     *
     * @property anchorPos 잔여 이동의 slop 기준점 (화면 px)
     * @property panEligible 한 손가락 잔여 이동을 pan 으로 이을지 — long-press 가 아무것도 남기지 않은 경우(빈 곳 ·
     *   단어 미성립)만 true
     */
    data class Lingering(
        val anchorPos: PointPx,
        val panEligible: Boolean
    ) : GestureState
}
