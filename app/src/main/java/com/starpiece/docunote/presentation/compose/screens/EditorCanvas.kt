package com.starpiece.docunote.presentation.compose.screens

import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tracing.trace
import com.starpiece.docunote.domain.common.tracing.TraceSectionNames
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.R
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.application.viewmodel.LiveShapeState
import com.starpiece.docunote.application.viewmodel.PlacementGhost
import com.starpiece.docunote.application.viewmodel.RevealRequest
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.application.viewmodel.ViewportHoldRequest
import com.starpiece.docunote.application.viewmodel.element.ContextMenuRequest
import com.starpiece.docunote.application.viewmodel.element.ElementControllerSet
import com.starpiece.docunote.application.viewmodel.element.ElementTransformMode
import com.starpiece.docunote.application.viewmodel.text.TextContextMenuRequest
import com.starpiece.docunote.domain.common.logging.identityHex
import com.starpiece.docunote.domain.document.OverlayReorder
import com.starpiece.docunote.domain.document.body.BodyUnavailableException
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.body.MemoryBodyStore
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.findOwnerPageId
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.isMoveCursorCoordinateUnresolvable
import com.starpiece.docunote.domain.editor.orderSelectionByDocumentPosition
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.DpiConstants
import com.starpiece.docunote.domain.layout.GraphicsLayerSpec
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.ViewportHoldAnchor
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.domain.preferences.DefaultPageFlowAxisPolicy
import com.starpiece.docunote.presentation.compose.components.ModeHintBanner
import com.starpiece.docunote.presentation.compose.screens.layers.ImageLayer
import com.starpiece.docunote.presentation.compose.screens.layers.ImagePlacementDimLayer
import com.starpiece.docunote.presentation.compose.screens.layers.ImagePlacementGhostLayer
import com.starpiece.docunote.presentation.compose.screens.layers.PLACEMENT_DIM_ALPHA
import com.starpiece.docunote.presentation.compose.screens.layers.PageChromeLayer
import com.starpiece.docunote.presentation.compose.screens.layers.visiblePageRectsContentPx
import com.starpiece.docunote.presentation.compose.screens.layers.ShapeLayer
import com.starpiece.docunote.presentation.compose.screens.components.SelectedElementContextMenu
import com.starpiece.docunote.presentation.compose.screens.components.TextContextMenu
import com.starpiece.docunote.presentation.compose.screens.layers.ComposingUnderlineLayer
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayer
import com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer
import com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer
import com.starpiece.docunote.presentation.compose.screens.layers.LocalUptimeClock
import com.starpiece.docunote.presentation.compose.screens.layers.RevealHighlight
import com.starpiece.docunote.presentation.compose.screens.layers.RevealHighlightLayer
import com.starpiece.docunote.presentation.compose.screens.layers.SelectionHandleLayer
import com.starpiece.docunote.presentation.compose.screens.layers.SelectionLayer
import com.starpiece.docunote.presentation.compose.screens.model.ElementHandleMetrics
import com.starpiece.docunote.presentation.compose.screens.model.PageAnchoredRect
import com.starpiece.docunote.presentation.compose.screens.model.SelectedElementMenuAction
import com.starpiece.docunote.presentation.compose.screens.model.SelectionHandleAnchors
import com.starpiece.docunote.presentation.compose.screens.model.TEXT_CONTEXT_MENU_HANDLE_CLEARANCE_DP
import com.starpiece.docunote.presentation.compose.screens.model.TextContextMenuAction
import com.starpiece.docunote.presentation.compose.screens.model.selectedElementMenuAnchors
import com.starpiece.docunote.presentation.compose.screens.model.selectionHandleAnchors
import com.starpiece.docunote.presentation.compose.screens.model.toOverlayReorder
import com.starpiece.docunote.presentation.compose.screens.model.textContextMenuAnchors
import com.starpiece.docunote.presentation.compose.toolbar.DocumentColorSnapshot
import com.starpiece.docunote.presentation.compose.util.drawInvalidationIsolation
import com.starpiece.docunote.presentation.compose.util.withMainResume
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.layout.ViewportPivot
import com.starpiece.docunote.presentation.layout.screenLengthToPageLocalEmu
import com.starpiece.docunote.presentation.image.cache.ScreenOriginalBitmaps
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.originalBitmapRetentionKeys
import com.starpiece.docunote.presentation.rendering.retentionBand
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.rendering.captureTextViewportAnchor
import com.starpiece.docunote.presentation.rendering.resolveTextViewportAnchor
import com.starpiece.docunote.presentation.rendering.ViewportCalculator
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Editor 의 Compose Canvas — [RenderingPipeline] 단일 entry 결선 + [ViewportCalculator] 가시
 * 영역 산출 + Box(viewport) / outer pointerInput Layer / inner Box(graphicsLayer 묶음,
 * viewport-padding cover) / Canvas(content) 분리 + content-anchored sub-Box (자식 Layer 좌표 정합) +
 * [InputMode] 별 시각 Layer 분기 + 단일 [EditorInputLayer] always-on mount.
 *
 * # 책임
 *
 * Editor 화면의 메인 렌더링 영역으로서, 다음을 책임진다:
 *
 * 1. **outer Box (viewport) — viewport pixel size SSoT + viewport clip 면.** 외곽 [Box] 는
 *    `.onSizeChanged` 로 viewport pixel size 를 측정하고, `.clipToBounds()` 로 viewport clip 면을
 *    소유한다 — 캔버스 콘텐츠는 이 viewport rect 를 넘어 렌더되지 않는다. pan / zoom gesture 흡수는
 *    outer Box 가 보유하지 않는다 —
 *    viewport 변형은 단일 [EditorInputLayer] 펌프가 합류 지점(1-finger Touch pan + 2-finger pinch
 *    zoom + pan)으로 수집해 `onViewportTransform` 콜백으로 본 Composable 의 [TransformState] 를
 *    갱신한다. page scroll 은 [TransformState] (zoom + pan) 단독 SSoT — `verticalScroll` 등 경쟁
 *    path 부재.
 *
 * 2. **inner Box (graphicsLayer 묶음, viewport-padding cover) — 시각 Layer 영역.** outer Box 의
 *    자식으로 inner [Box] 가 placement 되며, 다음 modifier chain 적용:
 *    - padded size 고정 크기 측정(layout 블록 — `requiredSize` 와 같은 동작을 layout 단계에서 읽는다, 부모
 *      Constraints clamp 차단). padded size = `cumulativeContentSize + 2 * visibleSize`
 *      (좌상/우하 각 1 viewport-worth 시각 cover — viewport top/left 가 content origin 위/좌측
 *      으로 panning 가능한 영역에서 underdraw 차단).
 *    - 블록형 [androidx.compose.ui.graphics.graphicsLayer] 로 [TransformState.scale] /
 *      [TransformState.offsetX] / [TransformState.offsetY] 가 GPU layer 수준 합성(layer 속성 갱신 단계에서 읽는다 —
 *      pan · pinch 프레임이 이 Composable 을 다시 구성하지 않는다). translation
 *      산식 = `((-offsetX - visibleW) * scale, (-offsetY - visibleH) * scale)` — padded inner
 *      Box (0, 0) 이 viewport `(-visibleW * scale, -visibleH * scale)` 에 위치되어, padded 안
 *      `(visibleW, visibleH)` 위치 (= content origin) 이 viewport (0, 0) 에 정합 (offsetX/Y = 0
 *      시점). [TransformOrigin] 은 viewport 중앙 screen point (Px = viewportW/2, Py =
 *      viewportH/2) 의 layer-local fraction (Px/paddedW, Py/paddedH) 으로 고정 — scale-불변
 *      중앙 정합 (forward `screen = (c − offset)·scale + Px·(1 − scale)`, Y 동형). pinch zoom
 *      centroid 보정은 viewportCascade 의 pivot = centroid − Px / − Py 가 담당하고,
 *      [TransformState.zoom] 은 origin-relative pivot 순수 계약 (domain) 을 유지한다.
 *    - inner Box 의 자식으로 안 [Canvas] — content-anchored sub-Box 와 같은 content origin 배치
 *      (`배치(visibleW, visibleH) · size(노드 예산 절사 cumulativeW, cumulativeH)`) 라 Canvas (0, 0) =
 *      content origin 이고, [RenderingPipeline.renderViewport] 의 content-pixel 좌표
 *      (`canvas.translate(o.x, o.y)`, 각 page 의 [PageViewport.pageOriginContentPx]) 가 원점 이동 없이
 *      자연 정합. 노드 크기와 그리기 본문이 배율과 무관하므로 pinch 는 배치 offset 만 바꾸고 본문을
 *      다시 기록하지 않는다.
 *    - inner Box 의 자식으로 content-anchored sub-Box (modifier = 같은 content origin 배치
 *      `배치(visibleW, visibleH) · size(cumulativeW, cumulativeH)`) — sub-Box origin = inner
 *      Box (visibleW, visibleH) = content origin, sub-Box size = (cumulativeW, cumulativeH).
 *      sub-Box 의 자식 시각 Layer ([CursorLayer] / [InkPreviewLayer] / [ShapeLayer] /
 *      [ImageLayer]) 의 fillMaxSize Layer (0, 0) = content origin → page-local pixel +
 *      page 원점(x·y) 좌표 그리기 본문 자연 정합.
 *
 * 3. **outer pointerInput Layer — unzoomed input space, viewport 변형 단일 합류.** outer Box 의
 *    직접 자식으로 단일 [EditorInputLayer] 가 always-on placement (graphicsLayer 외부 → pointer
 *    event 좌표 = screen space, zoomed). [EditorInputLayer] 의 단일 펌프가 순수 제스처 엔진 판정에
 *    따라 손글씨 / 도형 / 텍스트 tap / element 조작 / viewport 변형으로 routing 한다. viewport 변형
 *    (1-finger Touch pan + 2-finger pinch zoom + pan)은 `onViewportTransform` 콜백으로 본 Composable
 *    의 [TransformState] 를 갱신한다. 좌표 inverse 는
 *    [InputCoordinateResolver.contentPixelToPageLocalEMU] 의 transformState 인자 cascading 으로 처리.
 *    자신의 [androidx.compose.foundation.layout.fillMaxSize] 그대로 outer Box(viewport) 전체를
 *    hit-test 한다 — content 영역으로 좁히는 별도 치수 modifier 는 두지 않는다.
 *    이미지 배치 모드([ImageViewModel.pendingPlacement] non-null)인 동안은 outer Box 의 마지막 자식으로
 *    안내 배너([ModeHintBanner] — 문구 + 취소)가 상단 중앙에 내용 크기로 뜬다 — 입력 계층보다
 *    위라 배너 영역의 터치는 배너가 받고, graphicsLayer 밖이라 zoom · pan 과 무관하게 제자리다.
 *
 * 4. **가시 page 산출** ([ViewportCalculator.getPageViewports]) — scroll state +
 *    [TransformState] + viewport pixel size 인자 → 가시 [PageViewport] list 산출 →
 *    [RenderingPipeline.renderViewport] 위임 (page-level culling).
 *
 * 5. **cumulative content size 산출** ([ViewportCalculator.computeCumulativeContentHeightPx] +
 *    `computeCumulativeContentWidthPx`) — 모든 page width / height 누적 → padded size + content
 *    origin 배치(안 Canvas · content-anchored sub-Box) size 의 인자 source (원값). 좌표·pan·입력·컬링은
 *    이 원값을 그대로 소비하고, 노드 치수(안 Canvas · 두 sub-Box)만 [ContentCanvasNodeExtentBudget] 으로
 *    절사한 파생값을 바인딩한다 —
 *    Compose `Constraints` 가 표현 가능한 값으로 노드 layout 을 한정하는 조치이며 절사 발동
 *    구간에서도 그리기·입력은 원값 좌표로 그대로 도달한다.
 *
 * 6. **viewport 변형 (1-finger Touch pan + 2-finger pinch zoom + pan) — [EditorInputLayer] 합류.**
 *    pan / zoom gesture 의 수집·판정은 단일 [EditorInputLayer] 펌프가 담당한다. 펌프가 산출한
 *    cascade([TransformState.zoom] → [TransformState.pan] → [ViewportCalculator.constrainTransform])
 *    결과를 `onViewportTransform` 콜백으로 받아 본 Composable 의 [TransformState] 를 갱신하고
 *    동시에 사용자 조작 가드(`userHasTransformed = true`)를 set 한다(gesture write 단일 합류점 —
 *    이후 split-view 재measure 시 center 재적용 차단). constrainTransform invariant: scale clamp
 *    (MIN_SCALE = 0.25 ~ MAX_SCALE = 4.0) + 축별 pan boundary clamp — 축 역할마다 규칙이 다르다:
 *    주축은 화면 중앙이 문서 주축 범위 안(배율 무관 — page 가장자리가 화면 중앙까지), 교차축은
 *    문서가 끝단 여유까지 화면에 들면 중앙 고정, 아니면 끝단 여유만큼 회색이 보이는 데까지 pan. 상세
 *    산식은 [com.starpiece.docunote.presentation.rendering.ViewportManagerImpl.constrainTransform] 위임.
 *    이 gesture cascade 는 [ViewportCalculator.constrainTransform] 의 유일한 호출 경로가 아니다 —
 *    문서·viewport 기하 변화(문서 축소 등) 시 본 Composable 이 별도 재-clamp write effect 로
 *    같은 메서드를 **직접** 호출한다 (clamp 재적용 자체는 사용자 조작 여부와 무관). 예외는 문서
 *    교차축 최대 길이가 바뀐 사용자 변형 상태(`userHasTransformed = true`) 한 가지로, 그때는 교차축
 *    중심축 보정을 먼저 더하는 [ViewportCalculator.constrainTransformKeepingCenterAxis] 를 대신
 *    호출한다 — `userHasTransformed` 는 그 보정의 발화 게이트([ContentWidthReclampDecision])로만 읽힌다.
 *    페이지 배열 축 전환([pageFlowAxis] 변경)은 별도 writer 가 적용 축과 변환을 한 snapshot 에서 함께
 *    바꾼다(화면 중앙 지점 · 배율 유지 — [ViewportCalculator.computeAnchorCenteredTransform]).
 *
 * 7. **InputMode 별 시각 Layer 분기 + always-on placement.** sub-Box 안 시각 Layer:
 *
 *    | zIndex | Layer | 책임 | 진입 조건 |
 *    |:------:|-------|------|----------|
 *    | Z<0 | [PageChromeLayer] (inner Box 첫 자식 — content Canvas 앞) | 페이지 그림자 · 테두리 — 페이지를 캔버스 배경과 구분하는 화면 전용 표시 | 항상 |
 *    | Z=0~2 | [Canvas] (RenderingPipeline.renderViewport) | 용지 + text + handwriting + shape + image 본문 | 항상 |
 *    | Z=2 | [InkPreviewLayer] | live stroke preview (PenType 분기) + ERASER 시각 커서 | always-on (handwritingViewModel non-null) |
 *    | Z=2.5 | [ShapeLayer] | liveShapeState preview + selected handles | always-on (shapeViewModel + shapeRenderer non-null) |
 *    | Z=2.7 | [ImageLayer] | selected image handles | always-on (imageViewModel + imageRenderer non-null) |
 *    | Z=2.71 | [ImagePlacementDimLayer] | 이미지 배치 모드의 페이지 바깥 dim (가시 페이지 사각형을 뚫음 — 바깥 사각형은 문서 누적 치수 + viewport 여유에서 직접 잡아 노드 치수 예산 절사와 무관) | 배치 모드([ImageViewModel.pendingPlacement] non-null) + imageRenderer non-null |
 *    | Z=2.72 | [ImagePlacementGhostLayer] | 배치 고스트 — 지금 놓으면 들어갈 이미지를 고스트 페이지 원점에 반투명으로 | 배치 모드 + imageRenderer non-null (고스트가 있을 때만 draw) |
 *    | Z=2.75 | [RevealHighlightLayer] | Undo/Redo 되돌림 지점 일시 강조 (채움 + 페이드) | always-on (강조 대상 없으면 draw 0 — InputMode 무관) |
 *    | Z=2.8 | [SelectionLayer] | 선택 하이라이트 | InputMode = TextInput + 비어있지 않은 selection fragment |
 *    | Z=2.9 | [com.starpiece.docunote.presentation.compose.screens.layers.SelectionHandleLayer] | 선택 핸들(양 끝 물방울) | InputMode = TextInput + 비어있지 않은 selection fragment(세션 무관) |
 *    | Z=2.95 | [ComposingUnderlineLayer] | 조합 구간 표지 — IME 가 아직 확정하지 않은 글자의 줄 박스 아래 끝에 caret 과 같은 색 · 두께의 밑줄 | InputMode = TextInput + 비어있지 않은 조합 구간 fragment |
 *    | Z=3 | [CursorLayer] | text caret | InputMode = TextInput + cursor + layoutEngine non-null + selection fragment 없음 + IME 세션 활성 |
 *
 *    [ShapeLayer] / [ImageLayer] / [InkPreviewLayer] / [RevealHighlightLayer] 는 InputMode 결합
 *    분기 외 always-on placement — sub-Box (graphicsLayer 적용 inner Box 의 자식) 안 sibling →
 *    zoom + pan 시 page 따라감. 두 핸들 Layer 의 [transformState] 인자에 [TransformState.IDENTITY] 명시 →
 *    `withViewportTransform` isIdentity 분기로 자체 transform short-circuit (이중 적용 차단).
 *    [ImagePlacementDimLayer] / [ImagePlacementGhostLayer] 는 배치 모드인 동안만 합성하는 같은 sub-Box
 *    sibling 이다 — 배치 진입 정리가 선택을 해제하고 배치 중 누르기는 텍스트 선택 · caret 으로 가지 않는다.
 *
 *
 * # DPI 정합
 *
 * [RenderMediaContext.dpi] 는 [DpiConstants.densityToDpi]([LocalDensity.current].density) 로
 * 산출 — Compose 의 dp ↔ px 변환 단위와 정합 (mdpi 160 등식은 [DpiConstants] 에 귀속). 이 값은
 * **래스터** 변환 DPI 다 — 텍스트 줄바꿈 측정은 이 화면 density 와 무관한 정준 DPI
 * (`CanonicalLayoutDpi.DPI`, 72f 고정) 측정 풀이 이미 layout 산출에 반영한 결과를 그대로 그릴
 * 뿐이다.
 * [ViewportCalculator.computeCumulativeContentHeightPx] / `computeCumulativeContentWidthPx`
 * 호출 시 동일 dpi 명시 전달 — dpi SSoT 단일화.
 *
 * # zoom/pan invariant
 *
 * [TransformState.IDENTITY] (zoom = 1.0 / offset = 0) 가 초기값. scale invariant
 * ([TransformState.MIN_SCALE] = 0.25 ~ [TransformState.MAX_SCALE] = 4.0) 는 [TransformState.init]
 * 강제 + [ViewportCalculator.constrainTransform] 추가 안전망 — [EditorInputLayer] gesture cascade
 * (간접, 위 6항)와 본 Composable 의 재-clamp write effect(직접, 위 6항 참조) 양 경로로 호출된다.
 * pan boundary clamp 은 축 역할(주축 · 교차축)마다 규칙이 다르다 — 상세는 위 6항 참조.
 *
 * # Acceptance Criteria — gesture 처리 표
 *
 * 모든 gesture 는 단일 [EditorInputLayer] 펌프가 수집·판정한다. viewport 변형은 `onViewportTransform`
 * 콜백으로 본 Composable 의 [TransformState] 를 갱신한다.
 *
 * | gesture | PointerType | 처리 |
 * |---------|-------------|------|
 * | 1-finger drag | Touch | [EditorInputLayer] → `ViewportTransform`(factor=1f) → onViewportTransform (pre-gate 선차단 — 도형 도구 무장 중이면 도형 path, 손가락-펜 켬이면 손글씨 path. 손가락-펜 켬이라도 텍스트 선택 핸들 · 선택된 element 위 down 은 그 조작) |
 * | 1-finger drag | Eraser (지우개 끝 · 측면 버튼을 누른 스타일러스) | [EditorInputLayer] 지우개 path (pre-gate 선차단 — InputMode · 현재 도구 무관, 지우개 도구 설정) |
 * | 1-finger drag | Stylus | [EditorInputLayer] 손글씨 path (pre-gate 선차단 — 도형 도구 무장 중이면 도형 path) |
 * | 2-finger pinch | 세는 Touch 둘(스타일러스 · 지우개 입력이 눌린 동안은 제외, 손가락 그리기 중이면 시작 창 안) | [EditorInputLayer] → `ViewportTransform`(zoom + pan) → onViewportTransform |
 * | 2-finger drag | 세는 Touch 둘(위와 같음) | [EditorInputLayer] → `ViewportTransform`(pan) → onViewportTransform |
 * | 1-finger tap | Touch | [EditorInputLayer] (TextInput → MoveCursor / element hit → 선택·조작 — pre-gate 선차단: 도형 도구 무장 중이면 도형 path. 손가락-펜 켬이면 손글씨 path 가 slop 이내 150 ms 이하 tap 을 판정해 잉크를 거두고 이 처리로 넘긴다) |
 * | 1-finger tap | Eraser | [EditorInputLayer] 지우개 path (InputMode 무관, pre-gate 선차단) |
 * | 1-finger tap | Stylus | [EditorInputLayer] 손글씨 path (pre-gate 선차단 — 도형 도구 무장 중이면 도형 path) |
 * | 1-pointer 누르기 · 끌기 · 떼기 (이미지 배치 모드) | 무관 | [EditorInputLayer] 배치 고스트 끌기 → 떼면 배치 확정 (지우개 입력 · 손글씨 · Mouse pre-gate 우회 — [ImageViewModel.updatePlacementGhost] · [ImageViewModel.commitPlacement] 에 호출 시점의 편집 세대 layoutEngine 을 넘긴다) |
 *
 * # 좌표 정합 매트릭스
 *
 * | 영역 | 좌표 의미 |
 * |------|----------|
 * | outer Box | viewport pixel size (screen space) + viewport clip 면 |
 * | outer pointerInput Layer | screen space (zoomed) — inverse 는 [InputCoordinateResolver.contentPixelToPageLocalEMU] 안 transformState 인자 cascading 으로 처리 |
 * | inner Box graphicsLayer translation | `((-offsetX - visibleW) * scale, (-offsetY - visibleH) * scale)` — content origin (= padded 안 (visibleW, visibleH)) 이 viewport (0, 0) 정합 (offsetX/Y = 0 시점) |
 * | 안 Canvas | content-anchored sub-Box 와 같은 `배치(visibleW, visibleH) · size(cumulativeW, cumulativeH)` — Canvas (0, 0) = content origin → [RenderingPipeline.renderViewport] 의 content-pixel 좌표 자연 정합(그리기 본문은 원점을 옮기지 않는다) |
 * | content-anchored sub-Box | `배치(visibleW, visibleH) · size(cumulativeW, cumulativeH)` — sub-Box origin = content origin, 자식 시각 Layer 의 fillMaxSize Layer (0, 0) = content origin |
 *
 * # ShapeLayer / ImageLayer 의 transformState = IDENTITY (graphicsLayer 중복 적용 방지)
 *
 * [ShapeLayer] / [ImageLayer] 본문은
 * [com.starpiece.docunote.presentation.rendering.util.CanvasTransformHelper.withViewportTransform]
 * 으로 자체 Canvas Transform 을 적용한다. inner Box (graphicsLayer 적용) 안 sibling placement
 * 이므로, 두 Layer 의 [TransformState] 인자에 [TransformState.IDENTITY] 명시 전달 →
 * `withViewportTransform` 의 `isIdentity()` 분기로 자체 transform short-circuit (no-op) →
 * graphicsLayer 의 transform 만 적용 (이중 적용 차단).
 *
 * @param document 렌더링 대상 [Document] ([com.starpiece.docunote.application.viewmodel.EditorViewModel.document]
 *   StateFlow 로부터 collect 된 값).
 * @param inputMode 현재 [InputMode] (EditorScreen 의 hoist state). sub-Box 안 시각 Layer 분기
 *   (TextInput → [CursorLayer]) + outer pointerInput Layer 의 [EditorInputLayer] 안 routing
 *   결정에 사용.
 * @param imeSessionActive IME 세션 활성 축 (EditorScreen 의 hoist state, invisible
 *   BasicTextField `readOnly` 와 동일 SSoT 를 공유). caret 게이트의 입력 — false 면 [CursorLayer]
 *   가 미마운트된다 (선택 하이라이트 [SelectionLayer] 는 이 축과 무관 — 세션 비활성 중에도 진행
 *   중인 선택은 그대로 보인다). 같은 값이 `rememberUpdatedState` 를 거쳐 [EditorInputLayer] 의
 *   `imeSessionActiveProvider` 로도 내려가 재개 tap 판정([EditorCommand.MoveCursor] 의
 *   `resumesEditing = !active`)의 원천이기도 하다. default `true` — 호출자가 세션 축을 갖지 않는
 *   단독 호스팅(테스트 등)에서는 caret 이 오늘과 동일하게 표시되고 모든 tap 이 통상 이동이다.
 * @param renderingPipeline 매체 무관 단일 진입점 ([com.starpiece.docunote.di.EditorDependencies.renderingPipeline]).
 * @param viewportCalculatorFor 페이지 배열 축 → 가시 영역 산출 + transform clamp + cumulative content
 *   size 산출 책임 접근자([com.starpiece.docunote.di.EditorDependencies.viewportCalculatorFor]). 본문은
 *   적용 축(아래 [pageFlowAxis] 의 전환 프로토콜이 갱신하는 상태)으로 한 인스턴스를 얻어 stateless
 *   overload([ViewportCalculator.getPageViewports] / [ViewportCalculator.constrainTransform] /
 *   [ViewportCalculator.computeCumulativeContentHeightPx] / `computeCumulativeContentWidthPx`)로 쓴다 —
 *   Compose unidirectional data flow 정합. [ViewportCalculator.constrainTransform] 은 [EditorInputLayer]
 *   로의 cascading(간접) 뿐 아니라 본 Composable 의 재-clamp write effect 로도 직접 호출된다.
 * @param inputCoordinateResolverFor 페이지 배열 축 → content-pixel ↔ page-local EMU 변환 책임 접근자
 *   ([com.starpiece.docunote.di.EditorDependencies.inputCoordinateResolverFor]). 적용 축의 인스턴스를
 *   쓴다.
 * @param pageFlowAxis 호스트가 정한 유효 페이지 배열 축(상하 · 좌우). 값이 바뀌면 전환 프로토콜이 화면
 *   중앙이 가리키던 page 위 지점을 새 배치에서도 화면 중앙에 두고 배율을 유지한 채(옛 축 인스턴스로
 *   캡처 → 새 축 인스턴스의 [ViewportCalculator.computeAnchorCenteredTransform]) 적용 축과 변환을 한
 *   snapshot 에서 함께 바꾼다 — "새 축 + 옛 변환" 프레임이 없다. 전환은 문서 편집이 아니며(명령 ·
 *   Undo · 자동 저장 무관) 점프와 같은 사용자 변형 래치를 세운다. 문서가 바뀌면 적용 축은 이 값으로
 *   다시 시작한다. 기본값은 [DefaultPageFlowAxisPolicy.INITIAL].
 * @param positionCalculator [PositionCalculator] 인스턴스. [CursorLayer] 의 caret EMU →
 *   content space pixel 변환 위임의 SSoT 이자, [InkPreviewLayer] 의 ERASER 시각 커서 중심 변환
 *   ([PositionCalculator.documentToScreenPixel]) + 그 커서 반경의 dpi 권위
 *   ([PositionCalculator.getDPI]) SSoT — 두 Layer 모두 실사용한다.
 *   [com.starpiece.docunote.di.EditorDependencies.positionCalculator] 가 caller (EditorScreen)
 *   를 통해 cascading.
 * @param layoutEngine [LayoutEngine] 인스턴스. 본문 상단에서 단일 산출점으로 hoist 되는
 *   caret 위치([LayoutEngine.resolveCaretPosition])의 질의 대상 — 모드 무관 상시 산출이며 그
 *   결과를 TextInput branch 의 [CursorLayer] 가 인자로 소비한다. nullable — null 시 caret 미해상
 *   → [CursorLayer] 진입 0 (defensive guard).
 * @param handwritingViewModel 손글씨 입력 + live preview SSoT
 *   ([HandwritingViewModel.liveStroke] / [HandwritingViewModel.eraserCursor] StateFlow).
 *   nullable — null 시 [InkPreviewLayer] 진입 0 + [EditorInputLayer] 의 stylus dispatch path
 *   진입 0.
 * @param cursor 현재 [com.starpiece.docunote.domain.editor.Cursor]. [CursorLayer] 의 caret 표시
 *   + [EditorInputLayer] 호스팅 게이트 source (owner 결정에는 무관 — stroke owner 는
 *   [HandwritingViewModel.liveStroke] 의 first-hit band 각인이 단일 SSoT). nullable — null 시
 *   [CursorLayer] + [EditorInputLayer] 진입 0. [InkPreviewLayer] 는 `handwritingViewModel` 만으로
 *   게이트되어 cursor 와 무관하게 진입한다.
 * @param editorViewModel [com.starpiece.docunote.application.viewmodel.EditorViewModel].
 *   [EditorInputLayer] 의 dispatch 인자이자 렌더 매체 문맥의 원본 조회([EditorViewModel.bodies]). nullable — null 시
 *   [EditorInputLayer] 진입 0, 원본 없는 빈 저장소로 그린다(획 · 이미지는 LOD).
 * @param onTapDispatched tap 후 세션 활성화 · IME 표시 폴백 · buffer reset callback (호출자가
 *   세션 활성 · SoftwareKeyboardController.show(폴백) · TextFieldValue reset 수행 — focus
 *   요청은 호스트의 세션 활성 전이 결선(`imeSessionActive` 키 [LaunchedEffect])이 담당).
 *   default `{}` — 호출자 생략 시 세션 활성화 0.
 * @param onTapOutsidePage 페이지 사각형 밖 tap 통지 callback ([EditorInputLayer] 의
 *   `dispatchTapAtContentPixel` 이 문서 주축 범위 밖이거나 주축으로는 페이지 안이나 교차축 회색일 때 호출,
 *   `onTapDispatched` 와 상호배타). 마크 래핑 없이 그대로 하향 전달 — 이 콜백은 커서를 옮기지
 *   않으므로 추종([caretFollowKey]) 대상이 아니다. default `{}` — 호출자 생략 시 통지 0.
 * @param fingerAsPenEnabled DrawTab Switch toggle state. [EditorInputLayer] 안 PointerType.Touch
 *   처리 분기에 cascading — 켜져 있으면 손가락이 잉크이되 짧은 tap · 정지 long-press · 텍스트 선택 핸들 ·
 *   선택된 element 조작은 손가락 조작으로 돌아간다. default `false`.
 * @param penConfig 현재 [PenConfig] (PenType + 색상 + baseWidth). [EditorInputLayer] 의
 *   stroke dispatch + [InkPreviewLayer] 의 시각화에 cascading. default [PenConfig.default].
 * @param eraserTipConfig 지우개 입력(스타일러스 지우개 끝 · 측면 버튼을 누른 스타일러스)의 지우개 설정(지금 지우개를 고르면 적용될 크기 · 필압 반영) —
 *   [EditorInputLayer] 로 내려간다. default 는 기본 지우개 설정(입력 계층을 띄우지 않는 미리보기 · 테스트 호스트용).
 * @param shapeViewModel [ShapeViewModel] 인스턴스. [ShapeLayer] (Z=2.5) placement 인자.
 *   nullable + default null — null 시 [ShapeLayer] 진입 0.
 * @param imageViewModel [ImageViewModel] 인스턴스. [ImageLayer] (Z=2.7) placement 인자이자 이미지 배치
 *   모드 결선의 원천 — [ImageViewModel.pendingPlacement] 가 non-null 인 동안 안내 배너 · 페이지 바깥 dim ·
 *   배치 고스트([ImageViewModel.placementGhost])를 합성하고, 입력
 *   계층의 배치 인자(진입 provider · 고스트 갱신 · 고스트 거둠 · 확정 콜백)를 이 ViewModel 에 잇는다.
 *   nullable + default null — null 시 [ImageLayer] 진입 0 · 배치 모드 결선 0.
 * @param elementControllers element 조작 controller 묶음 + hit 판정 단일 권위
 *   ([com.starpiece.docunote.application.viewmodel.element.ElementControllerSet]). 입력 레이어가
 *   type-무관 단일 진입점으로 사용한다. nullable + default null — null 시 element 선택·변형 경로 비활성.
 * @param selectedElementContextMenuRequest EditorScreen 이 single-collect 한 선택 element context
 *   menu 통합 신호 (대상 element id 만 전달 — 기하 무포함). non-null + id 가 선택 element SSoT
 *   ([ShapeViewModel.selectedShapeElement] / [ImageViewModel.selectedImageElement] 의 collect State)와 대조 일치 시
 *   그 element 의 bounds + transform 에서 anchor 를 산출해 [SelectedElementContextMenu] Popup 을 표시한다 — 대조 ·
 *   산출은 [SelectedElementContextMenuHost] 스코프 안에서 한다. null 이거나 id 불일치(stale)
 *   시 메뉴 미표시.
 * @param selectedElementMenuActions context menu 에 노출할 액션 목록. EditorScreen 이 활성 신호의
 *   element type 에 따라 구성한다 (이미지 = 자르기 + 순서 4항목 + 삭제, 도형 = 순서 4항목 + 삭제).
 * @param isSelectedElementActionEnabled context menu 항목별 실행 가능 여부 술어 — [SelectedElementContextMenu]
 *   로 그대로 전달된다. 순서 4항목은 대상이 그 방향의 겹침 층 경계(맨 위/맨 아래)에 있거나 조작
 *   중(자르기 세션 포함)이면 흐리게 표시 + 탭 무시로 처분하는 정책의 근원 술어를 EditorScreen 이
 *   내려보낸다. 자르기 · 삭제는 항상 활성.
 *   default 는 전 항목 활성.
 * @param onSelectedElementDelete context menu 삭제 액션 hub callback. EditorScreen 의 삭제
 *   dispatch hub 로 위임 (event up, dispatch 직접 호출 금지).
 * @param onSelectedElementCrop context menu 자르기 액션 hub callback. EditorScreen 의 crop 진입
 *   hub 로 위임 (이미지 crop 편집 진입 보조 경로).
 * @param onSelectedElementReorder context menu 순서 조정 액션 hub callback ([OverlayReorder] 전달).
 *   EditorScreen 의 순서 조정 dispatch hub 로 위임 (event up, dispatch 직접 호출 금지).
 * @param onSelectedElementDismiss context menu 비-삭제 닫기 (외부 tap 등) hub callback.
 *   EditorScreen 의 닫기 hub 로 위임.
 * @param selection 현재 텍스트 selection (nullable — null/[Selection.isCollapsed] 시 하이라이트·
 *   메뉴 anchor 산출 0). 본 Composable 이 화면 [layoutEngine] 으로 selection fragment 를 질의하는
 *   유일 입력 식별자다 — ViewModel 파생 기하를 두지 않는다.
 * @param composingRange IME 가 아직 확정하지 않은 글자(조합 중인 글자)의 모델 범위 — 커서 문단의
 *   `[커서 − N, 커서)`. null 이면 조합 구간 표지([ComposingUnderlineLayer])를 그리지 않는다. 본
 *   Composable 이 [selection] 과 같은 질의(화면 [layoutEngine] 의 `resolveSelectionBounds`)로 그 범위의
 *   줄 사각형을 hoist 해 레이어에 넘긴다. 호출자(EditorScreen)가 IME coordinator 의 조합 범위 판정으로
 *   채운다. default null — 결선하지 않는 호출부(테스트 등)에서는 표지가 없다.
 * @param textContextMenuRequest 텍스트 context menu 표시 신호 — 화면 hub 가 파생한 **렌더용** 값이다.
 *   [TextContextMenuRequest.Selection] 이면 selection fragment 전체를, [TextContextMenuRequest.Caret]
 *   이면 [cursor] 위치의 caret rect 를 anchor 로 [TextContextMenu] Popup 을 표시한다. null 이면
 *   미표시 — 선택 element context menu 신호가 떠 있는 동안 hub 가 이 값을 null 로 하향하므로, 그때
 *   [textContextMenuActions] 는 비어 있지 않을 수 있다(정상). 표출 판정은 이 신호를 반드시 포함한다.
 * @param textContextMenuActions 텍스트 context menu 에 노출할 액션 목록. 빈 목록이면
 *   [textContextMenuRequest] 가 non-null 이어도 Popup 을 그리지 않는다.
 * @param isTextContextMenuActionEnabled 항목별 실행 가능 여부 술어 — [TextContextMenu] 로 그대로
 *   전달된다. 붙여넣기 가능한 텍스트 클립이 host 에 없을 때(host 술어 판정) 붙여넣기 항목을
 *   흐리게 표시 + tap 무시하는 정책의 근원 술어를 EditorScreen 이 내려보낸다. 전체 선택 항목은
 *   `EditorEngine.canSelectPageText` 유래 값으로 같은 처분(흐리게 표시 + tap 무시)을 받는다.
 *   default 는 전 항목 활성.
 * @param onTextContextMenuAction 텍스트 context menu 활성 항목 tap hub callback (event up, dispatch
 *   직접 호출 금지).
 * @param onTextContextMenuDismiss 텍스트 context menu 닫기 hub callback. 텍스트 메뉴는
 *   non-focusable + `dismissOnClickOutside = false` 라 밖 tap 으로는 이 콜백이 발화하지 않으며,
 *   발화 시에는 hub 가 `collapseSelectionIfActive()` 로 selection 과 메뉴를 함께 소거한다.
 * @param onTextSelectionDispatching [EditorInputLayer] 의 `TextLongPress`→`SelectWordAt` dispatch
 *   **직전** 호출되는 IME 동기 callback (composing 확정). default `{}`.
 * @param onTextSelectionDispatched 같은 dispatch **직후** 호출되는 IME 동기 callback (buffer
 *   reset). default `{}`.
 * @param pageJumpRequest 사이드바 등 외부에서 하향하는 페이지 전환 단발 요청 (null = 요청 없음).
 *   non-null 시 대상 페이지를 viewport 주축 중앙에 배치하고 교차축 위치 · 배율은 보존한다
 *   ([ViewportCalculator.computePageJumpTransform]). 그리고 [onPageJumpHandled] 로 소비를 통지한다 — transform 소유는 본 Composable 이 계속 보유한다
 *   (요청 State 하향 + 처리 콜백 상향 프로토콜, [selectedElementContextMenuRequest] 와 동형).
 * @param onPageJumpHandled [pageJumpRequest] 소비 완료 통지 callback. 호출자가 요청 state 를
 *   null 로 clear 하는 데 사용한다. default `{}`.
 * @param revealRequest Undo/Redo 복원이 산출한 되돌림 지점 단발 요청 (null = 요청 없음). non-null
 *   시 [resolveRevealGeometry] 로 기하를 해상해 [ViewportCalculator
 *   .computeBringIntoViewTransform] 으로 뷰포트를 옮기고, 해상된 영역을 [RevealHighlightLayer]
 *   가 채움 + 페이드로 일시 강조한다 — [pageJumpRequest] 와 같은 요청 State 하향 + 처리
 *   콜백 상향 프로토콜이나, 신호의 출처는 다르다([EditorViewModel.revealRequest] `StateFlow`).
 * @param onRevealHandled [revealRequest] 소비 완료 통지 callback. default `{}`.
 * @param viewportHoldRequest 페이지 명령(삭제 · LAYOUT 적용) 성공 직후의 화면 유지 단발 요청 (null =
 *   요청 없음, [EditorViewModel.viewportHoldRequest]). non-null 인 프레임에는 커서 추종을 건너뛰고(추종
 *   규칙 10), 앵커를 — 내용 기준 앵커가 지금 문서에서 해상되면 그 자리를, 아니면 page 앵커를 — 배율을
 *   유지한 채 화면 중앙에 둔다([ViewportCalculator.computeAnchorCenteredTransform]). 그리고
 *   [onViewportHoldHandled] 로 소진을 통지한다.
 * @param onViewportHoldHandled [viewportHoldRequest] 소비 완료 통지 callback. default `{}`.
 * @param onViewportAnchorProviderChanged 화면 유지 앵커 provider 등록 통지 — 컴포지션 진입 시
 *   provider 를, 이탈 시 null 을 한 번씩 넘긴다. provider 는 부를 때마다 지금 화면 중앙을 하이라이트
 *   페이지(뷰포트 중앙 페이지) 기준 page 앵커와 그 지점의 내용 기준 앵커로 캡처한다(측정 전 · 페이지
 *   미해상이면 null, [layoutEngine] 이 null 이거나 여백이면 내용 앵커 없이). 호출자(화면)가 페이지 명령
 *   dispatch 직전에 부른다. default `{}`.
 * @param onCurrentPageChanged 뷰포트 중앙점을 포함하는 페이지(주축 판정)가 바뀔 때만 발화하는 상향
 *   통지 callback (파생값 변화 기반 — pan 프레임마다 발화하지 않는다). default `{}`.
 * @param shapeRenderer [ShapeRenderer] 인스턴스 (renderLiveShape / renderHandles). nullable —
 *   null 시 [ShapeLayer] 진입 0.
 * @param imageRenderer [ImageRenderer] 인스턴스 (renderHandles · 배치 고스트 render). nullable — null 시
 *   [ImageLayer] · [ImagePlacementDimLayer] · [ImagePlacementGhostLayer] 진입 0.
 * @param screenOriginalBitmaps 화면 원본 이미지 비트맵의 준비 신호 · 보존 범위 · 준비 대기. 화면은 원본 비트맵을 그리기 밖
 *   작업자에서 디코드하므로, 준비 신호를 콘텐츠 Canvas · 선택 이미지 레이어 · 배치 고스트가 그리기 단계에서 읽어 LOD 를
 *   원본으로 다시 그린다. 보존 범위(가시 페이지의 이미지 + 화면을 주축 양쪽으로 넓힌 띠의 이미지)를 넘기고, 스포이드 그림은
 *   보이는 이미지의 원본 비트맵을 기다린 뒤 그린다. null(ViewModel 없는 합성 · 테스트)이면 셋 다 하지 않는다.
 * @param imeShrinkPx 호스트가 소프트 키보드 표출로 **추가로** 소비한 bottom px 를 되읽는 지연
 *   람다. `onSizeChanged` 콜백 안에서만 호출한다 — 그 프레임의 layout 과 같은 시점의 값을 읽어
 *   `centerBasisSize`(IME 이전 측정 높이)를 산출하기 위해서다. 초기 center(fit) 산식만 이
 *   기준 높이를 쓰고, 재-clamp·컬링·추종 여백 분모 등 나머지 소비처는 `viewportSize`(축소된
 *   유효 높이)를 그대로 쓴다. 기본값 `{ 0 }` 은 IME 를 인셋에 합류시키지 않는 호출부(테스트 등)
 *   에서 `centerBasisSize == viewportSize` 항등이라 초기 center 기준 높이가 유효 높이와 같다.
 * @param restoreAnchor 초기 배치의 목표점을 첫 페이지 중앙 대신 가리켜야 할 뷰포트 앵커(재열기
 *   복원). null 이면 fit-whole(첫 페이지 중앙) 그대로다. 초기 배치 writer 와 점프·추종·
 *   되돌림 세 곳의 기준값 분기가 모두 같은 값을 [ViewportCalculator.computeInitialTransform] 에
 *   넘긴다 — 앵커 유무를 호출부가 분기하지 않는다("초기 배치"는 한 함수). 기본값 `null` 은
 *   앵커를 넘기지 않는 호출부(테스트 등)의 초기 배치를 fit-whole 로 둔다.
 * @param onViewportAnchorCaptured 사용자가 뷰포트를 이탈할 때(`ON_PAUSE` · composition 이탈)의
 *   캡처 판정 결과 통지 — non-null 이면 그 지점을 기록하라는 뜻이고, null 이면 저장된 앵커를
 *   지우라는 뜻이다(무기록 판정은 아예 호출되지 않는다). 기본값 `{}` 은 결선하지 않는 호출부
 *   (테스트 등)에서 무해하다.
 * @param onDocumentColorSnapshotProviderChanged 색상 팔레트 스포이드용 그림 provider 등록 통지 —
 *   컴포지션 진입 시 provider 를, 이탈 시 null 을 한 번씩 넘긴다. provider 는 부를 때마다 지금 보이는
 *   페이지의 원본이 메모리에 오를 때까지 기다린 뒤(원본을 읽지 못하면 null) 지금의 viewport 로 효과 없는
 *   문서 그림과 고를 영역을 새로 만든다([captureDocumentColorSnapshot] — 기다린 뒤 main 스레드에서 그린다).
 *   기본값 `{}` 은 결선하지 않는 호출부(테스트 등)에서 무해하다.
 * @param modifier Compose [Modifier] (호출자가 [androidx.compose.foundation.layout.RowScope.weight]
 *   / [androidx.compose.foundation.layout.fillMaxHeight] 등으로 layout 결정).
 *
 * @see RenderingPipeline.renderViewport
 * @see ViewportCalculator.getPageViewports
 * @see ViewportCalculator.computeCumulativeContentHeightPx
 * @see ViewportCalculator.constrainTransform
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
    imeSessionActive: Boolean = true,
    renderingPipeline: RenderingPipeline,
    viewportCalculatorFor: (PageFlowAxis) -> ViewportCalculator,
    inputCoordinateResolverFor: (PageFlowAxis) -> InputCoordinateResolver,
    positionCalculator: PositionCalculator,
    pageFlowAxis: PageFlowAxis = DefaultPageFlowAxisPolicy.INITIAL,
    handwritingViewModel: HandwritingViewModel? = null,
    cursor: Cursor? = null,
    editorViewModel: EditorViewModel? = null,
    layoutEngine: LayoutEngine? = null,
    onTapDispatched: () -> Unit = {},
    onTapOutsidePage: () -> Unit = {},
    fingerAsPenEnabled: Boolean = false,
    penConfig: PenConfig = PenConfig.default(),
    eraserTipConfig: PenConfig = PenConfig.default().withPenType(PenType.ERASER),
    shapeViewModel: ShapeViewModel? = null,
    imageViewModel: ImageViewModel? = null,
    elementControllers: ElementControllerSet? = null,
    selectedElementContextMenuRequest: ContextMenuRequest? = null,
    selectedElementMenuActions: List<SelectedElementMenuAction> =
        listOf(SelectedElementMenuAction.Delete),
    isSelectedElementActionEnabled: (SelectedElementMenuAction) -> Boolean = { true },
    onSelectedElementDelete: () -> Unit = {},
    onSelectedElementCrop: () -> Unit = {},
    onSelectedElementReorder: (OverlayReorder) -> Unit = {},
    onSelectedElementDismiss: () -> Unit = {},
    selection: Selection? = null,
    composingRange: Selection? = null,
    textContextMenuRequest: TextContextMenuRequest? = null,
    textContextMenuActions: List<TextContextMenuAction> = emptyList(),
    isTextContextMenuActionEnabled: (TextContextMenuAction) -> Boolean = { true },
    onTextContextMenuAction: (TextContextMenuAction) -> Unit = {},
    onTextContextMenuDismiss: () -> Unit = {},
    onTextSelectionDispatching: () -> Unit = {},
    onTextSelectionDispatched: () -> Unit = {},
    pageJumpRequest: PageId? = null,
    onPageJumpHandled: () -> Unit = {},
    revealRequest: RevealRequest? = null,
    onRevealHandled: () -> Unit = {},
    viewportHoldRequest: ViewportHoldRequest? = null,
    onViewportHoldHandled: () -> Unit = {},
    onViewportAnchorProviderChanged: ((() -> ViewportHoldAnchor?)?) -> Unit = {},
    onCurrentPageChanged: (PageId) -> Unit = {},
    shapeRenderer: ShapeRenderer? = null,
    imageRenderer: ImageRenderer? = null,
    screenOriginalBitmaps: ScreenOriginalBitmaps? = null,
    imeShrinkPx: () -> Int = { 0 },
    restoreAnchor: ViewportAnchor? = null,
    onViewportAnchorCaptured: (ViewportAnchor?) -> Unit = {},
    onDocumentColorSnapshotProviderChanged: ((suspend () -> DocumentColorSnapshot?)?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    // 재구성 계측 — 이 본문이 실행될 때마다 구간 하나(프레임 측정 · 재구성 가드가 센다)
    trace(TraceSectionNames.COMPOSE_EDITOR_CANVAS) {}
    // DPI SSoT — Editor 매체는 Compose LocalDensity 기반.
    //   ViewportCalculator.computeCumulativeContentHeightPx 호출 시 동일 dpi 명시 전달 — dpi SSoT 단일화.
    val density = LocalDensity.current
    val dpi = remember(density) { DpiConstants.densityToDpi(density.density) }
    // 원본 조회 — 문서 값 보유자(EditorViewModel)의 위임 조회. 그 인스턴스는 ViewModel 수명 동안 같고 부를 때마다
    //   지금 설치된 저장소를 보므로, 문맥을 다시 만들지 않아도 설치 · Activity 재생성 뒤의 문서 원본을 읽는다.
    //   ViewModel 이 없는 합성(미리보기 · 테스트)은 원본 없는 빈 저장소 — 획 · 이미지는 LOD 로 그려진다.
    val mediaContext = remember(dpi, editorViewModel) {
        RenderMediaContext(
            target = RenderTarget.Screen,
            dpi = dpi,
            bodies = editorViewModel?.bodies ?: MemoryBodyStore()
        )
    }
    // 원본 상주 신호 — 원본이 메모리에 올라올 때마다 오른다. 콘텐츠 Canvas 의 그리기가 이 값을 읽어, LOD 로 그리던 페이지를
    //   원본으로 다시 그린다. 값은 상주 관리자의 계획 스레드에서 바뀌므로 메인 문맥에서 수집한다.
    val residencyEpoch = editorViewModel?.residencyEpoch?.collectAsState(context = Dispatchers.Main.immediate)
    // 원본 비트맵 준비 신호 — 작업자가 원본 이미지 비트맵 하나를 준비할 때마다 오른다. 콘텐츠 Canvas · 선택 이미지 레이어 ·
    //   배치 고스트의 그리기가 이 값을 읽어, 준비 전에 LOD 로 그린 이미지를 원본으로 다시 그린다. 값은 작업자 스레드에서
    //   바뀌므로 메인 문맥에서 수집한다.
    val originalBitmapEpoch = screenOriginalBitmaps?.readyEpoch?.collectAsState(context = Dispatchers.Main.immediate)

    // 적용 축 — 렌더 · 입력 · 파생이 모두 이 축의 인스턴스를 쓴다. 호스트의 유효 축([pageFlowAxis])과
    //   다를 수 있는 구간은 전환 프로토콜(아래 전환 writer)이 한 snapshot 에서 축과 변환을 함께 바꾸기
    //   전까지다. 문서가 바뀌면 유효 축으로 다시 시작한다(`remember(document.id)`) — 새 문서의 초기
    //   배치가 그 축으로 돈다. 장기 effect(`LaunchedEffect(Unit)` · `DisposableEffect`)는 문서 전환으로
    //   새로 만들어진 State 를 놓치지 않도록 아래 `current*` 홀더로 읽는다.
    var appliedAxis by remember(document.id) { mutableStateOf(pageFlowAxis) }
    val viewportCalculator = viewportCalculatorFor(appliedAxis)
    val inputCoordinateResolver = inputCoordinateResolverFor(appliedAxis)
    val currentAppliedAxis by rememberUpdatedState(appliedAxis)
    val currentInputCoordinateResolver by rememberUpdatedState(inputCoordinateResolver)

    // caret 위치 단일 산출점 (hoist) — [cursor] / [document] / [layoutEngine] 변화에 재평가.
    //   TextInput branch 의 [CursorLayer] 호출 인자이자(아래 InputMode 분기), 커서 추종 스크롤
    //   트리거 키(caret content-space rect)의 원천이다 — 모드 무관 **상시** 산출한다(발화 게이트는
    //   TextInput 한정이나 해상은 상시 — 그래야 모드 왕복 자체가 키를 흔들지 않는다). `.also`
    //   블록은 cursor / 착지 page / 질의에 쓰인 [layoutEngine] identity 를 로그로 남겨 편집
    //   엔진과 렌더 엔진의 세대 정합을 구분한다(remember 재평가 시 1 회 — 프레임당 아님).
    val caretPosition: CaretPosition? = remember(cursor, document, layoutEngine) {
        if (cursor == null || layoutEngine == null) {
            null
        } else {
            layoutEngine.resolveCaretPosition(
                document = document,
                paragraphId = cursor.paragraphId,
                charOffset = cursor.charOffset,
                affinity = cursor.affinity
            ).also {
                if (BuildConfig.DEBUG) {
                    Log.d(
                        "EditorCanvas",
                        "caret cursor=(p=${cursor.paragraphId.raw.take(8)},off=${cursor.charOffset}," +
                            "aff=${cursor.affinity}) page=${it?.pageId?.raw?.take(8)} top=${it?.rect?.top} " +
                            "engine=${identityHex(layoutEngine)}"
                    )
                }
            }
        }
    }

    // 커서 추종 스크롤 트리거 키 (hoist) — [caretPosition] 의 content-space rect 를 결정하는
    //   최소 튜플이다. `pageId`·`rect`(page-local 전체 — 같은 줄 타이핑은 left 만 바뀐다)·
    //   `pageMainOriginPx`(비가시 페이지에도 유효한 SSoT, [InputCoordinateResolver.pageOriginContentPx]
    //   의 **주축** 성분 — 상하 = Y, 좌우 = X)로 구성한다. 교차축 원점을 싣지 않는 이유는
    //   [CaretFollowKey] KDoc. `transformState`·`viewportSize` 는 키에 포함하지 않는다 — 포함하면
    //   pan/zoom·리사이즈마다 재평가되어 자기 루프가 생기고, pan/zoom 이 추종을 일으키지 않아야 한다는
    //   요구도 깨진다. `document` 인스턴스는 remember 입력이지만 키 값이 아니다 — 손글씨 stroke 커밋 등
    //   caret 무관 편집은 같은 키를 다시 내어 추종 effect 를 재시작하지 않는다. 같은 산식을 전환 writer
    //   가 새 축으로 한 번 더 부른다(억제 표지 — 아래 [caretFollowKeyFor]).
    fun caretFollowKeyFor(axis: PageFlowAxis, resolver: InputCoordinateResolver, doc: Document): CaretFollowKey? =
        caretPosition?.let { cp ->
            resolver.pageOriginContentPx(doc, cp.pageId, dpi)?.let { origin ->
                CaretFollowKey(cp.pageId, cp.rect, axis.main(origin.x, origin.y))
            }
        }
    val caretFollowKey: CaretFollowKey? = remember(caretPosition, document, dpi, appliedAxis) {
        caretFollowKeyFor(appliedAxis, inputCoordinateResolver, document)
    }

    // ============================================================================
    // 선택 fragment 화면 layoutEngine 질의 — [querySelectionFragments] 공용 local fun 1곳으로
    //   수렴한다. selection 이 null/collapsed 이거나 [LayoutEngine] 이 아직 없으면 빈 list(하이라이트·
    //   anchor·핸들 모두 미표시). 정렬은 domain helper([orderSelectionByDocumentPosition])에 위임 —
    //   cross-paragraph anchor/focus 순서를 이 Composable 이 직접 비교하지 않는다.
    //
    //   hoist(remember, 아래)와 핸들 hit anchor provider(뒤 — `rememberUpdatedState` 홀더 경유
    //   같은 세대 `layoutEngine` 직접 질의)가 이 함수를 함께 호출한다 — 산식 사본 0.
    // ============================================================================
    fun querySelectionFragments(
        sel: Selection?,
        doc: Document,
        engine: LayoutEngine?
    ): List<SelectionFragment> {
        if (sel == null || sel.isCollapsed || engine == null) {
            return emptyList()
        }
        val ordered = orderSelectionByDocumentPosition(doc, sel)
        return engine.resolveSelectionBounds(
            doc,
            ordered.start.paragraphId,
            ordered.start.charOffset,
            ordered.end.paragraphId,
            ordered.end.charOffset
        )
    }

    val selectionFragments = remember(selection, document, layoutEngine) {
        querySelectionFragments(selection, document, layoutEngine)
    }

    // 조합 구간 fragment — 조합 중인 글자 범위를 선택과 같은 질의 함수로 hoist 한다(산식 사본 0).
    //   [composingRange] 가 null 이거나 화면 [LayoutEngine] 이 없으면 빈 list(표지 미표시).
    val composingFragments = remember(composingRange, document, layoutEngine) {
        querySelectionFragments(composingRange, document, layoutEngine)
    }

    // ============================================================================
    // ephemeral-body·committed skip 게이팅 SSoT — 조작 중인 본체를 ephemeral 소스로 그리고
    //   (ShapeLayer/ImageLayer) committed renderViewport 에서 동일 id 를 skip 하여 이중
    //   렌더/깜빡임/렌더지연을 제거한다. 게이트 값은 선택 controller mode 의
    //   [ElementTransformMode.isTransforming] 단독이다 — 본체 ephemeral-body 와 skip 이 이
    //   위치에서 한 번만 산출한 같은 값을 단일 참조한다.
    //
    // 놓는 순간의 커밋([ElementTransformController.finishTransform] / 이미지 crop 커밋)은 mode
    //   전이보다 먼저, 같은 입력 처리 안에서 반영된다(editor Spec §11.6 `I-EE9`, editor Spec §28.6). 그래서
    //   게이트가 꺼지는 재구성은 이미 커밋된 문서를 본다 — 대기 상태를 두지 않는다.
    //
    // 입력: shapeMode / imageMode(controller.mode) + 선택 element id. shapeViewModel / imageViewModel
    //   부재 시 IDLE·null 기본값 → ephemeral-active 0.
    //
    // 선택 element 값은 이동 · 크기 · 회전 · crop 드래그 프레임마다 새 값이 된다. 이 본문은 그 값을 읽지 않는다 —
    //   읽으면 드래그 프레임마다 이 함수 전체가 다시 구성된다. 수집은 State 로만 받고, 본문이 쓰는 id 는 파생 상태로
    //   좁힌다(같은 id 면 무효화하지 않는다). element 값은 그리는 레이어(ShapeLayer · ImageLayer)가 그리기 단계에서
    //   같은 State 를 읽는다 — 한 프레임 안에서 composition(mode · id)이 먼저 끝나고 그리기가 뒤따르므로 게이트와
    //   레이어는 같은 프레임 값을 본다.
    // ============================================================================
    val shapeMode by (shapeViewModel?.shapeMode
        ?: remember { MutableStateFlow(ElementTransformMode.IDLE) }).collectAsState()
    val selectedShapeElementState: State<ShapeElement?> = (shapeViewModel?.selectedShapeElement
        ?: remember { MutableStateFlow<ShapeElement?>(null) }).collectAsState()
    val selectedShapeId: ElementId? by remember(selectedShapeElementState) {
        derivedStateOf { selectedShapeElementState.value?.id }
    }
    val shapeEphemeralActive = shapeMode.isTransforming
    // 선택 도형의 ephemeral owner override(cross-page 재귀속 채널). idle 은 null → 소비 site 가
    //   `?: document.findOwnerPageId(id)` 로 committed owner 로 fallback(단일 소스 결합).
    val shapeEphemeralOwnerPageId by (shapeViewModel?.shapeEphemeralOwnerPageId
        ?: remember { MutableStateFlow<PageId?>(null) }).collectAsState()

    val imageMode by (imageViewModel?.imageMode
        ?: remember { MutableStateFlow(ElementTransformMode.IDLE) }).collectAsState()
    val selectedImageElementState: State<ImageElement?> = (imageViewModel?.selectedImageElement
        ?: remember { MutableStateFlow<ImageElement?>(null) }).collectAsState()
    val selectedImageId: ElementId? by remember(selectedImageElementState) {
        derivedStateOf { selectedImageElementState.value?.id }
    }
    val imageEphemeralActive = imageMode.isTransforming
    // crop 편집(CROPPING) 프리뷰 게이트 — imageMode.isCropping 단일 참조. true 인 동안 ImageLayer 가
    //   committed·resize-핸들 대신 편집 전용 프리뷰(full source + dim + crop 창 + crop 핸들)를 그린다.
    //   CROPPING 은 isTransforming 에 포함되므로 imageEphemeralActive 도 true → committed viewport
    //   skip 이 동일 술어로 자동 발화(선택 element 이중 draw 회피).
    val imageCropPreviewActive = imageMode.isCropping
    val imageEphemeralOwnerPageId by (imageViewModel?.imageEphemeralOwnerPageId
        ?: remember { MutableStateFlow<PageId?>(null) }).collectAsState()

    // ephemeral 렌더 레이어(ShapeLayer/ImageLayer)에 하향할 owner page 원점(content pixel, X·Y).
    //   effective owner = ephemeralOwnerPageId(재귀속 override) ?: findOwnerPageId(committed owner).
    //   owner page 가 viewport 밖이어도 전체 document 누적 기반 page 원점 산출로 항상 해결된다.
    //   (a) ownerId == null 은 두 하위 경우다 — ① 선택 없음: 그릴 대상 자체가 없어 값이 소비되지
    //       않는다. ② 선택은 있으나 findOwnerPageId 미발견: 이 null 은 (b) 와 마찬가지로 소비
    //       레이어의 블록 미진입(draw 억제)으로 **실제 소비된다** — 값 미사용이 아니다.
    //   (b) ownerId != null 인데 page 원점이 null(owner page 부재) 이면 그 자체를 null 로
    //       전달한다 — `?: PointPx.ORIGIN` 으로 접지 않는다(1페이지 밴드 오위치 재생산 통로
    //       폐쇄). 소비 레이어(ShapeLayer/ImageLayer)가 null 프레임을 그리지 않는다.
    val shapeOwnerPageOriginContentPx: PointPx? = remember(
        selectedShapeId, shapeEphemeralOwnerPageId, document, dpi, appliedAxis
    ) {
        val ownerId = shapeEphemeralOwnerPageId
            ?: selectedShapeId?.let { document.findOwnerPageId(it) }
        ownerId?.let { inputCoordinateResolver.pageOriginContentPx(document, it, dpi) }
    }
    val imageOwnerPageOriginContentPx: PointPx? = remember(
        selectedImageId, imageEphemeralOwnerPageId, document, dpi, appliedAxis
    ) {
        val ownerId = imageEphemeralOwnerPageId
            ?: selectedImageId?.let { document.findOwnerPageId(it) }
        ownerId?.let { inputCoordinateResolver.pageOriginContentPx(document, it, dpi) }
    }

    // committed 합성에서 제외할 element id set — ephemeral-active 동안 해당 선택 element id 를
    //   포함한다. ephemeral-body 가 본체를 인계하는 구간이므로 committed 합성에서 제외(이중 렌더 회피).
    val skipElementIds: Set<ElementId> = remember(
        shapeEphemeralActive, selectedShapeId,
        imageEphemeralActive, selectedImageId
    ) {
        buildSet {
            if (shapeEphemeralActive) selectedShapeId?.let { add(it) }
            if (imageEphemeralActive) selectedImageId?.let { add(it) }
        }
    }

    // TransformState — zoom/pan 흡수 SSoT. [TransformState.IDENTITY] 초기. awaitEachGesture
    //   body 의 1-finger Touch panning + 2-finger pinch zoom + pan 의 매 step 직후
    //   viewportCalculator.constrainTransform 로 invariant (scale clamp [MIN_SCALE, MAX_SCALE] +
    //   축별 pan boundary clamp — 상세는 클래스 KDoc 6항 참조) 보장.
    var transformState by remember { mutableStateOf(TransformState.IDENTITY) }

    // viewport pixel size — onSizeChanged 로 갱신 (Compose layout 결정 후, outer Box 의 외곽 size).
    //   IME 표출로 축소된 **유효** 높이 — 재-clamp·컬링·currentVisiblePageId pivot·추종 여백
    //   분모가 소비하는 SSoT 다 — 초기 center 산식의 기준 높이만 아래 [centerBasisSize] 가
    //   따로 진다.
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    // viewport 좌상단의 화면 좌표 기록 칸 — 스포이드 그림 provider 가 진입 순간에만 읽는다. 관찰 상태가
    //   아니라 쓰기가 재구성을 부르지 않는다(PaletteModalWindow 의 디버그 기록 칸과 같은 부류).
    val viewportOriginOnScreenRecord = remember { IntArray(2) }

    // 초기 center(fit) 산식의 기준 높이 — IME inset **이전** 측정 높이다. [viewportSize] 와
    //   같은 `onSizeChanged` 콜백 안에서 [imeShrinkPx] 를 더해 확정한다(같은 프레임 layout —
    //   프레임 스큐 0). `imeShrinkPx()` 가 0 이면 [viewportSize] 와 항등이라 초기 center
    //   기준 높이가 유효 높이와 같다. `computeInitialTransform` 의 `viewportSize` 인자는 center
    //   write 와, 기준값 분기 3 곳(페이지 점프·추종·되돌림)이 재산출로 갈 때
    //   (`InitialPlacementBaseDecision` 이 현재 변환 대신 재산출을 고르는 프레임)만 이 값을 쓰고,
    //   그 밖의 모든 viewport 소비처는
    //   [viewportSize] 를 그대로 쓴다.
    var centerBasisSize by remember { mutableStateOf(IntSize.Zero) }

    // 사용자 pan/zoom 발생 여부 가드 — 초기 중앙 정렬 1 회 center 와 사용자 조작 보존을 분리.
    //   center write 는 false 일 때만 (미조작), gesture write (onViewportTransform) 는 항상 true 로 set.
    //   center 적용 후 transformState 는 IDENTITY 가 아니므로 isIdentity() 자기판정 불가 → 별도 boolean 필수.
    var userHasTransformed by remember { mutableStateOf(false) }

    // 커서 추종 스크롤 — 상태 3종. `followArmed` 는 문서(`document.id`)당 첫 non-null
    //   [caretFollowKey] 관측을 억제하는 arming 가드 — 로드·복구 주입·재생성 프레임은 초기 배치가
    //   소유하고 추종은 그 이후 caret 변화부터 발화한다([document.id] 키잉으로 문서 전환마다
    //   자동 재무장). `pointerPlacedCursor` 는 탭으로 배치된 커서를 표시하는 마크(포인터
    //   배치는 추종 제외) — [onTapDispatchedWithFollowMark] 와 [onTextSelectionDispatchedWithFollowMark]
    //   가 쓰고(탭·long-press 두 배치 경로) 추종 effect 규칙 3 이 소비한다.
    //   `currentCursor`/`currentInputMode`/`currentSelectionFragments` 는 장기 effect 의 최신값
    //   capture (`currentDocument` 등과 동형 — Compose stale closure 표준 함정 회피).
    //   `currentSelectionFragments` 는 추종 effect 규칙 7 이 소비한다.
    var followArmed by remember(document.id) { mutableStateOf(false) }
    var pointerPlacedCursor by remember { mutableStateOf<Cursor?>(null) }
    // 축 전환 억제 표지 — 전환 writer 가 새 축에서의 추종 키를 남기고, 추종 effect 가 같은 키를
    //   관측하면 소비하고 write 하지 않는다(규칙 3 의 포인터 배치 마크와 같은 형태). caret 이 첫 page
    //   가 아니면 주축 원점 성분이 축마다 달라 전환만으로 키가 바뀌는데, 그 재시작이 caret 쪽으로
    //   뷰포트를 옮기면 "화면 중앙 지점 유지" 가 깨진다. 전환으로 키가 바뀌지 않으면(caret 이 첫 page)
    //   표지는 그 자리에서 소비되지 않고, 다음 키 변화에서 비교가 어긋나 지워진다 — 정당한 다음 추종을
    //   삼키지 않는다.
    var axisSwitchFollowMark by remember { mutableStateOf<CaretFollowKey?>(null) }
    val currentCursor by rememberUpdatedState(cursor)
    val currentInputMode by rememberUpdatedState(inputMode)
    val currentSelectionFragments by rememberUpdatedState(selectionFragments)

    // 세션 활성 축의 fresh read — EditorInputLayer 로 내려가는 imeSessionActiveProvider 가
    //   재컴포지션 지연 없이 매 tap 시점 최신 값을 본다(재개 tap 판정, editor Spec §11.1).
    val currentImeSessionActive by rememberUpdatedState(imeSessionActive)

    // document / layoutEngine 홀더 — 아래 선택 핸들 anchor provider 와 EditorInputLayer 하향
    //   documentProvider 가 함께 공유한다(Compose stale closure 표준 함정 회피, currentInputMode
    //   등과 동형).
    val currentDocument by rememberUpdatedState(document)
    val currentLayoutEngine by rememberUpdatedState(layoutEngine)

    // 이미지 배치 모드 — 권위는 [ImageViewModel.pendingPlacement](non-null = 배치 모드). 배너 합성과 입력
    //   계층의 배치 진입 provider 가 같은 권위를 읽는다(provider 는 호출 시점에 StateFlow 값을 직접 읽는다).
    val placementActive = imageViewModel?.pendingPlacement?.collectAsState()?.value != null
    // 배치 고스트 — 페이지를 누르고 있는 동안만 있다. 원점은 고스트 페이지의 content 원점이다.
    //   고스트는 끄는 프레임마다 새 값이 된다. 이 본문은 고스트의 페이지 id 만 파생 상태로 읽고(같은 페이지면 무효화하지
    //   않는다), 고스트 값은 [ImagePlacementGhostLayer] 가 그리기 단계에서 같은 State 를 읽는다.
    val placementGhostState: State<PlacementGhost?>? = imageViewModel?.placementGhost?.collectAsState()
    val placementGhostPageId: PageId? by remember(placementGhostState) {
        derivedStateOf { placementGhostState?.value?.pageId }
    }
    val placementGhostOriginContentPx: PointPx? = remember(placementGhostPageId, document, dpi, appliedAxis) {
        placementGhostPageId?.let { inputCoordinateResolver.pageOriginContentPx(document, it, dpi) }
    }

    // 재열기 복원 앵커·캡처 콜백의 fresh read — currentDocument 등과 동형(Compose stale closure
    //   표준 함정 회피). [restoreAnchor] 는 초기 배치 writer + 기준값 분기 3곳이, 콜백은 이탈
    //   캡처 효과가 읽는다.
    val currentRestoreAnchor by rememberUpdatedState(restoreAnchor)
    val currentOnViewportAnchorCaptured by rememberUpdatedState(onViewportAnchorCaptured)

    // ============================================================================
    // 선택 드래그 진행 신호 — EditorCanvas-local state. 핸들 grab ~ release/취소 구간(long-press
    //   유지 드래그 포함) 동안 true 로, 아래 텍스트 context menu 표출 게이트 8항이 이 값을
    //   직접 참조한다. `EditorInputLayer.onSelectionDragActiveChanged` 가 유일한 writer 다.
    // ============================================================================
    var selectionDragActive by remember { mutableStateOf(false) }
    val currentSelectionDragActive by rememberUpdatedState(selectionDragActive)

    // 되돌림(Undo/Redo) 지점 노출 요청의 fresh read — 추종 effect 규칙 ⑨가 진행 중
    //   미소진 요청을 관측하는 데 쓴다(currentCursor 등과 동형, Compose stale closure 표준 함정
    //   회피). 요청 자체의 소비는 아래 별도 keyed effect(reveal effect)가 전담한다.
    val currentRevealRequest by rememberUpdatedState(revealRequest)

    // 페이지 명령 뒤 화면 유지 요청의 fresh read — 추종 effect 규칙 ⑩이 미소진 요청을 관측하는 데
    //   쓴다(currentRevealRequest 와 동형). 소비는 아래 별도 keyed effect(hold effect)가 전담한다.
    val currentViewportHoldRequest by rememberUpdatedState(viewportHoldRequest)

    // ============================================================================
    // 선택 핸들 anchor provider — hoist 된 [selectionFragments] 가 아니라 홀더 경유 **같은
    //   세대** [currentLayoutEngine] 을 grab 시점(down·Timeout)마다 직접 재질의한다.
    //   `EditorInputLayer` 의 `pointerInput` 은 이 provider 를 key 로 두지 않으므로(gesture 진행
    //   중 self-cancel 회피), 캡처된 인스턴스가 첫 composition 것에 고착되지 않으려면 홀더
    //   경유가 필수다 — hoist 값을 그대로 쓰면 Timeout 직후 첫 move 의 grab 오프셋이 한 프레임
    //   지연된 기하로 산출돼 무점프 보증이 깨진다. 핸들 표시(가시)와 hit(잡기)는 TextInput
    //   모드 한정으로 결합된다.
    // ============================================================================
    val selectionHandleAnchorsProvider: () -> SelectionHandleAnchors? = {
        if (currentInputMode is InputMode.TextInput) {
            editorViewModel?.selection?.value?.takeUnless { it.isCollapsed }?.let { sel ->
                selectionHandleAnchors(
                    querySelectionFragments(sel, currentDocument, currentLayoutEngine).flatMap { fragment ->
                        fragment.rects.map { PageAnchoredRect(fragment.pageId, it) }
                    }
                )
            }
        } else {
            null
        }
    }

    // 포인터 배치 마크 래핑 — [EditorInputLayer.onTapDispatched] 하향 콜백을 지역 래핑해
    //   파라미터 추가 0 으로 마크를 얻는다. `dispatchTapAtContentPixel` 은 `MoveCursor` dispatch
    //   직후 무조건 [onTapDispatched] 를 호출하므로(`EditorInputLayer.kt` `awaitEachGesture` tap
    //   분기), 콜백 호출 시점의 VM `cursor`/`lastOutcome` 이 곧 이 tap 의 결과다(dispatch 는
    //   suspend 지점 0 으로 Main.immediate 완주). 커서가 바뀌었고 히트 실패로 인한 접기 착지가
    //   아닌 경우만 마크한다 — 같은 자리 재탭, 그리고 텍스트로 해상되지 않아 활성 선택을 접기만
    //   한 tap 은 찍은 지점에 커서를 놓은 것이 아니므로 마크에서 제외한다(추종 억제가 불필요한
    //   프레임까지 확장되지 않도록, renderer Spec §20.1).
    val onTapDispatchedWithFollowMark: () -> Unit = {
        val after = editorViewModel?.cursor?.value
        val landedByCollapse = editorViewModel?.lastOutcome?.value?.isMoveCursorCoordinateUnresolvable() == true
        if (after != null && after != currentCursor && !landedByCollapse) {
            pointerPlacedCursor = after
        }
        onTapDispatched()
    }

    // long-press 배치 마크 래핑 — [EditorInputLayer] 하향 [onTextSelectionDispatched] 를
    //   [onTapDispatchedWithFollowMark] 와 **동형**으로 지역 래핑한다. 포인터 배치의 정의는
    //   탭에 한정되지 않는다 — "화면을 직접 찍어(탭·long-press) 커서를 놓는 경로" 전체가 추종
    //   트리거 집합에서 제외된다(renderer Spec §20.1). `dispatchSelectTextAtContentPixel` 은
    //   `SelectWordAt` dispatch **직후** 이 콜백을 호출하므로(`EditorInputLayer.kt`), 호출 시점의
    //   VM `cursor.value` 가 곧 "포인터가 놓은 커서" 다 — `SelectWordAt` 은 단어를 찾으면 그
    //   끝으로, 글자 밖이면 hit 지점으로 커서를 옮긴다.
    //   탭 래퍼와 **별 콜백**이라 long-press 경로의 `onTapDispatched` 호출 0 은 그대로 유지된다
    //   (그 사실을 단언하는 라우팅 가드가 이 래핑으로 깨지지 않는다).
    val onTextSelectionDispatchedWithFollowMark: () -> Unit = {
        val after = editorViewModel?.cursor?.value
        if (after != null && after != currentCursor) {
            pointerPlacedCursor = after
        }
        onTextSelectionDispatched()
    }

    // cumulative content size — Document 의 모든 page width / height 누적 ([ViewportCalculator]
    //   helper SSoT 위임). 본 산출은 padded inner Box size + content origin 배치(안 Canvas ·
    //   content-anchored sub-Box) size 의 인자 source (원값 — 좌표·pan·컬링이 그대로 소비).
    //   [ViewportCalculator.getPageViewports] 본문 안 동일 누적과 SSoT 정합 (DRY).
    val cumulativeContentHeightPx = remember(document, dpi, appliedAxis) {
        viewportCalculator.computeCumulativeContentHeightPx(document, dpi)
    }
    val cumulativeContentWidthPx = remember(document, dpi, appliedAxis) {
        viewportCalculator.computeCumulativeContentWidthPx(document, dpi)
    }

    // fit 상자 (상하 = 문서 최대 폭 × 첫 page 높이, 좌우 = 첫 page 폭 × 문서 최대 높이) —
    //   [FIRST_PAGE_ANCHOR] 의 크기 source. [ViewportCalculator.computeFitBoxPx] 위임 —
    //   [TransformState.centered] 의 fitWidthPx · fitHeightPx(= 동일 helper)와 동일 source 이므로 진입
    //   정중앙 cross-check 가 성립한다. cumulative remember 패턴과 동형.
    val fitBoxPx: Pair<Float, Float> = remember(document, dpi, appliedAxis) {
        viewportCalculator.computeFitBoxPx(document, dpi)
    }
    // 문서 교차축 최대 길이(상하 = 최대 폭, 좌우 = 최대 높이) — 초기 배치 트리거 · 재-clamp 중심축
    //   보존 기준의 입력.
    val crossExtentPx = appliedAxis.cross(cumulativeContentWidthPx, cumulativeContentHeightPx)

    // 노드 바인딩 전용 파생값 — Compose Constraints 예산 절사. 위 세 원값은 좌표·pan·입력·컬링이
    //   그대로 소비하며 절사되지 않는다. 절사값은 아래 노드 크기 modifier 인자 외에 어떤
    //   산식에도 들어가지 않는다 ([ContentCanvasNodeExtentBudget] 단일 helper).
    val nodeContentWidthPx = ContentCanvasNodeExtentBudget.clampNodeExtentPx(cumulativeContentWidthPx)
    val nodeContentHeightPx = ContentCanvasNodeExtentBudget.clampNodeExtentPx(cumulativeContentHeightPx)
    val nodeFitBoxWidthPx = ContentCanvasNodeExtentBudget.clampNodeExtentPx(fitBoxPx.first)
    val nodeFitBoxHeightPx = ContentCanvasNodeExtentBudget.clampNodeExtentPx(fitBoxPx.second)

    // 문서 전환 reset — document.id 변경 시에만 가드 초기화 (SRP: 가드 reset 전담).
    //   .id 키잉 — document 객체는 편집마다 StateFlow 재방출로 인스턴스 교체되므로 객체 키잉 금지
    //   (편집마다 false reset 시 pan 후 한 글자 입력으로 재center → 조작 소실). 문서별 1 회 center 보장.
    LaunchedEffect(document.id) {
        userHasTransformed = false
    }

    // 장기 effect 의 최신값 capture — LaunchedEffect(Unit) 는 첫 컴포지션의 lambda closure 를
    //   영속 보유하므로, 재컴포지션마다 바뀌는 비-State 입력 (document / dpi / crossExtentPx /
    //   viewportCalculator) 을 그대로 capture 하면 stale 값에 고착된다 (Compose 표준 함정).
    //   특히 document swap 시 document 파라미터는 snapshot State 가 아니라 @Composable 인자이므로
    //   snapshotFlow 가 document.id 를 stale 첫 컴포지션 값으로 읽어 swap 재center 가 깨진다.
    //   rememberUpdatedState 로 매 재컴포지션의 최신 스냅샷을 노출하여 long-lived effect 가
    //   최신 document / dpi / 교차축 크기 / 적용 축 / calculator 를 관찰하게 한다 (canonical 패턴).
    //   viewportSize / userHasTransformed 는 true mutableStateOf 이므로 snapshotFlow 가 live read —
    //   별도 wrapping 불필요. (`currentDocument` 홀더는 위에서 선언 — 핸들 anchor provider 도 공유)
    val currentDpi by rememberUpdatedState(dpi)
    val currentCrossExtentPx by rememberUpdatedState(crossExtentPx)
    val currentViewportCalculator by rememberUpdatedState(viewportCalculator)

    // 초기 배치 writer 가 마지막으로 commit 한 트리거의 보관소 — 문서마다 새로 만들어지며(문서
    //   전환 시 이전 commit 은 새 문서와 무관), commit 전에는 비어 있다. 아래 페이지 점프·추종·
    //   되돌림 세 기준값 분기가 [InitialPlacementBaseDecision] 을 통해 읽는다(키 재시작형
    //   effect 라 발화 시점 문서의 보관소를 본다). 초기 배치 writer 는 `LaunchedEffect(Unit)`
    //   장기 effect 라 첫 컴포지션의 보관소를 붙잡지 않도록 홀더([currentInitialPlacementCommit])로
    //   읽는다 — 붙잡으면 문서 전환 뒤 commit 이 옛 문서 보관소로 가고 새 문서 보관소는 계속 비어,
    //   세 분기가 매번 재산출로 떨어진다.
    val initialPlacementCommit = remember(document.id) { InitialPlacementCommitHolder() }
    val currentInitialPlacementCommit by rememberUpdatedState(initialPlacementCommit)

    // 측정 트리거 + 1 회 중앙 정렬 center (SRP: center 적용 전담).
    //   snapshotFlow 다값 관찰 — viewportSize.width / viewportSize.height / 교차축 크기 / 적용 축 /
    //   userHasTransformed / document.id 중 어느 값이 바뀌어도 cold Flow 가 재방출한다.
    //   단일 키 (viewportSize) 전이는 측정 생명주기에서 1 회만 발생하므로, 그 프레임에서 가드가
    //   1 회라도 차단되면 (예: 측정 프레임의 userHasTransformed=true) 영구 미발화로 좌상단 고착된다.
    //   snapshotFlow 는 userHasTransformed false 복귀 등 비-키 입력 변화에도 재방출하므로,
    //   가드 충족 시점에 재발화하여 center commit 을 보장한다 (재발화 보장).
    //   viewportSize.height 도 트리거·가드에 포함 — 재사용 도메인 산식 computeInitialTransform 의
    //   IDENTITY early-return 게이트 (width>0 AND height>0) 정합. height 가 빠지면 width>0 & height==0
    //   측정 중간 프레임이 IDENTITY(offsetX=0)를 commit·소진하고 height 완료로 재발화하지 못해
    //   같은 좌상단 고착이 height 축에서 재현된다. 결과 동일 재center 는 distinctUntilChanged 가 흡수.
    //   트리거 키·가드는 [viewportSize] 가 아니라 [centerBasisSize](IME inset 이전 측정 높이)를
    //   쓴다 — 그래야 IME 표출로 [viewportSize] 만 줄고 basis 는 불변인 프레임에서 트리거
    //   자체가 재방출되지 않는다(재-fit 억제가 collect 본문 진입 이전 단계에서 성립).
    LaunchedEffect(Unit) {
        snapshotFlow {
            CenterTrigger(
                viewportWidth = centerBasisSize.width,
                viewportHeight = centerBasisSize.height,
                crossExtentPx = currentCrossExtentPx,
                axis = currentAppliedAxis,
                userHasTransformed = userHasTransformed,
                documentId = currentDocument.id
            )
        }
            .distinctUntilChanged()
            .collect { trigger ->
                // 가드 4-조건 fresh read (collect 본문 — distinct 통과 후 가드 상태 평가).
                //   차단된 트리거도 방출은 되어 distinct 상태가 정확히 진행 (filter 미사용).
                if (CenterTriggerDecision.shouldCenter(
                        viewportWidth = trigger.viewportWidth,
                        viewportHeight = trigger.viewportHeight,
                        crossExtentPx = trigger.crossExtentPx,
                        userHasTransformed = trigger.userHasTransformed
                    )
                ) {
                    // center write — 콜백 (onViewportTransform) 미경유 직접 set (self-trip 차단).
                    //   콜백 경유 시 가드를 true 로 self-trip → split-view / 문서 swap 재center 1 회로 소진.
                    //   가드는 set 안 함 → false 복귀 / 문서 swap 재center 보존.
                    //   최신 스냅샷 (currentDocument/currentDpi/currentViewportCalculator) 사용 —
                    //   swap 후에도 새 문서 기준 center 산식.
                    //   viewportSize = centerBasisSize(basis 기준 fit·offset 산출) →
                    //   그 결과를 다시 viewportSize = viewportSize(유효 높이)로 clamp 합성한다 —
                    //   computeInitialTransform 내부도 constrainTransform 으로 끝나므로 그
                    //   내부 clamp 밴드까지 basis 가 아닌 유효 밴드로 맞춘다. imeShrinkPx()==0
                    //   이면 centerBasisSize==viewportSize 라 이 합성은 항등 연산이다.
                    val centered = currentViewportCalculator.constrainTransform(
                        document = currentDocument,
                        transformState = currentViewportCalculator.computeInitialTransform(
                            document = currentDocument,
                            viewportSize = centerBasisSize,
                            dpi = currentDpi,
                            anchor = currentRestoreAnchor
                        ),
                        viewportSize = viewportSize,
                        dpi = currentDpi
                    )
                    if (BuildConfig.DEBUG) {
                        // 실기기 판정(IME 표출 구간 배율 불변)의 채록 근거 — basis 가
                        //   축소 전후 상수인지, 그 결과 fit(scale) 이 흔들리지 않는지를 직접 남긴다.
                        Log.d(
                            "EditorCanvas",
                            "center basis=(${centerBasisSize.width},${centerBasisSize.height}) " +
                                "shrink=${centerBasisSize.height - viewportSize.height} fit=${centered.scale}"
                        )
                        // 복원 배치 commit 채록 — page# 는 앵커에 저장된 순번을 그대로 남긴다(해상은
                        //   ViewportManagerImpl 한 곳 — 로그를 위해 해상 사본을 만들지 않는다). 이
                        //   commit 이 곧 복원 배치다(fit-whole 을 먼저 commit 하는 경로가 없다). 두 축을
                        //   다 싣는다 — 좌우 배치의 주축은 X 라 세로 성분만으로는 복원을 판정할 수 없다.
                        //   축은 같은 collect 의 currentViewportCalculator 와 같은 시점 값으로 읽는다.
                        currentRestoreAnchor?.let { anchor ->
                            Log.d(
                                "EditorCanvas",
                                "restore anchor page#=${anchor.pageIndex + 1} " +
                                    "id=${anchor.pageId.raw.take(8)} axis=$currentAppliedAxis " +
                                    "x=${anchor.point.x} y=${anchor.point.y} " +
                                    "fit=${centered.scale} offsetX=${centered.offsetX} offsetY=${centered.offsetY}"
                            )
                        }
                    }
                    transformState = centered
                    currentInitialPlacementCommit.last = trigger
                }
            }
    }

    // 직전 문서 교차축 크기 보관소 — 문서마다 **현재 크기로 seed** 한다(재-clamp effect 아래).
    //   보관소를 null 로 시작하거나 문서 키 없이 두면, 높이·폭이 우연히 같은 두 문서를 오갈 때
    //   effect 가 재발화하지 않아 새 문서의 첫 교차축 크기 변화에서 중심축 보정이 한 번 누락된다.
    //   composition 에서 읽지 않는 순수 보관소(State 아님)라 재구성 유발이 없다.
    val reclampWidthBasis = remember(document.id) {
        ContentWidthBasisHolder(ContentWidthBasis(document.id, dpi, appliedAxis, crossExtentPx))
    }

    // 방향 전환 writer — 호스트의 유효 축([pageFlowAxis])이 적용 축과 다르면 옛 축 인스턴스로 화면 중앙
    //   지점을 캡처하고, 새 축 인스턴스가 그 지점을 화면 중앙에 두는 변환(배율 유지)을 산출해 적용 축 ·
    //   변환 · 사용자 변형 래치 · 추종 억제 표지를 한 번에 쓴다 — 코루틴 안 연속 쓰기라 다음 재구성은
    //   네 값을 함께 본다("새 축 + 옛 변환" 프레임 없음). 키에 문서 id 를 둔 이유: 문서 전환으로 적용 축
    //   State 가 새로 만들어지므로(`remember(document.id)`) 옛 State 를 붙잡은 채 남지 않게 한다 —
    //   문서 전환 프레임은 적용 축이 이미 유효 축으로 다시 시작해 무동작이다.
    //   캡처가 null(측정 전 · 빈 문서)이면 축만 바꾼다 — 그 상태의 배치는 초기 배치 writer 와 재-clamp
    //   가 새 축으로 맡는다. 선언 위치는 재-clamp effect 앞이다 — 적용 축 키로 재발화하는 재-clamp 는
    //   전환 결과를 입력으로 받고, 그 결과는 이미 clamp 를 지나 항등이다.
    LaunchedEffect(pageFlowAxis, document.id) {
        val previousAxis = appliedAxis
        val nextAxis = pageFlowAxis
        if (nextAxis == previousAxis) return@LaunchedEffect
        val anchor = inputCoordinateResolverFor(previousAxis).captureViewportAnchor(
            document = currentDocument,
            transformState = transformState,
            viewportSize = viewportSize,
            dpi = currentDpi
        )
        if (anchor == null) {
            appliedAxis = nextAxis
            return@LaunchedEffect
        }
        val switched = viewportCalculatorFor(nextAxis).computeAnchorCenteredTransform(
            document = currentDocument,
            anchor = anchor,
            scale = transformState.scale,
            viewportSize = viewportSize,
            dpi = currentDpi
        )
        if (BuildConfig.DEBUG) {
            // 실기기 판정(전환 전후 화면 중앙 page · 배율 유지)의 채록 근거.
            Log.d(
                "EditorCanvas",
                "axis switch $previousAxis→$nextAxis anchor page#=${anchor.pageIndex + 1} point=${anchor.point} " +
                    "scale=${transformState.scale}→${switched.scale} " +
                    "offset (${transformState.offsetX},${transformState.offsetY})→(${switched.offsetX},${switched.offsetY})"
            )
        }
        axisSwitchFollowMark = caretFollowKeyFor(nextAxis, inputCoordinateResolverFor(nextAxis), currentDocument)
        appliedAxis = nextAxis
        transformState = switched
        userHasTransformed = true
    }

    // 재-clamp write effect — 문서·viewport 기하 변화 시 transform 을 clamp 밴드 안으로 정정 (renderer Spec §11.9.1).
    //   키 = clamp 밴드 산출 입력의 완전집합 4개 (cumulative 2산출 + viewportSize + 적용 축과 1:1).
    //   적용 축이 키인 이유: page 가 한 장이면 두 축의 누적 치수가 같아(상하 (최대 폭, 높이 합) = 좌우
    //   (폭 합, 최대 높이)) 방향 전환이 누적 치수로는 재발화를 일으키지 않는다 — 그러면 아래 직전 교차축
    //   크기 보관소가 옛 축 스냅숏으로 남아 다음 교차축 크기 변화의 중심축 보정이 한 번 빠진다.
    //   transformState 는 키가 아니다 — 제스처·center·pageJump write 는 effect 를 재발화시키지 않는다 (120Hz).
    //   userHasTransformed 는 읽기만 한다 — 중심축 보존 보정(ContentWidthReclampDecision)의 게이트다.
    //   CenterTrigger/shouldCenter 는 재사용 불가(주축 기하 미보유 + !userHasTransformed 게이트) →
    //   별도 키 effect 로 분리한다(clamp 는 매 발화 무조건, 중심축 보정만 술어로 가른다).
    //   키 변화로 재시작하는 뷰포트 writer effect 중 방향 전환 writer(바로 위) 다음 선언 — 전환으로 누적
    //   치수 · 적용 축이 바뀌어 재발화하면 전환 결과를 입력으로 받고(clamp 항등), 아래 페이지 점프·추종·
    //   되돌림 노출 effect 는 이 effect 가 먼저 commit 한 변환을 fresh read 하는 순서를 전제한다. 위의
    //   초기 center 수집 effect(`LaunchedEffect(Unit)` 의 `CenterTrigger` 수집)는 앞에 선언되지만
    //   이 순서 밖이다.
    LaunchedEffect(cumulativeContentHeightPx, cumulativeContentWidthPx, viewportSize, appliedAxis) {
        // 문서 교차축 크기 변화 시 확대 상태의 교차축 중심축을 고정한다 — CenterTrigger 재-fit 과의
        //   이중 적용은 `userHasTransformed=false` 구간을 배제하는 술어가 effect 실행 순서와
        //   무관하게 막는다(그 구간은 CenterTrigger 가 절대값을 쓴다).
        val previous = reclampWidthBasis.last
        val current = ContentWidthBasis(currentDocument.id, currentDpi, currentAppliedAxis, currentCrossExtentPx)
        reclampWidthBasis.last = current
        // 위 CenterTrigger 수집 effect 의 center write(`transformState = centered`)와 동형의
        //   직접 set — 콜백(onViewportTransform) 미경유 (self-trip 차단).
        transformState = if (
            ContentWidthReclampDecision.keepsCenterAxis(previous, current, userHasTransformed)
        ) {
            val before = transformState
            val kept = currentViewportCalculator.constrainTransformKeepingCenterAxis(
                document = currentDocument,
                transformState = transformState,
                previousCrossExtentPx = previous!!.crossExtentPx,
                viewportSize = viewportSize,
                dpi = currentDpi
            )
            if (BuildConfig.DEBUG) {
                Log.d(
                    "EditorCanvas",
                    "reclamp keep-axis ${current.axis} cross ${previous.crossExtentPx}→${current.crossExtentPx} " +
                        "offset (${before.offsetX},${before.offsetY})→(${kept.offsetX},${kept.offsetY})"
                )
            }
            kept
        } else {
            currentViewportCalculator.constrainTransform(
                document = currentDocument,
                transformState = transformState,
                viewportSize = viewportSize,
                dpi = currentDpi
            )
        }
    }

    // 가시 [PageViewport] list — culling 의 주축 offset 은 [transformState] 에서 읽는다
    //   (page scroll = TransformState 단독 SSoT). 변환 · viewport 크기가 바뀌면 다시 산출하되, 같은 페이지 · 같은 원점이면
    //   직전 목록 인스턴스를 그대로 쓴다([ViewportPagesReuse]) — 목록 인스턴스가 콘텐츠 Canvas 그리기 람다의 키 가운데
    //   하나라, 가시 페이지가 그대로인 pan · 확대 프레임에 목록 때문에 본문을 다시 기록하지 않는다.
    //
    // 산출은 파생 상태다 — 변환은 pan · pinch 프레임마다 바뀌지만 이 본문은 변환을 읽지 않고 목록 값만 읽는다. 같은 인스턴스면
    //   파생 값이 같아 본문을 무효화하지 않으므로, 가시 페이지가 그대로인 프레임에는 이 함수가 다시 구성되지 않는다. 목록은
    //   위임(`by`)이 아니라 `.value` 로 한 번 읽어 지역 값으로 둔다 — 위임 지역값을 람다가 참조하면 람다는 목록이 아니라
    //   State 객체를 캡처해, 콘텐츠 Canvas 그리기 람다의 키에서 목록 정체성이 빠진다.
    val viewportPagesReuse = remember { ViewportPagesReuse() }
    val viewportPagesState: State<List<PageViewport>> = remember(document, dpi, appliedAxis, viewportCalculator) {
        derivedStateOf {
            // 재산출 횟수가 프레임 측정의 지표다(구간은 변환 · viewport 크기 · 문서 · dpi · 축이 바뀐 뒤 다시 산출할 때만 생긴다)
            trace(TraceSectionNames.PAGE_VIEWPORTS) {
                viewportPagesReuse.reuseIfSame(
                    viewportCalculator.getPageViewports(
                        document = document,
                        transformState = transformState,
                        viewportSize = viewportSize,
                        dpi = dpi
                    )
                )
            }
        }
    }
    val viewportPages: List<PageViewport> = viewportPagesState.value

    // 보이는 페이지 집합 — 원본 상주 관리자의 입력. 가시 페이지가 그대로면 목록 인스턴스가 같아 다시 산출하지 않고, 페이지가
    //   바뀌어도 집합이 같으면 키가 같아 다시 넘기지 않는다.
    val visiblePageIds = remember(viewportPages) { viewportPages.mapTo(HashSet()) { it.page.id } }
    LaunchedEffect(editorViewModel, visiblePageIds) { editorViewModel?.onVisiblePagesChanged(visiblePageIds) }

    // 원본 비트맵 보존 범위 — 가시 페이지의 이미지 전부 + 화면 주축 구간을 양쪽으로 넓힌 띠에 걸친 이미지 + 배치 고스트의
    //   이미지. 보존 범위의 원본 비트맵은 캐시의 LRU 가 밀어내지 않아, 조금 스크롤했다 돌아와도 LOD 가 다시 보이지 않는다.
    //   변환 · viewport 크기 · 문서 · 가시 페이지 · 고스트가 바뀔 때마다 다시 계산하되 집합이 같으면 넘기지 않는다. 문서는
    //   편집마다 효과를 다시 띄우지 않게 키가 아니라 State 로 읽고, 가시 페이지는 콘텐츠 Canvas 가 그리는 목록을 그대로 읽는다.
    //   가시 페이지 State 와 고스트 State 는 문서 · ViewModel 이 바뀌면 새 인스턴스라 효과가 뜰 때의 인스턴스에 묶이지 않게
    //   홀더로 지금의 State 를 읽는다. 그리기 State 를 쓰지 않으므로 재구성 · 재기록을 만들지 않는다.
    val currentViewportPagesState by rememberUpdatedState(viewportPagesState)
    val currentPlacementGhostState by rememberUpdatedState(placementGhostState)
    LaunchedEffect(screenOriginalBitmaps, dpi, viewportCalculator) {
        val bitmaps = screenOriginalBitmaps ?: return@LaunchedEffect
        snapshotFlow {
            val visiblePages = currentViewportPagesState.value
            val keys = viewportCalculator.visibleMainRangeContentPx(transformState, viewportSize)?.let { visible ->
                val band = retentionBand(visible)
                originalBitmapRetentionKeys(
                    visiblePages = visiblePages,
                    bandPages = viewportCalculator.getPageViewportsInMainRange(currentDocument, band, dpi),
                    band = band,
                    axis = viewportCalculator.axis,
                    dpi = dpi,
                )
            } ?: emptySet()
            currentPlacementGhostState?.value?.element?.body?.let { keys + it } ?: keys
        }
            .distinctUntilChanged()
            .collect { bitmaps.retain(it) }
    }

    // 가시 페이지 사각형(content px) — 페이지 chrome 레이어와 이미지 배치 dim 이 함께 읽는다. 가시 페이지 · dpi 가 같으면 같은
    //   목록 인스턴스를 넘겨, 다른 상태로 이 함수가 다시 구성될 때 chrome 레이어가 따라 다시 그리지 않는다.
    val visiblePageRects = remember(viewportPages, dpi) { visiblePageRectsContentPx(viewportPages, dpi) }

    // ============================================================================
    // 스포이드 그림 provider 등록 — 색상 팔레트 스포이드가 진입 순간 한 번 부르면 지금 viewport 로
    //   효과 없는 문서 그림과 고를 영역을 만들어 준다(captureDocumentColorSnapshot). 람다는 부를 때마다
    //   최신 문서 · 가시 페이지 · 변환 · viewport 크기 · 화면 원점을 읽어 새 그림을 만든다 — 그림은
    //   팔레트가 모드를 나갈 때 해제하므로 캐시하지 않는다. 컴포지션을 나가면 null 로 해제한다.
    //   팔레트의 코루틴(스포이드 항목 탭)에서 불린다 — 그림은 원본으로 그려야 색이 맞으므로, 보이는 페이지의 원본이
    //   메모리에 오를 때까지 기다린 뒤(원본을 읽지 못하면 null — 팔레트는 격자 카드에 머문다) main 에서 그린다.
    //   기다린 사이 화면이 바뀌었으면 그 시점의 값을 읽는다(current* 홀더).
    // ============================================================================
    val currentViewportPages by rememberUpdatedState(viewportPages)
    val currentMediaContext by rememberUpdatedState(mediaContext)
    val currentEditorViewModel by rememberUpdatedState(editorViewModel)
    val currentOnDocumentColorSnapshotProviderChanged by rememberUpdatedState(onDocumentColorSnapshotProviderChanged)
    val currentScreenOriginalBitmaps by rememberUpdatedState(screenOriginalBitmaps)
    DisposableEffect(Unit) {
        val provider: suspend () -> DocumentColorSnapshot? = provider@{
            val pages = currentViewportPages.mapTo(HashSet()) { it.page.id }
            try {
                withMainResume {
                    currentEditorViewModel?.awaitOriginals(pages)
                    // 원본이 오른 뒤 보이는 이미지의 원본 비트맵 준비를 기다린다 — 준비 전이면 그림이 LOD 색을 담는다
                    currentScreenOriginalBitmaps?.awaitDecoded(
                        visibleImageOriginals(currentViewportPages, currentMediaContext, currentAppliedAxis),
                        currentMediaContext.bodies
                    )
                }
            } catch (e: BodyUnavailableException) {
                return@provider null
            }
            captureDocumentColorSnapshot(
                document = currentDocument,
                viewportPages = currentViewportPages,
                transformState = transformState,
                viewportSize = viewportSize,
                viewportOriginOnScreen = IntOffset(viewportOriginOnScreenRecord[0], viewportOriginOnScreenRecord[1]),
                mediaContext = currentMediaContext,
                renderingPipeline = renderingPipeline,
                inputCoordinateResolver = currentInputCoordinateResolver,
            )
        }
        currentOnDocumentColorSnapshotProviderChanged(provider)
        onDispose { currentOnDocumentColorSnapshotProviderChanged(null) }
    }

    // currentPage 파생 — 뷰포트 중앙점을 포함하는 페이지 (viewportPages 기반, 주축 판정).
    //   파생 위치는 이 지점 단일 (다른 곳의 재유도는 SSoT 이중화이므로 금지). 중앙점의 content 좌표
    //   산출은 domain 역변환 (TransformState.screenToContent) 을 재사용한다 — 산식을 손으로
    //   다시 쓰지 않는다 (재유도 금지). center-pivot 에서 화면 중앙은 고정점이므로 결과는
    //   scale 무관이나, 이 값 자체를 재유도하지 않고 순수 inverse 호출로 얻는다.
    //   포함 판정에 페이지 주축 길이가 불필요한 이유: 가시 페이지는 주축으로 연속이고 중앙점은 viewport
    //   안이므로 포함 페이지 = "원점 주축 성분 ≤ 중앙점 주축 성분인 마지막 가시 페이지" 로 닫힌다(상하 =
    //   Y, 좌우 = X). 교차축은 보지 않는다 — 크기가 작은 page 옆 교차축 회색도 그 page 소속이다. 중앙점이
    //   첫 가시 페이지 주축 시작보다 앞인 경우는 `?: first()` 로 첫 가시 페이지 귀속 — pan 경계가 화면
    //   중앙을 문서 범위 안에 두므로 방어 갈래다.
    //   산출은 파생 상태다 — 변환이 바뀌는 프레임에도 이 본문은 결과 페이지 id 만 읽어, 같은 페이지면 다시 구성되지 않는다. 목록은 파생
    //   목록 State 를 읽는다(지역 viewportPages 를 캡처하면 첫 구성의 목록에 고정된다).
    val currentVisiblePageIdState: State<PageId?> = remember(viewportPagesState) {
        derivedStateOf {
            val pages = viewportPagesState.value
            if (pages.isEmpty()) null
            else {
                val pivot = ViewportPivot.center(viewportSize)
                val (centerContentX, centerContentY) = transformState.screenToContent(
                    screenX = pivot.x,
                    screenY = pivot.y,
                    transformOriginX = pivot.x,
                    transformOriginY = pivot.y
                )
                val centerMain = appliedAxis.main(centerContentX, centerContentY)
                (pages.lastOrNull { appliedAxis.main(it.pageOriginContentPx.x, it.pageOriginContentPx.y) <= centerMain }
                    ?: pages.first()).page.id
            }
        }
    }
    val currentVisiblePageId: PageId? = currentVisiblePageIdState.value
    // 변화 기반 상향 통지 — 페이지 경계 교차 시에만 발화 (keyed LaunchedEffect). pan 프레임마다
    //   EditorScreen (3단 레이아웃 조상) 재구성을 유발하지 않는다 (120Hz 목표 보존).
    LaunchedEffect(currentVisiblePageId) {
        currentVisiblePageId?.let(onCurrentPageChanged)
    }

    // 명령 뒤 화면 유지 앵커 provider — 화면(EditorScreen)이 페이지 명령 dispatch 직전에 불러 그 순간의
    //   화면 중앙을 캡처한다(ADR-0234). 기준 페이지는 위 currentVisiblePageId(사이드바 하이라이트의
    //   원천)라 앵커 페이지가 하이라이트와 갈리지 않는다. 내용 앵커는 같은 세대 currentLayoutEngine
    //   으로 캡처한다(null 이면 page 앵커만). 등록 · 해제 형태는 스포이드 provider 와 같다. 버튼 tap
    //   시점에만 불리므로 프레임 경로 밖이다.
    val currentVisiblePageIdForHold by rememberUpdatedState(currentVisiblePageId)
    val currentOnViewportAnchorProviderChanged by rememberUpdatedState(onViewportAnchorProviderChanged)
    DisposableEffect(Unit) {
        val provider: () -> ViewportHoldAnchor? = provider@{
            val pageId = currentVisiblePageIdForHold ?: return@provider null
            val page = currentInputCoordinateResolver.captureViewportAnchorOn(
                document = currentDocument,
                pageId = pageId,
                transformState = transformState,
                viewportSize = viewportSize,
                dpi = currentDpi
            ) ?: return@provider null
            val text = currentLayoutEngine?.let { captureTextViewportAnchor(currentDocument, it, page) }
            ViewportHoldAnchor(page = page, text = text)
        }
        currentOnViewportAnchorProviderChanged(provider)
        onDispose { currentOnViewportAnchorProviderChanged(null) }
    }

    // 사이드바 → 뷰포트 하향 요청 소비 — 페이지 점프 (단발 요청 이벤트, 주축 중앙 배치 · 교차축 보존).
    //   요청 State 하향 + 처리 콜백 상향 프로토콜 (selectedElementContextMenuRequest 동형).
    //   측정 게이트: viewportSize 가 아직 0(width 또는 height)이면 보류한다(clear 하지 않음) —
    //   CenterTriggerDecision.shouldCenter 와 동일 측정 조건(width>0 && height>0)을 공유한다.
    //   viewportSize 는 State 이므로 측정 완료 시 key 재발화로 자동 재시도한다 — snapshotFlow
    //   불요(본 effect 는 key 재시작형이라 stale 이 원천 불가).
    //   base 분기: [InitialPlacementBaseDecision] 이 현재 변환을 쓸지(사용자 조작 후, 또는
    //   초기 배치 writer 의 마지막 commit 이 지금 트리거와 여전히 같을 때) 초기 배치를
    //   재산출할지(첫 commit 전, 또는 commit 이후 기준 입력이 바뀌었을 때) 가른다 — center
    //   write 가 아직 진행되지 않은 상태에서 첫 점프가 발생해도(첫 렌더 직후부터 키 입력이
    //   가능하므로 일어날 수 있다) 초기 중앙 정렬이 소실되지 않는다. 재산출 분기의
    //   viewportSize 인자는 [centerBasisSize](IME 이전 측정 크기)다 — center write 가 commit
    //   하는 기준 transform 과 동일 basis 여야 한다.
    LaunchedEffect(pageJumpRequest, viewportSize) {
        val request = pageJumpRequest ?: return@LaunchedEffect
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return@LaunchedEffect
        val currentTrigger = CenterTrigger(
            viewportWidth = centerBasisSize.width,
            viewportHeight = centerBasisSize.height,
            crossExtentPx = currentCrossExtentPx,
            axis = currentAppliedAxis,
            userHasTransformed = false,
            documentId = currentDocument.id
        )
        val base = if (
            InitialPlacementBaseDecision.usesCurrentTransform(
                userHasTransformed = userHasTransformed,
                committed = initialPlacementCommit.last,
                current = currentTrigger
            )
        ) {
            transformState
        } else {
            currentViewportCalculator.computeInitialTransform(
                document = currentDocument,
                viewportSize = centerBasisSize,
                dpi = currentDpi,
                anchor = currentRestoreAnchor
            )
        }
        transformState = currentViewportCalculator.computePageJumpTransform(
            document = currentDocument,
            targetPageId = request,
            currentTransform = base,
            viewportSize = viewportSize,
            dpi = currentDpi
        )
        // 페이지 점프의 center write 도 사용자 변형과 동급으로 처리한다 — 콜백(onViewportTransform)
        //   미경유 직접 set 이므로 self-trip 이 없다 — 점프는 gesture 경로가 아니다.
        userHasTransformed = true
        onPageJumpHandled()
    }

    // 커서 추종 스크롤 — [caretFollowKey] 재시작형 keyed effect.
    //   선언 순서 = 재-clamp(위 `LaunchedEffect(cumulativeContentHeightPx, …)`) → 페이지 점프
    //   (위 `LaunchedEffect(pageJumpRequest, …)`) → 추종(본 effect) — 같은 프레임 write 순서를
    //   고정한다(renderer Spec §20.3 출발점 무관성: 정렬 결과는 출발 offsetY 와 무관하므로
    //   순서와 무관하게 최종값이 수렴한다). `transformState` 는 effect 본문에서 fresh read 만
    //   하고 key 에는 포함하지 않는다 — 포함하면 write 가 재발화를 유발해 자기 루프가 된다.
    //
    //   무동작 규칙 10종(순서대로) — 1: 키 미해상(caret 미해상) 2: 문서당 첫 non-null 관측(arming,
    //   로드·복구·재생성 프레임은 초기 배치 소유) 3: 포인터 배치 커서(소진은 규칙 1 통과 뒤
    //   — 키가 non-null 로 관측된 프레임에서만 마크를 소비해야 모드 전환·문서 전이창의 중간 null
    //   이 마크를 조용히 삼키는 경로와, 마크가 무한 존속해 같은 커서의 정당한 후속 rect 변화까지
    //   억제하는 경로를 모두 피한다. 축 전환 억제 표지도 같은 자리에서 같은 방식으로 소비한다 —
    //   [axisSwitchFollowMark]) 4: 비-TextInput 모드(발화는 TextInput 한정이나
    //   [caretPosition] 해상 자체는 모드 무관 상시다) 5: viewport 미측정 6: 산출된 target 이 base
    //   와 동일(두 축 모두 여백 밴드 안, 또는 pan 경계가 정렬 목표를 현재 값으로 되돌림 — 예: 교차축 중앙
    //   수렴 — write 0·래치 0.
    //   동일값에 래치를 세우면 이후 split-view 재measure 의 초기 center 가 영구 소진된다)
    //   7: 선택 활성 프레임(비-collapsed 선택 하이라이트가 보이는 프레임은 caret·선택
    //   하이라이트 동시 표시 차단 게이트로 caret 이 그려지지 않으므로 추종의 시각 목표가 없다. 술어는 `selectionFragments` 다 — caret
    //   비표시 조건은 `selectionFragments.isNotEmpty() ∪ !imeSessionActive` 다 — 추종 억제
    //   술어와 동연이 아니다. 세션 비활성은 추종 억제 조건이 **아니다** — 비활성 중 Undo/Redo 로 caret 이
    //   이동하면 추종은 그대로 발화한다(AppBar Undo 와 동형)). 8: 선택 드래그 진행 프레임
    //   (`selectionDragActive` — 핸들을 잡아 끄는 동안은 focus 가 매 프레임 이동해도 시각 목표가
    //   드래그 자체이지 caret 추종이 아니다. release 로 내려가면 다음 caretFollowKey 갱신부터
    //   다시 발화한다). 9: 되돌림(Undo/Redo) 지점 노출 요청 미소진 프레임(그 프레임의 뷰포트
    //   배치는 reveal effect 한 경로만 소유한다 — reveal effect(아래, 본 effect 바로 뒤에 선언)가
    //   같은 프레임에 되돌림 밴드로 이동하므로, 추종이 먼저 caret 밴드로 write 하면 두 목표가
    //   경합한다. 술어는 `currentRevealRequest`(fresh read) — reveal effect 가 같은 프레임에
    //   `onRevealHandled()` 로 소진하므로 억제는 되돌림 프레임 1개에 한정된다).
    //   10: 페이지 명령(삭제 · LAYOUT 적용) 화면 유지 요청 미소진 프레임(그 명령이 커서 좌표를 옮겨도
    //   — 커서 장보다 앞 장의 삭제 · 용지 변경으로 커서 장 원점이 이동 — 화면은 명령 전 화면 중앙
    //   자리에 남는다, ADR-0234. 그 프레임의 배치는 hold effect(아래, reveal effect 뒤에 선언) 한
    //   경로만 소유한다. 술어는 `currentViewportHoldRequest`(fresh read) — hold effect 가 같은 프레임에
    //   `onViewportHoldHandled()` 로 소진하므로 억제는 명령 프레임 1개에 한정된다. ViewModel 은 다음
    //   dispatch 진입 때도 미소진 요청을 지운다).
    //   규칙 1~6 의 순서는 규범이고 7 · 8 · 9 · 10 은 그 뒤에 둔다 — 규칙 6 이 순수
    //   산출(write 0)이므로 그 뒤에 두어도 write 도달 여부는 바뀌지 않는다.
    //   ⑨ · ⑩ 을 아래 `BuildConfig.DEBUG` 채록 블록보다 **앞**에 두는 배치는 임의 선택이 아니다 —
    //   `"follow offsetY "` 채록은 추종이 write 에 도달했는지의 유일한 외부 관측점이라, ⑨ 를
    //   채록 뒤에 두면 skip 프레임에도 로그가 남아 그 관측이 무너진다(가드
    //   `UndoRevealGuardTest` 의 G-R9 leg ②가 이 로그의 부재로 ⑨ 를 단독 판별한다).
    LaunchedEffect(caretFollowKey) {
        val pointerOrigin = pointerPlacedCursor != null && pointerPlacedCursor == currentCursor
        val axisSwitchOrigin = axisSwitchFollowMark != null && axisSwitchFollowMark == caretFollowKey
        val key = caretFollowKey ?: return@LaunchedEffect                              // 규칙 1
        pointerPlacedCursor = null                                                     // 마크 소진(규칙 1 뒤)
        axisSwitchFollowMark = null                                                    // 전환 표지 소진(같은 자리)
        if (!followArmed) {
            followArmed = true
            return@LaunchedEffect                                                      // 규칙 2
        }
        if (pointerOrigin) return@LaunchedEffect                                       // 규칙 3
        if (axisSwitchOrigin) return@LaunchedEffect                                    // 규칙 3 (축 전환)
        if (currentInputMode !is InputMode.TextInput) return@LaunchedEffect            // 규칙 4
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return@LaunchedEffect // 규칙 5
        // base 분기 — [InitialPlacementBaseDecision]: 초기 배치 writer 의 마지막 commit 이 지금
        //   트리거와 여전히 같으면 화면에 보이는 현재 변환을 그대로 쓰고(재산출은 문서 구조가
        //   그 사이 바뀌었을 때 다른 값을 낼 수 있어 "화면에 보이지 않는 기준값" 이 될 위험이
        //   있다), 다르면 재산출한다. 재산출 분기의 viewportSize 인자는 [centerBasisSize](IME
        //   이전 측정 크기)다 — center write 가 commit 하는 기준 transform 과 동일 basis 여야 한다.
        val currentTrigger = CenterTrigger(
            viewportWidth = centerBasisSize.width,
            viewportHeight = centerBasisSize.height,
            crossExtentPx = currentCrossExtentPx,
            axis = currentAppliedAxis,
            userHasTransformed = false,
            documentId = currentDocument.id
        )
        val base = if (
            InitialPlacementBaseDecision.usesCurrentTransform(
                userHasTransformed = userHasTransformed,
                committed = initialPlacementCommit.last,
                current = currentTrigger
            )
        ) {
            transformState
        } else {
            currentViewportCalculator.computeInitialTransform(
                document = currentDocument,
                viewportSize = centerBasisSize,
                dpi = currentDpi,
                anchor = currentRestoreAnchor
            )
        }
        val target = currentViewportCalculator.computeBringIntoViewTransform(
            document = currentDocument,
            pageId = key.pageId,
            rectPageLocal = key.rect,
            currentTransform = base,
            viewportSize = viewportSize,
            dpi = currentDpi
        )
        if (target == base) return@LaunchedEffect                                      // 규칙 6
        if (currentSelectionFragments.isNotEmpty()) return@LaunchedEffect              // 규칙 7
        if (currentSelectionDragActive) return@LaunchedEffect                          // 규칙 8
        if (currentRevealRequest != null) return@LaunchedEffect                        // 규칙 9
        if (currentViewportHoldRequest != null) return@LaunchedEffect                  // 규칙 10
        if (BuildConfig.DEBUG) {
            // offsetX 는 실기기 판정(두 축 최소 이동)의, scale/vpH 는 실기기 판정(IME 축소 구간에서 배율
            //   불변)의 채록 근거다. 접두 "follow offsetY " 와 그 뒤 첫 값(기준 offsetY)은 가드가 파싱한다.
            //   scale 은 이 프레임에 commit 되는 target.scale, vpH 는 유효(축소) viewportSize.height.
            Log.d(
                "EditorCanvas",
                "follow offsetY ${base.offsetY}→${target.offsetY} offsetX ${base.offsetX}→${target.offsetX} " +
                    "key=(page=${key.pageId.raw.take(8)}," +
                    "rect=${key.rect},pageMain=${key.pageMainOriginPx}) scale=${target.scale} vpH=${viewportSize.height}"
            )
        }
        transformState = target                                                       // 직접 set(self-trip 차단)
        userHasTransformed = true                                                     // 사용자 변형 동급 래치
    }

    // 되돌림(Undo/Redo) 지점 노출 — 요청 소비 + 뷰포트 이동 + 강조 대상 갱신. 선언 위치는 위
    //   추종 effect **바로 뒤** — 재-clamp → 페이지 점프 → 추종 → reveal 순서를 고정한다.
    //   `revealRequest`/`viewportSize` 를 key 로 두는 재시작형 effect(페이지 점프 effect 와
    //   동형) — `RevealRequest.sequence` 가 요청마다 바뀌므로 같은 대상값이 연속돼도 매 회
    //   재시작한다.
    var revealHighlight by remember { mutableStateOf<RevealHighlight?>(null) }
    LaunchedEffect(revealRequest, viewportSize) {
        val request = revealRequest ?: return@LaunchedEffect                           // 요청 없음 — 무동작
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return@LaunchedEffect // viewport 미측정 — 미소진 유지(재측정 시 재시도)
        val resolvedLayoutEngine = currentLayoutEngine ?: return@LaunchedEffect
        val geometry = resolveRevealGeometry(request.target, currentDocument, resolvedLayoutEngine)
        if (geometry == null) {
            if (BuildConfig.DEBUG) {
                // 접두 "reveal " — 추종 채록("follow offsetY ")과 겹치지 않는다(`UndoRevealGuardTest`
                //   의 G-R9 leg ②가 추종 채록의 부재를 이 접두 매칭으로 판정하므로, 겹치면 그 가드가
                //   무너진다). 기하 미해상은 사용자에게 "안 움직임" 과 구별되지 않으므로 무징후로 두지
                //   않는다. 요청 자체가 없는 공집합 갈래는 이 프레임에 진입하지 않는다 — 여기 닿는
                //   null 은 전부 진짜 미해상(대상 페이지 소멸 · caret 미해상 · 문단 id 소멸)이다.
                Log.d("EditorCanvas", "reveal geometry unresolved target=${request.target}")
            }
            onRevealHandled()                                                          // 진짜 미해상만 여기서 소진
            return@LaunchedEffect
        }
        if (BuildConfig.DEBUG) {
            // 접두 "reveal band " — "reveal geometry unresolved "·"reveal geometry fallback "·
            //   "follow offsetY " 어느 것과도 겹치지 않는다. 해상이 성공한 모든 경로(폴백 포함)에
            //   공통으로 찍혀, 실기기에서 "무엇이 어느 페이지로 착지했는가" 를 스크린샷 없이
            //   로그만으로 판정하는 유일한 앵커다.
            val pageNumber = currentDocument.pages.indexOfFirst { it.id == geometry.bandPageId } + 1
            Log.d(
                "EditorCanvas",
                "reveal band resolution=${geometry.resolution} page#=$pageNumber bandRect=${geometry.bandRect}"
            )
        }
        if (geometry.resolution == RevealResolution.TEXT_COLLAPSED_FALLBACK && BuildConfig.DEBUG) {
            // 접두 "reveal geometry fallback " — 0 자 되돌림 대상(붕괴 span)이 caret 줄 × 측정
            //   폭 폴백으로 해상됐다는 채록. 위 "unresolved" 와 다른 접두를 써서 두 사건을
            //   실기기 로그에서 구별한다.
            Log.d("EditorCanvas", "reveal geometry fallback bandRect=${geometry.bandRect}")
        }
        // base 분기 — 위 추종 effect 와 같은 [InitialPlacementBaseDecision] 판정(초기 배치
        //   writer 의 마지막 commit 이 지금 트리거와 여전히 같으면 화면에 보이는 현재 변환,
        //   다르면 재산출). 재산출 분기의 viewportSize 인자는 [centerBasisSize] 다 — center
        //   write 가 commit 하는 기준 transform 과 같은 basis 여야 한다(IME 미표출 프레임에서는
        //   `centerBasisSize == viewportSize` 라 이 인자 선택이 항등이다). 이동 산출 자체의
        //   viewportSize 인자는 아래 호출처럼 유효(축소) 높이를 쓴다.
        val currentTrigger = CenterTrigger(
            viewportWidth = centerBasisSize.width,
            viewportHeight = centerBasisSize.height,
            crossExtentPx = currentCrossExtentPx,
            axis = currentAppliedAxis,
            userHasTransformed = false,
            documentId = currentDocument.id
        )
        val base = if (
            InitialPlacementBaseDecision.usesCurrentTransform(
                userHasTransformed = userHasTransformed,
                committed = initialPlacementCommit.last,
                current = currentTrigger
            )
        ) {
            transformState
        } else {
            currentViewportCalculator.computeInitialTransform(
                document = currentDocument,
                viewportSize = centerBasisSize,
                dpi = currentDpi,
                anchor = currentRestoreAnchor
            )
        }
        val target = currentViewportCalculator.computeBringIntoViewTransform(
            document = currentDocument,
            pageId = geometry.bandPageId,
            rectPageLocal = geometry.bandRect,
            currentTransform = base,
            viewportSize = viewportSize,
            dpi = currentDpi
        )
        if (target != base) {
            transformState = target                                                    // 직접 set(self-trip 차단)
            userHasTransformed = true
        }
        // 이동과 강조의 분리 — 위 이동이 0(target == base)이어도 강조는 발화한다("이미 화면
        //   안이면 이동하지 않는다" 와 "변경 영역이 강조된다" 는 별개 요구이기 때문이다).
        revealHighlight = RevealHighlight(request.sequence, geometry.bands)
        onRevealHandled()                                                              // 요청 소진
    }

    // 페이지 명령 뒤 화면 유지 — 요청 소비 + 앵커 중앙 배치(ADR-0234). 선언 위치는 위 reveal effect
    //   **뒤** — 재-clamp → 페이지 점프 → 추종 → reveal → hold 순서를 고정해, 명령 프레임의 마지막
    //   write 가 이 effect 다(같은 프레임 재-clamp 결과를 덮는다 — 산출이 이미 constrainTransform 을
    //   지나 재-clamp 와 충돌하지 않는다). 추종은 규칙 ⑩이 그 프레임에 건너뛴다.
    //   앵커: 내용 앵커가 지금 문서에서 해상되면(보던 글자가 옮겨 간 페이지 · 자리) 그 자리, 아니면 page
    //   앵커(페이지가 사라졌으면 평탄 순번 폴백 — 삭제한 슬롯). 배율은 유지한다.
    //   측정 게이트: viewportSize 가 0 이면 보류(소진 안 함) — 측정 뒤 key 재발화로 재시도한다.
    LaunchedEffect(viewportHoldRequest, viewportSize) {
        val request = viewportHoldRequest ?: return@LaunchedEffect                     // 요청 없음 — 무동작
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return@LaunchedEffect // viewport 미측정 — 미소진 유지
        val textAnchor = request.anchor.text?.let { text ->
            currentLayoutEngine?.let { resolveTextViewportAnchor(currentDocument, it, text) }
        }
        val anchor = textAnchor ?: request.anchor.page
        val target = currentViewportCalculator.computeAnchorCenteredTransform(
            document = currentDocument,
            anchor = anchor,
            scale = transformState.scale,
            viewportSize = viewportSize,
            dpi = currentDpi
        )
        if (BuildConfig.DEBUG) {
            // 접두 "hold " — "follow offsetY " · "reveal " 과 겹치지 않는다. 실기기에서 명령 뒤 화면이
            //   어느 페이지 · 어느 앵커로 배치됐는지 로그만으로 판정하는 앵커다.
            Log.d(
                "EditorCanvas",
                "hold anchor=${if (textAnchor != null) "text" else "page"} page#=${anchor.pageIndex + 1} " +
                    "point=${anchor.point} offset (${transformState.offsetX},${transformState.offsetY})→" +
                    "(${target.offsetX},${target.offsetY})"
            )
        }
        transformState = target                                                        // 직접 set(self-trip 차단)
        userHasTransformed = true
        onViewportHoldHandled()                                                        // 요청 소진
    }

    // 뷰포트 이탈 캡처 — `ON_PAUSE`(NavBackStackEntry 수명 — 앱 전환·Library 이동·구성 변경
    //   재생성·SAF 피커 진입에서 선행) 와 composition 이탈(`onDispose` — 뒤로 가기·재생성) 에서
    //   pull 캡처한다. transform 을 쓰지 않는다(writer 가 아니다) — 판정 결과만 상향 통지한다.
    //   fresh read: [transformState]/[viewportSize]/[userHasTransformed] 는 State 라 직접 읽어도
    //   항상 최신이고, [currentDocument]/[currentDpi]/[currentRestoreAnchor] 는 composable
    //   파라미터라 홀더로 읽는다(Compose stale closure 표준 함정 회피).
    val captureLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(captureLifecycleOwner) {
        fun captureAndDispatch(trigger: String) {
            val captured = currentInputCoordinateResolver.captureViewportAnchor(
                document = currentDocument,
                transformState = transformState,
                viewportSize = viewportSize,
                dpi = currentDpi
            )
            val decision = ViewportAnchorCaptureDecision.decide(
                userHasTransformed = userHasTransformed,
                hasRestoreAnchor = currentRestoreAnchor != null,
                captured = captured
            )
            if (BuildConfig.DEBUG) {
                val (label, pageNumber) = when (decision) {
                    is ViewportAnchorCaptureOutcome.Record -> "Record" to (decision.anchor.pageIndex + 1)
                    ViewportAnchorCaptureOutcome.Retain -> "Retain" to currentRestoreAnchor?.pageIndex?.plus(1)
                    ViewportAnchorCaptureOutcome.Clear -> "Clear" to null
                }
                Log.d(
                    "EditorCanvas",
                    "anchor capture decision=$label trigger=$trigger page#=${pageNumber ?: "-"}"
                )
            }
            when (decision) {
                is ViewportAnchorCaptureOutcome.Record -> currentOnViewportAnchorCaptured(decision.anchor)
                ViewportAnchorCaptureOutcome.Retain -> Unit
                ViewportAnchorCaptureOutcome.Clear -> currentOnViewportAnchorCaptured(null)
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                captureAndDispatch("pause")
            }
        }
        captureLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            captureLifecycleOwner.lifecycle.removeObserver(observer)
            captureAndDispatch("dispose")
        }
    }

    // outer Box (viewport) — viewport pixel size SSoT (.onSizeChanged) + viewport clip 면
    //   (.clipToBounds()). pan / zoom gesture 흡수는 outer Box 가 보유하지 않는다 — viewport
    //   변형은 단일 [EditorInputLayer] 펌프가 합류 지점(1-finger Touch pan + 2-finger pinch zoom +
    //   pan)으로 수집해 `onViewportTransform` 콜백으로 본 Composable 의 transformState 를 갱신한다.
    Box(
        modifier = modifier
            // viewport clip 면 — 캔버스 콘텐츠는 자기 viewport rect 를 넘지 않는다. viewport
            //   clip 의 소유자는 이 Editor 합성층(outer Box)이며, Renderer 는 viewport clip 을
            //   분배하지 않는다.
            //   회귀 가드가 봉인하는 것은 표기 형태가 아니라 **값과 소유 노드**다 — VIEWPORT_BOX
            //   노드의 modifier 체인에 `clip = true` + 나머지 전부 기본값인 GraphicsLayerElement
            //   원소가 잔존하는지를 값 동치(equals — 필드별 비교)로 단언한다. `clipToBounds()` 는
            //   `graphicsLayer(clip = true)` 의 별칭이므로(1.7.3 바이트코드 실측: ClipKt →
            //   GraphicsLayerModifierKt.graphicsLayer, clip 만 비-기본값) 그 둘 사이의 재작성은
            //   값이 같아 가드가 GREEN 을 유지한다. 반면 아래 inner graphicsLayer 에 `clip = true`
            //   를 접어 넣는 재작성은 소유 노드와 파라미터 조합이 모두 달라 가드가 RED 다 —
            //   금지 조건(inner graphicsLayer 인자 삽입 금지)의 실효 근거는 이쪽이다.
            //   기제: layout 무부작용(constraints 통과·identity transform) + 하드웨어 RenderNode
            //   rect clip(offscreen 버퍼 아님) + 자식 hit-test 동시 게이트 + 자기 clip 은 자기
            //   bounds 에 무영향(`rectInParent` 의 자기 교집합 = 항등 — clipped/unclipped 분기는
            //   자손 노드에서만 관측된다). 네 기제와 equals 동치 모두 Compose UI 1.7.3 바이트코드
            //   실측 전제이며, BOM 상향 시 전량 재확인한다.
            .clipToBounds()
            .testTag(EditorCanvasTestTags.VIEWPORT_BOX)
            .onSizeChanged { newSize ->
                viewportSize = newSize
                // imeShrinkPx() 는 이 콜백 안에서만 호출한다 — 그래야 이 프레임의 layout
                //   축소량과 같은 프레임의 인셋 증분이 짝을 이뤄 basis 가 애니메이션 내내
                //   상수로 유지된다 — 값 파라미터가 아닌 지연 람다를 쓰는 이유다.
                centerBasisSize = IntSize(newSize.width, newSize.height + imeShrinkPx())
            }
            // 스포이드 그림 원점 — 관찰 상태가 아닌 기록 칸에 쓴다(재구성 없음, pan · zoom 프레임 비용 0).
            .onGloballyPositioned { coordinates ->
                val origin = coordinates.positionOnScreen()
                viewportOriginOnScreenRecord[0] = origin.x.roundToInt()
                viewportOriginOnScreenRecord[1] = origin.y.roundToInt()
            }
    ) {
        // ============================================================================
        // inner Box (graphicsLayer 묶음, viewport-padding cover) 영역.
        //
        // ## 산출 — visibleSize / paddedSize
        //
        // visibleWidthPx / visibleHeightPx = [TransformState.visibleSize] (viewport / scale,
        //   content pixel) — 가시 영역 content 치수의 단일 산출 권위
        //   (참고: renderer Spec §8.6.2 INV-C). 분산 재계산 대신 Domain SSoT 한 곳에서 산출하며,
        //   scale clamp 는 [TransformState.init] 불변식이 보장한다 (별도 안전망 clamp 불필요).
        //   IntSize → Float unwrap 은 presentation 잔류 (Domain 순수성, DIP).
        //
        // padded 치수 (= cumulativeContent + 2 * visibleSize) 는 [TransformState.graphicsLayerSpec]
        //   가 동일 [TransformState.visibleSize] 산식을 경유하여 [gfx].paddedWidth/paddedHeight 로
        //   산출한다. 좌상/우하 각 1 viewport-worth 시각 cover 영역 — viewport top/left 가 content
        //   origin 위/좌측으로 1 viewport 까지 panning 가능 영역에서 inner Box 가 underdraw 차단.
        //
        // ## 좌표 정합 매트릭스 (offsetX/Y = 0 시점, scale = 1)
        //
        //   inner Box (0, 0) 시각 위치 = viewport (-visibleWidth, -visibleHeight) (out of viewport)
        //   inner Box (visibleW, visibleH) 시각 위치 = viewport (0, 0) (= content origin 정합)
        //   inner Box (paddedW, paddedH) 시각 위치 = viewport (cumW + visibleW, cumH + visibleH)
        //                                            (out of viewport, 우하측 padding)
        //
        // ## 좌표 정합 매트릭스 (panning offsetY = -visibleH, "위로 panning" scenario)
        //
        //   graphicsLayer translation = ((-(0) - visibleW) * 1, (-(-visibleH) - visibleH) * 1) =
        //                               (-visibleW, 0)
        //   inner Box (visibleW, visibleH) 시각 위치 = viewport (0, visibleH) (visible 영역 1/2)
        //   첫 page 원점(top-left, Y 성분 0) = viewport (0, visibleH) (top half = padding
        //                                              영역 자연 cover, 빈 영역 노출 0)
        // ============================================================================
        //
        // ## 읽는 단계 — composition 밖
        //
        // 변환은 pan · pinch 프레임마다 바뀐다. 이 본문은 변환에서 나온 값을 읽지 않는다 — 읽으면 프레임마다 이 함수 전체가
        //   다시 구성된다. 아래 세 값은 파생 상태이고, 읽는 곳은 layer 속성 갱신 블록(배율 · 이동 · transformOrigin) ·
        //   layout 블록(padded 치수 · content origin 배치) · 그리기 단계(배치 dim 바깥 사각형)뿐이다. 산출 함수는 그대로다.
        // ============================================================================
        val visibleSizeState: State<Pair<Float, Float>> = remember {
            derivedStateOf {
                transformState.visibleSize(
                    viewportWidthPx = viewportSize.width.toFloat(),
                    viewportHeightPx = viewportSize.height.toFloat()
                )
            }
        }

        // graphicsLayer 합성 스칼라의 단일 산출 권위 — scale / translation / transformOrigin /
        //   padded 치수를 [TransformState.graphicsLayerSpec] 한 번 호출로 묶어 받는다. 점변환
        //   [TransformState.contentToScreen] (center-pivot) 과 동일 forward 모델을 layer 로 인코딩
        //   하므로 정변환 권위가 TransformState 단일점에 수렴한다
        //   (참고: renderer Spec §8.6.2 INV-B). IntSize → Float unwrap 은 presentation 잔류
        //   (Domain 순수성, DIP).
        val graphicsLayerSpecState: State<GraphicsLayerSpec> = remember(cumulativeContentWidthPx, cumulativeContentHeightPx) {
            derivedStateOf {
                transformState.graphicsLayerSpec(
                    viewportWidthPx = viewportSize.width.toFloat(),
                    viewportHeightPx = viewportSize.height.toFloat(),
                    cumulativeContentWidthPx = cumulativeContentWidthPx,
                    cumulativeContentHeightPx = cumulativeContentHeightPx,
                    maxNodeExtentPx = ContentCanvasNodeExtentBudget.MAX_NODE_EXTENT_PX
                )
            }
        }
        // padded 치수만 — 배율 · viewport 크기 · 문서 치수가 바뀔 때만 값이 바뀐다(pan 은 이동만 바꿔 같은 값이라 inner Box 를
        //   다시 측정하지 않는다). inner Box 의 layout 블록이 읽는다.
        val paddedSizeState: State<Pair<Float, Float>> = remember(graphicsLayerSpecState) {
            derivedStateOf {
                val gfx = graphicsLayerSpecState.value
                gfx.paddedWidth to
                    gfx.paddedHeight
            }
        }

        // ============================================================================
        // inner Box (graphicsLayer 묶음) — 시각 Layer 영역 (zoomed).
        //
        // ## modifier chain
        //
        // - padded 고정 크기 layout 블록(`requiredSize` 와 같은 동작) — 부모 Constraints 무시 (override)
        //   하고 자식의 desired size (paddedW, paddedH) 강제 layout 보장. 부모 outer Box 의
        //   Constraints 가 [Modifier.width().height()] 에 `coerceIn(0, viewportW)` 적용되는
        //   path 차단 → padded 영역 보장.
        // - 블록형 [androidx.compose.ui.graphics.graphicsLayer] — [TransformState.scale] /
        //   translation / TransformOrigin 을 GPU layer 합성. translation 산식
        //   `((-offsetX - visibleW) * scale, (-offsetY - visibleH) * scale)` —
        //   offsetX/Y = 0 시점에 padded 안 (visibleW, visibleH) 위치 (= content origin) 가
        //   viewport (0, 0) 정합. panning offsetY = -visibleH 시점에 첫 page top-left 가
        //   viewport (0, visibleH) 위치 (= visible 영역 1/2) — 1 viewport 시각 여유 자연 cover.
        // - TransformOrigin — graphicsLayer pivot 을 viewport 중앙 screen point (Px, Py) 에
        //   고정 (fraction = (Px / paddedW, Py / paddedH), Px = viewportW/2, Py = viewportH/2).
        //   forward 모델 `screenX = (c - offsetX) * scale + Px * (1 - scale)` 와 정합 → scale 변화
        //   시 viewport 중앙 content 점이 화면 중앙에 불변 고정. pinch zoom centroid 중앙 보정은
        //   [TransformState.zoom] newOffset 산식 + presentation pivot 보정 (centroid - Px/-Py) 으로 합성.
        //
        // ## 시각 Layer 묶음 (graphicsLayer transform 영역 안)
        //
        // 페이지 chrome 레이어(그림자 · 테두리 — 화면 전용) + 안 [Canvas] (Z=0~2 — 용지 + text +
        // handwriting + shape + image 본문) + content-anchored sub-Box (자식 시각 Layer wrapping) 가
        // inner Box 자식이며, 이 선언 순서가 곧 합성 순서다. zoom + pan 시 모두 동일 transform
        // 영역에 합성 (Cursor / InkPreview / 도형 핸들 / 이미지 핸들 도 page 따라감).
        // outer pointerInput Layer ([EditorInputLayer]) 는 outer Box 직접 자식 보존 → unzoomed
        // input space (좌표 inverse 는 [InputCoordinateResolver.contentPixelToPageLocalEMU] 안에서
        // transformState 인자 cascading 으로 처리).
        // ============================================================================
        Box(
            modifier = Modifier
                .testTag(EditorCanvasTestTags.GRAPHICS_LAYER_BOX)
                // ## layout origin 을 viewport (0, 0) 에 고정 (overflow-centering override)
                //
                // 아래 고정 크기 layout 블록의 padded 치수(paddedWidth × paddedHeight)는
                // 부모 outer Box 의 incoming constraints(viewport 크기)를 초과한다. 자식이 constraints
                // 를 어기면 layout system 은 이를 부모로부터 숨기고 부모가 할당한 공간 안에서 자식을
                // **center 정렬**한다(문서화된 거동). 그 결과 layout origin 이 viewport(0,0)이 아니라
                // host-frame 으로 변위하여 아래 graphicsLayer transform 산식의 명시 전제
                // (layout origin = viewport(0,0))가 물리적으로 깨진다.
                //
                // wrapContentSize(TopStart) 로 이 overflow-centering 을 override 하여 oversized
                // placeable 을 TopStart(viewport 좌상단 = (0,0))에 배치한다. modifier chain 은
                // constraints 를 outer→inner 로 하향 전달하므로 wrapContentSize 는 자신이 다스릴
                // 고정 크기 layout 블록보다 **바깥쪽(먼저 선언)** 이어야 한다. graphicsLayer 는
                // 그 안쪽(나중)에 유지 — wrapContentSize 는 layout placement(origin)만
                // 보정하고 transform 영역(scale/translation/transformOrigin)에는 개입하지 않는다.
                //
                // unbounded = true 의무: false 면 incoming max(viewport)가 재개입하여 padded cover
                // 가 viewport 로 잘려 1 viewport 시각 여유(visible underdraw 차단)가 깨진다.
                // 단 절사 발동 구간에서는 이 cover 논거가 노드 extent 예산으로 한정된다(renderer Spec §21 ⑧)
                // — 노드 치수는 래스터 절단면이 아니므로(clip 소유는 VIEWPORT_BOX 단독, ADR-0026) 시각
                // 여유의 실효는 실기기 관측이 1차 근거다.
                .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                // padded 치수로 고정 크기 측정 — padded 치수를 dp 로 넘긴 `requiredSize` 와 같은 동작(들어오는
                //   constraints 를 무시하는 고정 constraints 로 자식을 재고 (0, 0) 에 놓는다)을 layout 단계 읽기로 한다.
                //   dp 를 거쳐 정수 px 로 반올림하는 것도 같다. padded 치수만 읽으므로 pan 프레임(이동만 바뀐다)에는 다시
                //   측정하지 않는다.
                .layout { measurable, _ ->
                    val (paddedWidth, paddedHeight) = paddedSizeState.value
                    val width = paddedWidth.toDp().roundToPx().coerceAtLeast(0)
                    val height = paddedHeight.toDp().roundToPx().coerceAtLeast(0)
                    val placeable = measurable.measure(Constraints.fixed(width, height))
                    layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
                }
                // 블록형 — 배율 · 이동 · transformOrigin 을 layer 속성 갱신 단계에서 읽는다(값은 graphicsLayerSpec 그대로).
                .graphicsLayer {
                    val gfx = graphicsLayerSpecState.value
                    scaleX = gfx.scale
                    scaleY = gfx.scale
                    // padded inner Box (0, 0) 이 viewport `(-visibleW * scale, -visibleH * scale)`
                    //   에 위치 → padded 안 (visibleW, visibleH) (= content origin) 이 viewport
                    //   `(-offsetX * scale, -offsetY * scale)` 정합. offsetX/Y = 0 시점에 content
                    //   origin = viewport (0, 0). offsetY = -visibleH 시점에 content origin =
                    //   viewport (0, visibleH) — 1 viewport 시각 여유 자연 cover.
                    translationX = gfx.translationX
                    translationY = gfx.translationY
                    // graphicsLayer pivot 을 viewport 중앙 screen point (Px, Py) 에 고정한다.
                    //   (Px, Py) = (originScreenX, originScreenY) = viewport / 2 (center-pivot SSoT).
                    //   fraction 은 동일 화면점을 layer-local 비율로 표현 → (Px / paddedW, Py / paddedH).
                    //   forward 모델 `screenX = (c - offsetX) * scale + Px * (1 - scale)` (Y 동형) 와
                    //   정합 — scale 변화 시 viewport 중앙 content 점이 화면 중앙에 불변 고정 (scale-불변
                    //   중앙). originScreenX/Y 는 presentation [ViewportPivot.center] 와 동일 산식 (w/2),
                    //   동치는 P-EQ1 unit property 로 봉인.
                    transformOrigin = TransformOrigin(
                        pivotFractionX = gfx.originFractionX,
                        pivotFractionY = gfx.originFractionY
                    )
                }
        ) {
            // ============================================================================
            // content origin 배치 — 페이지 chrome 레이어 · 안 Canvas · content-anchored sub-Box 가 같은 값 하나를 쓴다.
            //
            //   배치 (visibleW, visibleH) — 노드 origin = inner Box (visibleW, visibleH) = content origin
            //   .size(노드 예산 절사 cumulativeW, cumulativeH) — 노드 크기 = content 영역
            //
            // 크기는 문서 · dpi · 축만의 함수라 배율과 무관하고, 배율이 바뀌면(pinch) 배치 offset 만 바뀐다. 배치만 바뀐
            //   노드의 격리 layer 는 다시 기록되지 않고 옮겨지기만 하므로, 페이지 chrome 레이어 · 안 Canvas 는 pinch 프레임에
            //   다시 기록하지 않는다. 배치 offset 은 dp → px 반올림이라 노드 origin 은 정수 px 다(sub-Box 의 오버레이와 본문이
            //   같은 origin).
            // ============================================================================
            val contentOriginPlacement = Modifier
                // visibleW · visibleH 를 dp 로 넘긴 `offset` 과 같은 배치(dp 를 거친 정수 px · placeRelative · layer 없음)를
                //   layout 단계 읽기로 한다. 람다형 offset 은 배치 layer 를 더 만들어(placeRelativeWithLayer) 쓰지 않는다.
                .layout { measurable, constraints ->
                    val (visibleWidthPx, visibleHeightPx) = visibleSizeState.value
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) {
                        placeable.placeRelative(visibleWidthPx.toDp().roundToPx(), visibleHeightPx.toDp().roundToPx())
                    }
                }
                .size(
                    width = with(density) { nodeContentWidthPx.toDp() },
                    height = with(density) { nodeContentHeightPx.toDp() }
                )

            // ============================================================================
            // 페이지 chrome 레이어 — 페이지 그림자 · 테두리(화면 전용 표시). inner Box 의 첫 자식이라 아래
            //   content Canvas 의 흰 용지 · 내용보다 먼저(아래) 합성된다. 렌더 파이프라인 밖이므로 PDF ·
            //   썸네일 · 스포이드 그림에 나타나지 않는다(Renderer Spec §27). content Canvas 와 같은 격리 layer
            //   를 가져 오버레이 · caret 의 draw 무효화가 공유 transform layer 를 재기록시켜도 따라 그리지 않는다.
            //   노드가 content origin 배치라 페이지 사각형(content px)을 원점 이동 없이 그리고, 가시 페이지 사각형 목록이
            //   그대로인 pan · pinch 프레임에는 다시 기록하지 않는다. 그림자(오른쪽 · 아래 4 px)와 테두리 바깥 절반(0.5 px)은
            //   노드 범위 밖에 그려진다 — 격리 layer 는 자르지 않고(clip = false) viewport clip 은 outer Box 단독이라 노드
            //   치수는 래스터 절단면이 아니다.
            // ============================================================================
            PageChromeLayer(
                pageRects = visiblePageRects,
                modifier = contentOriginPlacement
                    .testTag(EditorCanvasTestTags.PAGE_CHROME)
                    .drawInvalidationIsolation()
            )

            // ============================================================================
            // 안 Canvas (Z=0~2) — 용지 + text + handwriting + shape + image 본문 렌더링. 페이지 chrome 레이어 다음
            //   자식이라 그 위에 합성된다 — 흰 용지가 chrome 레이어의 그림자 · 테두리 중 용지 영역에 걸친 부분을 덮는다.
            //
            // 노드가 content origin 배치(위 contentOriginPlacement)라 Canvas (0, 0) = content origin →
            // [RenderingPipeline.renderViewport] 의 content-pixel 좌표 (`canvas.translate(o.x, o.y)`,
            // viewport.pageOriginContentPx) 가 원점 이동 없이 자연 정합. 그리기 람다는 배율에 따라 바뀌는 값을
            // 캡처하지 않는다 — 람다 키는 원본 상주 신호 · 원본 비트맵 준비 신호 · 렌더 파이프라인 · 문서 · 가시 페이지
            // 목록 · 매체 문맥 · 합성 제외 집합뿐이라, 가시 페이지가 그대로인 pan · pinch 프레임에는 본문을 다시 기록하지 않는다.
            //
            // [RenderingPipeline.renderViewport] 시그니처 변경 0 — Compose graphicsLayer 가
            // transform 영역 전담 → renderViewport / renderPage 매체 무관 단일 진입점 보존
            // (PDF Export / Thumbnail 호환성 보존).
            //
            // 이 Canvas 는 draw 무효화 격리 layer 를 보유한다(drawInvalidationIsolation() —
            // transform-neutral, 정변환 인자 0). 오버레이·caret 의 draw 무효화가 이 Canvas 의
            // display list 재기록을 유발하지 않는다 — caret 의 무효화는 공유 transform layer
            // (inner Box graphicsLayer) 로 버블해 그 layer 를 재기록시키지만, 이 Canvas 는 자체
            // 격리로 그 재기록에 동반되지 않는다.
            // ============================================================================
            Canvas(
                modifier = contentOriginPlacement
                    .testTag(EditorCanvasTestTags.CONTENT_CANVAS)
                    .drawInvalidationIsolation()
            ) {
                // 원본 상주 신호와 원본 비트맵 준비 신호를 그리기 단계에서 읽는다 — 원본이 올라오거나 원본 비트맵이 준비되면
                //   이 Canvas 의 그리기만 다시 돌아 LOD 가 원본으로 바뀐다(문서 값 · 레이아웃은 그대로).
                residencyEpoch?.value
                originalBitmapEpoch?.value
                drawIntoCanvas { canvas ->
                    // 콘텐츠 재기록이 프레임 측정의 지표다 — 구간을 이 호출부에 두어 같은 렌더 진입을 쓰는 썸네일 ·
                    //   스포이드 색 캡처는 세지 않는다
                    trace(TraceSectionNames.RENDER_VIEWPORT) {
                        renderingPipeline.renderViewport(
                            canvas = canvas.nativeCanvas,
                            document = document,
                            viewportPages = viewportPages,
                            mediaContext = mediaContext,
                            // ephemeral-active 동안 ephemeral-body 가 그리는 id 를 committed 합성에서
                            //   제외 — ephemeral-body([ShapeLayer]/[ImageLayer])와 동일 게이팅 술어
                            //   단일 참조(skipElementIds SSoT). 정지 시점엔 emptySet → 본체 담당.
                            skipElementIds = skipElementIds
                        )
                    }
                }
            }

            // ============================================================================
            // content-anchored sub-Box — 자식 시각 Layer (CursorLayer / InkPreviewLayer /
            //   ShapeLayer / ImageLayer) 좌표 정합 영역.
            //
            // sub-Box modifier: 안 Canvas 와 같은 content origin 배치(contentOriginPlacement) —
            //   sub-Box origin = content origin, sub-Box size = content 영역.
            //
            // 자식 Layer 의 [Modifier.fillMaxSize] → Layer 영역 = sub-Box 영역, Layer (0, 0) =
            // sub-Box (0, 0) = content origin → 자식 본문의 `pageViewport.pageOriginContentPx +
            // page-local pixel` 좌표 그리기 본문 자연 정합. 자식 Layer 본문 변경 0.
            //
            // graphicsLayer transform 영역 안 (inner Box 자식) → zoom + pan 시 자식 Layer 도
            // page 따라감.
            // ============================================================================
            Box(
                modifier = Modifier
                    .testTag(EditorCanvasTestTags.CONTENT_ANCHOR)
                    .then(contentOriginPlacement)
            ) {
            // ============================================================================
            // [FIRST_PAGE_ANCHOR] — fit 상자 측정 전용 anchor (시각 무영향, 테스트 가시성).
            //
            // CONTENT_ANCHOR (content origin = 콘텐츠 좌상단 — 주축 시작 · 교차축 최대 page 의 시작)
            // 안 자식이므로 origin 이 content origin 에 정합한다. 첫 페이지가 교차축 최대 page 면 이
            // 노드의 top-left 가 곧 첫 페이지의 화면 좌상단이지만, 첫 페이지가 교차축으로 더 작으면 그
            // 페이지 자신의 교차축 시작은 원점 교차축 성분만큼 안쪽이라 이 노드는 첫 페이지 화면 위치가
            // 아니라 fit 상자를 잰다.
            //
            // span (0,0)~(fitBoxW, fitBoxH) = [ViewportCalculator.computeFitBoxPx] — 상하 = (문서 최대 폭,
            //   첫 page 높이), 좌우 = (첫 page 폭, 문서 최대 높이). centered 의 fitWidthPx · fitHeightPx 와
            //   동일 source (진입 정중앙 cross-check).
            //
            // 노드 치수는 [ContentCanvasNodeExtentBudget] 으로 절사한 값(nodeFitBoxWidthPx /
            //   nodeFitBoxHeightPx)을 바인딩한다 — 절사 발동 구간에서 이 앵커의 의미는 `min(fit 상자,
            //   예산)` 으로 한정된다. 산출 원값([fitBoxPx])은 무변경.
            //
            // [testTag] 는 semantics 메타데이터만 부여 → 프로덕션 layout/시각 무영향.
            // ============================================================================
            Box(
                modifier = Modifier
                    .testTag(EditorCanvasTestTags.FIRST_PAGE_ANCHOR)
                    .size(
                        width = with(density) { nodeFitBoxWidthPx.toDp() },
                        height = with(density) { nodeFitBoxHeightPx.toDp() }
                    )
            )

            // InputMode 별 시각 Layer 분기.
            //   - TextInput → [SelectionLayer] (Z=2.8, 비어있지 않은 selection fragment 시) +
            //     [ComposingUnderlineLayer] (Z=2.95, 비어있지 않은 조합 구간 fragment 시) + top
            //     [CursorLayer] (Z=3, caret 이 도형/이미지 핸들 위에 표시 자연 정합). caret 은 본문
            //     상단에서 hoist 된 [caretPosition](단일 산출점) → page-local EMU rect → content
            //     space pixel 변환 → blinking caret 표시. defensive guard: cursor / caretPosition
            //     모두 non-null + selectionFragments.isEmpty()(하이라이트와 caret 동시 표시 차단) +
            //     imeSessionActive(IME 세션 비활성 중 슬롯 미마운트 — 아래 CursorLayer 호출 가드와 동일 게이트).
            //   - ShapeDrawing → 분기 placeholder (시각 Layer 는 inner `when` 블록 직후
            //     always-on sibling 으로 placement).
            //
            // [InkPreviewLayer] (Z=2) / [ShapeLayer] (Z=2.5) / [ImageLayer] (Z=2.7) 는 InputMode
            // 결합 분기 외 always-on placement (sub-Box sibling) — StateFlow non-null 시점에
            // 자연 시각화 (HandwritingViewModel.liveStroke / ShapeViewModel.liveShapeState
            // / ImageViewModel.selectedImageElement SSoT).
            when (inputMode) {
                is InputMode.TextInput -> {
                    // SelectionLayer (Z=2.8, CursorLayer 의 형제·바로 앞 배치) — 선택 하이라이트.
                    //   fragments 는 본문 상단에서 hoist 한 [selectionFragments] 그대로 소비 —
                    //   좌표 산식은 전량 SelectionLayer 위임(이 블록 안 산식 0).
                    if (selectionFragments.isNotEmpty()) {
                        SelectionLayer(
                            fragments = selectionFragments,
                            pageViewports = viewportPages,
                            positionCalculator = positionCalculator,
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(2.8f)
                        )
                        // SelectionHandleLayer (Z=2.9, SelectionLayer 바로 뒤·CursorLayer 앞) —
                        //   선택 핸들(양 끝 물방울). fragments 는 SelectionLayer 와 같은 hoist
                        //   [selectionFragments] 를 그대로 공유한다(산식 사본 0 — anchor 유도는
                        //   selectionHandleAnchors 1곳). 세션(IME 활성) 조건 없음 — 비어 있지
                        //   않은 선택이면 세션 무관 표시된다.
                        SelectionHandleLayer(
                            fragments = selectionFragments,
                            pageViewports = viewportPages,
                            positionCalculator = positionCalculator,
                            scaleProvider = { transformState.scale },
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(2.9f)
                        )
                    }
                    // ComposingUnderlineLayer (Z=2.95, 선택 핸들 위 · caret 아래) — 조합 중인 글자 밑줄.
                    //   fragments 는 본문 상단에서 hoist 한 [composingFragments] 그대로 소비 — 좌표
                    //   산식은 전량 레이어 위임. 세션 · 선택 게이트를 두지 않는다 — 세션 비활성화는
                    //   조합을 먼저 확정하고, 비-collapsed 선택 중에는 IME 버퍼가 비어 조합이 없다.
                    if (composingFragments.isNotEmpty()) {
                        ComposingUnderlineLayer(
                            fragments = composingFragments,
                            pageViewports = viewportPages,
                            positionCalculator = positionCalculator,
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(2.95f)
                        )
                    }
                    // CursorLayer (Z=3, top — ShapeLayer / ImageLayer 핸들 위에 paint).
                    //   본문 상단에서 hoist 된 [caretPosition] → page-local EMU rect → content
                    //   space pixel 변환 → blinking caret 표시. graphicsLayer transform 영역 안 →
                    //   zoom 시 caret 도 page 따라감. defensive guard — cursor / caretPosition
                    //   모두 non-null 시 진입(caret 미해상은 hoist 된 [caretPosition] 의 null 로
                    //   표현된다). [selectionFragments.isEmpty()] 게이트 —
                    //   비-collapsed 선택 하이라이트가 보이는 동안 깜빡이는 caret 을 동시에 그리지
                    //   않는다. [imeSessionActive] 게이트(editor Spec §18.8 caret 결합) — IME 세션 비활성 중에는 슬롯
                    //   자체를 미마운트한다(ADR-0027/0028 정합, [SelectionLayer] 는 이 축과 무관).
                    if (cursor != null && caretPosition != null &&
                        selectionFragments.isEmpty() && imeSessionActive
                    ) {
                        CursorLayer(
                            cursor = cursor,
                            caretPosition = caretPosition,
                            pageViewports = viewportPages,
                            // caretRect 의 EMU → content space pixel 변환을 PositionCalculator
                            //   에 위임한다 (좌표 변환 SSoT 단일화 + DIP).
                            positionCalculator = positionCalculator,
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(3f)
                        )
                    }
                }
                is InputMode.ShapeDrawing -> {
                    // 시각 Layer 영역 비어있음 — ShapeLayer 는 inner `when` 블록 직후 sub-Box
                    //   sibling always-on placement (StateFlow non-null 시 자연 시각화).
                }
            }

            // ============================================================================
            // [InkPreviewLayer] (Z=2) always-on placement — sub-Box sibling.
            //
            // 책임: live stroke preview + ERASER 시각 커서 시각화 (SRP). InputMode 결합 분기 부재
            // — stylus 입력 = "항상 손글씨" 의미 정합. [HandwritingViewModel.liveStroke] /
            // [HandwritingViewModel.eraserCursor] StateFlow 를 각각 collect →
            // owner(그린 밴드) 페이지 원점을 항별로 해석([InputCoordinateResolver.pageOriginContentPx],
            // 레이어 내부) → PenType 분기 시각화 (PEN / PRESSURE_PEN / HIGHLIGHTER) +
            // ERASER 커서 원(실제 히트 반경 소비).
            //
            // 시각 무영향 보장 — 두 상태 null / owner 원점 미해결 시 그 항만 skip → 사용자 입력
            // 0 시점 또는 owner 미해결 병적 일시 상태에서 시각 영향 0(원점 fallback 없음).
            // graphicsLayer transform 영역 안 → zoom + pan 시 preview stroke 도 page 따라감.
            //
            // defensive guard — handwritingViewModel non-null 시 진입. owner 는 캐럿(cursor)이
            // 아니라 liveStroke.ownerPageId(그린 밴드 각인값)로 결정되므로 cursor 는 게이트 조건이
            // 아니다(캐럿≠밴드 상태에서도 정상 표시 — 증상 2 해소).
            // ============================================================================
            if (handwritingViewModel != null) {
                InkPreviewLayer(
                    handwritingViewModel = handwritingViewModel,
                    document = document,
                    inputCoordinateResolver = inputCoordinateResolver,
                    dpi = dpi,
                    penConfig = penConfig,
                    // ERASER 시각 커서 중심 변환([PositionCalculator.documentToScreenPixel]) +
                    //   그 커서 반경의 dpi 권위([PositionCalculator.getDPI]) — 중심·반경이 한
                    //   권위를 소비해야 "커서 원 = 실제 지워지는 범위" 가 성립한다.
                    positionCalculator = positionCalculator,
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2f)
                )
            }

            // ============================================================================
            // [ShapeLayer] (Z=2.5) always-on placement — sub-Box sibling.
            //
            // 책임: 도형 live preview + selected handles 시각화 (SRP). [ShapeViewModel.liveShapeState]
            // (도형 그리기 중 실시간 preview) + [ShapeViewModel.selectedShapeElement] (선택된 도형의
            // 편집 핸들) 를 State 로 수집하고, 레이어가 그리기 단계에서 그 값을 읽어 [ShapeRenderer.renderLiveShape] /
            // [ShapeRenderer.renderHandles] 에 위임한다 — 드래그 점마다 바뀌는 두 값이 이 본문을 다시 구성하지 않는다.
            // InputMode 결합 분기 부재 — StateFlow non-null 시 자연 시각화 (InputMode = ShapeDrawing 진입 시
            // liveShapeState 활성, 다른 InputMode 에서도 선택 도형 핸들 표시 보존).
            //
            // graphicsLayer transform 영역 안 → zoom + pan 시 도형 preview / 핸들 도 page 따라감.
            // [transformState] 인자 = [TransformState.IDENTITY] 명시 → `withViewportTransform` 의
            // isIdentity 분기로 자체 Canvas Transform short-circuit (이중 적용 차단).
            //
            // defensive guard — shapeViewModel + shapeRenderer 모두 non-null 시 진입.
            // ============================================================================
            if (shapeViewModel != null && shapeRenderer != null) {
                val liveShapeStateState: State<LiveShapeState?> = shapeViewModel.liveShapeState.collectAsState()
                // liveShape 프리뷰의 owner 원점 — LiveShapeState.ownerPageId(그리기 시작 시점
                //   각인값)만을 소비한다(선택 도형 owner 항과 별도 SSoT). 이 본문은 그 페이지 id 만 파생 상태로
                //   읽어(stroke 중 불변) 드래그 프레임마다 다시 구성되지 않는다(120Hz 예산 무접촉). null(owner
                //   미해결)이면 ShapeLayer 의 liveShape 블록이 그 프레임 진입하지 않는다(원점 fallback 대입 경로 자체가 없다).
                val liveShapeOwnerPageId: PageId? by remember(liveShapeStateState) {
                    derivedStateOf { liveShapeStateState.value?.ownerPageId }
                }
                val liveShapeOwnerPageOriginContentPx: PointPx? = remember(
                    liveShapeOwnerPageId, document, dpi, appliedAxis
                ) {
                    liveShapeOwnerPageId?.let {
                        inputCoordinateResolver.pageOriginContentPx(document, it, dpi)
                    }
                }
                // shapeEphemeralActive / mediaContext 는 상위 스코프에서 산출(게이팅 SSoT) — 동일 ephemeralActive
                //   값을 본체 skip([renderViewport])과 ephemeral-body(본 Layer)가 단일 참조한다. 선택 도형 · 미리보기
                //   값은 provider 로 넘겨 레이어가 그리기 단계에서 읽는다.
                ShapeLayer(
                    liveShapeState = { liveShapeStateState.value },
                    // null 이면 ShapeLayer 의 liveShape 블록이 진입하지 않는다 — fallback 대입
                    //   경로 자체가 없다(호출부에서 liveShapeState 를 null 로 치환하는 "두 표현식
                    //   동기화" 규율에 맡기지 않는다).
                    liveShapeOwnerPageOriginContentPx = liveShapeOwnerPageOriginContentPx,
                    selectedShapeElement = { selectedShapeElementState.value },
                    shapeEphemeralActive = shapeEphemeralActive,
                    ownerPageOriginContentPx = shapeOwnerPageOriginContentPx,
                    mediaContext = mediaContext,
                    shapeRenderer = shapeRenderer,
                    transformState = TransformState.IDENTITY,
                    scaleProvider = { transformState.scale },
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2.5f)
                )
            }

            // ============================================================================
            // [ImageLayer] (Z=2.7) always-on placement — sub-Box sibling.
            //
            // 책임: 선택된 이미지의 편집 핸들 시각화 (SRP). [ImageViewModel.selectedImageElement]
            // 를 State 로 수집하고, 레이어가 그리기 단계에서 그 값을 읽어 [ImageRenderer.renderHandles] 에 위임한다
            // (드래그 프레임마다 바뀌는 값이 이 본문을 다시 구성하지 않는다). 이미지 본문
            // (image bitmap) 자체의 렌더링은 [RenderingPipeline.renderViewport] (Canvas Z=0~2
            // 영역) 가 담당 — 본 Layer 는 편집 핸들 책임만.
            //
            // [ShapeLayer] 와의 차이: 삽입 전 미리보기(배치 고스트)는 본 Layer 가 아니라 아래
            // [ImagePlacementGhostLayer](Z=2.72)가 그린다 — 본 Layer 는 삽입된 이미지의 선택 · 조작만 맡는다.
            //
            // graphicsLayer transform 영역 안 → zoom + pan 시 이미지 핸들 도 page 따라감.
            // [transformState] 인자 = [TransformState.IDENTITY] 명시 (이중 적용 차단).
            //
            // defensive guard — imageViewModel + imageRenderer 모두 non-null 시 진입.
            // ============================================================================
            if (imageViewModel != null && imageRenderer != null) {
                // imageEphemeralActive / mediaContext 는 상위 스코프에서 산출(게이팅 SSoT) — 동일 ephemeralActive
                //   값을 본체 skip([renderViewport])과 ephemeral-body(본 Layer)가 단일 참조한다. 선택 이미지 값은
                //   provider 로 넘겨 레이어가 그리기 단계에서 읽는다.
                ImageLayer(
                    selectedImageElement = { selectedImageElementState.value },
                    imageEphemeralActive = imageEphemeralActive,
                    ownerPageOriginContentPx = imageOwnerPageOriginContentPx,
                    mediaContext = mediaContext,
                    imageRenderer = imageRenderer,
                    transformState = TransformState.IDENTITY,
                    cropPreviewActive = imageCropPreviewActive,
                    scaleProvider = { transformState.scale },
                    originalBitmapEpoch = { originalBitmapEpoch?.value ?: 0L },
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2.7f)
                )
            }

            // ============================================================================
            // 이미지 배치 모드 — 페이지 바깥 dim(Z=2.71) + 배치 고스트(Z=2.72) — sub-Box sibling.
            //
            // 배치 모드인 동안만 합성한다. dim 은 이미지를 놓을 수 없는 곳(교차축이 작은 페이지 옆 회색 ·
            // 문서 교차축 바깥 · 문서 주축 범위 밖)을 어둡게 하고 가시 페이지 사각형은 뚫는다. 바깥 사각형은 노드
            // 크기가 아니라 문서 누적 치수와 viewport 여유(visibleW · visibleH)에서 직접 잡는다 — 콘텐츠
            // 노드 치수는 치수 예산으로 절사될 수 있어(nodeContent*Px) 노드 크기로 잡으면 긴 문서의 주축 끝
            // 쪽이 빠진다. 고스트는 dim 위에 그 페이지 원점으로 옮겨 반투명으로 그린다.
            // ============================================================================
            if (placementActive && imageRenderer != null) {
                ImagePlacementDimLayer(
                    // 배율에 따라 바뀌는 visibleW · visibleH 를 dim 레이어가 그리기 단계에서 읽는다
                    outer = {
                        val (visibleWidthPx, visibleHeightPx) = visibleSizeState.value
                        RectPx(
                            left = -visibleWidthPx,
                            top = -visibleHeightPx,
                            right = cumulativeContentWidthPx + visibleWidthPx,
                            bottom = cumulativeContentHeightPx + visibleHeightPx
                        )
                    },
                    holes = visiblePageRects,
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = PLACEMENT_DIM_ALPHA),
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2.71f)
                )
                ImagePlacementGhostLayer(
                    ghostElement = { placementGhostState?.value?.element },
                    ghostPageOriginContentPx = placementGhostOriginContentPx,
                    mediaContext = mediaContext,
                    imageRenderer = imageRenderer,
                    originalBitmapEpoch = { originalBitmapEpoch?.value ?: 0L },
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2.72f)
                )
            }

            // ============================================================================
            // [RevealHighlightLayer] (Z=2.75) always-on placement — sub-Box sibling.
            //
            // 책임: Undo/Redo 되돌림 지점 일시 강조(채움 + 페이드). InputMode 결합 분기
            // 부재 — 도형 도구 무장 중에도 Undo/Redo 강조가 뜬다(InputMode 와 무관하게 항상
            // 뜨도록 사용자가 확정했다).
            // [revealHighlight] state(위 reveal effect 가 갱신)를 그대로 소비하며, 종류별 표시
            // 형상의 좌표 변환·draw 는 전량 [buildRevealDrawItems]·[drawRevealHighlightContent]
            // 위임이다(도형은 [shapeRenderer] 에 강조 스타일 사본을 넘긴다 — null 이면 사각형 폴백).
            //
            // z 근거: element 핸들(2.7)보다 위 — chrome 에 가려지지 않는다. 선택
            // 하이라이트(2.8)·핸들(2.9)·caret(3)보다 아래 — 텍스트 조작 chrome 의 권위를 덮지
            // 않는다.
            //
            // onFadeEnd 는 페이드 자연 종료(총 지속 경과) 시에만 호출된다(코루틴 취소로 중단된
            // 경우는 호출되지 않는다) — 새 요청이 [revealHighlight] 를 이미 통째로 교체했으므로
            // 무해하다(`RevealHighlightLayer` KDoc 참조).
            // ============================================================================
            RevealHighlightLayer(
                highlight = revealHighlight,
                pageViewports = viewportPages,
                positionCalculator = positionCalculator,
                dpi = dpi,
                shapeRenderer = shapeRenderer,
                mediaContext = mediaContext,
                onFadeEnd = { revealHighlight = null },
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(2.75f)
            )
            } // end content-anchored sub-Box (자식 시각 Layer 좌표 정합 영역)
        }

        // ============================================================================
        // outer pointerInput Layer — unzoomed input space.
        //
        // 단일 [EditorInputLayer] always-on placement (outer Box 직접 자식 — graphicsLayer 외부).
        // pointer event 좌표 = screen space (zoomed) — inverse 는
        // [InputCoordinateResolver.contentPixelToPageLocalEMU] 안 transformState 인자 cascading 으로 처리.
        //
        // 책임 흡수: tap → MoveCursor / stylus stroke → AddOverlay / shape drawing →
        // shape commit. 단일 awaitEachGesture body 안 firstDown.type + inputMode inner when
        // 분기가 routing 결정 SSoT.
        //
        // 별도 치수 modifier 를 두지 않는다 — [EditorInputLayer] 자신의 `fillMaxSize()` 로
        // outer Box(viewport) 전체를 hit-test 한다 (content 영역으로 좁히지 않음).
        //
        // `transformStateProvider = { transformState }` — Compose snapshot state read 를 lambda
        // body 안에서 평가 (read at invoke time) → awaitEachGesture coroutine 의 매 invoke 시점
        // 마다 fresh transformState 산출 (closure stale capture 차단).
        //
        // defensive guard — handwritingViewModel + cursor + editorViewModel 모두 non-null 시 진입.
        // ============================================================================

        if (handwritingViewModel != null && cursor != null && editorViewModel != null) {
            EditorInputLayer(
                documentProvider = { currentDocument },
                inputMode = inputMode,
                fingerAsPenEnabled = fingerAsPenEnabled,
                penConfig = penConfig,
                eraserTipConfig = eraserTipConfig,
                handwritingViewModel = handwritingViewModel,
                editorViewModel = editorViewModel,
                inputCoordinateResolver = inputCoordinateResolver,
                transformStateProvider = { transformState },
                // graphicsLayer transformOrigin pivot 을 screen pixels (ViewportPivot.center)
                //   로 직접 공급 — fraction 아님. graphicsLayer 의 fraction pivot
                //   ((Px/paddedW, Py/paddedH)) 과 동일 화면점을 screenToContent inverse 에서
                //   재사용한다 (forward/inverse 동일 SSoT, round-trip 정합. closure stale capture
                //   차단을 위해 lambda fresh read).
                transformOriginScreenXProvider = { ViewportPivot.center(viewportSize).x },
                transformOriginScreenYProvider = { ViewportPivot.center(viewportSize).y },
                dpi = dpi,
                // 가장자리 자동 스크롤 tick 의 Δt 시각 소스 — 포인터 이벤트 시각축의 시계
                //   (프로덕션 SystemClock.uptimeMillis, 테스트 하네스는 mainClock 을 provide).
                //   EditorInputLayer 인자에 기본값이 없어 배선 누락은 컴파일에서 드러난다.
                tickClock = LocalUptimeClock.current,
                onTapDispatched = onTapDispatchedWithFollowMark,
                onTapOutsidePage = onTapOutsidePage,
                imeSessionActiveProvider = { currentImeSessionActive },
                onTextSelectionDispatching = onTextSelectionDispatching,
                onTextSelectionDispatched = onTextSelectionDispatchedWithFollowMark,
                // viewport 변형 단일 합류 — EditorInputLayer 가 산출한 constrain 된 TransformState 로
                //   본 Composable 의 transformState 를 갱신 (1-finger pan + 2-finger zoom + pan 공통 경로).
                //   transformStateProvider lambda 가 매 프레임 fresh read 하므로 closure stale capture 0.
                //   사용자 조작 발생 단일 합류점 — 가드를 true 로 set 하여 이후 split-view 재center 차단.
                onViewportTransform = {
                    transformState = it
                    userHasTransformed = true
                },
                viewportCalculator = viewportCalculator,
                viewportSizeProvider = { viewportSize },
                selectionHandleAnchorsProvider = selectionHandleAnchorsProvider,
                onSelectionDragActiveChanged = { selectionDragActive = it },
                shapeViewModel = shapeViewModel,
                elementControllers = elementControllers,
                // 이미지 배치 모드 결선 — provider 는 down 시점에 배치 모드 권위를 직접 읽고, 콜백은 호출
                //   시점의 편집 세대 LayoutEngine(currentLayoutEngine — rememberUpdatedState)을 넘긴다.
                //   pointerInput 은 콜백을 코루틴 시작 시점 값으로 잡으므로(key 재시작 전까지 같은 람다),
                //   세대가 바뀐 엔진을 람다 캡처가 아니라 호출 시점 읽기로 받는다. ViewModel 은 엔진을
                //   보관하지 않는다.
                placementActiveProvider = { imageViewModel?.pendingPlacement?.value != null },
                onPlacementGhost = { pageId, point ->
                    currentLayoutEngine?.let { imageViewModel?.updatePlacementGhost(pageId, point, it) }
                },
                onPlacementGhostClear = { imageViewModel?.clearPlacementGhost() },
                onPlacementCommit = { pageId, point ->
                    currentLayoutEngine?.let { imageViewModel?.commitPlacement(pageId, point, it) }
                }
            )
        }

        // ============================================================================
        // 선택 element context menu — window 좌표로 정변환해 상단 중앙 배치.
        //
        // [selectedElementContextMenuRequest] (대상 element id 만 전달 — 기하 무포함) 를 선택
        // element SSoT(선택 도형 · 이미지 collect State)와 타입 보존 id 대조해 그
        // element 의 `(bounds, transform)` 을 얻고, [selectedElementMenuAnchors] (상·하 anchor 산출,
        // page-local EMU) → forward 2회([InputCoordinateResolver.pageLocalEmuToScreenPx],
        // EMU → viewport-local px) → [SelectedElementContextMenu] 의 provider(viewport-local px →
        // window px 재기준 + 사다리 배치) 순으로 Popup 위치를 산출한다 (anchor 정의 = 헬퍼 /
        // 좌표 산출 = 이 블록 / 재기준·배치 분기 = provider — 이 블록 안의 수동 좌표 산식은 0).
        //
        // ## 기하 대조 (id 불일치 → 미표시)
        // 신호는 elementId 만 실어 select emit 과 별개 StateFlow 이므로 1프레임 불일치가 가능하다
        // (다음 recomposition 에 자연 회복 — 방어적 게이트). `takeIf { it.id == request.elementId }`
        // 로 대조하고, 두 상태 모두 불일치(geo == null)면 Popup 을 그리지 않는다. transform 은 자식
        // 고유 필드([ShapeElement]/[ImageElement] 각각 선언, 공통 [PageElement] 에는 없음)라
        // 두 상태를 `PageElement?` 로 병합한 뒤 `.transform` 을 읽는 형태는 쓸 수 없다 — 타입 보존
        // 분기로 각 SSoT 를 개별 대조한다.
        //
        // ## pivot 공유 (round-trip 정합)
        // forward 변환의 transformOrigin pivot 은 EditorInputLayer 의 inverse 가 소비하는 값과
        // 동일하게 [ViewportPivot.center] 를 공유한다 (forward/inverse 동일 SSoT). `transformState`
        // / `viewportSize` 는 snapshot state 이므로 zoom / pan 시 anchor 가 자동 재산출된다 — 선택
        // element 의 기하 변화(이동·회전 commit)도 같은 State 를 읽어 동일하게 추종한다. 이 값들은
        // [SelectedElementContextMenuHost] 안에서 읽는다 — 이 본문은 선택 element 값을 읽지 않으므로 메뉴의 재산출이
        // 캔버스 본문을 다시 구성하지 않는다.
        //
        // ## Popup 은 graphicsLayer 영역 밖 (outer Box 직접 자식)
        // forward 산출값은 viewport-local px 다 — [SelectedElementContextMenu] 의 provider 가
        // Popup 을 emit 한 outer Box 의 `anchorBounds`(window 내 위치 + 크기)로 재기준한다. 이
        // `anchorBounds` 는 원점(오프셋) 뿐 아니라 배치 clamp 영역(가로: 썸네일 패널
        // + start 인셋 / 우측 ToolbarPanel, 세로: AppBar + 상태바 인셋)도 함께 지는 이중 하중이다.
        // Popup 을 graphicsLayer transform 밖(outer Box)에 두는 이유는 이 재기준과 무관하게 transform
        // 이중 적용을 차단하기 위함이다 (EditorInputLayer 와 동일 배치 원칙).
        //
        // ## owner 전제
        // forward 는 committed owner 기준 단일 경로(`document.findOwnerPageId`)이며, 이 메뉴는
        // element 가 idle(비-transform) 상태에서만 표출되므로 ephemeral owner override 상태와 값이
        // 어긋나지 않는다.
        //
        // 액션 (event up) 은 EditorScreen hub 로 위임한다 — 삭제는 [onSelectedElementDelete],
        // 자르기는 [onSelectedElementCrop], 순서 4항목은 [onSelectedElementReorder] (dispatch 직접
        // 호출 금지). 순서 4항목은 명시 arm 으로 나열한다 — else arm 은 enum 항목 추가 시 컴파일
        // 강제를 잃는다. 목록은 활성 신호의 element type 에 따라 EditorScreen 이
        // [selectedElementMenuActions] 로 구성한다. 외부 tap
        // dismiss 는 Popup onDismissRequest -> EditorScreen 의
        // [onSelectedElementDismiss] hub 로 합류한다 (back / 선택 해제 트리거는 EditorScreen 에 결선).
        // ============================================================================
        val contextMenuRequest = selectedElementContextMenuRequest
        if (contextMenuRequest != null) {
            SelectedElementContextMenuHost(
                request = contextMenuRequest,
                selectedShapeElement = selectedShapeElementState,
                selectedImageElement = selectedImageElementState,
                document = document,
                dpi = dpi,
                inputCoordinateResolver = inputCoordinateResolver,
                transformState = { transformState },
                viewportSize = { viewportSize },
                actions = selectedElementMenuActions,
                isActionEnabled = isSelectedElementActionEnabled,
                onCrop = onSelectedElementCrop,
                onDelete = onSelectedElementDelete,
                onReorder = onSelectedElementReorder,
                onDismiss = onSelectedElementDismiss,
            )
        }

        // ============================================================================
        // 텍스트 context menu Popup — 선택 fragment 경로 / caret 경로가 [textContextMenuAnchors]
        //   (editor Spec §24.4)로 수렴한다. 두 경로 모두 같은 [layoutEngine] 인스턴스에서 rect 를
        //   얻고, [InputCoordinateResolver.pageLocalEmuToScreenPx] 의 pageId 키 overload 로
        //   viewport-local px 로 forward 한다 — 선택 element context menu 블록과 동일한
        //   정의(anchor helper) / 산출([TextContextMenuHost]) / 재기준(Popup provider) 3단 구조. 산출을 host 로 뗀 것은
        //   메뉴가 열린 채 pan · pinch 하는 동안 배율 · 변환 읽기가 이 본문을 다시 구성하지 않게 하려는 것이다.
        //
        // TextInput 게이트 — SelectionLayer 하이라이트와 같은 InputMode 조건. 이 조건은
        //   "하이라이트 없이 메뉴만" 뿐 아니라 그 역("메뉴 없이 하이라이트만") 도 트리거 단위로
        //   금지한다(editor Spec §24.4 게이트 2항) — anchor 산출·px 변환 실패(게이트 4·5항)는
        //   selection 과 독립이라 프레임 단위 예외다. [textContextMenuActions] 가 빈 목록이면
        //   (예: EditorScreen 이 아직 항목을 구성하지 못한 프레임) Popup 을 그리지 않는다.
        //
        // 뷰포트 이탈 게이트(7항, editor Spec §24.4) — 선택 rect(Caret 갈래는 caret rect) 중
        //   하나 이상이 뷰포트와 교차할 때만 메뉴를 그린다([anyTextMenuRectIntersectsViewport],
        //   composable 밖 순수 함수). 술어를 anchor 두 점이 아니라 rect 전체로 잡는 이유 —
        //   줄바꿈으로 wrap 된 다중 rect 선택 + 고배율에서는 anchor(첫 rect 상단·마지막 rect
        //   하단)가 둘 다 뷰포트 밖인데 중간 rect 는 화면에 보이는 배치가 성립하고, anchor 기준
        //   게이트는 그 경우 "하이라이트만 보이고 메뉴는 숨는" 금지 상태를 스스로 만든다.
        //
        // 8항 — 선택 드래그 진행 프레임(핸들 grab 또는 long-press 유지 드래그, arm 이 살아
        //   있는 구간)에는 메뉴를 숨긴다. release/취소로 [currentSelectionDragActive] 가 내려가면
        //   그 프레임에 즉시 복귀한다(별도 상태 없음 — 드래그 진행 신호를 그대로 재사용).
        // ============================================================================
        val textMenuRequest = textContextMenuRequest
        if (textMenuRequest != null && inputMode is InputMode.TextInput &&
            textContextMenuActions.isNotEmpty() && !currentSelectionDragActive
        ) {
            TextContextMenuHost(
                request = textMenuRequest,
                selectionFragments = selectionFragments,
                caretPosition = caretPosition,
                document = document,
                dpi = dpi,
                inputCoordinateResolver = inputCoordinateResolver,
                transformState = { transformState },
                viewportSize = { viewportSize },
                actions = textContextMenuActions,
                isActionEnabled = isTextContextMenuActionEnabled,
                onAction = onTextContextMenuAction,
                onDismiss = onTextContextMenuDismiss,
            )
        }

        // ============================================================================
        // 이미지 배치 모드 안내 배너 — 캔버스 상단 중앙, 내용 크기.
        //
        // outer Box 의 마지막 자식이라 입력 계층([EditorInputLayer])보다 위에서 자기 영역의 터치를 먼저
        // 받는다(배너 밖은 입력 계층이 받는다). graphicsLayer 밖이라 zoom·pan 과 무관하게 제자리다.
        // 취소는 [ImageViewModel.cancelPlacement] — Back · Esc · 도구 전환 취소와 같은 진입점이다.
        // ============================================================================
        if (placementActive) {
            ModeHintBanner(
                message = stringResource(R.string.image_placement_banner_message),
                cancelLabel = stringResource(R.string.image_placement_banner_cancel),
                onCancel = { imageViewModel?.cancelPlacement() },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp)
            )
        }
    }
}

