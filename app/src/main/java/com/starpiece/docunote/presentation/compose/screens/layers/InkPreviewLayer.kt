package com.starpiece.docunote.presentation.compose.screens.layers

import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tracing.trace
import com.starpiece.docunote.domain.common.tracing.TraceSectionNames
import com.starpiece.docunote.application.viewmodel.EraserCursorState
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.application.viewmodel.LiveStrokeState
import com.starpiece.docunote.domain.document.body.StrokePoints
import com.starpiece.docunote.domain.document.findPage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.presentation.layout.toMediaRectF
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.StrokePathGenerator

/**
 * 손글씨 live preview + ERASER 시각 커서 시각화 Layer Composable.
 *
 * # 책임
 *
 * [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 Box 안 (Canvas 와
 * sibling, [com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer] 와
 * sibling) 에 **always-on** placement 되어(InputMode 결합 분기 없음 — stylus 입력 = "항상
 * 손글씨" 의미 정합) 다음을 책임진다:
 *
 * 1. **[HandwritingViewModel.liveStroke] / [HandwritingViewModel.eraserCursor] StateFlow 구독** —
 *    [collectAsStateWithLifecycle] 로 진행 중 stroke 의 owner page(그린 밴드) + point list 원자
 *    결합 상태([LiveStrokeState])와 ERASER drag 진행 중 시각 커서 상태
 *    ([com.starpiece.docunote.application.viewmodel.EraserCursorState])를 매 emission frame
 *    리렌더링 source 로 활용. 두 상태는 수명이 독립이다(ERASER 는 liveStroke 를 갱신하지 않는다 —
 *    mutation 0 정합, [EditorInputLayer] 참조) — 어느 한쪽만 non-null 이어도 그 항만 그려진다.
 * 2. **owner 원점 해석(레이어 내부)** — [LiveStrokeState.ownerPageId] /
 *    [com.starpiece.docunote.application.viewmodel.EraserCursorState.ownerPageId] 를 각각
 *    [InputCoordinateResolver.pageOriginContentPx] 로 content pixel 원점으로 독립 해석한다.
 *    `remember(ownerId, document, dpi)` 의 key 가 stroke/커서 중 불변이라 point 갱신마다
 *    재해석하지 않는다(120Hz 예산 무접촉). 해석이 미결(owner page 가 document 에 없음, `null`)
 *    이면 **그 항의 프레임 프리뷰만 skip** 한다 — 타입 강제(`PointPx?`, fallback 경로 자체가
 *    없다). 산출원은
 *    [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 다른 owner 원점
 *    항(선택 도형/이미지)과 동일한 [InputCoordinateResolver.pageOriginContentPx] — SSoT 는 하나다.
 * 3. **page-local EMU → content space pixel 변환** —
 *    [BrushPathBuilder.buildPath] 의 [StrokePathGenerator] 활용 path 가 page-local EMU →
 *    page-local pixel 변환을 담당 ([com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel]
 *    SSoT). 본 Layer 는 owner 원점을 [android.graphics.Canvas.translate] 로 적용하고, owner
 *    page 사각형([resolveOwnerPageClipPx] — committed clip 과 같은
 *    [com.starpiece.docunote.presentation.layout.toMediaRectF] 산출점)으로
 *    [android.graphics.Canvas.clipRect] 해 page 밖으로 나간 잉크를 표시에서만 잘라낸다(저장 좌표
 *    무가공 — [LiveStrokeState.points] 는 page 밖 좌표를 허용한다).
 * 4. **PenType 분기 시각화** ([drawInkPreviewContent] 위임):
 *    - **PEN / HIGHLIGHTER** → [StrokePathGenerator.generateCenterPath] (Catmull-Rom 보간) +
 *      [android.graphics.Paint.Style.STROKE] + [android.graphics.Paint.Cap.ROUND] +
 *      [android.graphics.Paint.Join.ROUND].
 *    - **PRESSURE_PEN** → [StrokePathGenerator.generateOutlinePath] (variable-width outline path —
 *      필압 반영) + [android.graphics.Paint.Style.FILL] (path 안 width 인코딩).
 * 5. **ERASER 커서 시각화** ([drawEraserCursorContent] 위임) — 중심은
 *    [PositionCalculator.documentToScreenPixel] + owner 원점 가산, 반경은
 *    [com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel] 로
 *    [com.starpiece.docunote.application.viewmodel.EraserCursorState.radiusEmu](실제 히트 반경)
 *    를 그대로 환산한다 — 시각 원과 실제 지워지는 범위가 동일 값 소비로 일치한다(SSoT).
 *
 * # 실 draw 본체 추출 — [drawInkPreviewContent] / [drawEraserCursorContent]
 *
 * @Composable 안 Compose `Canvas` DSL plumbing 과 순수 draw 로직을 분리한다(SRP) —
 * [ShapeLayer] 의 `drawShapeLayerContent` 와 동형. 두 항이 각자 순수 함수를 갖는다
 * (stroke 본문 / ERASER 커서). 렌더 정합 가드가 이 순수 함수들을 recording
 * [android.graphics.Canvas] 로 직접 구동해 owner 원점 주입을 검증한다(replica 아닌 실 draw
 * 경로).
 *
 * # SRP 분리
 *
 * [EditorInputLayer] (stroke 경로) 는 *입력* (pointer event 추적 +
 * AddOverlay dispatch) 만 책임진다 — 시각화는 책임 0. 시각화 책임은 본 [InkPreviewLayer]
 * 가 전담한다:
 *
 * - **EditorInputLayer** (tap 경로 + stroke 경로):
 *   pointer event 추적 + [HandwritingViewModel.startLiveStroke] / continueLiveStroke /
 *   endLiveStroke / cancelLiveStroke / eraseStrokeElementsAt / updateEraserCursor /
 *   clearEraserCursor dispatch.
 * - **InkPreviewLayer (본 Composable)**: [HandwritingViewModel.liveStroke] +
 *   [HandwritingViewModel.eraserCursor] 구독 + owner 원점·owner page 사각형 clip 해석 +
 *   [BrushPathBuilder] / [PositionCalculator] 활용 path / paint 산출 + drawIntoCanvas →
 *   nativeCanvas.clipRect / drawPath / drawCircle.
 *
 * 두 Layer 는 EditorCanvas 의 Box 안 sibling 으로 placement 되며, [HandwritingViewModel] 의
 * [HandwritingViewModel.liveStroke] / [HandwritingViewModel.eraserCursor] StateFlow 가 두 Layer
 * 간 데이터 흐름의 SSoT 다 (EditorInputLayer 가 mutate, InkPreviewLayer 가 collect — Compose
 * unidirectional data flow 정합).
 *
 * # 좌표 변환 path
 *
 * | 좌표 | 변환 path | SSoT |
 * |------|-----------|------|
 * | page-local EMU ([com.starpiece.docunote.domain.handwriting.model.StrokePoint]) | [StrokePathGenerator.generateOutlinePath] / [StrokePathGenerator.generateCenterPath] 안 [com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel] | [com.starpiece.docunote.domain.layout.CoordinateSystem] SSoT |
 * | page-local pixel ([android.graphics.Path] 안) | nativeCanvas.translate(ownerPageOriginContentPx.x, ownerPageOriginContentPx.y) | [InputCoordinateResolver.pageOriginContentPx] SSoT |
 * | content space pixel ([android.graphics.Canvas.drawPath] 적용) | 결과 좌표 = ownerPageOriginContentPx + page-local pixel | [InputCoordinateResolver.pageOriginContentPx] SSoT |
 * | owner page 사각형 clip(page-local EMU `[0,W]×[0,H]` → pixel) | [resolveOwnerPageClipPx] → [com.starpiece.docunote.presentation.layout.toMediaRectF], translate 뒤 [android.graphics.Canvas.clipRect] | committed clip([com.starpiece.docunote.presentation.rendering.DefaultPageRenderer])과 같은 `toMediaRectF` 산출점·같은 dpi |
 * | ERASER 커서 중심(page-local EMU, [com.starpiece.docunote.application.viewmodel.EraserCursorState.center]) | [PositionCalculator.documentToScreenPixel] + ownerPageOriginContentPx 가산 | [PositionCalculator] SSoT |
 * | ERASER 커서 반경(EMU, [com.starpiece.docunote.application.viewmodel.EraserCursorState.radiusEmu]) | [com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel] with [PositionCalculator.getDPI] | [PositionCalculator] dpi 단일 권위 |
 *
 * # 진입 가드 (defensive — 타입 강제)
 *
 * [HandwritingViewModel.liveStroke] 항과 [HandwritingViewModel.eraserCursor] 항은 서로 독립적으로
 * skip 된다 — 한 항이 그려지지 않아도 다른 항은 자기 조건만으로 그려진다:
 * 1. 각 상태가 `null` 이면 그 항은 표시 0(진행 중 stroke/커서 없음).
 * 2. 각 상태의 owner 원점 해석([InputCoordinateResolver.pageOriginContentPx])이 `null`(owner
 *    page 가 document 에 없음 — 병적 일시 상태)이면 그 항만 그 프레임 skip — fallback 을
 *    두지 않는다. stroke 항은 owner page 사각형 clip([resolveOwnerPageClipPx])도 같은 key 로
 *    산출하며 같은 조건(owner page 미발견)에서 `null` 이라 함께 skip 된다 — 기본 사각형 fallback
 *    없음. 프리뷰는 매 프레임 재평가되므로 skip 은 자기 회복적이다.
 *
 * 두 항이 모두 skip 조건이면(둘 다 `null` 이거나 owner 원점 미해결) 본 Composable 은
 * `Canvas` 노드 자체를 구성하지 않고 return 한다.
 *
 * @param handwritingViewModel [HandwritingViewModel] 인스턴스 ([com.starpiece.docunote.presentation.compose.screens.EditorCanvas]
 *   의 명시 인자). 본 Layer 는 [HandwritingViewModel.liveStroke] / [HandwritingViewModel.eraserCursor]
 *   StateFlow 만 collect (mutation 0).
 * @param document owner 원점 해석·owner page 사각형 clip 조회 대상 [Document] —
 *   [InputCoordinateResolver.pageOriginContentPx] / [resolveOwnerPageClipPx] 호출의 재료.
 * @param inputCoordinateResolver owner 원점 해석 SSoT.
 *   [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 선택 도형/이미지 owner
 *   항과 동일 산출원.
 * @param dpi content space pixel ↔ EMU 변환의 dpi (Editor 매체 —
 *   `DpiConstants.densityToDpi(LocalDensity.current.density)`). [StrokePathGenerator] 의 dpi 인자
 *   SSoT 정합.
 * @param penConfig 현재 [PenConfig] — default 를 두지 않으며 caller 가 명시적으로 전달한다
 *   ([BrushPathBuilder.buildPath] / [BrushPathBuilder.configureLivePaint] 의 인자 SSoT).
 * @param positionCalculator [PositionCalculator] 인스턴스 — ERASER 커서 중심 변환
 *   ([PositionCalculator.documentToScreenPixel]) + dpi 권위([PositionCalculator.getDPI]) SSoT.
 *   중심·반경이 서로 다른 dpi 권위를 쓰면 "커서 원 = 실제 지워지는 범위" 정합이 깨지므로,
 *   반경도 이 인스턴스의 dpi 로 산출한다([drawEraserCursorContent] 참조 — 레이어의 [dpi] 파라미터
 *   가 아니다).
 * @param modifier Compose [Modifier] (호출자 EditorCanvas 가 [Modifier.fillMaxSize] 등으로 layout
 *   결정).
 *
 * @see HandwritingViewModel.liveStroke
 * @see HandwritingViewModel.eraserCursor
 * @see BrushPathBuilder
 * @see StrokePathGenerator
 * @see com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer
 * @see com.starpiece.docunote.presentation.compose.screens.layers.CursorLayer
 * @see com.starpiece.docunote.presentation.compose.screens.EditorCanvas
 */
