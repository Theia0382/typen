package com.starpiece.docunote.presentation.gesture

import com.starpiece.docunote.domain.common.input.PointerKind
import com.starpiece.docunote.domain.editor.SelectionEdge
import com.starpiece.docunote.domain.layout.model.PointPx

/**
 * 통합 제스처 엔진의 유한 상태 기계(FSM) 상태 — 10개 arm.
 *
 * Idle / SingleTouch / Panning / ZoomPan / Handwriting / ShapeDrawing / ElementManipulating /
 * SelectionDragging / ImagePlacing / Lingering.
 *
 * 진행 좌표는 화면 px([PointPx]) 로 표현하고, element grab base 만 page-local EMU([GrabBase]) 로
 * 표현한다 — 이 단위 비대칭은 의도적이다(진행 좌표는 zoom 무관 화면 물리 거리, base 는 문서 좌표계).
 * 선택 드래그([SelectionDragging])도 진행 좌표는 화면 px 다.
 */
sealed interface GestureState {

    /** 대기 상태. */
    data object Idle : GestureState

    /**
     * 단일 포인터 접촉 후 의도 미확정 대기.
     *
     * slop 초과 이동 / long-press deadline / up 중 무엇이 먼저 오는지에 따라 후속 상태가 갈린다.
     *
     * @property downPos 접촉 위치 (화면 px)
     * @property pointerKind 포인터 종류
     * @property pointerId 포인터 식별자
     */
    data class SingleTouch(
        val downPos: PointPx,
        val pointerKind: PointerKind,
        val pointerId: Long
    ) : GestureState

    /**
     * 1-finger Touch pan 진행.
     *
     * @property previousPos 직전 프레임 위치 (화면 px) — pan 증분 산출 기준
     */
    data class Panning(
        val previousPos: PointPx
    ) : GestureState

    /**
     * 2-finger pinch + pan 진행.
     *
     * @property previousCentroid 직전 프레임 무게중심 (화면 px)
     */
    data class ZoomPan(
        val previousCentroid: PointPx
    ) : GestureState

    /**
     * 손글씨 스트로크 진행 (PEN / ERASER 공통).
     *
     * 펜으로 그릴지 지울지는 어댑터가 가른다 — 지우개 입력(지우개 끝 · 측면 버튼을 누른 스타일러스)이거나 현재 펜 설정이
     * 지우개면 지운다. 엔진은 단일 신호만 산출한다.
     *
     * @property lastPos 직전 위치 (화면 px)
     * @property pointerKind 포인터 종류
     */
    data class Handwriting(
        val lastPos: PointPx,
        val pointerKind: PointerKind
    ) : GestureState

    /**
     * 도형 그리기 진행.
     *
     * @property startPos 시작 위치 (화면 px)
     * @property lastPos 직전 위치 (화면 px)
     */
    data class ShapeDrawing(
        val startPos: PointPx,
        val lastPos: PointPx
    ) : GestureState

    /**
     * element 조작(이동 / 리사이즈 / 회전) 진행.
     *
     * [currentPos] 는 화면 px, [hit] 의 grabBase 는 page-local EMU — 단위 비대칭은 의도적이다.
     *
     * @property hit grab 된 element hit (grab base = EMU)
     * @property currentPos 현재 위치 (화면 px)
     */
    data class ElementManipulating(
        val hit: HitTarget.Element,
        val currentPos: PointPx
    ) : GestureState

    /**
     * 텍스트 선택 확장 드래그 진행 — 선택 핸들 grab 또는 long-press 유지 드래그 진입.
     *
     * [edge] 는 잡은 끝(Document 순서 시작/끝), [currentPos] 는 현재 위치(화면 px).
     *
     * @property edge 잡은 선택 끝
     * @property currentPos 현재 위치 (화면 px)
     */
    data class SelectionDragging(
        val edge: SelectionEdge,
        val currentPos: PointPx
    ) : GestureState

    /**
     * 이미지 배치 모드의 고스트 끌기 진행 — 누른 곳에 이미지를 놓을 위치를 고르는 중.
     *
     * 포인터 종류와 무관하게(손가락 · 스타일러스 · 마우스) 이 상태로 들어온다. 손가락 · 마우스로 끄는 중 두 번째 손가락이
     * 닿으면 다른 진행 제스처처럼 종료(`PlacementCancel`)한 뒤 viewport 변형으로 연속된다 — 배치 모드 자체는 엔진 밖(이미지
     * ViewModel 상태)이라 유지된다. 스타일러스 · 지우개 입력으로 끄는 동안은 어댑터가 손가락을 세지 않아 두 손가락 이벤트가
     * 오지 않는다(끌기가 이어진다).
     *
     * @property startPos 누른 위치 (화면 px)
     * @property currentPos 현재 위치 (화면 px)
     */
    data class ImagePlacing(
        val startPos: PointPx,
        val currentPos: PointPx
    ) : GestureState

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