/**
 * 선택 element context menu — 대상 element 의 기하와 anchor 를 이 스코프 안에서 산출한다.
 *
 * 콘텐츠 캔버스 본문은 선택 element 값을 읽지 않는다(드래그 프레임마다 바뀌는 값을 읽으면 본문 전체가 다시 구성된다).
 * 그래서 메뉴가 쓰는 element 값 · 배율 · viewport 크기는 이 함수 안에서 읽는다 — 메뉴가 열려 있는 동안 그 값이 바뀌면
 * 이 함수만 다시 구성된다. 이 함수는 레이아웃 노드를 만들지 않으므로 Popup 의 기준(anchor) 노드는 호출한 outer Box 그대로다.
 * 산출 단계 · 기하 대조 · pivot 공유 · owner 전제는 호출부 블록 주석과 같다.
 *
 * @param request 메뉴 대상 element id 신호.
 * @param selectedShapeElement 선택 도형 collect State — 그 값이 [request] 의 id 와 같을 때만 기하를 쓴다.
 * @param selectedImageElement 선택 이미지 collect State — 같은 대조.
 * @param transformState 뷰포트 변환 provider(호출 시점 값).
 * @param viewportSize viewport 크기 provider(호출 시점 값).
 */
@Composable
private fun SelectedElementContextMenuHost(
    request: ContextMenuRequest,
    selectedShapeElement: State<ShapeElement?>,
    selectedImageElement: State<ImageElement?>,
    document: Document,
    dpi: Float,
    inputCoordinateResolver: InputCoordinateResolver,
    transformState: () -> TransformState,
    viewportSize: () -> IntSize,
    actions: List<SelectedElementMenuAction>,
    isActionEnabled: (SelectedElementMenuAction) -> Boolean,
    onCrop: () -> Unit,
    onDelete: () -> Unit,
    onReorder: (OverlayReorder) -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val geo: Pair<RectEMU, ElementTransform>? =
        selectedShapeElement.value?.takeIf { it.id == request.elementId }
            ?.let { it.bounds to it.transform }
            ?: selectedImageElement.value?.takeIf { it.id == request.elementId }
                ?.let { it.bounds to it.transform }
    if (geo != null) {
        // 상·하 gap — 회전 핸들 원이 보이는 범위 전체를 비우는 상단(53dp 상당) / 핸들 원의
        //   시각 바깥 반지름만 비우는 하단(13dp 상당)을 화면 dp 로 두고 표시 시점 배율로 EMU
        //   화한다(텍스트 메뉴 여유 산출과 동형 3단 — dp → 화면 px(Density) → page-local
        //   EMU(screenLengthToPageLocalEmu)). 두 값의 산식은 ElementHandleMetrics 가 소유한다.
        val menuTopGapEmu = screenLengthToPageLocalEmu(
            screenPx = with(density) { ElementHandleMetrics.MENU_TOP_GAP_DP.dp.toPx() },
            scale = transformState().scale,
            dpi = dpi
        )
        val menuBottomGapEmu = screenLengthToPageLocalEmu(
            screenPx = with(density) { ElementHandleMetrics.MENU_BOTTOM_GAP_DP.dp.toPx() },
            scale = transformState().scale,
            dpi = dpi
        )
        val (anchorEmu, anchorBottomEmu) = selectedElementMenuAnchors(
            geo.first,
            geo.second,
            topGapEmu = menuTopGapEmu,
            bottomGapEmu = menuBottomGapEmu
        )
        val anchorScreenPx = inputCoordinateResolver.pageLocalEmuToScreenPx(
            document = document,
            elementId = request.elementId,
            anchor = anchorEmu,
            dpi = dpi,
            transformStateProvider = transformState,
            transformOriginScreenXProvider = { ViewportPivot.center(viewportSize()).x },
            transformOriginScreenYProvider = { ViewportPivot.center(viewportSize()).y }
        )
        val anchorBottomScreenPx = inputCoordinateResolver.pageLocalEmuToScreenPx(
            document = document,
            elementId = request.elementId,
            anchor = anchorBottomEmu,
            dpi = dpi,
            transformStateProvider = transformState,
            transformOriginScreenXProvider = { ViewportPivot.center(viewportSize()).x },
            transformOriginScreenYProvider = { ViewportPivot.center(viewportSize()).y }
        )
        if (anchorScreenPx != null && anchorBottomScreenPx != null) {
            SelectedElementContextMenu(
                anchorScreenPx = anchorScreenPx,
                anchorBottomScreenPx = anchorBottomScreenPx,
                actions = actions,
                isActionEnabled = isActionEnabled,
                onAction = { action ->
                    when (action) {
                        SelectedElementMenuAction.Crop -> onCrop()
                        SelectedElementMenuAction.Delete -> onDelete()
                        SelectedElementMenuAction.BringToFront ->
                            onReorder(checkNotNull(action.toOverlayReorder()))
                        SelectedElementMenuAction.BringForward ->
                            onReorder(checkNotNull(action.toOverlayReorder()))
                        SelectedElementMenuAction.SendBackward ->
                            onReorder(checkNotNull(action.toOverlayReorder()))
                        SelectedElementMenuAction.SendToBack ->
                            onReorder(checkNotNull(action.toOverlayReorder()))
                    }
                },
                onDismiss = onDismiss
            )
        }
    }
}

