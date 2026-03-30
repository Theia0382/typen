package com.starpiece.docunote.application.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.shape.ShapeEngine
import com.starpiece.docunote.domain.shape.model.HandlePosition
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeTransform
import com.starpiece.docunote.domain.shape.model.ShapeType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 도형 모듈의 상태 머신
 *
 * HLD v1.2 섹션 6.3의 상태 다이어그램 구현.
 * ShapeViewModel의 현재 모드를 나타내며, 도형 조작의 단계를 관리합니다.
 *
 * 상태 전이:
 * - IDLE -> DRAWING: startDrawing()
 * - DRAWING -> IDLE: commitShape() / cancelDrawing()
 * - IDLE -> SELECTED: selectShape()
 * - SELECTED -> IDLE: deselectShape() / deleteSelectedShape()
 * - SELECTED -> MOVING: moveSelectedShape() (진행 중)
 * - SELECTED -> RESIZING: resizeSelectedShape() (진행 중)
 * - SELECTED -> ROTATING: rotateSelectedShape() (진행 중)
 * - MOVING/RESIZING/ROTATING -> SELECTED: 변환 완료
 */
enum class ShapeMode {
    /** 초기 상태: 도형 조작 없음 */
    IDLE,
    /** 도형 그리기 중 (Touch Down -> Move -> Up) */
    DRAWING,
    /** 도형 선택됨 (핸들 표시) */
    SELECTED,
    /** 선택된 도형 이동 중 */
    MOVING,
    /** 선택된 도형 크기 조절 중 */
    RESIZING,
    /** 선택된 도형 회전 중 */
    ROTATING
}

/**
 * 실시간 도형 프리뷰 상태
 *
 * ShapeLayer Composable에 전달되는 상태 데이터입니다.
 * 사용자가 터치/드래그로 도형을 그리고 있는 동안의 실시간 상태를 나타냅니다.
 * State Hoisting 패턴: 상태는 ViewModel이 관리하고, UI는 읽기만 합니다.
 *
 * @property shapeType 그리기 중인 도형 타입
 * @property start 시작점 (EMU, Touch Down 위치)
 * @property end 현재 끝점 (EMU, 최신 Touch Move 위치)
 * @property style 적용할 도형 스타일
 */
data class LiveShapeState(
    val shapeType: ShapeType,
    val start: PointEMU,
    val end: PointEMU,
    val style: ShapeStyle
)

/**
 * 도형 상태 관리 ViewModel (DOCUNOTE-21 Stage 6)
 *
 * Application Layer에서 UI(ShapeLayer, EditorCanvas)와
 * Domain Layer(ShapeEngine)를 연결합니다.
 *
 * 패턴 참조: HandwritingViewModel (application/viewmodel/HandwritingViewModel.kt:54)
 *
 * 책임:
 * - 도형 모드(ShapeMode) 상태 머신 관리
 * - 실시간 도형 프리뷰 상태(LiveShapeState) 관리
 * - 도형 그리기 흐름 (startDrawing -> updateDrawing -> commitShape/cancelDrawing)
 * - 도형 선택/편집 흐름 (selectShape -> move/resize/rotate -> deselectShape)
 * - 히트 테스트 위임 (ShapeEngine.findShapeAt)
 * - 현재 도형 타입/스타일 설정 (도구 패널 연동)
 *
 * 상태 머신:
 *   IDLE -> DRAWING -> IDLE (commitShape/cancelDrawing)
 *   IDLE -> SELECTED (selectShape)
 *   SELECTED -> IDLE (deselectShape/deleteSelectedShape)
 *   SELECTED -> MOVING/RESIZING/ROTATING -> SELECTED (변환 완료)
 *
 * Architecture:
 * - Presentation Layer ViewModel
 * - ShapeEngine 인터페이스에 의존 (DIP)
 * - TextEditorEngine에 의존 (현재 Paragraph 접근)
 * - ShapeLayer -> ShapeViewModel -> ShapeEngine -> Document 흐름
 *
 * @property shapeEngine 도형 CRUD 엔진 (DIP: 인터페이스에 의존)
 * @property textEditorEngine 텍스트 편집 엔진 (커서 위치 및 Document 접근)
 */
