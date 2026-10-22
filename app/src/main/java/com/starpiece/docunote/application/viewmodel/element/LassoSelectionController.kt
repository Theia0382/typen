package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.findOwnerPageId
import com.starpiece.docunote.domain.document.findPage
import com.starpiece.docunote.domain.document.inCompositionOrder
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.model.unionInkBoundsEmu
import com.starpiece.docunote.domain.document.model.translatedBy
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.layout.ElementPagePlacement
import com.starpiece.docunote.domain.layout.PageSides
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/** 올가미 종류 필터의 칸 — 올가미가 고를 수 있는 element 종류. */
enum class LassoKind { HANDWRITING, SHAPE, IMAGE }

/**
 * 묶음 선택 — 소유 페이지 하나와 그 페이지 overlays 의 합성 순서 id 목록(둘 이상, 또는 획 하나).
 *
 * @property ownerPageId 묶음을 소유한 페이지 (올가미를 시작한 페이지 — 다른 페이지 element 는 묶음에 들지 않는다).
 * @property elementIds 묶음 element id — 합성 순서.
 */
data class BundleSelection(val ownerPageId: PageId, val elementIds: List<ElementId>)

/** 올가미(또는 붙여넣기 결과) 선택의 결과. */
sealed interface LassoOutcome {
    /** 아무것도 걸리지 않음 — 선택을 모두 푼다. */
    data object None : LassoOutcome

    /** 도형 · 이미지 정확히 하나(획 없음) — 기존 단일 선택으로 넘겼다. */
    data class Single(val element: PageElement) : LassoOutcome

    /** 둘 이상, 또는 획이 섞임 — 묶음 선택. */
    data class Bundle(val selection: BundleSelection) : LassoOutcome
}

/**
 * 묶음 이동 중 표시 — 잡은 element 와 누적 변위. 커밋 전이라 문서에는 아직 없다.
 *
 * 끄는 동안 옮긴 사본 목록을 만들지 않는다 — [grabbed] 는 이동 내내 같은 목록 인스턴스이고, 바뀌는 것은 [offsetEmu] · [ownerPageId]
 * 뿐이다. 표시 층은 잡은 element 를 원천 페이지 자리에 한 번 그려 두고 변위만큼 레이어를 옮긴다.
 *
 * @property sourcePageId 잡은 element 의 페이지 ([grabbed] 좌표의 기준).
 * @property ownerPageId 지금 소유 페이지 (포인터 기준 전환 뒤면 새 페이지).
 * @property grabbed 잡은 시점의 element — [sourcePageId] page-local.
 * @property offsetEmu [grabbed] 를 [ownerPageId] page-local 로 옮기는 총 변위 (EMU — 페이지 전환의 원점 차 포함).
 */
data class BundleMovePreview(
    val sourcePageId: PageId,
    val ownerPageId: PageId,
    val grabbed: List<PageElement>,
    val offsetEmu: PointEMU
) {
    /** 옮긴 element — [ownerPageId] page-local. 그리기에는 쓰지 않는다(판정 · 테스트용). */
    fun movedElements(): List<PageElement> = grabbed.map { it.translatedBy(offsetEmu.x, offsetEmu.y) }
}

/**
 * 진행 중 올가미 경로 — 미리보기 층이 점선으로 그린다.
 *
 * @property ownerPageId 올가미를 시작한 페이지 (경로 좌표의 기준).
 * @property points 경로 점 (owner page-local EMU, 페이지 밖으로 이어질 수 있다).
 */
data class LassoPathState(val ownerPageId: PageId, val points: List<PointEMU>)