/**
 * 텍스트 context menu — 메뉴 rect · anchor 를 이 스코프 안에서 산출한다.
 *
 * 메뉴는 밖 터치로 닫히지 않아(`TextContextMenu` 의 `dismissOnClickOutside = false`) 열린 채 pan · pinch 할 수 있다.
 * 그때마다 배율 · 변환이 바뀌어 anchor 를 다시 산출해야 하는데, 그 읽기를 콘텐츠 캔버스 본문에 두면 프레임마다 본문 전체가
 * 다시 구성된다. 그래서 배율 · 변환 · viewport 크기는 이 함수 안에서 읽는다 — 메뉴가 열려 있는 동안의 pan · pinch 는 이
 * 함수만 다시 구성한다. 이 함수는 레이아웃 노드를 만들지 않으므로 Popup 의 기준(anchor) 노드는 호출한 outer Box 그대로다.
 * 게이트(요청 · 입력 모드 · 항목 · 선택 드래그)는 호출부가 판정하고, 산출 단계 · 뷰포트 이탈 게이트는 호출부 블록 주석과 같다.
 *
 * @param request 메뉴 요청 — 선택 갈래 / caret 갈래.
 * @param selectionFragments 선택 fragment(선택 갈래의 rect 원천).
 * @param caretPosition caret 위치(caret 갈래의 rect 원천 — 캔버스 본문의 단일 산출점).
 * @param transformState 뷰포트 변환 provider(호출 시점 값).
 * @param viewportSize viewport 크기 provider(호출 시점 값).
 */
