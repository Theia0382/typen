package com.starpiece.docunote.presentation.compose.screens

import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.tracing.trace
import com.starpiece.docunote.domain.common.tracing.TraceSectionNames
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.R
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.application.viewmodel.PlacementGhost
import com.starpiece.docunote.application.viewmodel.element.ContextMenuRequest
import com.starpiece.docunote.application.viewmodel.element.ElementTransformMode
import com.starpiece.docunote.application.viewmodel.text.TextContextMenuRequest
import com.starpiece.docunote.domain.common.logging.identityHex
import com.starpiece.docunote.domain.document.OverlayReorder
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.findOwnerPageId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.isMoveCursorCoordinateUnresolvable
import com.starpiece.docunote.domain.editor.orderSelectionByDocumentPosition
import com.starpiece.docunote.domain.layout.DpiConstants
import com.starpiece.docunote.domain.layout.GraphicsLayerSpec
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TextGeometryQuery
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.presentation.compose.components.ModeHintBanner
import com.starpiece.docunote.presentation.compose.screens.layers.ImageLayer
import com.starpiece.docunote.presentation.compose.screens.layers.ImagePlacementDimLayer
import com.starpiece.docunote.presentation.compose.screens.layers.ImagePlacementGhostLayer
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
import com.starpiece.docunote.presentation.compose.screens.layers.RevealHighlightLayer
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
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.layout.ViewportPivot
import com.starpiece.docunote.presentation.layout.screenLengthToPageLocalEmu
import com.starpiece.docunote.presentation.logging.AndroidLogger
import com.starpiece.docunote.presentation.rendering.PageGap
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.ViewportCalculator
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import com.starpiece.docunote.presentation.compose.screens.layers.movingBundleIds
import com.starpiece.docunote.presentation.compose.screens.components.BundleContextMenu
import com.starpiece.docunote.presentation.compose.screens.components.LassoPasteMenu
import com.starpiece.docunote.presentation.compose.screens.model.BundleMenuAction
import com.starpiece.docunote.presentation.compose.screens.model.PageAnchoredPoint
import com.starpiece.docunote.application.viewmodel.element.LassoSelectionController

/**
 * 편집 캔버스 · 뷰포트 중재기의 DEBUG 로그 태그 — 실기기 검증의 로그 앵커(caret 해상 · 뷰포트 writer 기록 · 이탈 캡처)가 이 태그로
 * 거른다.
 */
internal const val EDITOR_CANVAS_LOG_TAG = "EditorCanvas"

