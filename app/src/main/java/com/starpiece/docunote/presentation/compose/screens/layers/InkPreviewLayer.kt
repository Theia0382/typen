package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.presentation.rendering.PageViewport

/**
 * 손글씨 live preview 시각화 Layer Composable (DOCUNOTE-158 Iteration 5 Stage 5 — D_ITER5-3 = A +
 * UDQ_ITER5-6 = A SRP 분리).
 *
 * # 책임 (Iteration 5 Stage 5 — live preview 시각화)
 *
 * [com.starpiece.docunote.presentation.input.InputMode.HandwritingInput] 활성 시
 * [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 Box 안 (Canvas 와
 * sibling, [InkInputLayer] 와 sibling) 에 placement 되어 다음을 책임진다:
 *
 * 1. **liveStrokePoints StateFlow 구독** ([HandwritingViewModel.liveStrokePoints]) — Compose
 *    [collectAsStateWithLifecycle] 로 사용자 펜 입력 중 누적되는
 *    [com.starpiece.docunote.domain.handwriting.model.StrokePoint] List 를 매 emission frame
 *    리렌더링 source 로 활용.
 * 2. **page-local EMU → content space pixel 변환** — 누적 point 의 (x, y) 를
 *    [CoordinateSystem.emuToPixel] 로 px 변환 + 본 stroke 가 그려지는 [PageViewport.pageTopContentPx]
 *    누적. [InkInputLayer] 가 page-local EMU 좌표를 누적하므로 본 Layer 도 동일 page-local 좌표
 *    공간 정합 + content space pixel 변환 (R6 정합 — [com.starpiece.docunote.presentation.compose.screens.layers.CursorLayer]
 *    의 변환 정책과 sibling).
 * 3. **drawLine 시각화** (KISS 정합 — UDQ_ITER5-6 = A 영역) — 누적 point i ↔ i+1 사이를
 *    [androidx.compose.foundation.Canvas] + [androidx.compose.ui.graphics.drawscope.DrawScope.drawLine]
 *    로 단순 vertex line 으로 그린다. [com.starpiece.docunote.presentation.rendering.StrokePathConverter]
 *    의 Catmull-Rom Spline / variable-width outline 정합 시각화는 후속 영역 — 본 Stage 5 영역
 *    범위 외 (Stage 5 Acceptance Criteria — "단순 drawLine 시각화 (KISS) — 사용자 시각 피드백만 보장").
 *
 * # SRP 분리 (UDQ_ITER5-6 = A)
 *
 * Iteration 4 Stage 3 의 [InkInputLayer] 는 *입력* (pointer event 추적 + AddOverlay dispatch)
 * 만 책임진다 — 시각화는 책임 0. Iteration 5 Stage 5 에서 시각화 책임은 본 [InkPreviewLayer]
 * 가 전담:
 *
 * - **InkInputLayer** (Iteration 4 Stage 3 산출, Iteration 5 Stage 5 silent failure 로깅 보강):
 *   pointer event 추적 + [HandwritingViewModel.startLiveStroke] / continueLiveStroke /
 *   endLiveStroke / cancelLiveStroke dispatch.
 * - **InkPreviewLayer (본 Composable)**: [HandwritingViewModel.liveStrokePoints] 구독 +
 *   page-local EMU → content space pixel 변환 + drawLine 시각화.
 *
 * 두 Layer 는 EditorCanvas 의 Box 안 sibling 으로 placement 되며, [HandwritingViewModel] 의
 * 단일 [HandwritingViewModel.liveStrokePoints] StateFlow 가 두 Layer 간 데이터 흐름의 SSoT 다
 * (InkInputLayer 가 mutate, InkPreviewLayer 가 collect — Compose unidirectional data flow 정합).
 *
 * # liveStrokePoints API 정합 (UDQ_STAGE5-1)
 *
 * Stage 5 Planning 의 권장 API (`updateLiveStrokePoints` / `clearLiveStrokePoints`) 는 기존
 * [HandwritingViewModel] 의 4 메서드 (`startLiveStroke` / `continueLiveStroke` / `endLiveStroke` /
 * `cancelLiveStroke`) 가 의미적으로 동일한 본문을 이미 제공하므로 (KISS + DRY 정합) 별도 API
 * 추가 미수행. 본 Layer 는 [HandwritingViewModel.liveStrokePoints] StateFlow 만 collect.
 *
 * # 좌표 변환 path (R3 정합 — Stage 4 CursorLayer 와 sibling)
 *
 * 본 Layer 는 EditorCanvas 의 Box 안 (안 Canvas 의 graphicsLayer 미적용 영역) 에 sibling 으로
 * placement 된다 — Stage 1 의 [androidx.compose.ui.graphics.graphicsLayer] 가 안 Canvas 에만
 * 적용되어 본 Layer 의 native 좌표는 unzoomed content space 정합. Iteration 6+ 에서 visual
 * zoom 합성이 본 Layer 까지 확장되면 graphicsLayer / 좌표 변환 path 가 추가될 예정.
 *
 * # 시각화 정책 (D_ITER5-3 = A — KISS)
 *
 * | 측면 | 정책 | 비고 |
 * |------|------|------|
 * | path | i ↔ i+1 vertex line | KISS — 후속 Catmull-Rom 보간 영역 |
 * | strokeWidth | [PenConfig.default] baseWidth (pt → px 변환) | UDQ_ITER5-7 = B 보류 정합 (default 고정) |
 * | color | [Color.Black] | UDQ_ITER5-7 = B 보류 정합 (default 고정) |
 * | culling | [PageViewport] 기반 (targetPageId 의 viewport 안 page 식별) | viewport 외 stroke 는 표시 0 |
 *
 * # 도메인 명명 — `InkPreviewLayer`
 *
 * 약식 식별자 (`IPL`, `PreviewLayer`) 사용 금지. sibling [InkInputLayer] (입력) 와
 * [com.starpiece.docunote.presentation.rendering.StrokeRenderer] (영구 stroke 렌더링 — Page
 * overlays 의 [com.starpiece.docunote.domain.document.model.StrokeElement] 를 안 Canvas 에서
 * 그림) 와 책임 명확히 분리:
 *
 * - **InkInputLayer**: 손글씨 *입력* (pointer event 추적).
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
 * 4. point list 의 size 가 < 1 (방어적, isEmpty 의 sibling 가드).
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
 * @param dpi content space pixel ↔ EMU 변환의 dpi (Editor 매체 — `LocalDensity.current.density
 *   * 160f`). EditorCanvas 가 caller 로서 동일 dpi 를 cascading (RenderMediaContext.dpi 와 SSoT
 *   정합).
 * @param modifier Compose [Modifier] (호출자 EditorCanvas 가 [Modifier.fillMaxSize] 등으로 layout
 *   결정).
 *
 * @see HandwritingViewModel.liveStrokePoints
 * @see InkInputLayer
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

    // Step 3 — penConfig default 고정 (UDQ_ITER5-7 = B 보류 정합 — KISS + YAGNI).
    //   Toolbar 의 onPenConfigChanged 결선 (Iteration 6+) 에서 HandwritingViewModel.penConfig
    //   StateFlow 가 도입되면 본 Layer 의 인자로 격상 예정.
    val penConfig = remember { PenConfig.default() }

    // Step 4 — strokeWidth (pt → px 변환). PenConfig.baseWidth 는 typography point 단위.
    //   1 pt = 1/72 inch → px = pt * (dpi / 72f). 일반적인 stylus baseWidth 2.0pt @ dpi 320 →
    //   2.0 * (320/72) ≈ 8.9 px → 화면 시각 정합.
    val strokeWidthPx = penConfig.baseWidth * (dpi / POINTS_PER_INCH)

    // Step 5 — Compose Canvas + drawLine 으로 i ↔ i+1 vertex line 시각화 (KISS 정합).
    //   page-local EMU → content space pixel 변환 (R6 정합 — pageTopContentPx 누적).
    //   본 변환 path 는 InkInputLayer 의 contentPixelToPageLocalEMU 의 inverse 와 의미적 sibling.
    Canvas(modifier = modifier.fillMaxSize()) {
        val pageTopContentPx = pageViewport.pageTopContentPx

        // Step 5-1 — page-local EMU 좌표 list 를 content space pixel Offset list 로 변환.
        val pathPx = liveStrokePoints.map { point ->
            val px = CoordinateSystem.emuToPixel(point.x, dpi)
            val py = CoordinateSystem.emuToPixel(point.y, dpi) + pageTopContentPx
            Offset(px, py)
        }

        // Step 5-2 — pathPx 의 i ↔ i+1 vertex line 시각화 (Catmull-Rom Spline 미적용 — 후속 영역).
        if (pathPx.size > 1) {
            for (i in 0 until pathPx.size - 1) {
                drawLine(
                    color = Color.Black,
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

/**
 * Typography points per inch — pt ↔ px 변환의 SSoT 상수.
 * 1 pt = 1/72 inch (PostScript 표준).
 */
private const val POINTS_PER_INCH: Float = 72f
