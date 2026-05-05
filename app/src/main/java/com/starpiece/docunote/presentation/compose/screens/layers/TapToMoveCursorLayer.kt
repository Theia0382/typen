package com.starpiece.docunote.presentation.compose.screens.layers

import android.util.Log
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.presentation.rendering.PageLocalHit
import com.starpiece.docunote.presentation.rendering.ViewportManager
import kotlin.math.abs

private const val TAG = "TapToMoveCursorLayer"

/**
 * Tap → cursor placement Layer Composable (DOCUNOTE-158 Iteration 5 Stage 3 — D_ITER5-7 = A +
 * UDQ_ITER5-2 = A + UDQ_ITER5-13 = A + UDQ_ITER5-20 = A) +
 * Iteration 6 Stage 3 — onTapDispatched callback (D_ITER6-1 = A' + UDQ_ITER6-4 = A +
 * UDQ_ITER6-6 = A) +
 * **Iteration 7 Stage 2 — PointerType 분기** (D_ITER7-2 = B-1 + UDQ_ITER7-3 = A 정합 — F2 보조).
 *
 * # 책임 (Iteration 5 Stage 3 — tap → cursor placement chain)
 *
 * [com.starpiece.docunote.presentation.input.InputMode.TextInput] 활성 시
 * [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 Box 안 (Canvas 와
 * sibling, [CursorLayer] 와 sibling) 에 placement 되어 다음을 책임진다:
 *
 * 1. **1-finger tap 추적** ([awaitEachGesture] + [awaitFirstDown]) — 사용자 손가락의 단순 tap
 *    (down → up, drag 거리 < `viewConfiguration.touchSlop`) 을 추적한다. drag / multi-touch 는
 *    본 Layer 가 추적하지 않으므로 부모
 *    [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 `awaitEachGesture`
 *    multi-touch only path (Iteration 4 Stage 1 산출) +
 *    [androidx.compose.foundation.verticalScroll] 의 1-finger drag scroll 정합이 자연 보존된다.
 * 2. **content-pixel → page-local EMU 변환** ([ViewportManager.contentPixelToPageLocalEMU]) —
 *    UDQ_ITER5-20 = A 정합 (SSoT — ViewportManager 단일 위치, Iteration 4 Stage 3 산출 활용).
 *    Compose pointer event 의 layout-local 좌표는 본 Layer 가 EditorCanvas Box 안 verticalScroll
 *    의 자식으로 placement 되므로 layout-local = content space 가 정합한다 (R1 정합 — Stage 1 의
 *    graphicsLayer 가 안 Canvas 에만 적용되어 본 Layer 의 pointer event 좌표는 unzoomed input
 *    space 보존).
 * 3. **EditorCommand.MoveCursor dispatch** — [PageLocalHit] non-null 일 때만
 *    [EditorCommand.MoveCursor] + [CursorTarget.Coordinate] 로 dispatch.
 *    [com.starpiece.docunote.domain.editor.EditorEngine.resolveCursorAtPoint] 가 LayoutEngine.hitTestText
 *    위임 + Cursor 3-tuple 산출 + 새 Document 반환 path 를 자동 수행한다.
 * 4. **빈 영역 tap = no-op** (UDQ_ITER5-13 = A 정합) — [PageLocalHit] null (cumulative content
 *    영역 밖 — e.g., 마지막 page 이후 padding 영역) 케이스는 dispatch 0. 사용자 입력 유실 회피
 *    + 도메인 invariant 안전성 (LayoutEngine.hitTestText 의 default body null fallback —
 *    Stage 2 R1 정합 — 까지의 중복 호출 회피).
 * 5. **onTapDispatched callback 호출** (Iteration 6 Stage 3 — D_ITER6-1 = A' + UDQ_ITER6-4 = A +
 *    UDQ_ITER6-6 = A 정합) — [EditorCommand.MoveCursor] dispatch 직후 호출자가 주입한
 *    [onTapDispatched] callback 을 호출한다. 호출자
 *    ([com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 가 cascading,
 *    [com.starpiece.docunote.presentation.compose.editor.EditorScreen] 이 closure 본문 작성)
 *    가 본 callback 안에서 **invisible BasicTextField 의 imeFocusRequester.requestFocus() +
 *    LocalSoftwareKeyboardController.show() + imeTextFieldValue reset (TextFieldValue("")**)
 *    을 수행하여 IME 활성화 + buffer reset (Stage 2 산출 ImeTextDiff suffix-stripping 의 다음
 *    onValueChange 가 oldText="" / newText="입력문자" 등으로 진입 → 정확한 diff 산출).
 *
 *    callback 위치 — [PageLocalHit] non-null 분기 안 dispatch 직후 (default `{}` — 호출자가
 *    인자 생략 시 IME 활성화 0 / buffer reset 0). [PageLocalHit] null (빈 영역 tap) 케이스는
 *    callback 호출 0 (UDQ_ITER5-13 = A 정합 — dispatch 와 동일 분기 흡수, IME 미활성화).
 *
 * # DOCUNOTE-158 Iteration 7 Stage 2 — PointerType 분기 (D_ITER7-2 = B-1 + UDQ_ITER7-3 = A 정합)
 *
 * 본 Stage 2 영역에서 본 Layer 의 [pointerInput] body 는 기존 [androidx.compose.foundation.gestures.detectTapGestures]
 * → **`awaitEachGesture` + `awaitFirstDown` PointerType 분기** path 로 전환되었다. 기존
 * `detectTapGestures` 는 PointerType 정보를 onTap callback 으로 전달하지 않는 한계가 있어
 * Stylus / Eraser pointer 도 cursor placement 분기로 진입하던 회귀 (F2 보조 — Investigation 의
 * Stylus 가 본 Layer 에 의해 흡수되어 InkInputLayer 의 stroke path 진입 0 의 우려) 가 있었다.
 *
 * ## Product Semantics (Reworked Investigation 정합)
 *
 * | 입력 | 처리 |
 * |------|------|
 * | [PointerType.Touch] | tap detection 진입 (cursor placement 가능) |
 * | [PointerType.Stylus] | **skip** (consume 0 → 부모 path 위임 — InkInputLayer 영역) |
 * | [PointerType.Eraser] | **skip** (consume 0 → 부모 path 위임 — InkInputLayer 영역) |
 * | [PointerType.Mouse] / [PointerType.Unknown] | skip (defensive — 미정의 동작 회피) |
 *
 * skip 동작은 firstDown.consume() 미수행 + `return@awaitEachGesture` 로 구현된다.
 * 부모 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 multi-touch only
 * `awaitEachGesture` path (Iteration 4 Stage 1 산출) + sibling
 * [com.starpiece.docunote.presentation.compose.screens.layers.InkInputLayer]
 * (Iteration 6 Stage 4 산출 + Iteration 7 Stage 3 영역에서의 pointerInput 격상) 가 자연 dispatch
 * 받는다 (consume 0 → 부모 path 의 `awaitFirstDown(requireUnconsumed = false)` 가 down 흡수).
 *
 * ## tap detection 본문 (KISS — Compose Foundation 정합)
 *
 * 본 Stage 2 영역에서는 KISS 정합으로 단순한 tap detection 본문만 직접 작성한다 — [PointerType.Touch]
 * 진입 시 `awaitFirstDown` 의 position 을 기점으로 후속 [androidx.compose.ui.input.pointer.PointerEvent]
 * 를 추적하여:
 *
 * 1. **drag detection** — `change.position - initialPosition` 거리가 `viewConfiguration.touchSlop`
 *    초과 시 tap cancel (drag 시작 → 부모 verticalScroll 의 1-finger drag scroll path 위임).
 * 2. **up detection** — `change.changedToUp()` 진입 시 (drag 미발생) cursor placement dispatch
 *    + onTapDispatched callback 호출 + change.consume().
 *
 * double-tap / long-press 등 추가 detection 정밀도는 본 Stage 영역 외 (KISS — v0.x scope 외).
 * 기존 `detectTapGestures` 의 multi-tap timeout 정밀도는 보존하지 않는다 (Investigation 의 본
 * Layer 책임은 단일 tap → cursor placement 만, 그 외 detection 은 향후 영역).
 *
 * # R1 정합 (1차 Planning §3.2.5) — pointerInput 좌표 unzoomed input space
 *
 * Stage 1 의 graphicsLayer 가 안 Canvas 에만 적용되어 본 Layer 는 zoom 합성 무관 unzoomed input
 * space 의 pointer event 좌표를 받는다 ([com.starpiece.docunote.presentation.compose.screens.EditorCanvas]
 * 의 Box / 안 Canvas 분리 정합). 향후 Iteration 6+ 에서 visual zoom 합성 영역 진화 시 좌표
 * 변환 path 는 [ViewportManager.contentPixelToPageLocalEMU] 단일 SSoT 위치에 inverse-transform
 * 합성 단계가 추가될 예정 (UDQ_ITER5-20 = A 정합 — 본 Layer 의 변경 0).
 *
 * # consume 정책 (Iteration 7 Stage 2 갱신)
 *
 * `awaitEachGesture` 본문에서 본 Layer 의 consume 정책은:
 *
 * - **Touch tap 검출** (drag 미발생 + up): up event 를 consume — 부모 verticalScroll 의 1-finger
 *   drag scroll 영향 0, 부모 awaitEachGesture 의 1-finger consume 0 path 무관.
 * - **Touch drag** (touchSlop 초과): consume 0 → 부모 verticalScroll 자연 위임 (page scroll 활성
 *   — Iteration 4 Stage 1 산출 정합).
 * - **Stylus / Eraser / 그 외**: consume 0 → 부모 awaitEachGesture multi-touch path / sibling
 *   InkInputLayer 자연 위임 (Iteration 7 Stage 3 영역에서 InkInputLayer 가 pointerInput 격상으로
 *   Stylus 흡수 path 보장).
 *
 * # 도메인 명명 — `TapToMoveCursorLayer`
 *
 * 약식 식별자 (`TML`, `TapLayer`) 사용 금지. 본 Composable 의 책임 (tap → cursor placement) 을
 * 명시 (UDQ_ITER5-2 = A 정합 — UnifiedGestureLayer v1 의 다중 책임 의존 회피, 신규 단일 책임 Layer
 * 작성).
 *
 * # placement 정합
 *
 * 본 Composable 은 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 Box
 * 안 `when (inputMode)` 분기 안 `is InputMode.TextInput` branch 에서 호출된다 — Box 의 Canvas
 * 자식 다음 위치 (Z-order 상 Canvas 위 overlay, [CursorLayer] 와 sibling). 본 Layer 의 size 는
 * [Modifier.fillMaxSize] 로 Box 의 자식 layout (= cumulative content height) 전체를 차지하도록
 * 한다 — 사용자가 어느 page 위에서든 tap 가능.
 *
 * @param document 현재 [Document] (target page resolution + content pixel → EMU 변환의 source).
 * @param editorViewModel [EditorViewModel] 인스턴스 — [EditorCommand.MoveCursor] dispatch 의
 *   진입점.
 * @param viewportManager [ViewportManager] 인스턴스 (UDQ_ITER5-20 = A 정합 — content-pixel →
 *   page-local EMU 변환의 SSoT 단일 위치, Iteration 4 Stage 3 산출 [ViewportManager.contentPixelToPageLocalEMU]
 *   활용).
 * @param dpi content space pixel ↔ EMU 변환의 dpi (Editor 매체 — `LocalDensity.current.density
 *   * 160f`). EditorCanvas 가 caller 로서 동일 dpi 를 cascading 한다 (RenderMediaContext.dpi 와
 *   SSoT 정합).
 * @param onTapDispatched [EditorCommand.MoveCursor] dispatch 직후 호출되는 callback (Iteration
 *   6 Stage 3 — D_ITER6-1 = A' + UDQ_ITER6-4 = A + UDQ_ITER6-6 = A 정합). 호출자
 *   ([com.starpiece.docunote.presentation.compose.editor.EditorScreen]) 가 closure 본문 안에서
 *   invisible BasicTextField 의 imeFocusRequester.requestFocus() +
 *   LocalSoftwareKeyboardController.show() + imeTextFieldValue reset (TextFieldValue("")) 을
 *   수행한다. default `{}` — 호출자 (EditorCanvas) 가 인자 생략 시 IME 활성화 0 (defensive).
 *   호출 시점 — [PageLocalHit] non-null 분기 안 dispatch 직후 (빈 영역 tap 의 경우 호출 0).
 * @param modifier Compose [Modifier] (호출자 EditorCanvas 가 [Modifier.fillMaxSize] 등으로 layout
 *   결정).
 *
 * @see CursorLayer
 * @see EditorCommand.MoveCursor
 * @see CursorTarget.Coordinate
 * @see ViewportManager.contentPixelToPageLocalEMU
 * @see com.starpiece.docunote.presentation.compose.screens.EditorCanvas
 */
