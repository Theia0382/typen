package com.starpiece.docunote.application.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.ShapeEngine
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 도형 모듈의 상태 머신 — Page-First Domain Model v2 정합 (DOCUNOTE-158 Stage 3).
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
 * 실시간 도형 프리뷰 상태 — ShapeLayer Composable 에 전달되는 State Hoisting payload.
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
 * 도형 상태 관리 ViewModel — Page-First Domain Model v2 정합 (DOCUNOTE-158 Stage 3).
 *
 * # 책임
 *
 * - 도형 [ShapeElement] 산출 + [EditorViewModel] 위임 (Page.overlays 추가는
 *   [EditorCommand.AddOverlay] dispatch 로 통합 — 격상 atomic transaction 트리거 가능).
 * - 도형 모드 ([ShapeMode]) 상태 머신 관리.
 * - 실시간 도형 프리뷰 상태 ([LiveShapeState]) 관리 — Compose State 친화적 흐름.
 * - 도형 선택 / 이동 / 크기 조절 / 회전 / 삭제 — Document immutable copy-on-write 로 새
 *   인스턴스 산출 후 [EditorViewModel.setDocument] 갱신 (HandwritingViewModel.eraseStrokeElementsAt
 *   패턴 정합).
 * - 히트 테스트 — Document 안 모든 [Page.overlays] 의 [ShapeElement] 를 traversal.
 *
 * # v1 → v2 마이그레이션 (DOCUNOTE-158 Stage 3 — Tier B-2)
 *
 * - v1 `ShapeElement: ParagraphElement` (Paragraph.elements 보유) → v2 [ShapeElement] :
 *   [com.starpiece.docunote.domain.document.model.PageElement] (Page.overlays 보유) 정합.
 * - v1 `TextEditorEngine` 직접 의존 → [EditorViewModel] 만 의존 (단일 dispatch 진입점).
 * - v1 `Paragraph.addElement` / `Paragraph.removeElement` 직접 mutation → [EditorCommand.AddOverlay]
 *   dispatch (격상 atomic transaction 트리거 가능 — EphemeralPage → PermanentPage 시 PageId 승계 I-FP3).
 * - v1 `ShapeEngine.createShape(targetParagraph)` 패턴 폐기 → v2 [ShapeEngine.buildShape]
 *   builder-only 패턴 (Document mutation 책임 제거).
 * - v1 `ShapeEngine.updateGeometry` / `updateStyle` / `applyTransform` / `deleteShape`
 *   / `findShapeAt` / `getShape` 패턴 폐기 → ViewModel 안 immutable copy-on-write helper
 *   로 흡수 (HandwritingViewModel.eraseStrokeElementsAt 패턴).
 * - v1 `String` shapeId → v2 [ElementId] 정합.
 *
 * # 상태 머신
 *
 * IDLE → DRAWING → IDLE (commitShape / cancelDrawing)
 * IDLE → SELECTED (selectShape)
 * SELECTED → IDLE (deselectShape / deleteSelectedShape)
 * SELECTED → MOVING / RESIZING / ROTATING → SELECTED (변환 완료)
 *
 * @property shapeEngine 도형 빌더 엔진 (DIP — interface 의존, builder-only 책임).
 * @property editorViewModel [EditorCommand] dispatch + [Document] 상태 SSoT.
 *
 * @see ShapeElement
 * @see EditorCommand.AddOverlay
 * @see EditorViewModel
 */
