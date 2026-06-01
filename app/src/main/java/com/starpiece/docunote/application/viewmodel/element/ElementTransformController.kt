package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.findOwnerPageId
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlin.reflect.KClass

/**
 * element(Image/Shape) 공통 조작 SSoT — 선택 상태 + 조작 라이프사이클 + dispatch 환류.
 *
 * 제네릭 [E] 로 타입을 고정하여 두 ViewModel 이 각자 인스턴스를 보유합니다(타입 고정
 * renderer / StateFlow 정합 — ShapeRenderer 는 ShapeElement, ImageRenderer 는 ImageElement).
 * 공통화되는 것은 *코드(구현)* 이지 *인스턴스* 가 아닙니다.
 *
 * # 책임 (SRP)
 *
 * - **선택 상태**: [selectedId] / [selectedElement] (핸들 SSoT) 보유.
 * - **조작 라이프사이클**: [beginTransform] (grab 스냅샷) → [move] / [resize] / [rotate]
 *   (ephemeral 미리보기, dispatch 0) → [finishTransform] (ReplaceOverlay 단일 dispatch) /
 *   [cancelTransform] (원복, dispatch 0).
 * - **dispatch 환류**: [finishTransform] / [delete] 가 [EditorViewModel.dispatch] 로
 *   [EditorCommand.ReplaceOverlay] / [EditorCommand.RemoveOverlay] 를 발행. owner pageId 는
 *   [Document.findOwnerPageId] 로 식별.
 * - **E4 신호**: [contextMenuRequest] StateFlow 로 longpress 신호 출력.
 *
 * # element 산출 산술은 controller 책임 아님
 *
 * [PageElement] 는 `transform` 속성을 갖지 않고 자식 구체 타입은 auto `copy()` 가 없으므로,
 * move / resize / rotate 의 element 재구성은 전량 [rebuilder] 전략에 위임합니다(controller 의
 * 직접 책임 = delta 흐름 제어 · ephemeral StateFlow 갱신 · dispatch 환류 · 라이프사이클).
 *
 * # hit 판정은 controller 책임 아님
 *
 * per-type narrowing hit test 표면을 보유하지 않습니다 — hit 단일 권위는 [ElementControllerSet]
 * 의 단일 `hitTestOverlay` 호출 + type-dispatch 입니다(zOrder 정합). controller 는
 * [ElementControllerSet] 이 type-dispatch 후 호출하는 [select] 진입점만 노출합니다.
 *
 * # drag-중 비동기 정합 (D2=B)
 *
 * drag-중에는 document 를 일절 미조회하고 직전 ephemeral([selectedElement] 의 value) 을 base 로
 * 산출합니다 — async dispatch race 와 어긋나는 stale 위험 차단. [finishTransform] 의 단일
 * dispatch 후 document StateFlow 갱신이 핸들 SSoT 를 document 파생으로 정합시킵니다.
 *
 * @property editorViewModel dispatch + document StateFlow SSoT.
 * @property rebuilder element-고유 변환 산술 전략 (Shape = geometry / Image = scale).
 * @property elementType [allElements] 집계 시 [Document] 의 element 를 자기 타입으로 narrowing
 *           하기 위한 [KClass].
 * @param scope StateFlow `stateIn` 용 [CoroutineScope] (ViewModel 의 `viewModelScope` 전달).
 */