@Composable
fun InkPreviewLayer(
    handwritingViewModel: HandwritingViewModel,
    document: Document,
    inputCoordinateResolver: InputCoordinateResolver,
    dpi: Float,
    penConfig: PenConfig,
    positionCalculator: PositionCalculator,
    modifier: Modifier = Modifier
) {
    // Step 1 — liveStroke / eraserCursor StateFlow 구독 (Compose collectAsStateWithLifecycle —
    //   Activity stop 시 자동 unsubscribe, 메모리 누수 방지). 레이어 내부 구독 — per-point 갱신이
    //   EditorCanvas 재구성을 유발하지 않는다(120Hz 예산 방어). 두 상태는 수명이 독립(ERASER
    //   는 liveStroke 를 갱신하지 않는다).
    val liveStroke by handwritingViewModel.liveStroke.collectAsStateWithLifecycle()
    val eraserCursor by handwritingViewModel.eraserCursor.collectAsStateWithLifecycle()

    // Step 2 — defensive guards (타입 강제). 두 항을 독립적으로 owner 원점 해석한다 —
    //   한 항의 owner 가 미해결이어도 다른 항은 자기 조건만으로 그려진다. remember key 가 각
    //   상태 수명 중 불변(ownerPageId)이라 point 갱신마다 재해석하지 않는다. 원점은 페이지 배열 축마다
    //   다르므로(주축 누적 · 교차축 중심축 정렬) 축도 key 다.
    val strokeOwnerId = liveStroke?.ownerPageId
    val strokeOwnerPageOriginContentPx = if (strokeOwnerId != null) {
        remember(strokeOwnerId, document, dpi, inputCoordinateResolver.axis) {
            inputCoordinateResolver.pageOriginContentPx(document, strokeOwnerId, dpi)
        }
    } else {
        null
    }
    // owner page 사각형(px) — live 프리뷰가 owner page 밖으로 나간 잉크를 잘라내는 clip 대상.
    //   page-local 사각형이라 축과 무관하다 — key(ownerId, document, dpi)로 stroke 당 1회만 산출한다.
    //   산출점은 committed clip 과 공유하는 toMediaRectF — owner page 가 document 에 없으면 null(그 프레임 skip).
    val strokeOwnerClipPx = if (strokeOwnerId != null) {
        remember(strokeOwnerId, document, dpi) {
            resolveOwnerPageClipPx(document, strokeOwnerId, dpi)
        }
    } else {
        null
    }

    val cursorOwnerId = eraserCursor?.ownerPageId
    val cursorOwnerPageOriginContentPx = if (cursorOwnerId != null) {
        remember(cursorOwnerId, document, dpi, inputCoordinateResolver.axis) {
            inputCoordinateResolver.pageOriginContentPx(document, cursorOwnerId, dpi)
        }
    } else {
        null
    }

    // 그려야 할 항([drawableStroke] / [drawableCursor])이 하나도 없으면(상태 null 이거나 owner
    //   원점 미해결) Canvas 노드 자체를 구성하지 않는다 — fallback 없이 skip, 프리뷰는
    //   매 프레임 재평가되므로 자기 회복적. 중첩 `?.let` 으로 non-null Pair 를 산출해 `!!` 없이도
    //   각 항의 타입을 확정한다.
    val drawableStroke: Triple<LiveStrokeState, PointPx, RectF>? =
        liveStroke?.let { stroke ->
            strokeOwnerPageOriginContentPx?.let { origin ->
                strokeOwnerClipPx?.let { clip -> Triple(stroke, origin, clip) }
            }
        }
    val drawableCursor: Pair<EraserCursorState, PointPx>? =
        eraserCursor?.let { cursor -> cursorOwnerPageOriginContentPx?.let { origin -> cursor to origin } }
    if (drawableStroke == null && drawableCursor == null) return

    // Step 3 — reusable Path / Paint / StrokePathGenerator 인스턴스.
    //   매 frame 신규 산출 + GC 압력 최소화 — `remember` 로 Composable 수명 동안 보존. PEN 계열과
    //   ERASER 커서는 동시에 존재하지 않는 별개 조작이나, 같은 reusablePaint 를 순차 재사용해도
    //   안전하다 — 두 draw 본체가 매 호출 in-place 로 스타일을 재설정한다.
    val reusablePath = remember { android.graphics.Path() }
    val reusablePaint = remember { android.graphics.Paint().apply { isAntiAlias = true } }
    val strokePathGenerator = remember(dpi) { StrokePathGenerator(dpi) }

    // Step 4 — Compose Canvas → 실 draw 본체([drawInkPreviewContent] / [drawEraserCursorContent]) 위임.
    Canvas(modifier = modifier.fillMaxSize()) {
        drawIntoCanvas { composeCanvas ->
            val nativeCanvas = composeCanvas.nativeCanvas
            drawableStroke?.let { (stroke, ownerPageOriginContentPx, ownerPageClipPx) ->
                // 진행 중 획이 있을 때만 구간을 연다 — 프레임 측정이 이 횟수로 펜 획이 실제로 들어왔는지 가린다
                trace(TraceSectionNames.INK_PREVIEW) {
                    drawInkPreviewContent(
                        canvas = nativeCanvas,
                        liveStroke = stroke,
                        ownerPageOriginContentPx = ownerPageOriginContentPx,
                        ownerPageClipPx = ownerPageClipPx,
                        penConfig = penConfig,
                        strokePathGenerator = strokePathGenerator,
                        reusablePath = reusablePath,
                        reusablePaint = reusablePaint,
                        dpi = dpi
                    )
                }
            }
            drawableCursor?.let { (cursor, ownerPageOriginContentPx) ->
                drawEraserCursorContent(
                    canvas = nativeCanvas,
                    eraserCursor = cursor,
                    ownerPageOriginContentPx = ownerPageOriginContentPx,
                    positionCalculator = positionCalculator,
                    reusablePaint = reusablePaint
                )
            }
        }
    }
}

