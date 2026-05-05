package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.presentation.rendering.PageViewport

/**
 * 손글씨 live preview 시각화 Layer Composable (DOCUNOTE-158 Iteration 5 Stage 5 — D_ITER5-3 = A +
 * UDQ_ITER5-6 = A SRP 분리 / Iteration 10 Stage X — D_ITER10-1 = A 시그니처 격상 + hardcoded
 * 폐기 + ERASER 시각화 + const 활용 / Iteration 10 Stage Y — UDQ_STAGE_X-1 정합 — penConfig
 * default 제거 + caller 명시 강제).
 *
 * # 책임 (Iteration 5 Stage 5 — live preview 시각화 / Iteration 10 Stage X — penConfig 정합)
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
 * 2. **page-local EMU → content space pixel 변환** — 누적 point 의 (x, y) 를
 *    [CoordinateSystem.emuToPixel] 로 px 변환 + 본 stroke 가 그려지는 [PageViewport.pageTopContentPx]
 *    누적. [com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer] (Iter 9
 *    Stage 1 산출) 의 InkInputLayer 영역이 page-local EMU 좌표를 누적하므로 본 Layer 도 동일
 *    page-local 좌표 공간 정합 + content space pixel 변환 (R6 정합 —
 *    [com.starpiece.docunote.presentation.compose.screens.layers.CursorLayer] 의 변환 정책과
 *    sibling).
 * 3. **PenType 분기 시각화** (Iteration 10 Stage X — D_ITER10-2 = A + UDQ_ITER10-1 = B + UDQ_ITER10-3 = A):
 *    - PEN / PRESSURE_PEN / HIGHLIGHTER → drawLine + Color + alpha (KISS — 단순 drawLine,
 *      후속 Catmull-Rom Spline / variable-width outline 영역은 Iter 12+ 영역).
 *    - ERASER → drawCircle cursor (Pre-144 InkLayer.kt:91 정합 — `baseWidth / 2f * density`
 *      반지름 + [EraserCursorDefaults] SSoT 활용).
 *
 * # SRP 분리 (UDQ_ITER5-6 = A)
 *
 * Iteration 4 Stage 3 의 InkInputLayer (Iter 9 Stage 1 에서 [EditorInputLayer] 안 흡수) 는
 * *입력* (pointer event 추적 + AddOverlay dispatch) 만 책임진다 — 시각화는 책임 0. Iteration 5
 * Stage 5 에서 시각화 책임은 본 [InkPreviewLayer] 가 전담:
 *
 * - **EditorInputLayer** (Iter 9 Stage 1 산출 — InkInputLayer + TapToMoveCursorLayer 통합):
 *   pointer event 추적 + [HandwritingViewModel.startLiveStroke] / continueLiveStroke /
 *   endLiveStroke / cancelLiveStroke dispatch.
 * - **InkPreviewLayer (본 Composable)**: [HandwritingViewModel.liveStrokePoints] 구독 +
 *   page-local EMU → content space pixel 변환 + PenType 분기 시각화.
 *
 * 두 Layer 는 EditorCanvas 의 Box 안 sibling 으로 placement 되며, [HandwritingViewModel] 의
 * 단일 [HandwritingViewModel.liveStrokePoints] StateFlow 가 두 Layer 간 데이터 흐름의 SSoT 다
 * (EditorInputLayer 가 mutate, InkPreviewLayer 가 collect — Compose unidirectional data flow 정합).
 *
 * # 좌표 변환 path (R3 정합 — Stage 4 CursorLayer 와 sibling)
 *
 * 본 Layer 는 EditorCanvas 의 Box 안 (안 Canvas 의 graphicsLayer 미적용 영역) 에 sibling 으로
 * placement 된다 — Stage 1 의 [androidx.compose.ui.graphics.graphicsLayer] 가 안 Canvas 에만
 * 적용되어 본 Layer 의 native 좌표는 unzoomed content space 정합. Iteration 6+ 에서 visual
 * zoom 합성이 본 Layer 까지 확장되면 graphicsLayer / 좌표 변환 path 가 추가될 예정.
 *
 * # 시각화 정책 (D_ITER10-1 = A + D_ITER10-2 = A + UDQ_ITER10-1 = B + UDQ_ITER10-2 = A +
 *   UDQ_ITER10-3 = A + UDQ_ITER10-8 = A + UDQ_ITER10-9 = B + UDQ_ITER10-10 = A + UDQ_ITER10-14 = B)
 *
 * | 측면 | 정책 | SSoT |
 * |------|------|------|
 * | path (PEN / PRESSURE_PEN / HIGHLIGHTER) | i ↔ i+1 vertex drawLine | KISS — Catmull-Rom 보간 영역은 Iter 12+ |
 * | path (ERASER) | drawCircle cursor (last point) | Pre-144 InkLayer.kt:91 정합 |
 * | strokeWidth (drawLine) | `penConfig.baseWidth * density` | DOCUNOTE-146 Stage 7 정합 (`density` 직접) |
 * | strokeWidth (POINTS → px 정합 검증) | `points * (dpi / POINTS_PER_INCH) = points * density` | [CoordinateSystem.POINTS_PER_INCH] SSoT — `dpi/160 ≡ density` 등식 |
 * | radius (ERASER) | `penConfig.baseWidth / 2f * density` | Pre-144 InkLayer.kt:88 정합 |
 * | color (drawLine) | `Color(penConfig.color).copy(alpha = penConfig.alphaFloat())` | UDQ_ITER10-2 = A + UDQ_ITER10-8 = A |
 * | color (ERASER) | [EraserCursorDefaults.COLOR] + [EraserCursorDefaults.ALPHA] | Pre-144 정합 + DRY/SSoT |
 * | outline (ERASER) | [Stroke] (`width = EraserCursorDefaults.OUTLINE_STROKE_WIDTH_PX`) | Pre-144 정합 + DRY/SSoT |
 * | strokeCap / strokeJoin | drawLine default (Butt / Miter) | UDQ_ITER10-10 = A (KISS) |
 * | density source | [LocalDensity.current.density] (Compose 표준) | UDQ_ITER10-14 = B (DOCUNOTE-146 정합) |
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
 * - **EditorInputLayer**: 손글씨 *입력* (pointer event 추적 — Iter 9 Stage 1 산출).
 * - **InkPreviewLayer (본 Composable)**: 손글씨 *진행 중 시각화* (live stroke preview).
 * - **StrokeRenderer**: 손글씨 *영구 stroke 렌더링* (Page.overlays 의 StrokeElement 를 안 Canvas
 *   에서 그림).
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
 *   의 명시 인자 — Iteration 4 Stage 3 산출). 본 Layer 는 [HandwritingViewModel.liveStrokePoints]
 *   StateFlow 만 collect (mutation 0).
 * @param pageViewports 현재 가시 영역 안 [PageViewport] list ([com.starpiece.docunote.presentation.rendering.ViewportManager.getPageViewports]
 *   결과). [targetPageId] 와 매칭되는 [PageViewport] 의 [PageViewport.pageTopContentPx] 가
 *   page-local EMU → content space pixel 변환의 Y offset SSoT.
 * @param targetPageId stroke 가 누적되는 page 의 [PageId] (사용자 보통 cursor.pageId 와 일치).
 *   InkInputLayer 의 endLiveStroke 의 targetPageId 와 의미적 sibling — 양쪽이 동일 page 를
 *   가리키도록 EditorCanvas 호출 site 가 cursor.pageId 를 cascading.
 * @param penConfig 현재 [PenConfig] (DOCUNOTE-158 Iteration 10 Stage X — D_ITER10-1 = A 신규
 *   인자 / Stage Y — UDQ_STAGE_X-1 정합 — default 제거 + caller 명시 강제). 본 Layer 는
 *   [PenConfig.penType] 으로 시각화 분기 (PEN / PRESSURE_PEN / HIGHLIGHTER → drawLine, ERASER →
 *   drawCircle cursor) + [PenConfig.color] / [PenConfig.alphaFloat] / [PenConfig.baseWidth] 활용.
 *   EditorCanvas (Iteration 7 Stage 4 산출 — D_ITER7-3 = A) 의 `penConfig` rememberSaveable
 *   hoist chain 에서 cascading 된다 ([com.starpiece.docunote.presentation.compose.screens.EditorCanvas]
 *   의 InkPreviewLayer 호출 site — Stage Y 영역에서 명시 cascading 적용). 본 Stage Y 영역에서
 *   default ([PenConfig.default]) 가 폐기되어 caller 는 반드시 penConfig 를 명시 cascading
 *   해야 한다 — sibling [com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer]
 *   (Iter 9 Stage 1 산출) 의 penConfig 시그니처 정책과 정합 (caller 명시 강제 → 시그니처 의도
 *   명확화 + 잠재 fallback 회귀 방지).
 * @param dpi content space pixel ↔ EMU 변환의 dpi (Editor 매체 — `LocalDensity.current.density
 *   * 160f`). EditorCanvas 가 caller 로서 동일 dpi 를 cascading (RenderMediaContext.dpi 와 SSoT
 *   정합).
 * @param modifier Compose [Modifier] (호출자 EditorCanvas 가 [Modifier.fillMaxSize] 등으로 layout
 *   결정).
 *
 * @see HandwritingViewModel.liveStrokePoints
 * @see com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer
 * @see EraserCursorDefaults
 * @see PenConfig.alphaFloat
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

    // Step 3 — Compose density (DOCUNOTE-146 Stage 7 SSoT 정합 — UDQ_ITER10-14 = B).
    //   Pre-144 InkLayer.kt:88 의 `baseWidth / 2f * density` 등식 정합 회복 path.
    //   `dpi / 160f` 또는 `dpi / DpiConstants.DEFAULT_DENSITY_DPI` 우회 표현 폐기 (Code Review
    //   차단 정합 — DOCUNOTE-146 Stage 7 산출).
    val density = LocalDensity.current.density

    // Step 4 — Compose Canvas + PenType 분기 시각화 (D_ITER10-2 = A — Single Root Cause = Single
    //   Fix 정합).
    //   page-local EMU → content space pixel 변환 (R6 정합 — pageTopContentPx 누적).
    //   본 변환 path 는 InkInputLayer 의 contentPixelToPageLocalEMU 의 inverse 와 의미적 sibling.
    Canvas(modifier = modifier.fillMaxSize()) {
        val pageTopContentPx = pageViewport.pageTopContentPx

        // Step 4-1 — page-local EMU 좌표 list 를 content space pixel Offset list 로 변환.
        val pathPx = liveStrokePoints.map { point ->
            val px = CoordinateSystem.emuToPixel(point.x, dpi)
            val py = CoordinateSystem.emuToPixel(point.y, dpi) + pageTopContentPx
            Offset(px, py)
        }

        // Step 4-2 — PenType 분기 시각화 (UDQ_ITER10-1 = B + UDQ_ITER10-3 = A 정합).
        when (penConfig.penType) {
            PenType.ERASER -> {
                // ERASER cursor 시각화 (Pre-144 InkLayer.kt:88~91 정합 + EraserCursorDefaults
                //   SSoT 활용 — UDQ_ITER10-3 = A + UDQ_ITER10-10 = A).
                //   사용자 stylus / finger 의 마지막 position 만 drawCircle 로 표시 — 사용자
                //   "cursor 같은 시각 피드백" 의도 정합.
                //   radius = baseWidth / 2f * density (Pre-144 정합 — `dpi / 160f` 우회 폐기).
                val cursorPx = pathPx.last()
                val eraserRadiusPx = penConfig.baseWidth / 2f * density
                drawCircle(
                    color = EraserCursorDefaults.COLOR.copy(alpha = EraserCursorDefaults.ALPHA),
                    radius = eraserRadiusPx,
                    center = cursorPx,
                    style = Stroke(width = EraserCursorDefaults.OUTLINE_STROKE_WIDTH_PX)
                )
            }

            PenType.PEN, PenType.PRESSURE_PEN, PenType.HIGHLIGHTER -> {
                // 일반 stroke 시각화 (UDQ_ITER10-1 = B + UDQ_ITER10-2 = A + UDQ_ITER10-8 = A
                //   + UDQ_ITER10-9 = B + UDQ_ITER10-10 = A 정합).
                //   - color: ARGB Int → Compose Color + Float alpha (PenConfig.alphaFloat() 도메인
                //     캡슐화 활용 — UDQ_ITER10-2 = A + UDQ_ITER10-8 = A 정합).
                //   - strokeWidthPx: Points → px 변환. CoordinateSystem.POINTS_PER_INCH SSoT
                //     활용 — `points * (dpi / POINTS_PER_INCH) ≡ points * density` (DOCUNOTE-146
                //     Stage 7 등식 정합) — UDQ_ITER10-9 = B + UDQ_ITER10-14 = B 정합.
                //     `private const POINTS_PER_INCH = 72f` (Iter 5 Stage 5 산출 SSoT 위반)
                //     폐기 + `CoordinateSystem.POINTS_PER_INCH` 활용 path.
                //   - HIGHLIGHTER 의 반투명 (alpha 128) 은 PenConfig.alpha SSoT 자동 활용 (DRY) —
                //     UDQ_ITER10-2 = A 정합.
                //   - PRESSURE_PEN 의 variable-width 보간은 본 Iter 10 영역 외 (Iter 12+) —
                //     UDQ_ITER10-4 = C 정합 (단순 drawLine + 고정 width baseWidth).
                //   - strokeCap / strokeJoin default (Butt / Miter) — UDQ_ITER10-10 = A KISS.
                val strokeColor = Color(penConfig.color).copy(alpha = penConfig.alphaFloat())
                val strokeWidthPx = penConfig.baseWidth * (dpi / CoordinateSystem.POINTS_PER_INCH)

                if (pathPx.size > 1) {
                    for (i in 0 until pathPx.size - 1) {
                        drawLine(
                            color = strokeColor,
                            start = pathPx[i],
                            end = pathPx[i + 1],
                            strokeWidth = strokeWidthPx
                        )
                    }
                }
                // pathPx.size == 1 (단일 down event 직후 — drawLine source/dest 동일 시 가시성 0,
                //   skip). pathPx.size == 0 은 Step 2-1 에서 차단 (defensive).
            }
        }
    }
}