/**
 * Editor 의 Compose Canvas — [RenderingPipeline] 단일 entry 결선 + [ViewportCalculator] 가시
 * 영역 산출 + Box(viewport) / outer pointerInput Layer / inner Box(명시 변환 layer, 배율 무관
 * 여백 cover) / Canvas(content) 분리 + content-anchored sub-Box (자식 Layer 좌표 정합) +
 * [InputMode] 별 시각 Layer 분기 + 단일 [EditorInputLayer] always-on mount.
 *
 * # 구성 단위
 *
 * 이 함수 본문은 상태 수집 · 파생 · outer Box 와 그 직접 자식(입력 계층 · 메뉴 host · 배너)을 맡고, 나머지는 같은 자리에서
 * 부르는 세 단위가 맡는다 — 뷰포트 writer 효과([EditorViewportWriterEffects] — 초기 배치 수집 · writer 처리 효과), 등록 효과
 * ([EditorCanvasRegistrations] — 상주 통지 · 원본 비트맵 보존 · provider 등록 · 현재 페이지 상향 · 이탈 캡처), 콘텐츠 레이어
 * ([EditorContentLayers] — 아래 2항의 inner Box 와 7항의 시각 Layer). 협력자 · 콜백은 인자 묶음
 * ([EditorCanvasSession] 등)으로 받으며 기본값이 없다 — 시각 Layer 와 입력 계층은 늘 마운트된다.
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
 *    zoom + pan)으로 수집해 `onViewportTransform` 콜백으로 뷰포트 중재기([EditorViewportArbiter])의 [TransformState] 를
 *    갱신한다. page scroll 은 [TransformState] (zoom + pan) 단독 SSoT — `verticalScroll` 등 경쟁
 *    path 부재.
 *
 * 2. **inner Box (명시 변환 layer, 배율 무관 여백 cover) — 시각 Layer 영역.** outer Box 의
 *    자식으로 inner [Box] 가 placement 되며, 다음 modifier chain 적용:
 *    - padded size 고정 크기 측정(layout 블록 — `requiredSize` 와 같은 동작을 layout 단계에서 읽는다, 부모
 *      Constraints clamp 차단). padded size = `cumulativeContentSize + 2 * 여백`, 여백 =
 *      `ceil(viewport / MIN_SCALE)` — 모든 배율의 가시 치수 이상이라 어느 방향으로 밀어도 viewport 안이 노드 범위로
 *      덮이고, 배율과 무관해 pinch 에 다시 측정하지 않는다.
 *    - 같은 layout 블록의 배치 단계에서 명시 [androidx.compose.ui.graphics.layer.GraphicsLayer]
 *      (`rememberGraphicsLayer`)에 [TransformState.scale] / 이동 / pivot 을 직접 쓰고([applyContentTransform])
 *      `placeWithLayer` 로 놓는다 — pan · pinch 프레임은 재배치만 일으키고(같은 layer · 같은 위치) 이 Composable
 *      을 다시 구성하지 않으며, Compose 가 레이아웃 변화를 알리지 않아 접근성 · content capture 재계산을
 *      깨우지 않는다. 이동 산식 = `((-offsetX - 여백W) * scale, (-offsetY - 여백H) * scale)` — inner Box (0, 0)
 *      이 viewport (0, 0) 에 놓이고, inner Box 안 `(여백W, 여백H)` 위치 (= content origin) 이 viewport
 *      `(-offsetX, -offsetY)` 에 정합 (scale = 1 기준). pivot 은 layer-local px `(Px = viewportW/2,
 *      Py = viewportH/2)` — scale-불변 중앙 정합 (forward `screen = (c − offset)·scale + Px·(1 − scale)`,
 *      Y 동형). pinch zoom centroid 보정은 viewportCascade 의 pivot = centroid − Px / − Py 가 담당하고,
 *      [TransformState.zoom] 은 origin-relative pivot 순수 계약 (domain) 을 유지한다.
 *    - inner Box 의 자식으로 안 [Canvas] — content-anchored sub-Box 와 같은 content origin 배치
 *      (`배치(여백W, 여백H) · size(노드 예산 절사 cumulativeW, cumulativeH)`) 라 Canvas (0, 0) =
 *      content origin 이고, [RenderingPipeline.renderViewport] 의 content-pixel 좌표
 *      (`canvas.translate(o.x, o.y)`, 각 page 의 [PageViewport.pageOriginContentPx]) 가 원점 이동 없이
 *      자연 정합. 노드 크기 · 배치와 그리기 본문이 배율과 무관하므로 pinch 는 변환 layer 속성만 바꾸고 본문을
 *      다시 기록하지 않는다.
 *    - inner Box 의 자식으로 content-anchored sub-Box (modifier = 같은 content origin 배치
 *      `배치(여백W, 여백H) · size(cumulativeW, cumulativeH)`) — sub-Box origin = inner
 *      Box (여백W, 여백H) = content origin, sub-Box size = (cumulativeW, cumulativeH).
 *      sub-Box 의 자식 시각 Layer ([CursorLayer] / [InkPreviewLayer] / [ShapeLayer] /
 *      [ImageLayer]) 의 fillMaxSize Layer (0, 0) = content origin → page-local pixel +
 *      page 원점(x·y) 좌표 그리기 본문 자연 정합.
 *
 * 3. **outer pointerInput Layer — unzoomed input space, viewport 변형 단일 합류.** outer Box 의
 *    직접 자식으로 단일 [EditorInputLayer] 가 always-on placement (graphicsLayer 외부 → pointer
 *    event 좌표 = screen space, zoomed). [EditorInputLayer] 의 단일 펌프가 순수 제스처 엔진 판정에
 *    따라 손글씨 / 도형 / 텍스트 tap / element 조작 / viewport 변형으로 routing 한다. viewport 변형
 *    (1-finger Touch pan + 2-finger pinch zoom + pan)은 `onViewportTransform` 콜백으로 뷰포트 중재기
 *    ([EditorViewportArbiter])의 [TransformState] 를 갱신한다. 좌표 inverse 는
 *    [InputCoordinateResolver.screenPixelToPageLocalEMU] 의 transformState 인자 cascading 으로 처리.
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
 *    `computeCumulativeContentWidthPx`) — 모든 page 의 주축 길이와 이웃한 page 사이 간격의 누적(교차축은
 *    최대 길이) → padded size + content
 *    origin 배치(안 Canvas · content-anchored sub-Box) size 의 인자 source (원값). 좌표·pan·입력·컬링은
 *    이 원값을 그대로 소비하고, 노드 치수(안 Canvas · 두 sub-Box)만 [ContentCanvasNodeExtentBudget] 으로
 *    절사한 파생값을 바인딩한다 —
 *    Compose `Constraints` 가 표현 가능한 값으로 노드 layout 을 한정하는 조치이며 절사 발동
 *    구간에서도 그리기·입력은 원값 좌표로 그대로 도달한다.
 *
 * 6. **viewport 변형 (1-finger Touch pan + 2-finger pinch zoom + pan) — [EditorInputLayer] 합류.**
 *    pan / zoom gesture 의 수집·판정은 단일 [EditorInputLayer] 펌프가 담당한다. 펌프가 산출한
 *    cascade([TransformState.zoom] → [TransformState.pan] → [ViewportCalculator.constrainTransform])
 *    결과를 `onViewportTransform` 콜백으로 받아 뷰포트 중재기([EditorViewportArbiter.onGestureTransform])가 [TransformState] 를
 *    갱신하고 동시에 사용자 조작 가드(`userHasTransformed = true`)를 set 한다(gesture write 단일 합류점 —
 *    이후 split-view 재measure 시 center 재적용 차단). constrainTransform invariant: scale clamp
 *    (MIN_SCALE = 0.25 ~ MAX_SCALE = 4.0) + 축별 pan boundary clamp — 축 역할마다 규칙이 다르다:
 *    주축은 화면 중앙이 문서 주축 범위 안(배율 무관 — page 가장자리가 화면 중앙까지), 교차축은
 *    문서가 끝단 여유까지 화면에 들면 중앙 고정, 아니면 끝단 여유만큼 회색이 보이는 데까지 pan. 상세
 *    산식은 [com.starpiece.docunote.presentation.rendering.ViewportManagerImpl.constrainTransform] 위임.
 *    이 gesture cascade 는 [ViewportCalculator.constrainTransform] 의 유일한 호출 경로가 아니다 —
 *    문서·viewport 기하 변화(문서 축소 등) 시 뷰포트 중재기의 재-clamp writer 가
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
 *    | Z<0 | [PageChromeLayer] (inner Box 첫 자식 — content Canvas 앞) | 페이지 테두리 — 페이지를 캔버스 배경과 구분하는 화면 전용 표시(용지 바로 바깥 화면 1 px) | 항상 |
 *    | Z=0~2 | [Canvas] (RenderingPipeline.renderViewport) | 용지 + text + handwriting + shape + image 본문 | 항상 |
 *    | Z=2 | [InkPreviewLayer] | live stroke preview (PenType 분기) + ERASER 시각 커서 | 항상 |
 *    | Z=2.5 | [ShapeLayer] | liveShapeState preview + selected handles | 항상 |
 *    | Z=2.7 | [ImageLayer] | selected image handles | 항상 |
 *    | Z=2.71 | [ImagePlacementDimLayer] | 이미지 배치 모드의 페이지 바깥 dim (가시 페이지 사각형을 뚫음 — 바깥 사각형은 문서 누적 치수 + viewport 여유에서 직접 잡아 노드 치수 예산 절사와 무관) | 배치 모드([ImageViewModel.pendingPlacement] non-null) |
 *    | Z=2.72 | [ImagePlacementGhostLayer] | 배치 고스트 — 지금 놓으면 들어갈 이미지를 고스트 페이지 원점에 반투명으로 | 배치 모드 (고스트가 있을 때만 draw) |
 *    | Z=2.75 | [RevealHighlightLayer] | Undo/Redo 되돌림 지점 일시 강조 (채움 + 페이드) | always-on (강조 대상 없으면 draw 0 — InputMode 무관) |
 *    | Z=2.8 | [SelectionLayer] | 선택 하이라이트 | InputMode = TextInput + 비어있지 않은 selection fragment |
 *    | Z=2.9 | [com.starpiece.docunote.presentation.compose.screens.layers.SelectionHandleLayer] | 선택 핸들(양 끝 물방울) | InputMode = TextInput + 비어있지 않은 selection fragment(세션 무관) |
 *    | Z=2.95 | [ComposingUnderlineLayer] | 조합 구간 표지 — IME 가 아직 확정하지 않은 글자의 줄 박스 아래 끝에 caret 과 같은 색 · 두께의 밑줄 | InputMode = TextInput + 비어있지 않은 조합 구간 fragment |
 *    | Z=3 | [CursorLayer] | text caret | InputMode = TextInput + caret 해상(caret 위치 non-null) + selection fragment 없음 + IME 세션 활성 |
 *
 *    [ShapeLayer] / [ImageLayer] / [InkPreviewLayer] / [RevealHighlightLayer] 는 InputMode 결합
 *    분기 외 always-on placement — sub-Box (graphicsLayer 적용 inner Box 의 자식) 안 sibling →
 *    zoom + pan 시 page 따라감. 두 핸들 Layer 는 content 좌표로만 그리고 화면 변환은 이 graphicsLayer 하나가
 *    맡는다(레이어가 변환을 다시 적용하지 않는다).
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
 * (간접, 위 6항)와 뷰포트 중재기의 재-clamp writer(직접, 위 6항 참조) 양 경로로 호출된다.
 * pan boundary clamp 은 축 역할(주축 · 교차축)마다 규칙이 다르다 — 상세는 위 6항 참조.
 *
 * # Acceptance Criteria — gesture 처리 표
 *
 * 모든 gesture 는 단일 [EditorInputLayer] 펌프가 수집·판정한다. viewport 변형은 `onViewportTransform`
 * 콜백으로 뷰포트 중재기의 [TransformState] 를 갱신한다.
 *
 * | gesture | PointerType | 처리 |
 * |---------|-------------|------|
 * | 1-finger drag | Touch | [EditorInputLayer] → `ViewportTransform`(factor=1f) → onViewportTransform (엔진 진입 판정 — 도형 도구 무장 중이면 도형 path, 손가락-펜 켬이면 손글씨 path. 손가락-펜 켬이라도 텍스트 선택 핸들 · 선택된 element 위 down 은 그 조작) |
 * | 1-finger drag | Eraser (지우개 끝 · 측면 버튼을 누른 스타일러스) | [EditorInputLayer] 지우개 path (엔진 진입 판정 — InputMode · 현재 도구 무관, 지우개 도구 설정) |
 * | 1-finger drag | Stylus | [EditorInputLayer] 손글씨 path (엔진 진입 판정 — 도형 도구 무장 중이면 도형 path) |
 * | 2-finger pinch | 세는 Touch 둘(스타일러스 · 지우개 입력이 눌린 동안은 제외, 손가락 그리기 중이면 시작 창 안) | [EditorInputLayer] → `ViewportTransform`(zoom + pan) → onViewportTransform |
 * | 2-finger drag | 세는 Touch 둘(위와 같음) | [EditorInputLayer] → `ViewportTransform`(pan) → onViewportTransform |
 * | 1-finger tap | Touch | [EditorInputLayer] (TextInput → MoveCursor / element hit → 선택·조작 — 엔진 진입 판정: 도형 도구 무장 중이면 도형 path. 손가락-펜 켬이면 손글씨 path 가 slop 이내 150 ms 이하 tap 을 판정해 잉크를 거두고 이 처리로 넘긴다) |
 * | 1-finger tap | Eraser | [EditorInputLayer] 지우개 path (InputMode 무관, 엔진 진입 판정) |
 * | 1-finger tap | Stylus | [EditorInputLayer] 손글씨 path (엔진 진입 판정 — 도형 도구 무장 중이면 도형 path) |
 * | 1-pointer 누르기 · 끌기 · 떼기 (이미지 배치 모드) | 무관 | [EditorInputLayer] 배치 고스트 끌기 → 떼면 배치 확정 (엔진 진입 판정이 지우개 입력 · 손글씨 · 무시보다 먼저 배치로 보낸다 — [ImageViewModel.updatePlacementGhost] · [ImageViewModel.commitPlacement] 에 호출 시점의 편집 세대 layoutEngine 을 넘긴다) |
 *
 * # 좌표 정합 매트릭스
 *
 * | 영역 | 좌표 의미 |
 * |------|----------|
 * | outer Box | viewport pixel size (screen space) + viewport clip 면 |
 * | outer pointerInput Layer | screen space (zoomed) — inverse 는 [InputCoordinateResolver.screenPixelToPageLocalEMU] 안 transformState 인자 cascading 으로 처리 |
 * | inner Box 변환 layer translation | `((-offsetX - 여백W) * scale, (-offsetY - 여백H) * scale)` — content origin (= padded 안 (여백W, 여백H)) 이 viewport (-offsetX, -offsetY) 정합 (scale = 1 기준) |
 * | 안 Canvas | content-anchored sub-Box 와 같은 `배치(여백W, 여백H) · size(cumulativeW, cumulativeH)` — Canvas (0, 0) = content origin → [RenderingPipeline.renderViewport] 의 content-pixel 좌표 자연 정합(그리기 본문은 원점을 옮기지 않는다) |
 * | content-anchored sub-Box | `배치(여백W, 여백H) · size(cumulativeW, cumulativeH)` — sub-Box origin = content origin, 자식 시각 Layer 의 fillMaxSize Layer (0, 0) = content origin |
 *
 * # ShapeLayer / ImageLayer 의 좌표 (graphicsLayer 단일 변환)
 *
 * [ShapeLayer] / [ImageLayer] 는 inner Box (graphicsLayer 적용) 안 sibling placement 라 content 좌표로만
 * 그린다 — 화면 배율 · 이동은 graphicsLayer 의 transform 하나가 적용한다(레이어가 뷰포트 변환을 갖지 않는다).
 *
 * @param session 편집 세션 협력자(ViewModel 4종 · element 제어 · 렌더 · 산출 협력자) — 입력 계층 · 레이어 마운트의 필수 묶음.
 * @param document 렌더링 대상 [Document]([com.starpiece.docunote.application.viewmodel.EditorViewModel.document] 를 화면이
 *   수집한 값). 편집마다 새 인스턴스라 키잉은 `document.id` 로 한다.
 * @param cursor 현재 커서 — caret 위치의 단일 산출점(그리고 커서 추종 키)의 입력. [CursorLayer] 는 세션 활성 · 선택 없음일 때만
 *   마운트된다.
 * @param selection 현재 텍스트 선택 — 비-collapsed 이면 선택 하이라이트 · 핸들을 그리고 caret 을 숨긴다(커서 추종 규칙 7).
 * @param composingRange IME 가 아직 확정하지 않은 글자(조합 중인 글자)의 모델 범위 — 조합 없음은 null(의미 값). 선택과 같은
 *   질의로 조합 구간 밑줄을 그린다(화면 전용 — PDF · 썸네일에 나오지 않는다).
 * @param inputMode 현재 입력 모드 — content-anchored 시각 레이어 분기와 입력 계층 라우팅의 입력.
 * @param imeSessionActive IME 세션 활성 축 — caret 슬롯 마운트 게이트이자 입력 계층 재개 tap 판정의 입력(editor Spec §18.8).
 * @param pageFlowAxis 호스트가 정한 유효 페이지 배열 축(상하 · 좌우). 값이 바뀌면 뷰포트 중재기의 방향 전환 writer 가 화면 중앙
 *   지점을 유지한 채 적용 축을 바꾼다. 문서가 바뀌면 이 축으로 다시 시작한다.
 * @param rotationSnapEnabled 회전 스냅 설정(앱 바 더보기 메뉴의 켬 · 끔) — 입력 계층이 회전 핸들 drag 에 쓴다
 *   ([EditorInputLayer] 의 `rotationSnapEnabled`).
 * @param pen 펜 입력 설정(손가락 펜 · 펜 설정 · 지우개 입력 설정).
 * @param elementMenu 선택 element 컨텍스트 메뉴 결선 — 신호 · 항목 · 활성 판정은 화면이 정하고(단일 수집), 캔버스는 선택 element
 *   와의 기하 대조 · anchor · 표출만 맡는다.
 * @param textMenu 텍스트 컨텍스트 메뉴 결선 — 렌더 게이트를 지난 신호와 항목 · 활성 판정 · 실행 · 닫기.
 * @param input 입력 계층 상향 콜백(탭 · 페이지 밖 탭 · long-press 선택 dispatch 직전 · 직후 IME 동기 훅과 커서 · 선택이 바뀌기
 *   직전 훅).
 * @param viewportRequests 화면이 하향하는 뷰포트 단발 요청(페이지 점프 · 되돌림 · 화면 유지)과 재열기 복원 앵커.
 * @param viewportCallbacks 뷰포트 상향 콜백(요청 소진 · provider 등록 · 현재 페이지 · 이탈 캡처)과 IME 축소량 읽기.
 * @param formulaPanel 수식 편집 패널 결선 — 상태가 있으면 편집 위치 카드 창을 띄운다(null 이면 패널 결선 없음).
 * @param modifier Compose [Modifier](호출자가 [androidx.compose.foundation.layout.RowScope.weight] 등을 넘긴다).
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
internal fun EditorCanvas(
    session: EditorCanvasSession,
    document: Document,
    cursor: Cursor,
    selection: Selection,
    composingRange: Selection?,
    inputMode: InputMode,
    imeSessionActive: Boolean,
    pageFlowAxis: PageFlowAxis,
    rotationSnapEnabled: Boolean,
    pen: CanvasPenState,
    elementMenu: ElementMenuBinding,
    lassoMenu: LassoMenuBinding,
    textMenu: TextMenuBinding,
    input: CanvasInputCallbacks,
    viewportRequests: ViewportRequests,
    viewportCallbacks: ViewportCallbacks,
    formulaPanel: FormulaPanelBinding? = null,
    modifier: Modifier = Modifier,
) {
    // 인자 묶음을 본문의 지역 이름으로 편다 — 본문은 이 이름으로 읽는다.
    val editorViewModel = session.editorViewModel
    val handwritingViewModel = session.handwritingViewModel
    val shapeViewModel = session.shapeViewModel
    val imageViewModel = session.imageViewModel
    val elementControllers = session.elementControllers
    val renderingPipeline = session.collaborators.renderingPipeline
    val layoutEngine = session.collaborators.layoutEngine
    val strokeRenderer = session.collaborators.strokeRenderer
    val shapeRenderer = session.collaborators.shapeRenderer
    val imageRenderer = session.collaborators.imageRenderer
    val lassoController = session.lassoController
    val screenOriginalBitmaps = session.collaborators.screenOriginalBitmaps
    val viewportCalculatorFor = session.collaborators.viewportCalculatorFor
    val inputCoordinateResolverFor = session.collaborators.inputCoordinateResolverFor
    val fingerAsPenEnabled = pen.fingerAsPenEnabled
    val penConfig = pen.penConfig
    val eraserTipConfig = pen.eraserTipConfig
    // 올가미 종류 필터 — 입력 계층의 pointerInput key 가 아니다(바뀌어도 입력 코루틴을 다시 시작하지 않는다). 올가미를 다 그린 순간 최신값을 읽는다.
    val currentLassoKinds by rememberUpdatedState(pen.lassoKinds)
    val selectedElementContextMenuRequest = elementMenu.request
    val selectedElementMenuActions = elementMenu.actions
    val isSelectedElementActionEnabled = elementMenu.isActionEnabled
    val onSelectedElementDelete = elementMenu.onDelete
    val onSelectedElementCrop = elementMenu.onCrop
    val onSelectedElementReorder = elementMenu.onReorder
    val onSelectedElementDismiss = elementMenu.onDismiss
    val onSelectedElementCut = elementMenu.onCut
    val onSelectedElementCopy = elementMenu.onCopy
    // 올가미 길게 누르기 콜백 — 입력 코루틴은 pointerInput key 로만 재시작하므로 최신 콜백을 호출 시점에 읽는다.
    val currentOnLassoLongPress by rememberUpdatedState(lassoMenu.onLongPress)
    val textContextMenuRequest = textMenu.request
    val textContextMenuActions = textMenu.actions
    val isTextContextMenuActionEnabled = textMenu.isActionEnabled
    val onTextContextMenuAction = textMenu.onAction
    val onTextContextMenuDismiss = textMenu.onDismiss
    val onTapDispatched = input.onTapDispatched
    val onTapOutsidePage = input.onTapOutsidePage
    val onFormulaTapped = input.onFormulaTapped
    val onSelectionChanging = input.onSelectionChanging
    val onTextSelectionDispatching = input.onTextSelectionDispatching
    val onTextSelectionDispatched = input.onTextSelectionDispatched
    val pageJumpRequest = viewportRequests.pageJump
    val revealRequest = viewportRequests.reveal
    val viewportHoldRequest = viewportRequests.hold
    val restoreAnchor = viewportRequests.restoreAnchor
    val onPageJumpHandled = viewportCallbacks.onPageJumpHandled
    val onRevealHandled = viewportCallbacks.onRevealHandled
    val onViewportHoldHandled = viewportCallbacks.onViewportHoldHandled
    val onViewportAnchorProviderChanged = viewportCallbacks.onViewportAnchorProviderChanged
    val onCurrentPageChanged = viewportCallbacks.onCurrentPageChanged
    val onViewportAnchorCaptured = viewportCallbacks.onViewportAnchorCaptured
    val onDocumentColorSnapshotProviderChanged = viewportCallbacks.onDocumentColorSnapshotProviderChanged
    val imeShrinkPx = viewportCallbacks.imeShrinkPx
    // 재구성 계측 — 이 본문이 실행될 때마다 구간 하나(프레임 측정 · 재구성 가드가 센다)
    trace(TraceSectionNames.COMPOSE_EDITOR_CANVAS) {}
    // DPI SSoT — Editor 매체는 Compose LocalDensity 기반.
    //   ViewportCalculator.computeCumulativeContentHeightPx 호출 시 동일 dpi 명시 전달 — dpi SSoT 단일화.
    val density = LocalDensity.current
    val dpi = remember(density) { DpiConstants.densityToDpi(density.density) }
    // 원본 조회 — 문서 값 보유자(EditorViewModel)의 위임 조회. 그 인스턴스는 ViewModel 수명 동안 같고 부를 때마다
    //   지금 설치된 저장소를 보므로, 문맥을 다시 만들지 않아도 설치 · Activity 재생성 뒤의 문서 원본을 읽는다.
    val mediaContext = remember(dpi, editorViewModel) {
        RenderMediaContext(
            target = RenderTarget.Screen,
            dpi = dpi,
            bodies = editorViewModel.bodies
        )
    }
    // 원본 상주 신호 — 원본이 메모리에 올라올 때마다 오른다. 콘텐츠 Canvas 의 그리기가 이 값을 읽어, LOD 로 그리던 페이지를
    //   원본으로 다시 그린다. 값은 상주 관리자의 계획 스레드에서 바뀌므로 메인 문맥에서 수집한다.
    val residencyEpoch = editorViewModel.residencyEpoch.collectAsState(context = Dispatchers.Main.immediate)
    // 원본 비트맵 준비 신호 — 작업자가 원본 이미지 비트맵 하나를 준비할 때마다 오른다. 콘텐츠 Canvas · 선택 이미지 레이어 ·
    //   배치 고스트의 그리기가 이 값을 읽어, 준비 전에 LOD 로 그린 이미지를 원본으로 다시 그린다. 값은 작업자 스레드에서
    //   바뀌므로 메인 문맥에서 수집한다.
    val originalBitmapEpoch = screenOriginalBitmaps.readyEpoch.collectAsState(context = Dispatchers.Main.immediate)

    // 적용 축 — 렌더 · 입력 · 파생이 모두 이 축의 인스턴스를 쓴다. 호스트의 유효 축([pageFlowAxis])과
    //   다를 수 있는 구간은 전환 프로토콜(중재기의 방향 전환 writer)이 한 snapshot 에서 축과 변환을 함께 바꾸기
    //   전까지다. 문서가 바뀌면 유효 축으로 다시 시작한다(`remember(document.id)`) — 새 문서의 초기
    //   배치가 그 축으로 돈다. 장기 effect(writer 효과 단위의 초기 배치 수집 · 등록 효과 단위의 provider · 이탈 캡처)는 문서
    //   전환으로 새로 만들어진 State 를 놓치지 않도록 각 단위 안의 `current*` 홀더로 읽는다.
    //   적용 축은 문서별 뷰포트 상태([ViewportDocumentState])가 갖고, 변환 · 래치 · 강조 대상은 뷰포트 중재기
    //   ([EditorViewportArbiter])가 갖는다 — 변환을 쓰는 writer 는 전부 중재기를 거친다(UI 조립 Spec §15.2).
    val viewportWriteObserver = LocalViewportWriteObserver.current
    val arbiter = remember { EditorViewportArbiter(viewportWriteObserver) }
    val documentState = remember(document.id) { ViewportDocumentState(pageFlowAxis) }
    val appliedAxis = documentState.appliedAxis
    val viewportCalculator = viewportCalculatorFor(appliedAxis)
    val inputCoordinateResolver = inputCoordinateResolverFor(appliedAxis)
    val currentAppliedAxis by rememberUpdatedState(appliedAxis)

    // caret 위치 단일 산출점 (hoist) — [cursor] / [document] / [layoutEngine] 변화에 재평가.
    //   TextInput branch 의 [CursorLayer] 호출 인자이자(아래 InputMode 분기), 커서 추종 스크롤
    //   트리거 키(caret content-space rect)의 원천이다 — 모드 무관 **상시** 산출한다(발화 게이트는
    //   TextInput 한정이나 해상은 상시 — 그래야 모드 왕복 자체가 키를 흔들지 않는다). `.also`
    //   블록은 cursor / 착지 page / 질의에 쓰인 [layoutEngine] identity 를 로그로 남겨 편집
    //   엔진과 렌더 엔진의 세대 정합을 구분한다(remember 재평가 시 1 회 — 프레임당 아님).
    val caretPosition: CaretPosition? = remember(cursor, document, layoutEngine) {
        layoutEngine.resolveCaretPosition(
            document = document,
            paragraphId = cursor.paragraphId,
            charOffset = cursor.charOffset,
            affinity = cursor.affinity
        ).also {
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(
                    EDITOR_CANVAS_LOG_TAG,
                    "caret cursor=(p=${cursor.paragraphId.raw.take(8)},off=${cursor.charOffset}," +
                        "aff=${cursor.affinity}) page=${it?.pageId?.raw?.take(8)} top=${it?.rect?.top} " +
                        "engine=${identityHex(layoutEngine)}"
                )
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
    //   caret 무관 편집은 같은 키를 다시 내어 추종 writer 를 다시 돌리지 않는다. 같은 산식을 방향 전환 writer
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
    //   수렴한다. selection 이 null/collapsed 이면 빈 list(하이라이트·
    //   anchor·핸들 모두 미표시). 정렬은 domain helper([orderSelectionByDocumentPosition])에 위임 —
    //   cross-paragraph anchor/focus 순서를 이 Composable 이 직접 비교하지 않는다.
    //
    //   hoist(remember, 아래)와 핸들 hit anchor provider(뒤 — `rememberUpdatedState` 홀더 경유
    //   같은 세대 `layoutEngine` 직접 질의)가 이 함수를 함께 호출한다 — 산식 사본 0.
    // ============================================================================
    fun querySelectionFragments(
        sel: Selection?,
        doc: Document,
        engine: TextGeometryQuery
    ): List<SelectionFragment> {
        if (sel == null || sel.isCollapsed) {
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
    //   [composingRange] 가 null(조합 없음)이면 빈 list(표지 미표시).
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
    // 입력: shapeMode / imageMode(controller.mode) + 선택 element id. 선택 element 가 없으면 id 가 null 이라 skip 집합에
    //   들지 않는다.
    //
    // 선택 element 값은 이동 · 크기 · 회전 · crop 드래그 프레임마다 새 값이 된다. 이 본문은 그 값을 읽지 않는다 —
    //   읽으면 드래그 프레임마다 이 함수 전체가 다시 구성된다. 수집은 State 로만 받고, 본문이 쓰는 id 는 파생 상태로
    //   좁힌다(같은 id 면 무효화하지 않는다). element 값은 그리는 레이어(ShapeLayer · ImageLayer)가 그리기 단계에서
    //   같은 State 를 읽는다 — 한 프레임 안에서 composition(mode · id)이 먼저 끝나고 그리기가 뒤따르므로 게이트와
    //   레이어는 같은 프레임 값을 본다.
    // ============================================================================
    val shapeMode by shapeViewModel.shapeMode.collectAsState()
    val selectedShapeElementState: State<ShapeElement?> = shapeViewModel.selectedShapeElement.collectAsState()
    val selectedShapeId: ElementId? by remember(selectedShapeElementState) {
        derivedStateOf { selectedShapeElementState.value?.id }
    }
    val shapeEphemeralActive = shapeMode.isTransforming
    // 선택 도형의 ephemeral owner override(cross-page 재귀속 채널). idle 은 null → 소비 site 가
    //   `?: document.findOwnerPageId(id)` 로 committed owner 로 fallback(단일 소스 결합).
    val shapeEphemeralOwnerPageId by shapeViewModel.shapeEphemeralOwnerPageId.collectAsState()

    val imageMode by imageViewModel.imageMode.collectAsState()
    val selectedImageElementState: State<ImageElement?> = imageViewModel.selectedImageElement.collectAsState()
    val selectedImageId: ElementId? by remember(selectedImageElementState) {
        derivedStateOf { selectedImageElementState.value?.id }
    }
    val imageEphemeralActive = imageMode.isTransforming
    // crop 편집(CROPPING) 프리뷰 게이트 — imageMode.isCropping 단일 참조. true 인 동안 ImageLayer 가
    //   committed·resize-핸들 대신 편집 전용 미리보기(두 단계 dim + 이미지 원본 전체 + crop rect + crop 마크 + 회전 핸들)를 그린다.
    //   CROPPING 은 isTransforming 에 포함되므로 imageEphemeralActive 도 true → committed viewport
    //   skip 이 동일 술어로 자동 발화(선택 element 이중 draw 회피).
    val imageCropPreviewActive = imageMode.isCropping
    val imageEphemeralOwnerPageId by imageViewModel.imageEphemeralOwnerPageId.collectAsState()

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

    // 올가미 묶음 이동 중이면 그 id — 이동 미리보기가 본체를 인계한다. 미리보기 값은 프레임마다 바뀌므로 "이동 중인 묶음 id" 만
    //   파생 상태로 읽는다(시작 · 끝에만 바뀌어 끄는 프레임마다 이 본문을 다시 구성하지 않는다).
    val lassoSelectionState = lassoController.selection.collectAsState()
    val lassoMovePreviewState = lassoController.movePreview.collectAsState()
    val movingBundleIds: Set<ElementId> by remember(lassoSelectionState, lassoMovePreviewState) {
        derivedStateOf { movingBundleIds(lassoSelectionState.value, lassoMovePreviewState.value) }
    }

    // committed 합성에서 제외할 element id set — ephemeral-active 동안 해당 선택 element id 를
    //   포함한다. ephemeral-body 가 본체를 인계하는 구간이므로 committed 합성에서 제외(이중 렌더 회피).
    //   올가미 묶음은 이동 미리보기 동안 그 id 전부.
    val skipElementIds: Set<ElementId> = remember(
        shapeEphemeralActive, selectedShapeId,
        imageEphemeralActive, selectedImageId,
        movingBundleIds
    ) {
        buildSet {
            if (shapeEphemeralActive) selectedShapeId?.let { add(it) }
            if (imageEphemeralActive) selectedImageId?.let { add(it) }
            addAll(movingBundleIds)
        }
    }

    // TransformState — zoom/pan 흡수 SSoT(소유는 뷰포트 중재기 — 이 본문은 읽기만 한다). [TransformState.IDENTITY] 초기. awaitEachGesture
    //   body 의 1-finger Touch panning + 2-finger pinch zoom + pan 의 매 step 직후
    //   viewportCalculator.constrainTransform 로 invariant (scale clamp [MIN_SCALE, MAX_SCALE] +
    //   축별 pan boundary clamp — 상세는 클래스 KDoc 6항 참조) 보장.
    val transformState by arbiter::transformState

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
    //   center write 는 false 일 때만 (미조작), gesture write (onViewportTransform) 는 항상 true 로 set — 소유는 중재기
    //   ([EditorViewportArbiter.userHasTransformed]). center 적용 후 transformState 는 IDENTITY 가 아니므로 변환 값만으로는
    //   미조작 여부를 판정할 수 없다 → 별도 boolean 필수.
    val userHasTransformed by arbiter::userHasTransformed

    // 커서 추종 스크롤의 상태(문서당 arming · 포인터 배치 마크 · 축 전환 억제 표지)는 중재기 · 문서별 상태가 갖는다 —
    //   탭 · long-press 두 배치 경로가 [EditorViewportArbiter.markPointerPlaced] 로 마크를 남긴다.
    //   `currentCursor`/`currentInputMode` 는 장기 콜백의 최신값 capture (`currentDocument` 등과 동형 — Compose stale closure
    //   표준 함정 회피).
    val currentCursor by rememberUpdatedState(cursor)
    val currentInputMode by rememberUpdatedState(inputMode)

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
    val placementActive = imageViewModel.pendingPlacement.collectAsState().value != null
    // 배치 고스트 — 페이지를 누르고 있는 동안만 있다. 원점은 고스트 페이지의 content 원점이다.
    //   고스트는 끄는 프레임마다 새 값이 된다. 이 본문은 고스트의 페이지 id 만 파생 상태로 읽고(같은 페이지면 무효화하지
    //   않는다), 고스트 값은 [ImagePlacementGhostLayer] 가 그리기 단계에서 같은 State 를 읽는다.
    val placementGhostState: State<PlacementGhost?> = imageViewModel.placementGhost.collectAsState()
    val placementGhostPageId: PageId? by remember(placementGhostState) {
        derivedStateOf { placementGhostState.value?.pageId }
    }
    val placementGhostOriginContentPx: PointPx? = remember(placementGhostPageId, document, dpi, appliedAxis) {
        placementGhostPageId?.let { inputCoordinateResolver.pageOriginContentPx(document, it, dpi) }
    }


    // ============================================================================
    // 선택 드래그 진행 신호 — EditorCanvas-local state. 핸들 grab ~ release/취소 구간(long-press
    //   유지 드래그 포함) 동안 true 로, 아래 텍스트 context menu 표출 게이트 8항이 이 값을
    //   직접 참조한다. `EditorInputLayer.onSelectionDragActiveChanged` 가 유일한 writer 다.
    // ============================================================================
    var selectionDragActive by remember { mutableStateOf(false) }
    val currentSelectionDragActive by rememberUpdatedState(selectionDragActive)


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
            editorViewModel.selection.value.takeUnless { it.isCollapsed }?.let { sel ->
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
    //   파라미터 추가 0 으로 마크를 얻는다. `dispatchTapAtScreenPixel` 은 `MoveCursor` dispatch
    //   직후 무조건 [onTapDispatched] 를 호출하므로(`EditorInputLayer.kt` `awaitEachGesture` tap
    //   분기), 콜백 호출 시점의 VM `cursor`/`lastOutcome` 이 곧 이 tap 의 결과다(dispatch 는
    //   suspend 지점 0 으로 Main.immediate 완주). 커서가 바뀌었고 히트 실패로 인한 접기 착지가
    //   아닌 경우만 마크한다 — 같은 자리 재탭, 그리고 텍스트로 해상되지 않아 활성 선택을 접기만
    //   한 tap 은 찍은 지점에 커서를 놓은 것이 아니므로 마크에서 제외한다(추종 억제가 불필요한
    //   프레임까지 확장되지 않도록, renderer Spec §20.1).
    val onTapDispatchedWithFollowMark: () -> Unit = {
        val after = editorViewModel.cursor.value
        val landedByCollapse = editorViewModel.lastOutcome.value?.isMoveCursorCoordinateUnresolvable() == true
        if (after != currentCursor && !landedByCollapse) {
            arbiter.markPointerPlaced(after)
        }
        onTapDispatched()
    }

    // long-press 배치 마크 래핑 — [EditorInputLayer] 하향 [onTextSelectionDispatched] 를
    //   [onTapDispatchedWithFollowMark] 와 **동형**으로 지역 래핑한다. 포인터 배치의 정의는
    //   탭에 한정되지 않는다 — "화면을 직접 찍어(탭·long-press) 커서를 놓는 경로" 전체가 추종
    //   트리거 집합에서 제외된다(renderer Spec §20.1). `dispatchSelectTextAtScreenPixel` 은
    //   `SelectWordAt` dispatch **직후** 이 콜백을 호출하므로(`EditorInputLayer.kt`), 호출 시점의
    //   VM `cursor.value` 가 곧 "포인터가 놓은 커서" 다 — `SelectWordAt` 은 단어를 찾으면 그
    //   끝으로, 글자 밖이면 hit 지점으로 커서를 옮긴다.
    //   탭 래퍼와 **별 콜백**이라 long-press 경로의 `onTapDispatched` 호출 0 은 그대로 유지된다
    //   (그 사실을 단언하는 라우팅 가드가 이 래핑으로 깨지지 않는다).
    val onTextSelectionDispatchedWithFollowMark: () -> Unit = {
        val after = editorViewModel.cursor.value
        if (after != currentCursor) {
            arbiter.markPointerPlaced(after)
        }
        onTextSelectionDispatched()
    }

    // cumulative content size — Document 의 모든 page 주축 길이와 이웃한 page 사이 간격의 누적 ([ViewportCalculator]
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

    // 초기 배치 트리거의 최신값 capture — 초기 배치 수집(`LaunchedEffect(Unit)`)은 첫 컴포지션의 트리거 람다를 영속 보유하므로,
    //   재컴포지션마다 바뀌는 비-State 입력(document / 교차축 크기 / 적용 축)을 그대로 capture 하면 stale 값에 고착된다(Compose 표준
    //   함정). 특히 document swap 시 document 파라미터는 snapshot State 가 아니라 @Composable 인자이므로 트리거가 document.id 를
    //   stale 첫 컴포지션 값으로 읽어 swap 재center 가 깨진다. rememberUpdatedState 홀더로 읽는다(canonical 패턴 — 산출점 등 writer
    //   입력은 아래 writer 처리 시점 입력). 초기 배치 기준 크기 · 사용자 변형 래치는 State 라 그대로 읽는다. (`currentDocument` ·
    //   `currentAppliedAxis` 홀더는 위에서 선언 — 핸들 anchor provider 도 공유)
    val currentCrossExtentPx by rememberUpdatedState(crossExtentPx)

    // writer 의 처리 시점 입력 — composition 값. 처리 효과와 초기 배치 수집이 진입 시점에 한 번 읽는다(writer 효과 단위의 홀더). viewport 크기 ·
    //   초기 배치 기준 크기는 측정 단계에서 바뀌는 State 라 읽는 순간의 값을 람다로 넘긴다.
    val writerContext = ViewportWriterContext(
        document = document,
        dpi = dpi,
        appliedAxis = appliedAxis,
        viewportCalculator = viewportCalculator,
        viewportCalculatorFor = viewportCalculatorFor,
        inputCoordinateResolverFor = inputCoordinateResolverFor,
        caretFollowKeyFor = ::caretFollowKeyFor,
        viewportSize = { viewportSize },
        centerBasisSize = { centerBasisSize },
        crossExtentPx = crossExtentPx,
        restoreAnchor = restoreAnchor,
        layoutEngine = layoutEngine,
        cursor = cursor,
        inputMode = inputMode,
        selectionFragmentsEmpty = selectionFragments.isEmpty(),
        selectionDragActive = selectionDragActive,
    )

    // 재-clamp 의 직전 교차축 크기 보관소 seed — 문서별 상태를 만든 composition 에서 현재 크기로 한 번 채운다
    //   ([ViewportDocumentState.seedReclampBasis]). composition 에서 읽지 않는 보관소라 재구성 유발이 없다.
    remember(documentState) {
        documentState.seedReclampBasis(ContentWidthBasis(document.id, dpi, appliedAxis, crossExtentPx))
    }

    // 뷰포트 writer 의 발화 키 — 문서 전환 래치 초기화 · 방향 전환 · 재-clamp · 페이지 점프 · 커서 추종 · 되돌림 노출 · 화면 유지의
    //   키 전부를 한 값으로 묶는다(writer 효과의 처리 효과 키). 변환 · 래치는 키가 아니다 — 제스처 · center write 는 처리 효과를
    //   재시작하지 않는다(120Hz).
    val writerInputs = ViewportWriterInputs(
        documentId = document.id,
        pageFlowAxis = pageFlowAxis,
        appliedAxis = appliedAxis,
        cumulativeContentHeightPx = cumulativeContentHeightPx,
        cumulativeContentWidthPx = cumulativeContentWidthPx,
        viewportSize = viewportSize,
        pageJumpRequest = pageJumpRequest,
        caretFollowKey = caretFollowKey,
        revealRequest = revealRequest,
        viewportHoldRequest = viewportHoldRequest,
        formulaPanelOpen = formulaPanel?.state != null,
    )
    // writer 효과 — 초기 배치 수집과 writer 2~7 처리 효과 하나([EditorViewportWriterEffects]). 초기 배치 트리거는 IME 이전 측정
    //   높이 · 교차축 크기 · 적용 축 · 래치 · 문서 id 를 읽는 순간의 값으로 만든다(State · 홀더).
    EditorViewportWriterEffects(
        arbiter = arbiter,
        documentState = documentState,
        writerContext = writerContext,
        writerInputs = writerInputs,
        callbacks = ViewportWriterCallbacks(
            onPageJumpHandled = onPageJumpHandled,
            onRevealHandled = onRevealHandled,
            onViewportHoldHandled = onViewportHoldHandled,
        ),
        centerTrigger = {
            CenterTrigger(
                viewportWidth = centerBasisSize.width,
                viewportHeight = centerBasisSize.height,
                crossExtentPx = currentCrossExtentPx,
                axis = currentAppliedAxis,
                userHasTransformed = userHasTransformed,
                documentId = currentDocument.id
            )
        },
    )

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


    // 가시 페이지 사각형(content px) — 페이지 chrome 레이어와 이미지 배치 dim 이 함께 읽는다. 가시 페이지 · dpi 가 같으면 같은
    //   목록 인스턴스를 넘겨, 다른 상태로 이 함수가 다시 구성될 때 chrome 레이어가 따라 다시 그리지 않는다.
    val visiblePageRects = remember(viewportPages, dpi) { visiblePageRectsContentPx(viewportPages, dpi) }


    // currentPage 파생 — 뷰포트 중앙점이 든 소속 띠의 페이지 (viewportPages 기반, 주축 판정).
    //   파생 위치는 이 지점 단일 (다른 곳의 재유도는 SSoT 이중화이므로 금지). 중앙점의 content 좌표
    //   산출은 domain 역변환 (TransformState.screenToContent) 을 재사용한다 — 산식을 손으로
    //   다시 쓰지 않는다 (재유도 금지). center-pivot 에서 화면 중앙은 고정점이므로 결과는
    //   scale 무관이나, 이 값 자체를 재유도하지 않고 순수 inverse 호출로 얻는다.
    //   포함은 입력 역변환과 같은 주축 소속 띠로 판정한다 — 이웃한 page 사이 간격은 중간점으로 나뉘어 가까운
    //   page 소속이라, 화면 중앙이 간격의 뒤쪽 절반이면 뒤 page 다(뷰포트 앵커 캡처와 같은 page). 띠는 주축으로
    //   연속이고 중앙점은 viewport 안이므로 포함 페이지 = "띠 시작(PageGap.bandStartMainPx(원점 주축 성분, dpi)) ≤
    //   중앙점 주축 성분인 마지막 가시 페이지" 로 닫힌다(상하 = Y, 좌우 = X) — 문서 첫 page 는 띠 시작이 0
    //   이지만 원점 0 에서 간격 절반을 뺀 값도 문서 안 중앙점(≥ 0)에 대해 같은 결과다. 교차축은 보지 않는다 —
    //   크기가 작은 page 옆 교차축 회색도 그 page 소속이다. 중앙점이 첫 가시 페이지 띠 시작보다 앞인 경우는
    //   `?: first()` 로 첫 가시 페이지 귀속 — pan 경계가 화면 중앙을 문서 범위 안에 두므로 방어 갈래다.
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
                (pages.lastOrNull { PageGap.bandStartMainPx(appliedAxis.main(it.pageOriginContentPx.x, it.pageOriginContentPx.y), dpi) <= centerMain }
                    ?: pages.first()).page.id
            }
        }
    }
    val currentVisiblePageId: PageId? = currentVisiblePageIdState.value
    // 등록 효과 — 상주 통지 · 원본 비트맵 보존 · 스포이드 provider · 현재 페이지 상향 · 화면 유지 앵커 provider · 이탈 캡처
    //   ([EditorCanvasRegistrations]).
    EditorCanvasRegistrations(
        editorViewModel = editorViewModel,
        document = document,
        dpi = dpi,
        appliedAxis = appliedAxis,
        transformState = { transformState },
        viewportSize = { viewportSize },
        userHasTransformed = { userHasTransformed },
        viewportCalculator = viewportCalculator,
        inputCoordinateResolver = inputCoordinateResolver,
        layoutEngine = layoutEngine,
        renderingPipeline = renderingPipeline,
        mediaContext = mediaContext,
        screenOriginalBitmaps = screenOriginalBitmaps,
        viewportPagesState = viewportPagesState,
        viewportPages = viewportPages,
        visiblePageIds = visiblePageIds,
        currentVisiblePageId = currentVisiblePageId,
        placementGhostState = placementGhostState,
        viewportOriginOnScreen = viewportOriginOnScreenRecord,
        restoreAnchor = restoreAnchor,
        onDocumentColorSnapshotProviderChanged = onDocumentColorSnapshotProviderChanged,
        onCurrentPageChanged = onCurrentPageChanged,
        onViewportAnchorProviderChanged = onViewportAnchorProviderChanged,
        onViewportAnchorCaptured = onViewportAnchorCaptured,
    )


    // outer Box (viewport) — viewport pixel size SSoT (.onSizeChanged) + viewport clip 면
    //   (.clipToBounds()). pan / zoom gesture 흡수는 outer Box 가 보유하지 않는다 — viewport
    //   변형은 단일 [EditorInputLayer] 펌프가 합류 지점(1-finger Touch pan + 2-finger pinch zoom +
    //   pan)으로 수집해 `onViewportTransform` 콜백으로 뷰포트 중재기의 transformState 를 갱신한다.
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
            //   값이 같아 가드가 GREEN 을 유지한다. 반면 clip 을 아래 inner Box 의 명시 변환 layer 로
            //   옮기는 재작성은 이 노드의 원소가 사라져 가드가 RED 다. 그 명시 layer 는 modifier 원소가
            //   아니라 이 가드가 보지 못하므로, 그 layer 에 clip 을 켜는 재작성은 명시 layer 봉인
            //   (`ContentTransformLayerSealTest` — 속성 쓰기 지점 단일 · clip 꺼짐)이 잡는다.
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
        // 콘텐츠 레이어 — 명시 변환 layer 를 가진 inner Box 와 그 안의 시각 레이어([EditorContentLayers]).
        EditorContentLayers(
            transformState = { transformState },
            viewportSize = { viewportSize },
            document = document,
            dpi = dpi,
            appliedAxis = appliedAxis,
            inputMode = inputMode,
            cursor = cursor,
            caretPosition = caretPosition,
            imeSessionActive = imeSessionActive,
            selectionFragments = selectionFragments,
            composingFragments = composingFragments,
            viewportPages = viewportPages,
            visiblePageRects = visiblePageRects,
            cumulativeContentWidthPx = cumulativeContentWidthPx,
            cumulativeContentHeightPx = cumulativeContentHeightPx,
            nodeContentWidthPx = nodeContentWidthPx,
            nodeContentHeightPx = nodeContentHeightPx,
            nodeFitBoxWidthPx = nodeFitBoxWidthPx,
            nodeFitBoxHeightPx = nodeFitBoxHeightPx,
            renderingPipeline = renderingPipeline,
            mediaContext = mediaContext,
            residencyEpoch = residencyEpoch,
            originalBitmapEpoch = originalBitmapEpoch,
            skipElementIds = skipElementIds,
            inputCoordinateResolver = inputCoordinateResolver,
            handwritingViewModel = handwritingViewModel,
            penConfig = penConfig,
            shapeViewModel = shapeViewModel,
            shapeRenderer = shapeRenderer,
            selectedShapeElementState = selectedShapeElementState,
            shapeEphemeralActive = shapeEphemeralActive,
            shapeOwnerPageOriginContentPx = shapeOwnerPageOriginContentPx,
            imageViewModel = imageViewModel,
            imageRenderer = imageRenderer,
            strokeRenderer = strokeRenderer,
            lassoController = lassoController,
            selectedImageElementState = selectedImageElementState,
            imageEphemeralActive = imageEphemeralActive,
            imageCropPreviewActive = imageCropPreviewActive,
            imageOwnerPageOriginContentPx = imageOwnerPageOriginContentPx,
            placementActive = placementActive,
            placementGhostState = placementGhostState,
            placementGhostOriginContentPx = placementGhostOriginContentPx,
            revealHighlight = { arbiter.revealHighlight },
            onRevealFadeEnd = arbiter::clearRevealHighlight,
        )

        // ============================================================================
        // outer pointerInput Layer — unzoomed input space.
        //
        // 단일 [EditorInputLayer] always-on placement (outer Box 직접 자식 — graphicsLayer 외부).
        // pointer event 좌표 = screen space (zoomed) — inverse 는
        // [InputCoordinateResolver.screenPixelToPageLocalEMU] 안 transformState 인자 cascading 으로 처리.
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
        // ============================================================================

        EditorInputLayer(
            documentProvider = { currentDocument },
            inputMode = inputMode,
            fingerAsPenEnabled = fingerAsPenEnabled,
            penConfig = penConfig,
            eraserTipConfig = eraserTipConfig,
            rotationSnapEnabled = rotationSnapEnabled,
            handwritingViewModel = handwritingViewModel,
            editorViewModel = editorViewModel,
            inputCoordinateResolver = inputCoordinateResolver,
            transformStateProvider = { transformState },
            // 변환 layer pivot 을 screen pixels (ViewportPivot.center) 로 직접 공급 — 변환 layer 의
            //   pivot (layer-local px = viewport 중앙) 과 동일 화면점을 screenToContent inverse 에서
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
            formulaAt = { pageId, point, basis -> editorViewModel.formulaAt(pageId, point, basis) },
            onFormulaTapped = onFormulaTapped,
            onTapOutsidePage = onTapOutsidePage,
            imeSessionActiveProvider = { currentImeSessionActive },
            onSelectionChanging = onSelectionChanging,
            onTextSelectionDispatching = onTextSelectionDispatching,
            onTextSelectionDispatched = onTextSelectionDispatchedWithFollowMark,
            // viewport 변형 단일 합류 — EditorInputLayer 가 산출한 constrain 된 TransformState 로
            //   뷰포트 중재기의 transformState 를 갱신 (1-finger pan + 2-finger zoom + pan 공통 경로).
            //   transformStateProvider lambda 가 매 프레임 fresh read 하므로 closure stale capture 0.
            //   사용자 조작 발생 단일 합류점 — 가드를 true 로 set 하여 이후 split-view 재center 차단.
            onViewportTransform = arbiter::onGestureTransform,
            viewportCalculator = viewportCalculator,
            viewportSizeProvider = { viewportSize },
            selectionHandleAnchorsProvider = selectionHandleAnchorsProvider,
            onSelectionDragActiveChanged = { selectionDragActive = it },
            shapeViewModel = shapeViewModel,
            elementControllers = elementControllers,
            lassoController = session.lassoController,
            lassoKindsProvider = { currentLassoKinds },
            onLassoLongPress = { pageId, point -> currentOnLassoLongPress(pageId, point) },
            // 이미지 배치 모드 결선 — provider 는 down 시점에 배치 모드 권위를 직접 읽고, 콜백은 호출
            //   시점의 편집 세대 LayoutEngine(currentLayoutEngine — rememberUpdatedState)을 넘긴다.
            //   pointerInput 은 콜백을 코루틴 시작 시점 값으로 잡으므로(key 재시작 전까지 같은 람다),
            //   세대가 바뀐 엔진을 람다 캡처가 아니라 호출 시점 읽기로 받는다. ViewModel 은 엔진을
            //   보관하지 않는다.
            placementActiveProvider = { imageViewModel.pendingPlacement.value != null },
            onPlacementGhost = { pageId, point ->
                imageViewModel.updatePlacementGhost(pageId, point, currentLayoutEngine)
            },
            onPlacementGhostClear = { imageViewModel.clearPlacementGhost() },
            onPlacementCommit = { pageId, point ->
                imageViewModel.commitPlacement(pageId, point, currentLayoutEngine)
            }
        )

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
                onCut = onSelectedElementCut,
                onCopy = onSelectedElementCopy,
            )
        }

        // ============================================================================
        // 올가미 메뉴 Popup — 묶음 메뉴(잘라내기 · 복사 · 삭제)는 올가미 controller 의 메뉴 신호가 서 있는 동안 합집합 잉크
        //   경계 위(공간이 없으면 아래)에, 붙여넣기 메뉴는 손가락으로 길게 누른 점에 뜬다. 신호 · 경계 · 배율은 host 안에서
        //   읽는다(이 본문을 다시 구성하지 않게).
        // ============================================================================
        BundleContextMenuHost(
            lassoController = session.lassoController,
            document = document,
            dpi = dpi,
            inputCoordinateResolver = inputCoordinateResolver,
            transformState = { transformState },
            viewportSize = { viewportSize },
            onAction = lassoMenu.onBundleAction,
            onDismiss = lassoMenu.onBundleDismiss,
        )
        lassoMenu.pasteMenuAt?.let { at ->
            LassoPasteMenuHost(
                at = at,
                document = document,
                dpi = dpi,
                inputCoordinateResolver = inputCoordinateResolver,
                transformState = { transformState },
                viewportSize = { viewportSize },
                onPaste = lassoMenu.onPaste,
                onDismiss = lassoMenu.onPasteDismiss,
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
        // 수식 편집 패널 — 편집 위치에 붙은 카드 창(ADR-0289). 앵커는 텍스트 메뉴와 같은 산식 · 같은 viewport 기준 px 로 내고
        //   열 때 한 번 계산한다([FormulaPanelHost]). 창은 viewport 바깥 Box 의 자식이라 이 Box 의 화면 좌표에 앵커가 더해진다.
        // ============================================================================
        val formulaPanelState = formulaPanel?.state
        if (formulaPanel != null && formulaPanelState != null) {
            FormulaPanelHost(
                binding = formulaPanel,
                state = formulaPanelState,
                document = document,
                layoutEngine = layoutEngine,
                dpi = dpi,
                inputCoordinateResolver = inputCoordinateResolver,
                transformState = { transformState },
                viewportSize = { viewportSize },
                bodies = editorViewModel.bodies,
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
                onCancel = { imageViewModel.cancelPlacement() },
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
    onCut: () -> Unit,
    onCopy: () -> Unit,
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
                        SelectedElementMenuAction.Cut -> onCut()
                        SelectedElementMenuAction.Copy -> onCopy()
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
 * 올가미 묶음 메뉴 — 메뉴 신호 · 묶음 경계 · 선택을 이 스코프 안에서 읽어 anchor 를 산출한다. anchor 는 합집합 잉크 경계의 위 ·
 * 아래 변 가운데에서 화면 dp 여유([ElementHandleMetrics.MENU_GAP_MARGIN_DP] — 묶음에는 핸들이 없다)만큼 떨어진 점이다.
 *
 * 경계 · 선택 값은 메뉴 신호가 켜졌을 때만 읽는다 — 메뉴가 닫힌 이동 중에는 끄는 프레임마다 바뀌는 경계가 이 스코프를 다시
 * 구성하지 않는다.
 */