class ShapeViewModel(
    private val shapeEngine: ShapeEngine,
    private val editorViewModel: EditorViewModel
) : ViewModel() {

    companion object {
        private const val TAG = "ShapeViewModel"

        /**
         * 최소 도형 크기 (EMU). 이 크기 미만의 도형은 의도하지 않은 탭으로 간주하고 무시
         * 합니다. 91440 EMU = 약 1mm.
         */
        private const val MIN_SHAPE_SIZE_EMU = 91440.0
    }

    // ==================== StateFlow ====================

    private val _shapeMode = MutableStateFlow(ShapeMode.IDLE)
    val shapeMode: StateFlow<ShapeMode> = _shapeMode.asStateFlow()

    private val _selectedShapeType = MutableStateFlow(ShapeType.RECTANGLE)
    val selectedShapeType: StateFlow<ShapeType> = _selectedShapeType.asStateFlow()

    private val _currentStyle = MutableStateFlow(ShapeStyle.DEFAULT)
    /** 도형 선택 전 기본 스타일 백업 (선택 해제 시 복원용). */
    private var _styleBeforeSelection: ShapeStyle? = null
    val currentStyle: StateFlow<ShapeStyle> = _currentStyle.asStateFlow()

    private val _selectedShapeId = MutableStateFlow<ElementId?>(null)
    val selectedShapeId: StateFlow<ElementId?> = _selectedShapeId.asStateFlow()

    private val _liveShapeState = MutableStateFlow<LiveShapeState?>(null)
    val liveShapeState: StateFlow<LiveShapeState?> = _liveShapeState.asStateFlow()

    private val _selectedShapeElement = MutableStateFlow<ShapeElement?>(null)
    val selectedShapeElement: StateFlow<ShapeElement?> = _selectedShapeElement.asStateFlow()

    /**
     * Document 의 모든 [ShapeElement] 집계 (UI 렌더링 source) — HandwritingViewModel.allStrokeElements
     * 패턴 정합.
     */
    val allShapeElements: StateFlow<List<ShapeElement>> = editorViewModel.document
        .map { document -> collectAllShapeElements(document) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = collectAllShapeElements(editorViewModel.document.value)
        )

    // ==================== 도형 타입/스타일 선택 ====================

    fun setShapeType(type: ShapeType) {
        _selectedShapeType.value = type
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "setShapeType: $type")
        }
    }

    fun setStyle(style: ShapeStyle) {
        _currentStyle.value = style
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "setStyle: lineColor=${style.lineStyle.color}, lineWidth=${style.lineStyle.width}")
        }
    }

    // ==================== 도형 그리기 ====================

    /**
     * 도형 그리기 시작 (Touch Down). 상태 전이: IDLE → DRAWING.
     */
    fun startDrawing(startEMU: PointEMU) {
        _shapeMode.value = ShapeMode.DRAWING
        _liveShapeState.value = LiveShapeState(
            shapeType = _selectedShapeType.value,
            start = startEMU,
            end = startEMU,
            style = _currentStyle.value
        )
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "startDrawing at $startEMU, type=${_selectedShapeType.value}")
        }
    }

    /**
     * 도형 그리기 업데이트 (Touch Move) — DRAWING 모드 에서만 동작.
     */
    fun updateDrawing(currentEMU: PointEMU) {
        val current = _liveShapeState.value ?: return
        _liveShapeState.value = current.copy(end = currentEMU)
    }

    /**
     * 도형 그리기 확정 (Touch Up) — [ShapeElement] 산출 + [EditorCommand.AddOverlay] dispatch.
     *
     * 상태 전이: DRAWING → IDLE.
     *
     * @param targetPageId 도형이 추가될 [Page.id]. 호출자 (UI) 가 입력 좌표 기반으로 사전
     *                     식별하여 전달합니다.
     */
    fun commitShape(targetPageId: PageId) {
        viewModelScope.launch {
            try {
                val live = _liveShapeState.value ?: return@launch

                // 최소 크기 검증: 너무 작은 도형은 의도하지 않은 탭으로 간주.
                if (live.start.distanceTo(live.end) < MIN_SHAPE_SIZE_EMU) {
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "commitShape: shape too small, discarding")
                    }
                    cancelDrawing()
                    return@launch
                }

                // ShapeEngine builder 로 immutable ShapeElement 산출.
                val element = shapeEngine.buildShape(
                    type = live.shapeType,
                    startEMU = live.start,
                    endEMU = live.end,
                    style = live.style
                )

                // EditorCommand.AddOverlay dispatch — Page.overlays 추가 + 격상 atomic transaction.
                editorViewModel.dispatch(EditorCommand.AddOverlay(targetPageId, element))

                if (BuildConfig.DEBUG) {
                    Log.d(
                        TAG,
                        "commitShape: dispatched AddOverlay(pageId=${targetPageId.raw}, " +
                            "elementId=${element.id.raw}, shapeType=${element.shapeType})"
                    )
                }

                // 상태 초기화.
                _liveShapeState.value = null
                _shapeMode.value = ShapeMode.IDLE

            } catch (e: Exception) {
                Log.e(TAG, "commitShape failed", e)
                cancelDrawing()
            }
        }
    }

    /**
     * 도형 그리기 취소 — DRAWING → IDLE.
     */
    fun cancelDrawing() {
        _liveShapeState.value = null
        _shapeMode.value = ShapeMode.IDLE
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "cancelDrawing")
        }
    }

    // ==================== 도형 선택/해제 ====================

    /**
     * 도형 선택 — Document traversal 로 [ShapeElement] 조회 후 SELECTED 모드로 전환.
     */
    fun selectShape(shapeId: ElementId) {
        val element = findShapeElement(editorViewModel.document.value, shapeId) ?: return
        if (_styleBeforeSelection == null) {
            _styleBeforeSelection = _currentStyle.value
        }
        _selectedShapeId.value = shapeId
        _selectedShapeElement.value = element
        _shapeMode.value = ShapeMode.SELECTED
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "selectShape: ${shapeId.raw} (${element.shapeType})")
        }
    }

    fun deselectShape() {
        _selectedShapeId.value = null
        _selectedShapeElement.value = null
        _shapeMode.value = ShapeMode.IDLE
        _styleBeforeSelection?.let {
            _currentStyle.value = it
            _styleBeforeSelection = null
        }
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "deselectShape")
        }
    }

    /**
     * 선택된 도형 삭제 — [EditorCommand.RemoveOverlay] dispatch (DOCUNOTE-179 Stage 4).
     *
     * # DOCUNOTE-179 Stage 4 — RemoveOverlay dispatch 정합
     *
     * 본 메서드는 [EditorViewModel.setDocument] 직접 우회 path 를 폐기하고
     * [EditorCommand.RemoveOverlay] dispatch 로 통합 (Editor spec v0.6 §5.4 dispatch 정책).
     * EditorEngine 의 4-step atomic transaction 을 거치며 Undo / Redo / autoSave / version
     * 통합이 자동 보장됩니다.
     *
     * owner pageId 식별 path — selected shape 가 어떤 [PermanentPage] 의 [Page.overlays]
     * 에 속하는지 [Document.pages] traversal 로 식별. EphemeralPage 는 invariant I-EP1
     * (overlays 항상 empty) 로 매칭 불가하므로 자연 PermanentPage 만 hit.
     */
    fun deleteSelectedShape() {
        val shapeId = _selectedShapeId.value ?: return
        val ownerPageId = findOwnerPageId(editorViewModel.document.value, shapeId) ?: return
        editorViewModel.dispatch(EditorCommand.RemoveOverlay(ownerPageId, shapeId))
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "deleteSelectedShape: dispatched RemoveOverlay(pageId=${ownerPageId.raw}, elementId=${shapeId.raw})")
        }
        deselectShape()
    }

    /**
     * [elementId] 가 속한 [PermanentPage] 의 [PageId] 를 식별합니다 — RemoveOverlay dispatch
     * 의 owner pageId 인자 산출용.
     *
     * @return 매칭 [Page.id], 없으면 null (overlay 가 더 이상 존재하지 않음).
     */
    private fun findOwnerPageId(document: Document, elementId: ElementId): PageId? {
        for (page in document.pages) {
            if (page.overlays.any { it.id == elementId }) {
                return page.id
            }
        }
        return null
    }

    // ==================== 도형 편집 ====================

    /**
     * 선택된 도형 스타일 변경 — immutable copy-on-write 갱신.
     */
    fun updateSelectedStyle(style: ShapeStyle) {
        val shapeId = _selectedShapeId.value ?: return
        val element = findShapeElement(editorViewModel.document.value, shapeId) ?: return
        val updated = ShapeElement(
            id = element.id,
            bounds = element.bounds,
            zOrder = element.zOrder,
            shapeType = element.shapeType,
            geometry = element.geometry,
            style = style,
            transform = element.transform
        )
        replaceShapeElement(updated)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "updateSelectedStyle: ${shapeId.raw}")
        }
    }

    /**
     * 선택된 도형 이동 — ElementTransform 결합 후 immutable copy-on-write 갱신.
     *
     * **타입** (DOCUNOTE-163 Phase 1 Stage 3, D3 + D9=A 정합): [deltaX] / [deltaY] Long 격상
     * ([ElementTransform.offsetX] / [ElementTransform.offsetY] Long 정합 +
     * [com.starpiece.docunote.presentation.compose.editor.model.ElementDragHandler] callback Long 정합).
     */
    fun moveSelectedShape(deltaX: Long, deltaY: Long) {
        val shapeId = _selectedShapeId.value ?: return
        val element = findShapeElement(editorViewModel.document.value, shapeId) ?: return
        _shapeMode.value = ShapeMode.MOVING

        val moveTransform = ElementTransform(offsetX = deltaX, offsetY = deltaY)
        val combined = element.transform.combine(moveTransform)
        val updated = ShapeElement(
            id = element.id,
            bounds = element.bounds,
            zOrder = element.zOrder,
            shapeType = element.shapeType,
            geometry = element.geometry,
            style = element.style,
            transform = combined
        )
        replaceShapeElement(updated)
        _shapeMode.value = ShapeMode.SELECTED
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "moveSelectedShape: ${shapeId.raw} delta=($deltaX, $deltaY)")
        }
    }

    /**
     * 선택된 도형 크기 조절 — geometry 재계산 + bounds 재산출 + immutable copy-on-write.
     *
     * ShapeViewModel v1 의 calculateResizedGeometry / resizePolygonGeometry 알고리즘
     * 보존.
     *
     * **타입** (DOCUNOTE-163 Phase 1 Stage 3, D3 + D9=A 정합): [deltaX] / [deltaY] Long 격상
     * ([com.starpiece.docunote.presentation.compose.editor.model.ElementDragHandler] callback Long 정합).
     */
    fun resizeSelectedShape(handle: HandlePosition, deltaX: Long, deltaY: Long) {
        val shapeId = _selectedShapeId.value ?: return
        val element = findShapeElement(editorViewModel.document.value, shapeId) ?: return
        _shapeMode.value = ShapeMode.RESIZING

        val oldBounds = element.geometry.calculateBounds()
        val newGeometry = calculateResizedGeometry(element, handle, deltaX, deltaY)
        val newBounds = ensurePositiveBounds(newGeometry.calculateBounds())

        // 회전된 도형: geometry 중심 이동에 의한 시각적 밀림 보정.
        // compensation = dc * (R(θ) - I) → θ=0 이면 보정 없음.
        val rotation = element.transform.rotation
        val transformAfterCompensation = if (rotation != 0f) {
            val dcx = (newBounds.centerX - oldBounds.centerX).toDouble()
            val dcy = (newBounds.centerY - oldBounds.centerY).toDouble()
            val rad = Math.toRadians(rotation.toDouble())
            val cosR = kotlin.math.cos(rad)
            val sinR = kotlin.math.sin(rad)
            // DOCUNOTE-163 Phase 1 Stage 3 (D3 정합) — ElementTransform.offsetX/Y(Long) 정합.
            val compX: Long = (dcx * (cosR - 1.0) - dcy * sinR).toLong()
            val compY: Long = (dcx * sinR + dcy * (cosR - 1.0)).toLong()
            if (compX != 0L || compY != 0L) {
                element.transform.combine(ElementTransform(offsetX = compX, offsetY = compY))
            } else {
                element.transform
            }
        } else {
            element.transform
        }

        val updated = ShapeElement(
            id = element.id,
            bounds = newBounds,
            zOrder = element.zOrder,
            shapeType = element.shapeType,
            geometry = newGeometry,
            style = element.style,
            transform = transformAfterCompensation
        )
        replaceShapeElement(updated)
        _shapeMode.value = ShapeMode.SELECTED
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "resizeSelectedShape: ${shapeId.raw} handle=$handle delta=($deltaX, $deltaY)")
        }
    }

    /**
     * 선택된 도형 회전 — ElementTransform.rotation 결합 후 immutable copy-on-write 갱신.
     */
    fun rotateSelectedShape(angleDelta: Float) {
        val shapeId = _selectedShapeId.value ?: return
        val element = findShapeElement(editorViewModel.document.value, shapeId) ?: return
        _shapeMode.value = ShapeMode.ROTATING

        val rotateTransform = ElementTransform(rotation = angleDelta)
        val combined = element.transform.combine(rotateTransform)
        val updated = ShapeElement(
            id = element.id,
            bounds = element.bounds,
            zOrder = element.zOrder,
            shapeType = element.shapeType,
            geometry = element.geometry,
            style = element.style,
            transform = combined
        )
        replaceShapeElement(updated)
        _shapeMode.value = ShapeMode.SELECTED
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "rotateSelectedShape: ${shapeId.raw} angleDelta=$angleDelta")
        }
    }

    // ==================== 히트 테스트 ====================

    /**
     * 지정 좌표의 도형 검색 (탭 히트 테스트) — Document traversal + bounds 포함 검사.
     *
     * v1 의 `containsPoint` (transform / geometry 정밀 hit) 로직은 후속 이슈에서 정합합니다.
     * 본 Stage 의 v2 정합은 *bounds 단위 hit test* 만 보장합니다 — Page.overlays 안 모든
     * [ShapeElement] 를 역순 traversal 하여 bounds 포함 여부로 hit 판단 (Z-order 상위
     * 우선).
     *
     * **타입** (DOCUNOTE-163 Phase 2 Stage 9, D3 정합): [x] / [y] [Long] — page-local EMU
     * 좌표는 [RectEMU.left]/[RectEMU.right]/[RectEMU.top]/[RectEMU.bottom] Long 영역과 동형
     * (Phase 1 Stage 1 PointEMU/RectEMU Long 격상 정합).
     *
     * @param x X 좌표 (page-local EMU, [Long]).
     * @param y Y 좌표 (page-local EMU, [Long]).
     * @return 해당 위치의 [ShapeElement.id], 없으면 null.
     */
    fun hitTest(x: Long, y: Long): ElementId? {
        val document = editorViewModel.document.value
        // 역순 traversal — 최신 추가 (Z-order 상위) 우선.
        return document.pages
            .asReversed()
            .asSequence()
            .flatMap { page -> page.overlays.asReversed().asSequence() }
            .filterIsInstance<ShapeElement>()
            .firstOrNull { element ->
                val bounds = element.bounds
                x in bounds.left..bounds.right && y in bounds.top..bounds.bottom
            }
            ?.id
    }

    // ==================== Private helpers ====================

    /**
     * Document 의 모든 [Page.overlays] 안 [ShapeElement] 를 수집합니다.
     */
    private fun collectAllShapeElements(document: Document): List<ShapeElement> {
        val result = mutableListOf<ShapeElement>()
        for (page in document.pages) {
            for (overlay in page.overlays) {
                if (overlay is ShapeElement) {
                    result.add(overlay)
                }
            }
        }
        return result
    }

    /**
     * Document traversal 로 [ShapeElement] 조회.
     */
    private fun findShapeElement(document: Document, shapeId: ElementId): ShapeElement? {
        for (page in document.pages) {
            for (overlay in page.overlays) {
                if (overlay is ShapeElement && overlay.id == shapeId) {
                    return overlay
                }
            }
        }
        return null
    }

    /**
     * Page.overlays 안 [ShapeElement] 를 새 인스턴스로 교체 — immutable copy-on-write
     * (HandwritingViewModel.eraseStrokeElementsAt 패턴).
     */
    private fun replaceShapeElement(updated: ShapeElement) {
        val document = editorViewModel.document.value
        val newDocument = mapOverlay(document, updated.id) { updated }
            ?: return
        editorViewModel.setDocument(
            document = newDocument,
            cursor = editorViewModel.cursor.value,
            selection = editorViewModel.selection.value
        )
        _selectedShapeElement.value = updated
    }

    /**
     * Page.overlays 안 [ElementId] 매칭 element 를 [transformer] 결과로 교체한 새 Document
     * 산출 (immutable copy-on-write).
     *
     * @return 매칭 element 가 발견되어 교체된 새 [Document], 없으면 null (변경 없음).
     */
    private fun mapOverlay(
        document: Document,
        elementId: ElementId,
        transformer: (ShapeElement) -> ShapeElement
    ): Document? {
        var changed = false
        val newPages = document.pages.map { page ->
            val matchedShape = page.overlays.firstOrNull {
                it is ShapeElement && it.id == elementId
            } as? ShapeElement
            if (matchedShape == null) {
                page
            } else {
                changed = true
                val newOverlays = page.overlays.map { overlay ->
                    if (overlay.id == elementId && overlay is ShapeElement) {
                        transformer(overlay)
                    } else {
                        overlay
                    }
                }
                buildPageWithOverlays(page, newOverlays)
            }
        }
        if (!changed) return null
        return Document(id = document.id, pages = newPages, metadata = document.metadata)
    }

    /**
     * [Page] 의 새 [Page.overlays] list 로 immutable copy 산출. PermanentPage 만 overlays
     * 보유 (EphemeralPage 의 I-EP1 invariant — overlays 항상 empty, 본 ViewModel 의 mutation
     * 영역 외).
     */
    private fun buildPageWithOverlays(page: Page, newOverlays: List<com.starpiece.docunote.domain.document.model.PageElement>): Page {
        return when (page) {
            is PermanentPage -> PermanentPage(
                id = page.id,
                pageSettings = page.pageSettings,
                overlays = newOverlays,
                flow = page.flow,
                ephemeralPageIds = page.ephemeralPageIds
            )
            else -> page
        }
    }

    /**
     * I-PE1 invariant 보장 — `bounds.width > 0 && bounds.height > 0` 위한 epsilon padding.
     *
     * epsilon SSoT: [RectEMU.EPSILON] (DOCUNOTE-166).
     */
    private fun ensurePositiveBounds(bounds: RectEMU): RectEMU {
        val right = if (bounds.right > bounds.left) bounds.right else bounds.left + RectEMU.EPSILON
        val bottom = if (bounds.bottom > bounds.top) bounds.bottom else bounds.top + RectEMU.EPSILON
        return RectEMU(
            left = bounds.left,
            top = bounds.top,
            right = right,
            bottom = bottom
        )
    }

    /**
     * 핸들 기반 크기 조절 geometry 계산 — v1 ShapeViewModel.calculateResizedGeometry 알고리즘
     * 보존.
     */
    private fun calculateResizedGeometry(
        shape: ShapeElement,
        handle: HandlePosition,
        deltaX: Long,
        deltaY: Long
    ): ShapeGeometry {
        // DOCUNOTE-163 Phase 1 Stage 3 (D3 + D9=A 정합) — deltaX/Y Long 격상.
        val rotation = shape.transform.rotation
        val localDeltaX: Long
        val localDeltaY: Long
        if (rotation != 0f) {
            val rad = -Math.toRadians(rotation.toDouble())
            localDeltaX = (deltaX * kotlin.math.cos(rad) - deltaY * kotlin.math.sin(rad)).toLong()
            localDeltaY = (deltaX * kotlin.math.sin(rad) + deltaY * kotlin.math.cos(rad)).toLong()
        } else {
            localDeltaX = deltaX
            localDeltaY = deltaY
        }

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
                return shape.geometry.copy(
                    vertices = listOf(
                        // DOCUNOTE-163 Phase 1 Stage 3 (D3 + D9=A 정합) — localDeltaX/Y Long, PointEMU.offset(Long, Long) 자연 호출.
                        shape.geometry.vertices[0].offset(localDeltaX, localDeltaY),
                        shape.geometry.vertices[1]
                    )
                )
            }
            HandlePosition.LINE_END -> {
                return shape.geometry.copy(
                    vertices = listOf(
                        shape.geometry.vertices[0],
                        shape.geometry.vertices[1].offset(localDeltaX, localDeltaY)
                    )
                )
            }
            HandlePosition.ROTATION -> {
                return shape.geometry
            }
        }

        return shape.geometry.copy(vertices = listOf(newTopLeft, newBottomRight))
    }

    /**
     * POLYGON 전용 리사이즈 — v1 ShapeViewModel.resizePolygonGeometry 알고리즘 보존.
     */
    private fun resizePolygonGeometry(
        shape: ShapeElement,
        handle: HandlePosition,
        deltaX: Long,
        deltaY: Long
    ): ShapeGeometry {
        // DOCUNOTE-163 Phase 1 Stage 3 (D3 + D9=A 정합) — deltaX/Y Long 격상.
        val oldBounds = shape.geometry.calculateBounds()
        val oldW = oldBounds.width.toDouble()
        val oldH = oldBounds.height.toDouble()
        if (oldW == 0.0 || oldH == 0.0) return shape.geometry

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

        val newVertices = shape.geometry.vertices.map { v ->
            val ratioX = (v.x - oldBounds.left).toDouble() / oldW
            val ratioY = (v.y - oldBounds.top).toDouble() / oldH
            // PointEMU(Long, Long) cascade — .toInt() → .toLong()
            PointEMU(
                (newLeft + ratioX * newW).toLong(),
                (newTop + ratioY * newH).toLong()
            )
        }

        return shape.geometry.copy(vertices = newVertices)
    }
}
