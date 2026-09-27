package com.starpiece.docunote.presentation.rendering

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.starpiece.docunote.domain.document.findOwnerPageId
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.layout.ViewportPivot
import kotlin.math.max
import kotlin.math.min

/**
 * Viewport Manager
 *
 * Stateless viewport resolution / coordinate conversion utility for page-first document model.
 *
 * Responsibilities:
 * - Page-level viewport culling ([getPageViewports])
 * - Transform boundary constraint ([constrainTransform])
 * - Content-pixel to page-local EMU conversion ([contentPixelToPageLocalEMU])
 * - Content-pixel / page-local to content-global unzoomed EMU conversion
 *   ([contentPixelToContentGlobalEMU], [pageLocalToContentGlobalEMU])
 * - Cumulative content dimension computation ([computeCumulativeContentHeightPx],
 *   [computeCumulativeContentWidthPx])
 *
 * All public methods are stateless — they receive [Document], [TransformState], [IntSize], dpi
 * as parameters and return computed results without side effects. dpi 를 인자로 전파받아
 * 호출자 단일 dpi (SSoT) 를 따른다 (private dpi 필드 부재 — DPI SSoT 정합).
 *
 * @see RenderingPipeline
 * @see PageViewport
 * @see PageLocalHit
 * @see ViewportCalculator
 * @see InputCoordinateResolver
 */
class ViewportManagerImpl : ViewportCalculator, InputCoordinateResolver {

    // ==============================
    // Page-First Viewport Resolution
    // ==============================

    /**
     * 가시 영역 안 [Page][com.starpiece.docunote.domain.document.model.Page] 들을 산출한다.
     *
     * 본 메서드는 [Document.pages] 를 평탄 (flat) sequence 로 순회하며 cumulative top Y
     * (페이지 간 vertical advance) 를 누적한다. 각 Page 의 높이는
     * `pageSettings.pageSize.heightEmu / EMU_PER_INCH * dpi` 로 산출한다 (content pixel
     * 단위). viewport 화면 top / bottom edge 에 대응하는 content Y range 와 각 페이지의
     * cumulative content range 의 교차를 계산하여:
     *
     * 1. **viewport 외 page** -> 결과 list 미포함 (page-level culling).
     * 2. **viewport 안 page** -> [PageViewport] 생성 (page + pageOriginContentPx).
     *
     * viewport content range (center-pivot 정합): viewport 중앙 screen pivot
     * `Py = viewportSize.height / 2` 기준 forward `screenY = (c − offsetY)·scale + Py·(1 − scale)`
     * 의 inverse 로 화면 top edge (screenY = 0) / bottom edge (screenY = viewportH) 의 content Y
     * 를 산출한다:
     * ```
     * viewportTopContent    = offsetY − Py·(1 − scale)/scale
     * viewportBottomContent  = offsetY + (viewportH − Py·(1 − scale))/scale
     * ```
     * range 폭은 [TransformState.visibleSize] (= viewportSize.height / scale) 단일 산출점을 경유하여
     * zoom-aware (scale > 1 작아짐 — 확대 영역만
     * culling, scale < 1 커짐 — 축소 영역 모두 culling). scale = 1.0 시 pivot 항 0 → top = offsetY
     * 표준 range. center-pivot fit 진입 (offsetY 양수 + scale < 1) 에서도 화면에 보이는 첫 페이지
     * 상단을 정확히 포함한다.
     *
     * X 축 정책: culling 판정은 Y 축 밴드 교차만 사용한다 — 각 page 는 [forEachPageOrigin] 이
     * 산출하는 자기 원점 X(문서 최대 폭 중심축 정렬) 에서 자기 폭만큼 존재하므로, 가시 여부
     * 자체는 Y 밴드 교차만으로 결정되고 X 축 pivot 보정은 culling 에 불필요하다. 산출된
     * [PageViewport.pageOriginContentPx] 는 X·Y 를 함께 운반한다.
     *
     * @param document 렌더링 대상 [Document].
     * @param scrollOffsetY viewport 의 content space top Y (pixel). 호출자는
     *   [TransformState.offsetY] 를 직접 전달한다.
     * @param transformState 현재 transform 상태.
     * @param viewportSize viewport 의 pixel 크기 (Compose [IntSize]) — 0 이면 빈 list 반환.
     * @param dpi 매체 dpi (page dimension pixel 환산 + culling 정합 source).
     * @return 가시 영역 안 [PageViewport] list.
     *
     * @see PageViewport
     * @see RenderingPipeline.renderViewport
     */
    override fun getPageViewports(
        document: Document,
        scrollOffsetY: Float,
        transformState: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): List<PageViewport> {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) {
            return emptyList()
        }

        val clampedScale = transformState.scale.coerceIn(TransformState.MIN_SCALE, TransformState.MAX_SCALE)

        // viewport 중앙 screen pivot (Py) 정합 culling — 화면 top / bottom edge 의 content Y.
        //   forward `screenY = (c − offsetY)·scale + Py·(1 − scale)` 의 inverse 와 동일 모델로,
        //   화면 edge 에 대응하는 content Y 를 산출한다 (pivot 항 = Py·(1 − scale)/scale).
        //   scale = 1.0 시 pivot 항 0 → `[offsetY, offsetY + viewportH]` 표준 range.
        //   본 inverse 는 TransformState.screenToContent 와 항등 — 산식 층위 회귀 가드는
        //   TransformStateTest·TransformStateRoundTripPropertyTest 가 도메인 층에서 봉인한다.
        //   X 축은 culling 대상 아님 (Y 축 밴드 교차만 판정).
        //   Py = ViewportPivot.center(viewportSize).y (단일 SSoT).
        val pivotY = ViewportPivot.center(viewportSize).y
        val pivotShiftContent = pivotY * (1f - clampedScale) / clampedScale
        // 가시 영역 content 높이 = [TransformState.visibleSize] (viewport / scale) 단일 산출점 소비
        //   (INV-C). IntSize → Float unwrap 은 presentation 잔류 (Domain 순수성, DIP).
        val viewportContentHeight = transformState.visibleSize(
            viewportSize.width.toFloat(),
            viewportSize.height.toFloat()
        ).second

        val viewportTopContent = scrollOffsetY - pivotShiftContent
        val viewportBottomContent = viewportTopContent + viewportContentHeight

        val result = mutableListOf<PageViewport>()

        forEachPageOrigin(document, dpi) { page, originXPx, topPx, heightPx ->
            val pageBottom = topPx + heightPx

            val intersectionTopPixel = max(viewportTopContent, topPx)
            val intersectionBottomPixel = min(viewportBottomContent, pageBottom)

            if (intersectionTopPixel < intersectionBottomPixel) {
                result.add(
                    PageViewport(
                        page = page,
                        pageOriginContentPx = PointPx(originXPx, topPx)
                    )
                )
            }
        }