/**
 * [InkPreviewLayer] 의 실 draw 본체 — PEN / PRESSURE_PEN / HIGHLIGHTER 진행 중 stroke 를
 * owner 원점 주입으로 그린다. 렌더 정합 가드가 recording [android.graphics.Canvas] 로 직접
 * 구동한다(replica 아님).
 *
 * [BrushPathBuilder.buildPath] / [BrushPathBuilder.configureLivePaint] 는 ERASER 에 대해 각각
 * `null` / `false` 를 반환하는 defensive 가드를 이미 보유한다 — [liveStroke] 는
 * [HandwritingViewModel.startLiveStroke] 로만 생성되고 ERASER path 는 그 API 를 호출하지 않으므로
 * (mutation 0 정합) 본 함수는 실질적으로 PEN 계열 penType 으로만 호출된다.
 *
 * @param canvas draw 대상 native [android.graphics.Canvas].
 * @param liveStroke 진행 중 stroke 상태(owner + point list) — page 밖(음수 포함) 좌표를 허용한다.
 * @param ownerPageOriginContentPx [liveStroke] 의 owner page 원점(content pixel, X·Y) — 호출자
 *   ([InkPreviewLayer]) 가 owner 미해결 시 이 함수 자체를 호출하지 않는다(fallback 대입 경로 없음).
 * @param ownerPageClipPx [liveStroke] 의 owner page 사각형(pixel) — owner page 밖으로 나간 잉크를
 *   잘라낸다. committed clip([com.starpiece.docunote.presentation.rendering.DefaultPageRenderer])과
 *   같은 [com.starpiece.docunote.presentation.layout.toMediaRectF] 산출점을 공유한다. 호출자가
 *   [ownerPageOriginContentPx] 와 같은 조건(owner page 발견)에서만 이 함수를 호출한다.
 * @param penConfig 시각화 분기 SSoT.
 * @param strokePathGenerator Path 산출기.
 * @param reusablePath in-place reset + reconfigure 되는 재사용 [android.graphics.Path].
 * @param reusablePaint in-place reset + reconfigure 되는 재사용 [android.graphics.Paint].
 * @param dpi content pixel ↔ EMU 변환 dpi.
 */