/**
 * 올가미 묶음 선택의 상태와 조작 — 고르기 · 이동(벽 · 페이지 전환) · 삭제 · 메뉴 신호(editor Spec §38, ADR-0300).
 *
 * # 선택
 *
 * 묶음 선택은 도형 · 이미지의 종류별 단일 선택([ElementControllerSet])과 따로 쥐는 상태다 — 단일 선택 경로는 바뀌지 않는다.
 * 결과 규칙은 하나다([selectByLasso] · [select] 공통): 걸린 것이 없으면 모든 선택을 풀고, 도형 · 이미지 정확히 하나(획 없음)면
 * 기존 단일 선택으로 넘기고, 그 밖은 묶음 선택이다. 고른 뒤에는 메뉴를 바로 띄운다(단일 선택은 그 controller 의 메뉴 요청).
 *
 * # 이동
 *
 * 조작 중에는 문서를 바꾸지 않고 [movePreview](잡은 element 와 누적 변위 — 끄는 프레임마다 사본을 만들지 않는다)만 낸다.
 * 변위는 [ElementPagePlacement.bundleMoveDelta] 가 정한다 — 페이지 변에 닿은 축만 멈추고, grab 시점에 이미 밖에 걸친 묶음은
 * 밖으로 더 나가지 않는다(잡는 순간 · 놓는 순간 튀지 않음). 포인터가 다른 페이지로 넘어가면 [rebaseOwner] 가 그 페이지 기준으로
 * 다시 잡고 허용 초과량을 0 으로 둔다(그 페이지 안으로 들어온다).
 * 놓으면([finishMove]) 같은 페이지는 [EditorCommand.ReplaceOverlays], 전환했으면 [EditorCommand.RelocateOverlays] 한 번 —
 * Undo 항목 하나다. 변위가 0 이면 dispatch 하지 않는다.
 *
 * # 수명
 *
 * 문서가 바뀔 때(Undo 등) 고른 element 가 하나라도 소유 페이지에서 사라지면 선택을 푼다. 이동 중에는 보지 않는다.
 *
 * @param editorViewModel 문서 · 명령 dispatch SSoT.
 * @param elementControllers 단일 선택 진입(도형 · 이미지 하나일 때)과 선택 해제.
 * @param hitTestLasso 올가미 판정 — `(pageId, lasso, isCandidate) -> 걸친 element(합성 순서)`.
 * @param pageRect 페이지 사각형(page-local EMU) — 묶음 이동의 벽. 없으면 벽 없이 따른다.
 * @param scope 문서 관찰 수명 (편집 화면 수명).
 */
