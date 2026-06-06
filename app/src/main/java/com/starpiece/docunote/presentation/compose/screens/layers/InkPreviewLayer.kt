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
 * 손글씨 live preview 시각화 Layer Composable (  — +
 * SRP 분리 /  Stage X — 시그니처 격상 + hardcoded
 * 폐기 + ERASER 시각화 + const 활용 /  Stage Y — UDQ_STAGE_X-1 정합 — penConfig
 * default 제거 + caller 명시 강제 / ** —  정합 회복** —
 * + + + + +
 * — segment drawLine for-loop 폐기 + [BrushPathBuilder] 활용 + drawIntoCanvas
 * → nativeCanvas.drawPath).
 *
 * # 책임 ( —  InkLayer.kt §부록 A.2 정합 회복)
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
 *    SSoT — PEN/PRESSURE_PEN/HIGHLIGHTER 분기,  영역 분류 B 보존). ERASER 분기는
 *    [PositionCalculator.documentToScreenPixel] 위임 (   분류 D 정합).
 *    본 Layer 는 page Y offset 만 [PageViewport.pageTopContentPx] 로 적용 (nativeCanvas.translate).
 *     /  좌표 변환 산출 보존.
 * 3. **PenType 분기 시각화** ( — + —
 *     InkLayer / configureLivePaint 정합 회복):
 *    - **PEN / HIGHLIGHTER** → [StrokePathGenerator.generateCenterPath] (Catmull-Rom 보간) +
 *      [android.graphics.Paint.Style.STROKE] + [android.graphics.Paint.Cap.ROUND] +
 *      [android.graphics.Paint.Join.ROUND] (—  정합).
 *    - **PRESSURE_PEN** → [StrokePathGenerator.generateOutlinePath] (variable-width outline path —
 *      필압 반영) + [android.graphics.Paint.Style.FILL] (path 안 width 인코딩).
 *    - **ERASER** → drawCircle cursor ( InkLayer.kt:91 정합 — `baseWidth / 2f * density`
 *      반지름 + [EraserCursorDefaults] SSoT 활용).  Stage X /  산출 보존
 *      (정합).
 *
 * #  —  정합 회복 본문 (+ )
 *
 *  Stage X /  산출의 segment 별 `drawLine` for-loop + 고정 width + Butt cap 본문은
 * **폐기**.  InkLayer.kt §부록 A.2 정합 회복 path:
 *
 * 1. [BrushPathBuilder.buildLiveStrokeElement] — `liveStrokePoints` + [PenConfig] → 임시
 *    [com.starpiece.docunote.domain.document.model.StrokeElement] 산출 (— 매
 *    frame 신규 산출, KISS).
 * 2. [BrushPathBuilder.buildPath] — [StrokePathGenerator] (Catmull-Rom 보간 / variable-width
 *    outline) 활용 — [reusablePath] in-place reset + reconfigure (GC 압력 최소화).
 * 3. [BrushPathBuilder.configureLivePaint] —  [configureLivePaint](file://...) §부록 B.4 정합
 *    — Paint pool ([reusablePaint]) in-place reset + reconfigure ([android.graphics.Paint.Style]
 *    + cap/join + strokeWidth + alpha).
 * 4. drawIntoCanvas → composeCanvas.[nativeCanvas].[android.graphics.Canvas.drawPath] —
 *    InkLayer.kt §부록 A.2 정합 (). [android.graphics.Path] / [android.graphics.Paint]
 *    직접 활용 — Compose Path / Paint 변환 비용 0.
 *
 * 본 회복 path 는 [com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer.render]
 * ( — 영구 stroke) 와 동일 helper 활용 — 영구 ↔ 실시간 시각 동등성 자동 보장
 * (+ 정합).
 *
 * # SRP 분리 (— 보존)
 *
 *  의 InkInputLayer ( 에서 [EditorInputLayer] 안 흡수) 는
 * *입력* (pointer event 추적 + AddOverlay dispatch) 만 책임진다 — 시각화는 책임 0.
 *  에서 시각화 책임은 본 [InkPreviewLayer] 가 전담:
 *
 * - **EditorInputLayer** ( 산출 — InkInputLayer + TapToMoveCursorLayer 통합):
 *   pointer event 추적 + [HandwritingViewModel.startLiveStroke] / continueLiveStroke /
 *   endLiveStroke / cancelLiveStroke dispatch.
 * - **InkPreviewLayer (본 Composable)**: [HandwritingViewModel.liveStrokePoints] 구독 +
 *   [BrushPathBuilder] 활용 path / paint 산출 + drawIntoCanvas → nativeCanvas.drawPath.
 *
 * 두 Layer 는 EditorCanvas 의 Box 안 sibling 으로 placement 되며, [HandwritingViewModel] 의
 * 단일 [HandwritingViewModel.liveStrokePoints] StateFlow 가 두 Layer 간 데이터 흐름의 SSoT 다
 * (EditorInputLayer 가 mutate, InkPreviewLayer 가 collect — Compose unidirectional data flow 정합).
 *
 * # 좌표 변환 path ( —  /  산출 보존 +  정합)
 *
 * | 좌표 | 변환 path | SSoT |
 * |------|-----------|------|
 * | page-local EMU ([com.starpiece.docunote.domain.handwriting.model.StrokePoint]) | [StrokePathGenerator.generateOutlinePath] / [StrokePathGenerator.generateCenterPath] 안 [com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel] (PEN/HIGHLIGHTER/PRESSURE_PEN 분기 —  영역 분류 B 보존) / [PositionCalculator.documentToScreenPixel] (ERASER 분기 —    분류 D 정합) | [com.starpiece.docunote.domain.layout.CoordinateSystem] SSoT (간접 — PositionCalculator 위임 path 단일화) |
 * | page-local pixel ([android.graphics.Path] 안) | nativeCanvas.translate(0f, [PageViewport.pageTopContentPx]) | [PageViewport.pageTopContentPx] SSoT |
 * | content space pixel ([android.graphics.Canvas.drawPath] 적용) | 결과 좌표 = pageTopContentPx + page-local pixel |  /  산출 보존 |
 *
 * # 시각화 정책 ( — + + +
 *   + + —  정합)
 *
 * | 측면 | 정책 | SSoT |
 * |------|------|------|
 * | path (PEN / HIGHLIGHTER) | [StrokePathGenerator.generateCenterPath] (Catmull-Rom 보간 — 부드러운 곡선) |  InkLayer / DeterministicBrush SSoT |
 * | path (PRESSURE_PEN) | [StrokePathGenerator.generateOutlinePath] (variable-width outline path — 필압 반영) |  InkLayer / DeterministicBrush SSoT |
 * | path (ERASER) | drawCircle cursor (last point) |  InkLayer.kt:91 정합 |
 * | Paint Style (PEN / HIGHLIGHTER) | [android.graphics.Paint.Style.STROKE] |  configureLivePaint §B.4 |
 * | Paint Style (PRESSURE_PEN) | [android.graphics.Paint.Style.FILL] (path 안 width 인코딩) |  configureLivePaint §B.4 |
 * | strokeCap / strokeJoin (PEN / HIGHLIGHTER) | [android.graphics.Paint.Cap.ROUND] / [android.graphics.Paint.Join.ROUND] (—  정합) |  configureLivePaint §B.4 |
 * | strokeWidth (PEN / HIGHLIGHTER) | [com.starpiece.docunote.domain.handwriting.brush.DeterministicBrush.calculateWidth]`(profile, baseWidth, pressure=0f)` → [com.starpiece.docunote.domain.layout.CoordinateSystem.pointToPixel] |  configureLivePaint §B.4 |
 * | radius (ERASER) | `penConfig.baseWidth / 2f * density` |  InkLayer.kt:88 정합 |
 * | color (PEN / PRESSURE_PEN / HIGHLIGHTER) | [PenConfig.color] |  configureLivePaint §B.4 |
 * | alpha (PEN / PRESSURE_PEN / HIGHLIGHTER) | `profile.alpha` (DeterministicBrush SSoT) |  configureLivePaint §B.4 —  의 [PenConfig.alphaFloat] 활용 path 폐기 |
 * | color (ERASER) | [EraserCursorDefaults.COLOR] + [EraserCursorDefaults.ALPHA] |  정합 + DRY/SSoT |
 * | outline (ERASER) | [Stroke] (`width = EraserCursorDefaults.OUTLINE_STROKE_WIDTH_PX`) |  정합 + DRY/SSoT |
 * | density source | [LocalDensity.current.density] (Compose 표준) | ( 정합) |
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
 * - **EditorInputLayer**: 손글씨 *입력* (pointer event 추적 —  산출).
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
 *   의 명시 인자 —  산출). 본 Layer 는 [HandwritingViewModel.liveStrokePoints]
 *   StateFlow 만 collect (mutation 0).
 * @param pageViewports 현재 가시 영역 안 [PageViewport] list ([com.starpiece.docunote.presentation.rendering.ViewportCalculator.getPageViewports]
 *   결과). [targetPageId] 와 매칭되는 [PageViewport] 의 [PageViewport.pageTopContentPx] 가
 *   page-local pixel → content space pixel 변환의 Y offset SSoT.
 * @param targetPageId stroke 가 누적되는 page 의 [PageId] (사용자 보통 cursor.pageId 와 일치).
 *   InkInputLayer 의 endLiveStroke 의 targetPageId 와 의미적 sibling — 양쪽이 동일 page 를
 *   가리키도록 EditorCanvas 호출 site 가 cursor.pageId 를 cascading.
 * @param penConfig 현재 [PenConfig] (  Stage X — 신규
 *   인자 / Stage Y — UDQ_STAGE_X-1 정합 — default 제거 + caller 명시 강제 / ****
 *   — [BrushPathBuilder.buildLiveStrokeElement] / [BrushPathBuilder.configureLivePaint] 의 인자
 *   SSoT). 본 Layer 는 [PenConfig.penType] 으로 시각화 분기 (PEN / PRESSURE_PEN / HIGHLIGHTER →
 *   [BrushPathBuilder] 활용 + nativeCanvas.drawPath, ERASER → drawCircle cursor) + [PenConfig.color]
 *   / [PenConfig.baseWidth] 활용. EditorCanvas ( 산출 — ) 의
 *   `penConfig` rememberSaveable hoist chain 에서 cascading 된다 ([com.starpiece.docunote.presentation.compose.screens.EditorCanvas]
 *   의 InkPreviewLayer 호출 site). default ([PenConfig.default]) 가 폐기되어 caller 는 반드시
 *   penConfig 를 명시 cascading 해야 한다 — sibling [com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer]
 *   ( 산출) 의 penConfig 시그니처 정책과 정합 (caller 명시 강제 → 시그니처 의도
 *   명확화 + 잠재 fallback 회귀 방지).
 * @param dpi content space pixel ↔ EMU 변환의 dpi (Editor 매체 —
 *   `DpiConstants.densityToDpi(LocalDensity.current.density)`). EditorCanvas 가 caller 로서 동일 dpi 를 cascading (RenderMediaContext.dpi 와 SSoT
 *   정합). 본  — [StrokePathGenerator] 의 dpi 인자 SSoT 정합 + ERASER cursor
 *   radius 산출 정합 (`baseWidth / 2f * density` 등식 보존 — 정합).
 * @param positionCalculator [PositionCalculator] 인스턴스 (  —  분류 D
 *   정합 신규 인자). ERASER 분기의 last point page-local EMU 를 content space pixel 로 변환할 때
 *   `documentToScreenPixel(lastPoint.x, lastPoint.y)` 위임의 SSoT — 기존 `CoordinateSystem.emuToPixel`
 *   직접 호출 폐기. EditorCanvas 가 [com.starpiece.docunote.di.EditorDependencies.positionCalculator]
 *   를 caller 로 cascading. PEN/PRESSURE_PEN/HIGHLIGHTER 분기는 [StrokePathGenerator] (
 *   영역 분류 B) 가 보존되므로 본 인자는 ERASER 분기 전용 활용.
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

    // Step 3 — Compose density (  SSoT 정합 — ).
    //    InkLayer.kt:88 의 `baseWidth / 2f * density` 등식 정합 보존 path (ERASER cursor).
    val density = LocalDensity.current.density

    // Step 4 — reusable Path / Paint / StrokePathGenerator 인스턴스 ( —
    //   매 frame 신규 산출 정합 + GC 압력 최소화 — `remember` 로 Composable 수명 동안 보존).
    //
    //   - reusablePath: BrushPathBuilder.buildPath 의 reusePath 인자 (in-place reset + reconfigure).
    //      EditorCanvas.kt:697-720 onHandwritingMove 의 `reusablePath.reset()` 정합.
    //   - reusablePaint: BrushPathBuilder.configureLivePaint 의 paint 인자 (in-place reset + reconfigure).
    //      configureLivePaint §부록 B.4 정합.
    //   - strokePathGenerator: dpi 의존 — `remember(dpi)` 로 dpi 변동 시 신규 산출 (Editor 매체에서
    //     dpi 변동 0 이지만 향후 multi-window resize 등 대응).
    val reusablePath = remember { android.graphics.Path() }
    val reusablePaint = remember { android.graphics.Paint().apply { isAntiAlias = true } }
    val strokePathGenerator = remember(dpi) { StrokePathGenerator(dpi) }

    // Step 5 — Compose Canvas + PenType 분기 시각화 ( —  정합 회복).
    Canvas(modifier = modifier.fillMaxSize()) {
        val pageTopContentPx = pageViewport.pageTopContentPx

        when (penConfig.penType) {
            PenType.ERASER -> {
                // ERASER cursor 시각화 (보존 —  Stage X /  산출 +
                //   + 정합).
                //   사용자 stylus / finger 의 마지막 position 만 drawCircle 로 표시.
                //   radius = baseWidth / 2f * density ( InkLayer.kt:88 정합).
                //
                //   본 ERASER 분기는  안 변경 0 — Path 산출 0
                //   (drawCircle cursor 영역).
                //
                //     —  분류 D 정합:
                //     positionCalculator.documentToScreenPixel(lastPoint.x, lastPoint.y) 위임 —
                //     기존 CoordinateSystem.emuToPixel × 2 직접 호출 (분류 D 잔재) 폐기.
                //     SSoT 단일화 + DIP 강화. 변환식 자체는 동일 (PositionCalculatorImpl
                //     내부가 CoordinateSystem.emuToPixel 호출) — 시각 결과 100% 동일.
                //     pageTopContentPx 누적은 호출자 (본 Layer) 의 책임 보존.
                val lastPoint = liveStrokePoints.last()
                // StrokePoint.x/y (Long EMU,    정합) →
                // documentToScreenPixel(Long, Long) (   정합) 직접 정합 —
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
                //  —  정합 회복 본문 (+ +
                //   + + + ).
                //
                //    Stage X /  산출의 segment 별 drawLine for-loop + 고정 width +
                //   Butt cap 본문은 폐기.  InkLayer.kt §부록 A.2 정합 회복:
                //
                //   Step 5-1. 임시 StrokeElement 산출 (— 매 frame 신규).
                val liveStrokeElement = BrushPathBuilder.buildLiveStrokeElement(
                    points = liveStrokePoints,
                    penType = penConfig.penType,
                    color = penConfig.color,
                    baseWidth = penConfig.baseWidth
                )

                //   Step 5-2. Path 산출 (helper 활용 — DRY +  정합).
                //     - PEN / HIGHLIGHTER → generateCenterPath (Catmull-Rom)
                //     - PRESSURE_PEN → generateOutlinePath (variable-width outline)
                val path = BrushPathBuilder.buildPath(
                    strokeElement = liveStrokeElement,
                    strokePathGenerator = strokePathGenerator,
                    reusePath = reusablePath
                ) ?: return@Canvas  // ERASER 케이스는 위에서 분기 처리, 본 분기 도달 0.

                //   Step 5-3. Paint 설정 (helper 활용 +  configureLivePaint
                //     §부록 B.4 정합 — ROUND/ROUND).
                val drawPathRequired = BrushPathBuilder.configureLivePaint(
                    paint = reusablePaint,
                    penConfig = penConfig,
                    dpi = dpi
                )
                if (!drawPathRequired) return@Canvas  // ERASER 케이스, 본 분기 도달 0.

                //   Step 5-4. drawIntoCanvas → composeCanvas.nativeCanvas.drawPath (
                //     —  InkLayer.kt §부록 A.2 정합).
                //     - drawIntoCanvas 의 lambda 안 composeCanvas.nativeCanvas 로 android.graphics.Canvas
                //       획득 → drawPath(android.graphics.Path, android.graphics.Paint) 직접 호출.
                //     - page Y offset (pageTopContentPx) 은 nativeCanvas.translate 로 적용 —
                //       page-local pixel → content space pixel 변환 ( 산출 보존).
                //     - 단일 Path drawPath — segment 분리 0 (/11 의 for-loop drawLine 폐기).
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
