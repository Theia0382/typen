package com.starpiece.docunote.presentation.input.gesture

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerType

/**
 * 제스처 State Machine의 모든 상태를 정의하는 sealed interface.
 *
 * State Machine 패턴에서 현재 제스처 처리 상태를 나타냅니다.
 * 각 상태는 해당 상태에서 필요한 데이터를 data class로 캡슐화합니다.
 *
 * ## 상태 전이 다이어그램
 * ```
 * Idle ──PointerDown──> SingleTouch
 *                           │
 *        ┌──────────────────┼──────────────────┬──────────────────┐
 *        │                  │                  │                  │
 *        ▼                  ▼                  ▼                  ▼
 *    ZoomPan         LongPressDetected    Handwriting         Erasing
 *        │                  │                  │                  │
 *        │                  ▼                  │                  │
 *        │              Dragging              │                  │
 *        │                  │                  │                  │
 *        │                  │                  │                  │
 *        └──────────────────┴──────────────────┴──────────────────┘
 *                                   │
 *                                   ▼
 *                                 Idle
 *
 * HandleDragging:
 * Idle ──HandleTouchDown──> HandleDragging ──HandleUp──> Idle
 *
 * ShapeDrawing:
 * Idle ──ShapePointerDown──> ShapeDrawing ──ShapeUp──> Idle (ShapeDrawEnd/ShapeTap)
 * ```
 *
 * ## 설계 원칙
 *
 * 1. **Exhaustive When**: sealed interface로 모든 상태를 명시적으로 정의하여
 *    when 표현식에서 모든 경우를 강제 처리
 *
 * 2. **State-Specific Data**: 각 상태에 필요한 데이터만 캡슐화하여
 *    불필요한 null 체크 제거
 *
 * 3. **Immutability**: data class/object로 정의하여 상태 불변성 보장
 *
 * 4. **Compose Integration**: Compose UI의 Offset과 PointerType 사용으로
 *    presentation 레이어와 자연스러운 통합
 *
 * @see GestureEvent 상태 전이를 트리거하는 이벤트
 * @see GestureAction 상태 전이 결과로 발생하는 액션
 * @see HandleType 선택 핸들 타입 (START, END)
 */
sealed interface GestureState {

    /**
     * 대기 상태. 아무 제스처도 진행 중이지 않음.
     *
     * 초기 상태이며, 모든 제스처가 완료되면 이 상태로 돌아옵니다.
     */
    data object Idle : GestureState

    /**
     * 단일 터치가 감지된 상태. 아직 제스처 종류가 결정되지 않음.
     *
     * 이 상태에서 다음으로 전이 가능:
     * - Timeout 발생 (약 500ms) -> LongPressDetected
     * - 두 번째 손가락 감지 -> ZoomPan
     * - 이동 거리 임계값 초과 -> Dragging 또는 Handwriting
     * - 손가락 떼기 (짧은 시간 내) -> Idle (Tap 액션 발생)
     *
     * @property downPosition 터치가 시작된 화면 좌표
     * @property downTime 터치 시작 시각 (System.currentTimeMillis())
     * @property pointerType 입력 장치 타입 (Touch, Stylus, Mouse 등)
     * @property pointerId 포인터 식별자 (멀티터치 구분용)
     */
    data class SingleTouch(
        val downPosition: Offset,
        val downTime: Long,
        val pointerType: PointerType,
        val pointerId: Long
    ) : GestureState

    /**
     * 2-finger 확대/축소/이동 제스처 진행 중.
     *
     * 두 손가락이 화면에 접촉한 상태에서 핀치/줌/패닝 제스처를 처리합니다.
     *
     * @property initialCentroid 제스처 시작 시 두 손가락의 중심점
     * @property previousCentroid 이전 프레임의 중심점 (delta 계산용)
     */
    data class ZoomPan(
        val initialCentroid: Offset,
        val previousCentroid: Offset
    ) : GestureState

    /**
     * Long Press가 감지된 상태. 텍스트 선택 모드 진입 직전.
     *
     * 사용자가 화면을 일정 시간 동안 누르고 있으면 이 상태로 전이됩니다.
     * 이 상태에서 드래그를 시작하면 Dragging 상태로 전이됩니다.
     *
     * @property position Long Press가 발생한 화면 좌표
     */
    data class LongPressDetected(
        val position: Offset
    ) : GestureState

    /**
     * 드래그 제스처 진행 중. 텍스트 선택 영역 확장에 사용.
     *
     * Long Press 후 손가락을 움직이면 이 상태로 전이됩니다.
     * 선택 영역이 시작 위치에서 현재 위치까지 확장됩니다.
     *
     * @property startPosition 드래그 시작 좌표
     * @property currentPosition 현재 드래그 좌표
     */
    data class Dragging(
        val startPosition: Offset,
        val currentPosition: Offset
    ) : GestureState

    /**
     * 손글씨 입력 진행 중.
     *
     * 스타일러스 또는 HandwritingInput 모드에서 터치로 시작됩니다.
     * 스트로크 포인트가 계속 추가되며 손가락/펜을 떼면 Idle로 돌아갑니다.
     *
     * @property startPosition 스트로크 시작 좌표
     * @property lastPosition 마지막으로 기록된 좌표
     * @property pointerType 입력 장치 타입 (Stylus 권장, Touch도 가능)
     */
    data class Handwriting(
        val startPosition: Offset,
        val lastPosition: Offset,
        val pointerType: PointerType
    ) : GestureState

    /**
     * 지우개 제스처 진행 중.
     *
     * PointerType.Eraser (스타일러스 뒷면) 또는 지우개 모드에서 활성화됩니다.
     * 지우개가 지나간 경로의 DrawingElement를 삭제합니다.
     *
     * @property lastPosition 마지막으로 지우개가 위치한 좌표
     */
    data class Erasing(
        val lastPosition: Offset
    ) : GestureState

    /**
     * 선택 핸들 드래그 진행 중.
     *
     * 텍스트 선택 영역의 시작/끝 핸들을 드래그하여 선택 영역을 조절합니다.
     *
     * @property handleType 드래그 중인 핸들 타입 (START 또는 END)
     * @property startPosition 핸들 드래그 시작 좌표
     * @property currentPosition 현재 핸들 좌표
     */
    data class HandleDragging(
        val handleType: HandleType,
        val startPosition: Offset,
        val currentPosition: Offset
    ) : GestureState

    /**
     * 도형 그리기 진행 중.
     *
     * InputMode.ShapeDrawing 모드에서 터치로 시작됩니다.
     * 사용자가 드래그하는 동안 실시간 프리뷰가 표시되며,
     * 손가락/펜을 떼면 도형이 확정되고 Idle로 돌아갑니다.
     *
     * @property startPosition 도형 그리기 시작 좌표 (Touch Down 위치)
     * @property lastPosition 마지막으로 기록된 좌표 (최신 Touch Move 위치)
     * @property pointerType 입력 장치 타입 (Touch, Stylus 등)
     */
    data class ShapeDrawing(
        val startPosition: Offset,
        val lastPosition: Offset,
        val pointerType: PointerType
    ) : GestureState
}
