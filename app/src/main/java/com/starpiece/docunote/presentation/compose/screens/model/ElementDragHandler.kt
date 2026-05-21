package com.starpiece.docunote.presentation.compose.editor.model

import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.SelectableElement

/**
 * 선택된 요소(도형/이미지)의 드래그 제스처를 공통으로 처리하는 핸들러
 *
 * EditorCanvas의 handleShapeDrag()와 handleImageDrag()에서 동일했던
 * 패턴(히트 테스트 → 모드 결정 → delta 계산 → ViewModel 호출)을 추출하여
 * 콜백 기반으로 재사용합니다.
 *
 * ## 드래그 처리 흐름
 *
 * 1. 선택된 요소가 없으면 false 반환 (다음 핸들러로 폴백)
 * 2. 첫 번째 드래그 이벤트:
 *    - 핸들 히트 테스트 → ROTATE/RESIZE/MOVE/NONE 모드 결정
 *    - NONE이면 요소 선택 해제, false 반환
 * 3. delta 계산 (current - previous EMU)
 * 4. 모드별 콜백 호출 (move/resize/rotate)
 * 5. 캐시 무효화 + 렌더 트리거
 *
 * ## 사용 예시
 *
 * ```kotlin
 * val shapeDragHandler = remember {
 *     ElementDragHandler(
 *         dpi = dpi,
 *         getSelectedElement = { selectedShapeElement },
 *         onMove = { dx, dy -> shapeViewModel.moveSelectedShape(dx, dy) },
 *         onResize = { handle, dx, dy -> shapeViewModel.resizeSelectedShape(handle, dx, dy) },
 *         onRotate = { angleDelta -> shapeViewModel.rotateSelectedShape(angleDelta) },
 *         onDeselect = { shapeViewModel.deselectShape() },
 *         onInvalidateAndRender = {
 *             editorDependencies.shapeRenderer.invalidateCache(selectedShapeElement!!.id)
 *             renderingViewModel.triggerRender()
 *         },
 *         getRotationCenter = { element ->
 *             val bounds = (element as ShapeElement).geometry.calculateBounds()
 *             Pair(
 *                 bounds.centerX.toDouble() + element.transform.offsetX,
 *                 bounds.centerY.toDouble() + element.transform.offsetY
 *             )
 *         }
 *     )
 * }
 * ```
 *
 * @property dpi 화면 DPI (pixel → EMU 변환용)
 * @property getSelectedElement 현재 선택된 요소를 반환하는 함수. null이면 드래그 무시
 * @property onMove MOVE 모드에서 delta 이동량 전달 콜백 (deltaX, deltaY: EMU, Long)
 * @property onResize RESIZE 모드에서 핸들과 delta 전달 콜백 (handle, deltaX, deltaY: EMU, Long)
 * @property onRotate ROTATE 모드에서 각도 변화량 전달 콜백 (angleDelta: degrees)
 * @property onDeselect 요소 외부 드래그 시 선택 해제 콜백
 * @property onInvalidateAndRender 조작 후 캐시 무효화 및 렌더링 트리거 콜백
 * @property getRotationCenter 회전 중심점 계산 콜백 (요소별로 다른 방식)
 *
 * @see ElementDragMode
 * @see com.starpiece.docunote.presentation.compose.editor.EditorCanvas
 */
