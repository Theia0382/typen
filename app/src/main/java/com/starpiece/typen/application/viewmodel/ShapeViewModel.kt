package com.starpiece.typen.application.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starpiece.typen.BuildConfig
import com.starpiece.typen.application.viewmodel.element.BoundaryBlock
import com.starpiece.typen.application.viewmodel.element.ContextMenuRequest
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ElementTransformMode
import com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.typen.core.document.OverlayReorder
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.ShapeElement
import com.starpiece.typen.core.document.shape.ShapeStyle
import com.starpiece.typen.core.document.shape.ShapeType
import com.starpiece.typen.core.layout.ElementPagePlacement
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.shape.ShapeEngine
import com.starpiece.typen.platform.logging.api.Logger
import com.starpiece.typen.platform.logging.api.NoOpLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.starpiece.typen.core.layout.crop.ImageCropGeometry
import com.starpiece.typen.core.layout.ElementPageTranslation

/**
 * 도형 생성 상태 — 그리기(creation) 라이프사이클 전용.
 *
 * 선택 / 이동 / 크기 조절 / 회전 등 *조작* 상태는 [ElementTransformController.mode]
 * ([ElementTransformMode]) 가 소유합니다. 본 enum 은 도형 *생성* (draw-drag) 의 두 상태만
 * 보유합니다 — 생성은 controller 책임이 아니므로 VM-local 로 분리합니다.
 */
enum class ShapeDrawingMode {
    /** 그리기 없음 (조작 상태는 [ElementTransformController.mode] 참조). */
    IDLE,

    /** 도형 그리기 중 (Touch Down -> Move -> Up). */
    DRAWING
}

/**
 * 실시간 도형 프리뷰 상태 — ShapeLayer Composable 에 전달되는 State Hoisting payload.
 *
 * @property shapeType 그리기 중인 도형 타입
 * @property start 시작점 (EMU, 그리기 시작한 owner page 의 page-local 절대 좌표)
 * @property end 현재 끝점 (EMU, owner page-local 좌표계). 호출자
 *   ([com.starpiece.typen.presentation.compose.screens.input.ShapeInputHandler])는 owner-local 로
 *   무clamp 사상한 점을 그대로 넘기고, [ShapeViewModel.updateDrawing] 이
 *   [ElementPagePlacement.drawingEndpoint] 로 owner page 사각형에 축별로 넣은 뒤 선 잉크 돌출량만큼
 *   안쪽 사각형으로 한 번 더 축별로 넣는다 — 이탈한 축만 경계에 고정되고 다른 축은 포인터를 그대로
 *   따른다(잉크 안쪽 사각형 안은 항등 — 페이지 안이어도 벽에서 돌출량 거리 안이면 멈춘다). 그래서
 *   그리는 도형의 선이 페이지 변에서 잘리지 않는다.
 * @property style 적용할 도형 스타일
 * @property ownerPageId 도형을 그리기 시작한 owner page(그린 밴드) — [ShapeViewModel.startDrawing]
 *   시점의 first-hit band 로 1회 각인되며, 진행 중 프리뷰([ShapeLayer])의 owner 페이지 원점 해석과 종료
 *   커밋([ShapeViewModel.commitShape] 의 [com.starpiece.typen.domain.editor.EditorCommand.AddOverlay]
 *   target)이 모두 이 단일 값을 소비한다(owner=band 각인 SSoT).
 */
data class LiveShapeState(
    val shapeType: ShapeType,
    val start: PointEMU,
    val end: PointEMU,
    val style: ShapeStyle,
    val ownerPageId: PageId
)

