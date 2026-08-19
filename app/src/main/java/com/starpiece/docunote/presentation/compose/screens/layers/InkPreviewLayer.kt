package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.application.viewmodel.LiveStrokeState
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.StrokePathGenerator

/**
 * 손글씨 live preview 시각화 Layer Composable.
 *
 * # 책임
 *
 * [com.starpiece.docunote.presentation.input.InputMode.HandwritingInput] 활성 시
 * [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 Box 안 (Canvas 와
 * sibling, [com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer] 와
 * sibling) 에 placement 되어 다음을 책임진다:
 *
 * 1. **[HandwritingViewModel.liveStroke] StateFlow 구독** — [collectAsStateWithLifecycle] 로
 *    진행 중 stroke 의 owner page(그린 밴드) + point list 원자 결합 상태([LiveStrokeState])를
 *    매 emission frame 리렌더링 source 로 활용.
 * 2. **owner pageTop 해석(레이어 내부, P6)** — [LiveStrokeState.ownerPageId] 를
 *    [InputCoordinateResolver.pageTopContentPx] 로 content pixel 세로 원점으로 해석한다.
 *    `remember(activeOwnerId, document, dpi)` 의 key 가 stroke 중 불변이라 point 갱신마다
 *    재해석하지 않는다(120Hz 예산 무접촉). 해석이 미결(owner page 가 document 에 없음, `null`)
 *    이면 **그 프레임 프리뷰를 skip** 한다 — 타입 강제(`?: return`, 0f fallback 경로 자체가
 *    없다). 산출원은
 *    [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 다른 owner pageTop
 *    항(선택 도형/이미지)과 동일한 [InputCoordinateResolver.pageTopContentPx] — SSoT 는 하나다.
 * 3. **page-local EMU → content space pixel 변환** —
 *    [BrushPathBuilder.buildPath] 의 [StrokePathGenerator] 활용 path 가 page-local EMU →
 *    page-local pixel 변환을 담당 ([com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel]
 *    SSoT). 본 Layer 는 owner pageTop 만 [android.graphics.Canvas.translate] 로 적용.
 * 4. **PenType 분기 시각화** ([drawInkPreviewContent] 위임):
 *    - **PEN / HIGHLIGHTER** → [StrokePathGenerator.generateCenterPath] (Catmull-Rom 보간) +
 *      [android.graphics.Paint.Style.STROKE] + [android.graphics.Paint.Cap.ROUND] +
 *      [android.graphics.Paint.Join.ROUND].
 *    - **PRESSURE_PEN** → [StrokePathGenerator.generateOutlinePath] (variable-width outline path —
 *      필압 반영) + [android.graphics.Paint.Style.FILL] (path 안 width 인코딩).
 *
 * ERASER 시각 커서는 [HandwritingViewModel.liveStroke] 를 갱신하지 않으므로 (mutation 0 정합,
 * [EditorInputLayer] 참조) 본 Layer 진입 가드에서 자연히 표시 0 — ERASER 시각화 처분은 별도
 * 축(도달 불가 상태 정합).
 *
 * # 실 draw 본체 추출 — [drawInkPreviewContent]
 *
 * @Composable 안 Compose `Canvas` DSL plumbing 과 순수 draw 로직을 분리한다(SRP) —
 * [ShapeLayer] 의 `drawShapeLayerContent` 와 동형. 렌더 정합 가드가 이 순수 함수를 recording
 * [android.graphics.Canvas] 로 직접 구동해 owner pageTop 주입을 검증한다(replica 아닌 실 draw
 * 경로).
 *
 * # SRP 분리
 *
 * InkInputLayer 는 [EditorInputLayer] 안에 흡수되어 *입력* (pointer event 추적 +
 * AddOverlay dispatch) 만 책임진다 — 시각화는 책임 0. 시각화 책임은 본 [InkPreviewLayer]
 * 가 전담한다:
 *
 * - **EditorInputLayer** (InkInputLayer + TapToMoveCursorLayer 통합):
 *   pointer event 추적 + [HandwritingViewModel.startLiveStroke] / continueLiveStroke /
 *   endLiveStroke / cancelLiveStroke dispatch.
 * - **InkPreviewLayer (본 Composable)**: [HandwritingViewModel.liveStroke] 구독 +
 *   owner pageTop 해석 + [BrushPathBuilder] 활용 path / paint 산출 + drawIntoCanvas →
 *   nativeCanvas.drawPath.
 *
 * 두 Layer 는 EditorCanvas 의 Box 안 sibling 으로 placement 되며, [HandwritingViewModel] 의
 * 단일 [HandwritingViewModel.liveStroke] StateFlow 가 두 Layer 간 데이터 흐름의 SSoT 다
 * (EditorInputLayer 가 mutate, InkPreviewLayer 가 collect — Compose unidirectional data flow 정합).
 *
 * # 좌표 변환 path
 *
 * | 좌표 | 변환 path | SSoT |
 * |------|-----------|------|
 * | page-local EMU ([com.starpiece.docunote.domain.handwriting.model.StrokePoint]) | [StrokePathGenerator.generateOutlinePath] / [StrokePathGenerator.generateCenterPath] 안 [com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel] | [com.starpiece.docunote.domain.layout.CoordinateSystem] SSoT |
 * | page-local pixel ([android.graphics.Path] 안) | nativeCanvas.translate(0f, ownerPageTopContentPx) | [InputCoordinateResolver.pageTopContentPx] SSoT |
 * | content space pixel ([android.graphics.Canvas.drawPath] 적용) | 결과 좌표 = ownerPageTopContentPx + page-local pixel | [InputCoordinateResolver.pageTopContentPx] SSoT |
 *
 * # 진입 가드 (defensive — 타입 강제, P3)
 *
 * 본 Layer 는 다음 케이스에서 표시 0 (return early):
 * 1. [HandwritingViewModel.liveStroke] 가 `null` (진행 중 stroke 없음).
 * 2. [InputCoordinateResolver.pageTopContentPx] 가 `null`(owner page 가 document 에 없음 — 병적
 *    일시 상태) 을 반환 — `0f` fallback 을 두지 않는다. 프리뷰는 매 프레임 재평가되므로 skip 은
 *    자기 회복적이다.
 *
 * @param handwritingViewModel [HandwritingViewModel] 인스턴스 ([com.starpiece.docunote.presentation.compose.screens.EditorCanvas]
 *   의 명시 인자). 본 Layer 는 [HandwritingViewModel.liveStroke] StateFlow 만 collect (mutation 0).
 * @param document owner pageTop 해석 대상 [Document] — [InputCoordinateResolver.pageTopContentPx]
 *   호출의 재료.
 * @param inputCoordinateResolver owner pageTop 해석 SSoT.
 *   [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 선택 도형/이미지 owner
 *   항과 동일 산출원.
 * @param dpi content space pixel ↔ EMU 변환의 dpi (Editor 매체 —
 *   `DpiConstants.densityToDpi(LocalDensity.current.density)`). [StrokePathGenerator] 의 dpi 인자
 *   SSoT 정합.
 * @param penConfig 현재 [PenConfig] — default 를 두지 않으며 caller 가 명시적으로 전달한다
 *   ([BrushPathBuilder.buildLiveStrokeElement] / [BrushPathBuilder.configureLivePaint] 의 인자
 *   SSoT).
 * @param positionCalculator [PositionCalculator] 인스턴스 — 본 Stage 시각화 본문에서는 미사용
 *   (ERASER 시각 커서 중심 변환용으로 시그니처만 보존).
 * @param modifier Compose [Modifier] (호출자 EditorCanvas 가 [Modifier.fillMaxSize] 등으로 layout
 *   결정).
 *
 * @see HandwritingViewModel.liveStroke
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
    // Step 1 — liveStroke StateFlow 구독 (Compose collectAsStateWithLifecycle —
    //   Activity stop 시 자동 unsubscribe, 메모리 누수 방지). 레이어 내부 구독 — per-point 갱신이
    //   EditorCanvas 재구성을 유발하지 않는다(120Hz 예산 방어, P6).
    val liveStroke by handwritingViewModel.liveStroke.collectAsStateWithLifecycle()

    // Step 2 — defensive guards (타입 강제 — P3).
    //   2-1. liveStroke null (진행 중 stroke 없음 / endLiveStroke 직후 reset).
    val activeOwnerId = liveStroke?.ownerPageId ?: return
    //   2-2. owner pageTop 미해결(null) — 0f fallback 없이 skip. remember key 가 stroke 중
    //        불변(ownerPageId)이라 point 갱신마다 재해석하지 않는다.
    val ownerPageTopContentPx = remember(activeOwnerId, document, dpi) {
        inputCoordinateResolver.pageTopContentPx(document, activeOwnerId, dpi)
    } ?: return

    // Step 3 — reusable Path / Paint / StrokePathGenerator 인스턴스.
    //   매 frame 신규 산출 + GC 압력 최소화 — `remember` 로 Composable 수명 동안 보존.
    val reusablePath = remember { android.graphics.Path() }
    val reusablePaint = remember { android.graphics.Paint().apply { isAntiAlias = true } }
    val strokePathGenerator = remember(dpi) { StrokePathGenerator(dpi) }

    // Step 4 — Compose Canvas → 실 draw 본체([drawInkPreviewContent]) 위임.
    Canvas(modifier = modifier.fillMaxSize()) {
        drawIntoCanvas { composeCanvas ->
            liveStroke?.let { stroke ->
                drawInkPreviewContent(
                    canvas = composeCanvas.nativeCanvas,
                    liveStroke = stroke,
                    ownerPageTopContentPx = ownerPageTopContentPx,
                    penConfig = penConfig,
                    strokePathGenerator = strokePathGenerator,
                    reusablePath = reusablePath,
                    reusablePaint = reusablePaint,
                    dpi = dpi
                )
            }
        }
    }
}

/**
 * [InkPreviewLayer] 의 실 draw 본체 — PEN / PRESSURE_PEN / HIGHLIGHTER 진행 중 stroke 를
 * owner pageTop 주입으로 그린다. 렌더 정합 가드가 recording [android.graphics.Canvas] 로 직접
 * 구동한다(replica 아님).
 *
 * [BrushPathBuilder.buildPath] / [BrushPathBuilder.configureLivePaint] 는 ERASER 에 대해 각각
 * `null` / `false` 를 반환하는 defensive 가드를 이미 보유한다 — [liveStroke] 는
 * [HandwritingViewModel.startLiveStroke] 로만 생성되고 ERASER path 는 그 API 를 호출하지 않으므로
 * (mutation 0 정합) 본 함수는 실질적으로 PEN 계열 penType 으로만 호출된다.
 *
 * @param canvas draw 대상 native [android.graphics.Canvas].
 * @param liveStroke 진행 중 stroke 상태(owner + point list).
 * @param ownerPageTopContentPx [liveStroke] 의 owner page pageTop(content pixel) — 호출자
 *   ([InkPreviewLayer]) 가 owner 미해결 시 이 함수 자체를 호출하지 않는다(P3 — 0f 대입 경로 없음).
 * @param penConfig 시각화 분기 SSoT.
 * @param strokePathGenerator Path 산출기.
 * @param reusablePath in-place reset + reconfigure 되는 재사용 [android.graphics.Path].
 * @param reusablePaint in-place reset + reconfigure 되는 재사용 [android.graphics.Paint].
 * @param dpi content pixel ↔ EMU 변환 dpi.
 */