class ElementDragHandler(
    private val dpi: Float,
    private val getSelectedElement: () -> SelectableElement?,
    // DOCUNOTE-163 Phase 1 Stage 3 (D3 + D9=A 정합): deltaX/Y callback 시그니처 Long 격상.
    // CoordinateSystem.pixelToEMU(Long) cascade + ElementTransform.offsetX/Y(Long) 정합.
    private val onMove: (deltaX: Long, deltaY: Long) -> Unit,
    private val onResize: (handle: HandlePosition, deltaX: Long, deltaY: Long) -> Unit,
    private val onRotate: (angleDelta: Float) -> Unit,
    private val onDeselect: () -> Unit,
    private val onInvalidateAndRender: () -> Unit,
    private val getRotationCenter: (SelectableElement) -> Pair<Double, Double>
) {
    /** 현재 드래그 모드 */
    var dragMode: ElementDragMode = ElementDragMode.NONE
        private set

    /** 리사이즈/회전 시 드래그 중인 핸들 위치 */
    var dragHandle: HandlePosition? = null
        private set

    /** delta 계산용 이전 드래그 위치 (EMU) */
    var previousEMU: PointEMU? = null
        private set

    /**
     * 드래그 이벤트 처리
     *
     * Content 좌표(Pixel)를 EMU로 변환하고, 드래그 모드에 따라
     * 적절한 콜백을 호출합니다.
     *
     * @param contentX Content 좌표 X (Pixel)
     * @param contentY Content 좌표 Y (Pixel)
     * @return true: 요소가 드래그를 처리함, false: 다음 핸들러로 폴백
     */
    fun handleDrag(contentX: Float, contentY: Float): Boolean {
        val currentElement = getSelectedElement() ?: return false

        // DOCUNOTE-163 Phase 1 Stage 2 (D5=A) — pixelToEMU(Long) 격상 후 Long 반환.
        // DOCUNOTE-163 Phase 1 Stage 3 (D3 + D9=A 정합) — Long 자연 해소.
        val currentEmuX: Long = CoordinateSystem.pixelToEMU(contentX, dpi)
        val currentEmuY: Long = CoordinateSystem.pixelToEMU(contentY, dpi)
        // PointEMU(Long) — Long 자연 처리.
        val currentEMU = PointEMU(currentEmuX, currentEmuY)

        // 첫 번째 드래그 이벤트: 드래그 시작점으로 조작 모드 결정
        if (dragMode == ElementDragMode.NONE) {
            // NOTE: SelectableElement.getHandleAt/containsPoint(Int) 호환 — Stage 4 영역
            // (PositionCalculator/DocumentCoordinate Long 격상) 에서 자연 해소 예정.
            val hitHandle = currentElement.getHandleAt(currentEmuX.toInt(), currentEmuY.toInt())

            when {
                hitHandle == HandlePosition.ROTATION -> {
                    dragMode = ElementDragMode.ROTATE
                    dragHandle = hitHandle
                    previousEMU = currentEMU
                }
                hitHandle != null -> {
                    dragMode = ElementDragMode.RESIZE
                    dragHandle = hitHandle
                    previousEMU = currentEMU
                }
                currentElement.containsPoint(currentEmuX.toInt(), currentEmuY.toInt()) -> {
                    dragMode = ElementDragMode.MOVE
                    previousEMU = currentEMU
                }
                else -> {
                    // 요소 외부: 선택 해제, 다음 핸들러로 폴백
                    onDeselect()
                    dragMode = ElementDragMode.NONE
                    return false
                }
            }
        }

        // 요소 조작 실행
        val prevEMU = previousEMU ?: return false
        // DOCUNOTE-163 Phase 1 Stage 3 (D3 + D9=A 정합) — Long 산술 자연 처리, onMove/onResize callback Long.
        val deltaX: Long = currentEmuX - prevEMU.x
        val deltaY: Long = currentEmuY - prevEMU.y
        previousEMU = currentEMU

        when (dragMode) {
            ElementDragMode.MOVE -> onMove(deltaX, deltaY)
            ElementDragMode.RESIZE -> {
                dragHandle?.let { onResize(it, deltaX, deltaY) }
            }
            ElementDragMode.ROTATE -> {
                val (centerX, centerY) = getRotationCenter(currentElement)
                val prevAngle = kotlin.math.atan2(prevEMU.y - centerY, prevEMU.x - centerX)
                val currAngle = kotlin.math.atan2(currentEmuY - centerY, currentEmuX - centerX)
                onRotate(Math.toDegrees(currAngle - prevAngle).toFloat())
            }
            ElementDragMode.NONE -> { /* 발생하지 않음 */ }
        }

        // 캐시 무효화 + 재렌더링
        onInvalidateAndRender()
        return true
    }

    /**
     * 드래그 종료 시 상태 초기화
     *
     * onTextDragEnd에서 드래그 모드가 NONE이 아닌 경우 호출합니다.
     * 모든 내부 상태를 초기화합니다.
     */
    fun finishDrag() {
        dragMode = ElementDragMode.NONE
        dragHandle = null
        previousEMU = null
    }
}