@Composable
private fun TextContextMenuHost(
    request: TextContextMenuRequest,
    selectionFragments: List<SelectionFragment>,
    caretPosition: CaretPosition?,
    document: Document,
    dpi: Float,
    inputCoordinateResolver: InputCoordinateResolver,
    transformState: () -> TransformState,
    viewportSize: () -> IntSize,
    actions: List<TextContextMenuAction>,
    isActionEnabled: (TextContextMenuAction) -> Boolean,
    onAction: (TextContextMenuAction) -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val textMenuRects: List<PageAnchoredRect> = when (request) {
        TextContextMenuRequest.Selection ->
            selectionFragments.flatMap { fragment ->
                fragment.rects.map { PageAnchoredRect(fragment.pageId, it) }
            }
        // caret 갈래는 본문 상단 hoist 된 [caretPosition](caret 위치 단일 산출점)을 그대로
        //   소비한다 — 같은 키(cursor / document / layoutEngine)로 같은
        //   [LayoutEngine.resolveCaretPosition] 을 이 블록에서 다시 질의하면 caret 해상이
        //   두 곳에서 파생돼 SSoT 가 깨진다(CursorLayer·추종 키와 같은 값이어야 한다).
        TextContextMenuRequest.Caret ->
            caretPosition?.let { listOf(PageAnchoredRect(it.pageId, it.rect)) } ?: emptyList()
    }
    // 하단 anchor 핸들 여유 — Selection 갈래만. 핸들은 마지막 rect 하단에서 화면 dp 로
    //   드리우므로(배율 무관, SelectionHandleLayer) 여유도 화면 dp 를 표시 시점 배율로 EMU 화해
    //   더한다 — 뒤집힌(flip) 배치의 Popup 상단이 핸들 시각 하단 아래에 놓인다. Caret 갈래는
    //   핸들이 없어 0. 상단 anchor 는 이 값과 무관하다(위쪽 배치 불변).
    val textMenuBottomClearanceEmu = when (request) {
        TextContextMenuRequest.Selection -> screenLengthToPageLocalEmu(
            screenPx = with(density) { TEXT_CONTEXT_MENU_HANDLE_CLEARANCE_DP.dp.toPx() },
            scale = transformState().scale,
            dpi = dpi
        )
        TextContextMenuRequest.Caret -> 0L
    }
    val textMenuAnchors = textContextMenuAnchors(textMenuRects, textMenuBottomClearanceEmu)
    if (textMenuAnchors != null &&
        anyTextMenuRectIntersectsViewport(textMenuRects, viewportSize()) { pageId, point ->
            inputCoordinateResolver.pageLocalEmuToScreenPx(
                document = document,
                pageId = pageId,
                anchor = point,
                dpi = dpi,
                transformStateProvider = transformState,
                transformOriginScreenXProvider = { ViewportPivot.center(viewportSize()).x },
                transformOriginScreenYProvider = { ViewportPivot.center(viewportSize()).y }
            )
        }
    ) {
        val (topAnchor, bottomAnchor) = textMenuAnchors
        val textMenuAnchorScreenPx = inputCoordinateResolver.pageLocalEmuToScreenPx(
            document = document,
            pageId = topAnchor.pageId,
            anchor = topAnchor.point,
            dpi = dpi,
            transformStateProvider = transformState,
            transformOriginScreenXProvider = { ViewportPivot.center(viewportSize()).x },
            transformOriginScreenYProvider = { ViewportPivot.center(viewportSize()).y }
        )
        val textMenuAnchorBottomScreenPx = inputCoordinateResolver.pageLocalEmuToScreenPx(
            document = document,
            pageId = bottomAnchor.pageId,
            anchor = bottomAnchor.point,
            dpi = dpi,
            transformStateProvider = transformState,
            transformOriginScreenXProvider = { ViewportPivot.center(viewportSize()).x },
            transformOriginScreenYProvider = { ViewportPivot.center(viewportSize()).y }
        )
        if (textMenuAnchorScreenPx != null && textMenuAnchorBottomScreenPx != null) {
            TextContextMenu(
                anchorScreenPx = textMenuAnchorScreenPx,
                anchorBottomScreenPx = textMenuAnchorBottomScreenPx,
                actions = actions,
                onAction = onAction,
                onDismiss = onDismiss,
                isActionEnabled = isActionEnabled
            )
        }
    }
}

