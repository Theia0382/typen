package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.StrokePathGenerator

/**
 * 손글씨 live preview 시각화 Layer Composable.
 *
 * penConfig 는 caller 가 명시적으로 전달하며 default 값을 두지 않는다. ERASER 시각화를
 * 포함하고, segment drawLine for-loop 대신 [BrushPathBuilder] + drawIntoCanvas →
 * nativeCanvas.drawPath 경로로 stroke 를 렌더한다.
 *
 * # 책임
 *
 * [com.starpiece.docunote.presentation.input.InputMode.HandwritingInput] 활성 시
 * [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 Box 안 (Canvas 와
 * sibling, [com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer] 와
 * sibling) 에 placement 되어 다음을 책임진다:
 *
 * 1. **liveStrokePoints StateFlow 구독** ([HandwritingViewModel.liveStrokePoints]) — Compose
 *    [collectAsStateWithLifecycle] 로 사용자 펜 입력 중 누적되는
 *    [com.starpiece.docunote.domain.handwriting.model.StrokePoint] List 를 매 emission frame
 *    리렌더링 source 로 활용.
 * 2. **page-local EMU → content space pixel 변환** —
 *    [BrushPathBuilder.buildPath] 의 [StrokePathGenerator] 활용 path 가 page-local EMU →
 *    page-local pixel 변환을 담당 ([com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel]
 *    SSoT — PEN/PRESSURE_PEN/HIGHLIGHTER 분기). ERASER 분기는
 *    [PositionCalculator.documentToScreenPixel] 위임.
 *    본 Layer 는 page Y offset 만 [PageViewport.pageTopContentPx] 로 적용 (nativeCanvas.translate).
 * 3. **PenType 분기 시각화**:
 *    - **PEN / HIGHLIGHTER** → [StrokePathGenerator.generateCenterPath] (Catmull-Rom 보간) +
 *      [android.graphics.Paint.Style.STROKE] + [android.graphics.Paint.Cap.ROUND] +
 *      [android.graphics.Paint.Join.ROUND].
 *    - **PRESSURE_PEN** → [StrokePathGenerator.generateOutlinePath] (variable-width outline path —
 *      필압 반영) + [android.graphics.Paint.Style.FILL] (path 안 width 인코딩).
 *    - **ERASER** → drawCircle cursor (`baseWidth / 2f * density` 반지름 +
 *      [EraserCursorDefaults] SSoT 활용).
 *
 * # stroke path 렌더 본문
 *
 * segment 별 `drawLine` for-loop + 고정 width + Butt cap 대신 다음 path 를 사용한다:
 *
 * 1. [BrushPathBuilder.buildLiveStrokeElement] — `liveStrokePoints` + [PenConfig] → 임시
 *    [com.starpiece.docunote.domain.document.model.StrokeElement] 산출 (매 frame 신규 산출, KISS).
 * 2. [BrushPathBuilder.buildPath] — [StrokePathGenerator] (Catmull-Rom 보간 / variable-width
 *    outline) 활용 — [reusablePath] in-place reset + reconfigure (GC 압력 최소화).
 * 3. [BrushPathBuilder.configureLivePaint] —
 *    Paint pool ([reusablePaint]) in-place reset + reconfigure ([android.graphics.Paint.Style]
 *    + cap/join + strokeWidth + alpha).
 * 4. drawIntoCanvas → composeCanvas.[nativeCanvas].[android.graphics.Canvas.drawPath] —
 *    [android.graphics.Path] / [android.graphics.Paint] 직접 활용 (Compose Path / Paint 변환
 *    비용 0).
 *
 * 본 path 는 [com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer.render]
 * (영구 stroke) 와 동일 helper 를 활용하므로 영구 ↔ 실시간 시각 동등성이 자동 보장된다.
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
 * - **InkPreviewLayer (본 Composable)**: [HandwritingViewModel.liveStrokePoints] 구독 +
 *   [BrushPathBuilder] 활용 path / paint 산출 + drawIntoCanvas → nativeCanvas.drawPath.
 *
 * 두 Layer 는 EditorCanvas 의 Box 안 sibling 으로 placement 되며, [HandwritingViewModel] 의
 * 단일 [HandwritingViewModel.liveStrokePoints] StateFlow 가 두 Layer 간 데이터 흐름의 SSoT 다
 * (EditorInputLayer 가 mutate, InkPreviewLayer 가 collect — Compose unidirectional data flow 정합).
 *
 * # 좌표 변환 path
 *
 * | 좌표 | 변환 path | SSoT |
 * |------|-----------|------|
 * | page-local EMU ([com.starpiece.docunote.domain.handwriting.model.StrokePoint]) | [StrokePathGenerator.generateOutlinePath] / [StrokePathGenerator.generateCenterPath] 안 [com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel] (PEN/HIGHLIGHTER/PRESSURE_PEN 분기) / [PositionCalculator.documentToScreenPixel] (ERASER 분기) | [com.starpiece.docunote.domain.layout.CoordinateSystem] SSoT (간접 — PositionCalculator 위임 path 단일화) |
 * | page-local pixel ([android.graphics.Path] 안) | nativeCanvas.translate(0f, [PageViewport.pageTopContentPx]) | [PageViewport.pageTopContentPx] SSoT |
 * | content space pixel ([android.graphics.Canvas.drawPath] 적용) | 결과 좌표 = pageTopContentPx + page-local pixel | [PageViewport.pageTopContentPx] SSoT |
 *
 * # 시각화 정책
 *
 * | 측면 | 정책 | SSoT |
 * |------|------|------|
 * | path (PEN / HIGHLIGHTER) | [StrokePathGenerator.generateCenterPath] (Catmull-Rom 보간 — 부드러운 곡선) | DeterministicBrush SSoT |
 * | path (PRESSURE_PEN) | [StrokePathGenerator.generateOutlinePath] (variable-width outline path — 필압 반영) | DeterministicBrush SSoT |
 * | path (ERASER) | drawCircle cursor (last point) | configureLivePaint |
 * | Paint Style (PEN / HIGHLIGHTER) | [android.graphics.Paint.Style.STROKE] | configureLivePaint |
 * | Paint Style (PRESSURE_PEN) | [android.graphics.Paint.Style.FILL] (path 안 width 인코딩) | configureLivePaint |
 * | strokeCap / strokeJoin (PEN / HIGHLIGHTER) | [android.graphics.Paint.Cap.ROUND] / [android.graphics.Paint.Join.ROUND] | configureLivePaint |
 * | strokeWidth (PEN / HIGHLIGHTER) | [com.starpiece.docunote.domain.handwriting.brush.DeterministicBrush.calculateWidth]`(profile, baseWidth, pressure=0f)` → [com.starpiece.docunote.domain.layout.CoordinateSystem.pointToPixel] | configureLivePaint |
 * | radius (ERASER) | `penConfig.baseWidth / 2f * density` | EraserCursorDefaults SSoT |
 * | color (PEN / PRESSURE_PEN / HIGHLIGHTER) | [PenConfig.color] | configureLivePaint |
 * | alpha (PEN / PRESSURE_PEN / HIGHLIGHTER) | `profile.alpha` (DeterministicBrush SSoT) | configureLivePaint |
 * | color (ERASER) | [EraserCursorDefaults.COLOR] + [EraserCursorDefaults.ALPHA] | EraserCursorDefaults SSoT (DRY) |
 * | outline (ERASER) | [Stroke] (`width = EraserCursorDefaults.OUTLINE_STROKE_WIDTH_PX`) | EraserCursorDefaults SSoT (DRY) |
 * | density source | [LocalDensity.current.density] (Compose 표준) | LocalDensity SSoT |
 * | culling | [PageViewport] 기반 (targetPageId 의 viewport 안 page 식별) | viewport 외 stroke 는 표시 0 |
 *
 * # 도메인 명명 — `InkPreviewLayer`
 *
 * 약식 식별자 (`IPL`, `PreviewLayer`) 사용 금지. sibling
 * [com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer] (입력) 와
 * [com.starpiece.docunote.presentation.rendering.StrokeRenderer] (영구 stroke 렌더링 — Page
 * overlays 의 [com.starpiece.docunote.domain.document.model.StrokeElement] 를 안 Canvas 에서
 * 그림) 와 책임 명확히 분리:
 *
 * - **EditorInputLayer**: 손글씨 *입력* (pointer event 추적).
 * - **InkPreviewLayer (본 Composable)**: 손글씨 *진행 중 시각화* (live stroke preview).
 * - **StrokeRenderer / HandwritingRenderer**: 손글씨 *영구 stroke 렌더링* (Page.overlays 의
 *   StrokeElement 를 안 Canvas 에서 그림).
 *
 * # 진입 가드 (defensive)
 *
 * 본 Layer 는 다음 케이스에서 표시 0 (return early):
 * 1. [HandwritingViewModel.liveStrokePoints] 가 빈 List (사용자 입력 없음).
 * 2. [targetPageId] 가 null (cursor.pageId 미해결 — InkInputLayer 의 silent failure 와 sibling).
 * 3. [pageViewports] 안에 [targetPageId] 와 일치하는 [PageViewport] 미존재 (stroke 가 viewport
 *    외 page 에 누적 — page culling 정합).
 *
 * @param handwritingViewModel [HandwritingViewModel] 인스턴스 ([com.starpiece.docunote.presentation.compose.screens.EditorCanvas]
 *   의 명시 인자). 본 Layer 는 [HandwritingViewModel.liveStrokePoints]
 *   StateFlow 만 collect (mutation 0).
 * @param pageViewports 현재 가시 영역 안 [PageViewport] list ([com.starpiece.docunote.presentation.rendering.ViewportCalculator.getPageViewports]
 *   결과). [targetPageId] 와 매칭되는 [PageViewport] 의 [PageViewport.pageTopContentPx] 가
 *   page-local pixel → content space pixel 변환의 Y offset SSoT.
 * @param targetPageId stroke 가 누적되는 page 의 [PageId] (사용자 보통 cursor.pageId 와 일치).
 *   InkInputLayer 의 endLiveStroke 의 targetPageId 와 의미적 sibling — 양쪽이 동일 page 를
 *   가리키도록 EditorCanvas 호출 site 가 cursor.pageId 를 cascading.
 * @param penConfig 현재 [PenConfig] — default 를 두지 않으며 caller 가 명시적으로 전달한다
 *   ([BrushPathBuilder.buildLiveStrokeElement] / [BrushPathBuilder.configureLivePaint] 의 인자
 *   SSoT). 본 Layer 는 [PenConfig.penType] 으로 시각화 분기 (PEN / PRESSURE_PEN / HIGHLIGHTER →
 *   [BrushPathBuilder] 활용 + nativeCanvas.drawPath, ERASER → drawCircle cursor) + [PenConfig.color]
 *   / [PenConfig.baseWidth] 활용. EditorCanvas 의
 *   `penConfig` rememberSaveable hoist chain 에서 cascading 된다 ([com.starpiece.docunote.presentation.compose.screens.EditorCanvas]
 *   의 InkPreviewLayer 호출 site). default ([PenConfig.default]) 가 폐기되어 caller 는 반드시
 *   penConfig 를 명시 cascading 해야 한다 — sibling [com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer]
 *   의 penConfig 시그니처 정책과 정합 (caller 명시 강제 → 시그니처 의도
 *   명확화 + 잠재 fallback 회귀 방지).
 * @param dpi content space pixel ↔ EMU 변환의 dpi (Editor 매체 —
 *   `DpiConstants.densityToDpi(LocalDensity.current.density)`). EditorCanvas 가 caller 로서 동일 dpi 를 cascading (RenderMediaContext.dpi 와 SSoT
 *   정합). [StrokePathGenerator] 의 dpi 인자 SSoT 정합 + ERASER cursor
 *   radius 산출 정합 (`baseWidth / 2f * density` 등식 보존 — 정합).
 * @param positionCalculator [PositionCalculator] 인스턴스. ERASER 분기의 last point page-local
 *   EMU 를 content space pixel 로 변환할 때 `documentToScreenPixel(lastPoint.x, lastPoint.y)`
 *   위임의 SSoT 다. EditorCanvas 가 [com.starpiece.docunote.di.EditorDependencies.positionCalculator]
 *   를 caller 로 cascading 한다. PEN/PRESSURE_PEN/HIGHLIGHTER 분기는 [StrokePathGenerator] 가
 *   변환을 담당하므로 본 인자는 ERASER 분기 전용으로 활용한다.
 * @param modifier Compose [Modifier] (호출자 EditorCanvas 가 [Modifier.fillMaxSize] 등으로 layout
 *   결정).
 *
 * @see HandwritingViewModel.liveStrokePoints
 * @see BrushPathBuilder
 * @see StrokePathGenerator
 * @see com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer
 * @see EraserCursorDefaults
 * @see PageViewport
 * @see com.starpiece.docunote.presentation.compose.screens.layers.CursorLayer
 * @see com.starpiece.docunote.presentation.compose.screens.EditorCanvas
 */