@Composable
internal fun BundleContextMenuHost(
    lassoController: LassoSelectionController,
    document: Document,
    dpi: Float,
    inputCoordinateResolver: InputCoordinateResolver,
    transformState: () -> TransformState,
    viewportSize: () -> IntSize,
    onAction: (BundleMenuAction) -> Unit,
    onDismiss: () -> Unit,
) {
    val menuRequested by lassoController.menuRequest.collectAsState()
    val selectionState = lassoController.selection.collectAsState()
    val boundsState = lassoController.boundsEmu.collectAsState()
    if (!menuRequested) return
    val owner = selectionState.value?.ownerPageId ?: return
    val rect = boundsState.value ?: return
    val density = LocalDensity.current
    val gapEmu = screenLengthToPageLocalEmu(
        screenPx = with(density) { ElementHandleMetrics.MENU_GAP_MARGIN_DP.dp.toPx() },
        scale = transformState().scale,
        dpi = dpi
    )
    val top = inputCoordinateResolver.pageLocalEmuToScreenPx(
        document = document,
        pageId = owner,
        anchor = PointEMU(rect.centerX, rect.top - gapEmu),
        dpi = dpi,
        transformStateProvider = transformState,
        transformOriginScreenXProvider = { ViewportPivot.center(viewportSize()).x },
        transformOriginScreenYProvider = { ViewportPivot.center(viewportSize()).y }
    ) ?: return
    val bottom = inputCoordinateResolver.pageLocalEmuToScreenPx(
        document = document,
        pageId = owner,
        anchor = PointEMU(rect.centerX, rect.bottom + gapEmu),
        dpi = dpi,
        transformStateProvider = transformState,
        transformOriginScreenXProvider = { ViewportPivot.center(viewportSize()).x },
        transformOriginScreenYProvider = { ViewportPivot.center(viewportSize()).y }
    )
    BundleContextMenu(anchorScreenPx = top, anchorBottomScreenPx = bottom, onAction = onAction, onDismiss = onDismiss)
}