@Composable
fun TapToMoveCursorLayer(
    document: Document,
    editorViewModel: EditorViewModel,
    viewportManager: ViewportManager,
    dpi: Float,
    onTapDispatched: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Layout(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // DOCUNOTE-158 Iteration 7 Stage 2 — awaitEachGesture + awaitFirstDown PointerType
                //   분기 path (D_ITER7-2 = B-1 + UDQ_ITER7-3 = A 정합 — F2 보조).
                //   기존 detectTapGestures path 는 PointerType 정보를 onTap callback 으로 전달
                //   안 하는 한계 → 본 Stage 영역에서 awaitEachGesture 본문 직접 작성 + PointerType
                //   분기 도입.
                //
                //   PointerInputScope 안 viewConfiguration property 는 Compose Foundation 의
                //   PointerInputScope interface 가 자체 노출하는 ViewConfiguration (touchSlop /
                //   longPressTimeoutMillis 등 검증 상수 SSoT). LocalViewConfiguration.current 와
                //   동일 의미 — pointerInput 본문 안에서는 직접 viewConfiguration 사용 정합.
                val touchSlop = viewConfiguration.touchSlop

                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)

                    // ============================================================================
                    // DOCUNOTE-158 Iteration 7 Stage 2 — PointerType 분기 (D_ITER7-2 = B-1 +
                    //   UDQ_ITER7-3 = A 정합).
                    //
                    // ## Product Semantics (Reworked Investigation 정합)
                    // | 입력 | 처리 |
                    // |------|------|
                    // | PointerType.Touch | tap detection 진입 (cursor placement 가능) |
                    // | PointerType.Stylus / Eraser | skip (consume 0 → InkInputLayer 영역) |
                    // | PointerType.Mouse / Unknown / 등 | skip (defensive) |
                    //
                    // ## skip 동작
                    // skip 분기는 firstDown.consume() 미수행 + return@awaitEachGesture 로 구현.
                    // 부모 EditorCanvas 의 multi-touch only awaitEachGesture path + sibling
                    // InkInputLayer (Iteration 6 Stage 4 산출 + Iteration 7 Stage 3 영역의
                    // pointerInput 격상) 가 자연 dispatch 받는다.
                    //
                    // ## R2 정합 — sibling InkInputLayer 의 Stylus 흡수 path
                    // 본 Layer 가 Stylus 진입 시 skip 만 수행하므로 부모 EditorCanvas 의 verticalScroll
                    // 가 흡수할 가능성이 있으나, 본 회귀 회피의 마무리는 Stage 3 영역의 InkInputLayer
                    // pointerInput 격상 (Initial pass → unconditional Stylus consume) 에서 수행된다
                    // (Stage 2 영역에서는 skip path 만 보장).
                    // ============================================================================
                    if (firstDown.type != PointerType.Touch) {
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                TAG,
                                "skip — pointerType=${firstDown.type} " +
                                    "(consume 0 → InkInputLayer / 부모 path 위임)"
                            )
                        }
                        return@awaitEachGesture
                    }

                    // Touch tap detection — drag threshold (viewConfiguration.touchSlop) 단일
                    // 검증 (KISS — double-tap / long-press 등 추가 정밀도는 본 Stage 영역 외).
                    val initialPosition = firstDown.position
                    var hasMoved = false

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.first()

                        // drag 검증 — touchSlop 초과 movement 시 tap cancel (consume 0 → 부모
                        // verticalScroll 의 1-finger drag scroll 위임).
                        val deltaX = change.position.x - initialPosition.x
                        val deltaY = change.position.y - initialPosition.y
                        if (!hasMoved && (abs(deltaX) > touchSlop || abs(deltaY) > touchSlop)) {
                            hasMoved = true
                            if (BuildConfig.DEBUG) {
                                Log.d(
                                    TAG,
                                    "tap cancelled — drag detected (delta=($deltaX, $deltaY), " +
                                        "touchSlop=$touchSlop)"
                                )
                            }
                            return@awaitEachGesture
                        }

                        if (change.changedToUp()) {
                            // up — drag 미발생 시점에 tap dispatch (cursor placement).
                            if (!hasMoved) {
                                dispatchTapAtContentPixel(
                                    document = document,
                                    editorViewModel = editorViewModel,
                                    viewportManager = viewportManager,
                                    dpi = dpi,
                                    contentX = change.position.x,
                                    contentY = change.position.y,
                                    onTapDispatched = onTapDispatched
                                )
                                change.consume()
                            }
                            return@awaitEachGesture
                        }
                    }
                }
            }
    ) { _, constraints ->
        // 자체 자식 0 — placement 만 담당 (gesture 만 처리하는 invisible Layer).
        layout(constraints.maxWidth, constraints.maxHeight) { /* no children */ }
    }
}