@Composable
fun InkPreviewLayer(
    handwritingViewModel: HandwritingViewModel,
    pageViewports: List<PageViewport>,
    targetPageId: PageId?,
    dpi: Float,
    penConfig: PenConfig,
    positionCalculator: PositionCalculator,
    modifier: Modifier = Modifier
) {
    // Step 1 — liveStrokePoints StateFlow 구독 (Compose collectAsStateWithLifecycle —
    //   Activity stop 시 자동 unsubscribe, 메모리 누수 방지).
    val liveStrokePoints by handwritingViewModel.liveStrokePoints.collectAsStateWithLifecycle()

    // Step 2 — defensive guards (KISS 정합 — early return).
    //   2-1. liveStrokePoints 빈 List (사용자 입력 없음 / endLiveStroke 직후 reset).
    if (liveStrokePoints.isEmpty()) return
    //   2-2. targetPageId null (cursor.pageId 미해결 — InkInputLayer 의 silent failure sibling).
    if (targetPageId == null) return
    //   2-3. pageViewports 안에 targetPageId 매칭 PageViewport 미존재 (stroke 가 viewport 외 page).
    val pageViewport = pageViewports.firstOrNull { it.page.id == targetPageId } ?: return

    // Step 3 — Compose density.
    //    `baseWidth / 2f * density` 등식으로 ERASER cursor 반지름을 산출한다.
    val density = LocalDensity.current.density

    // Step 4 — reusable Path / Paint / StrokePathGenerator 인스턴스.
    //   매 frame 신규 산출 + GC 압력 최소화 — `remember` 로 Composable 수명 동안 보존.
    //
    //   - reusablePath: BrushPathBuilder.buildPath 의 reusePath 인자 (in-place reset + reconfigure).
    //      onHandwritingMove 의 `reusablePath.reset()` 와 동일 패턴.
    //   - reusablePaint: BrushPathBuilder.configureLivePaint 의 paint 인자 (in-place reset + reconfigure).
    //   - strokePathGenerator: dpi 의존 — `remember(dpi)` 로 dpi 변동 시 신규 산출 (Editor 매체에서
    //     dpi 변동 0 이지만 향후 multi-window resize 등 대응).
    val reusablePath = remember { android.graphics.Path() }
    val reusablePaint = remember { android.graphics.Paint().apply { isAntiAlias = true } }
    val strokePathGenerator = remember(dpi) { StrokePathGenerator(dpi) }

    // Step 5 — Compose Canvas + PenType 분기 시각화.
    Canvas(modifier = modifier.fillMaxSize()) {
        val pageTopContentPx = pageViewport.pageTopContentPx

        when (penConfig.penType) {
            PenType.ERASER -> {
                // ERASER cursor 시각화.
                //   사용자 stylus / finger 의 마지막 position 만 drawCircle 로 표시.
                //   radius = baseWidth / 2f * density.
                //
                //   본 ERASER 분기는 Path 산출 0 (drawCircle cursor).
                //
                //     positionCalculator.documentToScreenPixel(lastPoint.x, lastPoint.y) 위임 —
                //     SSoT 단일화 + DIP 강화. 내부적으로 PositionCalculatorImpl 가
                //     CoordinateSystem.emuToPixel 을 호출한다.
                //     pageTopContentPx 누적은 호출자 (본 Layer) 의 책임이다.
                val lastPoint = liveStrokePoints.last()
                // StrokePoint.x/y (Long EMU) → documentToScreenPixel(Long, Long) 직접 정합 —
                // narrow conversion 0.
                val pointPx = positionCalculator.documentToScreenPixel(lastPoint.x, lastPoint.y)
                val cursorPx = Offset(
                    x = pointPx.x,
                    y = pointPx.y + pageTopContentPx
                )
                val eraserRadiusPx = penConfig.baseWidth / 2f * density
                drawCircle(
                    color = EraserCursorDefaults.COLOR.copy(alpha = EraserCursorDefaults.ALPHA),
                    radius = eraserRadiusPx,
                    center = cursorPx,
                    style = Stroke(width = EraserCursorDefaults.OUTLINE_STROKE_WIDTH_PX)
                )
            }

            PenType.PEN, PenType.PRESSURE_PEN, PenType.HIGHLIGHTER -> {
                // segment 별 drawLine for-loop + 고정 width + Butt cap 대신
                //   [BrushPathBuilder] path 를 사용한다:
                //
                //   Step 5-1. 임시 StrokeElement 산출 (매 frame 신규).
                val liveStrokeElement = BrushPathBuilder.buildLiveStrokeElement(
                    points = liveStrokePoints,
                    penType = penConfig.penType,
                    color = penConfig.color,
                    baseWidth = penConfig.baseWidth
                )

                //   Step 5-2. Path 산출 (helper 활용 — DRY).
                //     - PEN / HIGHLIGHTER → generateCenterPath (Catmull-Rom)
                //     - PRESSURE_PEN → generateOutlinePath (variable-width outline)
                val path = BrushPathBuilder.buildPath(
                    strokeElement = liveStrokeElement,
                    strokePathGenerator = strokePathGenerator,
                    reusePath = reusablePath
                ) ?: return@Canvas  // ERASER 케이스는 위에서 분기 처리, 본 분기 도달 0.

                //   Step 5-3. Paint 설정 (helper 활용 — configureLivePaint, ROUND/ROUND).
                val drawPathRequired = BrushPathBuilder.configureLivePaint(
                    paint = reusablePaint,
                    penConfig = penConfig,
                    dpi = dpi
                )
                if (!drawPathRequired) return@Canvas  // ERASER 케이스, 본 분기 도달 0.

                //   Step 5-4. drawIntoCanvas → composeCanvas.nativeCanvas.drawPath.
                //     - drawIntoCanvas 의 lambda 안 composeCanvas.nativeCanvas 로 android.graphics.Canvas
                //       획득 → drawPath(android.graphics.Path, android.graphics.Paint) 직접 호출.
                //     - page Y offset (pageTopContentPx) 은 nativeCanvas.translate 로 적용 —
                //       page-local pixel → content space pixel 변환.
                //     - 단일 Path drawPath — segment 분리 0 (for-loop drawLine 폐기).
                drawIntoCanvas { composeCanvas ->
                    val nativeCanvas = composeCanvas.nativeCanvas
                    nativeCanvas.save()
                    nativeCanvas.translate(0f, pageTopContentPx)
                    nativeCanvas.drawPath(path, reusablePaint)
                    nativeCanvas.restore()
                }
            }
        }
    }
}
