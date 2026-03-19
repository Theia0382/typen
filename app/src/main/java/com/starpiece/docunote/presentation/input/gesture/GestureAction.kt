package com.starpiece.docunote.presentation.input.gesture

import androidx.compose.ui.geometry.Offset

/**
 * 제스처 State Machine이 출력하는 액션을 정의하는 sealed interface.
 *
 * GestureManager는 GestureEvent를 처리하고 적절한 GestureAction을 반환합니다.
 * 각 액션은 해당 액션을 처리하는 핸들러에 전달됩니다.
 *
 * ## 액션 처리 흐름
 * ```
 * GestureEvent ──> GestureManager ──> GestureAction ──> ActionHandler ──> UI/ViewModel 업데이트
 *                  (State Machine)
 * ```
 *
 * ## 액션 분류 (총 20개)
 * - **Text 액션**: 텍스트 편집 관련 (Tap, LongPress, DragStart, Drag, DragEnd)
 * - **ZoomPan 액션**: 뷰 확대/이동 관련 (Zoom, Pan)
 * - **Handwriting 액션**: 손글씨 입력 관련 (HandwritingStart, HandwritingMove, HandwritingEnd)
 * - **Eraser 액션**: 지우개 관련 (EraseMove, EraseEnd)
 * - **Handle 액션**: 선택 핸들 관련 (HandleDragStart, HandleDrag, HandleDragEnd)
 * - **Shape 액션**: 도형 그리기 관련 (ShapeDrawStart, ShapeDrawMove, ShapeDrawEnd, ShapeTap)
 * - **Utility**: 상태 전이만 발생하는 경우 (NoAction)
 *
 * ## data class vs data object 사용 기준
 * - **data class**: 좌표, 비율 등 데이터를 포함해야 하는 액션
 * - **data object**: 종료 시점 알림 등 데이터가 필요 없는 액션
 *
 * @see GestureEvent 입력 이벤트
 * @see GestureState 상태 전이
 * @see HandleType 핸들 타입
 */
sealed interface GestureAction {

    // ==================== Text 액션 ====================

    /**
     * 탭 제스처. 커서 위치 변경 또는 선택 해제에 사용.
     *
     * 탭한 위치에 따라:
     * - 텍스트 영역: 해당 위치로 커서 이동
     * - 선택 영역 외부: 선택 해제
     * - 빈 영역: 현재 상태 유지 또는 해제
     *
     * @property position 탭 좌표 (Compose Offset, 픽셀 단위)
     */
    data class Tap(val position: Offset) : GestureAction

    /**
     * Long Press 제스처. 텍스트 선택 모드 진입에 사용.
     *
     * 해당 위치의 단어/문장을 선택하거나, 선택 모드로 진입합니다.
     *
     * @property position Long Press 좌표 (Compose Offset, 픽셀 단위)
     */
    data class LongPress(val position: Offset) : GestureAction

    /**
     * 드래그 시작. 텍스트 선택 시작점 설정.
     *
     * Long Press 후 드래그 시작 시점에 발생합니다.
     * 선택 영역의 앵커 포인트로 사용됩니다.
     *
     * @property position 드래그 시작 좌표 (Compose Offset, 픽셀 단위)
     */
    data class DragStart(val position: Offset) : GestureAction

    /**
     * 드래그 진행 중. 텍스트 선택 영역 확장.
     *
     * 드래그 중 지속적으로 발생하며, 선택 영역을 현재 위치까지 확장합니다.
     *
     * @property position 현재 드래그 좌표 (Compose Offset, 픽셀 단위)
     */
    data class Drag(val position: Offset) : GestureAction

    /**
     * 드래그 종료. 텍스트 선택 완료.
     *
     * 손가락/펜을 떼었을 때 발생합니다. 선택 영역이 확정됩니다.
     */
    data object DragEnd : GestureAction

    // ==================== ZoomPan 액션 ====================

    /**
     * 확대/축소 제스처.
     *
     * 핀치 제스처로 발생합니다. 중심점을 기준으로 확대/축소합니다.
     *
     * @property factor 확대 비율 (1.0 = 변화 없음, >1.0 = 확대, <1.0 = 축소)
     * @property centroid 확대 중심점 (Compose Offset, 픽셀 단위)
     */
    data class Zoom(
        val factor: Float,
        val centroid: Offset
    ) : GestureAction

    /**
     * 팬(이동) 제스처.
     *
     * 두 손가락 드래그로 발생합니다. 뷰를 이동시킵니다.
     *
     * @property delta 이동 거리 (Compose Offset, 픽셀 단위)
     */
    data class Pan(val delta: Offset) : GestureAction

    // ==================== Handwriting 액션 ====================

    /**
     * 손글씨 스트로크 시작.
     *
     * 펜/손가락이 화면에 닿을 때 발생합니다. 새 스트로크를 시작합니다.
     *
     * GestureManager는 순수 상태 머신으로, 좌표 변환 책임이 없습니다.
     * 정확한 EMU 좌표의 StrokePoint 생성은 HandwritingGestureHandler가 담당합니다.
     * 이 액션의 position/pressure는 상태 전이 기록 목적으로만 사용됩니다.
     *
     * @property position 터치 좌표 (Compose Offset, 픽셀 단위)
     * @property pressure 필압 (0.0 ~ 1.0)
     */
    data class HandwritingStart(val position: Offset, val pressure: Float) : GestureAction

