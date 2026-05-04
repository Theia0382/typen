package com.starpiece.docunote.presentation.compose.screens.layers

import android.util.Log
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.presentation.rendering.PageLocalHit
import com.starpiece.docunote.presentation.rendering.ViewportManager

private const val TAG = "TapToMoveCursorLayer"

/**
 * Tap → cursor placement Layer Composable (DOCUNOTE-158 Iteration 5 Stage 3 — D_ITER5-7 = A +
 * UDQ_ITER5-2 = A + UDQ_ITER5-13 = A + UDQ_ITER5-20 = A) +
 * Iteration 6 Stage 3 — onTapDispatched callback (D_ITER6-1 = A' + UDQ_ITER6-4 = A +
 * UDQ_ITER6-6 = A).
 *
 * # 책임 (Iteration 5 Stage 3 — tap → cursor placement chain)
 *
 * [com.starpiece.docunote.presentation.input.InputMode.TextInput] 활성 시
 * [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 Box 안 (Canvas 와
 * sibling, [CursorLayer] 와 sibling) 에 placement 되어 다음을 책임진다:
 *
 * 1. **1-finger tap 추적** ([detectTapGestures]) — 사용자 손가락 / stylus 의 단순 tap (down → up,
 *    drag 거리 < touch slop) 을 추적한다. drag / multi-touch 는 본 Layer 가 추적하지 않으므로
 *    부모 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 `awaitEachGesture`
 *    multi-touch only path (Iteration 4 Stage 1 산출) + [androidx.compose.foundation.verticalScroll]
 *    의 1-finger drag scroll 정합이 자연 보존된다.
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
 * # R1 정합 (1차 Planning §3.2.5) — pointerInput 좌표 unzoomed input space
 *
 * Stage 1 의 graphicsLayer 가 안 Canvas 에만 적용되어 본 Layer 는 zoom 합성 무관 unzoomed input
 * space 의 pointer event 좌표를 받는다 ([com.starpiece.docunote.presentation.compose.screens.EditorCanvas]
 * 의 Box / 안 Canvas 분리 정합). 향후 Iteration 6+ 에서 visual zoom 합성 영역 진화 시 좌표
 * 변환 path 는 [ViewportManager.contentPixelToPageLocalEMU] 단일 SSoT 위치에 inverse-transform
 * 합성 단계가 추가될 예정 (UDQ_ITER5-20 = A 정합 — 본 Layer 의 변경 0).
 *
 * # detectTapGestures 의 consume 정책
 *
 * `detectTapGestures` 는 Compose foundation 의 자동 consume 정책 — tap 검출 시 본 PointerEvent 를
 * consume 한다 (drag / scroll 분기 차단). 본 Layer 가 부모 EditorCanvas 의 verticalScroll +
 * `awaitEachGesture` multi-touch only path 와 동시 dispatch 되는 Z-order 시나리오에서:
 *
 * - **1-finger tap (정지 후 up)**: 본 Layer 가 detect → dispatch + consume (verticalScroll 영향 0,
 *   부모 awaitEachGesture 의 1-finger consume 0 path 무관).
 * - **1-finger drag (touch slop 초과)**: 본 Layer 가 detect 0 → 부모 verticalScroll 자연 위임
 *   (page scroll 활성 — Iteration 4 Stage 1 산출 정합).
 * - **2-finger pinch / pan**: 본 Layer 가 detect 0 → 부모 awaitEachGesture multi-touch path 자연
 *   흡수 (Iteration 4 Stage 1 산출 정합).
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
                detectTapGestures { offset ->
                    // R1 정합 — pointer event 좌표 (offset) 는 unzoomed content space pixel.
                    //   Stage 1 의 graphicsLayer 가 안 Canvas 에만 적용되어 본 Layer 의 좌표는
                    //   zoom 합성 무관 (Box / 안 Canvas 분리 정합).
                    val hit: PageLocalHit? = viewportManager.contentPixelToPageLocalEMU(
                        document = document,
                        contentX = offset.x,
                        contentY = offset.y,
                        dpi = dpi
                    )

                    // UDQ_ITER5-13 = A 정합 — 빈 영역 tap (hit == null, cumulative content 영역
                    //   밖) 은 dispatch 0. 사용자 입력 유실 회피 + LayoutEngine.hitTestText 의
                    //   default body null fallback (Stage 2 R1) 까지의 중복 호출 회피.
                    if (hit == null) {
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                TAG,
                                "tap ignored: no PageLocalHit at content (${offset.x}, ${offset.y})"
                            )
                        }
                        return@detectTapGestures
                    }

                    // EditorCommand.MoveCursor dispatch — EditorEngineImpl.resolveCursorAtPoint
                    //   가 LayoutEngine.hitTestText 위임 + Cursor 3-tuple 산출 + 새 Document
                    //   반환 path 를 수행한다 (CursorTarget.Coordinate sealed 자식 정합).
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
                            "MoveCursor dispatched: pageId=${hit.pageId.raw}, " +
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
            }
    ) { _, constraints ->
        // 자체 자식 0 — placement 만 담당 (gesture 만 처리하는 invisible Layer).
        layout(constraints.maxWidth, constraints.maxHeight) { /* no children */ }
    }
}