class LassoSelectionController(
    private val editorViewModel: EditorViewModel,
    private val elementControllers: ElementControllerSet,
    private val hitTestLasso: (pageId: PageId, lasso: List<PointEMU>, isCandidate: (PageElement) -> Boolean) -> List<PageElement>,
    private val pageRect: (PageId) -> RectEMU?,
    scope: CoroutineScope
) {

    private val _selection = MutableStateFlow<BundleSelection?>(null)
    /** 묶음 선택 (없으면 null). */
    val selection: StateFlow<BundleSelection?> = _selection.asStateFlow()

    private val _boundsEmu = MutableStateFlow<RectEMU?>(null)
    /**
     * 묶음 합집합 잉크 경계 (소유 페이지 page-local EMU) — 이동 중에는 미리보기 위치. 메뉴 anchor · 손가락 재-grab hit 의
     * 입력이다.
     */
    val boundsEmu: StateFlow<RectEMU?> = _boundsEmu.asStateFlow()

    private val _movePreview = MutableStateFlow<BundleMovePreview?>(null)
    /** 이동 중 표시 (이동 중이 아니면 null). */
    val movePreview: StateFlow<BundleMovePreview?> = _movePreview.asStateFlow()

    private val _menuRequest = MutableStateFlow(false)
    /** 묶음 메뉴 표시 신호. */
    val menuRequest: StateFlow<Boolean> = _menuRequest.asStateFlow()

    private val _boundaryBlock = MutableStateFlow<BoundaryBlock?>(null)
    /**
     * 묶음 이동이 소유 페이지 벽에 막힌 동안의 막힘 상태(없으면 null) — 편집 화면 경계 막힘 레이어가 그리기 단계에서 읽는다.
     * 막힌 변은 손가락 누적 변위가 이 프레임의 비악화 벽을 넘은 변이고([ElementPagePlacement.BundleMove.blocked]), 접촉 경계는
     * 미리보기 위치의 합집합 잉크 경계([boundsEmu] 와 같은 값)다. 놓기 · 취소 · 선택 해제에서 null 로 돌아간다.
     */
    val boundaryBlock: StateFlow<BoundaryBlock?> = _boundaryBlock.asStateFlow()

    private val _lassoPath = MutableStateFlow<LassoPathState?>(null)
    /** 진행 중 올가미 경로 (그리는 중이 아니면 null). */
    val lassoPath: StateFlow<LassoPathState?> = _lassoPath.asStateFlow()

    /** 이동 세션 — [beginMove] 에서 [finishMove] · [cancelMove] 까지. */
    private class MoveSession(
        val sourcePageId: PageId,
        val elements: List<PageElement>,
        val grabVisible: RectEMU,
        var ownerPageId: PageId,
        var rebaseX: Long = 0L,
        var rebaseY: Long = 0L,
        var allowance: ElementPagePlacement.Overflow,
        var intentX: Long = 0L,
        var intentY: Long = 0L,
        var deltaX: Long = 0L,
        var deltaY: Long = 0L
    )

    private var moveSession: MoveSession? = null

    /** 진행 중 올가미 경로를 바꾼다 (null = 그리기 끝). 입력 경로가 프레임마다 부른다. */
    fun updateLassoPath(path: LassoPathState?) {
        _lassoPath.value = path
    }

    /**
     * [ownerPageId] 페이지에서 [lasso] 에 걸친 element 를 [kinds] 종류만 골라 선택한다 — 다른 페이지 element 는 보지 않는다.
     *
     * @param lasso 올가미 점 (owner page-local EMU).
     * @param kinds 켠 종류 — 꺼진 종류는 후보가 아니다.
     * @return 선택 결과.
     */
    fun selectByLasso(ownerPageId: PageId, lasso: List<PointEMU>, kinds: Set<LassoKind>): LassoOutcome {
        val hits = hitTestLasso(ownerPageId, lasso) { element -> kindOf(element) in kinds }
        return applyOutcome(ownerPageId, hits)
    }

    /**
     * [ownerPageId] 페이지의 [elementIds] 를 [selectByLasso] 와 같은 결과 규칙으로 선택한다 — 붙여넣은 결과 선택.
     * 페이지에 없는 id 는 무시한다.
     */
    fun select(ownerPageId: PageId, elementIds: List<ElementId>): LassoOutcome {
        val wanted = elementIds.toSet()
        val elements = overlaysOf(editorViewModel.document.value, ownerPageId)
            ?.inCompositionOrder()
            ?.filter { it.id in wanted }
            .orEmpty()
        return applyOutcome(ownerPageId, elements)
    }

    /**
     * 아무것도 고르지 않은 올가미의 결과 — 묶음 선택과 단일 선택을 모두 푼다(탭 · 작은 올가미 · 페이지 밖에서 시작한 올가미).
     */
    fun selectNothing() {
        clearEverySelection()
    }

    /** 묶음 선택 · 메뉴 · 이동 미리보기를 모두 지운다 (단일 선택은 건드리지 않는다). */
    fun clear() {
        moveSession = null
        _selection.value = null
        _boundsEmu.value = null
        _movePreview.value = null
        _boundaryBlock.value = null
        _menuRequest.value = false
    }

    /**
     * owner page-local 점 [point] 가 묶음 경계([boundsEmu])를 [marginEmu] 만큼 넓힌 사각형 안인가 — 손가락 재-grab 판정.
     */
    fun contains(point: PointEMU, marginEmu: Long): Boolean {
        val bounds = _boundsEmu.value ?: return false
        return point.x >= bounds.left - marginEmu && point.x <= bounds.right + marginEmu &&
            point.y >= bounds.top - marginEmu && point.y <= bounds.bottom + marginEmu
    }

    /** 이동을 시작한다 — grab 시점 element · 합집합 잉크 경계 · 허용 초과량을 잡는다. 묶음 선택이 없으면 아무것도 하지 않는다. */
    fun beginMove() {
        val selected = _selection.value ?: return
        val elements = elementsOf(editorViewModel.document.value, selected) ?: return
        val grabVisible = elements.unionInkBoundsEmu() ?: return
        val page = pageRect(selected.ownerPageId)
        moveSession = MoveSession(
            sourcePageId = selected.ownerPageId,
            elements = elements,
            grabVisible = grabVisible,
            ownerPageId = selected.ownerPageId,
            allowance = page?.let { ElementPagePlacement.Overflow.of(grabVisible, it) } ?: ElementPagePlacement.Overflow.NONE
        )
        _menuRequest.value = false
        publishPreview()
    }

    /**
     * grab 기준 손가락 누적 변위([totalDeltaX], [totalDeltaY] — EMU)로 미리보기를 옮긴다. 변위는 페이지 벽 산식이 자른다.
     */
    fun moveBy(totalDeltaX: Long, totalDeltaY: Long) {
        val session = moveSession ?: return
        session.intentX = totalDeltaX
        session.intentY = totalDeltaY
        publishPreview()
    }

    /**
     * 포인터가 다른 페이지 band 로 넘어갔다 — 묶음을 [newOwner] 소유로 옮긴다. [deltaXEmu] · [deltaYEmu] 는 직전 소유 페이지
     * 기준 좌표를 새 페이지 기준으로 바꾸는 원점 차(직전 원점 − 새 원점)다. 허용 초과량은 0 — 묶음은 새 페이지 안으로 들어온다.
     */
    fun rebaseOwner(newOwner: PageId, deltaXEmu: Long, deltaYEmu: Long) {
        val session = moveSession ?: return
        if (newOwner == session.ownerPageId) return
        session.ownerPageId = newOwner
        session.rebaseX += deltaXEmu
        session.rebaseY += deltaYEmu
        session.allowance = ElementPagePlacement.Overflow.NONE
        publishPreview()
    }

    /** 놓기 — 같은 페이지는 [EditorCommand.ReplaceOverlays], 전환했으면 [EditorCommand.RelocateOverlays] 한 번. 변위 0 이면 dispatch 없음. */
    fun finishMove() {
        val session = moveSession ?: return
        moveSession = null
        val totalX = session.rebaseX + session.deltaX
        val totalY = session.rebaseY + session.deltaY
        val moved = session.elements.map { it.translatedBy(totalX, totalY) }
        _movePreview.value = null
        _boundaryBlock.value = null
        if (session.ownerPageId == session.sourcePageId) {
            if (totalX != 0L || totalY != 0L) {
                editorViewModel.dispatch(EditorCommand.ReplaceOverlays(session.sourcePageId, moved))
            }
        } else {
            editorViewModel.dispatch(EditorCommand.RelocateOverlays(session.sourcePageId, session.ownerPageId, moved))
        }
        // dispatch 가 동기 emit 한 문서 관찰이 원천 페이지 기준으로 선택을 풀었을 수 있다 — 커밋 결과(전환 · NoOp)의 소유
        // 페이지로 다시 잡는다.
        val ids = moved.map { it.id }
        val owner = editorViewModel.document.value.findOwnerPageId(ids.first()) ?: session.sourcePageId
        _selection.value = BundleSelection(owner, ids)
        refreshBounds(editorViewModel.document.value)
    }

    /** 이동 취소 — 미리보기를 지우고 문서를 바꾸지 않는다. */
    fun cancelMove() {
        if (moveSession == null) return
        moveSession = null
        _movePreview.value = null
        _boundaryBlock.value = null
        refreshBounds(editorViewModel.document.value)
    }

    /** 묶음 삭제 — [EditorCommand.RemoveOverlays] 한 번(Undo 항목 하나) 뒤 선택을 지운다. */
    fun delete() {
        val selected = _selection.value ?: return
        editorViewModel.dispatch(EditorCommand.RemoveOverlays(selected.ownerPageId, selected.elementIds.toSet()))
        clear()
    }

    /** 묶음 메뉴를 띄운다 (선택이 있을 때만). */
    fun requestMenu() {
        if (_selection.value != null) _menuRequest.value = true
    }

    /** 묶음 메뉴를 닫는다 (선택은 유지). */
    fun dismissMenu() {
        _menuRequest.value = false
    }

    private fun clearEverySelection() {
        clear()
        elementControllers.deselectAll()
    }

    private fun applyOutcome(ownerPageId: PageId, hits: List<PageElement>): LassoOutcome {
        if (hits.isEmpty()) {
            clearEverySelection()
            return LassoOutcome.None
        }
        clear()
        val single = hits.singleOrNull()
        if (single != null && single !is StrokeElement) {
            elementControllers.select(single)?.requestContextMenu(single.id)
            return LassoOutcome.Single(single)
        }
        elementControllers.deselectAll()
        val selection = BundleSelection(ownerPageId, hits.map { it.id })
        _selection.value = selection
        _boundsEmu.value = hits.unionInkBoundsEmu()
        _menuRequest.value = true
        return LassoOutcome.Bundle(selection)
    }

    private fun publishPreview() {
        val session = moveSession ?: return
        val grabVisible = session.grabVisible.offset(session.rebaseX, session.rebaseY)
        val page = pageRect(session.ownerPageId)
        var blocked = PageSides.NONE
        if (page == null) {
            session.deltaX = session.intentX
            session.deltaY = session.intentY
        } else {
            val move = ElementPagePlacement.bundleMoveDelta(
                grabVisible,
                page,
                PointEMU(session.intentX, session.intentY),
                session.allowance
            )
            session.deltaX = move.delta.x
            session.deltaY = move.delta.y
            session.allowance = move.allowance
            blocked = move.blocked
        }
        val totalX = session.rebaseX + session.deltaX
        val totalY = session.rebaseY + session.deltaY
        val shownBounds = session.grabVisible.offset(totalX, totalY)
        _movePreview.value = BundleMovePreview(session.sourcePageId, session.ownerPageId, session.elements, PointEMU(totalX, totalY))
        _boundsEmu.value = shownBounds
        _boundaryBlock.value = if (blocked.isEmpty) null else BoundaryBlock(session.ownerPageId, blocked, shownBounds)
    }

    private fun refreshBounds(document: Document) {
        val selected = _selection.value ?: return
        val elements = elementsOf(document, selected)
        if (elements == null) {
            clear()
        } else {
            _boundsEmu.value = elements.unionInkBoundsEmu()
        }
    }

    /** 선택 id 를 문서에서 찾는다 — 하나라도 소유 페이지에 없으면 null. */
    private fun elementsOf(document: Document, selected: BundleSelection): List<PageElement>? {
        val byId = overlaysOf(document, selected.ownerPageId)?.associateBy { it.id } ?: return null
        return selected.elementIds.map { byId[it] ?: return null }
    }

    private fun overlaysOf(document: Document, pageId: PageId): List<PageElement>? =
        (document.findPage(pageId) as? PermanentPage)?.overlays

    /**
     * 종류 필터 칸 — 포괄 갈래가 없어 새 [PageElement] 종류는 이 분기에서 올가미 칸을 정해야 컴파일된다.
     *
     * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
     */
    private fun kindOf(element: PageElement): LassoKind = when (element) {
        is StrokeElement -> LassoKind.HANDWRITING
        is ShapeElement -> LassoKind.SHAPE
        is ImageElement -> LassoKind.IMAGE
    }

    init {
        editorViewModel.document
            .onEach { document ->
                if (moveSession != null) return@onEach
                refreshBounds(document)
            }
            .launchIn(scope)
    }
}