    /**
     * 손글씨 스트로크 진행 중.
     *
     * 펜/손가락이 화면 위에서 이동할 때 발생합니다.
     * 스트로크에 새 포인트를 추가합니다.
     *
     * GestureManager는 순수 상태 머신으로, 좌표 변환 책임이 없습니다.
     * 정확한 EMU 좌표의 StrokePoint 생성은 HandwritingGestureHandler가 담당합니다.
     * 이 액션의 position/pressure는 상태 전이 기록 목적으로만 사용됩니다.
     *
     * @property position 현재 좌표 (Compose Offset, 픽셀 단위)
     * @property pressure 필압 (0.0 ~ 1.0)
     */
    data class HandwritingMove(val position: Offset, val pressure: Float) : GestureAction

    /**
     * 손글씨 스트로크 종료.
     *
     * 펜/손가락이 화면에서 떨어질 때 발생합니다.
     * 스트로크가 완료되어 문서에 저장됩니다.
     */
    data object HandwritingEnd : GestureAction

    // ==================== Eraser 액션 ====================

    /**
     * 지우개 이동. 해당 위치의 스트로크 삭제.
     *
     * 지우개 모드에서 터치 이동 시 발생합니다.
     * 터치 경로에 있는 스트로크를 삭제합니다.
     *
     * @property position 지우개 좌표 (Compose Offset, 픽셀 단위)
     */
    data class EraseMove(val position: Offset) : GestureAction

    /**
     * 지우개 동작 종료.
     *
     * 지우개 모드에서 손가락/펜을 떼었을 때 발생합니다.
     * 삭제 작업이 확정됩니다.
     */
    data object EraseEnd : GestureAction

    // ==================== Handle 액션 ====================

    /**
     * 선택 핸들 드래그 시작.
     *
     * 선택 핸들(START 또는 END)을 터치했을 때 발생합니다.
     *
     * @property handleType 드래그 시작한 핸들 타입 (START: 좌측, END: 우측)
     * @see HandleType 핸들 타입
     */
    data class HandleDragStart(val handleType: HandleType) : GestureAction

    /**
     * 선택 핸들 드래그 진행 중.
     *
     * 선택 핸들을 드래그하는 동안 지속적으로 발생합니다.
     * 선택 영역의 시작/끝 위치를 조정합니다.
     *
     * @property handleType 드래그 중인 핸들 타입
     * @property position 현재 핸들 좌표 (Compose Offset, 픽셀 단위)
     */
    data class HandleDrag(
        val handleType: HandleType,
        val position: Offset
    ) : GestureAction

    /**
     * 선택 핸들 드래그 종료.
     *
     * 선택 핸들 드래그가 완료되었을 때 발생합니다.
     * 선택 영역이 확정됩니다.
     *
     * @property handleType 드래그 종료한 핸들 타입
     */
    data class HandleDragEnd(val handleType: HandleType) : GestureAction

    // ==================== Shape 액션 ====================

    /**
     * 도형 그리기 시작 (Touch Down).
     *
     * ShapeDrawing 모드에서 터치가 시작될 때 발생합니다.
     * ShapeViewModel.startDrawing()의 트리거로 사용됩니다.
     *
     * GestureManager는 순수 상태 머신으로, 좌표 변환 책임이 없습니다.
     * Screen -> Content -> EMU 좌표 변환은 UnifiedGestureLayer/EditorCanvas가 담당합니다.
     * 이 액션의 position은 상태 전이 기록 및 콜백 전달 목적입니다.
     *
     * @property position 터치 좌표 (Compose Offset, 픽셀 단위)
     */
    data class ShapeDrawStart(val position: Offset) : GestureAction

    /**
     * 도형 그리기 진행 중 (Touch Move).
     *
     * ShapeDrawing 모드에서 터치가 이동할 때 발생합니다.
     * ShapeViewModel.updateDrawing()을 통해 실시간 프리뷰를 업데이트합니다.
     *
     * @property position 현재 터치 좌표 (Compose Offset, 픽셀 단위)
     */
    data class ShapeDrawMove(val position: Offset) : GestureAction

    /**
     * 도형 그리기 종료 (Touch Up).
     *
     * ShapeDrawing 모드에서 터치가 종료될 때 발생합니다.
     * ShapeViewModel.commitShape()를 통해 도형을 Document에 확정합니다.
     */
    data object ShapeDrawEnd : GestureAction

    /**
     * 도형 영역 탭 (Tap).
     *
     * ShapeDrawing 모드에서 드래그 없이 탭할 때 발생합니다.
     * ShapeViewModel.hitTest()를 통해 해당 위치의 도형을 검색하고,
     * 도형이 있으면 selectShape(), 없으면 deselectShape()을 호출합니다.
     *
     * @property position 탭 좌표 (Compose Offset, 픽셀 단위)
     */
    data class ShapeTap(val position: Offset) : GestureAction

    // ==================== Utility ====================

    /**
     * 액션 없음. 상태 전이만 발생하고 외부 처리가 필요 없는 경우.
     *
     * 예시:
     * - 이벤트가 현재 상태에서 무시되는 경우
     * - 내부 상태만 변경되고 외부 효과가 없는 경우
     * - 이벤트 필터링/디바운싱으로 무시되는 경우
     */
    data object NoAction : GestureAction
}