/**
 * Touch tap 의 content pixel 좌표를 page-local EMU 로 변환하고
 * [EditorCommand.MoveCursor] dispatch + [onTapDispatched] callback 호출의 본문을 분리한다
 * (DOCUNOTE-158 Iteration 7 Stage 2 — KISS 정합, awaitEachGesture body 의 가독성 정합).
 *
 * 본 함수의 본문은 Iteration 5 Stage 3 산출 + Iteration 6 Stage 3 산출 (onTapDispatched callback)
 * 의 dispatch path 를 그대로 보존한다 — 본 Stage 2 영역의 변경은 detectTapGestures →
 * awaitEachGesture path 전환에 따른 본문 분리 작업뿐이며, dispatch 의미 / 순서 / [PageLocalHit]
 * null 분기 정합은 변경 0.
 *
 * @param document 현재 [Document] (target page resolution + content pixel → EMU 변환의 source).
 * @param editorViewModel [EditorViewModel] 인스턴스 — [EditorCommand.MoveCursor] dispatch 진입점.
 * @param viewportManager [ViewportManager] 인스턴스 (SSoT — content-pixel → page-local EMU 변환).
 * @param dpi content space pixel ↔ EMU 변환의 dpi.
 * @param contentX tap 의 content space x (px, unzoomed input space — R1 정합).
 * @param contentY tap 의 content space y (px, unzoomed input space — R1 정합).
 * @param onTapDispatched [EditorCommand.MoveCursor] dispatch 직후 호출되는 callback.
 */