internal fun drawInkPreviewContent(
    canvas: android.graphics.Canvas,
    liveStroke: LiveStrokeState,
    ownerPageOriginContentPx: PointPx,
    ownerPageClipPx: RectF,
    penConfig: PenConfig,
    strokePathGenerator: StrokePathGenerator,
    reusablePath: android.graphics.Path,
    reusablePaint: android.graphics.Paint,
    dpi: Float
) {
    // Step 1 — 진행 중 점 목록(page-local 절대 EMU)을 그대로 점 열로 — element · 원본 키 · LOD 를 만들지 않는다.
    val livePoints = StrokePoints.ofAbsolute(liveStroke.points)

    // Step 2 — Path 산출 (helper 활용 — 영구 획과 같은 경로 생성기).
    //   - PEN / HIGHLIGHTER → generateCenterPath (Catmull-Rom)
    //   - PRESSURE_PEN → generateOutlinePath (variable-width outline)
    //   - ERASER → null (본 함수 도달 0 — mutation 0 정합, KDoc 참조).
    val path = BrushPathBuilder.buildPath(
        points = livePoints,
        penType = penConfig.penType,
        baseWidth = penConfig.baseWidth,
        strokePathGenerator = strokePathGenerator,
        reusePath = reusablePath
    ) ?: return

    // Step 3 — Paint 설정 (helper 활용 — configureLivePaint, ROUND/ROUND).
    val drawPathRequired = BrushPathBuilder.configureLivePaint(
        paint = reusablePaint,
        penConfig = penConfig,
        dpi = dpi
    )
    if (!drawPathRequired) return

    // Step 4 — owner 원점 주입 + owner page 사각형 clip + drawPath.
    //   page 원점(ownerPageOriginContentPx) 은 canvas.translate 로 적용 — page-local pixel →
    //   content space pixel 변환. translate 뒤 ownerPageClipPx 로 clip 해 owner page 밖으로 나간
    //   구간을 잘라낸다(그리는 동안·committed 동일 — owner page 밖 좌표는 stroke 에 그대로 남지만
    //   표시만 잘린다). 단일 Path drawPath — segment 분리 0.
    canvas.save()
    canvas.translate(ownerPageOriginContentPx.x, ownerPageOriginContentPx.y)
    canvas.clipRect(ownerPageClipPx)
    canvas.drawPath(path, reusablePaint)
    canvas.restore()
}