internal fun drawInkPreviewContent(
    canvas: android.graphics.Canvas,
    liveStroke: LiveStrokeState,
    ownerPageTopContentPx: Float,
    penConfig: PenConfig,
    strokePathGenerator: StrokePathGenerator,
    reusablePath: android.graphics.Path,
    reusablePaint: android.graphics.Paint,
    dpi: Float
) {
    // Step 1 — 임시 StrokeElement 산출 (매 frame 신규).
    val liveStrokeElement = BrushPathBuilder.buildLiveStrokeElement(
        points = liveStroke.points,
        penType = penConfig.penType,
        color = penConfig.color,
        baseWidth = penConfig.baseWidth
    )

    // Step 2 — Path 산출 (helper 활용 — DRY).
    //   - PEN / HIGHLIGHTER → generateCenterPath (Catmull-Rom)
    //   - PRESSURE_PEN → generateOutlinePath (variable-width outline)
    //   - ERASER → null (본 함수 도달 0 — mutation 0 정합, KDoc 참조).
    val path = BrushPathBuilder.buildPath(
        strokeElement = liveStrokeElement,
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

    // Step 4 — owner pageTop 주입 + drawPath.
    //   page Y offset (ownerPageTopContentPx) 은 canvas.translate 로 적용 — page-local pixel →
    //   content space pixel 변환. 단일 Path drawPath — segment 분리 0.
    canvas.save()
    canvas.translate(0f, ownerPageTopContentPx)
    canvas.drawPath(path, reusablePaint)
    canvas.restore()
}
