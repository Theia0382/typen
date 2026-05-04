package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayer
import com.starpiece.docunote.presentation.compose.screens.layers.InkInputLayer
import com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer
import com.starpiece.docunote.presentation.compose.screens.layers.TapToMoveCursorLayer
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.ViewportManager

/**
 * Editor 의 Compose Canvas — [RenderingPipeline] 단일 entry 결선 + [ViewportManager] 가시
 * 영역 산출 + multi-touch only zoom/pan gesture 흡수 (1-finger 는 verticalScroll 위임) +
 * Box(viewport) / Canvas(content) 분리 + [InputMode] 별 Layer 분기 (DOCUNOTE-158 Iteration 4
 * Stage 2 — D_ITER4-3 = A + D_ITER4-5 = A + UDQ_ITER4-1 = A) + InkInputLayer 결선
 * (Stage 3 — UDQ_ITER4-2 = A + D_ITER4-4 = C + D_ITER4-6 = B) + TransformState graphicsLayer
 * 결선 (DOCUNOTE-158 Iteration 5 Stage 1 — D_ITER5-1 = A + UDQ_ITER5-1 = A).
 *
 * # 책임 (DOCUNOTE-158 Iteration 4 Stage 2 — D_ITER4-3 = A + D_ITER4-5 = A 갱신)
 *
 * Editor 화면의 메인 렌더링 영역으로서, 다음을 책임진다:
 *
 * 1. **Box (viewport) + 안 Canvas (content) 분리** — D_ITER3-1 = A 보존. 외곽 [Box] 는 viewport
 *    pixel size 의 SSoT (`.onSizeChanged` + `.verticalScroll` + `.pointerInput`). 안 [Canvas] 는
 *    content cumulative size 의 SSoT (`.fillMaxWidth()` + `.height(cumulativeContentHeightPx.toDp())`).
 *    R1 회귀 복구 — `Modifier.verticalScroll` 안 Compose Canvas Spacer height 0 collapse 차단.
 * 2. **가시 page 산출** ([ViewportManager.getPageViewports]) — UDQ-1 = B 결선. scroll state +
 *    [TransformState] + viewport pixel size 를 인자로 받아 가시 [PageViewport] list 를 산출
 *    하고 [RenderingPipeline.renderViewport] 에 위임한다. page-level culling 정밀도가 도입
 *    된다.
 * 3. **cumulative content height 산출** ([ViewportManager.computeCumulativeContentHeightPx]) —
 *    D_ITER3-2 = A + UDQ_ITER3-1 = A 보존. Document 의 모든 page height 를 누적하여 안 Canvas
 *    의 `.height(...)` 에 명시. 본 산출은 ViewportManager 의 단일 진입점 (DRY / SSoT 정합 — 동일
 *    누적이 `getPageViewports` 본문 안에서도 수행됨).
 * 4. **multi-touch only gesture 흡수** ([awaitEachGesture]) — **D_ITER4-1 = B 보존**.
 *    `detectTransformGestures` 가 모든 PointerInputChange 를 consume → `Modifier.verticalScroll`
 *    의 1-finger drag detection 차단되는 회귀 (Investigation §2.3 G-A) 를 해결. 본 path 는
 *    `awaitEachGesture` 안 `awaitPointerEvent(PointerEventPass.Main)` 으로 직접 추적 —
 *    1-finger 는 consume 0 (verticalScroll 자연 위임), 2-finger 진입 시점부터 pinch zoom +
 *    pan 흡수 (consume yes). 매 step 직후 [ViewportManager.constrainTransform] 로 invariant
 *    (V2-6 = A scale clamp / V2-7 = A pan boundary clamp) 를 보장한다. 본 gesture path 는
 *    [InputMode] 무관 — 모든 mode 에서 1-finger scroll / 2-finger transform 동작 (Stage 2 정합).
 * 5. **scroll state** ([rememberScrollState]) — UDQ_ITER2-2 = A 보존. scroll state 를
 *    EditorCanvas 내부에 보존한다 ([Modifier.verticalScroll] — Box modifier 안). 본 v0.x 에서
 *    scroll state 가 viewport content space top Y 의 SSoT 다.
 * 6. **InputMode 별 Layer 분기** ([InputMode]) — **D_ITER4-3 = A + D_ITER4-5 = A 신설** (Stage 2).
 *    Box 의 Canvas 자식 다음에 `when (inputMode)` 분기 path 를 노출한다. 각 mode 에 해당하는
 *    Layer Composable 의 instantiation 영역은 Stage 3 (HandwritingInput → InkInputLayer) /
 *    Iteration 6 (ShapeDrawing → ShapeLayer) 으로 위임된다 — 본 Stage 2 영역은 분기 placeholder
 *    + 후속 Stage / Iteration 안내 주석만 노출.
 * 7. **TransformState graphicsLayer 결선** ([Modifier.graphicsLayer]) —
 *    **D_ITER5-1 = A + UDQ_ITER5-1 = A 신설** (Iteration 5 Stage 1). 안 [Canvas] 의 modifier
 *    chain 에 [androidx.compose.ui.graphics.graphicsLayer] 를 추가하여 [TransformState.scale] /
 *    [TransformState.offsetX] / [TransformState.offsetY] 를 GPU layer 수준 visual transform 으로
 *    합성한다. [RenderingPipeline.renderViewport] 의 시그니처 변경 0 — Compose graphicsLayer 가
 *    transform 영역 전담 → renderViewport / renderPage 매체 무관 단일 진입점 정합 보존
 *    (PDF Export / Thumbnail 호환성 보존). graphicsLayer 위치 = 안 Canvas (UDQ_ITER5-1 = A)
 *    — Box (verticalScroll + pointerInput) 에는 미적용 (verticalScroll 가 unzoomed scroll path
 *    자연 위임 + pointerInput 좌표 unzoomed input space 보존, R1 정합). translationX/Y 부호 =
 *    `-offsetX / -offsetY` (R3 정합). transformOrigin 은 **Iteration 6 Stage 5 에서 동적 centroid**
 *    로 갱신되었다 (책임 8 참조).
 * 8. **TransformOrigin 동적 centroid 산출** —
 *    **D_ITER6-4 = A + UDQ_ITER6-9 = A 신설** (Iteration 6 Stage 5). 기존 (Iteration 5 Stage 1)
 *    의 `TransformOrigin(0f, 0f)` 좌상단 anchor 는 pinch zoom 시 centroid 무시 → 좌상단 기준
 *    zoom → page right 가 viewport right edge 로 이동하는 회귀 (F4 — page right 가 toolbar
 *    left edge 에 항상 붙음) 를 야기했다. 본 Stage 5 영역에서 [awaitEachGesture] body 안
 *    `pressedCount >= 2` 시점에 [calculateCentroid] 를 호출 → canvas size 기준 fraction (0~1)
 *    으로 변환 → `transformOriginFraction` state 에 보관 → 안 [Canvas] 의 [Modifier.graphicsLayer]
 *    의 [TransformOrigin] 인자에 동적 결선. UDQ_ITER6-9 = A 정합 — 산출 위치는 별도 helper
 *    함수 분리 0 (KISS / YAGNI) — `awaitEachGesture` body 안 직접 산출.
 * 9. **Canvas width 명시 — page width 정합** —
 *    **D_ITER6-4 = B 신설** (Iteration 6 Stage 5). 기존 (Iteration 5 Stage 6 Hotfix) 의
 *    `.fillMaxWidth()` 는 안 Canvas 가 viewport 영역 전체를 차지하게 하여 graphicsLayer scale
 *    시 canvas right edge 가 toolbar left edge 와 정합 → page right 가 항상 viewport right
 *    edge (≈ toolbar left) 에 붙는 회귀 (F4) 를 야기했다. 본 Stage 5 영역에서 [Document.pages]
 *    의 max page width (orientation 무시 — Iteration 5 산출 정합) 를 EMU → pixel 환산하여
 *    `cumulativeContentWidthPx` 산출 → 안 Canvas 의 modifier 를 `.width(cumulativeContentWidthPx.toDp())`
 *    로 변경 (cumulativeContentHeightPx 와 sibling 패턴, Stage 6 Hotfix 정합 보존). InkInputLayer
 *    / TapToMoveCursorLayer / CursorLayer / InkPreviewLayer 의 `layerHeightModifier` 도 동일
 *    `.width(cumulativeContentWidthPx.toDp()).height(cumulativeContentHeightPx.toDp())` 로 갱신
 *    되어 page 영역만 차지 — 사용자 시각 정합 (canvas right edge 가 page right edge 와 정합).
 *
 * # Iteration 1 단순 path → Iteration 2 결선 → Iteration 3 회복 → Iteration 4 gesture 정합 → Stage 2 InputMode 분기 → Iteration 5 graphicsLayer
 *
 * Iteration 1 의 단순 path (`document.pages.map { PageViewport(it, null, 0f) }`) 는 Iteration
 * 2 Stage 2 에서 [ViewportManager.getPageViewports] 호출로 격상되었다 (page-level culling +
 * page-local clip). Iteration 3 Stage 1 에서 R1 (Canvas Spacer height 0 collapse) + R2
 * (multi-page vertical advance translate 부재) 회귀가 복구되었다. Iteration 4 Stage 1 에서
 * G-A 회귀 (`detectTransformGestures` 가 1-finger drag 을 consume 하여 `Modifier.verticalScroll`
 * 의 페이지 스크롤이 차단됨) 가 복구되었다 — `awaitEachGesture` 안 multi-touch only path.
 * Iteration 4 Stage 2 에서 [InputMode] 별 Layer Composable 분기 path 가 노출되었다 —
 * D_ITER4-3 = A 결선 + D_ITER4-5 = A 시그니처 격상 (inputMode + handwritingViewModel).
 * Iteration 5 Stage 1 에서 안 Canvas 에 [Modifier.graphicsLayer] 가 결선되어 [TransformState]
 * 의 zoom + pan 이 visual rendering path 에 GPU layer 수준 합성되었다 — D_ITER5-1 = A +
 * UDQ_ITER5-1 = A. 회귀 G (TransformState 의 visual rendering 미반영) 가 복구되었다.
 *
 * v1 호환의 [ViewportManager.getVisibleParagraphs] 는 sibling 으로 보존된다 (V2-4 = A —
 * 폐기 0). 두 path 는 책임 분리 (Page 단위 vs Paragraph 단위) 로 공존한다.
 *
 * # DPI 정합 (UDQ-3 = B 보존 + UDQ_ITER3-1 = A — ViewportManager dpi 정합)
 *
 * [RenderMediaContext.dpi] 는 [LocalDensity.current] 의 `density * 160f` 로 산출한다 — Compose
 * 의 dp ↔ px 변환 단위와 정합. Iteration 3 Stage 1 (UDQ_ITER3-1 = A) 에서
 * [ViewportManager.computeCumulativeContentHeightPx] 호출 시 동일 dpi 를 명시 전달 —
 * RenderMediaContext.dpi 와 cumulative height 산출의 dpi SSoT 가 단일화된다.
 *
 * # zoom/pan 정책 (V2-5 = A 초기 IDENTITY + V2-6 = A scale 0.25~4.0 + V2-7 = A pan boundary)
 *
 * [TransformState] 의 초기값은 [TransformState.IDENTITY] (V2-5 = A) 로, 사용자가 명시적으로
 * pinch / drag 하지 않는 한 zoom = 1.0 / offset = 0 의 default 가 유지된다. scale 의
 * invariant ([TransformState.MIN_SCALE] = 0.25 ~ [TransformState.MAX_SCALE] = 4.0, V2-6 = A)
 * 는 [TransformState.init] 가 강제하며, [ViewportManager.constrainTransform] 는 추가
 * 안전망 역할 + pan boundary clamp (V2-7 = A) 를 책임진다.
 *
 * # Modifier 체인 순서 (D_ITER3-1 = A 보존 + D_ITER4-1 = B 본문 갱신)
 *
 * Box 의 modifier 체인 순서는 다음과 같다:
 * 1. `modifier` (호출자가 주입한 외부 modifier — fillMaxHeight / weight 등 layout 결정)
 * 2. `.onSizeChanged { viewportSize = it }` — viewport pixel size SSoT (외곽 size 측정 우선)
 * 3. `.pointerInput(Unit) { awaitEachGesture { ... } }` — **D_ITER4-1 = B** multi-touch only
 *    pinch/pan 흡수. 1-finger 는 consume 0 (verticalScroll 위임). `PointerEventPass.Main` 사용
 *    (Initial 차단 회피 — verticalScroll 의 nested scroll 정합 보장).
 * 4. `.verticalScroll(scrollState)` — Box 의 자식 (Canvas) content 가 viewport 보다 큰 경우
 *    scroll 활성. onSizeChanged / pointerInput 보다 뒤에 위치 (Compose modifier 처리 순서 정합 —
 *    viewport size 측정 + gesture 흡수 후 scroll 처리).
 *
 * # 1-finger / 2-finger 분기 (D_ITER4-1 = B Acceptance Criteria)
 *
 * | AC | gesture | 처리 |
 * |:--:|---------|------|
 * | AC1 | 1-finger 수직 drag | consume 0 → verticalScroll 자연 위임 (페이지 스크롤) |
 * | AC2 | 2-finger pinch in/out | zoom 변동 ([TransformState.scale]) + consume yes |
 * | AC3 | 2-finger drag | pan 변동 ([TransformState.offsetX] / [TransformState.offsetY]) + consume yes |
 * | AC4 | 1-finger tap (down + up) | consume 0 (Layer pointer event 자연 dispatch) |
 * | AC5 | scroll 도중 2-finger 진입 | 즉시 transform 흡수로 전환 (pressedCount ≥ 2 분기) |
 *
 * # InputMode 별 Layer 분기 (D_ITER4-3 = A + D_ITER4-5 = A + D_ITER5-7 = A — Iteration 5 Stage 3)
 *
 * Box 의 Canvas 자식 다음에 `when (inputMode)` 분기를 둔다 (Z-order — Canvas 위에 overlay):
 *
 * | InputMode | 본문 | 영역 |
 * |-----------|------|------|
 * | [InputMode.TextInput] | [TapToMoveCursorLayer] (tap → MoveCursor dispatch) + [CursorLayer] (caret 표시) | **Iteration 5 Stage 3 — D_ITER5-7 = A + UDQ_ITER5-2 = A + UDQ_ITER5-3 = A** |
 * | [InputMode.HandwritingInput] | [InkInputLayer] (pointer event → AddOverlay dispatch) + [InkPreviewLayer] (liveStrokePoints → drawLine 시각화) | **Iteration 4 Stage 3 + Iteration 5 Stage 5 (D_ITER5-3 = A + UDQ_ITER5-6 = A)** |
 * | [InputMode.ShapeDrawing] | placeholder (ShapeLayer 결선) | Iteration 6 영역 |
 *
 * # Iteration 5 Stage 3 — TextInput branch 본문 결선 (D_ITER5-7 = A)
 *
 * 본 Stage 3 영역에서 TextInput branch 의 placeholder (Iteration 4 Stage 2 산출) 가 실 본문으로
 * 결선되었다. 두 sibling Layer 가 cooperate 한다:
 *
 * - **TapToMoveCursorLayer** (UDQ_ITER5-2 = A 신규 작성, UnifiedGestureLayer v1 의존 회피):
 *   1-finger tap → [com.starpiece.docunote.presentation.rendering.ViewportManager.contentPixelToPageLocalEMU]
 *   호출 → [com.starpiece.docunote.domain.editor.EditorCommand.MoveCursor] dispatch.
 *   UDQ_ITER5-13 = A 정합 — 빈 영역 (cumulative content 영역 밖) tap 은 dispatch 0.
 * - **CursorLayer** (UDQ_ITER5-3 = A rewrite, placeholder 21 줄 → 실 cursor 표시 본문):
 *   [com.starpiece.docunote.application.viewmodel.EditorViewModel.cursor] StateFlow → [LayoutEngine.resolveCaretPosition]
 *   호출 → page-local EMU rect → content space pixel 변환 (pageTopContentPx 누적, R6 정합) →
 *   blinking caret 표시 (rememberInfiniteTransition + animateFloat alpha, KISS 정합).
 *
 * 두 Layer 모두 EditorCanvas 의 Box 안 (Canvas 와 sibling) 으로 placement 되어 layout-local =
 * content space 정합 (R1 정합 — Stage 1 의 graphicsLayer 가 안 Canvas 에만 적용되어 본 두 Layer
 * 의 좌표는 unzoomed input space 보존).
 *
 * # Stage 2 영역 — handwritingViewModel 시그니처 격상 (UDQ_ITER4-1 = A — 직접 3 인자 / R1 정합)
 *
 * Stage 2 는 [handwritingViewModel] 인자만 시그니처에 노출 (R1 — Stage 2 영역에서는
 * instantiation 본문 작성 금지). nullable + default null 로 Stage 3 가 DI 등록 + 실 instance 주입
 * 전까지 호출자 ([com.starpiece.docunote.presentation.compose.editor.EditorScreen]) 가 명시
 * 인자 전달 없이 Stage 2 빌드를 통과 가능하게 한다. Stage 3 에서:
 *
 * 1. `ViewModelModule.kt` 에 `viewModel { (editorViewModel: EditorViewModel) ->
 *    HandwritingViewModel(editorViewModel) }` 등록 (Planning §3.4.2.2)
 * 2. EditorScreen 안 `koinViewModel<HandwritingViewModel>(parameters = { parametersOf(editorViewModel) })`
 *    호출 + EditorCanvas(handwritingViewModel = ...) 인자 전달 (Planning §3.4.2.3)
 * 3. `HandwritingInput` branch 안 InkInputLayer Composable 본문 추가 (Planning §3.4.2.1)
 *
 * editorViewModel 은 Stage 3 영역에서 InkInputLayer 의 cursor StateFlow 구독 + AddOverlay
 * dispatch 결선 시 별도 인자로 격상 예정 (Planning §3.3.2 — 최종 직접 3 인자 정합).
 *
 * # 도메인 명명 — `EditorCanvas`
 *
 * 약식 식별자 (`EC`, `Canvas`) 사용 금지. Renderer spec v0.3 의 도메인 명명 강제.
 *
 * @param document 렌더링 대상 [Document] (EditorViewModel.document StateFlow 로부터 collect 된 값).
 * @param inputMode 현재 [InputMode] (EditorScreen 의 hoist state — Stage 1 산출 보존).
 *   본 Stage 2 영역에서 `when (inputMode)` 분기 path 를 노출하나 각 branch 의 Layer Composable
 *   본문은 Stage 3 (HandwritingInput) / Iteration 6 (ShapeDrawing) 영역으로 위임된다.
 * @param renderingPipeline 매체 무관 단일 진입점 ([com.starpiece.docunote.di.EditorDependencies]
 *   가 캡슐화한 [RenderingPipeline] 인스턴스).
 * @param viewportManager 가시 영역 산출 + transform clamp + cumulative content height 산출 책임
 *   ([com.starpiece.docunote.di.EditorDependencies.viewportManager]). stateless overload
 *   ([ViewportManager.getPageViewports] / [ViewportManager.constrainTransform] /
 *   [ViewportManager.computeCumulativeContentHeightPx] / [ViewportManager.contentPixelToPageLocalEMU])
 *   를 사용하여 Compose unidirectional data flow 와 정합한다.
 * @param layoutEngine [LayoutEngine] 인스턴스 ([com.starpiece.docunote.di.EditorDependencies.layoutEngine]).
 *   Iteration 5 Stage 3 영역에서 TextInput branch 의 [CursorLayer] 가 [LayoutEngine.resolveCaretPosition]
 *   호출에 사용. nullable + default null — Preview / 테스트 호출자가 인자 생략 시 TextInput branch
 *   의 [CursorLayer] 진입을 자연 차단 (defensive guard).
 * @param handwritingViewModel 손글씨 입력 + live preview SSoT (Stage 3 영역 본문 활용 —
 *   InkInputLayer.startLiveStroke / continueLiveStroke / endLiveStroke). Stage 3 정합 —
 *   EditorScreen 호출 site 가 koinViewModel 으로 주입한 인스턴스를 명시 전달. nullable +
 *   default null 보존 — 호출자 (e.g., Preview / 테스트) 가 인자 생략 시 HandwritingInput
 *   branch 의 InkInputLayer 진입을 자연 차단 (defensive guard).
 * @param cursor 현재 [com.starpiece.docunote.domain.editor.Cursor] (Stage 3 영역 본문 활용 —
 *   InkInputLayer 의 endLiveStroke targetPageId 결정 source, D_ITER4-6 = B 정합). nullable +
 *   default null — handwritingViewModel 와 동일 정책.
 * @param editorViewModel [com.starpiece.docunote.application.viewmodel.EditorViewModel] 인스턴스
 *   (Stage 3 영역 본문 활용 — InkInputLayer 의 시그니처 인자, 본 Stage 3 영역에서 직접 dispatch
 *   호출 0). Stage 4+ 의 cursor StateFlow 직접 구독 / 추가 dispatch 진입점 자리. nullable +
 *   default null — handwritingViewModel 와 동일 정책.
 * @param onTapDispatched [TapToMoveCursorLayer] 의 onTapDispatched callback cascading 인자
 *   (Iteration 6 Stage 3 — D_ITER6-1 = A' + UDQ_ITER6-4 = A + UDQ_ITER6-6 = A 정합).
 *   호출자 (EditorScreen) 가 closure 본문 안에서 invisible BasicTextField 의 imeFocusRequester
 *   requestFocus + LocalSoftwareKeyboardController.show + imeTextFieldValue reset
 *   (TextFieldValue("")) 을 수행한다. default `{}` — 호출자가 인자 생략 시 IME 활성화 0
 *   (defensive guard). EditorCanvas 는 본 callback 을 [TapToMoveCursorLayer.onTapDispatched]
 *   인자로 그대로 cascading.
 * @param fingerAsPenEnabled DrawTab Section 0 Switch 의 toggle state (DOCUNOTE-158 Iteration
 *   6 Stage 4 — D_ITER6-3 = A + D_ITER6-8 = A + UDQ_ITER6-7 = A 정합). 본 EditorCanvas 는
 *   본 인자를 [InkInputLayer.fingerAsPenEnabled] 로 cascading. default `false` — 호출자
 *   (Preview / 테스트) 가 인자 생략 시 Touch 입력은 본 Layer 에서 skip (TapToMoveCursorLayer
 *   위임). [com.starpiece.docunote.presentation.compose.editor.EditorScreen] 의
 *   rememberSaveable state 가 SSoT.
 * @param modifier Compose [Modifier] (호출자가 [androidx.compose.foundation.layout.RowScope.weight]
 *   / [androidx.compose.foundation.layout.fillMaxHeight] 등으로 layout 결정).
 *
 * @see RenderingPipeline.renderViewport
 * @see ViewportManager.getPageViewports
 * @see ViewportManager.computeCumulativeContentHeightPx
 * @see ViewportManager.constrainTransform
 * @see PageViewport
 * @see TransformState
 * @see InputMode
 * @see HandwritingViewModel
 * @see InkInputLayer
 * @see InkPreviewLayer
 */