/**
 * [InkPreviewLayer] 의 ERASER 커서 실 draw 본체 — 실제 히트 반경(EMU)을 그대로 소비해 시각 원과
 * 실제 지워지는 범위가 동일 값으로 성립하게 한다(SSoT — 산식 이중화 0). 렌더 정합 가드가 recording
 * [android.graphics.Canvas] 로 직접 구동한다(replica 아님).
 *
 * # dpi 권위
 *
 * **원 자체(중심 오프셋 + 반경)** 는 [positionCalculator] 한 권위만 소비한다 — 중심은
 * [PositionCalculator.documentToScreenPixel] 로 산출한 content-space pixel 이고, 반경은
 * [com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel] 에 그 인스턴스의
 * [PositionCalculator.getDPI] 를 넣어 산출한다([InkPreviewLayer] 의 `dpi` 레이어 파라미터가
 * 아니다). 중심·반경이 서로 다른 dpi 권위를 쓰면 "커서 원 = 실제 지워지는 범위" 라는 취지가
 * 조용히 깨지기 때문이다.
 *
 * 최종 좌표에 가산되는 [ownerPageOriginContentPx] 는 그와 별개로 호출자
 * ([InkPreviewLayer] → [InputCoordinateResolver.pageOriginContentPx])가 레이어 `dpi` 파라미터로
 * 산출한 값이다. 두 권위는 구성상 일치한다 — 레이어 `dpi` 는
 * `DpiConstants.densityToDpi(LocalDensity.current.density)` 이고
 * [PositionCalculator.getDPI] 는 같은 함수에 `resources.displayMetrics.density` 를 넣은 값이라
 * 같은 화면 density 에서 유래한다. 즉 원의 형태는 단일 권위로 봉인되고, 원점만 프리뷰
 * 공통 산출원을 따른다.
 *
 * @param canvas draw 대상 native [android.graphics.Canvas].
 * @param eraserCursor 진행 중 ERASER drag 의 owner + 중심(page-local EMU) + 히트 반경(EMU).
 * @param ownerPageOriginContentPx [eraserCursor] 의 owner page 원점(content pixel, X·Y) — 호출자
 *   ([InkPreviewLayer]) 가 owner 미해결 시 이 함수 자체를 호출하지 않는다(fallback 대입 경로 없음).
 * @param positionCalculator 중심 변환([PositionCalculator.documentToScreenPixel]) + dpi 권위
 *   ([PositionCalculator.getDPI]) SSoT.
 * @param reusablePaint in-place reset + reconfigure 되는 재사용 [android.graphics.Paint]
 *   ([EraserCursorDefaults] 3항 소비).
 */