class ElementTransformController<E : PageElement>(
    private val editorViewModel: EditorViewModel,
    private val rebuilder: ElementRebuilder<E>,
    private val elementType: KClass<E>,
    scope: CoroutineScope
) {

    // ==================== 상태 4축 (소유권 controller) ====================

    private val _selectedId = MutableStateFlow<ElementId?>(null)
    /** 선택된 element 의 [ElementId] (없으면 null). */
    val selectedId: StateFlow<ElementId?> = _selectedId.asStateFlow()

    private val _selectedElement = MutableStateFlow<E?>(null)
    /**
     * 핸들 SSoT — drag-중 ephemeral 미리보기, [finishTransform] 후 document 재파생으로 정합.
     */
    val selectedElement: StateFlow<E?> = _selectedElement.asStateFlow()

    /**
     * Document 의 모든 [E] 집계 (UI 렌더링 source) — document StateFlow 파생.
     */
    val allElements: StateFlow<List<E>> = editorViewModel.document
        .map { document -> collectElements(document) }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = collectElements(editorViewModel.document.value)
        )

    private val _mode = MutableStateFlow(ElementTransformMode.IDLE)
    /** 공통 조작 상태 머신 (IDLE / SELECTED / MOVING / RESIZING / ROTATING). */
    val mode: StateFlow<ElementTransformMode> = _mode.asStateFlow()

    // ==================== E4 신호 ====================

    private val _contextMenuRequest = MutableStateFlow<ContextMenuRequest?>(null)
    /** longpress 검출 시 emit 되는 context menu 요청 신호 (소비는 E4 영역). */
    val contextMenuRequest: StateFlow<ContextMenuRequest?> = _contextMenuRequest.asStateFlow()

    // ==================== grab 스냅샷 (라이프사이클 내부 상태) ====================

    /**
     * grab 시점(beginTransform) element 스냅샷.
     *
     * - resize total-delta 의 base ([rebuilder.rebuildResized] 의 grabSnapshot 인자).
     * - cancel 원복의 base ([cancelTransform] 가 본 스냅샷으로 ephemeral 원복).
     */
    private var grabSnapshot: E? = null

    // ==================== 공통 표면 ====================

    /**
     * element 선택 — [ElementControllerSet] 이 type-dispatch 후 호출.
     *
     * document 에서 [id] 의 element 를 조회하여 [selectedElement] / [selectedId] set + mode =
     * SELECTED. element 가 존재하지 않으면 no-op.
     */
    fun select(id: ElementId) {
        val element = findElement(editorViewModel.document.value, id) ?: return
        _selectedId.value = id
        _selectedElement.value = element
        _mode.value = ElementTransformMode.SELECTED
    }

    /** 선택 해제 — 상태 초기화 (mode = IDLE). */
    fun deselect() {
        _selectedId.value = null
        _selectedElement.value = null
        _mode.value = ElementTransformMode.IDLE
        grabSnapshot = null
    }

    /**
     * 선택 element 기준 handle grab 판정.
     *
     * 회전 element 는 [rebuilder.inverseTransformPoint] 로 원본 geometry 공간으로 역변환한 후
     * [HandlePosition.boundsHandlePositions] + [HandlePosition.findHandleAt] 로 핸들 판정합니다
     * (회전 역변환 내부 처리). 선택 element 가 없으면 null.
     *
     * @param point grab 판정 좌표 (Page-local EMU, 화면 공간).
     * @return grab 된 [HandlePosition], 없으면 null.
     */
    fun findHandleAt(point: PointEMU): HandlePosition? {
        val element = _selectedElement.value ?: return null
        val localPoint = rebuilder.inverseTransformPoint(element, point)
        val handles = HandlePosition.boundsHandlePositions(element.bounds)
        return HandlePosition.findHandleAt(localPoint.x, localPoint.y, handles)
    }

    /**
     * 이동 — [rebuilder.rebuildMoved] 위임, ephemeral 갱신 (dispatch 0).
     *
     * frame-증분 [deltaX] / [deltaY] 를 직전 ephemeral 에 누적합니다(additive = total 동치).
     */
    fun move(deltaX: Long, deltaY: Long) {
        val current = _selectedElement.value ?: return
        _mode.value = ElementTransformMode.MOVING
        _selectedElement.value = rebuilder.rebuildMoved(current, deltaX, deltaY)
    }

    /**
     * 크기 조절 — [rebuilder.rebuildResized] 위임 (grab-base total-delta), ephemeral 갱신
     * (dispatch 0).
     *
     * grab 시점 스냅샷([beginTransform] 보관) 을 base 로 grab 이후 누적 total-delta 를 재적용
     * 합니다 — Image scale 곱산의 frame-증분 누적 drift 차단.
     *
     * @param handle 드래그 중인 핸들.
     * @param totalDeltaX grab 이후 누적 X 변위 (EMU).
     * @param totalDeltaY grab 이후 누적 Y 변위 (EMU).
     */
    fun resize(handle: HandlePosition, totalDeltaX: Long, totalDeltaY: Long) {
        val snapshot = grabSnapshot ?: _selectedElement.value ?: return
        _mode.value = ElementTransformMode.RESIZING
        _selectedElement.value = rebuilder.rebuildResized(snapshot, handle, totalDeltaX, totalDeltaY)
    }

    /**
     * 회전 — [rebuilder.rebuildRotated] 위임, ephemeral 갱신 (dispatch 0).
     *
     * frame-증분 [angleDelta] 를 직전 ephemeral 에 누적합니다(additive = total 동치).
     */
    fun rotate(angleDelta: Float) {
        val current = _selectedElement.value ?: return
        _mode.value = ElementTransformMode.ROTATING
        _selectedElement.value = rebuilder.rebuildRotated(current, angleDelta)
    }

    /**
     * 선택 element 삭제 — [EditorCommand.RemoveOverlay] dispatch (즉시) + [deselect].
     *
     * owner pageId 는 [Document.findOwnerPageId] 로 식별하며, null 이면 no-op (선택 ↔ document
     * race 보존).
     */
    fun delete() {
        val id = _selectedId.value ?: return
        val ownerPageId = editorViewModel.document.value.findOwnerPageId(id)
        if (ownerPageId != null) {
            editorViewModel.dispatch(EditorCommand.RemoveOverlay(ownerPageId, id))
        }
        deselect()
    }

    // ==================== 라이프사이클 (D2=B) ====================

    /**
     * drag 시작(onDragStart) — grab 시점 element 스냅샷 보관 (resize total-delta base + cancel
     * 원복 base 겸용).
     *
     * 선택 element 가 없으면 no-op.
     */
    fun beginTransform() {
        grabSnapshot = _selectedElement.value
    }

    /**
     * drag 완료(onDragEnd) — ephemeral element → [EditorCommand.ReplaceOverlay] 단일 dispatch +
     * mode = SELECTED.
     *
     * owner pageId 는 [Document.findOwnerPageId] 로 식별하며, null 이면 dispatch 0 (선택 ↔
     * document race 보존). dispatch 후 document StateFlow 갱신이 핸들 SSoT 를 document 파생으로
     * 정합시킵니다(D9=B — engine NoOp 시 document 무변동 = 핸들 무변동).
     */
    fun finishTransform() {
        val element = _selectedElement.value
        if (element != null) {
            val ownerPageId = editorViewModel.document.value.findOwnerPageId(element.id)
            if (ownerPageId != null) {
                editorViewModel.dispatch(EditorCommand.ReplaceOverlay(ownerPageId, element))
            }
            _mode.value = ElementTransformMode.SELECTED
        }
        grabSnapshot = null
    }

    /**
     * drag 취소(onDragCancel — 2-finger 등) — grab 스냅샷으로 ephemeral 원복, dispatch 0.
     *
     * 선택은 유지(mode = SELECTED) 하되 변환 미리보기만 원복합니다.
     */
    fun cancelTransform() {
        val snapshot = grabSnapshot
        if (snapshot != null) {
            _selectedElement.value = snapshot
            _mode.value = ElementTransformMode.SELECTED
        }
        grabSnapshot = null
    }

    // ==================== E4 신호 트리거 ====================

    /**
     * context menu 요청 — longpress 검출 시 입력 레이어가 호출.
     *
     * @param elementId 메뉴 대상 element.
     * @param anchor 메뉴 anchor 위치 (Page-local EMU).
     */
    fun requestContextMenu(elementId: ElementId, anchor: PointEMU) {
        _contextMenuRequest.value = ContextMenuRequest(elementId, anchor)
    }

    /** context menu 요청 해제 (E4 가 소비 완료 후 호출). */
    fun dismissContextMenu() {
        _contextMenuRequest.value = null
    }

    // ==================== Private helpers ====================

    /**
     * Document 의 모든 [Page.overlays] 안 [E] 를 수집합니다.
     */
    private fun collectElements(document: Document): List<E> {
        val result = mutableListOf<E>()
        for (page in document.pages) {
            for (overlay in page.overlays) {
                val narrowed = elementType.javaObjectType.takeIf { it.isInstance(overlay) }
                    ?.let { @Suppress("UNCHECKED_CAST") (overlay as E) }
                if (narrowed != null) result.add(narrowed)
            }
        }
        return result
    }

    /**
     * Document traversal 로 [id] 의 [E] 조회 (없으면 null).
     */
    private fun findElement(document: Document, id: ElementId): E? {
        for (page in document.pages) {
            for (overlay in page.overlays) {
                if (overlay.id == id && elementType.javaObjectType.isInstance(overlay)) {
                    @Suppress("UNCHECKED_CAST")
                    return overlay as E
                }
            }
        }
        return null
    }
}