private fun dispatchTapAtContentPixel(
    document: Document,
    editorViewModel: EditorViewModel,
    viewportManager: ViewportManager,
    dpi: Float,
    contentX: Float,
    contentY: Float,
    onTapDispatched: () -> Unit
) {
    // R1 정합 — pointer event 좌표 (contentX, contentY) 는 unzoomed content space pixel.
    //   Stage 1 의 graphicsLayer 가 안 Canvas 에만 적용되어 본 Layer 의 좌표는 zoom 합성 무관
    //   (Box / 안 Canvas 분리 정합).
    val hit: PageLocalHit? = viewportManager.contentPixelToPageLocalEMU(
        document = document,
        contentX = contentX,
        contentY = contentY,
        dpi = dpi
    )

    // UDQ_ITER5-13 = A 정합 — 빈 영역 tap (hit == null, cumulative content 영역 밖) 은 dispatch 0.
    //   사용자 입력 유실 회피 + LayoutEngine.hitTestText 의 default body null fallback (Stage 2 R1)
    //   까지의 중복 호출 회피.
    if (hit == null) {
        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "tap ignored: no PageLocalHit at content ($contentX, $contentY)"
            )
        }
        return
    }

    // EditorCommand.MoveCursor dispatch — EditorEngineImpl.resolveCursorAtPoint 가
    //   LayoutEngine.hitTestText 위임 + Cursor 3-tuple 산출 + 새 Document 반환 path 를 수행한다
    //   (CursorTarget.Coordinate sealed 자식 정합).
    editorViewModel.dispatch(
        EditorCommand.MoveCursor(
            target = CursorTarget.Coordinate(
                pageId = hit.pageId,
                pointPageLocal = hit.point
            )
        )
    )

    if (BuildConfig.DEBUG) {
        Log.d(
            TAG,
            "MoveCursor dispatched: PointerType=Touch, pageId=${hit.pageId.raw}, " +
                "pageLocalEMU=(${hit.point.x}, ${hit.point.y})"
        )
    }

    // DOCUNOTE-158 Iteration 6 Stage 3 — onTapDispatched callback 호출
    //   (D_ITER6-1 = A' + UDQ_ITER6-4 = A + UDQ_ITER6-6 = A).
    //   호출자 (EditorScreen) 의 closure 본문이 invisible BasicTextField 의
    //   imeFocusRequester.requestFocus() + keyboardController?.show() +
    //   imeTextFieldValue reset (TextFieldValue("")) 을 수행 — IME 활성화 +
    //   Stage 2 산출 ImeTextDiff suffix-stripping 의 다음 onValueChange 가
    //   oldText="" / newText="입력문자" 등으로 진입 → 정확한 diff 산출.
    //
    //   호출 위치 — dispatch 직후 (PageLocalHit non-null 분기 안). 빈 영역 tap
    //   (PageLocalHit null) 은 위 early return 으로 본 callback 호출 0
    //   (UDQ_ITER5-13 = A 정합).
    onTapDispatched()
}