/** 올가미 붙여넣기 메뉴 — 누른 점을 화면 좌표로 옮겨 그 자리에 띄운다. */
@Composable
private fun LassoPasteMenuHost(
    at: PageAnchoredPoint,
    document: Document,
    dpi: Float,
    inputCoordinateResolver: InputCoordinateResolver,
    transformState: () -> TransformState,
    viewportSize: () -> IntSize,
    onPaste: () -> Unit,
    onDismiss: () -> Unit,
) {
    val anchor = inputCoordinateResolver.pageLocalEmuToScreenPx(
        document = document,
        pageId = at.pageId,
        anchor = at.point,
        dpi = dpi,
        transformStateProvider = transformState,
        transformOriginScreenXProvider = { ViewportPivot.center(viewportSize()).x },
        transformOriginScreenYProvider = { ViewportPivot.center(viewportSize()).y }
    ) ?: return
    LassoPasteMenu(anchorScreenPx = anchor, onPaste = onPaste, onDismiss = onDismiss)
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
        //   [TextGeometryQuery.resolveCaretPosition] 을 이 블록에서 다시 질의하면 caret 해상이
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
 * 편집 화면 변환 layer 에 [spec] 의 배율 · 이동 · pivot 을 쓴다 — inner Box 명시 변환 layer 에 속성을 쓰는 유일한 지점.
 *
 * pivot 은 layer-local px `(originScreenX, originScreenY)` 다 — 변환 layer 를 담는 inner Box 가 viewport (0, 0) 에
 * 놓이므로 viewport 중앙 화면점이 곧 layer-local pivot 이다. clip · alpha · 회전 · 그림자는 쓰지 않는다(기본값 —
 * viewport clip 의 소유자는 outer Box 하나다). 다른 곳에서 이 layer 의 속성을 쓰지 않는다는 성질과 이 함수가 clip 을
 * 켜지 않는다는 성질은 봉인 테스트가 지킨다.
 *
 * @param spec [com.starpiece.docunote.domain.layout.TransformState.graphicsLayerSpec] 산출.
 */
internal fun GraphicsLayer.applyContentTransform(spec: GraphicsLayerSpec) {
    scaleX = spec.scale
    scaleY = spec.scale
    translationX = spec.translationX
    translationY = spec.translationY
    pivotOffset = Offset(spec.originScreenX, spec.originScreenY)
}

/**
 * [EditorCanvas] 내부 노드의 테스트 가시성 태그 — 테스트가 실제 렌더 노드 위치를 단언하기 위한
 * 식별자다. 프로덕션 동작/레이아웃에 영향을 주지 않는다 ([androidx.compose.ui.platform.testTag]
 * 는 semantics 메타데이터만 부여).
 */
object EditorCanvasTestTags {
    /**
     * content-anchored sub-Box 태그 — 변환 layer 가 적용된 inner Box 의 자식으로,
     * content origin 배치(여백W, 여백H)에 의해 origin 이 content origin (= 콘텐츠 좌상단 — 주축 시작 ·
     * 교차축 최대 page 의 교차축 시작) 에 정합한다. 따라서 이 노드의 root 기준 top-left 는 화면상
     * content 공간 원점의 위치와 동일하다 — 중앙 정렬 여부(문서 전체 대칭 vs 좌상단)와 변환 결과를
     * 결정적으로 측정하는 단일 지점. 크기는 누적 치수(상하 = (최대 폭, 높이와 간격의 합), 좌우 = (폭과 간격의
     * 합, 최대 높이))라 적용 페이지 배열 축을 드러낸다.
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
     * 페이지 chrome 레이어 태그 — 페이지 테두리(화면 전용 표시)를 그리는 노드. graphicsLayer 가 적용된
     * inner Box 의 첫 자식이라 [CONTENT_CANVAS] 보다 아래에 합성되고, [CONTENT_CANVAS] 와 같은 draw 무효화 격리
     * layer 를 가진다.
     */
    const val PAGE_CHROME: String = "editor_canvas_page_chrome"

    /**
     * 변환 layer(명시 GraphicsLayer)가 적용된 inner Box 태그 — padded 치수(paddedW, paddedH) 고정 크기로 강제
     * layout 되는 노드. 이 노드의 root 기준 위치는 (inner Box layout placement + 변환 layer
     * translation) 의 합이다. [CONTENT_ANCHOR] 와의 차이를 통해 layout-placement 항 과
     * 변환 layer translation 항 을 분리 측정할 수 있다.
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
