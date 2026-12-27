package com.starpiece.typen.presentation.compose.screens.input

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerType
import com.starpiece.typen.BuildConfig
import com.starpiece.typen.application.viewmodel.TextInteractionSession
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.FormulaTarget
import com.starpiece.typen.domain.editor.LayoutBasis
import com.starpiece.typen.domain.editor.SelectionEdge
import com.starpiece.typen.domain.editor.TextSelectionUnit
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.domain.layout.model.PointPx
import com.starpiece.typen.platform.logging.android.AndroidLogger
import com.starpiece.typen.presentation.compose.screens.model.SelectionHandleAnchors
import com.starpiece.typen.presentation.gesture.GestureAction

/**
 * 텍스트 조작이 화면에 알리거나 묻는 것. 기본값을 두지 않는다 — 배선을 빠뜨린 호출부는 컴파일되지 않는다. 각 항목의 계약은
 * [EditorInputLayer] 의 대응하는 인자가 정한다.
 *
 * @property onSelectionChanging 커서 · 선택을 바꾸기 **직전** — 편집형 칸의 편집을 지금 선택에 확정한다.
 * @property onTapDispatched 커서를 놓은 직후.
 * @property onTextSelectionDispatching 지점 선택 명령 **직전** — IME 조합을 확정한다.
 * @property onTextSelectionDispatched 지점 선택 명령 **직후** — IME 버퍼를 맞춘다. 명령이 없었으면 부르지 않는다.
 * @property onTapOutsidePage 페이지 사각형 밖 tap. [onTapDispatched] 와 함께 불리지 않는다.
 * @property formulaAt 지점 아래 수식 질의.
 * @property onFormulaTapped 수식 위 tap — 커서 배치 대신 부른다.
 * @property imeSessionActive IME 세션이 살아 있는가.
 * @property onDragActiveChanged 선택 드래그의 시작과 끝.
 */
internal class TextInputCallbacks(
    val onSelectionChanging: () -> Unit,
    val onTapDispatched: () -> Unit,
    val onTextSelectionDispatching: () -> Unit,
    val onTextSelectionDispatched: () -> Unit,
    val onTapOutsidePage: () -> Unit,
    val formulaAt: (PageId, PointEMU, LayoutBasis?) -> FormulaTarget?,
    val onFormulaTapped: (FormulaTarget) -> Unit,
    val imeSessionActive: () -> Boolean,
    val onDragActiveChanged: (Boolean) -> Unit
)

/**
 * 포인터가 떨어진 순간.
 *
 * @property type debug 로그에만 쓴다. 명령은 포인터 종류를 가리지 않는다.
 */
internal class PointerSample(val pos: PointPx, val uptimeMillis: Long, val type: PointerType)

/**
 * 텍스트 조작의 실행 — 커서 배치, 지점 선택(단어 · 문장 · 문단), 선택 드래그와 그 가장자리 자동 스크롤.
 *
 * 한 번의 조작(tap · 해제 tap · long-press · 다중 tap)은 누른 지점을 **화면에 그려져 있던 문서**로 해석한다 — 문서를 잡은 뒤 편집형
 * 칸을 확정하고([interpretOnce]), 그 문서로 좌표를 옮기고, 명령에도 같은 문서를 해석 기준([LayoutBasis])으로 싣는다. 칸 확정이
 * 레이아웃을 바꿔도 누른 글자에 커서 · 선택이 간다. 드래그는 프레임마다 지금 문서를 읽는다.
 *
 * @param editing 커서 · 선택 명령의 대상.
 * @param anchorsProvider 현재 선택 핸들의 기준점. null 이면 핸들이 떠 있지 않다.
 * @param viewport 가장자리 자동 스크롤이 화면을 옮기는 자리.
 * @param edgeBandPx 가장자리 밴드 폭(화면 px).
 * @param density 자동 스크롤 속도(dp/s → px/s) 환산의 density.
 */
