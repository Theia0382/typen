package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.zIndex
import androidx.tracing.trace
import com.starpiece.docunote.application.viewmodel.element.CropRotationDrag
import com.starpiece.docunote.domain.common.tracing.TraceSectionNames
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.application.viewmodel.LiveShapeState
import com.starpiece.docunote.application.viewmodel.PlacementGhost
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.layout.GraphicsLayerSpec
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.presentation.compose.screens.layers.ImageLayer
import com.starpiece.docunote.presentation.compose.screens.layers.ImagePlacementDimLayer
import com.starpiece.docunote.presentation.compose.screens.layers.ImagePlacementGhostLayer
import com.starpiece.docunote.presentation.compose.screens.layers.PageChromeLayer
import com.starpiece.docunote.presentation.compose.screens.layers.pageChromeScaleState
import com.starpiece.docunote.presentation.compose.screens.layers.ShapeLayer
import com.starpiece.docunote.presentation.compose.screens.layers.ComposingUnderlineLayer
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayer
import com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer
import com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer
import com.starpiece.docunote.presentation.compose.screens.layers.RevealHighlight
import com.starpiece.docunote.presentation.compose.screens.layers.RevealHighlightLayer
import com.starpiece.docunote.presentation.compose.screens.layers.SelectionHandleLayer
import com.starpiece.docunote.presentation.compose.screens.layers.SelectionLayer
import com.starpiece.docunote.presentation.compose.theme.DimLevel
import com.starpiece.docunote.presentation.compose.theme.dimColor
import com.starpiece.docunote.presentation.compose.util.drawInvalidationIsolation
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.rendering.ViewportCalculator
import kotlin.math.roundToInt
import com.starpiece.docunote.application.viewmodel.element.LassoSelectionController
import com.starpiece.docunote.presentation.rendering.StrokeRenderer
import com.starpiece.docunote.presentation.compose.screens.layers.BoundaryHighlightLayer
import com.starpiece.docunote.presentation.compose.screens.layers.LassoPreviewLayer
import com.starpiece.docunote.presentation.compose.screens.layers.LassoSelectionLayer

/**
 * 편집 캔버스의 콘텐츠 레이어 — 명시 변환 layer 를 가진 inner Box 하나와 그 안의 시각 레이어(페이지 chrome · 콘텐츠 Canvas ·
 * 선택 · 선택 핸들 · 조합 밑줄 · caret · 잉크 미리보기 · 도형 · 이미지 · 배치 dim / 고스트 · 올가미 묶음 선택 · 되돌림 강조 ·
 * 올가미 경로).
 *
 * [EditorCanvas] 의 outer Box(viewport) 안에서 불리며, 레이아웃 노드를 새로 만들지 않는다 — 본문이 곧 inner Box 하나다(노드 구조 ·
 * testTag · zIndex · modifier 체인 순서는 편집 캔버스 봉인 테스트가 잰다).
 *
 * # 읽는 단계
 *
 * non-inline composable 이라 자기 재구성 스코프를 갖는다. 변환 · viewport 크기는 pan · pinch 프레임마다 바뀌므로 값이 아니라 읽기
 * 람다([transformState] · [viewportSize])로 받아 파생 상태 · layout 블록 · 그리기 단계에서만 읽는다 — composition 에서 읽으면
 * 프레임마다 다시 구성된다. 파생 상태는 첫 구성의 람다를 계속 부르므로, 두 람다가 읽는 대상은 편집 캔버스 수명 동안 같은 State
 * (중재기의 변환 · 캔버스의 viewport 크기)여야 한다. 선택 element · 배치 고스트 · 원본 신호도 State 로 받아 그리기 단계에서 읽는다. 가시 페이지 목록
 * [viewportPages] 는 편집 캔버스가 `.value` 로 한 번 읽은 목록 인스턴스다 — 콘텐츠 Canvas 그리기 람다 키의 목록 정체성이다.
 * 되돌림 강조 대상은 이 본문이 composition 에서 읽는다([revealHighlight]). 본문 첫 줄의 재구성 구간
 * [TraceSectionNames.COMPOSE_EDITOR_CONTENT_LAYERS] 로 이 스코프의 재구성을 따로 센다 — 편집 캔버스 구간은 이 스코프를 포함하지 않는다.
 */