/**
 * 텍스트 context menu 표출 게이트 7항(editor Spec §24.4) — [rects] 중 하나 이상이 뷰포트와
 * 교차하는지 판정한다.
 *
 * 각 rect 의 두 대각 코너(page-local EMU)를 [toScreenPx] 로 viewport-local px 로 변환해 화면
 * rect 를 구성하고, viewport rect `[0, viewportSize.width) x [0, viewportSize.height)` 와
 * 겹치는지 본다. 코너 변환이 하나라도 실패하면(owner page 미발견 등) 그 rect 는 교차하지 않는
 * 것으로 취급한다 — 기존 anchor 산출 실패(게이트 4·5항) 취급과 동일하다.
 *
 * 술어를 anchor 두 점이 아니라 rect 전체로 잡는다 — 줄바꿈으로 wrap 된 다중 rect 선택 +
 * 고배율에서는 anchor(첫 rect 상단·마지막 rect 하단)가 둘 다 뷰포트 밖인데 중간 rect 는 화면에
 * 보이는 배치가 성립하고, anchor 기준 게이트는 그 경우 "하이라이트만 보이고 메뉴는 숨는" 금지
 * 상태를 스스로 만든다.
 *
 * @param rects 문서 순서의 page 귀속 rect 목록(선택 fragment 경로 다중 rect, caret 경로 단일 rect).
 * @param viewportSize viewport pixel 크기.
 * @param toScreenPx page-local EMU 점을 viewport-local px 로 forward 하는 함수
 *   ([InputCoordinateResolver.pageLocalEmuToScreenPx] pageId 키 overload 위임, null = 변환 실패).
 * @return 하나 이상의 rect 가 뷰포트와 교차하면 true.
 */