/**
 * 도형 상태 관리 ViewModel — Page-First Domain Model.
 *
 * # 책임 분리
 *
 * 공통 조작(선택 / 이동 / 크기 조절 / 회전 / 삭제 / 순서 조정 + dispatch 환류 + 선택 상태)은
 * [ElementTransformController] 가 단일 소유(SSoT)하며, 본 ViewModel 은 controller 를 멤버로
 * 보유하고 공통 표면을 forwarding 합니다. ViewModel 잔존 책임은 도형 *고유* 영역입니다:
 *
 * - **도형 타입 / 스타일 선택** ([setShapeType] / [setStyle]).
 * - **도형 그리기 (생성)** — draw-drag 라이프사이클 ([startDrawing] / [updateDrawing] /
 *   [commitShape] / [cancelDrawing]) + 실시간 프리뷰 ([liveShapeState]) + [ShapeEngine.buildShape]
 *   builder + [EditorCommand.AddOverlay] dispatch.
 * - **선택 element 스타일 변경** ([updateSelectedStyle]) — 도형 고유 액션.
 * - **선택 중 스타일 백업 / 복원** ([_styleBeforeSelection]) — 도형 고유 (Image 무관).
 *
 * # 상태 소유권
 *
 * 선택 상태([selectedShapeId] / [selectedShapeElement]) · 조작 mode([shapeMode]) · 겹침 층 순서
 * 활성 집합([shapeEnabledReorders]) · context menu 신호([contextMenuRequest]) 는 [ElementTransformController]
 * 가 소유하고 ViewModel 은 read-only forward 합니다. ViewModel 은 자체 선택 / 조작 MutableStateFlow
 * 를 보유하지 않습니다 (이중 소유 차단).
 *
 * # 조작 forwarding 규약
 *
 * - 선택 / 해제 ([selectShape] / [deselectShape]) 는 thin forward 가 아니라 도형 고유 스타일
 *   백업 / 복원으로 wrap 합니다 (Image 는 wrap 없음).
 * - 이동 / 크기 조절 / 회전은 ViewModel 메서드를 거치지 않습니다 — 입력 레이어가 [transformController] 를
 *   grab 에서 [ElementTransformController.beginTransform], 프레임마다 `move` / `resize` / `rotate`
 *   (ephemeral 갱신, dispatch 0), release 에서 [ElementTransformController.finishTransform] 으로 구동합니다.
 *   변환이 있었으면 `finishTransform` 이 단일 [EditorCommand.ReplaceOverlay](조작 중 owner 페이지가 바뀐
 *   이동은 [EditorCommand.RelocateOverlay])로 커밋하고, 변환이 없었으면 dispatch 하지 않습니다.
 * - 순서 조정 ([reorderSelectedShape]) 은 [ElementTransformController.reorder] 의 thin forward 로, 단일
 *   [EditorCommand.ReorderOverlay] dispatch 로 정합됩니다.
 *
 * @property shapeEngine 도형 빌더 엔진 (DIP — interface 의존, builder-only 책임).
 * @property editorViewModel [EditorCommand] dispatch + [Document] 상태 SSoT.
 * @property placement 그리기 끝점을 페이지 안에 넣는 산식 — 요소 변형 제어에도 넘긴다.
 * @param cropGeometry 이미지 자르기 산식 — 요소 변형 제어에 넘긴다(도형은 자르기가 없다).
 * @property pageTranslation 그리기 확정이 도형을 페이지 안으로 들이는 연산.
 * @property logger 도형 그리기 · 선택 · 스타일 진행과 실패를 남기는 로깅 포트.
 *
 * @see ShapeElement
 * @see ElementTransformController
 * @see EditorCommand.AddOverlay
 * @see EditorViewModel
 */