class ShapeViewModel(
    private val shapeEngine: ShapeEngine,
    private val textEditorEngine: TextEditorEngine
) : ViewModel() {

    companion object {
        private const val TAG = "ShapeViewModel"

        /**
         * 최소 도형 크기 (EMU)
         *
         * 이 크기 미만의 도형은 의도하지 않은 탭으로 간주하고 무시합니다.
         * 91440 EMU = 약 1mm
         */
        private const val MIN_SHAPE_SIZE_EMU = 91440.0
    }

    // ==================== StateFlow ====================

    private val _shapeMode = MutableStateFlow(ShapeMode.IDLE)
    /**
     * 현재 도형 모드 (읽기 전용)
     *
     * ShapeLayer, EditorCanvas에서 collectAsState()로 수집하여
     * 모드에 따른 조건부 렌더링을 수행합니다.
     */
    val shapeMode: StateFlow<ShapeMode> = _shapeMode.asStateFlow()

    private val _selectedShapeType = MutableStateFlow(ShapeType.RECTANGLE)
    /**
     * 현재 선택된 도형 타입 (읽기 전용)
     *
     * 도구 패널에서 변경합니다. 새 도형 그리기 시 이 타입으로 생성됩니다.
     */
    val selectedShapeType: StateFlow<ShapeType> = _selectedShapeType.asStateFlow()

    private val _currentStyle = MutableStateFlow(ShapeStyle.DEFAULT)
    /** 도형 선택 전 기본 스타일 백업 (선택 해제 시 복원용) */
    private var _styleBeforeSelection: ShapeStyle? = null
    /**
     * 현재 도형 스타일 (읽기 전용)
     *
     * 새 도형 생성 시 적용되는 기본 스타일입니다.
     * 도형 선택 시 해당 도형의 스타일로 동기화됩니다.
     */
    val currentStyle: StateFlow<ShapeStyle> = _currentStyle.asStateFlow()

    private val _selectedShapeId = MutableStateFlow<String?>(null)
    /**
     * 현재 선택된 도형 ID (읽기 전용)
     *
     * null이면 선택된 도형 없음. ShapeLayer에서 선택 표시 렌더링에 사용합니다.
     */
    val selectedShapeId: StateFlow<String?> = _selectedShapeId.asStateFlow()

    private val _liveShapeState = MutableStateFlow<LiveShapeState?>(null)
    /**
     * 실시간 도형 프리뷰 상태 (읽기 전용)
     *
     * 그리기 중에만 non-null. ShapeLayer에서 프리뷰 렌더링에 사용합니다.
     */
    val liveShapeState: StateFlow<LiveShapeState?> = _liveShapeState.asStateFlow()

    private val _selectedShapeElement = MutableStateFlow<ShapeElement?>(null)
    /**
     * 선택된 도형 요소 (읽기 전용)
     *
     * 핸들 렌더링 및 도형 정보 표시에 사용합니다.
     * selectShape()에서 설정, deselectShape()에서 null로 초기화됩니다.
     */
    val selectedShapeElement: StateFlow<ShapeElement?> = _selectedShapeElement.asStateFlow()

    // ==================== 도형 타입/스타일 선택 ====================

    /**
     * 도형 타입 변경
     *
     * 도구 패널에서 사용자가 도형 타입을 선택할 때 호출됩니다.
     * 다음 그리기 시 이 타입의 도형이 생성됩니다.
     *
     * @param type 새 도형 타입
     */
    fun setShapeType(type: ShapeType) {
        _selectedShapeType.value = type
        Log.d(TAG, "setShapeType: $type")
    }

    /**
     * 도형 스타일 변경
     *
     * 스타일 패널에서 사용자가 선/채우기 스타일을 변경할 때 호출됩니다.
     * 다음 그리기 시 이 스타일이 적용됩니다.
     *
     * @param style 새 도형 스타일
     */
    fun setStyle(style: ShapeStyle) {
        _currentStyle.value = style
        Log.d(TAG, "setStyle: lineColor=${style.lineStyle.color}, lineWidth=${style.lineStyle.width}")
    }

    // ==================== 도형 그리기 ====================

    /**
     * 도형 그리기 시작 (Touch Down)
     *
     * UnifiedGestureLayer -> EditorCanvas -> ShapeViewModel 흐름으로 호출됩니다.
     * ShapeMode를 DRAWING으로 전환하고, LiveShapeState를 초기화합니다.
     *
     * 상태 전이: IDLE -> DRAWING
     *
     * @param startEMU 시작점 (EMU, 좌표 변환 완료된 EMU 좌표)
     */
    fun startDrawing(startEMU: PointEMU) {
        _shapeMode.value = ShapeMode.DRAWING
        _liveShapeState.value = LiveShapeState(
            shapeType = _selectedShapeType.value,
            start = startEMU,
            end = startEMU,
            style = _currentStyle.value
        )
        Log.d(TAG, "startDrawing at $startEMU, type=${_selectedShapeType.value}")
    }

    /**
     * 도형 그리기 업데이트 (Touch Move)
     *
     * liveShapeState의 end를 업데이트하여 ShapeLayer에서 실시간 프리뷰를 렌더링합니다.
     * DRAWING 모드에서만 동작합니다.
     *
     * @param currentEMU 현재 터치 위치 (EMU)
     */
    fun updateDrawing(currentEMU: PointEMU) {
        val current = _liveShapeState.value ?: return
        _liveShapeState.value = current.copy(end = currentEMU)
    }

    /**
     * 도형 그리기 확정 (Touch Up)
     *
     * 흐름:
     * 1. liveShapeState에서 start/end 추출
     * 2. 최소 크기 검증 (MIN_SHAPE_SIZE_EMU 미만이면 무시)
     * 3. 대상 Paragraph 결정 (파라미터 또는 현재 커서 위치)
     * 4. ShapeEngine.createShape() 호출
     * 5. liveShapeState 초기화 및 IDLE 전환
     *
     * 상태 전이: DRAWING -> IDLE
     *
     * @param paragraph 대상 Paragraph (null이면 현재 커서 위치의 Paragraph 사용)
     */
    fun commitShape(paragraph: com.starpiece.docunote.domain.document.model.Paragraph? = null) {
        viewModelScope.launch {
            try {
                val live = _liveShapeState.value ?: return@launch

                // 최소 크기 검증: 너무 작은 도형은 의도하지 않은 탭으로 간주
                if (live.start.distanceTo(live.end) < MIN_SHAPE_SIZE_EMU) {
                    Log.d(TAG, "commitShape: shape too small, discarding")
                    cancelDrawing()
                    return@launch
                }

                // 대상 Paragraph 결정
                val targetParagraph = paragraph
                    ?: textEditorEngine.getCursorPosition().paragraph

                // ShapeEngine을 통해 도형 생성 및 Document에 추가
                val shape = shapeEngine.createShape(
                    type = live.shapeType,
                    startEMU = live.start,
                    endEMU = live.end,
                    style = live.style,
                    targetParagraph = targetParagraph
                )

                Log.d(TAG, "commitShape: created ${shape.shapeType} id=${shape.id}")

                // 상태 초기화
                _liveShapeState.value = null
                _shapeMode.value = ShapeMode.IDLE

            } catch (e: Exception) {
                Log.e(TAG, "commitShape failed", e)
                cancelDrawing()
            }
        }
    }

    /**
     * 도형 그리기 취소
     *
     * liveShapeState를 null로 초기화하고 IDLE 모드로 전환합니다.
     * 사용자가 그리기를 도중에 취소하거나, commitShape에서 오류 발생 시 호출됩니다.
     *
     * 상태 전이: DRAWING -> IDLE
     */
    fun cancelDrawing() {
        _liveShapeState.value = null
        _shapeMode.value = ShapeMode.IDLE
        Log.d(TAG, "cancelDrawing")
    }

    // ==================== 도형 선택/해제 ====================

    /**
     * 도형 선택
     *
     * ShapeEngine에서 도형을 조회하여 선택 상태로 전환합니다.
     * 선택된 도형의 스타일이 현재 스타일로 동기화됩니다.
     *
     * 상태 전이: IDLE -> SELECTED
     *
     * @param shapeId 선택할 도형 ID
     */
    fun selectShape(shapeId: String) {
        val shape = shapeEngine.getShape(shapeId) ?: return
        // 선택 전 기본 스타일 백업 (최초 선택 시에만)
        if (_styleBeforeSelection == null) {
            _styleBeforeSelection = _currentStyle.value
        }
        _selectedShapeId.value = shapeId
        _selectedShapeElement.value = shape
        _shapeMode.value = ShapeMode.SELECTED
        Log.d(TAG, "selectShape: $shapeId (${shape.shapeType})")
    }

    /**
     * 도형 선택 해제
     *
     * 모든 선택 상태를 초기화하고 IDLE 모드로 전환합니다.
     *
     * 상태 전이: SELECTED -> IDLE
     */
    fun deselectShape() {
        _selectedShapeId.value = null
        _selectedShapeElement.value = null
        _shapeMode.value = ShapeMode.IDLE
        // 선택 전 기본 스타일 복원
        _styleBeforeSelection?.let {
            _currentStyle.value = it
            _styleBeforeSelection = null
        }
        Log.d(TAG, "deselectShape")
    }

    /**
     * 선택된 도형 삭제
     *
     * 현재 선택된 도형을 ShapeEngine을 통해 Document에서 제거하고,
     * 선택 상태를 해제합니다.
     *
     * 상태 전이: SELECTED -> IDLE
     */
    fun deleteSelectedShape() {
        viewModelScope.launch {
            val shapeId = _selectedShapeId.value ?: return@launch
            if (shapeEngine.deleteShape(shapeId)) {
                Log.d(TAG, "deleteSelectedShape: $shapeId")
                deselectShape()
            } else {
                Log.w(TAG, "deleteSelectedShape: failed for $shapeId")
            }
        }
    }

    // ==================== 도형 편집 ====================

    /**
     * 선택된 도형 스타일 변경
     *
     * 선택된 도형의 스타일을 즉시 업데이트합니다.
     * 스타일 패널에서 선/채우기 속성 변경 시 호출됩니다.
     *
     * @param style 새 도형 스타일
     */
    fun updateSelectedStyle(style: ShapeStyle) {
        viewModelScope.launch {
            val shapeId = _selectedShapeId.value ?: return@launch
            if (shapeEngine.updateStyle(shapeId, style)) {
                // 기본 스타일(_currentStyle)은 변경하지 않음 — 선택 해제 시 원래 상태 복원
                refreshSelectedShape()
                Log.d(TAG, "updateSelectedStyle: $shapeId")
            } else {
                Log.w(TAG, "updateSelectedStyle: failed for $shapeId")
            }
        }
    }

    /**
     * 선택된 도형 이동
     *
     * ShapeTransform을 이용하여 도형을 이동합니다.
     * 터치 드래그 이벤트에서 delta 값을 전달받아 처리합니다.
     *
     * 상태 전이: SELECTED -> MOVING -> SELECTED
     *
     * @param deltaX X 이동량 (EMU)
     * @param deltaY Y 이동량 (EMU)
     */
    fun moveSelectedShape(deltaX: Int, deltaY: Int) {
        viewModelScope.launch {
            val shapeId = _selectedShapeId.value ?: return@launch
            _shapeMode.value = ShapeMode.MOVING
            val moveTransform = ShapeTransform(offsetX = deltaX, offsetY = deltaY)
            if (shapeEngine.applyTransform(shapeId, moveTransform)) {
                refreshSelectedShape()
                Log.d(TAG, "moveSelectedShape: $shapeId delta=($deltaX, $deltaY)")
            } else {
                Log.w(TAG, "moveSelectedShape: failed for $shapeId")
            }
            _shapeMode.value = ShapeMode.SELECTED
        }
    }

    /**
     * 선택된 도형 크기 조절
     *
     * 드래그 중인 핸들의 위치에 따라 도형의 geometry를 조정합니다.
     * 핸들 위치별로 영향을 받는 꼭짓점이 다릅니다.
     *
     * 상태 전이: SELECTED -> RESIZING -> SELECTED
     *
     * @param handle 드래그 중인 핸들 위치
     * @param deltaX X 변화량 (EMU)
     * @param deltaY Y 변화량 (EMU)
     */
    fun resizeSelectedShape(handle: HandlePosition, deltaX: Int, deltaY: Int) {
        viewModelScope.launch {
            val shapeId = _selectedShapeId.value ?: return@launch
            val shape = shapeEngine.getShape(shapeId) ?: return@launch
            _shapeMode.value = ShapeMode.RESIZING

            val oldBounds = shape.geometry.calculateBounds()
            val newGeometry = calculateResizedGeometry(shape, handle, deltaX, deltaY)

            if (shapeEngine.updateGeometry(shapeId, newGeometry)) {
                // 회전된 도형: geometry 중심 이동에 의한 시각적 밀림 보정
                // compensation = dc * (R(θ) - I) → θ=0이면 보정 없음
                val rotation = shape.transform.rotation
                if (rotation != 0f) {
                    val newBounds = newGeometry.calculateBounds()
                    val dcx = (newBounds.centerX - oldBounds.centerX).toDouble()
                    val dcy = (newBounds.centerY - oldBounds.centerY).toDouble()
                    val rad = Math.toRadians(rotation.toDouble())
                    val cosR = kotlin.math.cos(rad)
                    val sinR = kotlin.math.sin(rad)
                    val compX = (dcx * (cosR - 1.0) - dcy * sinR).toInt()
                    val compY = (dcx * sinR + dcy * (cosR - 1.0)).toInt()
                    if (compX != 0 || compY != 0) {
                        shapeEngine.applyTransform(shapeId, ShapeTransform(offsetX = compX, offsetY = compY))
                    }
                }
                refreshSelectedShape()
                Log.d(TAG, "resizeSelectedShape: $shapeId handle=$handle delta=($deltaX, $deltaY)")
            } else {
                Log.w(TAG, "resizeSelectedShape: failed for $shapeId")
            }
            _shapeMode.value = ShapeMode.SELECTED
        }
    }

    /**
     * 선택된 도형 회전
     *
     * ShapeTransform의 rotation을 이용하여 도형을 회전합니다.
     *
     * 상태 전이: SELECTED -> ROTATING -> SELECTED
     *
     * @param angleDelta 회전 각도 변화량 (도 단위, 시계 방향 양수)
     */
    fun rotateSelectedShape(angleDelta: Float) {
        viewModelScope.launch {
            val shapeId = _selectedShapeId.value ?: return@launch
            _shapeMode.value = ShapeMode.ROTATING
            val rotateTransform = ShapeTransform(rotation = angleDelta)
            if (shapeEngine.applyTransform(shapeId, rotateTransform)) {
                refreshSelectedShape()
                Log.d(TAG, "rotateSelectedShape: $shapeId angleDelta=$angleDelta")
            } else {
                Log.w(TAG, "rotateSelectedShape: failed for $shapeId")
            }
            _shapeMode.value = ShapeMode.SELECTED
        }
    }

    // ==================== 히트 테스트 ====================

    /**
     * 지정 좌표의 도형 검색 (탭 히트 테스트)
     *
     * Document 전체에서 해당 EMU 좌표를 포함하는 도형을 검색합니다.
     * 여러 도형이 겹치는 경우 Z-order 상위(나중에 추가된) 도형의 ID를 반환합니다.
     *
     * 사용 시나리오:
     * - ShapeDrawing 모드에서 터치 탭 시 도형 선택 판단
     * - EditorCanvas에서 좌표 변환 후 EMU 좌표를 전달
     *
     * @param x X좌표 (EMU)
     * @param y Y좌표 (EMU)
     * @return 해당 위치의 ShapeElement ID, 없으면 null
     */
    fun hitTest(x: Int, y: Int): String? {
        return shapeEngine.findShapeAt(x, y)?.id
    }

    // ==================== Private ====================

    /**
     * 선택된 도형 상태 갱신
     *
     * 도형 수정(이동, 크기 조절, 회전, 스타일 변경) 후
     * StateFlow를 업데이트하여 UI 재구성을 트리거합니다.
     *
     * ShapeEngineImpl의 data class 교체 패턴에 의해
     * 수정된 도형은 새 인스턴스이므로, getShape()으로 최신 인스턴스를 조회합니다.
     */
    private fun refreshSelectedShape() {
        val shapeId = _selectedShapeId.value ?: return
        _selectedShapeElement.value = shapeEngine.getShape(shapeId)
    }

    /**
     * 핸들 기반 크기 조절 geometry 계산
     *
     * 핸들 위치에 따라 vertices를 조정합니다.
     * 2-vertex 도형(RECTANGLE, ELLIPSE, TEXT_BOX)은 topLeft/bottomRight를 조정하고,
     * 선형 도형(LINE, ARROW)은 시작점/끝점을 개별 이동합니다.
     *
     * 핸들별 동작:
     * - TOP_LEFT: topLeft.x += deltaX, topLeft.y += deltaY
     * - TOP_CENTER: topLeft.y += deltaY
     * - TOP_RIGHT: topLeft.y += deltaY, bottomRight.x += deltaX
     * - MIDDLE_LEFT: topLeft.x += deltaX
     * - MIDDLE_RIGHT: bottomRight.x += deltaX
     * - BOTTOM_LEFT: topLeft.x += deltaX, bottomRight.y += deltaY
     * - BOTTOM_CENTER: bottomRight.y += deltaY
     * - BOTTOM_RIGHT: bottomRight.x += deltaX, bottomRight.y += deltaY
     * - LINE_START: vertices[0] += (deltaX, deltaY)
     * - LINE_END: vertices[1] += (deltaX, deltaY)
     * - ROTATION: geometry 변경 없음 (rotateSelectedShape에서 처리)
     *
     * @param shape 대상 ShapeElement
     * @param handle 드래그 중인 핸들
     * @param deltaX X 변화량 (EMU)
     * @param deltaY Y 변화량 (EMU)
     * @return 조정된 ShapeGeometry
     */
    private fun calculateResizedGeometry(
        shape: ShapeElement,
        handle: HandlePosition,
        deltaX: Int,
        deltaY: Int
    ): ShapeGeometry {
        // 회전된 도형의 경우, 화면 delta를 geometry 로컬 공간으로 역회전
        val rotation = shape.transform.rotation
        val localDeltaX: Int
        val localDeltaY: Int
        if (rotation != 0f) {
            val rad = -Math.toRadians(rotation.toDouble())
            localDeltaX = (deltaX * kotlin.math.cos(rad) - deltaY * kotlin.math.sin(rad)).toInt()
            localDeltaY = (deltaX * kotlin.math.sin(rad) + deltaY * kotlin.math.cos(rad)).toInt()
        } else {
            localDeltaX = deltaX
            localDeltaY = deltaY
        }

        // POLYGON: 바운딩 박스 기반 비례 스케일링 (3+ vertices)
        if (shape.shapeType == ShapeType.POLYGON && shape.geometry.vertices.size > 2) {
            return resizePolygonGeometry(shape, handle, localDeltaX, localDeltaY)
        }

        val nv = shape.geometry.normalizedVertices()
        if (nv.size < 2) return shape.geometry

        val topLeft = nv[0]
        val bottomRight = nv[1]

        val newTopLeft: PointEMU
        val newBottomRight: PointEMU

        when (handle) {
            HandlePosition.TOP_LEFT -> {
                newTopLeft = PointEMU(topLeft.x + localDeltaX, topLeft.y + localDeltaY)
                newBottomRight = bottomRight
            }
            HandlePosition.TOP_CENTER -> {
                newTopLeft = PointEMU(topLeft.x, topLeft.y + localDeltaY)
                newBottomRight = bottomRight
            }
            HandlePosition.TOP_RIGHT -> {
                newTopLeft = PointEMU(topLeft.x, topLeft.y + localDeltaY)
                newBottomRight = PointEMU(bottomRight.x + localDeltaX, bottomRight.y)
            }
            HandlePosition.MIDDLE_LEFT -> {
                newTopLeft = PointEMU(topLeft.x + localDeltaX, topLeft.y)
                newBottomRight = bottomRight
            }
            HandlePosition.MIDDLE_RIGHT -> {
                newTopLeft = topLeft
                newBottomRight = PointEMU(bottomRight.x + localDeltaX, bottomRight.y)
            }
            HandlePosition.BOTTOM_LEFT -> {
                newTopLeft = PointEMU(topLeft.x + localDeltaX, topLeft.y)
                newBottomRight = PointEMU(bottomRight.x, bottomRight.y + localDeltaY)
            }
            HandlePosition.BOTTOM_CENTER -> {
                newTopLeft = topLeft
                newBottomRight = PointEMU(bottomRight.x, bottomRight.y + localDeltaY)
            }
            HandlePosition.BOTTOM_RIGHT -> {
                newTopLeft = topLeft
                newBottomRight = PointEMU(bottomRight.x + localDeltaX, bottomRight.y + localDeltaY)
            }
            HandlePosition.LINE_START -> {
                // 선형 도형: 시작점만 이동 (로컬 delta 적용)
                return shape.geometry.copy(
                    vertices = listOf(
                        shape.geometry.vertices[0].offset(localDeltaX, localDeltaY),
                        shape.geometry.vertices[1]
                    )
                )
            }
            HandlePosition.LINE_END -> {
                // 선형 도형: 끝점만 이동 (로컬 delta 적용)
                return shape.geometry.copy(
                    vertices = listOf(
                        shape.geometry.vertices[0],
                        shape.geometry.vertices[1].offset(localDeltaX, localDeltaY)
                    )
                )
            }
            HandlePosition.ROTATION -> {
                // 회전은 rotateSelectedShape()에서 처리, geometry 변경 없음
                return shape.geometry
            }
        }

        return shape.geometry.copy(vertices = listOf(newTopLeft, newBottomRight))
    }

    /**
     * POLYGON 전용 리사이즈: 바운딩 박스 기반 비례 스케일링
     *
     * 핸들 드래그로 바운딩 박스가 변하면, 모든 꼭짓점을
     * 기존 바운딩 박스 내 상대 비율을 유지하며 새 바운딩 박스로 매핑합니다.
     */
    private fun resizePolygonGeometry(
        shape: ShapeElement,
        handle: HandlePosition,
        deltaX: Int,
        deltaY: Int
    ): ShapeGeometry {
        val oldBounds = shape.geometry.calculateBounds()
        val oldW = oldBounds.width.toDouble()
        val oldH = oldBounds.height.toDouble()
        if (oldW == 0.0 || oldH == 0.0) return shape.geometry

        // 핸들에 따라 새 바운딩 박스 계산
        var newLeft = oldBounds.left
        var newTop = oldBounds.top
        var newRight = oldBounds.right
        var newBottom = oldBounds.bottom

        when (handle) {
            HandlePosition.TOP_LEFT -> { newLeft += deltaX; newTop += deltaY }
            HandlePosition.TOP_CENTER -> { newTop += deltaY }
            HandlePosition.TOP_RIGHT -> { newRight += deltaX; newTop += deltaY }
            HandlePosition.MIDDLE_LEFT -> { newLeft += deltaX }
            HandlePosition.MIDDLE_RIGHT -> { newRight += deltaX }
            HandlePosition.BOTTOM_LEFT -> { newLeft += deltaX; newBottom += deltaY }
            HandlePosition.BOTTOM_CENTER -> { newBottom += deltaY }
            HandlePosition.BOTTOM_RIGHT -> { newRight += deltaX; newBottom += deltaY }
            else -> return shape.geometry
        }

        val newW = (newRight - newLeft).toDouble()
        val newH = (newBottom - newTop).toDouble()
        if (newW <= 0 || newH <= 0) return shape.geometry

        // 각 꼭짓점을 바운딩 박스 내 비율로 매핑
        val newVertices = shape.geometry.vertices.map { v ->
            val ratioX = (v.x - oldBounds.left).toDouble() / oldW
            val ratioY = (v.y - oldBounds.top).toDouble() / oldH
            PointEMU(
                (newLeft + ratioX * newW).toInt(),
                (newTop + ratioY * newH).toInt()
            )
        }

        return shape.geometry.copy(vertices = newVertices)
    }
}