private fun anyTextMenuRectIntersectsViewport(
    rects: List<PageAnchoredRect>,
    viewportSize: IntSize,
    toScreenPx: (PageId, PointEMU) -> Offset?
): Boolean {
    if (viewportSize.width <= 0 || viewportSize.height <= 0) return false
    val viewportWidthPx = viewportSize.width.toFloat()
    val viewportHeightPx = viewportSize.height.toFloat()
    return rects.any { anchored ->
        val topLeftPx = toScreenPx(anchored.pageId, PointEMU(anchored.rect.left, anchored.rect.top))
        val bottomRightPx = toScreenPx(anchored.pageId, PointEMU(anchored.rect.right, anchored.rect.bottom))
        if (topLeftPx == null || bottomRightPx == null) {
            false
        } else {
            val left = minOf(topLeftPx.x, bottomRightPx.x)
            val right = maxOf(topLeftPx.x, bottomRightPx.x)
            val top = minOf(topLeftPx.y, bottomRightPx.y)
            val bottom = maxOf(topLeftPx.y, bottomRightPx.y)
            left < viewportWidthPx && right > 0f && top < viewportHeightPx && bottom > 0f
        }
    }
}

/**
 * 중앙 정렬 center 발화 트리거 입력 묶음 — snapshotFlow 재방출 동치 비교
 * ([distinctUntilChanged]) 단위.
 *
 * 6 필드 모두 center 발화 조건 또는 측정 생명주기에 영향을 주는 입력이다. [viewportWidth]/
 * [viewportHeight] 는 `viewportSize`(IME 로 축소된 유효 높이)가 아니라 `centerBasisSize`(IME
 * inset 이전 측정 높이)에서 읽는다 — IME 표출로 유효 viewport 만 줄고 basis 가 불변인 프레임에서는
 * 이 트리거 자체가 재방출되지 않아야 초기 center(fit) 가 재적용되지 않기 때문이다.
 *
 * - [viewportWidth] : 측정 완료 판정 source 이자 가로 offsetX 산식 입력.
 * - [viewportHeight] : centering 도메인 전제 — `computeInitialTransform` 의 IDENTITY
 *   early-return 게이트 (width>0 AND height>0) 정합. `computeFitScale` 이 세로 binding 인
 *   문서 기하(태블릿 landscape 캔버스 위 세로로 긴 페이지)에서는 이 값이 **배율(scale) 자체를
 *   바꾸고**, 배율이 `centered(...)` 의 offsetX 산식 입력이라 결과 offsetX 도 함께 바뀐다 — 순수
 *   측정-게이트 입력이 아니다. height 미측정 프레임이 IDENTITY 를 commit·소진하는 것을 차단하는
 *   게이트 역할은 여전히 겸한다.
 * - [crossExtentPx] : 문서 교차축 최대 길이(상하 = 최대 폭, 좌우 = 최대 높이) — 빈 문서 판정 source.
 * - [axis] : 적용 페이지 배열 축 — 축이 바뀐 뒤의 기준값 분기가 옛 축의 commit 을 "지금 트리거와 같다"
 *   로 오판하지 않게 한다(교차축 크기가 우연히 같은 경우 포함).
 * - [userHasTransformed] : 사용자 조작 가드. false 복귀가 재방출을 일으켜 재center 를 보장.
 * - [documentId] : 문서 swap 1 회 재center 트리거.
 *
 * 동일 6 값이면 `==` 가 true → 재방출 억제. 어느 한 필드라도 변하면 `==` 가 false → 재방출.
 *
 * `internal` 가시성 — 순수 단위 테스트(재방출 동치 · [InitialPlacementBaseDecision] 의 기준값
 * 분기 판정)가 테스트 로컬 재현 없이 이 실 값 타입을 직접 구성해 검증한다.
 */