@Composable
fun EditorCanvas(
    document: Document,
    inputMode: InputMode,
    renderingPipeline: RenderingPipeline,
    viewportManager: ViewportManager,
    handwritingViewModel: HandwritingViewModel? = null,
    cursor: Cursor? = null,
    editorViewModel: EditorViewModel? = null,
    layoutEngine: LayoutEngine? = null,
    onTapDispatched: () -> Unit = {},
    fingerAsPenEnabled: Boolean = false,
    modifier: Modifier = Modifier
) {
    // DPI SSoT — Editor 매체는 Compose LocalDensity 기반 (UDQ-3 = B + UDQ_ITER3-1 = A 정합).
    //   ViewportManager.computeCumulativeContentHeightPx 호출 시 동일 dpi 명시 전달 — dpi SSoT 단일화.
    val density = LocalDensity.current
    val dpi = remember(density) { density.density * 160f }
    val mediaContext = remember(dpi) {
        RenderMediaContext(
            target = RenderTarget.Screen,
            dpi = dpi
        )
    }

    // scroll state — EditorCanvas 내부 SSoT (UDQ_ITER2-2 = A).
    //   본 scroll state 의 value (`scrollState.value`) 가 viewport 의 content space top Y 다.
    val scrollState = rememberScrollState()

    // TransformState — zoom/pan 흡수 SSoT (UDQ_ITER2-1 = A + V2-5 = A IDENTITY 초기).
    //   detectTransformGestures 의 매 step 직후 viewportManager.constrainTransform 로
    //   invariant (V2-6 = A scale clamp / V2-7 = A pan boundary clamp) 보장.
    var transformState by remember { mutableStateOf(TransformState.IDENTITY) }

    // viewport pixel size — onSizeChanged 로 갱신 (Compose layout 결정 후, Box 의 외곽 size).
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    // cumulative content height — D_ITER3-2 = A + UDQ_ITER3-1 = A.
    //   Document 의 모든 page height 를 누적하여 안 Canvas 의 .height(...) 에 명시.
    //   ViewportManager.getPageViewports 본문 안 동일 누적과 SSoT 정합 (DRY).
    val cumulativeContentHeightPx = remember(document, dpi) {
        viewportManager.computeCumulativeContentHeightPx(document, dpi)
    }

    // DOCUNOTE-158 Iteration 6 Stage 5 — cumulativeContentWidthPx 산출 (D_ITER6-4 = B).
    //   Document 의 max page width (px, dpi 기준) 를 산출하여 안 Canvas 의 .width(...) 에
    //   명시. 기존 (Iteration 5 Stage 6 Hotfix) 의 `.fillMaxWidth()` 가 toolbar 영역까지
    //   포함된 viewport 너비 전체를 차지 → graphicsLayer scale 시 canvas right edge 가
    //   toolbar left edge 에 정합되어 page right 가 항상 toolbar 에 붙는 F4 회귀를 야기
    //   했다. 본 산출은 page width 정합 — canvas right edge = page right edge.
    //
    //   # 산출 정책 (KISS / SSoT — ViewportManager 의 computeCumulativeContentHeightPx 와 sibling)
    //
    //   `document.pages.maxOfOrNull { ... }` 으로 모든 페이지 중 max width 의 EMU 를 [Long]
    //   으로 추출 → [Int] saturation (A4 7,560,000 EMU / A5 5,328,000 EMU 등 모두 안전 범위) →
    //   [CoordinateSystem.emuToPixel] 로 px 환산. 빈 [Document.pages] 케이스는 0f.
    //
    //   # orientation 무시 정책 (Iteration 5 산출 정합)
    //
    //   ViewportManager 의 `getPageViewports` / `computeCumulativeContentHeightPx` /
    //   `contentPixelToPageLocalEMU` 는 모두 [com.starpiece.docunote.domain.document.model.PageSettings.orientation]
    //   을 적용하지 않고 `pageSize.widthEmu` / `pageSize.heightEmu` 직접 사용 (Portrait 가정).
    //   본 Stage 5 의 cumulativeContentWidthPx 도 동일 정책 — 후속 Stage 가 ViewportManager
    //   에 orientation-aware helper 를 도입하면 본 산출도 동일 helper 위임 예정.
    //
    //   # PageSettings 정확한 도메인 명명 (Stage 5 R1 정합)
    //
    //   `pageSize.widthEmu` (소문자 m) — `widthEMU` (대문자 EMU) 가 아님. 본 v0.x Domain
    //   Model spec v0.2 §3.10 정합. EMU 약식 식별자는 [CoordinateSystem.EMU_PER_INCH] 등
    //   const 명명에서만 사용된다.
    val cumulativeContentWidthPx = remember(document, dpi) {
        document.pages.maxOfOrNull { page ->
            val widthEmuLong = page.pageSettings.pageSize.widthEmu
            val widthEmuInt = widthEmuLong.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            CoordinateSystem.emuToPixel(widthEmuInt, dpi)
        } ?: 0f
    }

    // DOCUNOTE-158 Iteration 6 Stage 5 — transformOriginFraction state (D_ITER6-4 = A +
    //   UDQ_ITER6-9 = A). pinch zoom 시 [calculateCentroid] 결과를 canvas size 기준 fraction
    //   (0~1) 으로 변환하여 보관 → 안 Canvas 의 [Modifier.graphicsLayer] 의 [TransformOrigin]
    //   인자에 동적 결선. 초기값 (0f, 0f) — Iteration 5 Stage 1 의 좌상단 default 보존
    //   (사용자가 pinch 진입 전에는 좌상단 origin 그대로).
    //
    //   # UDQ_ITER6-9 = A — awaitEachGesture body 안 직접 산출 (helper 함수 분리 0)
    //
    //   centroid 산출은 단순 division (`centroid.x / canvasWidthPx`) → SRP 정합 위해
    //   별도 helper 함수 분리 시 YAGNI 비대 (산출은 inline 1 줄). awaitEachGesture body 안
    //   `pressedCount >= 2` 분기에서 직접 산출 + state 갱신.
    var transformOriginFraction by remember { mutableStateOf(Offset(0f, 0f)) }

    // 가시 [PageViewport] list — viewportManager 결선 (UDQ-1 = B).
    //   document / scrollState.value / transformState / viewportSize 변경 시 재산출.
    val viewportPages = remember(document, scrollState.value, transformState, viewportSize) {
        viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = scrollState.value.toFloat(),
            transformState = transformState,
            viewportSize = viewportSize
        )
    }

    // D_ITER3-1 = A — Box (viewport) + 안 Canvas (content) 분리.
    //   Box 는 viewport pixel size 의 SSoT (.onSizeChanged + .verticalScroll + .pointerInput).
    //   안 Canvas 는 content cumulative size 의 SSoT (.fillMaxWidth + .height(cumulativeContentHeightPx.toDp())).
    //   R1 회귀 복구 — Compose Canvas Spacer height 0 collapse 차단.
    Box(
        modifier = modifier
            .onSizeChanged { newSize ->
                viewportSize = newSize
            }
            .pointerInput(Unit) {
                // D_ITER4-1 = B — multi-touch only pinch/pan (1-finger 는 consume 0 →
                //   verticalScroll 자연 위임). detectTransformGestures 는 모든 PointerInputChange
                //   를 consume 하여 verticalScroll 의 1-finger drag detection 을 차단하므로
                //   (Investigation §2.3 G-A) awaitEachGesture 직접 추적.
                //   PointerEventPass.Main 명시 — Initial 차단 시 verticalScroll 의 nested
                //   scroll 정합이 깨지므로 Main 만 사용 (Planning §3.2.5 R1).
                awaitEachGesture {
                    // 1) 첫 down — consume 0 (verticalScroll / 자식 Layer 자연 dispatch).
                    awaitFirstDown(requireUnconsumed = false)

                    // 2) 후속 event 추적 — pressedCount ≥ 2 진입 시점부터 transform 흡수.
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount == 0) break

                        if (pressedCount >= 2) {
                            // multi-touch — pinch zoom + pan 흡수 (consume yes).
                            //   calculateZoom / calculatePan / calculateCentroid 는 Compose
                            //   foundation 의 gesture util (Iteration 3 까지 사용 detectTransformGestures
                            //   가 내부적으로 호출하던 helper).
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = true)

                            // DOCUNOTE-158 Iteration 6 Stage 5 — TransformOrigin 동적 centroid
                            //   갱신 (D_ITER6-4 = A + UDQ_ITER6-9 = A 정합 — awaitEachGesture
                            //   body 안 직접 산출). canvas size 기준 fraction (0~1) 으로 변환
                            //   하여 transformOriginFraction state 갱신 → 안 Canvas 의
                            //   graphicsLayer 의 transformOrigin 에 동적 결선.
                            //
                            //   # 갱신 시점 — pressedCount >= 2 + centroid valid 시
                            //
                            //   Compose 의 [calculateCentroid] 는 모든 pointer 가 손가락 떨어진
                            //   상태일 때 [Offset.Unspecified] 를 반환할 수 있음 → unspecified
                            //   guard. cumulativeContentWidthPx / cumulativeContentHeightPx 는
                            //   document.pages 가 빈 케이스에 0f 이므로 division-by-zero 방지
                            //   guard 도 함께 적용.
                            //
                            //   # 매 frame 갱신 정책 (R2 KISS — Planning §3.4 정합)
                            //
                            //   pinch 진행 중 centroid 변동 가능 (사용자가 두 손가락을 미세 이동)
                            //   → 매 frame 갱신으로 자연스러운 anchor 추적. zoom step 단위 갱신
                            //   대비 더 단순.
                            if (centroid != Offset.Unspecified &&
                                cumulativeContentWidthPx > 0f &&
                                cumulativeContentHeightPx > 0f) {
                                transformOriginFraction = Offset(
                                    x = (centroid.x / cumulativeContentWidthPx)
                                        .coerceIn(0f, 1f),
                                    y = (centroid.y / cumulativeContentHeightPx)
                                        .coerceIn(0f, 1f)
                                )
                            }

                            if (zoomChange != 1f || panChange != Offset.Zero) {
                                val zoomed = transformState.zoom(
                                    factor = zoomChange,
                                    pivotX = centroid.x,
                                    pivotY = centroid.y
                                )
                                val panned = zoomed.pan(
                                    deltaX = panChange.x,
                                    deltaY = panChange.y
                                )
                                transformState = viewportManager.constrainTransform(
                                    document = document,
                                    transformState = panned,
                                    viewportSize = viewportSize
                                )
                                event.changes.forEach { it.consume() }
                            }
                        }
                        // pressedCount == 1 — consume 0, verticalScroll 자연 위임 (AC1 / AC4).
                    }
                }
            }
            .verticalScroll(scrollState)
    ) {
        // DOCUNOTE-158 Iteration 5 Stage 1 — TransformState graphicsLayer 결선 (D_ITER5-1=A +
        //   UDQ_ITER5-1=A — 안 Canvas 적용). [TransformState.scale] / [TransformState.offsetX] /
        //   [TransformState.offsetY] 가 [Modifier.graphicsLayer] 의 scaleX / scaleY / translationX /
        //   translationY 인자로 결선되어 visual rendering 영역에서 zoom/pan 이 GPU layer 수준
        //   합성된다. RenderingPipeline 시그니처 변경 0 (D_ITER5-1=A 정합 — Compose graphicsLayer
        //   가 transform 흡수 → renderViewport / renderPage 매체 무관 단일 진입점 보존,
        //   PDF Export / Thumbnail 호환성 보존).
        //
        //   - graphicsLayer 위치 = 안 Canvas (UDQ_ITER5-1=A) — Box (verticalScroll + pointerInput)
        //     에는 미적용. verticalScroll 가 unzoomed scroll path 자연 위임 + pointerInput 좌표가
        //     unzoomed input space 보존 (R1 정합). InkInputLayer / TapToMoveCursorLayer 의
        //     contentPixelToPageLocalEMU 가 unzoomed 좌표 그대로 호출 가능.
        //
        //   - translationX/Y 부호 = `-offsetX / -offsetY` (R3 정합 — Planning §3.2.3).
        //     [TransformState.pan] 이 사용자 손가락 이동 방향과 동일한 offset 누적 (drag right →
        //     offsetX++) → graphicsLayer 의 translation 은 반대 방향으로 적용해야 사용자 손가락
        //     따라 content 가 이동.
        //
        // # DOCUNOTE-158 Iteration 6 Stage 5 — TransformOrigin 동적 centroid + Canvas width 명시
        //   (D_ITER6-4 = A + B + UDQ_ITER6-9 = A 정합)
        //
        //   - **transformOrigin = TransformOrigin(transformOriginFraction.x, .y)** —
        //     동적 (Stage 5 갱신). 기존 (Iteration 5 Stage 1) 의 `(0f, 0f)` 좌상단 anchor 는
        //     pinch zoom 시 centroid 무시 → 좌상단 기준 zoom → page right 가 viewport right
        //     edge 로 이동하는 회귀 (F4) 를 야기했다. 본 Stage 5 영역에서 awaitEachGesture body
        //     안 pressedCount >= 2 시점에 산출된 transformOriginFraction state 가 매 frame
        //     graphicsLayer 의 transformOrigin 에 결선되어 사용자가 두 손가락 사이로 zoom
        //     하는 자연스러운 anchor 정합을 보장한다.
        //
        //   - **Canvas .width(cumulativeContentWidthPx.toDp())** — page width 정합 (Stage 5
        //     갱신). 기존 (Iteration 5 Stage 6 Hotfix) 의 `.fillMaxWidth()` 는 안 Canvas 가
        //     viewport 영역 전체 (toolbar 영역 포함) 를 차지 → graphicsLayer scale 시 canvas
        //     right edge 가 toolbar left edge 와 정합 → page right 가 항상 toolbar 에 붙는
        //     F4 회귀를 야기했다. 본 Stage 5 영역에서 cumulativeContentWidthPx (document.pages
        //     의 max page width — px) 를 산출하여 안 Canvas 의 width 에 명시 — canvas right
        //     edge = page right edge 정합 보장.
        Canvas(
            modifier = Modifier
                .width(with(density) { cumulativeContentWidthPx.toDp() })
                .height(with(density) { cumulativeContentHeightPx.toDp() })
                .graphicsLayer(
                    scaleX = transformState.scale,
                    scaleY = transformState.scale,
                    translationX = -transformState.offsetX,
                    translationY = -transformState.offsetY,
                    transformOrigin = TransformOrigin(
                        pivotFractionX = transformOriginFraction.x,
                        pivotFractionY = transformOriginFraction.y
                    )
                )
        ) {
            drawIntoCanvas { canvas ->
                renderingPipeline.renderViewport(
                    canvas = canvas.nativeCanvas,
                    document = document,
                    viewportPages = viewportPages,
                    mediaContext = mediaContext
                )
            }
        }

        // ============================================================================
        // DOCUNOTE-158 Iteration 6 Stage 4 — InkInputLayer always-on mount (D_ITER6-3 = A +
        //   D_ITER6-8 = A + UDQ_ITER6-7 = A + UDQ_ITER6-8 = A 정합).
        //
        // ## 위치 변경
        // 기존 (Iteration 4 Stage 3 ~ Iteration 5 Stage 5) — `when (inputMode)` 분기 안
        // `is InputMode.HandwritingInput` branch 에서 InputMode-기반 진입 분기.
        // 신규 (Iteration 6 Stage 4) — Box sibling 으로 always-on mount + 본 Layer 의
        // awaitEachGesture body 안 [PointerType] + [fingerAsPenEnabled] 결합 routing.
        //
        // ## Product Semantics (Reworked Investigation 정합)
        // | 입력 | InputMode | fingerAsPenEnabled | 처리 |
        // |------|:---------:|:------------------:|------|
        // | Stylus / Eraser | 무관 | 무관 | InkInputLayer 항상 처리 |
        // | Touch + Switch ON | 무관 | true | InkInputLayer 처리 (Finger as Pen) |
        // | Touch + Switch OFF + TextInput | TextInput | false | InkInputLayer skip → TapToMoveCursorLayer |
        //
        // ## defensive guard 정합
        // 기존 InputMode.HandwritingInput branch 의 `if (handwritingViewModel != null && cursor
        // != null && editorViewModel != null)` defensive guard 는 본 always-on mount 영역에서도
        // 동일 적용. Preview / 테스트 호출자가 default null 인자로 호출하는 경우 InkInputLayer
        // 진입 0 (자연 차단) — Stage 1/2/3 + Iteration 1~5 산출 보존 정합.
        //
        // ## InkPreviewLayer 위치 보존 (UDQ_ITER6-8 = A 영역 외)
        // [com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer] 는 본
        // Stage 4 영역의 명시 이동 대상이 아님 — 기존 `is InputMode.HandwritingInput` branch
        // 안 위치 보존 (Iteration 5 산출 보존 정합). HandwritingInput 모드 외에서의 stylus
        // stroke 시각 preview 는 v0.x 의 known limitation (Verification cycle 영역).
        // ============================================================================
        if (handwritingViewModel != null && cursor != null && editorViewModel != null) {
            // DOCUNOTE-158 Iteration 5 Stage 6 Hotfix — Layer height 정합 정합 보존
            //   (verticalScroll Infinity 회피).
            //
            // DOCUNOTE-158 Iteration 6 Stage 5 — Layer width 명시 (D_ITER6-4 = B 정합).
            //   기존 `.fillMaxWidth()` 는 viewport 너비 (toolbar 영역 포함) 차지 → page
            //   영역 외에서 pointer event 를 받아 InkInputLayer / TapToMoveCursorLayer
            //   의 hit-test 가 cumulative content 영역 밖 좌표를 받게 됨. 본 Stage 5
            //   영역에서 `.width(cumulativeContentWidthPx.toDp())` 로 변경 — page 영역만
            //   차지하여 canvas modifier 와 동일 정합 (안 Canvas 의 width 와 동일).
            val layerHeightModifier = Modifier
                .width(with(density) { cumulativeContentWidthPx.toDp() })
                .height(with(density) { cumulativeContentHeightPx.toDp() })

            InkInputLayer(
                document = document,
                cursor = cursor,
                handwritingViewModel = handwritingViewModel,
                editorViewModel = editorViewModel,
                viewportManager = viewportManager,
                dpi = dpi,
                fingerAsPenEnabled = fingerAsPenEnabled,
                modifier = layerHeightModifier
            )
        }

        // D_ITER4-3 = A + D_ITER4-5 = A — InputMode 별 Layer Composable 분기 (Stage 2 신설).
        //   Box 의 Canvas 자식 다음에 위치 — Z-order 상 Canvas 위에 overlay 된다.
        //   각 branch 의 Layer Composable 본문은 Stage 3 (HandwritingInput → InkInputLayer) /
        //   Iteration 6 (ShapeDrawing → ShapeLayer) 영역으로 위임 — 본 Stage 2 영역은 분기
        //   placeholder + 후속 Stage / Iteration 안내 주석만 노출. handwritingViewModel 의
        //   instantiation 본문 작성은 R1 정합 — Stage 3 영역 (DI 등록 + koinViewModel 주입 후 진입).
        //
        // # DOCUNOTE-158 Iteration 6 Stage 4 — InkInputLayer 폐기 (always-on 으로 이동, UDQ_ITER6-8 = A)
        //   `is InputMode.HandwritingInput` branch 안 InkInputLayer 호출은 본 Stage 4 영역에서
        //   `when` 분기 외부 always-on sibling 위치로 이동되었다. branch 안에는 InkPreviewLayer
        //   만 보존 (Iteration 5 산출 보존 정합).
        when (inputMode) {
            is InputMode.TextInput -> {
                // DOCUNOTE-158 Iteration 5 Stage 3 — tap → cursor placement chain 본문 결선
                //   (D_ITER5-7 = A + UDQ_ITER5-2 = A + UDQ_ITER5-3 = A + UDQ_ITER5-13 = A +
                //   UDQ_ITER5-20 = A). Iteration 4 Stage 2 의 placeholder 가 본 Stage 3 영역에서
                //   실 본문으로 결선되었다.
                //
                //   defensive guard — editorViewModel / cursor / layoutEngine 모두 non-null 인
                //   경우에만 진입 (EditorScreen 외 호출자 — Preview / 테스트 — 가 default null
                //   인자로 호출하는 경우의 안전성 정합, InkInputLayer 의 guard 정책과 sibling).
                if (editorViewModel != null && cursor != null && layoutEngine != null) {
                    // DOCUNOTE-158 Iteration 5 Stage 6 Hotfix — Layer height 정합
                    //   (verticalScroll Infinity 회피).
                    //
                    //   부모 Box 가 `.verticalScroll(scrollState)` 를 가지므로 자식의
                    //   `Constraints.maxHeight` 가 `Constraints.Infinity (2147483647)` 로 전달된다.
                    //   Layer 본문 (TapToMoveCursorLayer / CursorLayer) 이 `fillMaxSize()` 또는
                    //   `layout(constraints.maxWidth, constraints.maxHeight)` 를 호출하면
                    //   Compose dimension 24-bit 한계 (16,777,215) 를 초과 → IllegalStateException
                    //   `Size(... x 2147483647) is out of range` 크래시 (Activity 시작 직후).
                    //
                    //   해결 — sibling 안 Canvas 의 `.height(with(density) { cumulativeContentHeightPx.toDp() })`
                    //   pattern 을 Layer 호출 site 에 동일 적용. `.fillMaxWidth() + .height(...)`
                    //   분리로 명시 height 전달 → Layer 본문이 받는 Constraints 가 finite 화.
                    //   본 Hotfix 영역은 호출 site (EditorCanvas) 의 modifier 만 변경 — Layer 본문의
                    //   measureBlock 변경 0 (Stage 6 Hotfix Worklog 정합).
                    //
                    // DOCUNOTE-158 Iteration 6 Stage 5 — Layer width 명시 (D_ITER6-4 = B 정합).
                    //   기존 `.fillMaxWidth()` 는 viewport 너비 (toolbar 영역 포함) 차지 →
                    //   TapToMoveCursorLayer / CursorLayer 가 page 영역 외에서 pointer event /
                    //   visual 차지. 본 Stage 5 영역에서 `.width(cumulativeContentWidthPx.toDp())`
                    //   로 변경 — page 영역만 차지하여 canvas modifier 와 동일 정합.
                    val layerHeightModifier = Modifier
                        .width(with(density) { cumulativeContentWidthPx.toDp() })
                        .height(with(density) { cumulativeContentHeightPx.toDp() })

                    // Layer 1 — TapToMoveCursorLayer (UDQ_ITER5-2 = A 신규 작성).
                    //   1-finger tap → ViewportManager.contentPixelToPageLocalEMU →
                    //   EditorCommand.MoveCursor(CursorTarget.Coordinate) dispatch.
                    //
                    //   DOCUNOTE-158 Iteration 6 Stage 3 — onTapDispatched callback cascading
                    //   (D_ITER6-1 = A' + UDQ_ITER6-4 = A + UDQ_ITER6-6 = A 정합). 호출자
                    //   (EditorScreen) 의 closure 본문이 invisible BasicTextField 의
                    //   imeFocusRequester.requestFocus + keyboardController?.show +
                    //   imeTextFieldValue reset 을 수행한다. EditorCanvas 는 단순 cascading
                    //   (closure 본문 작성 0 — Presentation Layer 책임 분리 정합).
                    TapToMoveCursorLayer(
                        document = document,
                        editorViewModel = editorViewModel,
                        viewportManager = viewportManager,
                        dpi = dpi,
                        onTapDispatched = onTapDispatched,
                        modifier = layerHeightModifier
                    )
                    // Layer 2 — CursorLayer (UDQ_ITER5-3 = A rewrite, placeholder 21 줄 → 본문).
                    //   LayoutEngine.resolveCaretPosition → page-local EMU rect → content
                    //   space pixel 변환 (pageTopContentPx 누적) → blinking caret 표시.
                    //   Stage 6 Hotfix — Compose Canvas (Spacer 기반) 의 Infinity → 0 fallback
                    //   회피 (시각 0 위험 차단), sibling Canvas 와 동일 pattern 정합.
                    CursorLayer(
                        cursor = cursor,
                        document = document,
                        layoutEngine = layoutEngine,
                        pageViewports = viewportPages,
                        dpi = dpi,
                        modifier = layerHeightModifier
                    )
                }
                // 본 mode 의 character key 입력은 EditorScreen 의 onPreviewKeyEvent 에서 처리됨
                // (Iteration 4 Stage 4 산출 — ASCII printable). 한글 IME composing / commit 은
                // Iteration 6 영역.
            }
            is InputMode.HandwritingInput -> {
                // DOCUNOTE-158 Iteration 6 Stage 4 — InkInputLayer 호출 폐기 (always-on 으로 이동,
                //   UDQ_ITER6-8 = A). 본 branch 에는 InkPreviewLayer 만 보존 (Iteration 5 Stage 5
                //   D_ITER5-3 = A + UDQ_ITER5-6 = A SRP 분리 산출 보존).
                //
                // DOCUNOTE-158 Iteration 5 Stage 5 — InkPreviewLayer 신규 결선 (D_ITER5-3 = A +
                //   UDQ_ITER5-6 = A SRP 분리). HandwritingViewModel.liveStrokePoints StateFlow 를
                //   collect → drawLine 시각화. InkInputLayer 의 always-on mount (when 분기 외부)
                //   와 sibling — Z-order 는 분리 placement 이므로 pointer event consume 무관
                //   (InkPreviewLayer 는 시각화 전담, 본 Layer 의 awaitEachGesture pointer 추적과
                //   직접 race 0).
                if (handwritingViewModel != null && cursor != null) {
                    // DOCUNOTE-158 Iteration 5 Stage 6 Hotfix — Layer height 정합
                    //   (verticalScroll Infinity 회피). TextInput branch 의 동일 정합 patter 참조.
                    //
                    // DOCUNOTE-158 Iteration 6 Stage 5 — Layer width 명시 (D_ITER6-4 = B 정합).
                    //   InkPreviewLayer 의 visual 영역도 page width 정합 — canvas modifier 와
                    //   동일 정합 (사용자 시각 정합 — preview 가 toolbar 영역 외에서 그려지지 않음).
                    val layerHeightModifier = Modifier
                        .width(with(density) { cumulativeContentWidthPx.toDp() })
                        .height(with(density) { cumulativeContentHeightPx.toDp() })

                    InkPreviewLayer(
                        handwritingViewModel = handwritingViewModel,
                        pageViewports = viewportPages,
                        targetPageId = cursor.pageId,
                        dpi = dpi,
                        modifier = layerHeightModifier
                    )
                }
            }
            is InputMode.ShapeDrawing -> {
                // Iteration 6 영역 — ShapeLayer + ShapeViewModel 결선 자리.
                //   현재 Iteration 4 범위 외 (D_ITER4-3 = A 정합 — InputMode 분기 placeholder 만 유지).
            }
        }
    }
}
