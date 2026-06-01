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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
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
import com.starpiece.docunote.application.viewmodel.element.ElementControllerSet
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.compose.editor.layers.ImageLayer
import com.starpiece.docunote.presentation.compose.editor.layers.ShapeLayer
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayer
import com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer
import com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.rendering.ViewportCalculator

/**
 * Editor 의 Compose Canvas — [RenderingPipeline] 단일 entry 결선 + [ViewportCalculator] 가시
 * 영역 산출 + 1-finger Touch drag panning + 2-finger pinch zoom + pan gesture 흡수 +
 * Box(viewport) / outer pointerInput Layer / inner Box(graphicsLayer 묶음, viewport-padding
 * cover) / Canvas(content) 분리 + content-anchored sub-Box (자식 Layer 좌표 정합) +
 * [InputMode] 별 시각 Layer 분기 + 단일 [EditorInputLayer] always-on mount.
 *
 * # 책임
 *
 * Editor 화면의 메인 렌더링 영역으로서, 다음을 책임진다:
 *
 * 1. **outer Box (viewport) — viewport pixel size SSoT.** 외곽 [Box] 는 `.onSizeChanged` 로
 *    viewport pixel size 를 측정하고 `.pointerInput` 으로 1-finger Touch drag panning + 2-finger
 *    pinch zoom + pan gesture 를 흡수한다. page scroll 은 [TransformState] (zoom + pan) 단독
 *    SSoT — `verticalScroll` 등 경쟁 path 부재.
 *
 * 2. **inner Box (graphicsLayer 묶음, viewport-padding cover) — 시각 Layer 영역.** outer Box 의
 *    자식으로 inner [Box] 가 placement 되며, 다음 modifier chain 적용:
 *    - [androidx.compose.foundation.layout.requiredSize] 로 padded size 강제 layout (부모
 *      Constraints clamp 차단). padded size = `cumulativeContentSize + 2 * visibleSize`
 *      (좌상/우하 각 1 viewport-worth 시각 cover — viewport top/left 가 content origin 위/좌측
 *      으로 panning 가능한 영역에서 underdraw 차단).
 *    - [androidx.compose.ui.graphics.graphicsLayer] 로 [TransformState.scale] /
 *      [TransformState.offsetX] / [TransformState.offsetY] 가 GPU layer 수준 합성. translation
 *      산식 = `((-offsetX - visibleW) * scale, (-offsetY - visibleH) * scale)` — padded inner
 *      Box (0, 0) 이 viewport `(-visibleW * scale, -visibleH * scale)` 에 위치되어, padded 안
 *      `(visibleW, visibleH)` 위치 (= content origin) 이 viewport (0, 0) 에 정합 (offsetX/Y = 0
 *      시점). [TransformOrigin](0, 0) 명시 — pinch zoom centroid 의도는 [TransformState.zoom]
 *      newOffset 산식이 단독 적용 (pivot=(0,0) 가정 정합).
 *    - inner Box 의 자식으로 안 [Canvas] (modifier = fillMaxSize) — Canvas (0, 0) = padded
 *      origin. drawIntoCanvas 안에서 `nativeCanvas.translate(visibleW, visibleH)` 로 drawing
 *      origin 을 content origin 으로 이동 → [RenderingPipeline.renderViewport] 의 content-pixel
 *      좌표 (`canvas.translate(0f, pageTopContentPx)`) 가 자연 정합. save/restore wrapper 로 본
 *      frame 안 한정 (다른 frame 호출 영향 차단).
 *    - inner Box 의 자식으로 content-anchored sub-Box (modifier =
 *      `offset(visibleW, visibleH).size(cumulativeW, cumulativeH)`) — sub-Box origin = inner
 *      Box (visibleW, visibleH) = content origin, sub-Box size = (cumulativeW, cumulativeH).
 *      sub-Box 의 자식 시각 Layer ([CursorLayer] / [InkPreviewLayer] / [ShapeLayer] /
 *      [ImageLayer]) 의 fillMaxSize Layer (0, 0) = content origin → page-local pixel +
 *      pageTopContentPx 좌표 그리기 본문 자연 정합.
 *
 * 3. **outer pointerInput Layer — unzoomed input space.** outer Box 의 직접 자식으로 단일
 *    [EditorInputLayer] 가 always-on placement (graphicsLayer 외부 → pointer event 좌표 = screen
 *    space, zoomed). [EditorInputLayer] 안 awaitEachGesture body 의 firstDown.type +
 *    [InputMode] inner 분기가 routing 결정 (TextInput tap → MoveCursor / HandwritingInput
 *    stroke → AddOverlay / ShapeDrawing → Shape commit). 좌표 inverse 는
 *    [InputCoordinateResolver.contentPixelToPageLocalEMU] 의 transformState 인자 cascading 으로 처리.
 *    `layerWidthHeightModifier = width(cumulativeW.toDp()).height(cumulativeH.toDp())` 적용 —
 *    pointer event 영역 = page 영역만 (toolbar 영역 외 consume 0).
 *
 * 4. **가시 page 산출** ([ViewportCalculator.getPageViewports]) — scroll state +
 *    [TransformState] + viewport pixel size 인자 → 가시 [PageViewport] list 산출 →
 *    [RenderingPipeline.renderViewport] 위임 (page-level culling + page-local clip).
 *
 * 5. **cumulative content size 산출** ([ViewportCalculator.computeCumulativeContentHeightPx] +
 *    `computeCumulativeContentWidthPx`) — 모든 page width / height 누적 → padded size + sub-Box
 *    size + outer pointer Layer modifier 의 인자 source.
 *
 * 6. **1-finger Touch drag + 2-finger pinch zoom + pan gesture 흡수** (`awaitEachGesture` body
 *    안 `awaitPointerEvent(PointerEventPass.Main)`):
 *    - 첫 down `firstDown.type == PointerType.Touch` 시 1-finger drag → X+Y 양 방향 panning 활성화.
 *      [TransformState.pan(deltaScreenX, deltaScreenY, scale)] overload (screen pixel → content
 *      pixel `/ scale` 변환 SSoT) 호출. 부호: `deltaScreenX = -dx`, `deltaScreenY = -dy`
 *      (finger 아래로 → content 위로 보임 = viewport 가 아래로 = offset 양수 증가).
 *    - 첫 down Stylus / Eraser 시 1-finger drag = consume 0 → [EditorInputLayer] 위임 (always-on).
 *    - 2-finger pinch zoom + pan = PointerType 무관 transform 흡수. `zoomed.pan(panChange.x,
 *      panChange.y, zoomed.scale)` overload cascading — `calculatePan` 의 screen pixel delta /
 *      zoomed scale 정합 (사용자 손가락 추종).
 *    - 매 step 직후 [ViewportCalculator.constrainTransform] invariant: scale clamp
 *      (MIN_SCALE = 0.25 ~ MAX_SCALE = 4.0) + pan boundary clamp
 *      (`[-visibleSize, max(-visibleSize, contentSize)]` — 좌상 1 viewport 시각 여유 정합).
 *
 * 7. **InputMode 별 시각 Layer 분기 + always-on placement.** sub-Box 안 시각 Layer:
 *
 *    | zIndex | Layer | 책임 | 진입 조건 |
 *    |:------:|-------|------|----------|
 *    | Z=0~2 | [Canvas] (RenderingPipeline.renderViewport) | text + handwriting + shape + image 본문 | 항상 |
 *    | Z=2 | [InkPreviewLayer] | live stroke preview (PenType 분기) | always-on (handwritingViewModel + cursor non-null) |
 *    | Z=2.5 | [ShapeLayer] | liveShapeState preview + selected handles | always-on (shapeViewModel + shapeRenderer non-null) |
 *    | Z=2.7 | [ImageLayer] | selected image handles | always-on (imageViewModel + imageRenderer non-null) |
 *    | Z=3 | [CursorLayer] | text caret | InputMode = TextInput + cursor + layoutEngine non-null |
 *
 *    [ShapeLayer] / [ImageLayer] / [InkPreviewLayer] 는 InputMode 결합 분기 외 always-on
 *    placement — sub-Box (graphicsLayer 적용 inner Box 의 자식) 안 sibling → zoom + pan 시 page
 *    따라감. 두 핸들 Layer 의 [transformState] 인자에 [TransformState.IDENTITY] 명시 →
 *    `withViewportTransform` isIdentity 분기로 자체 transform short-circuit (이중 적용 차단).
 *
 *
 * # DPI 정합
 *
 * [RenderMediaContext.dpi] 는 [LocalDensity.current] 의 `density * 160f` 로 산출 — Compose 의
 * dp ↔ px 변환 단위와 정합. [ViewportCalculator.computeCumulativeContentHeightPx] /
 * `computeCumulativeContentWidthPx` 호출 시 동일 dpi 명시 전달 — dpi SSoT 단일화.
 *
 * # zoom/pan invariant
 *
 * [TransformState.IDENTITY] (zoom = 1.0 / offset = 0) 가 초기값. scale invariant
 * ([TransformState.MIN_SCALE] = 0.25 ~ [TransformState.MAX_SCALE] = 4.0) 는 [TransformState.init]
 * 강제 + [ViewportCalculator.constrainTransform] 추가 안전망. pan boundary clamp =
 * `[-visibleSize, max(-visibleSize, contentSize)]` (visibleSize = viewportSize / clampedScale).
 *
 * # Acceptance Criteria — gesture 처리 표
 *
 * | gesture | PointerType | 처리 |
 * |---------|-------------|------|
 * | 1-finger drag | Touch | [TransformState] X+Y panning (consume yes) |
 * | 1-finger drag | Stylus / Eraser | consume 0 → [EditorInputLayer] 위임 |
 * | 2-finger pinch | 무관 | zoom + pan 흡수 (consume yes) |
 * | 2-finger drag | 무관 | pan 흡수 (consume yes) |
 * | 1-finger tap | Touch | consume 0 → [EditorInputLayer] (TextInput → MoveCursor) |
 * | 1-finger tap | Stylus / Eraser | consume 0 → [EditorInputLayer] (HandwritingInput stroke) |
 *
 * # 좌표 정합 매트릭스
 *
 * | 영역 | 좌표 의미 |
 * |------|----------|
 * | outer Box | viewport pixel size (screen space) |
 * | outer pointerInput Layer | screen space (zoomed) — inverse 는 [InputCoordinateResolver.contentPixelToPageLocalEMU] 안 transformState 인자 cascading 으로 처리 |
 * | inner Box graphicsLayer translation | `((-offsetX - visibleW) * scale, (-offsetY - visibleH) * scale)` — content origin (= padded 안 (visibleW, visibleH)) 이 viewport (0, 0) 정합 (offsetX/Y = 0 시점) |
 * | 안 Canvas drawIntoCanvas | nativeCanvas.translate(visibleW, visibleH) 적용 후 drawing origin = content origin → [RenderingPipeline.renderViewport] 의 content-pixel 좌표 자연 정합 |
 * | content-anchored sub-Box | `offset(visibleW, visibleH).size(cumulativeW, cumulativeH)` — sub-Box origin = content origin, 자식 시각 Layer 의 fillMaxSize Layer (0, 0) = content origin |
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
 * @param renderingPipeline 매체 무관 단일 진입점 ([com.starpiece.docunote.di.EditorDependencies.renderingPipeline]).
 * @param viewportManager 가시 영역 산출 + transform clamp + cumulative content size 산출 책임
 *   ([com.starpiece.docunote.di.EditorDependencies.viewportManager]). stateless overload
 *   ([ViewportCalculator.getPageViewports] / [ViewportCalculator.constrainTransform] /
 *   [ViewportCalculator.computeCumulativeContentHeightPx] / `computeCumulativeContentWidthPx` /
 *   [InputCoordinateResolver.contentPixelToPageLocalEMU]) 사용 — Compose unidirectional data flow 정합.
 * @param positionCalculator [PositionCalculator] 인스턴스
 *   정합 신규 인자). [CursorLayer] 의 caret EMU → content space pixel 변환 + [InkPreviewLayer]
 *   ERASER 분기의 last point EMU → content space pixel 변환 위임의 SSoT.
 *   [com.starpiece.docunote.di.EditorDependencies.positionCalculator] 가 caller (EditorScreen)
 *   를 통해 cascading.
 * @param layoutEngine [LayoutEngine] 인스턴스. TextInput branch 의 [CursorLayer] 가
 *   [LayoutEngine.resolveCaretPosition] 호출에 사용. nullable — null 시 [CursorLayer] 진입 0
 *   (defensive guard).
 * @param handwritingViewModel 손글씨 입력 + live preview SSoT
 *   ([HandwritingViewModel.liveStrokePoints] StateFlow). nullable — null 시 [InkPreviewLayer]
 *   진입 0 + [EditorInputLayer] 의 stylus dispatch path 진입 0.
 * @param cursor 현재 [com.starpiece.docunote.domain.editor.Cursor]. [InkPreviewLayer] +
 *   [EditorInputLayer] 의 stroke commit targetPageId 결정 source. nullable — null 시 두 Layer
 *   진입 0.
 * @param editorViewModel [com.starpiece.docunote.application.viewmodel.EditorViewModel].
 *   [EditorInputLayer] 의 dispatch 인자. nullable — null 시 [EditorInputLayer] 진입 0.
 * @param onTapDispatched tap 후 IME 활성화 callback (호출자가 invisible BasicTextField 의
 *   focusRequester / SoftwareKeyboardController.show / TextFieldValue reset 수행).
 *   default `{}` — 호출자 생략 시 IME 활성화 0.
 * @param fingerAsPenEnabled DrawTab Switch toggle state. [EditorInputLayer] 안 PointerType.Touch
 *   처리 분기에 cascading. default `false`.
 * @param penConfig 현재 [PenConfig] (PenType + 색상 + baseWidth). [EditorInputLayer] 의
 *   stroke dispatch + [InkPreviewLayer] 의 시각화에 cascading. default [PenConfig.default].
 * @param shapeViewModel [ShapeViewModel] 인스턴스. [ShapeLayer] (Z=2.5) placement 인자.
 *   nullable + default null — null 시 [ShapeLayer] 진입 0.
 * @param imageViewModel [ImageViewModel] 인스턴스. [ImageLayer] (Z=2.7) placement 인자.
 *   nullable + default null — null 시 [ImageLayer] 진입 0.
 * @param shapeRenderer [ShapeRenderer] 인스턴스 (renderLiveShape / renderHandles). nullable —
 *   null 시 [ShapeLayer] 진입 0.
 * @param imageRenderer [ImageRenderer] 인스턴스 (renderHandles). nullable — null 시 [ImageLayer]
 *   진입 0.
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
    renderingPipeline: RenderingPipeline,
    viewportCalculator: ViewportCalculator,
    inputCoordinateResolver: InputCoordinateResolver,
    positionCalculator: PositionCalculator,
    handwritingViewModel: HandwritingViewModel? = null,
    cursor: Cursor? = null,
    editorViewModel: EditorViewModel? = null,
    layoutEngine: LayoutEngine? = null,
    onTapDispatched: () -> Unit = {},
    fingerAsPenEnabled: Boolean = false,
    penConfig: PenConfig = PenConfig.default(),
    shapeViewModel: ShapeViewModel? = null,
    imageViewModel: ImageViewModel? = null,
    elementControllers: ElementControllerSet? = null,
    shapeRenderer: ShapeRenderer? = null,
    imageRenderer: ImageRenderer? = null,
    modifier: Modifier = Modifier
) {
    // DPI SSoT — Editor 매체는 Compose LocalDensity 기반.
    //   ViewportCalculator.computeCumulativeContentHeightPx 호출 시 동일 dpi 명시 전달 — dpi SSoT 단일화.
    val density = LocalDensity.current
    val dpi = remember(density) { density.density * 160f }
    val mediaContext = remember(dpi) {
        RenderMediaContext(
            target = RenderTarget.Screen,
            dpi = dpi
        )
    }

    // TransformState — zoom/pan 흡수 SSoT. [TransformState.IDENTITY] 초기. awaitEachGesture
    //   body 의 1-finger Touch panning + 2-finger pinch zoom + pan 의 매 step 직후
    //   viewportCalculator.constrainTransform 로 invariant (scale clamp [MIN_SCALE, MAX_SCALE] +
    //   pan boundary clamp `[-visibleSize, max(-visibleSize, contentSize)]`) 보장.
    var transformState by remember { mutableStateOf(TransformState.IDENTITY) }

    // viewport pixel size — onSizeChanged 로 갱신 (Compose layout 결정 후, outer Box 의 외곽 size).
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    // cumulative content size — Document 의 모든 page width / height 누적 ([ViewportCalculator]
    //   helper SSoT 위임). 본 산출은 padded inner Box size + content-anchored sub-Box size +
    //   outer pointerInput Layer modifier 의 인자 source. [ViewportCalculator.getPageViewports]
    //   본문 안 동일 누적과 SSoT 정합 (DRY).
    val cumulativeContentHeightPx = remember(document, dpi) {
        viewportCalculator.computeCumulativeContentHeightPx(document, dpi)
    }
    val cumulativeContentWidthPx = remember(document, dpi) {
        viewportCalculator.computeCumulativeContentWidthPx(document, dpi)
    }

    // 가시 [PageViewport] list — `transformState.offsetY` 를 scrollOffsetY 인자로 결선
    //   (page scroll = TransformState 단독 SSoT). document / transformState / viewportSize
    //   변경 시 재산출.
    val viewportPages = remember(document, transformState, viewportSize) {
        viewportCalculator.getPageViewports(
            document = document,
            scrollOffsetY = transformState.offsetY,
            transformState = transformState,
            viewportSize = viewportSize
        )
    }

    // outer Box (viewport) — viewport pixel size SSoT (.onSizeChanged + .pointerInput).
    //   pointerInput body 안 awaitEachGesture 가 1-finger Touch panning + 2-finger pinch
    //   zoom + pan 흡수 (PointerType.Touch 만 1-finger panning, Stylus / Eraser 1-finger drag
    //   은 consume 0 → outer pointerInput Layer [EditorInputLayer] 위임).
    Box(
        modifier = modifier
            .onSizeChanged { newSize ->
                viewportSize = newSize
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    // 1) 첫 down — consume 0 (자식 Layer 자연 dispatch).
                    val firstDown = awaitFirstDown(requireUnconsumed = false)

                    // PointerType.Touch 만 1-finger panning candidate.
                    val isPanningCandidate = firstDown.type == PointerType.Touch

                    // 2) 후속 event 추적 — pressedCount 별 분기.
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount == 0) break

                        when {
                            pressedCount >= 2 -> {
                                // multi-touch — pinch zoom + pan 흡수 (consume yes).
                                //   centroid pivot 의도는 [TransformState.zoom] newOffset 산식이
                                //   단독 적용 (pivot=(0,0) 가정 위 도출 — graphicsLayer.transformOrigin
                                //   = (0, 0) 명시 정합 단일 SSoT).
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)

                                if (zoomChange != 1f || panChange != Offset.Zero) {
                                    // [TransformState.zoom] (centroid pivot — newOffset 산식 적용) →
                                    //   [TransformState.pan(deltaScreenX, deltaScreenY, scale)]
                                    //   overload (screen pixel → content pixel `/ scale` 변환 SSoT)
                                    //   cascading. 호출자 부호 반전 (`-panChange.x` / `-panChange.y`)
                                    //   = centroid 이동 → viewport 이동 의도 정합 (1-finger path 와
                                    //   동일 의미론). `scale = zoomed.scale` — zoom 갱신 후 scale
                                    //   기준 content pixel 변환.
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
                                    transformState = viewportCalculator.constrainTransform(
                                        document = document,
                                        transformState = panned,
                                        viewportSize = viewportSize
                                    )
                                    event.changes.forEach { it.consume() }
                                }
                            }
                            pressedCount == 1 && isPanningCandidate -> {
                                // 1-finger Touch drag → X+Y 양 방향 panning (consume yes).
                                //   [TransformState.pan(deltaScreenX, deltaScreenY, scale)]
                                //   overload 호출 — panning amount = screen pixel delta / scale
                                //   (사용자 손가락 추종, zoom level 무관). 호출자 부호 반전
                                //   (`-dx` / `-dy`) = finger 이동 방향과 viewport 이동 방향 반대
                                //   (finger 아래로 → content 위로 보임 = viewport 가 아래로 = offset
                                //   양수 증가). 직후 [ViewportCalculator.constrainTransform] 으로
                                //   pan boundary clamp 적용.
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
                                    transformState = viewportCalculator.constrainTransform(
                                        document = document,
                                        transformState = panned,
                                        viewportSize = viewportSize
                                    )
                                    change.consume()
                                }
                            }
                            // 그 외 (pressedCount == 1 && !isPanningCandidate — Stylus / Eraser
                            //   1-finger drag) — consume 0 → outer pointerInput Layer
                            //   [EditorInputLayer] 위임 (always-on). tap (down + up, drag 0) 도
                            //   consume 0 이므로 [EditorInputLayer] 자연 dispatch.
                        }
                    }
                }
            }
    ) {
        // ============================================================================
        // inner Box (graphicsLayer 묶음, viewport-padding cover) 영역.
        //
        // ## 산출 — visibleSize / paddedSize
        //
        // visibleWidthPx = viewportSize.width / clampedScale (content pixel, scale 반영).
        // visibleHeightPx = viewportSize.height / clampedScale.
        // [TransformState.MIN_SCALE] (0.25) clamp 보장 (안전망 0).
        //
        // paddedInnerWidthPx = cumulativeContentWidthPx + 2 * visibleWidthPx.
        // paddedInnerHeightPx = cumulativeContentHeightPx + 2 * visibleHeightPx.
        //   좌상/우하 각 1 viewport-worth 시각 cover 영역 — viewport top/left 가 content origin
        //   위/좌측으로 1 viewport 까지 panning 가능 영역에서 inner Box 가 underdraw 차단.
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
        //   첫 page top-left (pageTopContentPx = 0) = viewport (0, visibleH) (top half = padding
        //                                              영역 자연 cover, 빈 영역 노출 0)
        // ============================================================================
        val clampedScale = transformState.scale.coerceIn(
            TransformState.MIN_SCALE,
            TransformState.MAX_SCALE
        )
        val visibleWidthPx = viewportSize.width.toFloat() / clampedScale
        val visibleHeightPx = viewportSize.height.toFloat() / clampedScale

        val paddedInnerWidthPx = cumulativeContentWidthPx + 2f * visibleWidthPx
        val paddedInnerHeightPx = cumulativeContentHeightPx + 2f * visibleHeightPx

        // ============================================================================
        // inner Box (graphicsLayer 묶음) — 시각 Layer 영역 (zoomed).
        //
        // ## modifier chain
        //
        // - [androidx.compose.foundation.layout.requiredSize] — 부모 Constraints 무시 (override)
        //   하고 자식의 desired size (paddedW, paddedH) 강제 layout 보장. 부모 outer Box 의
        //   Constraints 가 [Modifier.width().height()] 에 `coerceIn(0, viewportW)` 적용되는
        //   path 차단 → padded 영역 보장.
        // - [androidx.compose.ui.graphics.graphicsLayer] — [TransformState.scale] /
        //   translation / TransformOrigin 을 GPU layer 합성. translation 산식
        //   `((-offsetX - visibleW) * scale, (-offsetY - visibleH) * scale)` —
        //   offsetX/Y = 0 시점에 padded 안 (visibleW, visibleH) 위치 (= content origin) 가
        //   viewport (0, 0) 정합. panning offsetY = -visibleH 시점에 첫 page top-left 가
        //   viewport (0, visibleH) 위치 (= visible 영역 1/2) — 1 viewport 시각 여유 자연 cover.
        // - TransformOrigin(0, 0) — pinch zoom centroid 의도는 [TransformState.zoom] newOffset
        //   산식이 단독 적용 (pivot=(0,0) 가정 정합).
        //
        // ## 시각 Layer 묶음 (graphicsLayer transform 영역 안)
        //
        // 안 [Canvas] (Z=0~2 — text + handwriting + shape + image 본문) + content-anchored
        // sub-Box (자식 시각 Layer wrapping) 가 inner Box 자식. zoom + pan 시 모두 동일 transform
        // 영역에 합성 (Cursor / InkPreview / 도형 핸들 / 이미지 핸들 도 page 따라감).
        // outer pointerInput Layer ([EditorInputLayer]) 는 outer Box 직접 자식 보존 → unzoomed
        // input space (좌표 inverse 는 [InputCoordinateResolver.contentPixelToPageLocalEMU] 안에서
        // transformState 인자 cascading 으로 처리).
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
                    // padded inner Box (0, 0) 이 viewport `(-visibleW * scale, -visibleH * scale)`
                    //   에 위치 → padded 안 (visibleW, visibleH) (= content origin) 이 viewport
                    //   `(-offsetX * scale, -offsetY * scale)` 정합. offsetX/Y = 0 시점에 content
                    //   origin = viewport (0, 0). offsetY = -visibleH 시점에 content origin =
                    //   viewport (0, visibleH) — 1 viewport 시각 여유 자연 cover.
                    translationX = (-transformState.offsetX - visibleWidthPx) * transformState.scale,
                    translationY = (-transformState.offsetY - visibleHeightPx) * transformState.scale,
                    // pinch zoom centroid 의도는 [TransformState.zoom] newOffset 산식 단독 적용
                    //   (pivot=(0,0) 가정 정합) — graphicsLayer.transformOrigin pivot 영역 무효화.
                    transformOrigin = TransformOrigin(0f, 0f)
                )
        ) {
            // ============================================================================
            // 안 Canvas (Z=0~2) — text + handwriting + shape + image 본문 렌더링.
            //
            // Canvas modifier `fillMaxSize` → Canvas (0, 0) = inner Box (0, 0) = padded origin.
            // drawIntoCanvas 안에서 `nativeCanvas.translate(visibleW, visibleH)` 적용 →
            // drawing origin = inner Box (visibleW, visibleH) = content origin → [RenderingPipeline.renderViewport]
            // 의 content-pixel 좌표 (`canvas.translate(0f, viewport.pageTopContentPx)`) 자연 정합.
            // save/restore wrapper 로 본 frame 안 한정 — 다른 frame 호출 영향 차단.
            //
            // [RenderingPipeline.renderViewport] 시그니처 변경 0 — Compose graphicsLayer 가
            // transform 영역 전담 → renderViewport / renderPage 매체 무관 단일 진입점 보존
            // (PDF Export / Thumbnail 호환성 보존).
            // ============================================================================
            Canvas(
                modifier = Modifier.fillMaxSize()
            ) {
                drawIntoCanvas { canvas ->
                    val nativeCanvas = canvas.nativeCanvas
                    val saveCount = nativeCanvas.save()
                    try {
                        nativeCanvas.translate(visibleWidthPx, visibleHeightPx)
                        renderingPipeline.renderViewport(
                            canvas = nativeCanvas,
                            document = document,
                            viewportPages = viewportPages,
                            mediaContext = mediaContext
                        )
                    } finally {
                        nativeCanvas.restoreToCount(saveCount)
                    }
                }
            }

            // ============================================================================
            // content-anchored sub-Box — 자식 시각 Layer (CursorLayer / InkPreviewLayer /
            //   ShapeLayer / ImageLayer) 좌표 정합 영역.
            //
            // sub-Box modifier:
            //   .offset(visibleW, visibleH) — sub-Box origin = inner Box (visibleW, visibleH) =
            //                                  content origin
            //   .size(cumulativeW, cumulativeH) — sub-Box size = content 영역
            //
            // 자식 Layer 의 [Modifier.fillMaxSize] → Layer 영역 = sub-Box 영역, Layer (0, 0) =
            // sub-Box (0, 0) = content origin → 자식 본문의 `pageViewport.pageTopContentPx +
            // page-local pixel` 좌표 그리기 본문 자연 정합. 자식 Layer 본문 변경 0.
            //
            // graphicsLayer transform 영역 안 (inner Box 자식) → zoom + pan 시 자식 Layer 도
            // page 따라감.
            // ============================================================================
            Box(
                modifier = Modifier
                    .offset(
                        x = with(density) { visibleWidthPx.toDp() },
                        y = with(density) { visibleHeightPx.toDp() }
                    )
                    .size(
                        width = with(density) { cumulativeContentWidthPx.toDp() },
                        height = with(density) { cumulativeContentHeightPx.toDp() }
                    )
            ) {
            // InputMode 별 시각 Layer 분기.
            //   - TextInput → [CursorLayer] (Z=3, top — caret 이 도형/이미지 핸들 위에 표시 자연 정합).
            //     [LayoutEngine.resolveCaretPosition] → page-local EMU rect → content space pixel
            //     변환 → blinking caret 표시. defensive guard: cursor / layoutEngine 모두 non-null.
            //   - HandwritingInput / ShapeDrawing → 분기 placeholder (시각 Layer 는 inner `when`
            //     블록 직후 always-on sibling 으로 placement).
            //
            // [InkPreviewLayer] (Z=2) / [ShapeLayer] (Z=2.5) / [ImageLayer] (Z=2.7) 는 InputMode
            // 결합 분기 외 always-on placement (sub-Box sibling) — StateFlow non-null 시점에
            // 자연 시각화 (HandwritingViewModel.liveStrokePoints / ShapeViewModel.liveShapeState
            // / ImageViewModel.selectedImageElement SSoT).
            when (inputMode) {
                is InputMode.TextInput -> {
                    // CursorLayer (Z=3, top — ShapeLayer / ImageLayer 핸들 위에 paint).
                    //   [LayoutEngine.resolveCaretPosition] → page-local EMU rect → content space
                    //   pixel 변환 → blinking caret 표시. graphicsLayer transform 영역 안 → zoom
                    //   시 caret 도 page 따라감. defensive guard — cursor / layoutEngine 모두
                    //   non-null 시 진입.
                    if (cursor != null && layoutEngine != null) {
                        CursorLayer(
                            cursor = cursor,
                            document = document,
                            layoutEngine = layoutEngine,
                            pageViewports = viewportPages,
                            dpi = dpi,
                            // CursorLayer 가
                            //   caretRect 의 EMU → content space pixel 변환을 PositionCalculator
                            //   위임 (기존 CoordinateSystem.emuToPixel 직접 호출 폐기 — SSoT
                            //   단일화 + DIP 강화). EditorCanvas (caller) 가 positionCalculator
                            //   를 cascading 받지 않음 → 본 호출 site 에 별도 인자 추가 필요 →
                            //   후속 작업으로 EditorCanvas 시그니처에
                            //   positionCalculator 인자 추가 + EditorScreen 호출 site cascading.
                            positionCalculator = positionCalculator,
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(3f)
                        )
                    }
                }
                is InputMode.HandwritingInput -> {
                    // 시각 Layer 영역 비어있음 — InkPreviewLayer 는 inner `when` 블록 직후
                    //   sub-Box sibling always-on placement. caret 비표시 — TextInput branch 의
                    //   CursorLayer 진입 차단으로 자연 정합. 본 분기는 후속 HandwritingInput 전용
                    //   helper overlay 확장점 보존.
                }
                is InputMode.ShapeDrawing -> {
                    // 시각 Layer 영역 비어있음 — ShapeLayer 는 inner `when` 블록 직후 sub-Box
                    //   sibling always-on placement (StateFlow non-null 시 자연 시각화).
                }
                is InputMode.ElementSelect -> {
                    // 시각 Layer 영역 비어있음 — 선택 element 의 핸들 + bounds 테두리는 inner
                    //   `when` 블록 직후 sub-Box sibling 의 ShapeLayer (Z=2.5) / ImageLayer
                    //   (Z=2.7) 가 selectedXElement StateFlow non-null 시 자연 시각화. caret
                    //   비표시 — TextInput branch 의 CursorLayer 진입 차단으로 자연 정합.
                }
            }

            // ============================================================================
            // [InkPreviewLayer] (Z=2) always-on placement — sub-Box sibling.
            //
            // 책임: live stroke preview 시각화 (SRP). InputMode 결합 분기 부재 — stylus 입력 =
            // "항상 손글씨" 의미 정합. [HandwritingViewModel.liveStrokePoints] StateFlow collect →
            // PenType 분기 시각화 (PEN / PRESSURE_PEN / HIGHLIGHTER → drawLine, ERASER → drawCircle).
            //
            // 시각 무영향 보장 — `liveStrokePoints.isEmpty()` early return → 사용자 입력 0 시점에
            // 시각 영향 0. graphicsLayer transform 영역 안 → zoom + pan 시 preview stroke 도 page
            // 따라감.
            //
            // defensive guard — handwritingViewModel / cursor 모두 non-null 시 진입.
            // ============================================================================
            if (handwritingViewModel != null && cursor != null) {
                InkPreviewLayer(
                    handwritingViewModel = handwritingViewModel,
                    pageViewports = viewportPages,
                    targetPageId = cursor.pageId,
                    dpi = dpi,
                    penConfig = penConfig,
                    // InkPreviewLayer 의 ERASER 분기
                    //   last point EMU → content space pixel 변환을 PositionCalculator 위임
                    //   (기존 CoordinateSystem.emuToPixel 직접 호출 폐기). PEN / PRESSURE_PEN /
                    //   HIGHLIGHTER 분기의 [StrokePathGenerator] 활용은 별도 영역
                    //   로 보존.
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
            // 편집 핸들) 를 [collectAsState] 로 수집 후 [ShapeRenderer.renderLiveShape] /
            // [ShapeRenderer.renderHandles] 위임. InputMode 결합 분기 부재 — StateFlow non-null
            // 시 자연 시각화 (InputMode = ShapeDrawing 진입 시 liveShapeState 활성, 다른 InputMode
            // 에서도 selectedShapeElement 핸들 표시 보존).
            //
            // graphicsLayer transform 영역 안 → zoom + pan 시 도형 preview / 핸들 도 page 따라감.
            // [transformState] 인자 = [TransformState.IDENTITY] 명시 → `withViewportTransform` 의
            // isIdentity 분기로 자체 Canvas Transform short-circuit (이중 적용 차단).
            //
            // defensive guard — shapeViewModel + shapeRenderer 모두 non-null 시 진입.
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
            // [ImageLayer] (Z=2.7) always-on placement — sub-Box sibling.
            //
            // 책임: 선택된 이미지의 편집 핸들 시각화 (SRP). [ImageViewModel.selectedImageElement]
            // 를 [collectAsState] 로 수집 후 [ImageRenderer.renderHandles] 위임. 이미지 본문
            // (image bitmap) 자체의 렌더링은 [RenderingPipeline.renderViewport] (Canvas Z=0~2
            // 영역) 가 담당 — 본 Layer 는 편집 핸들 책임만.
            //
            // [ShapeLayer] 와의 차이: 이미지는 SAF picker 에서 즉시 삽입 path — 그리기 과정 부재
            // → [ImageViewModel] 에 liveImageState StateFlow 부재.
            //
            // graphicsLayer transform 영역 안 → zoom + pan 시 이미지 핸들 도 page 따라감.
            // [transformState] 인자 = [TransformState.IDENTITY] 명시 (이중 적용 차단).
            //
            // defensive guard — imageViewModel + imageRenderer 모두 non-null 시 진입.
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
        // `layerWidthHeightModifier` (cumulativeContentSize 의 width / height) 적용 — page 영역만
        // 입력 받음 (toolbar 영역 외 pointer event consume 0).
        //
        // `transformStateProvider = { transformState }` — Compose snapshot state read 를 lambda
        // body 안에서 평가 (read at invoke time) → awaitEachGesture coroutine 의 매 invoke 시점
        // 마다 fresh transformState 산출 (closure stale capture 차단).
        //
        // defensive guard — handwritingViewModel + cursor + editorViewModel 모두 non-null 시 진입.
        // ============================================================================
        val layerWidthHeightModifier = Modifier
            .width(with(density) { cumulativeContentWidthPx.toDp() })
            .height(with(density) { cumulativeContentHeightPx.toDp() })

        if (handwritingViewModel != null && cursor != null && editorViewModel != null) {
            EditorInputLayer(
                document = document,
                cursor = cursor,
                inputMode = inputMode,
                fingerAsPenEnabled = fingerAsPenEnabled,
                penConfig = penConfig,
                handwritingViewModel = handwritingViewModel,
                editorViewModel = editorViewModel,
                inputCoordinateResolver = inputCoordinateResolver,
                transformStateProvider = { transformState },
                dpi = dpi,
                onTapDispatched = onTapDispatched,
                shapeViewModel = shapeViewModel,
                elementControllers = elementControllers,
                modifier = layerWidthHeightModifier
            )
        }
    }
}
