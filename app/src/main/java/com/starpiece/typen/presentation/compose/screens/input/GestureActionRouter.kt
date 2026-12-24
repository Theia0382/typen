package com.starpiece.typen.presentation.compose.screens.input

import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.isShiftPressed
import com.starpiece.typen.presentation.gesture.GestureAction
import com.starpiece.typen.presentation.gesture.GestureContext

/**
 * 액션을 실행하는 프레임.
 *
 * @property change 이 프레임의 추적 포인터 change. 새 포인터 이벤트가 없는 실행(첫 down · long-press 시한 · 합성 이벤트)에서는 이미
 *   받은 change 다.
 * @property event 이 프레임의 포인터 이벤트. 새 이벤트가 없으면 null.
 * @property trackedId 이 gesture 의 첫 down 포인터. [change] 의 id 로 대신하지 않는다 — 프레임에 추적 포인터가 없으면 [change] 는
 *   다른 포인터의 것이다.
 */
internal class ActionFrame(
    val change: PointerInputChange,
    val event: PointerEvent?,
    private val trackedId: PointerId
) {
    /** 이 프레임의 추적 포인터를 소비한다. */
    fun consume() = change.consume()

    /** 화면을 옮긴 프레임의 소비 — 두 손가락 프레임이면 모든 change 를, 아니면 추적 포인터만. */
    fun consumeViewport() {
        if (event != null && event.countedTouchCount(trackedId) >= 2) {
            event.changes.forEach { it.consume() }
        } else {
            change.consume()
        }
    }

    fun sample(): PointerSample = PointerSample(change.position.toPointPx(), change.uptimeMillis, change.type)
}

/**
 * 엔진이 낸 액션을 책임별 처리기에 나눠 주고, 입력을 소비할지 정한다.
 *
 * - **한 액션에 갈래 하나** — `else` 를 두지 않는다. 액션 종류가 늘면 여기서 컴파일이 멈춘다
 * - **처리기는 서로를 모른다** — 두 책임에 걸친 액션(`Deselect`)은 여기서 잇는다
 * - **순서** — 한 전이의 액션을 목록 순서대로 실행하고 다시 판정하지 않는다(gesture Spec §7.2)
 * - **소비** — 액션마다 다르다(gesture Spec §7.1). 취소 계열은 소비하지 않는다. 두 번째 손가락이면 같은 프레임의 화면 이동이 소비하고,
 *   시스템 취소면 떨어짐이 이미 소비된 채 온다. long-press 가 낸 액션은 이미 받은 down 으로 실행하므로, 드래그로 이어지는
 *   `TextLongPress` · `SelectionHandleGrab` 만 소비한다
 *
 * @param element null(미배선)이면 element 액션을 실행하지 않는다.
 * @param lasso null(미배선)이면 묶음 액션과 올가미 취소를 실행하지 않는다.
 * @param shape null(미배선)이면 도형 취소를 실행하지 않는다.
 * @param rotationSnapEnabled 회전 스냅 설정 — 회전 프레임마다 다시 읽는다.
 * @param tickClock 합성 tick 프레임의 시각. 포인터 이벤트의 `uptimeMillis` 와 같은 시각축이어야 한다.
 */
