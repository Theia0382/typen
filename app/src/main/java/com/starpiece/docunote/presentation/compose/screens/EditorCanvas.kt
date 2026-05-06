package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.zIndex
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.compose.editor.layers.ImageLayer
import com.starpiece.docunote.presentation.compose.editor.layers.ShapeLayer
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayer
import com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer
import com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer
import com.starpiece.docunote.presentation.image.rendering.ImageRenderer
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.ViewportManager
import com.starpiece.docunote.presentation.shape.rendering.ShapeRenderer

/**
 * Editor 의 Compose Canvas — [RenderingPipeline] 단일 entry 결선 + [ViewportManager] 가시
 * 영역 산출 + 1-finger Touch drag panning + 2-finger pinch zoom + pan gesture 흡수
 * (DOCUNOTE-158 Iteration 8 Stage 1 — D_ITER8-1 = A + D_ITER8-4 = A + UDQ_ITER8-1 = A +
 * UDQ_ITER8-2 = A + UDQ_ITER8-3 = A + UDQ_ITER8-5 = A — verticalScroll 폐기 + TransformState
 * 단일 path) + Box(viewport) / Canvas(content) 분리 + [InputMode] 별 Layer 분기 (DOCUNOTE-158
 * Iteration 4 Stage 2 — D_ITER4-3 = A + D_ITER4-5 = A + UDQ_ITER4-1 = A) + InkInputLayer 결선
 * (Stage 3 — UDQ_ITER4-2 = A + D_ITER4-4 = C + D_ITER4-6 = B) + TransformState graphicsLayer
 * 결선 (DOCUNOTE-158 Iteration 5 Stage 1 — D_ITER5-1 = A + UDQ_ITER5-1 = A) + inner Box
 * graphicsLayer 묶음 / outer pointerInput Layer 분리 (DOCUNOTE-158 Iteration 6 Stage 6 —
 * D_ITER6-5 = A + UDQ_ITER6-10 = A + UDQ_ITER6-11 = A) + viewport-padding 시각 cover + inner
 * Box underdraw fix (DOCUNOTE-158 Iteration 21 Stage 1 — D_ITER21-1 = C+D + D_ITER21-2 = C +
 * UDQ_ITER21-1 = A + UDQ_ITER21-3 = A — Pre-144 정합 회복 + RC-UPWARD fix 단일 통합) +
 * [Modifier.requiredSize] path A + graphicsLayer 보정 항 폐기 + nativeCanvas.translate 폐기 +
 * sub-Box 폐기 (DOCUNOTE-158 Iteration 22 Stage 1 — D_ITER22-1 = A + D_ITER22-8 = A +
 * UDQ_ITER22-1 = A — Iter 21 Stage 1 효과 0 차단 + Iter 16 Stage 1 정합 회복 단일 통합).
 *
 * # DOCUNOTE-158 Iteration 22 Stage 1 — path A (Modifier.requiredSize + 보정 항 3 영역 폐기)
 *
 * Iter 21 Stage 1 의 4 영역 fix (paddedSize + translation 보정 + nativeCanvas.translate +
 * sub-Box) 는 effect 0 (RC-UPWARD 잔존) 였다 — root cause 가 D_ITER22-1 = A (Compose Modifier
 * order Constraints clamp): 부모 outer Box (viewportSize 안) 의 Constraints 가 inner Box 의
 * `Modifier.width(paddedW.toDp()).height(paddedH.toDp())` 에 합쳐져 `coerceIn(0, viewportW)`
 * 적용 → inner Box 실 layout size 가 viewport 영역으로 clamp 되어 paddedSize 무효 (Iter 22
 * Investigation `224809` §6 정량 검증).
 *
 * 본 Iter 22 Stage 1 영역에서 path A (UDQ_ITER22-1 = A 정합):
 * 1. inner Box modifier `width().height()` → [androidx.compose.foundation.layout.requiredSize]
 *    갱신 — 부모 Constraints 무시 (override) 보장 (Compose 공식 §3.4 인용 — Iter 22 Planning
 *    `230211` §3.4) → inner Box 실 layout size = (paddedW, paddedH) 보장 (D_ITER22-1 = A
 *    root cause 차단).
 * 2. graphicsLayer translation 보정 항 (`-visibleSize * scale`) 폐기 → Iter 16 Stage 1 의
 *    `-offsetX * scale` / `-offsetY * scale` 단순 곱 본문 직접 회복 (D_ITER22-8 = A 정합).
 * 3. nativeCanvas.translate (+ save/restore wrapper) 폐기 → inner Box (0,0) = content origin
 *    정합 직접 회복 (D_ITER22-8 = A 정합).
 * 4. content-anchored sub-Box (offset + size) 폐기 → 자식 Layer (CursorLayer / InkPreviewLayer
 *    / ShapeLayer / ImageLayer) 가 inner Box 직접 자식 placement (D_ITER22-8 = A + R_ITER22-2
 *    정합 — 자식 본문 변경 0).
 *
 * visibleWidth/Height = `viewportSize / clampedScale` 산출은 보존 (UDQ_ITER22-3 = 부분 보존)
 * — paddedSize 산출 영역 (paddedInnerWidthPx / paddedInnerHeightPx) 에서 1 site 계속 사용.
 * MIN_SCALE (0.25) clamp invariant 보장 (UDQ_ITER21-4 = B — 안전망 0).
 *
 * # DOCUNOTE-158 Iteration 21 Stage 1 — viewport-padding 시각 cover + inner Box underdraw fix
 *
 * (역사적 참조 § — UDQ_ITER22-4 = A 정합 — Iter 21 Stage 1 KDoc 보존)
 *
 * [ViewportManager.constrainTransform] (Iter 21 Stage 1 갱신) 의 panning boundary 가 Pre-144
 * (`dced842`) [TransformState.constrainToBounds] (line 235-263 영역) 100% 정합 회복되어
 * `[-visibleSize, max(-visibleSize, contentSize)]` 로 회귀했다 (D_ITER21-2 = C — UDQ_ITER21-2
 * = B 정합 — Iter 19 Stage 3 산출 폐기). 이 boundary 는 viewport top/left 가 content origin
 * 위/좌측으로 1 viewport-worth 까지 panning 가능함을 의미하며, 그 영역에서 inner Box 가
 * cumulativeContentSize 만 placement 시 underdraw (빈 영역 노출) 가 발생한다 (RC-UPWARD).
 *
 * 본 Iter 21 Stage 1 영역의 4 fix (inner Box paddedSize + graphicsLayer translation 보정 항 +
 * nativeCanvas.translate + content-anchored sub-Box) 중 paddedSize 만 path A 의 [Modifier.requiredSize]
 * 본문으로 갱신되어 보존되며, 다른 3 영역 (translation 보정 / nativeCanvas.translate / sub-Box)
 * 은 본 Iter 22 Stage 1 영역에서 모두 폐기 (D_ITER22-8 = A 정합).
 *
 * visibleWidth/Height = `viewportSize / clampedScale` — UDQ_ITER21-1 = A 정합 (transformState.scale
 * 의존, 매 frame 산출). MIN_SCALE (0.25) clamp invariant 보장 (UDQ_ITER21-4 = B — 안전망 0).
 *
 * # DOCUNOTE-158 Iteration 8 Stage 1 — verticalScroll 폐기 + TransformState 단일 path (Pre-144 정합 회복)
 *
 * Iteration 1~7 의 path (`Modifier.verticalScroll(scrollState)` + multi-touch only
 * `awaitEachGesture` body) 는 page scroll path 가 두 개 (`verticalScroll` + `TransformState`)
 * 로 경쟁하여 F2 (Stylus draw 가 page scroll 로 잘못 흡수) + F7 (1-finger Touch drag 이 page
 * scroll 로 잘못 흡수) 회귀의 root cause 였다 (Iteration 8 Investigation §H_F27_iter8_7 PASS
 * 100%). 본 Stage 1 영역에서 `Modifier.verticalScroll` 와 [androidx.compose.foundation.rememberScrollState]
 * 가 폐기되고, 1-finger Touch drag 이 outer Box 의 `awaitEachGesture` body 안에서 [TransformState.offsetY]
 * 갱신 path 로 직접 결선된다 — page scroll = TransformState (zoom + pan) 단독 SSoT, scrollable
 * 경쟁 path 0, stylus event entry-point 1 (InkInputLayer) — Pre-144 (`dced842`) 정합 회복.
 *
 * # 책임 (DOCUNOTE-158 Iteration 4 Stage 2 — D_ITER4-3 = A + D_ITER4-5 = A 갱신)
 *
 * Editor 화면의 메인 렌더링 영역으로서, 다음을 책임진다:
 *
 * 1. **Box (viewport) + 안 Canvas (content) 분리** — D_ITER3-1 = A 보존 + Iteration 8 Stage 1
 *    (D_ITER8-1 = A) verticalScroll 폐기. 외곽 [Box] 는 viewport pixel size 의 SSoT
 *    (`.onSizeChanged` + `.pointerInput`). 안 [Canvas] 는 content cumulative size 의 SSoT
 *    (`.width(cumulativeContentWidthPx.toDp())` + `.height(cumulativeContentHeightPx.toDp())`).
 *    Iteration 1~7 의 `.verticalScroll(scrollState)` 는 폐기되었다 — page scroll = TransformState
 *    (zoom + pan) 단독 SSoT (Iteration 8 Stage 1). R1 회귀 복구 (Canvas Spacer height 0 collapse)
 *    는 inner Box 의 명시 width / height 로 보존된다 (Iteration 6 Stage 6 산출 정합).
 * 2. **가시 page 산출** ([ViewportManager.getPageViewports]) — UDQ-1 = B 결선. scroll state +
 *    [TransformState] + viewport pixel size 를 인자로 받아 가시 [PageViewport] list 를 산출
 *    하고 [RenderingPipeline.renderViewport] 에 위임한다. page-level culling 정밀도가 도입
 *    된다.
 * 3. **cumulative content height 산출** ([ViewportManager.computeCumulativeContentHeightPx]) —
 *    D_ITER3-2 = A + UDQ_ITER3-1 = A 보존. Document 의 모든 page height 를 누적하여 안 Canvas
 *    의 `.height(...)` 에 명시. 본 산출은 ViewportManager 의 단일 진입점 (DRY / SSoT 정합 — 동일
 *    누적이 `getPageViewports` 본문 안에서도 수행됨).
 * 4. **1-finger Touch drag + 2-finger pinch zoom + pan gesture 흡수** ([awaitEachGesture]) —
 *    **D_ITER4-1 = B 보존 + Iteration 8 Stage 1 (D_ITER8-1 = A + D_ITER8-4 = A + UDQ_ITER8-2 = A
 *    + UDQ_ITER8-5 = A) 갱신 + Iteration 19 Stage 2 (D_ITER19-2 = B + UDQ_ITER19-4 = B) 갱신**.
 *    `detectTransformGestures` 가 모든 PointerInputChange 를 consume 하던 v1 path (Iteration 4
 *    Investigation §2.3 G-A) 를 해결한 본 path 는 `awaitEachGesture` 안
 *    `awaitPointerEvent(PointerEventPass.Main)` 으로 직접 추적한다.
 *
 *    Iteration 1~7 의 1-finger drag → verticalScroll 위임 (consume 0) path 는 Iteration 8
 *    Stage 1 영역에서 폐기되고, **1-finger Touch drag → [TransformState] 직접 갱신 path 로
 *    결선**된다 (UDQ_ITER8-2 = A — `awaitEachGesture` body 안 직접 결선).
 *    [androidx.compose.ui.input.pointer.PointerInputChange.positionChange] 의 `x` / `y` delta 가
 *    매 frame 누적되어 [TransformState.pan(deltaScreenX, deltaScreenY, scale)] overload (Stage 1
 *    산출, screen pixel → content pixel `/ scale` 변환 SSoT) 로 갱신된다.
 *
 *    **Iteration 19 Stage 2 — X+Y 양 방향 panning (UDQ_ITER19-4 = B 갱신)**: Iter 8 Stage 1
 *    산출의 Y 방향만 panning path (X 방향 0) 가 본 Stage 2 영역에서 X+Y 양 방향 panning 으로
 *    갱신되었다 — zoom > 1 시점의 가로 page width > viewport width 영역에서 가로 스크롤 활성화
 *    (Pre-144 정합 회복). 부호 정합: `deltaScreenX = -dx`, `deltaScreenY = -dy` (finger 아래로
 *    → content 위로 보임 = viewport 가 아래로 = offset 양수 증가, 호출자 부호 반전 — Stage 1
 *    KDoc §부호 책임 정합).
 *
 *    **Iteration 19 Stage 2 — 2-finger pinch+pan TransformState.pan overload cascading (D_ITER19-2 = B)**:
 *    Iter 6 Stage 5 산출의 `zoomed.pan(deltaX, deltaY)` 호출 path 는 panChange 의 단위 (screen
 *    pixel — Compose [androidx.compose.foundation.gestures.calculatePan] 산출) 를 [TransformState.offsetX]
 *    / [TransformState.offsetY] (content pixel) 에 직접 더하던 결함 — RC-PAN-AMOUNT. 본 Stage 2
 *    영역에서 [TransformState.pan(deltaScreenX, deltaScreenY, scale)] overload 호출로 cascading →
 *    panning amount = screen pixel delta / scale 정합 (사용자 손가락 추종). 부호 정합:
 *    `deltaScreenX = panChange.x`, `deltaScreenY = panChange.y` (Compose [androidx.compose.foundation.gestures.calculatePan]
 *    가 이미 적절한 부호 — centroid 이동 방향 — 산출). `scale = zoomed.scale` 명시 (R_ITER19-1 정합
 *    — zoom 갱신 후 scale 기준 content pixel 변환).
 *
 *    PointerType 분기 (UDQ_ITER8-5 = A) — 첫 down 의 `firstDown.type == PointerType.Touch`
 *    인 경우에만 1-finger panning 활성화. Stylus / Eraser 첫 down 시 1-finger drag 은 consume
 *    0 (skip) → InkInputLayer 위임 (always-on, Iteration 6 Stage 4 산출 정합). 2-finger
 *    pinch zoom + pan 은 PointerType 무관 (기존 path 보존, Iteration 6 Stage 5 산출).
 *
 *    매 step 직후 [ViewportManager.constrainTransform] 로 invariant (V2-6 = A scale clamp /
 *    V2-7 = A pan boundary clamp — UDQ_ITER8-3 = A 정합) 를 보장한다. 본 gesture path 는
 *    [InputMode] 무관 — 모든 mode 에서 1-finger Touch drag panning / 2-finger transform 동작.
 * 5. **page scroll = TransformState 단독 SSoT** ([TransformState.offsetY]) —
 *    **Iteration 8 Stage 1 (D_ITER8-4 = A + UDQ_ITER8-1 = A) 갱신**. Iteration 1~7 의
 *    [androidx.compose.foundation.rememberScrollState] / [androidx.compose.foundation.verticalScroll]
 *    path 는 본 Stage 1 영역에서 폐기되었다 (UDQ_ITER8-1 = A). page scroll 의 viewport content
 *    space top Y 는 [TransformState.offsetY] 단독 SSoT — Pre-144 (`dced842`) 정합 회복.
 *    [ViewportManager.getPageViewports] 의 `scrollOffsetY` 인자도 `transformState.offsetY` 를
 *    그대로 결선 (R_ITER8-7 정합 — viewportPages 산출 path 갱신).
 * 6. **InputMode 별 Layer 분기** ([InputMode]) — **D_ITER4-3 = A + D_ITER4-5 = A 신설** (Stage 2).
 *    Box 의 Canvas 자식 다음에 `when (inputMode)` 분기 path 를 노출한다. 각 mode 에 해당하는
 *    Layer Composable 의 instantiation 영역은 Stage 3 (HandwritingInput → InkInputLayer) /
 *    Iteration 6 (ShapeDrawing → ShapeLayer) 으로 위임된다 — 본 Stage 2 영역은 분기 placeholder
 *    + 후속 Stage / Iteration 안내 주석만 노출.
 * 7. **TransformState graphicsLayer 결선** ([Modifier.graphicsLayer]) —
 *    **D_ITER5-1 = A + UDQ_ITER5-1 = A 신설** (Iteration 5 Stage 1) → **D_ITER6-5 = A +
 *    UDQ_ITER6-10 = A 갱신** (Iteration 6 Stage 6 — inner Box 묶음 으로 이동).
 *    [TransformState.scale] / [TransformState.offsetX] / [TransformState.offsetY] 가
 *    [Modifier.graphicsLayer] 의 scaleX / scaleY / translationX / translationY 인자로 결선되어
 *    visual rendering 영역에서 zoom/pan 이 GPU layer 수준 합성된다.
 *    [RenderingPipeline.renderViewport] 시그니처 변경 0 — Compose graphicsLayer 가 transform
 *    영역 전담 → renderViewport / renderPage 매체 무관 단일 진입점 정합 보존 (PDF Export /
 *    Thumbnail 호환성 보존). translationX/Y 부호 = `-offsetX / -offsetY` (R3 정합). transformOrigin
 *    은 **Iteration 6 Stage 5 에서 동적 centroid** 로 갱신되었다 (책임 8 참조).
 *
 *    **graphicsLayer 위치 갱신 — inner Box 묶음 (Iteration 6 Stage 6 — D_ITER6-5 = A)**:
 *    Iteration 5 Stage 1 의 graphicsLayer 위치는 안 Canvas 였으나 이는 시각 sibling
 *    ([CursorLayer] / [InkPreviewLayer]) 가 transform 외부에 머무르는 회귀 (F5 — Cursor 깜빡임
 *    이 zoom 따라가지 않음) 를 야기했다. 본 Stage 6 영역에서 안 Canvas 의 graphicsLayer 가
 *    제거되고, 시각 Layer (Canvas + CursorLayer + InkPreviewLayer) 를 묶는 inner Box 가 도입되어
 *    inner Box 의 modifier chain 에 graphicsLayer 가 적용된다 → 시각 Layer 묶음 모두 동일
 *    transform 영역에 합성 (zoom 시 Cursor + InkPreview 도 page 따라감). pointerInput Layer
 *    (TapToMoveCursorLayer + InkInputLayer) 는 outer Box 직접 자식 보존 → unzoomed input space
 *    보존 (R1 정합). 좌표 변환 path ([ViewportManager.contentPixelToPageLocalEMU]) 본문 변경 0
 *    (R6 정합 — 본 Stage 6 영역의 outer pointerInput 좌표는 graphicsLayer 외부 = unzoomed 보존,
 *    inverse transform 본문 결선은 후속 Stage 위임 — Iteration 4 Stage 3 + Iteration 5 Stage 3 /
 *    Stage 5 산출 보존 검증만).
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
 * # Modifier 체인 순서 (D_ITER3-1 = A 보존 + D_ITER4-1 = B 본문 갱신 + Iteration 8 Stage 1 verticalScroll 폐기)
 *
 * Box 의 modifier 체인 순서는 다음과 같다:
 * 1. `modifier` (호출자가 주입한 외부 modifier — fillMaxHeight / weight 등 layout 결정)
 * 2. `.onSizeChanged { viewportSize = it }` — viewport pixel size SSoT (외곽 size 측정 우선)
 * 3. `.pointerInput(Unit) { awaitEachGesture { ... } }` — **D_ITER4-1 = B + Iteration 8 Stage 1
 *    (D_ITER8-1 = A + UDQ_ITER8-2 = A)** 1-finger Touch drag panning + 2-finger pinch zoom +
 *    pan 흡수. 1-finger Touch drag → [TransformState.offsetY] 직접 갱신 (consume yes). 1-finger
 *    Stylus / Eraser → consume 0 (InkInputLayer 위임). 2-finger → pinch zoom + pan 흡수
 *    (consume yes, 기존 path 보존). `PointerEventPass.Main` 사용.
 *
 * Iteration 1~7 의 `.verticalScroll(scrollState)` 는 본 Stage 1 영역 (Iteration 8) 에서 폐기
 * 되었다 (D_ITER8-1 = A + UDQ_ITER8-1 = A). page scroll = TransformState 단독 SSoT.
 *
 * # 1-finger / 2-finger / PointerType 분기 (Iteration 8 Stage 1 갱신 Acceptance Criteria)
 *
 * | AC | gesture | PointerType | 처리 |
 * |:--:|---------|-------------|------|
 * | AC1 | 1-finger 수직 drag | Touch | [TransformState.offsetY] 갱신 (consume yes) — 페이지 스크롤 |
 * | AC1' | 1-finger 수직 drag | Stylus / Eraser | consume 0 → InkInputLayer 위임 (손글씨 입력) |
 * | AC2 | 2-finger pinch in/out | 무관 | zoom 변동 ([TransformState.scale]) + consume yes |
 * | AC3 | 2-finger drag | 무관 | pan 변동 ([TransformState.offsetX] / [TransformState.offsetY]) + consume yes |
 * | AC4 | 1-finger tap (down + up) | Touch | consume 0 (TapToMoveCursorLayer 자연 dispatch) |
 * | AC4' | 1-finger tap (down + up) | Stylus / Eraser | consume 0 (InkInputLayer 자연 dispatch) |
 * | AC5 | drag 도중 2-finger 진입 | 무관 | 즉시 transform 흡수로 전환 (pressedCount ≥ 2 분기) |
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
 * @param penConfig 현재 [PenConfig] (DOCUNOTE-158 Iteration 7 Stage 4 — D_ITER7-3 = A +
 *   UDQ_ITER7-5 = A 정합 — F8 P1 회귀 복구). 본 EditorCanvas 는 본 인자를 [InkInputLayer.penConfig]
 *   로 cascading — Iteration 4 Stage 3 의 default 고정 path 폐기.
 *   [com.starpiece.docunote.presentation.compose.editor.EditorScreen] 의 rememberSaveable
 *   state 가 SSoT — DrawTab Section 1~4 의 PenType / 색상 / baseWidth toggle 시 본 인자가
 *   recomposition 통해 갱신된다. default [PenConfig.default] — 호출자 (Preview / 테스트) 가
 *   인자 생략 시 PEN / 검정 / 2.0pt baseWidth (Iteration 4 Stage 3 default 정합 보존).
 * @param shapeViewModel [ShapeViewModel] 인스턴스 (DOCUNOTE-158 Iteration 13 Stage 2 — RC-SHAPE-3 +
 *   D_ITER13-3 = α + UDQ_ITER13-3 = B 정합). [ShapeViewModel.liveShapeState] +
 *   [ShapeViewModel.selectedShapeElement] StateFlow 가 collectAsState 로 수집되어 inner Box 안
 *   [ShapeLayer] (Z=2.5) placement 의 인자로 결선된다. nullable + default null — 호출자
 *   (Preview / 테스트) 가 인자 생략 시 ShapeLayer 진입 0 (defensive guard, 다른 ViewModel
 *   인자와 동일 정책).
 * @param imageViewModel [ImageViewModel] 인스턴스 (DOCUNOTE-158 Iteration 13 Stage 2 — RC-IMAGE-4 +
 *   D_ITER13-3 = α + UDQ_ITER13-3 = B 정합). [ImageViewModel.selectedImageElement] StateFlow 가
 *   collectAsState 로 수집되어 inner Box 안 [ImageLayer] (Z=2.7) placement 의 인자로 결선된다.
 *   nullable + default null — 호출자 (Preview / 테스트) 가 인자 생략 시 ImageLayer 진입 0
 *   (defensive guard, 다른 ViewModel 인자와 동일 정책).
 * @param shapeRenderer [ShapeRenderer] 인스턴스 (DOCUNOTE-158 Iteration 13 Stage 2 — RC-SHAPE-3 정합).
 *   [com.starpiece.docunote.di.EditorDependencies.shapeRenderer] cascading. [ShapeLayer] 의
 *   [ShapeRenderer.renderLiveShape] / [ShapeRenderer.renderHandles] 호출에 사용. nullable +
 *   default null — Preview / 테스트 호출자가 인자 생략 시 ShapeLayer 진입 자연 차단.
 * @param imageRenderer [ImageRenderer] 인스턴스 (DOCUNOTE-158 Iteration 13 Stage 2 — RC-IMAGE-4 정합).
 *   [com.starpiece.docunote.di.EditorDependencies.imageRenderer] cascading. [ImageLayer] 의
 *   [ImageRenderer.renderHandles] 호출에 사용. nullable + default null — Preview / 테스트 호출자가
 *   인자 생략 시 ImageLayer 진입 자연 차단.
 * @param modifier Compose [Modifier] (호출자가 [androidx.compose.foundation.layout.RowScope.weight]
 *   / [androidx.compose.foundation.layout.fillMaxHeight] 등으로 layout 결정).
 *
 * # DOCUNOTE-158 Iteration 13 Stage 2 — ShapeLayer + ImageLayer placement (RC-SHAPE-3 + RC-IMAGE-4)
 *
 * 본 Stage 2 영역에서 [ShapeLayer] (Z=2.5) + [ImageLayer] (Z=2.7) 가 inner Box 안 sibling 으로
 * placement 된다 (D_ITER13-3 = α + UDQ_ITER13-3 = B Pre-144 zIndex ordering 정합 — Shape +
 * Image 통합). inner Box 의 graphicsLayer transform 영역 안 → zoom + pan 시 도형 / 이미지 의
 * 편집 핸들 / live preview 도 page 따라감 (Iter 6 Stage 6 산출 sibling 정합 — F5 fix 보존).
 *
 * Pre-144 zIndex ordering (UDQ_ITER13-3 = B):
 *
 * | zIndex | Layer | 책임 | 산출 |
 * |:------:|-------|------|------|
 * | Z=0~2 | [Canvas] (RenderingPipeline.renderViewport) | text + handwriting + shape + image 본문 | Iter 6 Stage 6 |
 * | Z=2 | [InkPreviewLayer] (always-on) | live stroke preview | Iter 11 Stage 1 |
 * | **Z=2.5** | **[ShapeLayer]** | **liveShapeState preview + selected handles** | **Iter 13 Stage 2 (신규)** |
 * | **Z=2.7** | **[ImageLayer]** | **selected image handles** | **Iter 13 Stage 2 (신규)** |
 * | Z=3 | [CursorLayer] | text caret | Iter 5 Stage 3 |
 *
 * # ShapeLayer / ImageLayer 의 transformState = IDENTITY (graphicsLayer 중복 적용 방지)
 *
 * [ShapeLayer] / [ImageLayer] 본문은 [com.starpiece.docunote.presentation.rendering.util.CanvasTransformHelper.withViewportTransform]
 * 으로 자체 Canvas Transform 을 적용한다. 본 Stage 2 영역의 placement 는 inner Box (graphicsLayer
 * 적용) 안 sibling 이므로, 두 Layer 의 [TransformState] 인자에 [TransformState.IDENTITY] 를
 * 명시 전달 → `withViewportTransform` 의 `isIdentity()` 분기로 자체 transform short-circuit
 * (no-op) → graphicsLayer 의 transform 만 적용 (이중 적용 차단). [InkPreviewLayer] 의 graphicsLayer
 * 의존 path (Iter 11 Stage 1 산출) 와 sibling 정합.
 *
 * # ShapeViewModel / ImageViewModel 의 collectAsState 결선
 *
 * [shapeViewModel] / [imageViewModel] 인자가 non-null 인 경우에만 본 placement 진입 → 인자가
 * non-null 일 때 [collectAsState] 로 [ShapeViewModel.liveShapeState] / [ShapeViewModel.selectedShapeElement]
 * / [ImageViewModel.selectedImageElement] StateFlow 가 수집되어 두 Layer 인자로 결선된다.
 * [shapeRenderer] / [imageRenderer] 인자도 동시 non-null 일 때만 진입 — 두 인자 모두 정상 결선
 * 시점에 [ShapeLayer] / [ImageLayer] 본문 활성화. Preview / 테스트 호출자가 ViewModel + Renderer
 * 인자 모두 생략 시 두 Layer 진입 0 (defensive guard).
 *
 * @see RenderingPipeline.renderViewport
 * @see ViewportManager.getPageViewports
 * @see ViewportManager.computeCumulativeContentHeightPx
 * @see ViewportManager.constrainTransform
 * @see PageViewport
 * @see TransformState
 * @see InputMode
 * @see HandwritingViewModel
 * @see EditorInputLayer
 * @see InkPreviewLayer
 * @see ShapeLayer
 * @see ImageLayer
 * @see ShapeViewModel
 * @see ImageViewModel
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
    penConfig: PenConfig = PenConfig.default(),
    shapeViewModel: ShapeViewModel? = null,
    imageViewModel: ImageViewModel? = null,
    shapeRenderer: ShapeRenderer? = null,
    imageRenderer: ImageRenderer? = null,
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

    // DOCUNOTE-158 Iteration 8 Stage 1 — scrollState 폐기 (D_ITER8-4 = A + UDQ_ITER8-1 = A).
    //   Iteration 1~7 의 [androidx.compose.foundation.rememberScrollState] +
    //   [androidx.compose.foundation.verticalScroll] path 는 본 Stage 1 영역에서 폐기되었다 —
    //   page scroll = [TransformState.offsetY] 단독 SSoT (Pre-144 `dced842` 정합 회복).
    //   viewport content space top Y 는 `transformState.offsetY` 로 직접 산출.

    // TransformState — zoom/pan 흡수 SSoT (UDQ_ITER2-1 = A + V2-5 = A IDENTITY 초기 +
    //   Iteration 8 Stage 1 D_ITER8-4 = A page scroll SSoT 격상). awaitEachGesture body 의
    //   1-finger Touch drag (offsetY 갱신) + 2-finger pinch zoom + pan (기존 path) 의 매 step
    //   직후 viewportManager.constrainTransform 로 invariant (V2-6 = A scale clamp / V2-7 = A
    //   pan boundary clamp — UDQ_ITER8-3 = A 정합) 보장.
    var transformState by remember { mutableStateOf(TransformState.IDENTITY) }

    // viewport pixel size — onSizeChanged 로 갱신 (Compose layout 결정 후, Box 의 외곽 size).
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    // cumulative content height — D_ITER3-2 = A + UDQ_ITER3-1 = A.
    //   Document 의 모든 page height 를 누적하여 안 Canvas 의 .height(...) 에 명시.
    //   ViewportManager.getPageViewports 본문 안 동일 누적과 SSoT 정합 (DRY).
    val cumulativeContentHeightPx = remember(document, dpi) {
        viewportManager.computeCumulativeContentHeightPx(document, dpi)
    }

    // DOCUNOTE-158 Iteration 6 Stage 5 — cumulativeContentWidthPx 산출 (D_ITER6-4 = B) +
    //   Iteration 18 Stage 2 — DRY-1 통합 (D_ITER18-3 = α + UDQ_ITER18-3 = A + UDQ_ITER18-4 = A).
    //
    //   ## 책임 (UDQ_ITER18-4 = A — ViewportManager helper SSoT 위임)
    //
    //   Document 의 max page width (px, dpi 기준) 를 산출하여 안 Canvas 의 .width(...) 에
    //   명시. 기존 (Iteration 5 Stage 6 Hotfix) 의 `.fillMaxWidth()` 가 toolbar 영역까지
    //   포함된 viewport 너비 전체를 차지 → graphicsLayer scale 시 canvas right edge 가
    //   toolbar left edge 에 정합되어 page right 가 항상 toolbar 에 붙는 F4 회귀를 야기
    //   했다. 본 산출은 page width 정합 — canvas right edge = page right edge.
    //
    //   ## Iteration 18 Stage 2 — DRY-1 통합 (RC-DRY-1 — 산출 본문 SSoT 단일화)
    //
    //   Iter 6 Stage 5 산출의 inline body (`document.pages.maxOfOrNull { widthEmu →
    //   emuToPixel }`) 는 Iter 17 Stage 2 산출의 [ViewportManager.computeCumulativeContentWidthPx]
    //   helper 본문과 정확히 동일 산출 (DRY-1 위반 — 동일 산식 두 위치 사본). Iter 17 Stage 2
    //   helper 도입 시 inline body 제거가 보류되어 (Iter 17 우선순위 = transformOrigin pivot
    //   inverse 결선) Iter 17 Stage 2 산출 (Code `5e29bad`) 시점부터 DRY-1 잔존. 본 Stage 2
    //   영역에서 inline body 폐기 + helper 위임 → ViewportManager helper 단독 SSoT 정합 회복
    //   (SSoT-2 정합).
    //
    //   ## sibling pattern 정합 (UDQ_ITER18-3 = A — height 영역 변경 0)
    //
    //   [cumulativeContentHeightPx] (line 451-453 영역) 는 이미 Iter 17 산출 시점에
    //   [ViewportManager.computeCumulativeContentHeightPx] 위임 — height/width sibling 정합 보장
    //   (KISS / DRY 정합). 본 Stage 2 영역에서 width 만 helper 위임 갱신 (height 영역 변경 0).
    //
    //   ## 산출 정책 (ViewportManager.computeCumulativeContentWidthPx 본문 정합)
    //
    //   `document.pages.maxOfOrNull { page → emuLongToPixel(page.pageSettings.pageSize.widthEmu,
    //   dpi) } ?: 0f` — Iter 17 Stage 2 산출 helper 본문 ([ViewportManager] line 785-789 영역)
    //   과 정확히 동일 산출 결과 (errors 0 정량 검증). [CoordinateSystem.emuToPixel] 직접 호출
    //   대신 helper 안의 `emuLongToPixel` (Long-overload) 호출 — `Int.MAX_VALUE` saturation
    //   책임은 helper 가 흡수.
    //
    //   ## orientation 무시 정책 (Iteration 5 산출 정합)
    //
    //   ViewportManager 의 `getPageViewports` / `computeCumulativeContentHeightPx` /
    //   `computeCumulativeContentWidthPx` / `contentPixelToPageLocalEMU` 는 모두
    //   [com.starpiece.docunote.domain.document.model.PageSettings.orientation] 을 적용하지 않고
    //   `pageSize.widthEmu` / `pageSize.heightEmu` 직접 사용 (Portrait 가정). 본 Stage 2 의
    //   helper 위임도 동일 정책 — 후속 Stage 가 ViewportManager 에 orientation-aware helper 를
    //   도입하면 helper 본문 갱신만으로 본 호출 site 자동 정합.
    //
    //   ## PageSettings 정확한 도메인 명명 (Stage 5 R1 정합 보존)
    //
    //   `pageSize.widthEmu` (소문자 m) — `widthEMU` (대문자 EMU) 가 아님. 본 v0.x Domain
    //   Model spec v0.2 §3.10 정합. EMU 약식 식별자는 [CoordinateSystem.EMU_PER_INCH] 등
    //   const 명명에서만 사용된다 — 본 helper 위임 갱신 후에도 helper 본문 안에서 동일 명명
    //   보존 ([ViewportManager.computeCumulativeContentWidthPx] line 787 영역).
    val cumulativeContentWidthPx = remember(document, dpi) {
        viewportManager.computeCumulativeContentWidthPx(document, dpi)
    }

    // DOCUNOTE-158 Iteration 18 Stage 1 — transformOriginFraction state hoist 폐기
    //   (D_ITER18-2 = β + D_ITER18-5 = A + UDQ_ITER18-2 = A 정합).
    //
    //   ## 폐기 사유 — RC-ITER18-DOUBLE-PIVOTING (Iter 18 Investigation `08194b0` P0)
    //
    //   Iter 6 Stage 5 산출의 `transformOriginFraction` state + graphicsLayer.transformOrigin
    //   동적 centroid 결선 + Iter 17 Stage 4 산출의 lambda cascading 영역은 zoom-around-pivot
    //   책임을 두 layer 에 중복 적용하는 결함을 야기했다 (RC-ITER18-DOUBLE-PIVOTING):
    //
    //   1. [TransformState.zoom] 본문은 pivot=(0,0) 가정 위 도출된 newOffset 산식
    //      `newOffset = oldOffset + centroid * (1/oldScale - 1/newScale)` 을 적용.
    //   2. 동시에 graphicsLayer.transformOrigin 이 동적 centroid fraction 으로 결선되어
    //      Compose Foundation matrix 가 forward 본문에 추가 pivot 보정 항을 합성.
    //
    //   결과: forward(centroid_content) = `centroid_px * (2 - newScale)` → newScale = 2 시점
    //   에 0 (사용자 의도 fix 점이 origin 으로 이동). Iter 17 Stage 1~4 의 inverse pivot
    //   결선은 Round-trip identity 만 회복했을 뿐 forward 사용자 의도와 mismatch 잔존.
    //
    //   ## fix path — Pre-144 (`dced842`) 정합 회복
    //
    //   본 Stage 1 영역에서 transformOriginFraction state 자체 폐기 + graphicsLayer.transformOrigin
    //   = (0, 0) 명시 회복 (UDQ_ITER18-1 = B) → forward = `content * scale + 0 + translation
    //   = content * scale + translation` (Pre-144 Canvas API path 의 의미론 정합) →
    //   [TransformState.zoom] newOffset 산식 (pivot=(0,0) 가정 위 도출) 와 단일 SSoT 정합 회복.
    //
    //   ## Iter 17 default 0 path 자연 회귀 (R_ITER18-3 정합)
    //
    //   Iter 17 Stage 1~3 산출의 default 0f / `{ 0f }` path:
    //   - [TransformState.screenToContent]: `transformOriginX = 0f` default
    //   - [com.starpiece.docunote.presentation.rendering.ViewportManager.contentPixelToPageLocalEMU]:
    //     `transformOriginFractionXProvider = { 0f }` default
    //   - [EditorInputLayer]: `transformOriginFractionXProvider = { 0f }` default
    //
    //   본 호출 site 의 인자 명시 폐기 (line 1179-1180 영역) 후 default `{ 0f }` path 자연
    //   회귀 → screen pixel pivot = `0f * cumulativeContentWidthPx = 0f` → screenToContent
    //   default 0 path → inverse 본문 = `screen / scale + offset` (Pre-144 정합).
    //
    //   ## 보존 영역 (R_ITER18-1 / R_ITER18-7 정합)
    //
    //   pinch centroid 산출 자체 (line 579 영역 — `event.calculateCentroid(useCurrent =
    //   true)`) 와 [TransformState.zoom] pivot 인자 결선 (line 605-609 영역 —
    //   `pivotX = centroid.x / pivotY = centroid.y`) 는 변경 0 — TransformState.zoom 의
    //   pivot 인자가 단일 source 로 활성 (zoom-around-pivot 책임은 TransformState.zoom 단독
    //   SSoT — SRP 정합).

    // 가시 [PageViewport] list — viewportManager 결선 (UDQ-1 = B + Iteration 8 Stage 1
    //   D_ITER8-4 = A 갱신 — scrollOffsetY = transformState.offsetY 로 결선, R_ITER8-7 정합).
    //   document / transformState / viewportSize 변경 시 재산출.
    //
    //   # Iteration 8 Stage 1 — scrollOffsetY SSoT 변경 (D_ITER8-4 = A)
    //
    //   Iteration 1~7 의 `scrollOffsetY = scrollState.value.toFloat()` path 는 본 Stage 1
    //   영역에서 `transformState.offsetY` 로 갱신되었다. page scroll = TransformState 단독
    //   SSoT — verticalScroll 폐기 후 viewport content space top Y 는 transformState.offsetY
    //   로 통일된다 (Pre-144 `dced842` 정합 회복). [ViewportManager.getPageViewports] 본문
    //   변경 0 — 기존 시그니처 그대로 결선만 갱신 (Stage 3 영역의 KDoc 갱신 위임).
    val viewportPages = remember(document, transformState, viewportSize) {
        viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = transformState.offsetY,
            transformState = transformState,
            viewportSize = viewportSize
        )
    }

    // D_ITER3-1 = A — Box (viewport) + 안 Canvas (content) 분리 + Iteration 8 Stage 1
    //   verticalScroll 폐기 (D_ITER8-1 = A + UDQ_ITER8-1 = A).
    //   Box 는 viewport pixel size 의 SSoT (.onSizeChanged + .pointerInput).
    //   안 inner Box (graphicsLayer) 는 content cumulative size 의 SSoT (.width / .height).
    //   R1 회귀 복구 — inner Box 의 명시 width / height 로 Canvas Spacer height 0 collapse 차단
    //   (Iteration 6 Stage 6 산출 정합).
    Box(
        modifier = modifier
            .onSizeChanged { newSize ->
                viewportSize = newSize
            }
            .pointerInput(Unit) {
                // DOCUNOTE-158 Iteration 8 Stage 1 — 1-finger Touch drag panning + 2-finger
                //   pinch zoom + pan (D_ITER8-1 = A + D_ITER8-4 = A + UDQ_ITER8-2 = A +
                //   UDQ_ITER8-3 = A + UDQ_ITER8-5 = A 정합).
                //
                //   # 변경 영역 — Iteration 1~7 의 multi-touch only path → 1-finger Touch drag 결선
                //
                //   Iteration 4 Stage 1 ~ Iteration 7 의 path 는 1-finger drag 을 verticalScroll
                //   에 위임 (consume 0) 하던 multi-touch only path 였다. 본 Stage 1 영역에서
                //   verticalScroll 폐기 후 1-finger Touch drag 이 [TransformState.offsetY] 직접
                //   갱신 path 로 결선되었다. 2-finger pinch zoom + pan 의 기존 path (Iteration 6
                //   Stage 5 — transformOriginFraction + zoom + pan) 는 보존된다.
                //
                //   # PointerType 분기 (UDQ_ITER8-5 = A) — Touch 만 panning
                //
                //   첫 down 의 `firstDown.type == PointerType.Touch` 인 경우에만 1-finger
                //   panning 활성화 (`isPanningCandidate = true`). Stylus / Eraser 첫 down 시
                //   1-finger drag 은 consume 0 (skip) → InkInputLayer 위임 (always-on, Iter 6
                //   Stage 4 산출 정합). 2-finger 진입 시점에는 PointerType 무관 (기존 path 보존).
                //
                //   # PointerEventPass.Main 사용 (Initial 차단 회피)
                //
                //   Iteration 7 Stage 3 의 InkInputLayer Initial pass 결선 (Stage 2 영역에서 폐기
                //   예정) 이 본 Stage 1 영역의 Main pass 흡수와 정합 — Stage 2 폐기 후에도
                //   1-finger Touch drag 의 outer Box Main pass 흡수가 유지된다.
                awaitEachGesture {
                    // 1) 첫 down — consume 0 (자식 Layer 자연 dispatch).
                    val firstDown = awaitFirstDown(requireUnconsumed = false)

                    // PointerType 분기 (UDQ_ITER8-5 = A) — Touch 만 panning candidate.
                    val isPanningCandidate = firstDown.type == PointerType.Touch

                    // 2) 후속 event 추적 — pressedCount 별 분기.
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount == 0) break

                        when {
                            pressedCount >= 2 -> {
                                // multi-touch — pinch zoom + pan 흡수 (consume yes, 기존 path 보존).
                                //   calculateZoom / calculatePan / calculateCentroid 는 Compose
                                //   foundation 의 gesture util (Iteration 3 까지 사용 detectTransformGestures
                                //   가 내부적으로 호출하던 helper).
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)

                                // DOCUNOTE-158 Iteration 18 Stage 1 — transformOriginFraction
                                //   갱신 본문 폐기 (D_ITER18-2 = β + D_ITER18-5 = A 정합).
                                //
                                //   # 폐기 사유 — RC-ITER18-DOUBLE-PIVOTING 차단
                                //
                                //   Iter 6 Stage 5 의 동적 centroid fraction 갱신 path 는
                                //   graphicsLayer.transformOrigin 결선 (line 791-794 영역) 의
                                //   동적 pivot 입력 source 였다. 본 Stage 1 영역에서
                                //   graphicsLayer.transformOrigin = (0, 0) 명시 회복 (Pre-144
                                //   정합) 후 본 갱신 path 자체 폐기 → zoom-around-pivot 책임이
                                //   [TransformState.zoom] 단독 SSoT 로 회귀 (SRP 정합).
                                //
                                //   # centroid 변수 보존 (R_ITER18-1 / R_ITER18-7 정합)
                                //
                                //   centroid 변수 자체 (line 579 — `event.calculateCentroid(...)`)
                                //   는 보존 — 직후 [TransformState.zoom] 호출 (line 605-609 영역)
                                //   의 pivot 인자 (pivotX = centroid.x / pivotY = centroid.y)
                                //   에 cascading 정합. zoom-around-pivot 의 사용자 의도 (centroid
                                //   fix) 는 TransformState.zoom newOffset 산식 (pivot=(0,0) 가정
                                //   위 도출) 안에서 자연 정합.

                                if (zoomChange != 1f || panChange != Offset.Zero) {
                                    // DOCUNOTE-158 Iteration 19 Stage 2 — TransformState.pan
                                    //   overload cascading (RC-PAN-AMOUNT fix — D_ITER19-2 = B
                                    //   정합).
                                    //
                                    //   ## 변경 영역 — pan(deltaX, deltaY) → pan(deltaScreenX,
                                    //                                            deltaScreenY,
                                    //                                            scale)
                                    //
                                    //   Iter 6 Stage 5 산출의 `zoomed.pan(deltaX = panChange.x,
                                    //   deltaY = panChange.y)` 호출 path 는 panChange 의 단위 (screen
                                    //   pixel — Compose [calculatePan] 산출) 를 [TransformState.offsetX]
                                    //   / [TransformState.offsetY] (content pixel) 에 직접 더하던
                                    //   결함 — RC-PAN-AMOUNT (zoom != 1 시점에 panning amount 가
                                    //   사용자 손가락 변위와 어긋남). 본 Stage 2 영역에서 Stage 1
                                    //   산출의 [TransformState.pan(deltaScreenX, deltaScreenY,
                                    //   scale)] overload (screen pixel → content pixel `/ scale`
                                    //   변환 SSoT) 호출로 cascading → panning amount = screen pixel
                                    //   delta / scale 정합 (사용자 손가락 추종).
                                    //
                                    //   ## R_ITER19-1 정합 — zoom 후 scale 명시 전달
                                    //
                                    //   `scale = zoomed.scale` 명시 — Stage 1 산출 [TransformState.zoom]
                                    //   본문이 scale 갱신 후 newOffset 산식을 적용하는 정합과 일관
                                    //   (Pre-144 정합 — pinch 매 step 의 panChange 는 zoom 갱신 후
                                    //   scale 기준으로 content pixel 변환).
                                    //
                                    // # DOCUNOTE-158 Iteration 20 Stage 1 — Pre-144 정합 부호 회귀
                                    //   (R1 fix — D_ITER20-2 = B + D_ITER20-3 = B + UDQ_ITER20-2 = A
                                    //   정합).
                                    //
                                    //   ## 변경 영역 — 2-finger pinch+pan deltaScreenX/Y 부호 반전
                                    //
                                    //   Iter 19 Stage 2 산출은 `panChange.x` / `panChange.y` 를 부호
                                    //   그대로 전달하여 [TransformState.pan] overload 의 `+= delta /
                                    //   scale` 가산식과 결합되었으나, Pre-144 (`dced842`) 정합 분석
                                    //   결과 본 부호 결선은 1-finger path (line 770-774) 의 `-dx` /
                                    //   `-dy` 와 의미 대칭이 어긋났다 — 1-finger 의미는 "finger 오른쪽
                                    //   → content 왼쪽으로 보임 = viewport 가 오른쪽으로 = offsetX
                                    //   양수 증가 → 호출자 부호 반전 `-dx`" 인데, 2-finger panChange
                                    //   는 동일 의미를 표현해야 함 (centroid 이동 = viewport 이동
                                    //   의도). 본 Stage 1 영역에서 호출 site 의 `panChange.x` →
                                    //   `-panChange.x` / `panChange.y` → `-panChange.y` 부호 반전
                                    //   회복 (Pre-144 정합 + 1-finger 의미 대칭 정합).
                                    //
                                    //   ## UDQ_ITER20-2 = A 정합 — 호출자 부호 책임 보존
                                    //
                                    //   부호 반전은 호출 site 단독 책임으로 봉인 — [TransformState.pan]
                                    //   overload 본문은 변경 0 (안에서 부호 반전 도입 금지). 1-finger
                                    //   path 와 2-finger path 모두 `deltaScreenX = -screenDeltaX` /
                                    //   `deltaScreenY = -screenDeltaY` 호출 site 부호 책임으로 일관
                                    //   (호출자 부호 책임 SSoT).
                                    //
                                    //   ## 1-finger 영역 (line 770-774) 보존 — R_ITER20-1 회귀 차단
                                    //
                                    //   1-finger Touch drag path 의 `-dx` / `-dy` 부호 (Iter 19 Stage 2
                                    //   산출) 는 Pre-144 정합과 일치 — 본 Stage 1 영역에서 변경 0
                                    //   (R_ITER20-1 회귀 차단).
                                    val zoomed = transformState.zoom(
                                        factor = zoomChange,
                                        pivotX = centroid.x,
                                        pivotY = centroid.y
                                    )
                                    val panned = zoomed.pan(
                                        deltaScreenX = -panChange.x,
                                        deltaScreenY = -panChange.y,
                                        scale = zoomed.scale
                                    )
                                    transformState = viewportManager.constrainTransform(
                                        document = document,
                                        transformState = panned,
                                        viewportSize = viewportSize
                                    )
                                    event.changes.forEach { it.consume() }
                                }
                            }
                            pressedCount == 1 && isPanningCandidate -> {
                                // DOCUNOTE-158 Iteration 19 Stage 2 — 1-finger Touch drag →
                                //   X+Y 양 방향 panning (RC-PAN-AMOUNT fix — D_ITER19-2 = B +
                                //   UDQ_ITER19-4 = B 정합 — Iter 8 Stage 1 산출 갱신).
                                //
                                //   # Iter 8 Stage 1 산출 갱신 — Y 방향 → X+Y 양 방향 (UDQ_ITER19-4 = B)
                                //
                                //   Iter 8 Stage 1 산출의 1-finger Touch drag path 는 Y 방향만
                                //   panning 활성 (X 방향 0) 이었다. 본 Stage 2 영역에서 X+Y 양
                                //   방향 panning 으로 갱신 (UDQ_ITER19-4 = B) — zoom > 1 시점에
                                //   가로 방향 page width > viewport width 영역의 가로 스크롤 활성화
                                //   (Pre-144 정합 회복 + zoom 시점 사용자 시각 panning 자연 정합).
                                //
                                //   # TransformState.pan overload cascading (D_ITER19-2 = B)
                                //
                                //   기존 (Iter 8 Stage 1) 의 직접 산식 `newOffsetY = offsetY - dy`
                                //   path 는 dy 의 단위 (screen pixel — [PointerInputChange.positionChange]
                                //   산출) 를 [TransformState.offsetY] (content pixel) 에 직접 빼던
                                //   결함 — RC-PAN-AMOUNT (zoom != 1 시점에 panning amount 가 사용자
                                //   손가락 변위와 어긋남). 본 Stage 2 영역에서 Stage 1 산출의
                                //   [TransformState.pan(deltaScreenX, deltaScreenY, scale)] overload
                                //   (screen pixel → content pixel `/ scale` 변환 SSoT) 호출로
                                //   cascading → panning amount = screen pixel delta / scale 정합
                                //   (사용자 손가락 추종, zoom level 무관).
                                //
                                //   # 부호 정합 — Pre-144 호출자 책임 (Stage 1 KDoc §부호 책임)
                                //
                                //   - `deltaScreenY = -dy` — Iter 8 Stage 1 산출 부호 정합 보존
                                //     (finger 아래로 → content 위로 보임 = viewport 가 아래로 =
                                //     offset 양수 증가 → 호출자 부호 반전 `-dy`).
                                //   - `deltaScreenX = -dx` — 동일 부호 정합 (finger 오른쪽 →
                                //     content 왼쪽으로 보임 = viewport 가 오른쪽으로 = offsetX
                                //     양수 증가 → 호출자 부호 반전 `-dx`). Y 방향과 동일 의미론.
                                //
                                //   # boundary clamp (UDQ_ITER8-3 = A) — viewportManager.constrainTransform
                                //
                                //   pan overload 산출 후 [ViewportManager.constrainTransform] 호출 →
                                //   V2-7 = A pan boundary clamp 적용 (Document cumulative content
                                //   width / height 와 viewport size 기준 — Stage 3 영역에서 상하좌우
                                //   1 페이지 여유 확장 예정, 본 Stage 2 영역은 호출 site 보존만).
                                val change = event.changes.first()
                                val delta = change.positionChange()
                                val dx = delta.x
                                val dy = delta.y
                                if (dx != 0f || dy != 0f) {
                                    val panned = transformState.pan(
                                        deltaScreenX = -dx,
                                        deltaScreenY = -dy,
                                        scale = transformState.scale
                                    )
                                    transformState = viewportManager.constrainTransform(
                                        document = document,
                                        transformState = panned,
                                        viewportSize = viewportSize
                                    )
                                    change.consume()
                                }
                            }
                            // 그 외 (pressedCount == 1 && !isPanningCandidate — Stylus / Eraser
                            //   1-finger drag) — consume 0, InkInputLayer 위임 (always-on, Iter 6
                            //   Stage 4 산출 정합). tap (down + up, drag 0) 도 consume 0 이므로
                            //   TapToMoveCursorLayer 자연 dispatch (AC4 / AC4').
                        }
                    }
                }
            }
    ) {
        // ============================================================================
        // DOCUNOTE-158 Iteration 22 Stage 1 — path A (Modifier.requiredSize + 보정 항 3 영역
        //   폐기) 단일 통합 (D_ITER22-1 = A + D_ITER22-8 = A + UDQ_ITER22-1 = A 정합).
        //
        // ## 책임 (Iter 21 Stage 1 효과 0 차단 + RC-UPWARD fix 직접 회복)
        //
        // Iter 21 Stage 1 의 4 영역 fix (paddedSize + translation 보정 + nativeCanvas.translate
        // + content-anchored sub-Box) 는 effect 0 (RC-UPWARD 잔존) 였다 — root cause 가 부모
        // outer Box (viewportSize 안) 의 Constraints 가 inner Box `Modifier.width().height()` 에
        // `coerceIn(0, viewportW)` clamp 적용 → inner Box 실 layout size = viewport 영역으로 축소
        // (Iter 22 Investigation `224809` §6 정량 검증 — D_ITER22-1 = A).
        //
        // 본 Iter 22 Stage 1 영역에서 path A:
        // 1. inner Box modifier `width().height()` → [androidx.compose.foundation.layout.requiredSize]
        //    갱신 — Compose 공식 인용 (Iter 22 Planning `230211` §3.4): "force a composable to
        //    a specific size, **overriding any constraints imposed by its parent**" → inner Box
        //    실 layout size = (paddedW, paddedH) 보장 (D_ITER22-1 = A root cause 차단).
        // 2. graphicsLayer translation 보정 항 (`-visibleSize * scale`) 폐기 → Iter 16 Stage 1
        //    `-offsetX * scale` 단순 곱 본문 직접 회복 (D_ITER22-8 = A — 보정 항 영역 직접 폐기).
        // 3. nativeCanvas.translate (+ save/restore wrapper) 폐기 → inner Box (0,0) = content
        //    origin 정합 직접 회복 (D_ITER22-8 = A).
        // 4. content-anchored sub-Box 폐기 → 자식 Layer (CursorLayer / InkPreviewLayer /
        //    ShapeLayer / ImageLayer) 가 inner Box 직접 자식 placement (D_ITER22-8 = A +
        //    R_ITER22-2 정합 — 자식 본문 변경 0).
        //
        // ## visibleSize 산출 보존 (UDQ_ITER22-3 = 부분 보존)
        //
        // `visibleWidthPx = viewportSize.width / clampedScale` / `visibleHeightPx = viewportSize
        // .height / clampedScale` 산출 영역 자체는 보존 — paddedSize 산출 영역에서만 사용 유지
        // (translation 보정 / nativeCanvas.translate / sub-Box offset 영역은 모두 폐기).
        // [TransformState.MIN_SCALE] (0.25) clamp 보장 (UDQ_ITER21-4 = B 안전망 0).
        //
        // ## R_ITER22-9 정합 — graphicsLayer.transformOrigin = (0, 0) 보존
        //
        // Iter 18 Stage 1 산출 ([TransformOrigin(0f, 0f)] 명시) 보존 — Pre-144 정합 영역.
        //
        // ## R_ITER22-3 정합 — getPageViewports 본문 변경 0
        //
        // [ViewportManager.getPageViewports] 본문 (Iter 20 Stage 1 산출 — zoom-aware culling) +
        // [ViewportManager.constrainTransform] 본문 (Iter 21 Stage 1 산출 — Pre-144 panning
        // boundary 회복) 모두 변경 0 (D_ITER22-2 = B 정합 — 산식 보존).
        //
        // ## 역사적 § (Iter 21 Stage 1 — UDQ_ITER22-4 = A 정합 보존)
        //
        // Iter 21 Stage 1 영역의 4 fix 는 본 Iter 22 Stage 1 path A 의 1 (paddedSize) +
        // 2 (보정 항 폐기) + 3 (nativeCanvas.translate 폐기) + 4 (sub-Box 폐기) 로 갱신/폐기
        // 되었다. Iter 21 Stage 1 의 D_ITER21-2 = C (ViewportManager.constrainTransform Pre-144
        // 산식 회복) 는 본 영역에서 변경 0 (D_ITER22-2 = B sibling 보존).
        // ============================================================================
        // DOCUNOTE-158 Iteration 6 Stage 6 — inner Box graphicsLayer 묶음 (D_ITER6-5 = A +
        //   UDQ_ITER6-10 = A 정합).
        //
        // ## 책임 — 시각 Layer 영역 (zoomed)
        //
        // 본 inner [Box] 는 시각 Layer ([Canvas] + [CursorLayer] + [InkPreviewLayer]) 의 묶음
        // SSoT 다. modifier chain 에 [androidx.compose.ui.graphics.graphicsLayer] 를 적용하여
        // [TransformState.scale] / [TransformState.offsetX] / [TransformState.offsetY] / [TransformOrigin]
        // 을 GPU layer 수준 합성 → 시각 Layer 가 모두 동일 transform 영역에 합성 (zoom 시 Cursor
        // + InkPreview 도 page 따라감 — F5 fix).
        //
        // ## 위치 변경 — 안 Canvas → inner Box (Iteration 5 Stage 1 → Stage 6)
        //
        // Iteration 5 Stage 1 의 graphicsLayer 위치는 안 Canvas 였으나 이는 시각 sibling
        // ([CursorLayer] / [InkPreviewLayer]) 가 transform 외부에 머무르는 회귀 (F5 — Cursor
        // 깜빡임 이 zoom 따라가지 않음) 를 야기했다. 본 Stage 6 영역에서 안 Canvas 의 graphicsLayer
        // 가 제거되고, 시각 Layer 묶음 inner Box 가 도입되어 modifier chain 에 graphicsLayer 가
        // 적용된다.
        //
        // ## layerHeightModifier 정합 — inner Box 적용 (UDQ_ITER6-10 = A)
        //
        // Iteration 5 Stage 6 Hotfix 의 cumulativeContentHeightPx layerHeightModifier cascading
        // 은 본 inner Box 에 적용된다 (UDQ_ITER6-10 = A — inner Box 가 시각 Layer 의 height +
        // transform SSoT). Iteration 6 Stage 5 의 cumulativeContentWidthPx 와 sibling pattern.
        // 시각 자식 Layer ([Canvas] / [CursorLayer] / [InkPreviewLayer]) 는 [Modifier.fillMaxSize]
        // 로 inner Box 의 영역 전체 차지 → 명시 width / height 정합 (Compose Constraints Infinity
        // → 0 fallback 차단 정합 보존).
        //
        // ## TransformOrigin 정합 — Iteration 6 Stage 5 산출 보존
        //
        // [transformOriginFraction] state (Stage 5 산출) 이 inner Box graphicsLayer 의
        // [TransformOrigin] 인자에 결선되어 매 frame 동적 centroid 정합 보장 (Stage 5 → Stage 6
        // 의존성 정합 — R3 정합).
        //
        // ## R5 정합 — Box 안 Box (nested) placement (Iteration 8 Stage 1 verticalScroll 폐기 반영)
        //
        // outer [Box] (pointerInput) 의 자식으로 inner Box 가 placement 된다. Iteration 1~7 의
        // verticalScroll 는 폐기되었으므로 (D_ITER8-1 = A) inner Box 의 graphicsLayer translationY
        // (= -[TransformState.offsetY]) 가 page scroll 의 시각 SSoT 다. outer Box 의 pointerInput
        // path (Iter 4 Stage 1 ~ Iter 8 Stage 1 산출) 는 inner Box 외부 영역에서도 pointer event 를
        // 흡수 (1-finger Touch drag panning + 2-finger pinch zoom + pan).
        //
        // ## R6 정합 — 좌표 변환 의미 (Iteration 14 Stage 3 갱신 — H_GESTURE_1 PASS 정합)
        //
        // outer pointerInput Layer ([EditorInputLayer]) 의 좌표는 graphicsLayer 외부 → screen
        // space (zoomed) 다 (Iteration 5 Stage 1 + Iteration 6 Stage 6 산출 — graphicsLayer 가
        // inner Box 에 적용된 이후의 의미 정정). Iter 6 Stage 6 / Iter 13 Stage 3 산출 시점의
        // 호출 path 는 [ViewportManager.contentPixelToPageLocalEMU] 에 transformState 인자 없는
        // 시그니처를 사용했으나, 이는 default [TransformState.IDENTITY] 적용 → zoom 활성 시점에
        // inverse transform 미적용 → cursor placement / 손글씨 / ShapeDrawing 좌표 mismatch 의
        // 결함 path (H_GESTURE_1 — Iteration 14 Investigation 식별) 였다.
        //
        // Iteration 14 Stage 3 영역에서 본 R6 의미가 "outer Box 좌표 = screen space (zoomed) —
        // inverse transform 은 [ViewportManager.contentPixelToPageLocalEMU] 안에서 transformState
        // 인자 cascading 으로 적용" 으로 갱신되었다. 본 EditorCanvas 호출 site (하단 [EditorInputLayer])
        // 가 [transformState] state (Iter 5 Stage 1 + Iter 8 Stage 1 산출) 를 인자 cascading 하고,
        // [EditorInputLayer] 의 4 helper ([runTapPath] / [runStrokePath] / [runEraserPath] /
        // [runShapePath]) + [dispatchTapAtContentPixel] 시그니처에 transformState 인자가 추가되어
        // 6 호출 site 의 [ViewportManager.contentPixelToPageLocalEMU] 호출이 inverse transform
        // 을 매 호출마다 정확히 적용 — H_GESTURE_1 PASS 정합 회복.
        //
        // ## Iteration 16 Stage 1 — graphicsLayer translation 결선 갱신 (Pre-144 forward 의미론 회복)
        //
        // ### 결함 영역 — RC-PAN-OFFSET-MISMATCH (Iter 6~15 누적 잠복)
        //
        // Iteration 5 Stage 1 graphicsLayer 도입 시점 (Pre-144 Canvas API path → Compose
        // graphicsLayer path 전환) 에 translation 결선이 단순 `-transformState.offsetX` /
        // `-transformState.offsetY` 로 결정되었다. 그러나 Compose graphicsLayer 의 translation
        // 단위 (screen pixel) 와 [TransformState.offsetX] / [TransformState.offsetY] 단위 (content
        // pixel — Pre-144 Canvas API path 의미) 는 **서로 다르다**.
        //
        // - [TransformState] forward (R6 정합 — [ViewportManager.contentPixelToScreenPixel]):
        //     `screenX = (contentX - offsetX) * scale`
        //     `screenY = (contentY - offsetY) * scale`
        //
        // - 결함 path (Iter 5 Stage 1 ~ Iter 15 Stage Z) graphicsLayer forward (translation 단위
        //   불일치):
        //     `screenX = contentX * scale + (-offsetX)         = contentX * scale - offsetX`
        //     `screenY = contentY * scale + (-offsetY)         = contentY * scale - offsetY`
        //
        // - mismatch 정량: `offsetX * (1 - 1/scale)` (zoom = 1 시 0 정합 / zoom ≠ 1 시 발산).
        //   이는 Iter 6 Stage 5 / Iter 8 Stage 1 / Iter 14 Stage 3 의 panning + zooming 영역에서
        //   visual placement 가 [ViewportManager] forward 와 어긋나는 RC-PAN-OFFSET-MISMATCH
        //   결함의 root cause 다 (Iter 16 Investigation Worklog `093505` D_ITER16-1 = D 식별).
        //
        // ### Iter 16 Stage 1 fix — 단순 곱 `-offsetX * scale` (D_ITER16-2 = C + UDQ_ITER16-2 = A)
        //
        // graphicsLayer translation 결선 본문 2 라인을 `-offsetX * scale` / `-offsetY * scale` 로
        // 갱신 → Pre-144 Canvas API forward 의미론 회복:
        //     `screenX = contentX * scale + (-offsetX * scale) = (contentX - offsetX) * scale`
        //     `screenY = contentY * scale + (-offsetY * scale) = (contentY - offsetY) * scale`
        //   → [TransformState] forward 와 100% 일치 (R6 정합 회복).
        //
        // ### 적용 영역 — graphicsLayer 결선 본문만 (D_ITER16-5 = B)
        //
        // 본 fix 는 graphicsLayer translation 결선 본문 2 라인만 갱신한다. [TransformState] 본문
        // (R_ITER16-1) / [ViewportManager] 본문 (R_ITER16-2) / [EditorInputLayer] 본문
        // (R_ITER16-3) / inner Box graphicsLayer 묶음 placement (R_ITER16-4) 는 모두 변경 0.
        //
        // ### scale 0 영역 division by zero 무영향 (R_ITER16-8 정합)
        //
        // 본 fix 는 **단순 곱** (`offset * scale`) — division 부재 → scale = 0 시점에도 0 곱 결과
        // 가 well-defined. ViewportManager.contentPixelToPageLocalEMU 의 inverse path 의 scale
        // lower bound 정합 (Iter 8 Stage 1 산출 — `MIN_SCALE` clamp) 은 본 fix 영역 외 → 보존.
        //
        // ### 후속 영역 — Iter 17+ (P1 deferred — D_ITER16-3 = α)
        //
        // RC-ORIGIN-PIVOT-IGNORED (TransformOrigin pivot 적용 시 forward 결선의 추가 pivot 정정
        // 영역 — Investigation `093505` D_ITER16-1 = D 의 P1 영역) 은 본 Iter 16 Stage 1 fix 의
        // 영역 외 → Iter 17+ 후속 분배.
        // ============================================================================
        // DOCUNOTE-158 Iteration 21 Stage 1 — visibleWidth/Height (content pixel, scale 반영).
        //   UDQ_ITER21-1 = A 정합 — transformState.scale 의존, 매 frame 산출. MIN_SCALE
        //   (0.25) clamp invariant 보장 (UDQ_ITER21-4 = B — 안전망 0).
        val clampedScale = transformState.scale.coerceIn(
            TransformState.MIN_SCALE,
            TransformState.MAX_SCALE
        )
        val visibleWidthPx = viewportSize.width.toFloat() / clampedScale
        val visibleHeightPx = viewportSize.height.toFloat() / clampedScale

        // DOCUNOTE-158 Iteration 21 Stage 1 — padded inner Box size (D_ITER21-1 = C+D).
        //   inner Box size = (cumulativeWidth + 2 * visibleWidth) × (cumulativeHeight +
        //   2 * visibleHeight) — Pre-144 viewport-padding 시각 cover 영역 (RC-UPWARD fix).
        val paddedInnerWidthPx = cumulativeContentWidthPx + 2f * visibleWidthPx
        val paddedInnerHeightPx = cumulativeContentHeightPx + 2f * visibleHeightPx

        // ============================================================================
        // DOCUNOTE-158 Iteration 22 Stage 1 — path A (Modifier.requiredSize +
        //   graphicsLayer 보정 항 폐기 + nativeCanvas.translate 폐기 + sub-Box 폐기) 단일 통합
        //   (D_ITER22-1 = A + D_ITER22-8 = A + UDQ_ITER22-1 = A 정합).
        //
        // ## Iter 21 Stage 1 효과 0 root cause — D_ITER22-1 = A (Compose Modifier order)
        //
        // Iter 21 Stage 1 의 inner Box modifier `Modifier.width(paddedW.toDp()).height(
        // paddedH.toDp())` 는 부모 [outer Box] (viewportSize 영역 onSizeChanged 측정) 의
        // Constraints 안에서 clamp 된다 — Compose Layout 측정 path: 부모 Constraints (0..viewportW)
        // 가 자식 modifier 의 `width()` 에 합쳐져 `coerceIn(0, viewportW)` 적용 → 자식 inner Box
        // 의 실 layout size 는 `min(paddedW, viewportW) ≈ viewportW` 로 viewport 영역으로 clamp.
        // 결과: paddedSize 가 `width()/.height()` modifier path 로 표현되었음에도 viewport 영역
        // (= cumulativeContentSize 와 거의 동일) 으로 축소 → padded 영역이 무효 (Iter 21 Stage 1
        // 의 RC-UPWARD fix 효과 0 — Iter 22 Investigation `224809` §6 정량 검증).
        //
        // ## path A — Modifier.requiredSize 적용 (UDQ_ITER22-1 = A 정합)
        //
        // [androidx.compose.foundation.layout.requiredSize] 는 부모 Constraints 를 무시
        // (override) 하고 자식의 desired size 를 강제 layout size 로 보장한다. Compose 공식
        // 문서 인용 (Iter 22 Planning §3.4):
        //   > "Apply `Modifier.requiredSize` to force a composable to a specific size,
        //    overriding any constraints imposed by its parent."
        // → inner Box 의 실 layout size = (paddedW, paddedH) 보장 (D_ITER22-1 = A root cause
        // 차단). 부모 Constraints clamp 영역 → 무효.
        //
        // ## graphicsLayer translation 보정 항 폐기 (D_ITER22-8 = A — Iter 16 Stage 1 정합 회복)
        //
        // Iter 21 Stage 1 의 `(-offsetX - visibleW) * scale` / `(-offsetY - visibleH) * scale`
        // 보정 항은 padded inner Box (0,0) 이 padded 영역 top-left 위치 (= content origin 보다
        // (visibleW, visibleH) 만큼 좌상단) 로 이동된 영역 정합 보정이었다. 그러나 사용자 의도
        // 는 "padded 영역의 viewport-padding" 자체이며, padded 영역 안 inner Box (0,0) 위치는
        // 시각 placement 영향이 없다 (graphicsLayer translation 이 흡수) — Iter 22 Investigation
        // §6 / Iter 22 Planning §3.5 정량 검증.
        //
        // 본 path A 영역에서 보정 항 폐기 + nativeCanvas.translate 폐기 + sub-Box 폐기로 inner
        // Box (0, 0) = content origin 정합 직접 회복 (Iter 16 Stage 1 산출 정합).
        //
        // ## TransformOrigin (0f, 0f) — Iter 18 Stage 1 산출 보존
        //
        // Iter 18 Stage 1 (`69df9c5`) 의 `TransformOrigin(0f, 0f)` 명시는 본 Iter 22 Stage 1
        // 영역에서 변경 0 (R_ITER22-9 정합) — pinch zoom centroid 의 newOffset 산식이 단독 적용.
        //
        // ## Iter 21 Stage 1 KDoc § 보존 (UDQ_ITER22-4 = A)
        //
        // Iter 21 Stage 1 의 KDoc § (line 1022-1057 영역 폐기 전) 는 본 Iter 22 Stage 1 영역에서
        // 폐기되며, 본 Iter 22 § 가 path A 정합 본문을 명시한다 (역사적 추적은 Investigation /
        // Planning Worklog 영역 보존 — `224809` / `230211` Wiki commit `8e702f4` / `d779d25`).
        // ============================================================================
        Box(
            modifier = Modifier
                .requiredSize(
                    width = with(density) { paddedInnerWidthPx.toDp() },
                    height = with(density) { paddedInnerHeightPx.toDp() }
                )
                .graphicsLayer(
                    scaleX = transformState.scale,
                    scaleY = transformState.scale,
                    // DOCUNOTE-158 Iteration 16 Stage 1 — Pre-144 forward 의미론 회복
                    //   (RC-PAN-OFFSET-MISMATCH fix). 상단 KDoc "Iteration 16 Stage 1" 영역 참조.
                    //
                    // DOCUNOTE-158 Iteration 22 Stage 1 — visibleSize 보정 항 폐기 (D_ITER22-8 = A)
                    //   Iter 21 Stage 1 산출의 `(-offsetX - visibleW) * scale` 보정 항 폐기 →
                    //   Iter 16 Stage 1 의 단순 곱 `-offsetX * scale` 본문 직접 회복. inner Box
                    //   size 는 [Modifier.requiredSize] (path A) 로 padded (cumulativeSize +
                    //   2 * visibleSize) 보장 — 부모 Constraints clamp 영역 차단 — 시각 cover
                    //   영역 (RC-UPWARD fix) 직접 보장. inner Box (0, 0) 이 content origin 정합
                    //   되며 추가 보정 항 부재.
                    translationX = -transformState.offsetX * transformState.scale,
                    translationY = -transformState.offsetY * transformState.scale,
                    // DOCUNOTE-158 Iteration 18 Stage 1 — Pre-144 (`dced842`) 정합 회복
                    //   (D_ITER18-2 = β + UDQ_ITER18-1 = B 정합). pinch zoom centroid 의도는
                    //   [TransformState.zoom] newOffset 산식이 단독 적용 (pivot=(0,0) 가정 정합).
                    //   본 Iter 22 Stage 1 영역에서 변경 0 (R_ITER22-9 정합).
                    transformOrigin = TransformOrigin(0f, 0f)
                )
        ) {
            // DOCUNOTE-158 Iteration 6 Stage 6 — Canvas 의 graphicsLayer 제거 (D_ITER6-5 = A 정합).
            //   기존 (Iter 5 Stage 1 ~ Iter 6 Stage 5) 의 안 Canvas modifier 의 graphicsLayer 는
            //   본 Stage 6 영역에서 inner Box modifier 로 이동되었다. 안 Canvas 는 inner Box 의
            //   영역 전체를 차지 ([androidx.compose.foundation.layout.fillMaxSize]) — inner Box
            //   의 width / height 가 명시 (paddedInnerWidthPx / paddedInnerHeightPx — Iter 22
            //   Stage 1 [Modifier.requiredSize] path A 산출).
            //
            //   RenderingPipeline.renderViewport 시그니처 변경 0 (D_ITER5-1 = A 정합 보존) —
            //   Compose graphicsLayer 가 transform 영역 전담 → renderViewport / renderPage
            //   매체 무관 단일 진입점 보존 (PDF Export / Thumbnail 호환성 보존).
            //
            // # DOCUNOTE-158 Iteration 22 Stage 1 — nativeCanvas.translate 폐기 (D_ITER22-8 = A)
            //
            // Iter 21 Stage 1 의 `nativeCanvas.translate(visibleWidthPx, visibleHeightPx)` (+
            // save/restore wrapper) 는 padded inner Box (0,0) ↔ content origin 의 (visibleW,
            // visibleH) 차이를 보정하기 위한 영역이었다. Iter 22 Stage 1 path A (D_ITER22-1 = A
            // + D_ITER22-8 = A) 에서 [Modifier.requiredSize] 로 padded layout size 보장 +
            // graphicsLayer translation 보정 항 폐기 + content-anchored sub-Box 폐기 후 inner
            // Box (0, 0) = content origin 정합 직접 회복 → nativeCanvas 추가 translate 불필요.
            // save/restore 영역도 폐기 (R_ITER22-7 정합 — 단일 frame 전용 영역).
            Canvas(
                modifier = Modifier.fillMaxSize()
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
            // DOCUNOTE-158 Iteration 22 Stage 1 — content-anchored sub-Box 폐기
            //   (D_ITER22-8 = A 정합 — Iter 21 Stage 1 산출 폐기).
            //
            // Iter 21 Stage 1 의 `Box(Modifier.offset(visibleW, visibleH).size(cumulativeW,
            // cumulativeH))` content-anchored sub-Box 영역은 padded inner Box (0,0) ↔ content
            // origin 의 (visibleW, visibleH) 차이를 자식 Layer ([CursorLayer] / [InkPreviewLayer]
            // / [ShapeLayer] / [ImageLayer]) 좌표에 정합시키는 영역이었다. Iter 22 Stage 1
            // path A (D_ITER22-1 = A) 에서 [Modifier.requiredSize] 로 padded layout size 보장 +
            // graphicsLayer translation 보정 항 폐기 + nativeCanvas.translate 폐기 후 inner Box
            // (0, 0) = content origin 정합 직접 회복 → sub-Box wrapping 불필요.
            //
            // 자식 Layer (CursorLayer / InkPreviewLayer / ShapeLayer / ImageLayer) 본문 영역
            // 변경 0 (R_ITER22-2 정합) — `pageViewport.pageTopContentPx + page-local pixel`
            // 좌표 그리기 본문 보존. 본 path A 의 inner Box (0,0) = content origin 정합 직접
            // 회복으로 자식 Layer 의 [Modifier.fillMaxSize] 영역이 padded inner Box 전체를
            // 차지하나, 그리기 좌표가 content-pixel 정합이며 padded 영역 밖 (visibleW, visibleH)
            // 1 viewport-worth 의 빈 padding 영역은 시각 영향 0 (content 본문 외부 영역).
            // ============================================================================
            // DOCUNOTE-158 Iteration 6 Stage 6 — inner Box 안 시각 Layer 묶음 (D_ITER6-5 = A).
            //   InputMode 별 시각 Layer (CursorLayer / InkPreviewLayer) 가 inner Box 의 자식으로
            //   placement 된다 → graphicsLayer transform 영역 안 → zoom + pan 시 page 따라감
            //   (F5 fix). pointerInput Layer (TapToMoveCursorLayer / InkInputLayer) 는 inner
            //   Box 외부 (outer Box 직접 자식) 에 placement → unzoomed input space 보존
            //   (R1 + R6 정합).
            //
            // DOCUNOTE-158 Iteration 11 Stage 1 — InkPreviewLayer always-on mount (RC-F2A fix —
            //   D_ITER11-1 = A + UDQ_ITER11-1 = B 권장 정합).
            //   기존 (Iter 6 Stage 6 ~ Iter 10 Stage Y) 의 inner `when (inputMode)` 분기 안
            //   `is InputMode.HandwritingInput ->` 영역의 InkPreviewLayer mount 본문은 폐기되었다.
            //   InputMode = TextInput 영구 시점에 InkPreviewLayer 가 mount 0 이라 stylus 입력
            //   시점에 startLiveStroke / continueLiveStroke 가 dispatch 되어도 시각 Layer 가
            //   존재하지 않아 drawLine 표시 불가 (RC-F2A 회귀 — Iter 9 의 EditorInputLayer
            //   always-on path 와 sibling 결선 부재). 본 Iter 11 Stage 1 영역에서 InkPreviewLayer
            //   mount 가 inner Box 자식의 inputMode 결합 분기 외 always-on placement 로 이동되어
            //   (graphicsLayer transform 영역 안 sibling — UDQ_ITER11-1 = B 정합) inputMode 무관
            //   영구 mount 보장. Iter 5 Stage 5 산출의 `liveStrokePoints.isEmpty()` early return
            //   (InkPreviewLayer.kt:160) 가 보존되어 사용자 입력 0 시 시각 영향 0 (R_ITER11-1
            //   정합). zoom + pan 시 inner Box graphicsLayer transform 따라감 (R_ITER11-8 정합 —
            //   F5 fix 보존). Iter 10 Stage Y 의 InkPreviewLayer 시그니처 변경 0 — caller 만
            //   placement 변경.
            when (inputMode) {
                is InputMode.TextInput -> {
                    // CursorLayer (UDQ_ITER5-3 = A — Iteration 5 Stage 3 산출 보존).
                    //   LayoutEngine.resolveCaretPosition → page-local EMU rect → content space
                    //   pixel 변환 → blinking caret 표시. 본 Stage 6 영역에서 inner Box 자식으로
                    //   이동 → graphicsLayer transform 영역 안 → zoom 시 caret 도 page 따라감.
                    //   defensive guard — cursor / layoutEngine 모두 non-null 인 경우에만 진입.
                    //
                    //   DOCUNOTE-158 Iteration 13 Stage 2 — Pre-144 zIndex ordering (UDQ_ITER13-3
                    //   = B 정합). CursorLayer 는 Z=3 — ShapeLayer (Z=2.5) / ImageLayer (Z=2.7)
                    //   위에 paint 되어 caret 이 도형 / 이미지 핸들 위에 표시되는 자연 정합.
                    if (cursor != null && layoutEngine != null) {
                        CursorLayer(
                            cursor = cursor,
                            document = document,
                            layoutEngine = layoutEngine,
                            pageViewports = viewportPages,
                            dpi = dpi,
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(3f)
                        )
                    }
                }
                is InputMode.HandwritingInput -> {
                    // DOCUNOTE-158 Iteration 11 Stage 1 — InkPreviewLayer mount 본문 폐기
                    //   (D_ITER11-1 = A 정합). HandwritingInput 분기 안 시각 Layer 영역은
                    //   비어있으나, 본 분기 path 는 inputMode SSoT 기준의 시각 Layer placement
                    //   확장점 (예: HandwritingInput 전용 helper overlay) 보존을 위해 유지된다.
                    //   InkPreviewLayer 의 always-on mount 는 본 inner `when (inputMode)` 블록
                    //   직후에 inner Box sibling 으로 placement (UDQ_ITER11-1 = B 정합).
                    //   caret 비표시 — TextInput branch 의 CursorLayer 진입 차단으로 자연 정합.
                }
                is InputMode.ShapeDrawing -> {
                    // DOCUNOTE-158 Iteration 13 Stage 2 — ShapeDrawing 분기 placeholder 보존.
                    //   ShapeLayer (Z=2.5) 의 always-on placement 는 본 inner `when (inputMode)`
                    //   블록 직후 inner Box sibling 으로 이동되었다 (D_ITER13-3 = α + UDQ_ITER13-3
                    //   = B 정합 — Shape + Image 통합 + Pre-144 zIndex ordering). ShapeDrawing
                    //   InputMode 진입 시 ShapeLayer 의 liveShapeState 가 non-null 이 되어 자연
                    //   preview 활성화 (StateFlow SSoT — InputMode 결합 분기 부재).
                }
            }

            // DOCUNOTE-158 Iteration 11 Stage 1 — InkPreviewLayer always-on placement
            //   (D_ITER11-1 = A + UDQ_ITER11-1 = B + UDQ_ITER11-5 = A 정합).
            //
            //   InputMode 결합 분기 외 inner Box 자식 sibling 으로 placement (Iter 9 Stage 2 의
            //   EditorInputLayer always-on path — outer Box 자식 — 와 정합 sibling). 본 영역은
            //   inner Box graphicsLayer transform 영역 안 (Iter 6 Stage 6 산출 묶음 보존) →
            //   zoom + pan 시 preview stroke 도 page 따라감 (R_ITER11-8 정합 — F5 fix 보존).
            //
            //   책임 — "live stroke preview 시각화" (SRP). InputMode (UI 모드) 와 분리 —
            //   stylus 입력 = "항상 손글씨" 의미 정합 (사용자 의도 — Iteration 11 Investigation
            //   §2.2 RC-F2A 영역). HandwritingViewModel.liveStrokePoints StateFlow 를 collect →
            //   PenType 분기 시각화 (PEN / PRESSURE_PEN / HIGHLIGHTER → drawLine, ERASER →
            //   drawCircle cursor — Iter 10 Stage X 산출 본문 보존, UDQ_ITER11-5 = A 정합).
            //
            //   시각 무영향 보장 — Iter 5 Stage 5 산출의 `liveStrokePoints.isEmpty()` early return
            //   (InkPreviewLayer.kt:160) 보존 → 사용자 입력 0 시 drawLine / drawCircle 호출 0 →
            //   InputMode = TextInput 영구 시점에도 시각 영향 0 (R_ITER11-1 정합).
            //
            //   defensive guard — handwritingViewModel / cursor 모두 non-null 인 경우에만 진입
            //   (Iter 10 Stage Y 산출 보존). penConfig cascading 도 Iter 7 Stage 4 hoist chain
            //   path (D_ITER7-3 = A) 보존.
            //
            //   Iter 10 Stage Y 의 InkPreviewLayer 시그니처 변경 0 — caller 만 placement 이동.
            if (handwritingViewModel != null && cursor != null) {
                InkPreviewLayer(
                    handwritingViewModel = handwritingViewModel,
                    pageViewports = viewportPages,
                    targetPageId = cursor.pageId,
                    dpi = dpi,
                    penConfig = penConfig,
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2f)
                )
            }

            // ============================================================================
            // DOCUNOTE-158 Iteration 13 Stage 2 — ShapeLayer always-on placement
            //   (RC-SHAPE-3 + D_ITER13-3 = α + UDQ_ITER13-3 = B 정합 — Pre-144 zIndex ordering
            //   Z=2.5).
            //
            // ## 책임 — 도형 live preview + selected handles 시각화 (SRP)
            //
            // [ShapeLayer] 본문 (Iter 1 Stage 1 placeholder + Iter 13 Investigation 영역의 Domain
            // Model + sub-renderer + ShapeViewModel 도메인 본문 v2 마이그레이션 완료 산출 보존)
            // 은 [ShapeViewModel.liveShapeState] (도형 그리기 중 실시간 preview) +
            // [ShapeViewModel.selectedShapeElement] (선택된 도형의 편집 핸들) 를 [collectAsState]
            // 로 수집 후 [ShapeRenderer.renderLiveShape] / [ShapeRenderer.renderHandles] 로
            // delegating. InputMode 결합 분기 부재 — StateFlow non-null 시 자연 시각화
            // (InputMode = ShapeDrawing 진입 시 liveShapeState 활성, 다른 InputMode 에서도
            // selectedShapeElement 핸들 표시는 보존 — 사용자 선택 상태 SSoT 정합).
            //
            // ## graphicsLayer transform 영역 안 placement (R_ITER13-3 정합)
            //
            // 본 [ShapeLayer] 는 inner Box (graphicsLayer 적용) 의 자식 → zoom + pan 시 도형
            // preview / 핸들 도 page 따라감 (Iter 6 Stage 6 산출 sibling 정합 — F5 fix 보존).
            // [ShapeLayer] 의 [transformState] 인자에는 [TransformState.IDENTITY] 명시 전달 →
            // [com.starpiece.docunote.presentation.rendering.util.CanvasTransformHelper.withViewportTransform]
            // 의 isIdentity 분기로 자체 Canvas Transform short-circuit (no-op) → graphicsLayer
            // 의 transform 만 적용 (이중 적용 차단 — R_NEW 정합).
            //
            // ## defensive guard — shapeViewModel + shapeRenderer 모두 non-null 진입
            //
            // 두 인자 모두 non-null 인 경우에만 [ShapeLayer] 진입 — Preview / 테스트 호출자가
            // 인자 생략 시 본 Layer 진입 0 (다른 ViewModel 인자와 동일 정책). [ShapeLayer] 본문의
            // null-check (`if (liveShapeState != null)` / `if (selectedShapeElement != null)`,
            // ShapeLayer.kt:86 / kt:115) 로 두 StateFlow 가 모두 null 인 경우에 시각 영향 0.
            // ============================================================================
            if (shapeViewModel != null && shapeRenderer != null) {
                val liveShapeState by shapeViewModel.liveShapeState.collectAsState()
                val selectedShapeElement by shapeViewModel.selectedShapeElement.collectAsState()
                ShapeLayer(
                    liveShapeState = liveShapeState,
                    selectedShapeElement = selectedShapeElement,
                    shapeRenderer = shapeRenderer,
                    transformState = TransformState.IDENTITY,
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2.5f)
                )
            }

            // ============================================================================
            // DOCUNOTE-158 Iteration 13 Stage 2 — ImageLayer always-on placement
            //   (RC-IMAGE-4 + D_ITER13-3 = α + UDQ_ITER13-3 = B 정합 — Pre-144 zIndex ordering
            //   Z=2.7).
            //
            // ## 책임 — 선택된 이미지의 편집 핸들 시각화 (SRP)
            //
            // [ImageLayer] 본문 (Iter 1 Stage 1 placeholder + Iter 13 Investigation 영역의 Domain
            // Model + sub-renderer + ImageViewModel 도메인 본문 v2 마이그레이션 완료 산출 보존)
            // 은 [ImageViewModel.selectedImageElement] (선택된 이미지의 편집 핸들) 를
            // [collectAsState] 로 수집 후 [ImageRenderer.renderHandles] 로 delegating.
            // 이미지 본문 자체 (image bitmap) 의 렌더링은 [RenderingPipeline.renderViewport]
            // path 가 담당 (Canvas Z=0~2 영역) — 본 Layer 는 편집 핸들 만 책임.
            //
            // ## ShapeLayer 와의 차이 (도메인 모듈 정합)
            //
            // [ImageLayer] 는 [ShapeLayer.liveShapeState] sibling 인자 부재 — 이미지는 SAF picker
            // 에서 즉시 삽입 path (Stage 1 산출 산출 정합) 이며 그리기 과정 부재. 따라서
            // [ImageViewModel] 에는 liveImageState StateFlow 부재 — selectedImageElement 만
            // 처리.
            //
            // ## graphicsLayer transform 영역 안 placement (R_ITER13-3 정합)
            //
            // 본 [ImageLayer] 는 inner Box (graphicsLayer 적용) 의 자식 → zoom + pan 시 이미지
            // 핸들 도 page 따라감 (Iter 6 Stage 6 산출 sibling 정합 — F5 fix 보존). [ImageLayer]
            // 의 [transformState] 인자에는 [TransformState.IDENTITY] 명시 전달 → 자체 Canvas
            // Transform short-circuit (no-op) → graphicsLayer 의 transform 만 적용 (이중 적용
            // 차단 — R_NEW 정합).
            //
            // ## defensive guard — imageViewModel + imageRenderer 모두 non-null 진입
            //
            // 두 인자 모두 non-null 인 경우에만 [ImageLayer] 진입. [ImageLayer] 본문의 null-check
            // (`if (selectedImageElement != null)`, ImageLayer.kt:82) 로 StateFlow 가 null 인
            // 경우에 시각 영향 0.
            // ============================================================================
            if (imageViewModel != null && imageRenderer != null) {
                val selectedImageElement by imageViewModel.selectedImageElement.collectAsState()
                ImageLayer(
                    selectedImageElement = selectedImageElement,
                    imageRenderer = imageRenderer,
                    transformState = TransformState.IDENTITY,
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2.7f)
                )
            }
            // DOCUNOTE-158 Iteration 22 Stage 1 — content-anchored sub-Box 폐기 (D_ITER22-8 = A).
            //   Iter 21 Stage 1 산출의 sub-Box closing brace 영역은 본 Iter 22 Stage 1 path A
            //   에서 폐기되었다. 자식 Layer (CursorLayer / InkPreviewLayer / ShapeLayer /
            //   ImageLayer) 가 inner Box 직접 자식 placement (R_ITER22-2 정합).
        }

        // ============================================================================
        // DOCUNOTE-158 Iteration 6 Stage 6 — outer pointerInput Layer 영역 (D_ITER6-5 = A +
        //   UDQ_ITER6-11 = A 정합).
        //
        // ## 책임 — 입력 Layer 영역 (unzoomed input space)
        //
        // 본 영역의 Layer (TapToMoveCursorLayer + InkInputLayer) 는 outer [Box] 의 직접 자식
        // 으로 placement 된다 → graphicsLayer 외부 → pointer event 좌표가 unzoomed content
        // space pixel 보존 (R1 정합). [ViewportManager.contentPixelToPageLocalEMU] 의 기존 호출
        // path (transformState 인자 없는 시그니처, Iter 4 Stage 3 산출 보존) 가 자연 정합 →
        // 본 Stage 6 영역에서 호출 본문 변경 0 (R6 정합 — UDQ_ITER6-11 = A — 결선 정합 검증만).
        //
        // ## layerWidthHeightModifier — outer Layer 적용 보존
        //
        // Iteration 5 Stage 6 Hotfix + Iteration 6 Stage 5 의 layerWidthHeightModifier
        // (cumulativeContentWidthPx / cumulativeContentHeightPx) 는 본 outer Layer 에 적용 보존
        // (page 영역만 입력 받음 — toolbar 영역 외에서 pointer event consume 0).
        // ============================================================================
        val layerWidthHeightModifier = Modifier
            .width(with(density) { cumulativeContentWidthPx.toDp() })
            .height(with(density) { cumulativeContentHeightPx.toDp() })

        // ============================================================================
        // DOCUNOTE-158 Iteration 9 Stage 2 — 단일 EditorInputLayer always-on mount
        //   (D_ITER9-2 = ε + UDQ_ITER9-3 = A + UDQ_ITER9-4 = A 정합).
        //
        // ## 책임 — Iter 4~8 산출 흡수 단일 입력 Layer
        //
        // 본 영역의 [EditorInputLayer] 는 Iteration 9 Stage 1 신설 산출 (Iter 4 Stage 3 +
        // Iter 5 Stage 5 + Iter 6 Stage 4 + Iter 7 Stage 4 + Iter 8 Stage 2 의 [InkInputLayer]
        // 본문 + Iter 5 Stage 3 + Iter 6 Stage 3 + Iter 7 Stage 2 의 [TapToMoveCursorLayer]
        // 본문 흡수) 의 호출 site 다. 단일 [pointerInput] modifier + 단일 [awaitEachGesture]
        // body 안에서 [firstDown.type] + [inputMode] 의 inner when 분기로 routing 결정 →
        // sub-area A2-1 Z-order 충돌 (동일 PointerType.Touch + fingerAsPenEnabled=true 입력에
        // 대해 두 Layer 가 동시 dispatch 받던 Iter 8 trade-off) 가 제거된다.
        //
        // ## 기존 두 Layer 호출 site 폐기 (Stage 2 영역)
        //
        // Iteration 6 Stage 4 산출의 [InkInputLayer] always-on 호출 site (`if (... != null)
        // { InkInputLayer(...) }`) + Iteration 5 Stage 3 산출의 outer `when (inputMode)` 분기
        // 안 [TapToMoveCursorLayer] 호출 site 는 본 Stage 2 영역에서 폐기되었다 (UDQ_ITER9-3 = A
        // — 두 Layer 자체의 폐기는 Stage 3 영역으로 분리). 두 Layer 의 책임은 모두 본
        // [EditorInputLayer] 단일 mount 가 흡수한다.
        //
        // ## when (inputMode) 분기 폐기 (UDQ_ITER9-4 = A)
        //
        // Iteration 4 Stage 2 산출의 outer `when (inputMode)` 분기 path (TextInput /
        // HandwritingInput / ShapeDrawing 별 outer pointerInput Layer instantiation) 는 본
        // Stage 2 영역에서 폐기되었다. [EditorInputLayer] 안 awaitEachGesture body 의
        // when (firstDown.type) + when (inputMode) inner 분기가 routing 결정 SSoT 이며, caller
        // 인 [EditorCanvas] 는 [inputMode] 인자 cascading 만 수행한다 (Stage 1 Composable KDoc
        // §UDQ_ITER9-4 정합). 본 outer 영역은 항상 단일 [EditorInputLayer] mount.
        //
        // ## inner Box 안 시각 Layer 분기 보존 (Iter 6 Stage 6 산출)
        //
        // 본 outer 영역의 `when (inputMode)` 분기는 폐기되었으나, inner Box (graphicsLayer
        // transform 영역 안) 의 `when (inputMode)` 분기 — TextInput → [CursorLayer] /
        // HandwritingInput → [InkPreviewLayer] — 는 시각 Layer placement 책임 이며 본 Stage 2
        // 영역의 변경 대상이 아니다. Iteration 6 Stage 6 산출 (D_ITER6-5 = A) 그대로 보존.
        //
        // ## defensive guard 보존 (Iter 6 Stage 4 산출)
        //
        // [EditorInputLayer] 의 시그니처는 [HandwritingViewModel] / [Cursor] / [EditorViewModel]
        // 을 non-null 로 요구한다 (Stage 1 Composable 시그니처 정합). caller 인 [EditorCanvas]
        // 는 세 인자가 모두 non-null 인 경우에만 [EditorInputLayer] 진입 — Preview / 테스트
        // 호출자가 인자 생략 시 본 Layer 진입 0 (Iter 6 Stage 4 산출 보존).
        //
        // ## layerWidthHeightModifier 정합 (Iter 5 Stage 6 Hotfix + Iter 6 Stage 5 산출)
        //
        // 본 Stage 2 영역에서 [EditorInputLayer] 의 `modifier` 인자에 `layerWidthHeightModifier`
        // (cumulativeContentWidthPx / cumulativeContentHeightPx 의 width / height) 가 전달
        // 된다 → page 영역만 입력 받음 (toolbar 영역 외 pointer event consume 0). Iter 5 / Iter
        // 6 의 두 호출 site (InkInputLayer + TapToMoveCursorLayer) 가 동일 modifier 를 적용
        // 하던 정합이 단일 호출 site 로 통일된다 (DRY 정합).
        // ============================================================================
        if (handwritingViewModel != null && cursor != null && editorViewModel != null) {
            EditorInputLayer(
                document = document,
                cursor = cursor,
                inputMode = inputMode,
                fingerAsPenEnabled = fingerAsPenEnabled,
                penConfig = penConfig,
                handwritingViewModel = handwritingViewModel,
                editorViewModel = editorViewModel,
                viewportManager = viewportManager,
                // DOCUNOTE-158 Iteration 15 Stage 3 — D_ITER15-1 = B + UDQ_ITER15-3 = A 단순 lambda
                //   결선 (RC-GESTURE-TRANSFORM-PERSIST 잔여 잠금 해제).
                //
                //   ## 배경 (Iter 14 Stage 3 산출 한계)
                //
                //   Iter 14 Stage 3 시점에는 [EditorInputLayer] 시그니처가 `transformState:
                //   TransformState` 직접 인자였고, 본 호출 site 는 `transformState = transformState`
                //   로 cascading 했다. 그러나 [EditorInputLayer] 본문의 awaitEachGesture coroutine 이
                //   pointerInput 의 [Unit] key 위에서 단 1회 launch 되어 closure 로 1차 transformState
                //   snapshot 만 capture → 사용자가 zoom/pan 으로 transformState 를 갱신해도 coroutine
                //   안 [ViewportManager.contentPixelToPageLocalEMU] 의 transformState 인자는 stale
                //   IDENTITY 로 고착 (RC-GESTURE-TRANSFORM-PERSIST).
                //
                //   ## Stage 3 결선 (UDQ_ITER15-3 = A 단순 lambda)
                //
                //   Iter 15 Stage 1 (ViewportManager) + Stage 2 (EditorInputLayer) 산출에서 시그니처가
                //   `transformStateProvider: () -> TransformState` lambda 로 전환되었다. 본 Stage 3
                //   에서 호출 site 가 단순 lambda `{ transformState }` 로 결선 — Compose snapshot
                //   state ([transformState] 는 line 443 `mutableStateOf(...)` 의 delegated property)
                //   read 가 lambda body 안에서 평가되므로, awaitEachGesture coroutine 의 매
                //   transformStateProvider() invoke 시점마다 fresh transformState 가 산출 (closure
                //   stale capture 차단).
                //
                //   ## 단순 lambda 선택 (UDQ_ITER15-3 = A vs B/C)
                //
                //   Option A (단순 lambda) — recomposition 시 매번 새 Function0 인스턴스 생성을 허용
                //   하되 Compose snapshot state read 의미론이 정합 (read inside lambda = read at
                //   invoke time). Option B (rememberUpdatedState) / C (remember by ref) 는 stable
                //   reference 를 강제하지만, EditorInputLayer 시그니처가 [Unit] pointerInput key 를
                //   유지하는 이상 lambda identity 변경이 awaitEachGesture self-cancel 을 유발하지
                //   않으므로 (Stage 2 KDoc 명시), 추가 wrapping 의 효용 0 (KISS / YAGNI 정합).
                transformStateProvider = { transformState },
                // DOCUNOTE-158 Iteration 18 Stage 1 — transformOriginFractionXProvider/Y lambda
                //   결선 폐기 (D_ITER18-2 = β + D_ITER18-5 = A + UDQ_ITER18-2 = A 정합).
                //
                //   ## 폐기 사유 — RC-ITER18-DOUBLE-PIVOTING 차단
                //
                //   Iter 17 Stage 4 산출의 lambda cascading
                //   (`transformOriginFractionXProvider = { transformOriginFraction.x }` /
                //   `transformOriginFractionYProvider = { transformOriginFraction.y }`) 은
                //   inverse path 가 forward (graphicsLayer.transformOrigin) 의 동적 centroid
                //   pivot 정정과 정합되도록 결선되었다. 그러나 forward 본문 자체가
                //   [TransformState.zoom] newOffset 산식 (pivot=(0,0) 가정 위 도출) 와 mismatch
                //   — RC-ITER18-DOUBLE-PIVOTING (Iter 18 Investigation `08194b0` P0).
                //
                //   본 Stage 1 영역에서 graphicsLayer.transformOrigin = (0, 0) 명시 회복 (line
                //   791-794 영역, UDQ_ITER18-1 = B) 후 inverse path 의 lambda cascading 도
                //   영역 자체 폐기 → ViewportManager / EditorInputLayer 의 default `{ 0f }`
                //   path 자연 회귀.
                //
                //   ## Iter 17 Stage 1~3 산출 보존 (R_ITER18-3 정합)
                //
                //   Iter 17 Stage 1 ([TransformState.screenToContent] — `transformOriginX = 0f`
                //   default) / Stage 2 ([com.starpiece.docunote.presentation.rendering.
                //   ViewportManager.contentPixelToPageLocalEMU] — `transformOriginFractionXProvider
                //   = { 0f }` default) / Stage 3 ([EditorInputLayer] — 4 helper + 6 호출 site
                //   cascading, 모두 default `{ 0f }`) 산출의 시그니처 + 본문은 변경 0 — 본
                //   호출 site 의 인자 명시 폐기 후 default path 자연 활용.
                //
                //   ## 자연 회귀 path (R_ITER18-3 / R_ITER18-4 정합)
                //
                //   본 호출 site 의 `transformOriginFractionXProvider` / `transformOriginFractionYProvider`
                //   인자 명시 폐기 → EditorInputLayer 의 default `{ 0f }` 자연 호출 →
                //   ViewportManager.contentPixelToPageLocalEMU 의 default `{ 0f }` 호출 →
                //   `transformOriginX = 0f * cumulativeContentWidthPx = 0f` →
                //   TransformState.screenToContent 의 default `transformOriginX = 0f` path →
                //   inverse 본문 = `(screen - 0 * (1 - scale)) / scale + offset = screen /
                //   scale + offset` (Pre-144 정합).
                //
                //   forward (graphicsLayer.transformOrigin = (0, 0)) ↔ inverse (default 0 path)
                //   가 모두 pivot=(0,0) 가정 위 → base mismatch risk 0 (SSoT-3 자연 정합).
                dpi = dpi,
                onTapDispatched = onTapDispatched,
                // DOCUNOTE-158 Iteration 13 Stage 3 — RC-SHAPE-4 + UDQ_ITER13-4 = A 정합.
                //   EditorScreen 에서 hoist 된 [ShapeViewModel] 인스턴스 (Stage 1 산출) 를 본
                //   호출 site 로 cascading. EditorInputLayer 본문 안 [InputMode.ShapeDrawing] 분기
                //   진입 시점에 [runShapePath] 가 본 인자를 활용하여 startDrawing / updateDrawing /
                //   commitShape dispatch. nullable — Preview / 테스트 호출자가 인자 생략 시 본
                //   인자 자연 null 전파 → EditorInputLayer 의 ShapeDrawing 분기 진입 0 (defensive
                //   guard, 다른 ViewModel 인자와 동일 정책).
                shapeViewModel = shapeViewModel,
                modifier = layerWidthHeightModifier
            )
        }
    }
}