        return result
    }

    /**
     * Document 의 모든 Page 의 height 를 누적하여 cumulative content space 의 content height
     * 를 산출한다.
     *
     * 반환값은 **원값**이다. 노드 치수 예산 절사는 소비측(EditorCanvas) 의 파생이며 이 값 자체는
     * 절사되지 않는다. (renderer Spec §21 ⑧)
     *
     * 결과는 px ([Float], [dpi] 기준). `getPageViewports` 본문 안 cumulative top 산출과
     * 동일 누적 정책 (DRY / SSoT 정합).
     *
     * @param document 누적 산출 대상 [Document].
     * @param dpi 매체 dpi.
     * @return cumulative content space 의 content height (px). 빈 pages 케이스는 0f.
     *
     * @see PageViewport.pageOriginContentPx
     */
    override fun computeCumulativeContentHeightPx(document: Document, dpi: Float): Float {
        var accumulatedY = 0f
        for (page in document.pages) {
            val pageHeightEmu = page.pageSettings.pageSize.heightEmu
            accumulatedY += emuLongToPixel(pageHeightEmu, dpi)
        }
        return accumulatedY
    }

    /**
     * Document 의 모든 Page 의 max width 를 산출하여 cumulative content space 의 content width
     * 를 환산한다.
     *
     * Vertical scrolling 모델에서 모든 페이지는 폭이 가장 넓은 페이지를 기준으로 한 단일 콘텐츠 열의
     * 가로 중심축에 정렬되어 놓이므로(각 page 원점 X 는 [forEachPageOrigin] 산출) 가장 넓은 페이지가
     * canvas width 를 결정한다 (max 정책). Height 는 sum 정책 ([computeCumulativeContentHeightPx]).
     *
     * 반환값은 **원값**이다. 노드 치수 예산 절사는 소비측(EditorCanvas) 의 파생이며 이 값 자체는
     * 절사되지 않는다. (renderer Spec §21 ⑧)
     *
     * @param document 누적 산출 대상 [Document].
     * @param dpi 매체 dpi.
     * @return cumulative content space 의 content width (px). 빈 pages 케이스는 0f.
     *
     * @see computeCumulativeContentHeightPx
     * @see contentPixelToPageLocalEMU
     */
    override fun computeCumulativeContentWidthPx(document: Document, dpi: Float): Float {
        return document.pages.maxOfOrNull { page ->
            emuLongToPixel(page.pageSettings.pageSize.widthEmu, dpi)
        } ?: 0f
    }

    /**
     * 문서 최대 폭 중심축 정렬의 단일 산식(부호 있는 반-차) — 두 폭이 같으면 정확히 `0f` 다
     * ([minuendPx]·[subtrahendPx] 가 같은 [emuLongToPixel] 호출 결과일 때 — 차를 먼저 구하는
     * 형태라 `W/2 − w/2` 두 스칼라를 따로 절반내는 형태와 달리 절삭 차가 끼지 않는다).
     * [forEachPageOrigin] 의 page 원점 X 산출과 [constrainTransformKeepingCenterAxis] 의
     * 최대 폭 변화 시 중심축 이동량 산출이 이 식 하나를 공유한다(DRY).
     *
     * @param minuendPx 피감수(px) — 원점 X 산출에서는 문서 최대 폭 W.
     * @param subtrahendPx 감수(px) — 원점 X 산출에서는 대상 page 폭 w.
     * @return `(minuendPx − subtrahendPx) / 2`.
     */
    private fun halfDifferencePx(minuendPx: Float, subtrahendPx: Float): Float =
        (minuendPx - subtrahendPx) / 2f

    /**
     * 페이지 원점의 유일한 누적 순회 — [getPageViewports] · [contentPixelToPageLocalEMU] (band
     * 판정) · [pageOriginContentPx] 셋이 공유하는 단일 산출점이다(DRY/SSoT — page-local↔content
     * 원점 seam 3곳을 별개 loop 로 복제하지 않는다).
     *
     * 문서 최대 폭 W([computeCumulativeContentWidthPx])를 순회 밖에서 1회 산출한 뒤, 각 page 를
     * 순서대로 훑으며 [action] 에 그 page 의 원점 X([halfDifferencePx]`(W, 그 page 폭)` — 문서
     * 최대 폭 중심축 정렬), 원점 Y(앞선 page 들의 누적 height), height 를 스칼라 그대로 넘긴다.
     * page-per-origin 객체 할당은 0(120Hz pan 경로 비용 — 가시 page 만 [PageViewport] 를 할당하는
     * [getPageViewports] 가 그 할당을 진다).
     *
     * `inline` 이므로 [action] 안에서 non-local `return` 이 이 함수를 호출한 바깥 함수를 직접
     * 반환시킨다 — [pageOriginContentPx] 의 id 일치 조기 반환, [contentPixelToPageLocalEMU] 의
     * Y 밴드 소속 조기 반환이 이 관용구를 쓴다.
     *
     * @param document 순회 대상 [Document].
     * @param dpi 매체 dpi.
     * @param action page 마다 호출되는 콜백 — (page, 원점 X px, 원점 Y(=페이지 top) px, page
     *   height px).
     */
    private inline fun forEachPageOrigin(
        document: Document,
        dpi: Float,
        action: (page: Page, originXPx: Float, topPx: Float, heightPx: Float) -> Unit
    ) {
        val cumulativeContentWidthPx = computeCumulativeContentWidthPx(document, dpi)
        var cumulativeTop = 0f
        for (page in document.pages) {
            val pageWidthPx = emuLongToPixel(page.pageSettings.pageSize.widthEmu, dpi)
            val pageHeightPx = emuLongToPixel(page.pageSettings.pageSize.heightEmu, dpi)
            val originXPx = halfDifferencePx(cumulativeContentWidthPx, pageWidthPx)
            action(page, originXPx, cumulativeTop, pageHeightPx)
            cumulativeTop += pageHeightPx
        }
    }

    /**
     * Document 의 **첫 (단일) Page** height (px) 를 산출한다.
     *
     * fit-whole 초기 scale + 첫 페이지 anchor 높이의 대상이다. cumulative 전체 높이
     * ([computeCumulativeContentHeightPx]) 와 분리된 1급 개념으로, fit + 첫 페이지 anchor
     * 높이 source 다 — pan/padding/culling 은 물론 clamp 의 세로 수렴도 cumulative 높이를
     * 사용한다 (긴 문서 과축소 차단).
     *
     * `pageSize.heightEmu` 는 실효 치수(가로 page 는 width > height 로 저장) 원값이다 —
     * 별도 방향 개념이 없으므로 ViewportManager 전 메서드가 이 값을 그대로 소비하며
     * [computeCumulativeContentWidthPx] / culling 의 좌표 기준과 일치시킨다.
     *
     * 반환값은 **원값**이다. 노드 치수 예산 절사는 소비측(EditorCanvas) 의 파생이며 이 값 자체는
     * 절사되지 않는다. (renderer Spec §21 ⑧)
     *
     * @param document 산출 대상 [Document].
     * @param dpi 매체 dpi.
     * @return 첫 페이지 height (px). 빈 pages 케이스는 0f.
     *
     * @see computeCumulativeContentHeightPx
     */
    override fun computeFirstPageContentHeightPx(document: Document, dpi: Float): Float {
        return document.pages.firstOrNull()
            ?.let { emuLongToPixel(it.pageSettings.pageSize.heightEmu, dpi) }
            ?: 0f
    }

    /**
     * [Document] / [TransformState] / [IntSize] 기반 transform clamp (양축 중앙 수렴 +
     * 저배율 pan 경계).
     *
     * viewport 중앙 screen pivot forward 모델
     * (`screen = (c − offset)·scale + P·(1 − scale)`, `Px = viewportW/2`, `Py = viewportH/2`)
     * 와 정합하도록 offset (content-px) 을 양축 각각 다음 두 regime 으로 clamp 한다.
     *
     * **(a) content < viewport — 중앙 수렴:**
     * content 가 viewport 보다 작으면 content 중심을 화면 중앙 (Px, Py) 에 고정한다.
     * - X: `contentWidthPixel < visibleWidthPx` → `offsetX = (contentWidthPixel − viewportW) / 2`
     * - Y: `cumulativeContentHeightPx < viewportH` → `offsetY = (cumulativeContentHeightPx − viewportH) / 2`
     *
     * **★Y 축 판정 임계값 = raw viewportH (scale 무관):** 중앙 수렴 **판정 (조건) 기준** 은
     * cumulative 전체 높이 vs raw viewportH (scale-독립 — 누적이 viewportH 보다 크면 항상 (b)
     * pan regime, 멀티페이지 세로 스크롤 무차단), **수렴 (값) 대상** 은 문서 전체 cumulative 의
     * 세로 중앙(밴드 경계에서 연속, [TransformState.pageVerticalCenterOffsetY] 위임) 이다.
     * (b) regime 에서 `viewportH ≤ cumulative < viewportH/scale` (scale<1) 인 degenerate band 는
     * maxOffsetY < minOffsetY 가 되므로 문서 전체 세로 중앙으로 안전 수렴시킨다. X 축은
     * vertical-scroll 모델에서 단일 = cumulative width (max 단일값) 라 분기 불필요
     * (`visibleWidthPx` 비교 유지).
     *
     * **(b) content ≥ viewport — pan 경계 (forward 모델 역유도):**
     * content 의 양 끝 edge 가 viewport 양 끝 edge 를 넘어 스크롤되지 않도록 pivot 항을 반영한
     * pan boundary 를 산출한다 (저배율에서 content 가 화면 밖으로 collapse 하지 않음).
     * scale = 1.0 시점에 pivot 항 (`P·(1−scale)`) 이 0 이 되어 `[0, content − viewport]`
     * 표준 스크롤 범위로 수렴한다.
     * - top/left edge (c = 0) 가 화면 0 정지: `offset = P·(1 − scale) / scale`
     * - bottom/right edge (c = content) 가 화면 viewport 정지:
     *   `offset = contentPixel − (viewport − P·(1 − scale)) / scale`
     *   (Y 의 content-bottom 은 cumulative 전체 높이 기준)
     *
     * @param document 렌더링 대상 [Document] (cumulative / 첫 페이지 content height 산출 source).
     * @param transformState clamp 대상 [TransformState].
     * @param viewportSize viewport pixel 크기 — 0 이면 [transformState] 를 그대로 반환.
     * @param dpi 매체 dpi (content 영역 pixel 환산 + pan boundary 정합 source).
     * @return scale clamp + 양축 중앙 수렴/pan 경계 적용한 [TransformState].
     */
    override fun constrainTransform(
        document: Document,
        transformState: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) {
            return transformState
        }

        val cumulativeContentHeightPx = computeCumulativeContentHeightPx(document, dpi)
        val contentWidthPixel = computeCumulativeContentWidthPx(document, dpi)

        val clampedScale = transformState.scale.coerceIn(
            TransformState.MIN_SCALE,
            TransformState.MAX_SCALE
        )
        val rescaled = if (clampedScale != transformState.scale) {
            transformState.copy(scale = clampedScale)
        } else {
            transformState
        }
        val scale = rescaled.scale

        val viewportWidthPx = viewportSize.width.toFloat()
        val viewportHeightPx = viewportSize.height.toFloat()
        // 가시 영역 content 치수 = [TransformState.visibleSize] (viewport / scale) 단일 산출점 소비
        //   (INV-C). clamp 된 [rescaled] 의 scale 을 권위로 양축 동시 산출하며, IntSize →
        //   Float unwrap 은 presentation 잔류 (Domain 순수성, DIP).
        val (visibleWidthPx, _) = rescaled.visibleSize(viewportWidthPx, viewportHeightPx)
        // (Px, Py) = ViewportPivot.center(viewportSize) 직접 소비 (단일 SSoT) — 사전 추출 local /2f 우회 제거.
        val pivotCenter = ViewportPivot.center(viewportSize)
        val pivotX = pivotCenter.x
        val pivotY = pivotCenter.y

        // X 축: content < viewport 중앙 수렴, 아니면 forward 모델 pan 경계.
        val constrainedOffsetX = if (contentWidthPixel < visibleWidthPx) {
            (contentWidthPixel - viewportWidthPx) / 2f
        } else {
            val minOffsetX = pivotX * (1f - scale) / scale
            val maxOffsetX = contentWidthPixel - (viewportWidthPx - pivotX * (1f - scale)) / scale
            rescaled.offsetX.coerceIn(minOffsetX, maxOffsetX)
        }

        // Y 축: 판정은 cumulative vs raw viewportHeightPx (scale 무관 — 멀티페이지 스크롤 무차단),
        // 수렴 값은 문서 전체(cumulative 구간)의 세로 중앙 — TransformState.pageVerticalCenterOffsetY
        // 위임(세로 중앙 산식 사본 0).
        val verticalCenterOffsetY = TransformState.pageVerticalCenterOffsetY(
            pageTopPx = 0f,
            pageHeightPx = cumulativeContentHeightPx,
            viewportHeightPx = viewportHeightPx
        )
        val constrainedOffsetY = if (cumulativeContentHeightPx < viewportHeightPx) {
            verticalCenterOffsetY
        } else {
            val minOffsetY = pivotY * (1f - scale) / scale
            val maxOffsetY = cumulativeContentHeightPx - (viewportHeightPx - pivotY * (1f - scale)) / scale
            // degeneracy guard: band `viewportHeightPx ≤ cumulative < viewportHeightPx/scale`
            // (scale<1) 에서 maxOffsetY < minOffsetY (coerceIn 인자 역순) → 문서 전체 세로 중앙
            // (경계 연속)으로 안전 수렴.
            if (minOffsetY > maxOffsetY) {
                verticalCenterOffsetY
            } else {
                rescaled.offsetY.coerceIn(minOffsetY, maxOffsetY)
            }
        }

        return if (
            constrainedOffsetX != rescaled.offsetX ||
            constrainedOffsetY != rescaled.offsetY
        ) {
            rescaled.copy(offsetX = constrainedOffsetX, offsetY = constrainedOffsetY)
        } else {
            rescaled
        }
    }

    /**
     * 문서 최대 폭이 바뀐 확대 상태에서 가로 중심축을 고정한 채 clamp 를 재적용한다 (얇은 위임,
     * [ViewportCalculator.constrainTransformKeepingCenterAxis]).
     *
     * 보정량은 [halfDifferencePx] (새 최대 폭, [previousContentWidthPx]) — [forEachPageOrigin] 의
     * page 원점 X 산출과 같은 식을 공유한다(DRY). [transformState] 의 offsetX 에 그 보정을 더한
     * 뒤 [constrainTransform] 을 그대로 통과시킨다 — 문서가 viewport 보다 작아 clamp 가 새
     * 중앙값을 전면 대입하는 구간에서는 보정값이 그 대입에 흡수되어 무관해진다(옛 offsetX 를
     * 기준 삼지 않으므로).
     *
     * 측정 게이트는 [constrainTransform] 의 (width<=0 || height<=0) 계약과 동일하다 — 본
     * 메서드가 그 계약을 상속한다.
     *
     * @see ViewportCalculator.constrainTransformKeepingCenterAxis
     */
    override fun constrainTransformKeepingCenterAxis(
        document: Document,
        transformState: TransformState,
        previousContentWidthPx: Float,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) {
            return transformState
        }
        val shift = halfDifferencePx(computeCumulativeContentWidthPx(document, dpi), previousContentWidthPx)
        return constrainTransform(
            document = document,
            transformState = transformState.copy(offsetX = transformState.offsetX + shift),
            viewportSize = viewportSize,
            dpi = dpi
        )
    }

    /**
     * fit-whole 배율 초기 배치 [TransformState] 산출 — 목표점은 뷰포트 앵커 지점, 앵커가
     * 없으면 첫 페이지 중앙 (얇은 위임, [ViewportCalculator.computeInitialTransform]).
     *
     * contentWidthPx = [computeCumulativeContentWidthPx] (document, dpi),
     * pageHeightPx = [computeFirstPageContentHeightPx] (document, dpi) 단일 첫 페이지 높이를
     * 재사용 (DRY / SSoT) 하여 (1) [TransformState.computeFitScale] 로 첫 페이지 전체가
     * 가로·세로 모두 viewport 안에 들어오는 fit-whole scale 을 산출하고, (2) 그 scale 로
     * [TransformState.centered] 양축 중앙 배치에 위임한 뒤, (3) [anchor] 가 있으면 그 배치의
     * offsetX·offsetY 만 [anchorContentPointPx] 가 해상한 앵커 지점을 pivot 에 두는 값으로
     * 바꾸고(scale 불변), (4) [constrainTransform] 정합 (clamp) 을 적용하여 반환한다.
     * pageHeightPx 는 fit scale 과 첫 페이지 세로 중앙 offset 양쪽에서 동일 단일 페이지 높이를
     * 공유한다 (SSoT).
     *
     * [viewportSize][IntSize] 의 width <= 0 또는 height <= 0 또는 contentWidthPx <= 0 이면
     * [TransformState.IDENTITY] 를 반환한다 (측정 전 / 퇴화 프레임 / 빈 문서 no-op). 측정 차원
     * 가드는 [constrainTransform] 의 (width <= 0 || height <= 0) 계약과 대칭이다 — 퇴화 측정
     * 프레임에서 비-clamp transform 누출을 차단한다. 게이트 통과 후 pageHeightPx 는 항상 > 0
     * (pages 비어있지 않음) 이므로 [computeFitScale] 의 나눗셈은 안전하다.
     *
     * **두 공간 규칙**: 본 메서드에 전달되는 [viewportSize] 의 세로 성분은 소프트 키보드
     * (IME) inset 이 반영되기 이전의 측정 높이(basis)다 — 키보드 표출로 실제 가시 영역이
     * 줄어도 이 기준 높이는 불변이므로 fit scale·중앙 배치가 표출 여부와 무관하게 고정된다.
     * 나머지 모든 viewport 소비처(재-clamp / 컬링 / 현재 page 파생 / 추종 여백 분모 / pivot)는
     * 축소된 유효 높이를 그대로 쓴다 — 두 공간이 이 인자 하나의 경계에서만 갈린다.
     *
     * @param document 초기 배치 대상 [Document].
     * @param viewportSize viewport pixel 크기 — IME inset 이전 측정 높이(basis, 위 두 공간
     *   규칙 참고). width 또는 height <= 0 이면 [TransformState.IDENTITY] 반환.
     * @param dpi 매체 dpi (contentWidthPx / pageHeightPx 환산 + clamp boundary 정합 source).
     * @param anchor 목표점을 대신할 뷰포트 앵커. `null` 또는 미해상 시 첫 페이지 중앙.
     * @return fit-whole scale + (양축 중앙 또는 앵커 지점) 적용 + clamp 통과한 [TransformState].
     *
     * @see TransformState.computeFitScale
     * @see TransformState.centered
     * @see constrainTransform
     * @see anchorContentPointPx
     */
    override fun computeInitialTransform(
        document: Document,
        viewportSize: IntSize,
        dpi: Float,
        anchor: ViewportAnchor?
    ): TransformState {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return TransformState.IDENTITY
        val contentWidthPx = computeCumulativeContentWidthPx(document, dpi)
        if (contentWidthPx <= 0f) return TransformState.IDENTITY
        val viewportWidthPx = viewportSize.width.toFloat()
        val viewportHeightPx = viewportSize.height.toFloat()
        val pageHeightPx = computeFirstPageContentHeightPx(document, dpi)
        val fitScale = TransformState.computeFitScale(
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            contentWidthPx = contentWidthPx,
            pageHeightPx = pageHeightPx
        )
        val centered = TransformState.IDENTITY.centered(
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            contentWidthPx = contentWidthPx,
            pageHeightPx = pageHeightPx,
            scale = fitScale
        )
        val target = anchor
            ?.let { anchorContentPointPx(document, it, dpi) }
            ?.let { anchorContentPx ->
                val pivot = ViewportPivot.center(viewportSize)
                centered.copy(
                    offsetX = anchorContentPx.x - pivot.x,
                    offsetY = TransformState.pageVerticalCenterOffsetY(
                        pageTopPx = anchorContentPx.y,
                        pageHeightPx = 0f,
                        viewportHeightPx = viewportHeightPx
                    )
                )
            }
            ?: centered
        return constrainTransform(document, target, viewportSize, dpi)
    }

    /**
     * [anchor] 가 가리키는 페이지 지점을 content pixel 좌표로 해상한다
     * ([computeInitialTransform] 의 앵커 목표점 산출 전용).
     *
     * 페이지 해상 순서 — ① [anchor].[ViewportAnchor.pageId] 로 [document] 안에서 찾는다.
     * ② 없으면 [anchor].[ViewportAnchor.pageIndex] 를 `[0, document.pages.lastIndex]` 로
     * clamp 해 그 순번의 페이지를 쓴다. [document] 의 [Document.pages] 가 비어 있으면 null
     * (해상 대상 자체가 없음).
     *
     * 해상된 페이지 위에서 [anchor].[ViewportAnchor.point] 를 그 페이지 사각형으로
     * [clampTo] 한 뒤(페이지 밖 저장값 방어), [pageLocalToContentPx] 로 content pixel 화한다 —
     * [pageLocalEmuToScreenPx] 의 page-local → content 원점 가산 산식을 그대로 공유한다(DRY).
     *
     * @param document 해상 대상 [Document].
     * @param anchor 해상할 [ViewportAnchor].
     * @param dpi 매체 dpi.
     * @return 해상된 content pixel [PointPx], 또는 null(빈 [Document.pages]).
     *
     * @see pageLocalToContentPx
     * @see PointEMU.clampTo
     */
    private fun anchorContentPointPx(document: Document, anchor: ViewportAnchor, dpi: Float): PointPx? {
        if (document.pages.isEmpty()) return null
        val page = document.pages.firstOrNull { it.id == anchor.pageId }
            ?: document.pages[anchor.pageIndex.coerceIn(0, document.pages.lastIndex)]
        val clampedPoint = anchor.point.clampTo(page.pageSettings.pageSize.toRectEMU())
        return pageLocalToContentPx(document, page.id, clampedPoint, dpi)
    }

    /**
     * page-local EMU 좌표를 [pageId] 원점 가산으로 content pixel 화한다 —
     * [pageLocalEmuToScreenPx] (pageId 키 overload) 의 1~2 단계(page-local EMU → page-local
     * pixel → [pageOriginContentPx] 가산)를 추출한 단일 산출점이다. [anchorContentPointPx] 와
     * [pageLocalEmuToScreenPx] 가 이 산출점을 공유해 같은 연산 순서(비트 동일)를 낸다(DRY).
     *
     * @param document 원점 조회 대상 [Document].
     * @param pageId [point] 가 속한 page 의 [PageId].
     * @param point page-local EMU 좌표.
     * @param dpi 매체 dpi.
     * @return content pixel [PointPx], 또는 null([pageId] 가 [Document.pages] 에 없음).
     *
     * @see pageOriginContentPx
     */
    private fun pageLocalToContentPx(document: Document, pageId: PageId, point: PointEMU, dpi: Float): PointPx? {
        val localPixelX = CoordinateSystem.emuToPixel(point.x, dpi)
        val localPixelY = CoordinateSystem.emuToPixel(point.y, dpi)
        val origin = pageOriginContentPx(document, pageId, dpi) ?: return null
        return PointPx(localPixelX + origin.x, localPixelY + origin.y)
    }

    /**
     * viewport 중앙이 가리키는 문서 지점을 [ViewportAnchor] 로 캡처한다 (얇은 위임,
     * [InputCoordinateResolver.captureViewportAnchor]).
     *
     * pivot = [ViewportPivot.center] ([viewportSize]) 을 pointer 좌표로도 transformOrigin
     * provider 로도 그대로 [contentPixelToPageLocalEMU] 에 넘긴다 — 화면 중앙 자체를
     * hit-test 하는 호출이다. 결과가 null(빈 [Document.pages], 또는 화면 중앙이 누적 콘텐츠
     * 세로 범위 밖 — 같은 [viewportSize] 로 [constrainTransform] 을 거친 변환에서는 생기지
     * 않는다)이면 캡처도 null. 그 밖에는 hit page 를 [document] 안 순번으로 찾아
     * [ViewportAnchor.pageIndex] 로 함께 담는다 (hit 은 [Document.pages] 순회에서 나오므로
     * 순번은 항상 발견된다).
     *
     * [viewportSize] 의 width 또는 height <= 0(측정 전)이면 null.
     */
    override fun captureViewportAnchor(
        document: Document,
        transformState: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): ViewportAnchor? {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return null
        val pivot = ViewportPivot.center(viewportSize)
        val hit = contentPixelToPageLocalEMU(
            document = document,
            contentX = pivot.x,
            contentY = pivot.y,
            dpi = dpi,
            transformStateProvider = { transformState },
            transformOriginScreenXProvider = { pivot.x },
            transformOriginScreenYProvider = { pivot.y }
        ) ?: return null
        val pageIndex = document.pages.indexOfFirst { it.id == hit.pageId }
        return ViewportAnchor(pageId = hit.pageId, pageIndex = pageIndex, point = hit.point)
    }

    /**
     * 대상 page 를 viewport 세로 중앙에 배치하는 [TransformState] 산출 (얇은 위임).
     *
     * pageTop = [pageOriginContentPx] 의 y 성분([targetPageId] 앞 누적 높이, [forEachPageOrigin]
     * SSoT 재사용 -- 신규 누적 loop 없음), pageHeightPx = [targetPageId] 의
     * `pageSettings.pageSize.heightEmu` 를 [emuLongToPixel] 환산한 값이다. 두 값을
     * [TransformState.pageVerticalCenterOffsetY] 에 전달해 offsetY 를 얻고, [currentTransform]
     * 의 offsetX·scale 은 보존한 뒤 [constrainTransform] 으로 clamp 한다
     * ([computeInitialTransform] 의 "도메인 산식 위임 + constrainTransform 정합" 과 동형). y 성분만
     * 쓰는 것은 가로 위치 보존 계약(폭이 다른 page 로 점프해도 화면 가로 위치는 바뀌지 않는다)의
     * 귀결이다.
     *
     * @see ViewportCalculator.computePageJumpTransform
     */
    override fun computePageJumpTransform(
        document: Document,
        targetPageId: PageId,
        currentTransform: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return currentTransform
        val pageTop = pageOriginContentPx(document, targetPageId, dpi)?.y ?: return currentTransform
        // firstOrNull + no-op — 미발견 처분을 pageOriginContentPx 의 null 계약과 같은 형태로 맞춘다.
        //   first{} 였다면 그 계약이 바뀌는 순간 no-op 이 NoSuchElementException 으로 전이된다.
        val targetPage = document.pages.firstOrNull { it.id == targetPageId } ?: return currentTransform
        val pageHeightPx = emuLongToPixel(targetPage.pageSettings.pageSize.heightEmu, dpi)
        val viewportHeightPx = viewportSize.height.toFloat()
        val target = currentTransform.copy(
            offsetY = TransformState.pageVerticalCenterOffsetY(
                pageTopPx = pageTop,
                pageHeightPx = pageHeightPx,
                viewportHeightPx = viewportHeightPx
            )
        )
        return constrainTransform(document, target, viewportSize, dpi)
    }

    /**
     * page-local EMU 밴드를 여백 밴드([TransformState.FOLLOW_EDGE_INSET_FACTOR] 만큼 상하로
     * 들여놓은 가시 영역) 안으로 최소 이동으로 들여오는 [TransformState] 산출 (얇은 위임).
     *
     * pageTop = [pageOriginContentPx] 의 y 성분([forEachPageOrigin] SSoT 재사용 -- 신규 누적 loop
     * 없음), 밴드 px = pageTop + [emuLongToPixel] (rectPageLocal.top / bottom, dpi) (page
     * height 환산과 동일 dpi 권위). [TransformState.bringBandIntoViewOffsetY] 에 밴드
     * px + viewport 크기 + [ViewportPivot.center] pivot 을 전달해 offsetY 를 얻고,
     * [currentTransform] 의 offsetX·scale 은 보존한 뒤 [constrainTransform] 으로 clamp 한다
     * ([computePageJumpTransform] 과 동형 합성). y 성분만 쓰는 것은 가로 위치 보존 계약의 귀결이다.
     *
     * @see ViewportCalculator.computeBringIntoViewTransform
     */
    override fun computeBringIntoViewTransform(
        document: Document,
        pageId: PageId,
        rectPageLocal: RectEMU,
        currentTransform: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return currentTransform
        val pageTop = pageOriginContentPx(document, pageId, dpi)?.y ?: return currentTransform
        val bandTopPx = pageTop + emuLongToPixel(rectPageLocal.top, dpi)
        val bandBottomPx = pageTop + emuLongToPixel(rectPageLocal.bottom, dpi)
        val pivot = ViewportPivot.center(viewportSize)
        val targetOffsetY = currentTransform.bringBandIntoViewOffsetY(
            bandTopPx = bandTopPx,
            bandBottomPx = bandBottomPx,
            viewportWidthPx = viewportSize.width.toFloat(),
            viewportHeightPx = viewportSize.height.toFloat(),
            transformOriginX = pivot.x,
            transformOriginY = pivot.y
        ) ?: return currentTransform
        return constrainTransform(document, currentTransform.copy(offsetY = targetOffsetY), viewportSize, dpi)
    }

    // ==============================
    // Content-pixel -> Page-local EMU 변환
    // ==============================

    /**
     * Compose Canvas content-space pixel 좌표를 [PageLocalHit] (대상 [PageId] +
     * page-local [PointEMU]) 로 변환한다.
     *
     * 변환 흐름:
     * 1. [transformStateProvider] invoke -> [TransformState.screenToContent] inverse 로
     *    screen space -> content space 환산.
     * 2. [forEachPageOrigin] 순회로 hit page 검색(Y 밴드 소속 판정 — page 는 X 축에서 자기 원점
     *    부터 자기 폭만큼 존재하므로 culling·band 판정은 Y 만으로 충분하다).
     * 3. Page-local pixel Y 좌표 산출 (원점 Y 평행 이동). X 는 EMU 화 이후 원점 X 를 감산한다
     *    (convert-then-subtract — 아래 4).
     * 4. [CoordinateSystem.pixelToEMU] 로 page-local pixel -> EMU 환산. X 는
     *    `pixelToEMU(unzoomedX) − pixelToEMU(origin.x)` ([contentPixelToOwnerPageLocalEMU] 와 같은 순서라 in-page X 정확 동치).
     * 5. Page width/height 안으로 clamp ([PointEMU.clampTo] — 그리기 어댑터의 owner 사각형
     *    clamp 와 공유하는 산출점).
     *
     * @param document 대상 [Document].
     * @param contentX pointer event X 좌표 (px, screen space).
     * @param contentY pointer event Y 좌표 (px, screen space).
     * @param dpi 매체 dpi.
     * @param transformStateProvider [TransformState] 를 제공하는 lambda. 매 호출 fresh read
     *   보장 (closure stale capture 차단).
     * @param transformOriginScreenXProvider graphicsLayer transformOrigin X pivot in screen
     *   pixels (Px = viewportWidth / 2). [TransformState.screenToContent] inverse 에 직접 공급.
     * @param transformOriginScreenYProvider graphicsLayer transformOrigin Y pivot in screen
     *   pixels (Py = viewportHeight / 2). [TransformState.screenToContent] inverse 에 직접 공급.
     * @return [PageLocalHit] or null (cumulative content 영역 밖).
     *
     * @see PageLocalHit
     * @see CoordinateSystem.pixelToEMU
     * @see TransformState.screenToContent
     */
    override fun contentPixelToPageLocalEMU(
        document: Document,
        contentX: Float,
        contentY: Float,
        dpi: Float,
        transformStateProvider: () -> TransformState,
        transformOriginScreenXProvider: () -> Float,
        transformOriginScreenYProvider: () -> Float
    ): PageLocalHit? {
        if (document.pages.isEmpty()) return null

        val transformState = transformStateProvider()

        // provider 가 graphicsLayer transformOrigin pivot 을 screen pixels (Px = viewportWidth/2,
        // Py = viewportHeight/2) 로 직접 공급한다. screenToContent inverse 가 동일 screen-px pivot
        // 을 소비하므로 환산 없이 그대로 전달한다.
        val transformOriginX = transformOriginScreenXProvider()
        val transformOriginY = transformOriginScreenYProvider()

        val (unzoomedX, unzoomedY) = transformState.screenToContent(
            contentX,
            contentY,
            transformOriginX,
            transformOriginY
        )

        forEachPageOrigin(document, dpi) { page, originXPx, topPx, heightPx ->
            val pageBottom = topPx + heightPx

            if (unzoomedY >= topPx && unzoomedY < pageBottom) {
                val localPixelY = unzoomedY - topPx

                val rawEmuX = CoordinateSystem.pixelToEMU(unzoomedX, dpi) -
                    CoordinateSystem.pixelToEMU(originXPx, dpi)
                val rawEmuY = CoordinateSystem.pixelToEMU(localPixelY, dpi)

                val clamped = PointEMU(rawEmuX, rawEmuY).clampTo(page.pageSettings.pageSize.toRectEMU())

                return PageLocalHit(
                    pageId = page.id,
                    point = clamped
                )
            }
        }

        return null
    }

    /**
     * Page-local EMU anchor -> viewport-local pixel [Offset] (forward — "screen" 이 뜻하는 공간의
     * 정의는 [InputCoordinateResolver] 계약 KDoc "좌표 공간 용어" 절, 정의역 계약은
     * [InputCoordinateResolver.pageLocalEmuToScreenPx] KDoc "clamp 미적용" 절 참조).
     *
     * anchor 소유 page 를 lookup(`document.findOwnerPageId`)한 뒤 pageId 키
     * overload([InputCoordinateResolver.pageLocalEmuToScreenPx] 의 PageId 인자 버전)에
     * 위임한다 — 신규 산식 없이 owner lookup 한 단계만 앞에 둔다.
     *
     * @see InputCoordinateResolver.pageLocalEmuToScreenPx
     */
    override fun pageLocalEmuToScreenPx(
        document: Document,
        elementId: ElementId,
        anchor: PointEMU,
        dpi: Float,
        transformStateProvider: () -> TransformState,
        transformOriginScreenXProvider: () -> Float,
        transformOriginScreenYProvider: () -> Float
    ): Offset? {
        val ownerPageId = document.findOwnerPageId(elementId) ?: return null
        return pageLocalEmuToScreenPx(
            document,
            ownerPageId,
            anchor,
            dpi,
            transformStateProvider,
            transformOriginScreenXProvider,
            transformOriginScreenYProvider
        )
    }

    /**
     * Page-local EMU anchor -> viewport-local pixel [Offset] (forward, [pageId] 키 overload —
     * [contentPixelToPageLocalEMU] 의 단계별 정확한 역이다). 단계 대응:
     * - `screenToContent` ↔ [TransformState.contentToScreen] (pivot-aware)
     * - 원점(X·Y) 차감 ↔ 가산 (X 는 px 도메인 가산 — `contentX = localPixelX + origin.x`, Y 와
     *   같은 형태)
     * - `pixelToEMU` ↔ [CoordinateSystem.emuToPixel]
     *
     * forward 는 clamp 없는 순수 아핀이다 — 정의역이 [pageId] page 경계 내부로 제한되지 않으므로
     * page 밖 anchor(음수 / page 폭·높이 초과)도 절단 없이 변환한다. inverse 의 page bound clamp
     * 와 비대칭이다. pivot 은 inverse 와 동일 provider 값을 공유한다 (round-trip 전제).
     *
     * @see InputCoordinateResolver.pageLocalEmuToScreenPx
     */
    override fun pageLocalEmuToScreenPx(
        document: Document,
        pageId: PageId,
        anchor: PointEMU,
        dpi: Float,
        transformStateProvider: () -> TransformState,
        transformOriginScreenXProvider: () -> Float,
        transformOriginScreenYProvider: () -> Float
    ): Offset? {
        if (document.pages.isEmpty()) return null

        // 1~2. page-local EMU -> page-local content pixel -> pageId 원점(X·Y) 가산.
        //    anchorContentPointPx 와 공유하는 단일 산출점 (DRY — 같은 연산 순서, 비트 동일).
        val contentPoint = pageLocalToContentPx(document, pageId, anchor, dpi) ?: return null
        val contentX = contentPoint.x
        val contentY = contentPoint.y

        // 3. pivot-aware forward (inverse 와 동일 pivot 공유 -> round-trip 정합).
        val transformState = transformStateProvider()
        val transformOriginX = transformOriginScreenXProvider()
        val transformOriginY = transformOriginScreenYProvider()

        val (screenX, screenY) = transformState.contentToScreen(
            contentX,
            contentY,
            transformOriginX,
            transformOriginY
        )

        return Offset(screenX, screenY)
    }

    /**
     * Compose Canvas content-space pixel 좌표를 content-global unzoomed EMU [PointEMU] 로
     * 변환한다 (inverse).
     *
     * [contentPixelToPageLocalEMU] 와 동일한 [TransformState.screenToContent] pivot 흡수를
     * 재사용하되, per-page banding (cumulativeTop 감산) 과 page bound clamp 를 적용하지 않고
     * unzoomed content 좌표를 곧바로 [CoordinateSystem.pixelToEMU] 로 EMU 화한다:
     *
     * 1. [transformStateProvider] invoke -> [TransformState.screenToContent] inverse (pivot 흡수).
     * 2. 문서 세로 누적 extent `[0, Σ page height px)` 밖이면 null (viewport-out 보존).
     * 3. [CoordinateSystem.pixelToEMU] 로 unzoomed content pixel -> content-global EMU (X·Y 모두).
     *
     * page 경계에서 좌표공간이 전환되지 않는 단일 연속 좌표이므로 owner≠band element 이동의
     * frame-delta / total-delta 를 원점·clamp 왜곡 없이 산출한다.
     *
     * @param document 대상 [Document]. 빈 pages 는 null.
     * @param contentX pointer event X 좌표 (px, screen space).
     * @param contentY pointer event Y 좌표 (px, screen space).
     * @param dpi 매체 dpi.
     * @param transformStateProvider [TransformState] 를 제공하는 lambda. 매 호출 fresh read
     *   보장 (closure stale capture 차단).
     * @param transformOriginScreenXProvider graphicsLayer transformOrigin X pivot in screen
     *   pixels (Px = viewportWidth / 2). [contentPixelToPageLocalEMU] 와 동일 pivot 공유.
     * @param transformOriginScreenYProvider graphicsLayer transformOrigin Y pivot in screen
     *   pixels (Py = viewportHeight / 2). [contentPixelToPageLocalEMU] 와 동일 pivot 공유.
     * @return content-global unzoomed [PointEMU], 또는 null (빈 pages / 누적 세로 extent 밖).
     *
     * @see contentPixelToPageLocalEMU
     * @see pageLocalToContentGlobalEMU
     * @see CoordinateSystem.pixelToEMU
     * @see TransformState.screenToContent
     */
    override fun contentPixelToContentGlobalEMU(
        document: Document,
        contentX: Float,
        contentY: Float,
        dpi: Float,
        transformStateProvider: () -> TransformState,
        transformOriginScreenXProvider: () -> Float,
        transformOriginScreenYProvider: () -> Float
    ): PointEMU? {
        if (document.pages.isEmpty()) return null

        val transformState = transformStateProvider()

        // contentPixelToPageLocalEMU 와 동일 screen-px pivot 소비 (환산 없이 그대로 전달).
        val transformOriginX = transformOriginScreenXProvider()
        val transformOriginY = transformOriginScreenYProvider()

        val (unzoomedX, unzoomedY) = transformState.screenToContent(
            contentX,
            contentY,
            transformOriginX,
            transformOriginY
        )

        // viewport-out 보존: 누적 세로 extent [0, Σ page height px) 밖이면 null.
        //   contentPixelToPageLocalEMU 의 per-page band 미소속 null 과 동일 의미 (마지막 page
        //   아래 / 첫 page 위 drag 는 이동 정지). computeCumulativeContentHeightPx 단일 산출점 재사용.
        val cumulativeContentHeightPx = computeCumulativeContentHeightPx(document, dpi)
        if (unzoomedY < 0f || unzoomedY >= cumulativeContentHeightPx) return null

        // per-page banding / clamp 미적용 — unzoomed content pixel 을 곧바로 EMU 화.
        val globalX = CoordinateSystem.pixelToEMU(unzoomedX, dpi)
        val globalY = CoordinateSystem.pixelToEMU(unzoomedY, dpi)

        return PointEMU(globalX, globalY)
    }

    /**
     * Content-space pixel -> [ownerPageId] 기준 page-local unclamped EMU (inverse).
     *
     * [contentPixelToContentGlobalEMU] (연속 content-global 공간) 에서 [ownerPageId] 의 원점
     * ([pageOriginContentPx]) 을 EMU 로 감산하는 순수 합성이다 (신규 산식 없음, X·Y 모두
     * convert-then-subtract). band-search·clamp 미적용이라 owner page 밖 (음수 / page 초과)
     * 좌표도 절단 없이 산출한다. [pageLocalToContentGlobalEMU]([ownerPageId], ...) 의 역이며,
     * [contentPixelToContentGlobalEMU] 와 대칭으로 세로 extent 밖 / [ownerPageId] 미발견 시 null.
     *
     * @see InputCoordinateResolver.contentPixelToOwnerPageLocalEMU
     */
    override fun contentPixelToOwnerPageLocalEMU(
        document: Document,
        contentX: Float,
        contentY: Float,
        ownerPageId: PageId,
        dpi: Float,
        transformStateProvider: () -> TransformState,
        transformOriginScreenXProvider: () -> Float,
        transformOriginScreenYProvider: () -> Float
    ): PointEMU? {
        // 연속 content-global (clamp 없음). 세로 extent 밖이면 null — drag 좌표와 대칭.
        val global = contentPixelToContentGlobalEMU(
            document,
            contentX,
            contentY,
            dpi,
            transformStateProvider,
            transformOriginScreenXProvider,
            transformOriginScreenYProvider
        ) ?: return null

        // owner page 원점. ownerPageId 가 document.pages 에 없으면 null.
        val origin = pageOriginContentPx(document, ownerPageId, dpi) ?: return null
        val originXEmu = CoordinateSystem.pixelToEMU(origin.x, dpi)
        val originYEmu = CoordinateSystem.pixelToEMU(origin.y, dpi)

        // X·Y 모두 owner 원점 감산 (band-search·clamp 우회) — 두 성분 모두 convert-then-subtract
        // 순서다(X 성분은 [contentPixelToPageLocalEMU] 와 같은 순서).
        return PointEMU(global.x - originXEmu, global.y - originYEmu)
    }

    /**
     * Page-local EMU 좌표를 content-global unzoomed EMU [PointEMU] 로 변환한다 (forward).
     *
     * [pageLocalEmuToScreenPx] 와 동일한 [pageOriginContentPx] SSoT 로 [pageId] 의 원점을 얻어,
     * [contentPixelToContentGlobalEMU] inverse 의 EMU 화 지점 (screen 변환 직전) 까지만 되돌린다:
     *
     * 1. [pageId] 의 원점 `origin = pageOriginContentPx(pageId)`.
     * 2. Y: `contentY = emuToPixel(localPoint.y) + origin.y` 를 [CoordinateSystem.pixelToEMU] 로
     *    content-global EMU 환산 — inverse 와 동일 px 누적 순서라 round-trip 정합한다.
     * 3. X: `globalX = localPoint.x + pixelToEMU(origin.x)` — EMU 도메인 가산 한 단계. Y 와 같은
     *    px 왕복 형태를 쓰면 폭 동일 문서에서도 `pixelToEMU(emuToPixel(x))` 절삭 왕복이 끼어 비트
     *    동일 보존이 깨지므로 X 는 이 형태를 쓰지 않는다.
     *
     * grab 시점 anchor seed 에만 쓰이며 (매 프레임 아님), [pageId] 는 [localPoint] 의 소속 page
     * 여야 한다 — pageId 와 point 는 같은 좌표계 쌍이어야 한다: 선택 element 재-grab(핸들·본체
     * 공통)은 owner 쌍, first-select 는 band 쌍.
     *
     * 반환형은 non-nullable 계약이다. [pageId] 가 [Document.pages] 에 없으면 조용한 phantom 좌표
     * 대신 [IllegalArgumentException] 으로 fail-fast 한다 (precondition 위반 즉시 노출). sibling
     * forward [pageLocalEmuToScreenPx] 는 동일 미발견을 null 로 신호하는데, 본 forward 는 계약상
     * 유효 pageId (grab band / findOwnerPageId 결과) 만 받으므로 non-null 을 유지한다.
     *
     * @param document 누적 산출 대상 [Document].
     * @param pageId [localPoint] 가 속한 page 의 [PageId]. [Document.pages] 소속이어야 한다.
     * @param localPoint page-local EMU 좌표 [PointEMU].
     * @param dpi 매체 dpi.
     * @return content-global unzoomed [PointEMU].
     * @throws IllegalArgumentException [pageId] 가 [Document.pages] 에 없을 때.
     *
     * @see contentPixelToContentGlobalEMU
     * @see pageLocalEmuToScreenPx
     * @see pageOriginContentPx
     * @see CoordinateSystem.emuToPixel
     */
    override fun pageLocalToContentGlobalEMU(
        document: Document,
        pageId: PageId,
        localPoint: PointEMU,
        dpi: Float
    ): PointEMU {
        // pageId 원점 (inverse screenToContent 단계의 원점 감산과 동일 산출점, SSoT).
        val origin = requireNotNull(pageOriginContentPx(document, pageId, dpi)) {
            "pageLocalToContentGlobalEMU: pageId $pageId not in document.pages"
        }

        val localPixelY = CoordinateSystem.emuToPixel(localPoint.y, dpi)
        val contentY = localPixelY + origin.y
        val globalY = CoordinateSystem.pixelToEMU(contentY, dpi)

        // X 는 EMU 도메인 가산 — 폭 동일 문서에서 px 왕복 절삭 없이 비트 동일 보존.
        val originXEmu = CoordinateSystem.pixelToEMU(origin.x, dpi)
        val globalX = localPoint.x + originXEmu
        return PointEMU(globalX, globalY)
    }

    /**
     * [pageId] 의 page 원점(page-local `(0, 0)` 이 content 좌표에서 갖는 위치) 을 반환한다.
     *
     * [forEachPageOrigin] 의 유일한 누적 순회를 위임 노출한다 — x 는 문서 최대 폭 중심축 정렬,
     * y 는 [pageId] 앞선 page 들의 누적 height 다. [getPageViewports] · [pageLocalEmuToScreenPx] ·
     * [pageLocalToContentGlobalEMU] · [contentPixelToOwnerPageLocalEMU] 가 이 값을 공유한다
     * (DRY — 누적 loop 를 복제하지 않는다). [pageId] 가 [Document.pages] 에 없으면 null.
     *
     * `inline` [forEachPageOrigin] 위에서 id 일치 시 non-local `return` 한다 — 별도 결과 변수 없이
     * 첫 일치에서 즉시 반환.
     */
    override fun pageOriginContentPx(document: Document, pageId: PageId, dpi: Float): PointPx? {
        forEachPageOrigin(document, dpi) { page, originXPx, topPx, _ ->
            if (page.id == pageId) return PointPx(originXPx, topPx)
        }
        return null
    }

    /**
     * EMU [Long] -> content space pixel 변환 helper (page 치수 + page-local 밴드 EMU 환산 공용).
     *
     * [CoordinateSystem.emuToPixel] 에 위임한다. 호출 site 가독성 (dimension/band 변환 의도
     * 명시) 을 위해 보존 — page height/width 산출([computeCumulativeContentHeightPx] 등)과
     * [computeBringIntoViewTransform] 의 밴드 EMU 환산이 동일 dpi 권위로 이 helper 하나를
     * 공유한다.
     */
    private fun emuLongToPixel(emuLong: Long, dpi: Float): Float {
        return CoordinateSystem.emuToPixel(emuLong, dpi)
    }
}

// PageLocalHit 는 InputCoordinateResolver.kt 에 동반 선언된다.