internal class TextInputHandler(
    private val mapping: ScreenPageMapping,
    private val editing: TextInteractionSession,
    private val callbacks: TextInputCallbacks,
    private val anchorsProvider: () -> SelectionHandleAnchors?,
    private val viewport: InputViewportWriter,
    private val edgeBandPx: Float,
    private val density: Float
) {
    /** 이 gesture 의 선택 드래그 상태. [downPx] 는 첫 down 의 화면 px 위치. */
    fun newDrag(downPx: PointPx): SelectionDragSession = SelectionDragSession(downPx, { viewport.viewportSize }, edgeBandPx)

    /**
     * tap — 지점 아래 글자가 수식이면 커서를 놓지 않고 그 수식의 편집 패널을 연다(ADR-0290. 세션 활성 · tap 사슬 없음). 아니면 커서를
     * 놓는다. 실제로 커서를 놓은 tap 만 사슬을 잇는다.
     */
    fun tap(pos: PointPx, up: PointerSample, tap: TapSession) {
        val basis = interpretOnce(tap.inkStartBasis)
        val formula = formulaAt(pos, basis)
        if (formula != null) {
            callbacks.onFormulaTapped(formula)
            return
        }
        if (moveCursor(pos, up.type, basis)) {
            tap.tapNote = TapNote(up.uptimeMillis, up.pos, basis)
        }
    }

    /**
     * 떨어진 자리에 커서를 놓되, 그 앞에 [beforeCaret] 을 끼운다 — element 해제와 커서 배치가 한 tap 에 함께 일어나는 경우다.
     *
     * 순서는 문서 잡기 → 편집형 칸 확정 → [beforeCaret] → 커서로 고정된다. 앞의 둘이 바뀌면 커서가 누른 글자가 아닌 곳에 놓인다.
     * [tap] 과 달리 수식 분기가 없다 — 첫 tap 이 해제, 다음 tap 이 수식 패널이다.
     */
    fun placeCaret(up: PointerSample, tap: TapSession, beforeCaret: () -> Unit) {
        val basis = interpretOnce(tap.inkStartBasis)
        beforeCaret()
        if (moveCursor(up.pos, up.type, basis)) {
            tap.tapNote = TapNote(up.uptimeMillis, up.pos, basis)
        }
    }

    /**
     * 더블탭 · 트리플탭 — [count] 에 맞는 단위를 고른다(gesture Spec §10 · ADR-0116).
     *
     * 사슬 첫 tap 이 해석한 문서를 잇는다 — 첫 tap 이 칸을 확정했으면 지금 화면은 확정 뒤 문서지만 사용자가 겨눈 글자는 첫 tap 때 본
     * 글자다. 고르지 못했으면(지점이 페이지 밖) 단일 tap 의 처분으로 떨어지고 사슬을 잇지 않는다.
     */
    fun multiTap(pos: PointPx, count: Int, up: PointerSample, tap: TapSession) {
        val unit = textMultiTapUnit(count)
        val basis = interpretOnce(tap.chainBasis)
        callbacks.onTextSelectionDispatching()
        val outcome = selectText(pos, up.type, unit, basis)
        if (outcome != null) {
            tap.tapNote = TapNote(up.uptimeMillis, up.pos, basis)
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(INPUT_LOG_TAG, "TextMultiTap count=$count unit=$unit")
            }
        } else {
            moveCursor(pos, up.type, basis)
        }
    }

    /**
     * long-press — 단어를 고르고, 실제로 골랐으면(`WordSelected`) 손을 떼지 않고 이어지는 드래그를 연다. 그 밖(단어 없음 · 명령
     * 없음)에는 드래그가 성립하지 않은 채로 남고, 이벤트를 받는 쪽이 그것을 보고 엔진에 취소를 넣는다.
     *
     * @param tapCount 이 gesture 의 tap 횟수. 로그에만 쓴다.
     */
    fun longPress(pos: PointPx, pointerType: PointerType, tapCount: Int, tap: TapSession, drag: SelectionDragSession) {
        val basis = interpretOnce(tap.inkStartBasis)
        callbacks.onTextSelectionDispatching()
        val outcome = selectText(pos, pointerType, TextSelectionUnit.Word, basis)
        if (outcome is ExecutionOutcome.WordSelected) {
            beginDrag(SelectionEdge.End, pos, tapCount, drag)
        }
    }

    /**
     * 선택 핸들 잡기 — 잡은 끝이 focus 가 아니면 anchor 와 focus 를 맞바꾸고(문서 · Undo 무변동) 드래그를 연다.
     *
     * @param tapCount 이 gesture 의 tap 횟수. 로그에만 쓴다.
     */
    fun grabHandle(edge: SelectionEdge, tapCount: Int, drag: SelectionDragSession) {
        editing.dispatch(EditorCommand.AlignSelectionFocus(edge))
        beginDrag(edge, drag.downPx, tapCount, drag)
    }

    /**
     * 드래그 한 프레임.
     *
     * 0. 잡기가 성립하지 않았으면 중단을 세우고 끝낸다 — 세우지 않으면 엔진이 드래그 상태에 머물며 포인터를 뗄 때까지 삼킨다.
     * 1. **외부 소거 관측** — 스스로 만든 값이 아닌 접힌 선택이 보이거나 IME 세션이 꺼졌으면 명령 없이 중단을 세운다.
     * 2. **가장자리 자동 스크롤**(renderer Spec §22 · ADR-0117) — 손가락 위치(오프셋 보정 전)로 본다. 밴드 밖이면 무장하고 타이머를
     *    되돌린다. 무장한 채 밴드 안이면 첫 프레임은 타이머만 켜고, 그 뒤로는 실제 경과(상한
     *    [TextSelectionEdgeScroll.MAX_STEP_DT_MS])만큼 화면을 옮긴다. 문서 끝에서 변환이 바뀌지 않으면 쓰지 않는다.
     * 3. **선택 확장** — 잡기 오프셋을 뺀 지점을 2 의 이동이 반영된 변환으로 옮겨 focus 를 보낸다. 손가락이 멈춰 있어도 화면이 흐르면
     *    목표가 바뀌므로 tick 마다 다시 보낸다.
     * 4. 다음 프레임의 외부 소거 판정 기준을 남긴다.
     *
     * @param nowMs 이 프레임의 시각(ms). 실 이동은 이벤트 시각, tick 은 주입 시계의 시각이고 두 값은 같은 시각축이다
     *   ([LocalUptimeClock][com.starpiece.typen.presentation.compose.screens.layers.LocalUptimeClock]).
     */
    fun dragTo(pos: PointPx, nowMs: Long, drag: SelectionDragSession) {
        val edge = drag.edge
        val grabOffset = drag.grabOffsetPx
        if (edge == null || grabOffset == null) {
            drag.aborted = true
            return
        }

        val currentSelection = editing.selection.value
        val collapsedByOthers = drag.lastSelfSelection != null &&
            currentSelection != drag.lastSelfSelection &&
            currentSelection.isCollapsed
        if (collapsedByOthers || !callbacks.imeSessionActive()) {
            drag.aborted = true
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(INPUT_LOG_TAG, "selLifecycle trigger=handleDrag phase=abort edge=$edge tapCount=${drag.tapCount}")
            }
            return
        }

        scrollAtEdge(pos, nowMs, drag)

        val hit = mapping.pageLocalAt(PointPx(pos.x - grabOffset.x, pos.y - grabOffset.y))
        if (hit != null) {
            editing.dispatch(
                EditorCommand.ExtendSelection(CursorTarget.Coordinate(pageId = hit.pageId, pointPageLocal = hit.point))
            )
        }

        drag.lastSelfSelection = editing.selection.value
        drag.lastPointerPx = pos
    }

    /** 드래그 종료 — 놓기 · 두 번째 손가락 · 취소가 함께 쓴다. 선택은 되돌리지 않는다. 진행 중이 아니면 아무 일도 하지 않는다. */
    fun endDrag(drag: SelectionDragSession) {
        if (!drag.dragActive) return
        drag.dragActive = false
        callbacks.onDragActiveChanged(false)
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(INPUT_LOG_TAG, "selLifecycle trigger=handleDrag phase=end edge=${drag.edge} tapCount=${drag.tapCount}")
        }
    }

    /**
     * 한 번의 조작이 위치를 해석할 문서를 정하고, 편집형 칸의 편집을 지금 선택에 확정한다. 문서를 먼저 잡아야 한다 — 확정이 문서의
     * 레이아웃을 바꿀 수 있다.
     *
     * @param prior 이미 정해진 문서(사슬 첫 tap 이나 잉크 경로 첫머리가 잡은 것). null 이면 지금 화면의 문서.
     */
    private fun interpretOnce(prior: Document?): Document {
        val basis = prior ?: mapping.documentProvider()
        callbacks.onSelectionChanging()
        return basis
    }

    /** [basis] 로 해석한 좌표 변환. */
    private fun mappingOn(basis: Document): ScreenPageMapping = mapping.readingFrom(basis)

    /**
     * 화면 px 지점 아래 수식. 문서 밖 · 수식이 아닌 글자 · 글자 밖이면 null. 페이지 사각형 밖도 null 이다 — 그 지점의 점은 페이지
     * 변으로 접혀 변에 닿은 수식을 짚을 수 있지만, 사각형 밖 tap 은 수식을 열지 않는다.
     */
    private fun formulaAt(pos: PointPx, basis: Document): FormulaTarget? {
        val at = mappingOn(basis)
        val hit = at.pageLocalAt(pos) ?: return null
        if (at.isOutsidePageRect(pos, hit)) return null
        return callbacks.formulaAt(hit.pageId, hit.point, LayoutBasis(basis))
    }

    /**
     * 화면 px 지점에 커서를 놓는다.
     *
     * 페이지 밖(문서 주축 범위 밖, 또는 페이지 사이 간격 · 교차축 회색 — editor Spec §18.8 · §24.5)이면 커서 대신 펼친 선택과 메뉴
     * 신호를 거두고 페이지 밖 tap 을 알린다. 페이지 안이지만 글자가 없는 여백 띠는 명령을 보내고 엔진이 처분한다.
     *
     * IME 세션이 꺼진 상태의 tap 은 이동이 아니라 배치라 서식 의도를 보존한다(`resumesEditing`, editor Spec §4.3.3.3).
     *
     * @return 커서 명령을 실제로 보냈으면 true.
     */
    private fun moveCursor(pos: PointPx, pointerType: PointerType, basis: Document): Boolean {
        val at = mappingOn(basis)
        val hit = at.pageLocalAt(pos)
        if (hit == null || at.isOutsidePageRect(pos, hit)) {
            if (BuildConfig.DEBUG) {
                val reason = if (hit == null) "no PageLocalHit" else "outside page rect"
                AndroidLogger.debug(
                    INPUT_LOG_TAG,
                    "tap ignored: $reason at screen (${pos.x}, ${pos.y}) — selLifecycle trigger=marginTap collapseIfActive"
                )
            }
            editing.collapseSelectionIfActive()
            callbacks.onTapOutsidePage()
            return false
        }

        val resumesEditing = !callbacks.imeSessionActive()
        editing.dispatch(
            EditorCommand.MoveCursor(
                target = CursorTarget.Coordinate(pageId = hit.pageId, pointPageLocal = hit.point, basis = LayoutBasis(basis)),
                resumesEditing = resumesEditing
            )
        )
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                INPUT_LOG_TAG,
                "MoveCursor dispatched: PointerType=$pointerType, pageId=${hit.pageId.raw}, " +
                    "pageLocalEMU=(${hit.point.x}, ${hit.point.y}), resumesEditing=$resumesEditing"
            )
        }
        callbacks.onTapDispatched()
        return true
    }

    /**
     * 화면 px 지점의 [unit] 을 고른다 — 단어는 `SelectWordAt`, 문장 · 문단은 `SelectTextUnitAt`.
     *
     * 페이지 밖이면 무시한다(선택 · 세션 무변경 — editor Spec §18.8, ADR-0105). 같은 회색 지점에서 tap 은 세션을 끝내는데 지점 선택이
     * 성립하면 모순이다. 키보드를 올리거나 내리지 않는다.
     *
     * @return 명령의 결과. 명령을 보내지 않았으면 null.
     */
    private fun selectText(pos: PointPx, pointerType: PointerType, unit: TextSelectionUnit, basis: Document): ExecutionOutcome? {
        val at = mappingOn(basis)
        val hit = at.pageLocalAt(pos)
        if (hit == null || at.isOutsidePageRect(pos, hit)) {
            if (BuildConfig.DEBUG) {
                val reason = if (hit == null) "no PageLocalHit" else "outside page rect"
                AndroidLogger.debug(
                    INPUT_LOG_TAG,
                    "text unit selection ignored: $reason at screen (${pos.x}, ${pos.y}) unit=$unit"
                )
            }
            return null
        }

        val command = if (unit == TextSelectionUnit.Word) {
            EditorCommand.SelectWordAt(pageId = hit.pageId, pointPageLocal = hit.point, basis = LayoutBasis(basis))
        } else {
            EditorCommand.SelectTextUnitAt(pageId = hit.pageId, pointPageLocal = hit.point, unit = unit, basis = LayoutBasis(basis))
        }
        editing.dispatch(command)
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                INPUT_LOG_TAG,
                "$command dispatched: PointerType=$pointerType, pageId=${hit.pageId.raw}, " +
                    "pageLocalEMU=(${hit.point.x}, ${hit.point.y})"
            )
        }
        callbacks.onTextSelectionDispatched()
        return editing.lastOutcome.value
    }

    /**
     * 드래그를 연다 — 잡은 끝의 잡기 오프셋을 구한다. 기준점은 핸들이 보이는 자리가 아니라 글자 사각형 안쪽의 focus 기준점이다
     * ([SelectionHandleAnchors.startFocusRef] · [SelectionHandleAnchors.endFocusRef]) — 보이는 자리를 쓰면 다음 줄에 붙는다.
     *
     * 핸들이 이미 사라졌거나 페이지를 못 찾으면 성립하지 않은 채로 둔다. 정리는 이벤트를 받는 쪽이 한다 — 여기서 엔진 상태를 고치지
     * 않는다.
     */
    private fun beginDrag(edge: SelectionEdge, downPx: PointPx, tapCount: Int, drag: SelectionDragSession) {
        val anchors = anchorsProvider() ?: return
        val focusRef = if (edge == SelectionEdge.Start) anchors.startFocusRef else anchors.endFocusRef
        val focusRefPx = mapping.screenPxOf(focusRef.pageId, focusRef.point) ?: return

        drag.edge = edge
        drag.grabOffsetPx = PointPx(downPx.x - focusRefPx.x, downPx.y - focusRefPx.y)
        drag.lastSelfSelection = editing.selection.value
        drag.tapCount = tapCount
        drag.dragActive = true
        callbacks.onDragActiveChanged(true)
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(INPUT_LOG_TAG, "selLifecycle trigger=handleDrag phase=grab edge=$edge tapCount=${drag.tapCount}")
        }
    }

    /** [dragTo] 의 2 — 가장자리 자동 스크롤. */
    private fun scrollAtEdge(pos: PointPx, nowMs: Long, drag: SelectionDragSession) {
        val viewportSize = viewport.viewportSize
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return

        val vector = edgeVector(pointerPx = Offset(pos.x, pos.y), viewportSize = viewportSize, bandPx = edgeBandPx)
        if (vector == null) {
            drag.edgeArmed = true
            drag.lastEdgeStepUptimeMs = null
            return
        }
        if (!drag.edgeArmed) return

        val lastStepUptimeMs = drag.lastEdgeStepUptimeMs
        drag.lastEdgeStepUptimeMs = nowMs
        // 밴드에 들어온 첫 프레임 — 경과 시간이 아직 없다.
        if (lastStepUptimeMs == null) return

        val dtMillis = (nowMs - lastStepUptimeMs).coerceIn(0L, TextSelectionEdgeScroll.MAX_STEP_DT_MS)
        val speed = speedPxPerSec(
            penetration = vector.penetration,
            minSpeed = TextSelectionEdgeScroll.MIN_SPEED_DP_PER_SEC * density,
            maxSpeed = TextSelectionEdgeScroll.MAX_SPEED_DP_PER_SEC * density
        )
        val stepPx = edgeStepPx(speed, dtMillis)
        if (stepPx <= 0f) return

        val panDelta = edgePanDelta(vector.ex to vector.ey, stepPx)
        val written = viewport.apply(
            action = GestureAction.ViewportTransform(centroid = pos, factor = 1f, panDelta = panDelta),
            skipIfUnchanged = true
        )
        if (BuildConfig.DEBUG) {
            // write=false — 문서 끝이라 변환이 그대로다. 실기기의 "문서 끝 정지" 판정이 이 값의 연속 false 를 읽는다.
            AndroidLogger.debug(INPUT_LOG_TAG, "edgeScroll dt=$dtMillis stepPx=$stepPx pan=$panDelta write=${written != null}")
        }
    }
}