internal class GestureActionRouter(
    private val text: TextInputHandler,
    private val element: ElementInputHandler?,
    private val lasso: LassoInputHandler?,
    private val placement: PlacementInputHandler,
    private val pen: PenInputHandler,
    private val eraser: EraserInputHandler,
    private val shape: ShapeInputHandler?,
    private val viewport: InputViewportWriter,
    private val rotationSnapEnabled: () -> Boolean,
    private val tickClock: () -> Long
) {
    fun execute(actions: List<GestureAction>, frame: ActionFrame, ctx: GestureContext, session: GestureSession) {
        for (action in actions) {
            when (action) {
                // ── 텍스트 ──
                is GestureAction.TextTap -> {
                    text.tap(action.pos, frame.sample(), session.tap)
                    frame.consume()
                }

                is GestureAction.TextMultiTap -> {
                    text.multiTap(action.pos, action.count, frame.sample(), session.tap)
                    frame.consume()
                }

                is GestureAction.TextLongPress -> {
                    text.longPress(action.pos, frame.change.type, ctx.tapCount, session.tap, session.selectionDrag)
                    frame.consume()
                }

                is GestureAction.SelectionHandleGrab -> {
                    text.grabHandle(action.hit.edge, ctx.tapCount, session.selectionDrag)
                    frame.consume()
                }

                is GestureAction.SelectionDragTo -> {
                    session.lastDragChange = frame.change
                    // 합성 tick 은 새 이벤트가 없으므로 주입 시계를 읽는다. 두 값이 같은 시각축이라 한 타이머에 이어 적분된다.
                    val nowMs = if (frame.event == null) tickClock() else frame.change.uptimeMillis
                    text.dragTo(action.pos, nowMs, session.selectionDrag)
                    frame.consume()
                }

                GestureAction.SelectionDragEnd -> text.endDrag(session.selectionDrag)

                // ── element · 묶음 ──
                is GestureAction.ElementGrab -> if (element != null) {
                    session.manipulation = element.grab(action.hit)
                    frame.consume()
                }

                is GestureAction.BundleGrab -> if (lasso != null) {
                    session.manipulation = lasso.grabBundle(action.hit)
                    frame.consume()
                }

                is GestureAction.ElementDragTo -> {
                    session.manipulation?.dragTo(
                        action.pos,
                        rotationSnapActive(rotationSnapEnabled(), frame.event?.keyboardModifiers)
                    )
                    frame.consume()
                }

                GestureAction.ElementRelease -> {
                    session.takeManipulation()?.release()
                    frame.consume()
                }

                GestureAction.ElementCancel -> session.takeManipulation()?.cancel()
                is GestureAction.ElementTap -> element?.tap(action.hit)
                is GestureAction.ElementContextMenu -> element?.contextMenu(action.hit)
                GestureAction.ElementDeselect -> element?.deselectAll()
                GestureAction.BundleContextMenu -> lasso?.requestMenu()

                // element 를 풀고 떨어진 자리에 커서를 놓는다. 액션이 위치를 싣지 않아 이 프레임의 위치를 쓴다.
                GestureAction.Deselect -> {
                    text.placeCaret(frame.sample(), session.tap, beforeCaret = { element?.deselectAll() })
                    frame.consume()
                }

                // ── 이미지 배치 ──
                is GestureAction.PlacementStart -> {
                    placement.start(action.pos, session.placement)
                    frame.consume()
                }

                is GestureAction.PlacementMove -> {
                    placement.move(action.pos, session.placement)
                    frame.consume()
                }

                GestureAction.PlacementEnd -> {
                    placement.end(session.placement)
                    frame.consume()
                }

                GestureAction.PlacementCancel -> placement.cancel(session.placement)

                // ── 그리기 취소 — 그리기 루프가 두 번째 손가락에서 넘긴 진행 상태를 거둔다 ──
                // 획과 지우개는 엔진에서 같은 상태라 둘 다 거둔다. 그리던 쪽이 아니면 무동작이다.
                GestureAction.StrokeCancel -> {
                    pen.cancel()
                    eraser.hideCursor()
                }

                GestureAction.ShapeDrawCancel -> shape?.cancel()
                GestureAction.LassoCancel -> lasso?.cancel()

                // ── 화면 이동 ──
                is GestureAction.ViewportTransform ->
                    if (viewport.apply(action, skipIfUnchanged = false) != null) frame.consumeViewport()

                GestureAction.None -> Unit
            }
        }
    }
}

/**
 * 이 프레임 회전에 스냅을 적용하는가 — 회전 스냅 설정이 켜져 있고 그 프레임 포인터 이벤트에서 Shift 를 누르고 있지
 * 않을 때만 참이다. 설정을 끈 동안에는 Shift 와 무관하게 거짓이다. 포인터 이벤트가 없는 프레임([modifiers] null — 첫 down 의
 * 액션 실행)은 Shift 를 누르지 않은 것으로 본다.
 *
 * Shift 는 키 이벤트가 아니라 회전 프레임과 같은 포인터 이벤트의 키보드 modifier 로 읽는다 — 키 이벤트는 포커스 노드로
 * 가므로 회전 프레임과 시점이 어긋날 수 있다.
 *
 * @param snapEnabled 회전 스냅 설정(켬 · 끔).
 * @param modifiers 이 프레임 포인터 이벤트의 키보드 modifier(없으면 null).
 */
internal fun rotationSnapActive(snapEnabled: Boolean, modifiers: PointerKeyboardModifiers?): Boolean =
    snapEnabled && modifiers?.isShiftPressed != true