internal data class CenterTrigger(
    val viewportWidth: Int,
    val viewportHeight: Int,
    val crossExtentPx: Float,
    val axis: PageFlowAxis,
    val userHasTransformed: Boolean,
    val documentId: DocumentId
)

/**
 * 커서 추종 스크롤 트리거 키 — [CaretPosition] 의 content-space rect 가 바뀌는 모든 경로
 * 를 관측하기 위한 최소 튜플.
 *
 * - [pageId] : 오버플로 자식 진입·백스페이스 병합 상향 등 표시 페이지 전환을 포착한다.
 * - [rect] : page-local EMU 전체(top/bottom 뿐 아니라 left 도 포함) — 같은 줄 타이핑은 left 만
 *   바뀌므로, 세로 성분만으로 키를 줄이면 첫 글자 입력이 키 변화로 관측되지 않는다.
 * - [pageMainOriginPx] : 커서 페이지 이전 페이지의 `ApplyPageSettings` 등 reflow 로 page-local
 *   rect 는 불변인 채 content rect 만 옮겨지는 경로를 포착한다. 페이지 원점의 **주축** 성분만
 *   싣는다(상하 = Y, 좌우 = X) — 교차축 성분을 실으면 다른 페이지의 교차축 크기 변화만으로 이
 *   페이지 원점의 교차축 성분(문서 교차축 최대 길이 중심축 정렬)이 바뀌어 caret 이동과 무관한 재추종이
 *   발화한다. 그 경우의 화면은 재-clamp 의 교차축 중심축 보존이 고정한다.
 *
 * `transformState`/`viewportSize`/`document` 인스턴스는 의도적으로 제외한다 — 포함하면 pan/zoom·
 * 리사이즈·caret 무관 편집마다 재평가되어 자기 루프 또는 과다 발화가 된다.
 */