internal fun drawEraserCursorContent(
    canvas: android.graphics.Canvas,
    eraserCursor: EraserCursorState,
    ownerPageOriginContentPx: PointPx,
    positionCalculator: PositionCalculator,
    reusablePaint: android.graphics.Paint
) {
    val centerPx = positionCalculator.documentToScreenPixel(eraserCursor.center.x, eraserCursor.center.y)
    val radiusPx = CoordinateSystem.emuToPixel(eraserCursor.radiusEmu, positionCalculator.getDPI())

    reusablePaint.reset()
    reusablePaint.isAntiAlias = true
    reusablePaint.style = android.graphics.Paint.Style.STROKE
    reusablePaint.strokeWidth = EraserCursorDefaults.OUTLINE_STROKE_WIDTH_PX
    reusablePaint.color = EraserCursorDefaults.COLOR.toArgb()
    reusablePaint.alpha = (EraserCursorDefaults.ALPHA * MAX_ALPHA_255).toInt()

    canvas.drawCircle(
        centerPx.x + ownerPageOriginContentPx.x,
        centerPx.y + ownerPageOriginContentPx.y,
        radiusPx,
        reusablePaint
    )
}

/**
 * [ownerId] page 의 page-local 사각형(EMU `[0,W]×[0,H]`)을 [dpi] 로 pixel 변환한 clip 대상.
 *
 * [com.starpiece.docunote.presentation.rendering.DefaultPageRenderer] 의 committed clip 과 같은
 * [com.starpiece.docunote.presentation.layout.toMediaRectF] 산출점을 같은 dpi 인자로 소비한다 —
 * live 프리뷰와 committed 표시가 같은 px 공간에서 잘린다. [ownerId] page 가 [document] 에 없으면
 * `null`(호출자가 그 프레임의 프리뷰를 skip — 기본 사각형 fallback 없음).
 *
 * @param document owner page 조회 대상.
 * @param ownerId 조회할 owner [PageId].
 * @param dpi 매체 DPI ([InkPreviewLayer] 의 `dpi` 파라미터와 동일 SSoT).
 * @return owner page 사각형(pixel) 또는 `null`.
 */
internal fun resolveOwnerPageClipPx(document: Document, ownerId: PageId, dpi: Float): RectF? =
    document.findPage(ownerId)?.pageSettings?.pageSize?.toRectEMU()?.toMediaRectF(dpi)

/** [android.graphics.Paint.alpha] 정수 범위 상한 (0~255) — [EraserCursorDefaults.ALPHA] 비율 변환 계수. */
private const val MAX_ALPHA_255 = 255