@Composable
internal fun EditorContentLayers(
    transformState: () -> TransformState,
    viewportSize: () -> IntSize,
    document: Document,
    dpi: Float,
    appliedAxis: PageFlowAxis,
    inputMode: InputMode,
    cursor: Cursor,
    caretPosition: CaretPosition?,
    imeSessionActive: Boolean,
    selectionFragments: List<SelectionFragment>,
    composingFragments: List<SelectionFragment>,
    viewportPages: List<PageViewport>,
    visiblePageRects: List<RectPx>,
    cumulativeContentWidthPx: Float,
    cumulativeContentHeightPx: Float,
    nodeContentWidthPx: Float,
    nodeContentHeightPx: Float,
    nodeFitBoxWidthPx: Float,
    nodeFitBoxHeightPx: Float,
    renderingPipeline: RenderingPipeline,
    mediaContext: RenderMediaContext,
    residencyEpoch: State<Long>,
    originalBitmapEpoch: State<Long>,
    skipElementIds: Set<ElementId>,
    inputCoordinateResolver: InputCoordinateResolver,
    handwritingViewModel: HandwritingViewModel,
    penConfig: PenConfig,
    shapeViewModel: ShapeViewModel,
    shapeRenderer: ShapeRenderer,
    selectedShapeElementState: State<ShapeElement?>,
    shapeEphemeralActive: Boolean,
    shapeOwnerPageOriginContentPx: PointPx?,
    imageViewModel: ImageViewModel,
    imageRenderer: ImageRenderer,
    strokeRenderer: StrokeRenderer,
    lassoController: LassoSelectionController,
    selectedImageElementState: State<ImageElement?>,
    imageEphemeralActive: Boolean,
    imageCropPreviewActive: Boolean,
    imageOwnerPageOriginContentPx: PointPx?,
    placementActive: Boolean,
    placementGhostState: State<PlacementGhost?>,
    placementGhostOriginContentPx: PointPx?,
    revealHighlight: () -> RevealHighlight?,
    onRevealFadeEnd: () -> Unit,
) {
    // 재구성 계측 — 이 본문이 실행될 때마다 구간 하나(프레임 측정 · 재구성 가드가 센다)
    trace(TraceSectionNames.COMPOSE_EDITOR_CONTENT_LAYERS) {}
    val density = LocalDensity.current
    // ============================================================================
    // inner Box (명시 변환 layer, 배율 무관 여백 cover) 영역.
    //
    // ## 산출 — visibleSize / graphicsLayerSpec
    //
    // visibleWidthPx / visibleHeightPx = [TransformState.visibleSize] (viewport / scale,
    //   content pixel) — 가시 영역 content 치수의 단일 산출 권위
    //   (참고: renderer Spec §8.6.2 INV-C). 이 화면에서는 배치 dim 바깥 사각형만 그리기 단계에서 읽는다.
    //   IntSize → Float unwrap 은 presentation 잔류 (Domain 순수성, DIP).
    //
    // padded 치수 (= cumulativeContent + 2 * 여백) 와 content origin 배치 (= 여백) 는
    //   [TransformState.graphicsLayerSpec] 가 여백 `ceil(viewport / MIN_SCALE)` 로 산출한다 — 모든 배율의
    //   가시 치수 이상이라 viewport top/left 가 content origin 위/좌측으로 밀린 어떤 위치에서도 viewport 안이
    //   노드 범위로 덮이고(underdraw 차단), 배율과 무관해 pinch 에 노드 크기 · 배치가 바뀌지 않는다.
    //
    // ## 좌표 정합 매트릭스 (offsetX/Y = 0 시점, scale = 1)
    //
    //   inner Box (0, 0) 시각 위치 = viewport (-여백W, -여백H) (out of viewport)
    //   inner Box (여백W, 여백H) 시각 위치 = viewport (0, 0) (= content origin 정합)
    //   inner Box (paddedW, paddedH) 시각 위치 = viewport (cumW + 여백W, cumH + 여백H)
    //                                            (out of viewport, 우하측 여백)
    //
    // ## 읽는 단계 — composition 밖
    //
    // 변환은 pan · pinch 프레임마다 바뀐다. 이 본문은 변환에서 나온 값을 읽지 않는다 — 읽으면 프레임마다 이 함수 전체가
    //   다시 구성된다. 아래 값은 파생 상태이고, 읽는 곳은 inner Box layout 블록의 배치 단계(배율 · 이동 · pivot — 명시
    //   layer 속성) · layout 블록(padded 치수 · content origin 배치) · 그리기 단계(배치 dim 바깥 사각형)뿐이다.
    // ============================================================================
    val visibleSizeState: State<Pair<Float, Float>> = remember {
        derivedStateOf {
            transformState().visibleSize(
                viewportWidthPx = viewportSize().width.toFloat(),
                viewportHeightPx = viewportSize().height.toFloat()
            )
        }
    }

    // 페이지 chrome 레이어의 표시 배율 — 배율만 파생해 pan 프레임에는 chrome 레이어를 무효화하지 않는다.
    val chromeScaleState: State<Float> = remember { pageChromeScaleState(transformState) }

    // 변환 layer 스칼라의 단일 산출 권위 — scale / translation / pivot / padded 치수 / content origin 을
    //   [TransformState.graphicsLayerSpec] 한 번 호출로 묶어 받는다. 점변환
    //   [TransformState.contentToScreen] (center-pivot) 과 동일 forward 모델을 layer 로 인코딩
    //   하므로 정변환 권위가 TransformState 단일점에 수렴한다
    //   (참고: renderer Spec §8.6.2 INV-B). IntSize → Float unwrap 은 presentation 잔류
    //   (Domain 순수성, DIP).
    val graphicsLayerSpecState: State<GraphicsLayerSpec> = remember(cumulativeContentWidthPx, cumulativeContentHeightPx) {
        derivedStateOf {
            transformState().graphicsLayerSpec(
                viewportWidthPx = viewportSize().width.toFloat(),
                viewportHeightPx = viewportSize().height.toFloat(),
                cumulativeContentWidthPx = cumulativeContentWidthPx,
                cumulativeContentHeightPx = cumulativeContentHeightPx,
                maxNodeExtentPx = ContentCanvasNodeExtentBudget.MAX_NODE_EXTENT_PX
            )
        }
    }
    // padded 치수만 — viewport 크기 · 문서 치수가 바뀔 때만 값이 바뀐다(pan · pinch 는 배율 · 이동만 바꿔 같은 값이라
    //   inner Box 를 다시 측정하지 않는다). inner Box 의 layout 블록이 읽는다.
    val paddedSizeState: State<Pair<Float, Float>> = remember(graphicsLayerSpecState) {
        derivedStateOf {
            val gfx = graphicsLayerSpecState.value
            gfx.paddedWidth to
                gfx.paddedHeight
        }
    }
    // content origin 배치만 — padded 치수와 같은 조건에서만 바뀐다. 세 content origin 노드의 layout 블록(측정 람다)이 읽는다
    //   (spec 전체를 읽으면 이동이 바뀌는 pan 프레임마다 세 노드가 다시 배치된다).
    val contentOriginState: State<Pair<Int, Int>> = remember(graphicsLayerSpecState) {
        derivedStateOf {
            val gfx = graphicsLayerSpecState.value
            gfx.contentOriginX.roundToInt() to
                gfx.contentOriginY.roundToInt()
        }
    }
    // inner Box 변환 전용 명시 layer — 속성은 [applyContentTransform] 하나만 쓴다.
    val contentTransformLayer = rememberGraphicsLayer()

    // ============================================================================
    // inner Box (명시 변환 layer) — 시각 Layer 영역 (zoomed).
    //
    // ## modifier chain
    //
    // - padded 고정 크기 layout 블록(`requiredSize` 와 같은 동작) — 부모 Constraints 무시 (override)
    //   하고 자식의 desired size (paddedW, paddedH) 강제 layout 보장. 부모 outer Box 의
    //   Constraints 가 [Modifier.width().height()] 에 `coerceIn(0, viewportW)` 적용되는
    //   path 차단 → padded 영역 보장.
    // - 같은 layout 블록의 배치 단계 — 명시 변환 layer 에 [TransformState.scale] / translation / pivot 을
    //   쓰고 `placeWithLayer` 로 놓는다. translation 산식 `((-offsetX - 여백W) * scale, (-offsetY - 여백H) * scale)`
    //   — offsetX/Y = 0 · scale = 1 시점에 padded 안 (여백W, 여백H) 위치 (= content origin) 가 viewport (0, 0)
    //   정합. 여백은 모든 배율의 가시 치수 이상이라 어느 방향으로 밀어도 viewport 안이 노드 범위로 덮인다.
    // - pivot — viewport 중앙 screen point (Px, Py) 를 layer-local px 로 그대로 (inner Box 가 viewport (0, 0) 에
    //   놓이므로). forward 모델 `screenX = (c - offsetX) * scale + Px * (1 - scale)` 와 정합 → scale 변화
    //   시 viewport 중앙 content 점이 화면 중앙에 불변 고정. pinch zoom centroid 중앙 보정은
    //   [TransformState.zoom] newOffset 산식 + presentation pivot 보정 (centroid - Px/-Py) 으로 합성.
    // - 왜 명시 layer 인가 — 블록형 graphicsLayer 는 속성이 바뀔 때마다 Compose 가 레이아웃 변화로 알려(Compose UI 1.7.3
    //   `NodeCoordinator.updateLayerParameters`) 접근성 서비스가 켜진 기기에서 100 ms 마다 화면 전체 semantics 를 다시
    //   계산시킨다. 명시 layer 는 그 경로를 지나지 않고, 같은 layer 를 같은 위치에 다시 놓는 재배치는 통지를 내지
    //   않는다. 좌표 변환 행렬은 layer 의 현재 속성으로 매번 계산되어 자식 좌표가 그대로 맞는다 — BOM 상향 시 재확인.
    //
    // ## 시각 Layer 묶음 (변환 layer 영역 안)
    //
    // 페이지 chrome 레이어(테두리 — 화면 전용) + 안 [Canvas] (Z=0~2 — 용지 + text +
    // handwriting + shape + image 본문) + content-anchored sub-Box (자식 시각 Layer wrapping) 가
    // inner Box 자식이며, 이 선언 순서가 곧 합성 순서다. zoom + pan 시 모두 동일 transform
    // 영역에 합성 (Cursor / InkPreview / 도형 핸들 / 이미지 핸들 도 page 따라감).
    // outer pointerInput Layer ([EditorInputLayer]) 는 outer Box 직접 자식 보존 → unzoomed
    // input space (좌표 inverse 는 [InputCoordinateResolver.screenPixelToPageLocalEMU] 안에서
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
            // host-frame 으로 변위하여 아래 변환 layer 산식의 명시 전제
            // (layout origin = viewport(0,0))가 물리적으로 깨진다.
            //
            // wrapContentSize(TopStart) 로 이 overflow-centering 을 override 하여 oversized
            // placeable 을 TopStart(viewport 좌상단 = (0,0))에 배치한다. modifier chain 은
            // constraints 를 outer→inner 로 하향 전달하므로 wrapContentSize 는 자신이 다스릴
            // 고정 크기 layout 블록보다 **바깥쪽(먼저 선언)** 이어야 한다. 변환 layer 는 그
            // layout 블록의 배치 단계가 놓는다 — wrapContentSize 는 layout placement(origin)만
            // 보정하고 변환(scale/translation/pivot)에는 개입하지 않는다.
            //
            // unbounded = true 의무: false 면 incoming max(viewport)가 재개입하여 padded cover
            // 가 viewport 로 잘려 여백 cover(visible underdraw 차단)가 깨진다.
            // 단 절사 발동 구간에서는 이 cover 논거가 노드 extent 예산으로 한정된다(renderer Spec §21 ⑧)
            // — 노드 치수는 래스터 절단면이 아니므로(clip 소유는 VIEWPORT_BOX 단독, ADR-0026) 시각
            // 여유의 실효는 실기기 관측이 1차 근거다.
            .wrapContentSize(align = Alignment.TopStart, unbounded = true)
            // padded 치수로 고정 크기 측정 — padded 치수를 dp 로 넘긴 `requiredSize` 와 같은 동작(들어오는
            //   constraints 를 무시하는 고정 constraints 로 자식을 잰다)을 layout 단계 읽기로 한다. dp 를 거쳐 정수 px 로
            //   반올림하는 것도 같다. padded 치수는 배율과 무관해 pan · pinch 프레임에는 다시 측정하지 않는다.
            // 배치 단계 — 변환 spec 을 읽어 명시 layer 속성을 쓰고 (0, 0) 에 그 layer 로 놓는다. pan · pinch 프레임은
            //   이 배치만 다시 실행한다(같은 layer · 같은 위치 — 레이아웃 변화 통지 없음).
            .layout { measurable, _ ->
                val (paddedWidth, paddedHeight) = paddedSizeState.value
                val width = paddedWidth.toDp().roundToPx().coerceAtLeast(0)
                val height = paddedHeight.toDp().roundToPx().coerceAtLeast(0)
                val placeable = measurable.measure(Constraints.fixed(width, height))
                layout(placeable.width, placeable.height) {
                    contentTransformLayer.applyContentTransform(graphicsLayerSpecState.value)
                    placeable.placeWithLayer(0, 0, contentTransformLayer)
                }
            }
    ) {
        // ============================================================================
        // content origin 배치 — 페이지 chrome 레이어 · 안 Canvas · content-anchored sub-Box 가 같은 값 하나를 쓴다.
        //
        //   배치 (여백W, 여백H) — 노드 origin = inner Box (여백W, 여백H) = content origin
        //   .size(노드 예산 절사 cumulativeW, cumulativeH) — 노드 크기 = content 영역
        //
        // 크기는 문서 · dpi · 축만의 함수, 배치는 viewport 크기만의 함수라 둘 다 배율과 무관하다 — pinch 는 이 노드들의
        //   크기도 배치도 바꾸지 않는다. 여백은 정수 px 라 노드 origin 이 정수 px 이고 변환 layer 의 이동량과 같은 값이다
        //   (sub-Box 의 오버레이와 본문이 같은 origin).
        // ============================================================================
        val contentOriginPlacement = Modifier
            // 정수 px 여백만큼 옮긴 배치(placeRelative · layer 없음)를 layout 단계 읽기로 한다. 람다형 offset 은 배치
            //   layer 를 더 만들어(placeRelativeWithLayer) 쓰지 않는다.
            .layout { measurable, constraints ->
                val (originX, originY) = contentOriginState.value
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    placeable.placeRelative(originX, originY)
                }
            }
            .size(
                width = with(density) { nodeContentWidthPx.toDp() },
                height = with(density) { nodeContentHeightPx.toDp() }
            )

        // ============================================================================
        // 페이지 chrome 레이어 — 페이지 테두리(화면 전용 표시). inner Box 의 첫 자식이라 아래
        //   content Canvas 의 흰 용지 · 내용보다 먼저(아래) 합성된다 — 테두리는 용지 바로 바깥에만 그려 용지가 덮지
        //   않는다. 렌더 파이프라인 밖이므로 PDF · 썸네일 · 스포이드 그림에 나타나지 않는다(Renderer Spec §27). content
        //   Canvas 와 같은 격리 layer 를 가져 오버레이 · caret 의 draw 무효화가 공유 transform layer 를 재기록시켜도 따라
        //   그리지 않는다. 노드가 content origin 배치라 페이지 사각형(content px)을 원점 이동 없이 그린다. 테두리 두께는
        //   화면 1 px 이라 배율로 나눠 그리므로 배율 파생 상태를 그리기 단계에서 읽는다 — 가시 페이지 사각형 목록이 그대로인
        //   pan 프레임에는 다시 기록하지 않고, 배율이 바뀐 pinch 프레임에만 다시 기록한다(content Canvas 는 그대로).
        //   테두리 바깥 띠는 노드 범위 밖에 그려진다 — 격리 layer 는 자르지 않고(clip = false) viewport clip 은 outer Box
        //   단독이라 노드 치수는 래스터 절단면이 아니다.
        // ============================================================================
        PageChromeLayer(
            pageRects = visiblePageRects,
            scale = chromeScaleState,
            modifier = contentOriginPlacement
                .testTag(EditorCanvasTestTags.PAGE_CHROME)
                .drawInvalidationIsolation()
        )

        // ============================================================================
        // 안 Canvas (Z=0~2) — 용지 + text + handwriting + shape + image 본문 렌더링. 페이지 chrome 레이어 다음
        //   자식이라 그 위에 합성된다 — chrome 레이어의 테두리는 용지 바로 바깥이라 흰 용지와 겹치지 않는다.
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
        // (inner Box 명시 변환 layer) 로 버블해 그 layer 를 재기록시키지만, 이 Canvas 는 자체
        // 격리로 그 재기록에 동반되지 않는다.
        // ============================================================================
        Canvas(
            modifier = contentOriginPlacement
                .testTag(EditorCanvasTestTags.CONTENT_CANVAS)
                .drawInvalidationIsolation()
        ) {
            // 원본 상주 신호와 원본 비트맵 준비 신호를 그리기 단계에서 읽는다 — 원본이 올라오거나 원본 비트맵이 준비되면
            //   이 Canvas 의 그리기만 다시 돌아 LOD 가 원본으로 바뀐다(문서 값 · 레이아웃은 그대로).
            residencyEpoch.value
            originalBitmapEpoch.value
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
        //     space pixel 변환 → blinking caret 표시. 진입 조건: caretPosition non-null(caret 해상)
        //     + selectionFragments.isEmpty()(하이라이트와 caret 동시 표시 차단) +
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
                        dpi = dpi,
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
                        dpi = dpi,
                        scaleProvider = { transformState().scale },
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
                        dpi = dpi,
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(2.95f)
                    )
                }
                // CursorLayer (Z=3, top — ShapeLayer / ImageLayer 핸들 위에 paint).
                //   본문 상단에서 hoist 된 [caretPosition] → page-local EMU rect → content
                //   space pixel 변환 → blinking caret 표시. graphicsLayer transform 영역 안 →
                //   zoom 시 caret 도 page 따라감. [caretPosition] non-null 시 진입(caret 미해상은
                //   hoist 된 [caretPosition] 의 null 로 표현된다). [selectionFragments.isEmpty()] 게이트 —
                //   비-collapsed 선택 하이라이트가 보이는 동안 깜빡이는 caret 을 동시에 그리지
                //   않는다. [imeSessionActive] 게이트(editor Spec §18.8 caret 결합) — IME 세션 비활성 중에는 슬롯
                //   자체를 미마운트한다(ADR-0027/0028 정합, [SelectionLayer] 는 이 축과 무관).
                if (caretPosition != null &&
                    selectionFragments.isEmpty() && imeSessionActive
                ) {
                    CursorLayer(
                        cursor = cursor,
                        caretPosition = caretPosition,
                        pageViewports = viewportPages,
                        dpi = dpi,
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
            is InputMode.Lasso -> {
                // 시각 Layer 영역 비어있음 — 올가미 모드에는 텍스트 caret · 선택 하이라이트가 없다(한 손가락은 올가미).
                //   올가미 경로 · 묶음 선택 층은 always-on sibling 이다(아래 [LassoSelectionLayer] · [LassoPreviewLayer]).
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
        // owner 는 캐럿(cursor)이
        // 아니라 liveStroke.ownerPageId(그린 밴드 각인값)로 결정되므로 cursor 는 게이트 조건이
        // 아니다(캐럿≠밴드 상태에서도 정상 표시 — 증상 2 해소).
        // ============================================================================
        InkPreviewLayer(
            handwritingViewModel = handwritingViewModel,
            document = document,
            inputCoordinateResolver = inputCoordinateResolver,
            dpi = dpi,
            penConfig = penConfig,
            modifier = Modifier
                .fillMaxSize()
                .zIndex(2f)
        )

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
        // graphicsLayer transform 영역 안 → zoom + pan 시 도형 preview / 핸들 도 page 따라감
        // (레이어는 content 좌표로 그리고 화면 변환은 graphicsLayer 하나가 맡는다).
        //
        // ============================================================================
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
            scaleProvider = { transformState().scale },
            modifier = Modifier
                .fillMaxSize()
                .zIndex(2.5f)
        )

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
        // graphicsLayer transform 영역 안 → zoom + pan 시 이미지 핸들 도 page 따라감(레이어는 content 좌표로 그린다).
        //
        // ============================================================================
        // imageEphemeralActive / mediaContext 는 상위 스코프에서 산출(게이팅 SSoT) — 동일 ephemeralActive
        //   값을 본체 skip([renderViewport])과 ephemeral-body(본 Layer)가 단일 참조한다. 선택 이미지 값은
        //   provider 로 넘겨 레이어가 그리기 단계에서 읽는다. crop 모드 회전 핸들 끌기 표시 입력도 State 로 수집해 provider 로
        //   넘긴다(이 본문은 그 값을 읽지 않는다 — 끌기 시작 · 끝에 바뀌는 값이 이 본문을 다시 구성하지 않게).
        val cropRotationDragState: State<CropRotationDrag?> = imageViewModel.cropRotationDrag.collectAsState()
        ImageLayer(
            selectedImageElement = { selectedImageElementState.value },
            imageEphemeralActive = imageEphemeralActive,
            ownerPageOriginContentPx = imageOwnerPageOriginContentPx,
            mediaContext = mediaContext,
            imageRenderer = imageRenderer,
            cropPreviewActive = imageCropPreviewActive,
            cropDimOuter = {
                editorDimOuter(visibleSizeState.value, cumulativeContentWidthPx, cumulativeContentHeightPx)
            },
            cropRotationDrag = { cropRotationDragState.value },
            scaleProvider = { transformState().scale },
            originalBitmapEpoch = { originalBitmapEpoch.value },
            modifier = Modifier
                .fillMaxSize()
                .zIndex(2.7f)
        )

        // ============================================================================
        // 이미지 배치 모드 — 페이지 바깥 dim(Z=2.71) + 배치 고스트(Z=2.72) — sub-Box sibling.
        //
        // 배치 모드인 동안만 합성한다. dim 은 이미지를 놓을 수 없는 곳(교차축이 작은 페이지 옆 회색 ·
        // 문서 교차축 바깥 · 문서 주축 범위 밖)을 어둡게 하고 가시 페이지 사각형은 뚫는다. 바깥 사각형은 노드
        // 크기가 아니라 문서 누적 치수와 viewport 여유(visibleW · visibleH)에서 직접 잡는다 — 콘텐츠
        // 노드 치수는 치수 예산으로 절사될 수 있어(nodeContent*Px) 노드 크기로 잡으면 긴 문서의 주축 끝
        // 쪽이 빠진다. 고스트는 dim 위에 그 페이지 원점으로 옮겨 반투명으로 그린다.
        // ============================================================================
        if (placementActive) {
            ImagePlacementDimLayer(
                // 배율에 따라 바뀌는 visibleW · visibleH 를 dim 레이어가 그리기 단계에서 읽는다
                outer = {
                    editorDimOuter(visibleSizeState.value, cumulativeContentWidthPx, cumulativeContentHeightPx)
                },
                holes = visiblePageRects,
                color = dimColor(DimLevel.LIGHT),
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(2.71f)
            )
            ImagePlacementGhostLayer(
                ghostElement = { placementGhostState.value?.element },
                ghostPageOriginContentPx = placementGhostOriginContentPx,
                mediaContext = mediaContext,
                imageRenderer = imageRenderer,
                originalBitmapEpoch = { originalBitmapEpoch.value },
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(2.72f)
            )
        }

        // ============================================================================
        // [LassoSelectionLayer] (Z=2.73) · [LassoPreviewLayer] (Z=2.76) always-on placement — sub-Box sibling.
        //
        // 묶음 선택 층: 고른 element 마다 되돌림 강조와 같은 형상 · 색(피크 알파 고정) + 합집합 잉크 경계 점선 사각형, 이동 중이면
        //   잡은 element 본체(자르지 않음 — 문서 합성은 그 id 를 건너뛴다, skipElementIds), 멈춰 있으면 고른 획의 소유 페이지 밖
        //   몫(문서 합성은 페이지 사각형으로 자르므로). 끄는 동안의 변위는 층 안
        //   노드의 레이어 이동 값으로만 반영한다. 입력 모드와 무관하게 둔다 — 묶음은 올가미 모드에서만 생기고 모드를 떠나면 선택 수명
        //   정책이 지운다. element 핸들(2.7) 위 · 되돌림 강조(2.75) 아래.
        // 올가미 경로 층: 진행 중 올가미 점선 — 되돌림 강조 위(그리는 중인 손의 피드백이 가려지지 않게) · 텍스트 선택(2.8) 아래.
        //   선택 · 미리보기 · 경로는 State 로 수집해 provider 로 넘긴다 — 이동 · 그리기 프레임마다 바뀌는 값이 이 본문을 다시
        //   구성하지 않는다.
        // ============================================================================
        val lassoSelectionState = lassoController.selection.collectAsState()
        val lassoMovePreviewState = lassoController.movePreview.collectAsState()
        val lassoPathState = lassoController.lassoPath.collectAsState()
        LassoSelectionLayer(
            selection = { lassoSelectionState.value },
            movePreview = { lassoMovePreviewState.value },
            document = document,
            pageViewports = viewportPages,
            inputCoordinateResolver = inputCoordinateResolver,
            dpi = dpi,
            strokeRenderer = strokeRenderer,
            shapeRenderer = shapeRenderer,
            imageRenderer = imageRenderer,
            mediaContext = mediaContext,
            scaleProvider = { transformState().scale },
            originalBitmapEpoch = { originalBitmapEpoch.value },
            residencyEpoch = { residencyEpoch.value },
            modifier = Modifier
                .fillMaxSize()
                .zIndex(2.73f)
        )
        LassoPreviewLayer(
            lassoPath = { lassoPathState.value },
            document = document,
            inputCoordinateResolver = inputCoordinateResolver,
            dpi = dpi,
            scaleProvider = { transformState().scale },
            modifier = Modifier
                .fillMaxSize()
                .zIndex(2.76f)
        )

        // ============================================================================
        // [BoundaryHighlightLayer] (Z=2.74) always-on placement — sub-Box sibling.
        //
        // 책임: element 조작이 페이지 벽에 막힌 동안 막힌 변의 접촉 구간 주변을 네온으로 밝히고, 풀리면 짧게 페이드한다.
        // 막힘 상태 출처는 넷이다 — 선택 도형 조작 · 도형 그리기 끝점 · 선택 이미지 조작 · 올가미 묶음 이동. 막힌 동안 접촉 경계가
        // 프레임마다 바뀌므로 State 로 수집해 provider 로 넘기고, 이 본문은 그 값을 읽지 않는다(레이어 효과 · 그리기 단계만 읽는다).
        //
        // z 근거: element chrome(2.5 · 2.7)과 끄는 묶음 본체(2.73) 위 — 큰 축에서 element 가 덮은 변도 보인다. 되돌림
        // 강조(2.75)와는 동시에 뜨지 않고, 올가미 경로(2.76) · 텍스트 조작 chrome(2.8~3)은 덮지 않는다.
        // ============================================================================
        val shapeBoundaryBlockState = shapeViewModel.shapeBoundaryBlock.collectAsState()
        val drawingBoundaryBlockState = shapeViewModel.drawingBoundaryBlock.collectAsState()
        val imageBoundaryBlockState = imageViewModel.imageBoundaryBlock.collectAsState()
        val lassoBoundaryBlockState = lassoController.boundaryBlock.collectAsState()
        BoundaryHighlightLayer(
            blocks = {
                listOfNotNull(
                    shapeBoundaryBlockState.value,
                    drawingBoundaryBlockState.value,
                    imageBoundaryBlockState.value,
                    lassoBoundaryBlockState.value
                )
            },
            pageViewports = viewportPages,
            dpi = dpi,
            scaleProvider = { transformState().scale },
            modifier = Modifier
                .fillMaxSize()
                .zIndex(2.74f)
        )

        // ============================================================================
        // [RevealHighlightLayer] (Z=2.75) always-on placement — sub-Box sibling.
        //
        // 책임: Undo/Redo 되돌림 지점 일시 강조(채움 + 페이드). InputMode 결합 분기
        // 부재 — 도형 도구 무장 중에도 Undo/Redo 강조가 뜬다(InputMode 와 무관하게 항상
        // 뜨도록 사용자가 확정했다).
        // 강조 대상([EditorViewportArbiter.revealHighlight] — 되돌림 노출 writer 가 갱신)을 그대로 소비하며, 종류별 표시
        // 형상의 좌표 변환·draw 는 전량 [buildRevealDrawItems]·[drawRevealHighlightContent]
        // 위임이다(도형은 [shapeRenderer] 에 강조 스타일 사본을 넘긴다).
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
            highlight = revealHighlight(),
            pageViewports = viewportPages,
            dpi = dpi,
            shapeRenderer = shapeRenderer,
            mediaContext = mediaContext,
            onFadeEnd = onRevealFadeEnd,
            modifier = Modifier
                .fillMaxSize()
                .zIndex(2.75f)
        )
        } // end content-anchored sub-Box (자식 시각 Layer 좌표 정합 영역)
    }
}