class ShapeViewModel(
    private val shapeEngine: ShapeEngine,
    private val editorViewModel: EditorViewModel,
    private val placement: ElementPagePlacement,
    cropGeometry: ImageCropGeometry,
    private val pageTranslation: ElementPageTranslation,
    private val logger: Logger = NoOpLogger,
) : ViewModel() {

    companion object {
        private const val TAG = "ShapeViewModel"

        /**
         * 최소 도형 크기 (EMU). 이 크기 미만의 도형은 의도하지 않은 탭으로 간주하고 무시
         * 합니다. 91,440 EMU = 0.1 inch = 약 2.54mm (914,400 EMU = 1 inch).
         */
        private const val MIN_SHAPE_SIZE_EMU = 91440.0
    }

    // ==================== 공통 조작 controller (VM-local 생성, Koin 무변경) ====================

    private val controller = ElementTransformController(
        editorViewModel = editorViewModel,
        rebuilder = ShapeElementRebuilder(),
        elementType = ShapeElement::class,
        placement = placement,
        cropGeometry = cropGeometry,
        scope = viewModelScope
    )

    /**
     * 공통 조작 controller — 입력 레이어의 조작 라이프사이클(drag-loop) 직접 구동 + 합성 site
     * 의 [com.starpiece.typen.application.viewmodel.element.ElementControllerSet] 조립용.
     *
     * 선택 진입은 본 controller 의 raw `select` 가 아니라 [selectShape] (스타일 백업 wrap) 를
     * 경유해야 하므로, 합성 site 가 set 조립 시 select/deselect 콜백을 VM wrap 메서드로 주입
     * 합니다.
     */
    val transformController: ElementTransformController<ShapeElement> get() = controller

    // ==================== 조작 상태 (controller 소유, read-only forward) ====================

    /** 선택된 도형의 [ElementId] (없으면 null) — controller 소유. */
    val selectedShapeId: StateFlow<ElementId?> = controller.selectedId

    /** 선택된 도형 element (핸들 SSoT, 없으면 null) — controller 소유. */
    val selectedShapeElement: StateFlow<ShapeElement?> = controller.selectedElement

    /** 공통 조작 상태 머신 (IDLE / SELECTED / MOVING / RESIZING / ROTATING) — controller 소유. */
    val shapeMode: StateFlow<ElementTransformMode> = controller.mode

    /**
     * 선택 도형이 겹침 층 안에서 지금 받을 수 있는 [OverlayReorder] 집합 (없으면 `null`) —
     * controller 소유. INSERT 탭 순서 섹션 · 컨텍스트 메뉴 순서 4항목의 활성 판정에 쓴다.
     */
    val shapeEnabledReorders: StateFlow<Set<OverlayReorder>?> = controller.enabledReorders

    /**
     * 선택 도형의 ephemeral owner [PageId] (없으면 null) — controller 소유.
     *
     * cross-page 재귀속 override 채널로, ephemeral 렌더 레이어가 owner page 의 원점 주입에
     * 사용한다. idle fallback 은 소비자가 `?: document.findOwnerPageId(id)` 로 결합한다.
     */
    val shapeEphemeralOwnerPageId: StateFlow<PageId?> = controller.ephemeralOwnerPageId

    /**
     * longpress context menu 요청 신호 — controller 소유. 소비는 Editor 화면이다(EditorScreen 이
     * 수집해 액션 hub 로 잇고, EditorCanvas 가 메뉴를 표시한다).
     */
    val contextMenuRequest: StateFlow<ContextMenuRequest?> = controller.contextMenuRequest

    /**
     * 선택 도형 조작(이동 · 리사이즈)이 owner 페이지 벽에 막힌 동안의 막힘 상태(없으면 null) — controller 소유. 편집 화면
     * 경계 막힘 레이어가 그리기 단계에서 읽는다.
     */
    val shapeBoundaryBlock: StateFlow<BoundaryBlock?> = controller.boundaryBlock

    // ==================== 생성(그리기) 상태 (VM-local) ====================

    private val _drawingMode = MutableStateFlow(ShapeDrawingMode.IDLE)
    /** 도형 *생성* (draw-drag) 상태 — 조작 상태는 [shapeMode] 참조. */
    val drawingMode: StateFlow<ShapeDrawingMode> = _drawingMode.asStateFlow()

    private val _completedDrawings = MutableStateFlow(0L)
    /**
     * 도형 그리기 **완결** 횟수 — 손을 떼어 그리기를 마칠 때마다(확정 · 너무 작음 폐기 · 확정 실패 복귀) 1 늘어난다.
     * 취소([cancelDrawing] — 두 번째 손가락 · 시스템 터치 취소 · 입력 코루틴 취소)는 늘리지 않는다.
     *
     * 도형 도구의 1회성 무장은 이 값이 늘 때만 풀린다(Editor 화면이 관찰한다) — 취소는 그리지 않은 것이라 무장을 소비하지
     * 않는다. [drawingMode] 의 DRAWING → IDLE 전이는 완결과 취소 모두에서 일어나 둘을 가르지 못한다.
     */
    val completedDrawings: StateFlow<Long> = _completedDrawings.asStateFlow()

    private val _selectedShapeType = MutableStateFlow(ShapeType.RECTANGLE)
    val selectedShapeType: StateFlow<ShapeType> = _selectedShapeType.asStateFlow()

    private val _currentStyle = MutableStateFlow(ShapeStyle.DEFAULT)
    /** 도형 선택 전 기본 스타일 백업 (선택 해제 시 복원용) — 도형 고유. */
    private var _styleBeforeSelection: ShapeStyle? = null
    val currentStyle: StateFlow<ShapeStyle> = _currentStyle.asStateFlow()

    private val _liveShapeState = MutableStateFlow<LiveShapeState?>(null)
    val liveShapeState: StateFlow<LiveShapeState?> = _liveShapeState.asStateFlow()

    private val _drawingBoundaryBlock = MutableStateFlow<BoundaryBlock?>(null)
    /**
     * 도형 그리기 끝점이 owner 페이지 벽에 막힌 동안의 막힘 상태(없으면 null) — 편집 화면 경계 막힘 레이어가 그리기 단계에서
     * 읽는다. 막힌 변은 clamp 전 포인터가 돌출량 안쪽 사각형 밖인 변이고([ElementPagePlacement.drawingEndpoint]), 접촉 경계는
     * 확정과 같은 element 의 잉크 경계다. 그리기 시작 · 확정 · 폐기 · 취소에서 null 로 돌아간다.
     */
    val drawingBoundaryBlock: StateFlow<BoundaryBlock?> = _drawingBoundaryBlock.asStateFlow()

    // ==================== 도형 타입/스타일 선택 (고유) ====================

    fun setShapeType(type: ShapeType) {
        _selectedShapeType.value = type
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "setShapeType: $type")
        }
    }

    fun setStyle(style: ShapeStyle) {
        _currentStyle.value = style
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "setStyle: lineColor=${style.lineStyle.color}, lineWidth=${style.lineStyle.width}")
        }
    }

    // ==================== 도형 그리기 (생성, 고유) ====================

    /**
     * 도형 그리기 시작 (Touch Down). 상태 전이: IDLE → DRAWING.
     *
     * @param ownerPageId 그리기를 시작한 owner page(그린 밴드) — first-hit band 를 [LiveShapeState.ownerPageId]
     *   로 1회 각인한다(owner=band 각인). [commitShape] 은 이 각인값만을 dispatch target 으로 소비한다.
     */
    fun startDrawing(ownerPageId: PageId, startEMU: PointEMU) {
        _drawingMode.value = ShapeDrawingMode.DRAWING
        _drawingBoundaryBlock.value = null
        _liveShapeState.value = LiveShapeState(
            shapeType = _selectedShapeType.value,
            start = startEMU,
            end = startEMU,
            style = _currentStyle.value,
            ownerPageId = ownerPageId
        )
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "startDrawing at $startEMU, owner=${ownerPageId.raw}, type=${_selectedShapeType.value}")
        }
    }

    /**
     * 도형 그리기 업데이트 (Touch Move) — DRAWING 모드 에서만 동작.
     *
     * [currentEMU] 는 owner page-local 로 무clamp 사상한 포인터다(문서 밖 포인터도 연속 좌표). 끝점은
     * [ElementPagePlacement.drawingEndpoint] 가 정한다 — owner 페이지 사각형에 축별로 넣고, 그 점으로 잰 선 잉크
     * 돌출량([com.starpiece.typen.core.document.shape.LineStyle.shapeOutsetEmu] — 그리는 도형의 종류 · 스타일 · 기하)만큼 안쪽 사각형으로 한 번 더 축별로
     * 넣는다 — 그리는 도형의 선이 페이지 변에서 잘리지 않는다. 다각형의 모서리 각은 page clamp 뒤 · 돌출 clamp 전
     * 끝점의 기하로 재므로, clamp 로 각이 바뀌어 남는 몇 EMU 초과는 확정([commitShape])의 평행 이동이 들인다.
     * 끝점이 벽에 막히면 [drawingBoundaryBlock] 을 낸다. 페이지를 찾지 못하면 받은 값 그대로이고 막힘은 없다.
     */
    fun updateDrawing(currentEMU: PointEMU) {
        val current = _liveShapeState.value ?: return
        val page = ownerPageRect(current.ownerPageId)
        if (page == null) {
            _liveShapeState.value = current.copy(end = currentEMU)
            _drawingBoundaryBlock.value = null
            return
        }
        val endpoint = placement.drawingEndpoint(currentEMU, page) { end ->
            current.style.lineStyle.shapeOutsetEmu(
                shapeType = current.shapeType,
                vertices = current.shapeType.createGeometry(current.start, end).vertices,
                scale = 1f
            )
        }
        _liveShapeState.value = current.copy(end = endpoint.point)
        // 접촉 경계는 확정과 같은 element 의 잉크 경계 — 막힌 프레임에서만 만든다.
        _drawingBoundaryBlock.value = if (endpoint.blocked.isEmpty) {
            null
        } else {
            val drawn = shapeEngine.buildShape(
                type = current.shapeType,
                startEMU = current.start,
                endEMU = endpoint.point,
                style = current.style
            )
            BoundaryBlock(current.ownerPageId, endpoint.blocked, drawn.inkBoundsEmu())
        }
    }

    /**
     * 도형 그리기 확정 (Touch Up) — [ShapeElement] 산출 + [EditorCommand.AddOverlay] dispatch.
     *
     * 상태 전이: DRAWING → IDLE.
     *
     * dispatch target 은 [LiveShapeState.ownerPageId](그리기 시작 시점 각인값)만을 소비한다 —
     * 호출자가 별도 pageId 를 전달하지 않으므로, 각인된 상태와 어긋나는 제3의 owner 표면이
     * 타입 수준에서 성립하지 않는다.
     *
     * 확정한 도형의 잉크 경계가 owner 페이지 밖이면(시작점이 선 잉크 돌출량 안쪽에서 시작) 페이지 안으로
     * 평행 이동해 커밋한다([ElementPageTranslation.translatedIntoPage]) — 이미 안이면 같은 인스턴스다. 페이지를 찾지 못하면 옮기지
     * 않는다.
     */
    fun commitShape() {
        viewModelScope.launch {
            try {
                val live = _liveShapeState.value ?: return@launch

                // 최소 크기 검증: 너무 작은 도형은 의도하지 않은 탭으로 간주.
                if (live.start.distanceTo(live.end) < MIN_SHAPE_SIZE_EMU) {
                    if (BuildConfig.DEBUG) {
                        logger.debug(TAG, "commitShape: shape too small, discarding")
                    }
                    discardDrawing()
                    return@launch
                }

                // ShapeEngine builder 로 immutable ShapeElement 산출. 시작점이 선 잉크 돌출량 안쪽에서
                // 시작했으면 잉크가 페이지 밖이다 — 확정 시 페이지 안으로 평행 이동한다.
                val built = shapeEngine.buildShape(
                    type = live.shapeType,
                    startEMU = live.start,
                    endEMU = live.end,
                    style = live.style
                )
                val element = ownerPageRect(live.ownerPageId)
                    ?.let { page -> pageTranslation.translatedIntoPage(built, page) as ShapeElement }
                    ?: built

                // EditorCommand.AddOverlay dispatch — Page.overlays 추가 + 격상 atomic transaction.
                editorViewModel.dispatch(
                    EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.Page(live.ownerPageId), element)
                )

                if (BuildConfig.DEBUG) {
                    logger.debug(
                        TAG,
                        "commitShape: dispatched AddOverlay(target=page(${live.ownerPageId.raw}), " +
                            "elementId=${element.id.raw}, shapeType=${element.shapeType})"
                    )
                }

                // 상태 초기화 — 그리기 완결.
                _liveShapeState.value = null
                _drawingBoundaryBlock.value = null
                _drawingMode.value = ShapeDrawingMode.IDLE
                _completedDrawings.value += 1

            } catch (e: Exception) {
                logger.error(TAG, "commitShape failed", e)
                discardDrawing()
            }
        }
    }

    /** owner 페이지 사각형 (page-local EMU) — 문서에 없으면 null. */
    private fun ownerPageRect(ownerPageId: PageId): RectEMU? =
        editorViewModel.document.value.findPage(ownerPageId)?.pageSettings?.pageSize?.toRectEMU()

    /**
     * 도형 그리기 취소 — DRAWING → IDLE. 그리지 않은 것이라 [completedDrawings] 를 늘리지 않는다(도형 도구 무장 유지).
     *
     * 두 번째 손가락으로 viewport 조작에 양보할 때, 시스템이 터치를 취소할 때, 그리는 중 입력 코루틴이 취소될 때 부른다.
     */
    fun cancelDrawing() {
        _liveShapeState.value = null
        _drawingBoundaryBlock.value = null
        _drawingMode.value = ShapeDrawingMode.IDLE
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "cancelDrawing")
        }
    }

    /**
     * 손을 떼어 마친 그리기를 도형 없이 끝낸다 — 너무 작음 폐기 · 확정 실패 복귀. DRAWING → IDLE 이고 그리기 완결이므로
     * [completedDrawings] 를 늘린다(도형 도구 무장 소비).
     */
    private fun discardDrawing() {
        _liveShapeState.value = null
        _drawingBoundaryBlock.value = null
        _drawingMode.value = ShapeDrawingMode.IDLE
        _completedDrawings.value += 1
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "discardDrawing")
        }
    }

    // ==================== 도형 선택/해제 (controller wrap) ====================

    /**
     * 도형 선택 — [ElementTransformController.select] 위임 + 선택 성공 시에만 도형 고유 스타일 백업.
     *
     * [ElementTransformController.select] 는 element 가 존재하지 않으면 no-op 으로 조용히 실패
     * 하므로, 백업은 select *이후* selectedId 가 실제로 set 된 경우에만 수행합니다(존재하지 않는
     * id 로 선택 시도 시 백업 0 — stale 백업으로 사용자의 스타일 선택이 deselect 시점에 조용히
     * revert 되는 것을 차단). 이 백업 / 복원은 도형 고유 거동으로 controller 의 thin forward 를
     * wrap 합니다.
     */
    fun selectShape(shapeId: ElementId) {
        controller.select(shapeId)
        // select 성공(selectedId non-null) 시에만 백업 — 미존재 id 의 no-op 실패 시 백업 0.
        if (controller.selectedId.value != null && _styleBeforeSelection == null) {
            _styleBeforeSelection = _currentStyle.value
        }
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "selectShape: ${shapeId.raw}")
        }
    }

    /**
     * 도형 선택 해제 — [ElementTransformController.deselect] 위임 후 도형 고유 스타일 복원.
     */
    fun deselectShape() {
        controller.deselect()
        _styleBeforeSelection?.let {
            _currentStyle.value = it
            _styleBeforeSelection = null
        }
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "deselectShape")
        }
    }

    /**
     * 선택된 도형 삭제 — [ElementTransformController.delete] 위임 (단일 RemoveOverlay dispatch +
     * deselect).
     */
    fun deleteSelectedShape() {
        controller.delete()
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "deleteSelectedShape")
        }
    }

    /**
     * 선택된 도형을 겹침 층 안에서 [reorder] 방향으로 옮긴다 — [ElementTransformController.reorder]
     * 위임 (단일 ReorderOverlay dispatch).
     */
    fun reorderSelectedShape(reorder: OverlayReorder) {
        controller.reorder(reorder)
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "reorderSelectedShape: $reorder")
        }
    }

    /**
     * context menu 신호 소거 — [ElementTransformController.dismissContextMenu] 위임
     * ([contextMenuRequest] 를 null 로 set).
     *
     * 메뉴 닫기 트리거 (액션 완료 / 외부 tap / back / 선택 해제) 가 controller 의 신호 소거를 VM
     * 메서드 경유로 호출하도록 캡슐화한다 — UI 가 [transformController] 를 직접 노출받지 않고
     * VM 표면 (삭제 메서드와 동일 일관성) 으로 닫기를 위임한다.
     */
    fun dismissContextMenu() {
        controller.dismissContextMenu()
    }

    // ==================== 도형 편집 ====================

    /**
     * 선택된 도형 스타일 변경 — 도형 고유 액션.
     *
     * controller 가 보유한 선택 element([ElementTransformController.selectedElement]) 의 style 만
     * 새 값으로 교체한 element 를 산출하여 [ElementTransformController.replace] 로 단일
     * [EditorCommand.ReplaceOverlay] dispatch + 핸들 캐시 동기 갱신합니다. 선택 element 가 없으면
     * no-op.
     *
     * # 내용-동일 dirty-guard (변경 0 = dispatch 0)
     *
     * 선택 element 의 현재 style 과 [style] 이 내용 동일이면 dispatch 를 생략합니다 —
     * ReplaceOverlay 는 내용 동일에도 Success + bufferable=false 라 매 호출 1 Undo entry 가
     * 쌓이므로(같은 값 재탭 / 무이동 Slider commit), 내용 비교로 차단합니다.
     * [ElementTransformController.finishTransform] 의 변환-0 dirty-guard 와 같은 계층(mutator
     * 직전)의 대칭 설계로, 스타일 경로엔 mode 신호가 없어 내용 비교가 그 등가물입니다.
     * 비교는 [ShapeStyle] data class 구조적 equality (`element.style == style`) 만 사용합니다 —
     * [ShapeElement] 는 plain class 라 element 전체 비교는 reference equality 가 되어 무의미하므로
     * 금지합니다.
     */
    fun updateSelectedStyle(style: ShapeStyle) {
        val element = controller.selectedElement.value ?: return
        if (element.style == style) return // 내용-동일 dirty-guard — Undo entry 무오염.
        val updated = ShapeElement(
            id = element.id,
            bounds = element.bounds,
            zOrder = element.zOrder,
            shapeType = element.shapeType,
            geometry = element.geometry,
            style = style,
            transform = element.transform
        )
        controller.replace(updated)
        if (BuildConfig.DEBUG) {
            logger.debug(TAG, "updateSelectedStyle: ${element.id.raw}")
        }
    }
}