private data class CaretFollowKey(
    val pageId: PageId,
    val rect: RectEMU,
    val pageMainOriginPx: Float
)

/**
 * 중앙 정렬 center 발화 가드 술어 — Android/Compose 비의존 순수 함수.
 *
 * 가드 정의 SSoT (DRY) 로, center 결선의 collect 본문에서 호출되어 distinctUntilChanged
 * 통과 후 가드 상태를 fresh 평가한다.
 */
internal object CenterTriggerDecision {
    /**
     * 측정 완료(width>0 AND height>0) + 비어있지 않은 문서 + 사용자 미조작 시에만 center 발화.
     *
     * viewport 게이트 (`width>0 AND height>0`)는 재사용 도메인 산식
     * `computeInitialTransform` 의 IDENTITY early-return 게이트와 동치 — height>0 을 누락하면
     * width>0 & height==0 측정 중간 프레임에서 IDENTITY(offsetX=0)가 commit·소진되어 좌상단
     * 고착이 height 축에서 재현되므로, viewport 유효성 게이트를 도메인 산식과 정확히 일치시킨다.
     *
     * @param viewportWidth viewport pixel 가로 (측정 완료 판정).
     * @param viewportHeight viewport pixel 세로 (centering 도메인 전제).
     * @param crossExtentPx 문서 교차축 최대 길이 pixel (빈 문서 판정).
     * @param userHasTransformed 사용자 pan/zoom 발생 가드.
     * @return 위 4 조건을 모두 충족하면 true.
     */
    fun shouldCenter(
        viewportWidth: Int,
        viewportHeight: Int,
        crossExtentPx: Float,
        userHasTransformed: Boolean
    ): Boolean =
        viewportWidth > 0 && viewportHeight > 0 && crossExtentPx > 0f && !userHasTransformed
}

/**
 * 페이지 점프 · 커서 추종 · 되돌림 노출 세 기준값 분기가 "지금 화면에 보이는 변환" 을 기준으로
 * 쓸지 "초기 배치를 다시 산출한 값" 을 기준으로 쓸지 가르는 가드 술어 — Android/Compose
 * 비의존 순수 함수([CenterTriggerDecision] 과 동형).
 *
 * [userHasTransformed] 가 참(사용자가 이미 뷰포트를 조작했다)이면 무조건 현재 변환을 쓴다.
 * 거짓이면 초기 배치 writer 가 이 문서에서 마지막으로 commit 한 트리거([committed])와 지금
 * 시점의 트리거([current])가 같은지로 가른다.
 *
 * - 같으면 — 초기 배치가 지금의 기준 입력(기준 크기 · 문서 교차축 최대 길이 · 축 · 문서 id)으로 이미 화면에
 *   반영됐다. 그 뒤 화면 변환을 바꾼 것은 재-clamp 보정뿐이므로(사용자 조작 · 점프 · 추종 ·
 *   되돌림 · 방향 전환 · 화면 유지는 래치를 세운다) 지금 화면에 보이는 변환이 곧 기준이다. 트리거는 문서 **구조**
 *   (페이지 수 · 높이)를 담지 않으므로, commit 이후 앵커 페이지 앞에 페이지가 끼어들어도 이
 *   갈래에 남는다 — 그때 초기 배치를 재산출하면 앵커가 새 문서 위의 다른 위치로 해상되어 화면에
 *   보이지 않는 기준값이 되기 때문에, 재산출하지 않는 것이 이 갈래의 목적이다.
 * - 다르면 — 아직 한 번도 commit 되지 않았거나 commit 이후 기준 입력이 바뀌어 writer 가 곧
 *   재commit 할 창이다. 그 writer 가 commit 할 값과 같은 초기 배치를 다시 산출해 기준으로 쓴다
 *   (첫 commit 전에 요청이 와도 초기 중앙 정렬을 잃지 않는다).
 */
internal object InitialPlacementBaseDecision {
    fun usesCurrentTransform(
        userHasTransformed: Boolean,
        committed: CenterTrigger?,
        current: CenterTrigger
    ): Boolean = userHasTransformed || committed == current
}

/**
 * [CenterTrigger] 초기 배치 writer 가 최근 commit 한 값의 composition 비관측 보관소
 * ([ContentWidthBasisHolder] 와 동형 — `State` 가 아니므로 갱신이 재구성을 유발하지 않는다).
 * 문서마다 새로 만들어지며(문서 전환 시 이전 commit 은 새 문서와 무관), commit 전에는 null 이다.
 */
internal class InitialPlacementCommitHolder(var last: CenterTrigger? = null)

/**
 * 뷰포트 이탈 캡처 판정 결과 — 이탈 캡처 효과가 집행할 행동 3갈래.
 *
 * - [Record] : 캡처된 지점을 새 앵커로 기록한다.
 * - [Retain] : 아무 것도 하지 않는다(진입 앵커를 그대로 둔다, 또는 방어적 null 캡처를 버린다).
 * - [Clear] : 저장된 앵커를 지운다(순수 fit-whole 세션).
 */
internal sealed interface ViewportAnchorCaptureOutcome {
    data class Record(val anchor: ViewportAnchor) : ViewportAnchorCaptureOutcome
    data object Retain : ViewportAnchorCaptureOutcome
    data object Clear : ViewportAnchorCaptureOutcome
}

/**
 * 뷰포트 이탈 캡처 판정 가드 술어 — Android/Compose 비의존 순수 함수([CenterTriggerDecision] 과
 * 동형).
 *
 * 사용자가 뷰포트를 조작한 적이 있으면([userHasTransformed]) 이번 캡처가 최신 위치다 — 해상되면
 * ([captured] non-null) 그 지점을 [ViewportAnchorCaptureOutcome.Record] 로 기록하고, 방어적으로
 * null(측정 전·빈 문서)이면 [ViewportAnchorCaptureOutcome.Retain](아무 것도 하지 않는다).
 *
 * 사용자가 조작한 적이 없으면 이번 캡처는 진입 배치를 그대로 되읽은 것일 뿐이라 새 정보가
 * 아니다 — 진입 앵커가 있으면([hasRestoreAnchor]) 그 값을 재캡처로 덮어쓰지 않고
 * [ViewportAnchorCaptureOutcome.Retain] 하고(재캡처는 clamp 된 지점이 원 앵커를 덮어 viewport 가
 * 세션마다 표류하게 한다), 진입 앵커도 없으면(순수 fit-whole 세션) [ViewportAnchorCaptureOutcome
 * .Clear] 로 저장된 앵커를 지운다.
 */
internal object ViewportAnchorCaptureDecision {
    fun decide(
        userHasTransformed: Boolean,
        hasRestoreAnchor: Boolean,
        captured: ViewportAnchor?
    ): ViewportAnchorCaptureOutcome = if (userHasTransformed) {
        captured?.let { ViewportAnchorCaptureOutcome.Record(it) } ?: ViewportAnchorCaptureOutcome.Retain
    } else if (hasRestoreAnchor) {
        ViewportAnchorCaptureOutcome.Retain
    } else {
        ViewportAnchorCaptureOutcome.Clear
    }
}

/**
 * 문서 교차축 크기 재-clamp 보정의 직전 기준값 — 재-clamp effect 가 매 재발화마다 [reclampWidthBasis]
 * 보관소([ContentWidthBasisHolder])에 남기는 (문서 · dpi · 축 · 교차축 크기) 스냅숏이다.
 *
 * @property documentId 스냅숏 시점 문서 id — 문서 전환 프레임을 판별하는 키.
 * @property dpi 스냅숏 시점 화면 dpi — 화면 density 가 바뀌어(표시 크기 변경 등) 폭 px 의 격자가
 *   달라진 프레임을 판별하는 키(격자가 다른 두 폭 px 의 반-차는 중심축 이동량이 아니다).
 * @property axis 스냅숏 시점 적용 페이지 배열 축 — 축이 바뀐 프레임은 "같은 배치의 교차축 크기 변화" 가
 *   아니다(전환 writer 가 이미 맞춘 변환에 보정이 이중으로 얹히지 않게 한다).
 * @property crossExtentPx 스냅숏 시점 문서 교차축 최대 길이(px — 상하 = 최대 폭, 좌우 = 최대 높이).
 */
internal data class ContentWidthBasis(
    val documentId: DocumentId,
    val dpi: Float,
    val axis: PageFlowAxis,
    val crossExtentPx: Float
)

/** [ContentWidthBasis] 의 composition 비관측 보관소 — `State` 가 아니므로 갱신이 재구성을 유발하지 않는다. */
private class ContentWidthBasisHolder(var last: ContentWidthBasis)

/**
 * 교차축 최대 길이 변화 시 확대 상태 교차축 중심축 고정
 * ([constrainTransformKeepingCenterAxis][ViewportCalculator.constrainTransformKeepingCenterAxis]) 발화 가드 술어 — Android/Compose 비의존 순수 함수 ([CenterTriggerDecision] 과 동형).
 */
internal object ContentWidthReclampDecision {
    /**
     * 사용자 변형 상태(확대/이동 등으로 clamp 가 수동 위치를 보존해야 하는 상태) + 같은 문서 +
     * 같은 dpi + 같은 축 + 교차축 크기 변화 5 조건을 모두 충족할 때만 중심축 보정을 발화한다.
     *
     * [previous] 가 null(재-clamp effect 최초 발화 — [ContentWidthBasisHolder] 는 항상 현재 크기로
     * seed 되므로 실제로는 도달하지 않는 방어적 분기)이거나 [userHasTransformed] 가 false(문서
     * 전환 직후·초기 진입 등 CenterTrigger 가 절대값을 쓰는 구간)이면 false — 두 writer 의 발화
     * 조건이 서로 소라 이중 적용이 effect 실행 순서와 무관하게 차단된다. 문서·dpi·축이 다르면(문서
     * 전환·화면 density 변화·방향 전환) 두 크기 px 비교 자체가 무의미하므로 false. 크기가 같으면
     * 보정량이 0 이라 false(무해하나 불필요한 재-clamp 재계산을 피한다).
     *
     * @param previous 직전 스냅숏 (재-clamp effect 최초 발화 시 이론상 null).
     * @param current 이번 스냅숏.
     * @param userHasTransformed 사용자 pan/zoom/점프/추종/되돌림/방향 전환/화면 유지 발생 가드.
     * @return 5 조건을 모두 충족하면 true.
     */
    fun keepsCenterAxis(
        previous: ContentWidthBasis?,
        current: ContentWidthBasis,
        userHasTransformed: Boolean
    ): Boolean =
        previous != null && userHasTransformed &&
            previous.documentId == current.documentId &&
            previous.dpi == current.dpi &&
            previous.axis == current.axis &&
            previous.crossExtentPx != current.crossExtentPx
}

/**
 * [EditorCanvas] 내부 노드의 테스트 가시성 태그 — 테스트가 실제 렌더 노드 위치를 단언하기 위한
 * 식별자다. 프로덕션 동작/레이아웃에 영향을 주지 않는다 ([androidx.compose.ui.platform.testTag]
 * 는 semantics 메타데이터만 부여).
 */
object EditorCanvasTestTags {
    /**
     * content-anchored sub-Box 태그 — graphicsLayer 가 적용된 inner Box 의 자식으로,
     * content origin 배치(visibleW, visibleH)에 의해 origin 이 content origin (= 콘텐츠 좌상단 — 주축 시작 ·
     * 교차축 최대 page 의 교차축 시작) 에 정합한다. 따라서 이 노드의 root 기준 top-left 는 화면상
     * content 공간 원점의 위치와 동일하다 — 중앙 정렬 여부(문서 전체 대칭 vs 좌상단)와 변환 결과를
     * 결정적으로 측정하는 단일 지점. 크기는 누적 치수(상하 = (최대 폭, 높이 합), 좌우 = (폭 합, 최대
     * 높이))라 적용 페이지 배열 축을 드러낸다.
     *
     * 이 노드의 `size` 는 [ContentCanvasNodeExtentBudget] 으로 절사한 값이다 — 절사 발동 구간의
     * `size.width`/`size.height` 는 원값(cumulative content px)이 아니라 예산 상한이며, 화면상
     * content 공간 원점 위치(top-left)만 결정적으로 정합한다.
     */
    const val CONTENT_ANCHOR: String = "editor_canvas_content_anchor"

    /**
     * main 렌더 Canvas 태그 — text / handwriting / shape / image 본문(`renderViewport`)을 그리는
     * 노드. 오버레이·caret 의 draw 무효화가 이 노드의 display list 재기록을 유발하지 않음을
     * 단언하는 구조 가드의 단일 대상 노드다.
     */
    const val CONTENT_CANVAS: String = "editor_canvas_content_canvas"

    /**
     * 페이지 chrome 레이어 태그 — 페이지 그림자 · 테두리(화면 전용 표시)를 그리는 노드. graphicsLayer 가 적용된
     * inner Box 의 첫 자식이라 [CONTENT_CANVAS] 보다 아래에 합성되고, [CONTENT_CANVAS] 와 같은 draw 무효화 격리
     * layer 를 가진다.
     */
    const val PAGE_CHROME: String = "editor_canvas_page_chrome"

    /**
     * graphicsLayer 가 적용된 inner Box 태그 — padded 치수(paddedW, paddedH) 고정 크기로 강제
     * layout 되는 노드. 이 노드의 root 기준 위치는 (inner Box layout placement + graphicsLayer
     * translation) 의 합이다. [CONTENT_ANCHOR] 와의 차이를 통해 layout-placement 항 과
     * graphicsLayer-translation 항 을 분리 측정할 수 있다.
     */
    const val GRAPHICS_LAYER_BOX: String = "editor_canvas_graphics_layer_box"

    /**
     * fit 상자 측정 전용 anchor 태그 — [CONTENT_ANCHOR] (content origin) 안 자식으로, span
     * `(0,0)~(fitBoxW, fitBoxH)` 을 차지한다. fit 상자는 [ViewportCalculator.computeFitBoxPx] — 상하 =
     * (문서 최대 폭, 첫 page 높이), 좌우 = (첫 page 폭, 문서 최대 높이) — 이고 진입 fit 배율 · 중앙 배치의
     * source 와 같다. origin 이 content origin (= 주축 시작 · 교차축 최대 page 의 교차축 시작) 에
     * 정합한다. 첫 페이지가 교차축 최대 page 면 이 노드의 top-left 와 주축 길이가 곧 첫 페이지의 화면
     * 위치 · 주축 길이이지만, 첫 페이지가 교차축으로 더 작으면 그 페이지 자신의 교차축 시작은 원점
     * 교차축 성분만큼 안쪽이다. cumulative span (CONTENT_ANCHOR) 으로는 멀티페이지에서 첫 페이지 주축
     * 중앙을 직접 측정할 수 없으므로, 진입 정중앙 및 비-소실 검증의 단일 측정 지점으로 분리 부착한다.
     *
     * 이 노드의 `size` 도 [ContentCanvasNodeExtentBudget] 으로 절사한 값이다 — 절사 발동 구간에서
     * 이 앵커의 의미는 `min(fit 상자, 예산)` 으로 한정된다.
     */
    const val FIRST_PAGE_ANCHOR: String = "editor_canvas_first_page_anchor"

    /**
     * outer Box(viewport) 태그 — 캔버스 rect(viewport pixel 영역) 측정 전용. 이 Box 는 선택
     * element context menu [androidx.compose.ui.window.Popup] 을 emit 한 직접 부모이며, 그
     * `boundsInRoot` 가 곧 [com.starpiece.docunote.presentation.compose.screens.components.AnchorPositionProvider]
     * 가 소비하는 `anchorBounds`(window 원점 재기준 + clamp/flip 판정 영역)의 실측 대응면이다.
     *
     * 이 Box 는 viewport clip 면의 소유 노드다(`.clipToBounds()`) — 단 자기 clip 은 자기 bounds 에
     * 무영향이다(자기 크기와의 교집합 = 항등, Compose UI 1.7.3 `rectInParent` 실측 전제 — BOM
     * 상향 시 재확인). clipped/unclipped 분기는 이 노드 자신이 아니라 자손 노드([CONTENT_ANCHOR]
     * 등)에서만 관측된다. `SelectedElementContextMenuOriginGuardTest` 의
     * `getUnclippedBoundsInRoot` 선택 근거는 본 clip 결선과 무관하다.
     */
    const val VIEWPORT_BOX: String = "editor_canvas_viewport_box"
}

/**
 * 가시 페이지 이미지의 원본 — 원본이 메모리에 있는 것만. 스포이드 그림이 원본 비트맵 준비를 기다릴 대상이다. 가시 페이지의
 * 이미지 집합은 원본 비트맵 보존 범위와 같은 산출([originalBitmapRetentionKeys] 의 가시 페이지 몫)로 얻는다.
 */
private fun visibleImageOriginals(
    viewportPages: List<PageViewport>,
    mediaContext: RenderMediaContext,
    axis: PageFlowAxis,
): Map<MediaBodyKey, MediaBody> =
    originalBitmapRetentionKeys(viewportPages, emptyList(), 0f..0f, axis, mediaContext.dpi)
        .mapNotNull { key -> mediaContext.bodies.peek(key)?.let { key to it } }
        .toMap()