/**
 * 편집 화면 dim 의 바깥 사각형(content px) — 문서 누적 치수에 가시 치수만큼 사방 여유를 더한다. 어떤 pan 위치 · 배율에서도
 * 보이는 영역 전체를 덮는다. 이미지 배치 dim 과 crop 미리보기 2단계 dim 이 같이 쓴다.
 *
 * 노드 크기가 아니라 문서 누적 치수에서 잡는다 — 콘텐츠 노드 치수는 치수 예산으로 절사될 수 있어 노드 크기로 잡으면 긴 문서의
 * 주축 끝 쪽이 dim 되지 않는다.
 *
 * @param visibleSize 가시 영역 content 치수(가로, 세로) — [TransformState.visibleSize].
 * @param cumulativeContentWidthPx 문서 누적 폭(content px).
 * @param cumulativeContentHeightPx 문서 누적 높이(content px).
 */
private fun editorDimOuter(
    visibleSize: Pair<Float, Float>,
    cumulativeContentWidthPx: Float,
    cumulativeContentHeightPx: Float
): RectPx {
    val (visibleWidthPx, visibleHeightPx) = visibleSize
    return RectPx(
        left = -visibleWidthPx,
        top = -visibleHeightPx,
        right = cumulativeContentWidthPx + visibleWidthPx,
        bottom = cumulativeContentHeightPx + visibleHeightPx
    )
}
