package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.findOwnerPageId
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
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
 * - **선택 핸들 document 재정합**: document StateFlow emit 시 [selectedElement] 를 되돌려진 진실로
 *   재동기화(mode-게이트 reconcile-on-emit) — Undo/Redo 로 document 가 되돌아갈 때 핸들 stale 방지.
 *   관찰자는 클래스 말미 `init` 블록에 정의됩니다.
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
 * # drag-중 비동기 정합
 *
 * 변환 활성(MOVING/RESIZING/ROTATING) 중에는 document 재정합 관찰자가 skip 하고 직전
 * ephemeral([selectedElement] 의 value) 을 base 로 산출합니다 — async dispatch race 와 어긋나는
 * stale 위험 차단(live preview 무간섭). [finishTransform] 가 변환 발생 시 단일 dispatch 하며,
 * owner 미식별(engine NoOp) 시에는 document 가 무변동이므로 ephemeral 을 grab 스냅샷으로 원복하여
 * 핸들 SSoT 를 desync 시키지 않습니다. IDLE/SELECTED 에서는 관찰자가 document 를 권위 source 로
 * 삼아 핸들을 재정합합니다(위 책임 목록 참조).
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
     * 핸들 SSoT — 변환 활성(MOVING/RESIZING/ROTATING) 중에는 ephemeral 미리보기 override 채널이며,
     * IDLE/SELECTED 에서는 [editorViewModel] 의 document StateFlow emit 시 [selectedId] 기준으로
     * 재정합됩니다(Undo/Redo 로 document 가 되돌아갈 때 핸들 stale 방지). element 가 document 에서
     * 사라지면 선택을 해제합니다. 재정합 관찰자는 클래스 말미 `init` 블록에 정의됩니다.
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
     * [radius] 는 핸들 잡기 판정 반경(EMU)으로, 호출 레이어가 화면 배율(scale)에 따라 보정한
     * 값을 주입합니다 — 저배율에서 화면상 일정 px 의 잡기 면적을 유지하기 위함입니다(zoom 보정).
     * 좌표는 EMU 공간이지만 화면 잡기 면적은 px 기준이므로, 보정 책임은 scale 을 보유한 입력
     * 레이어에 있고 controller 는 보정된 반경을 [HandlePosition.findHandleAt] 로 그대로 전달합니다.
     *
     * @param point grab 판정 좌표 (Page-local EMU, 화면 공간).
     * @param radius 핸들 판정 반경 (EMU). 기본값 [HandlePosition.DEFAULT_HANDLE_RADIUS].
     * @return grab 된 [HandlePosition], 없으면 null.
     */
    fun findHandleAt(
        point: PointEMU,
        radius: Int = HandlePosition.DEFAULT_HANDLE_RADIUS
    ): HandlePosition? {
        val element = _selectedElement.value ?: return null
        val localPoint = rebuilder.inverseTransformPoint(element, point)
        val handles = HandlePosition.boundsHandlePositions(element.bounds)
        return HandlePosition.findHandleAt(localPoint.x, localPoint.y, handles, radius)
    }

    /**
     * 선택 element 기준 body(내부 면적) grab 판정.
     *
     * [findHandleAt] 와 동일 소스([selectedElement] 의 value 라이브 geometry) + 동일 역변환
     * ([rebuilder.inverseTransformPoint]) 을 공유합니다 — handle 은 핸들 좌표 거리 판정,
     * body 는 [RectEMU.contains] 내부 판정으로만 갈립니다(DRY, 단일 page-agnostic 소스).
     * pageId 를 일절 참조하지 않으므로 page-keyed hit test 의 owner≠band miss 에 면역입니다
     * (handle 동형).
     *
     * 선택 element 가 없으면 false — 미선택 element 의 첫 body-tap 선택은 본 경로 미적용
     * (입력 레이어의 pageId-keyed resolve 경유). handle 과 달리 radius 가 불필요합니다(bounds
     * 내부 판정).
     *
     * @param point 판정 좌표 (Page-local EMU, 화면 공간).
     * @return 선택 element 의 (역변환된) bounds 내부이면 true.
     */
    fun containsBody(point: PointEMU): Boolean {
        val element = _selectedElement.value ?: return false
        val localPoint = rebuilder.inverseTransformPoint(element, point)
        return element.bounds.contains(localPoint.x, localPoint.y)
    }

    /**
     * 선택 element 의 회전/리사이즈 pivot (Page-local EMU) — [rebuilder.rotationCenter] 위임.
     *
     * 입력 레이어가 rotation handle drag 의 frame-증분 각도(pointer 의 center 기준 각도 변화)를
     * 산출하기 위한 중심점입니다. 선택 element 가 없으면 null.
     */
    fun rotationCenter(): PointEMU? {
        val element = _selectedElement.value ?: return null
        return rebuilder.rotationCenter(element)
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
     * 선택 element 를 완성된 새 인스턴스로 교체 — [EditorCommand.ReplaceOverlay] 단일 dispatch +
     * 핸들 캐시 동기 갱신.
     *
     * drag 라이프사이클을 거치지 않는 단발 element 교체(예: 스타일 변경) 의 진입점입니다. owner
     * pageId 는 [Document.findOwnerPageId] 로 식별하며, null 이면 no-op (선택 ↔ document race
     * 보존 — 핸들 캐시도 무갱신). dispatch 직후 [selectedElement] 를 [updated] 로 동기 갱신하여
     * 핸들 SSoT 를 즉시 정합시킵니다(dispatch 의 document StateFlow 갱신은 coroutine 으로
     * 뒤따르나 [updated] 가 완성 element 이므로 시각 일관 보존).
     *
     * @param updated 교체할 완성 element (id 는 기존 선택 element 와 동일).
     */
    fun replace(updated: E) {
        val ownerPageId = editorViewModel.document.value.findOwnerPageId(updated.id) ?: return
        editorViewModel.dispatch(EditorCommand.ReplaceOverlay(ownerPageId, updated))
        _selectedElement.value = updated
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

    // ==================== 라이프사이클 ====================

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
     * drag 완료(onDragEnd) — 실제 변환(move/resize/rotate)이 발생한 경우에만 ephemeral element →
     * [EditorCommand.ReplaceOverlay] 단일 dispatch, mode = SELECTED.
     *
     * # dirty-guard (변환 0 = dispatch 0)
     *
     * grab 후 한 번도 [move] / [resize] / [rotate] 가 호출되지 않은 경우 mode 는 SELECTED 로 남아
     * 있습니다(이동 0 tap-select 경로). 이때 ephemeral 은 grab 시점 그대로이므로 dispatch 를
     * 생략합니다 — 내용 동일 element 의 ReplaceOverlay 가 독립 Undo entry 를 쌓는 것을 차단
     * (ReplaceOverlay 는 id 존재 시 내용 동일해도 Success + bufferable=false 라 매 호출 1 entry).
     * MOVING / RESIZING / ROTATING 일 때만 변환이 있었으므로 dispatch 합니다.
     *
     * # owner page 식별 실패 시 핸들 무변동
     *
     * owner pageId 는 [Document.findOwnerPageId] 로 식별하며, null 이면 dispatch 0 (선택 ↔
     * document race 보존). 이 경우 engine 이 실행되지 않아 document 가 무변동이므로, 커밋되지 않은
     * ephemeral 미리보기를 grab 스냅샷으로 원복하여 핸들 SSoT 를 grab 시점(= document 와 정합되는
     * 마지막 상태) 으로 되돌립니다 — 미커밋 미리보기에 핸들이 고정되는 desync 차단.
     */
    fun finishTransform() {
        val transformed = _mode.value.isTransforming
        if (transformed) {
            val element = _selectedElement.value
            if (element != null) {
                val ownerPageId = editorViewModel.document.value.findOwnerPageId(element.id)
                if (ownerPageId != null) {
                    editorViewModel.dispatch(EditorCommand.ReplaceOverlay(ownerPageId, element))
                } else {
                    // owner 미식별(NoOp) — document 무변동이므로 ephemeral 을 grab 시점으로 원복.
                    grabSnapshot?.let { _selectedElement.value = it }
                }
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

    // ==================== document 재정합 관찰자 ====================

    /**
     * document StateFlow 재정합 — Undo/Redo 등으로 document 가 갱신될 때 선택 핸들을 되돌려진
     * 진실로 재동기화합니다(stale 핸들 방지).
     *
     * - **변환 활성**(MOVING/RESIZING/ROTATING) 중에는 ephemeral 미리보기가 우선이므로 재정합을
     *   건너뜁니다(live preview 무간섭). 물리 동시 입력 시 미커밋 ephemeral 이 document 로 덮이는
     *   꼬임을 차단합니다.
     * - **IDLE/SELECTED** 에서는 document 를 권위 source 로 삼아 [selectedId] 로 재해결하여
     *   [selectedElement] 를 갱신합니다. element 가 document 에서 사라지면(예: Undo of insert)
     *   선택을 해제합니다.
     *
     * `finishTransform` 직후 settle gap 에서는 동일 값 StateFlow 가 재발행되지 않아 OLD geometry
     * 로의 역재정합이 발생하지 않습니다(flicker 0) — 유일한 document emit(committed)이 ephemeral 과
     * 동일값으로 확인 정합되고, Undo 의 document emit(reverted)만이 핸들을 실제로 이동시킵니다.
     *
     * 본 관찰자는 상태 property 선언 이후(클래스 말미)에 배치되어, 첫 emit 동기 전달 시 미초기화
     * property 접근을 차단합니다.
     */
    init {
        editorViewModel.document
            .onEach { document ->
                if (_mode.value.isTransforming) {
                    return@onEach
                }
                val id = _selectedId.value ?: return@onEach
                val resolved = findElement(document, id)
                if (resolved == null) {
                    deselect()
                } else {
                    _selectedElement.value = resolved
                }
            }
            .launchIn(scope)
    }
}
