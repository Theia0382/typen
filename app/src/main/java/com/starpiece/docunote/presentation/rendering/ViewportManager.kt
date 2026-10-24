package com.starpiece.docunote.presentation.rendering

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.starpiece.docunote.domain.document.findOwnerPageId
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.layout.ViewportPivot
import com.starpiece.docunote.presentation.layout.pageLocalRectToContentPx
import com.starpiece.docunote.presentation.layout.pageLocalToContentPx
import kotlin.math.max
import kotlin.math.min

/**
 * Viewport Manager
 *
 * Stateless viewport resolution / coordinate conversion utility for page-first document model.
 *
 * # 페이지 배열 축
 *
 * 인스턴스는 생성 인자 [axis] 하나에 묶인다 — 상하([PageFlowAxis.VERTICAL])는 page 를 세로로,
 * 좌우([PageFlowAxis.HORIZONTAL])는 가로로 잇는다. 모든 산출은 축을 **역할**로 나눠 읽는다:
 * page 가 누적되는 **주축**(상하 = Y, 좌우 = X)과 크기가 다른 page 가 문서 최대 크기의 중심축에
 * 가운데 정렬되는 **교차축**(상하 = X, 좌우 = Y). 인스턴스는 불변이며 축 값 외의 상태가 없다 —
 * 화면은 현재 축의 인스턴스를 골라 쓴다.
 *
 * Responsibilities:
 * - Page-level viewport culling ([getPageViewports])
 * - Transform boundary constraint ([constrainTransform])
 * - Screen-pixel to page-local EMU conversion ([screenPixelToPageLocalEMU])
 * - Screen-pixel / page-local to content-global unzoomed EMU conversion
 *   ([screenPixelToContentGlobalEMU], [pageLocalToContentGlobalEMU])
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
class ViewportManagerImpl(
    override val axis: PageFlowAxis
) : ViewportCalculator, InputCoordinateResolver {

    // ==============================
    // Page-First Viewport Resolution
    // ==============================

    /**
     * 가시 영역 안 [Page][com.starpiece.docunote.domain.document.model.Page] 들을 산출한다.
     *
     * 본 메서드는 [Document.pages] 를 평탄 (flat) sequence 로 순회하며([forEachPageOrigin]) 각
     * page 의 **주축** 구간(원점의 주축 성분부터 그 page 의 주축 길이만큼 — 상하는 세로, 좌우는
     * 가로)을 viewport 의 주축 content 구간과 교차시킨다:
     *
     * 1. **viewport 외 page** -> 결과 list 미포함 (page-level culling).
     * 2. **viewport 안 page** -> [PageViewport] 생성 (page + pageOriginContentPx).
     *
     * viewport 주축 content 구간 (center-pivot 정합): viewport 중앙 screen pivot 의 주축 성분
     * `P` 기준 forward `screen = (c − offset)·scale + P·(1 − scale)` 의 inverse 로 화면 시작 변
     * (screen = 0) / 끝 변 (screen = viewport 주축 길이) 의 content 좌표를 산출한다:
     * ```
     * viewportStartContent = offset − P·(1 − scale)/scale
     * viewportEndContent   = viewportStartContent + visible 주축 길이
     * ```
     * (offset 은 [transformState] 의 주축 성분 — 상하는 offsetY, 좌우는 offsetX.) 구간 폭은
     * [TransformState.visibleSize] (= viewport / scale) 단일 산출점을 경유하여 zoom-aware 다
     * (scale > 1 작아짐 — 확대 영역만 culling, scale < 1 커짐 — 축소 영역 모두 culling). scale = 1.0
     * 시 pivot 항 0 → start = offset 표준 구간. center-pivot fit 진입 (offset 양수 + scale < 1) 에서도
     * 화면에 보이는 첫 페이지 시작 변을 정확히 포함한다.
     *
     * 교차축 정책: culling 판정은 주축 구간 교차만 사용한다 — 각 page 는 [forEachPageOrigin] 이
     * 산출하는 자기 원점의 교차축 성분(문서 교차축 최대 길이의 중심축 정렬)에서 자기 교차축 길이만큼
     * 존재하므로, 가시 여부 자체는 주축 구간 교차만으로 결정되고 교차축 pivot 보정은 culling 에
     * 불필요하다. 산출된 [PageViewport.pageOriginContentPx] 는 X·Y 를 함께 운반한다.
     *
     * @param document 렌더링 대상 [Document].
     * @param transformState 현재 transform 상태 — 주축 offset 과 배율의 source.
     * @param viewportSize viewport 의 pixel 크기 (Compose [IntSize]) — 0 이면 빈 list 반환.
     * @param dpi 매체 dpi (page dimension pixel 환산 + culling 정합 source).
     * @return 가시 영역 안 [PageViewport] list.
     *
     * @see PageViewport
     * @see RenderingPipeline.renderViewport
     */
    override fun getPageViewports(
        document: Document,
        transformState: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): List<PageViewport> {
        val range = visibleMainRangeContentPx(transformState, viewportSize) ?: return emptyList()
        return getPageViewportsInMainRange(document, range, dpi)
    }

    override fun visibleMainRangeContentPx(
        transformState: TransformState,
        viewportSize: IntSize
    ): ClosedFloatingPointRange<Float>? {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) {
            return null
        }

        val clampedScale = transformState.scale.coerceIn(TransformState.MIN_SCALE, TransformState.MAX_SCALE)

        // viewport 중앙 screen pivot (P) 정합 culling — 화면 시작 / 끝 변의 주축 content 좌표.
        //   forward `screen = (c − offset)·scale + P·(1 − scale)` 의 inverse 와 동일 모델로,
        //   화면 변에 대응하는 content 좌표를 산출한다 (pivot 항 = P·(1 − scale)/scale).
        //   scale = 1.0 시 pivot 항 0 → `[offset, offset + viewport]` 표준 구간.
        //   본 inverse 는 TransformState.screenToContent 와 항등 — 산식 층위 회귀 가드는
        //   TransformStateTest·TransformStateRoundTripPropertyTest 가 도메인 층에서 봉인한다.
        //   교차축은 culling 대상 아님 (주축 구간 교차만 판정).
        //   P = ViewportPivot.center(viewportSize) 의 주축 성분 (단일 SSoT).
        val pivot = ViewportPivot.center(viewportSize)
        val pivotMain = axis.main(pivot.x, pivot.y)
        val pivotShiftContent = pivotMain * (1f - clampedScale) / clampedScale
        // 가시 영역 content 치수 = [TransformState.visibleSize] (viewport / scale) 단일 산출점 소비
        //   (INV-C). IntSize → Float unwrap 은 presentation 잔류 (Domain 순수성, DIP).
        val (visibleWidth, visibleHeight) = transformState.visibleSize(
            viewportSize.width.toFloat(),
            viewportSize.height.toFloat()
        )
        val viewportMainLength = axis.main(visibleWidth, visibleHeight)

        val viewportStartContent = axis.main(transformState.offsetX, transformState.offsetY) - pivotShiftContent
        return viewportStartContent..(viewportStartContent + viewportMainLength)
    }

    override fun getPageViewportsInMainRange(
        document: Document,
        range: ClosedFloatingPointRange<Float>,
        dpi: Float
    ): List<PageViewport> {
        val result = mutableListOf<PageViewport>()

        forEachPageOrigin(document, dpi) { page, originXPx, originYPx, widthPx, heightPx ->
            val pageStart = axis.main(originXPx, originYPx)
            val pageEnd = pageStart + axis.main(widthPx, heightPx)

            val intersectionStart = max(range.start, pageStart)
            val intersectionEnd = min(range.endInclusive, pageEnd)

            if (intersectionStart < intersectionEnd) {
                result.add(
                    PageViewport(
                        page = page,
                        pageOriginContentPx = PointPx(originXPx, originYPx)
                    )
                )
            }
        }

        return result
    }

    /**
     * content 공간의 세로 크기를 산출한다 — 상하는 전 page 높이와 이웃한 page 사이 간격의 **합**(주축 누적), 좌우는 전
     * page 높이의 **최대**(교차축 중심축 정렬의 기준).
     *
     * 반환값은 **원값**이다. 노드 치수 예산 절사는 소비측(EditorCanvas) 의 파생이며 이 값 자체는
     * 절사되지 않는다. (renderer Spec §21 ⑧)
     *
     * 결과는 px ([Float], [dpi] 기준). [forEachPageOrigin] 의 누적 · 최대 정책과 같은 정책이다
     * (DRY / SSoT — [computeMainExtentPx] · [computeCrossExtentPx] 공유).
     *
     * @param document 산출 대상 [Document].
     * @param dpi 매체 dpi.
     * @return content 공간 세로 크기 (px). 빈 pages 케이스는 0f.
     *
     * @see PageViewport.pageOriginContentPx
     */
    override fun computeCumulativeContentHeightPx(document: Document, dpi: Float): Float =
        axis.yOf(main = computeMainExtentPx(document, dpi), cross = computeCrossExtentPx(document, dpi))

    /**
     * content 공간의 가로 크기를 산출한다 — 상하는 전 page 폭의 **최대**(교차축 중심축 정렬의
     * 기준), 좌우는 전 page 폭과 이웃한 page 사이 간격의 **합**(주축 누적).
     *
     * 반환값은 **원값**이다. 노드 치수 예산 절사는 소비측(EditorCanvas) 의 파생이며 이 값 자체는
     * 절사되지 않는다. (renderer Spec §21 ⑧)
     *
     * @param document 산출 대상 [Document].
     * @param dpi 매체 dpi.
     * @return content 공간 가로 크기 (px). 빈 pages 케이스는 0f.
     *
     * @see computeCumulativeContentHeightPx
     * @see screenPixelToPageLocalEMU
     */
    override fun computeCumulativeContentWidthPx(document: Document, dpi: Float): Float =
        axis.xOf(main = computeMainExtentPx(document, dpi), cross = computeCrossExtentPx(document, dpi))

    /**
     * 주축 누적 길이 — 전 page 주축 길이와 이웃한 page 사이 간격([PageGap.contentPx], `n − 1` 개)의 합.
     *
     * [forEachPageOrigin] 의 원점 누적과 같은 가산 순서다 — page 마다 주축 길이를 더하고, 마지막 page 가 아니면
     * 간격을 따로 한 번 더 더한다. 두 곳의 float 합이 같은 순서라 마지막 page 의 주축 끝(원점 + 길이)과 이 값이
     * 비트 단위로 같다.
     */
    private fun computeMainExtentPx(document: Document, dpi: Float): Float {
        var accumulated = 0f
        val lastIndex = document.pages.lastIndex
        val gapPx = PageGap.contentPx(dpi)
        document.pages.forEachIndexed { index, page ->
            accumulated += axis.main(pageWidthPx(page, dpi), pageHeightPx(page, dpi))
            if (index != lastIndex) accumulated += gapPx
        }
        return accumulated
    }

    /** 교차축 최대 길이 — 전 page 교차축 길이의 최대. 빈 pages 는 0f. */
    private fun computeCrossExtentPx(document: Document, dpi: Float): Float =
        document.pages.maxOfOrNull { page -> axis.cross(pageWidthPx(page, dpi), pageHeightPx(page, dpi)) } ?: 0f

    private fun pageWidthPx(page: Page, dpi: Float): Float = emuLongToPixel(page.pageSettings.pageSize.widthEmu, dpi)

    private fun pageHeightPx(page: Page, dpi: Float): Float = emuLongToPixel(page.pageSettings.pageSize.heightEmu, dpi)

    /**
     * 문서 교차축 최대 길이 중심축 정렬의 단일 산식(부호 있는 반-차) — 두 길이가 같으면 정확히
     * `0f` 다([minuendPx]·[subtrahendPx] 가 같은 [emuLongToPixel] 호출 결과일 때 — 차를 먼저 구하는
     * 형태라 `W/2 − w/2` 두 스칼라를 따로 절반내는 형태와 달리 절삭 차가 끼지 않는다).
     * [forEachPageOrigin] 의 page 원점 교차축 성분 산출과 [constrainTransformKeepingCenterAxis] 의
     * 교차축 최대 길이 변화 시 중심축 이동량 산출이 이 식 하나를 공유한다(DRY).
     *
     * @param minuendPx 피감수(px) — 원점 산출에서는 문서 교차축 최대 길이.
     * @param subtrahendPx 감수(px) — 원점 산출에서는 대상 page 의 교차축 길이.
     * @return `(minuendPx − subtrahendPx) / 2`.
     */
    private fun halfDifferencePx(minuendPx: Float, subtrahendPx: Float): Float =
        (minuendPx - subtrahendPx) / 2f

    /**
     * 페이지 원점의 유일한 누적 순회 — [getPageViewports] · [screenPixelToPageLocalEMU] (주축 소속 띠
     * 판정) · [pageOriginContentPx] 셋이 공유하는 단일 산출점이다(DRY/SSoT — page-local↔content
     * 원점 seam 3곳을 별개 loop 로 복제하지 않는다).
     *
     * 문서 교차축 최대 길이([computeCrossExtentPx])를 순회 밖에서 1회 산출한 뒤, 각 page 를
     * 순서대로 훑으며 [action] 에 그 page 의 원점 X · Y 와 폭 · 높이를 스칼라 그대로 넘긴다:
     * - 원점 주축 성분 = 앞선 page 들의 주축 길이와 그 사이 간격([PageGap.contentPx])의 누적 — page 마다
     *   주축 길이를 더한 뒤 간격을 따로 더한다([computeMainExtentPx] 와 같은 가산 순서)
     * - 원점 교차축 성분 = [halfDifferencePx]`(교차축 최대 길이, 그 page 교차축 길이)` — 문서
     *   교차축 최대 길이의 중심축 정렬
     *
     * 상하([PageFlowAxis.VERTICAL])는 원점 X = `(maxW − w)/2` · 원점 Y = 앞 page 높이와 간격의 누적(page
     * 순서 가산)이다. page-per-origin 객체 할당은 0(120Hz pan 경로
     * 비용 — 가시 page 만 [PageViewport] 를 할당하는 [getPageViewports] 가 그 할당을 진다).
     *
     * `inline` 이므로 [action] 안에서 non-local `return` 이 이 함수를 호출한 바깥 함수를 직접
     * 반환시킨다 — [pageOriginContentPx] 의 id 일치 조기 반환, [screenPixelToPageLocalEMU] 의
     * 주축 구간 소속 조기 반환이 이 관용구를 쓴다.
     *
     * @param document 순회 대상 [Document].
     * @param dpi 매체 dpi.
     * @param action page 마다 호출되는 콜백 — (page, 원점 X px, 원점 Y px, page 폭 px, page 높이 px).
     */
    private inline fun forEachPageOrigin(
        document: Document,
        dpi: Float,
        action: (page: Page, originXPx: Float, originYPx: Float, widthPx: Float, heightPx: Float) -> Unit
    ) {
        val crossExtentPx = computeCrossExtentPx(document, dpi)
        val gapPx = PageGap.contentPx(dpi)
        var cumulativeMain = 0f
        for (page in document.pages) {
            val widthPx = pageWidthPx(page, dpi)
            val heightPx = pageHeightPx(page, dpi)
            val originCross = halfDifferencePx(crossExtentPx, axis.cross(widthPx, heightPx))
            action(
                page,
                axis.xOf(main = cumulativeMain, cross = originCross),
                axis.yOf(main = cumulativeMain, cross = originCross),
                widthPx,
                heightPx
            )
            // 길이와 간격을 두 문장으로 더한다 — 한 식(`+= 길이 + 간격`)은 `누적 + (길이 + 간격)` 이라 float
            //   반올림 순서가 소속 판정의 `원점 + 길이` · 주축 누적 길이와 달라진다. 마지막 page 뒤에 더한 간격은
            //   순회 밖으로 나가지 않는다.
            cumulativeMain += axis.main(widthPx, heightPx)
            cumulativeMain += gapPx
        }
    }

    /**
     * 초기 fit 의 대상 상자 `(폭, 높이)` (px) 를 산출한다 — content 원점에서 시작하는 사각형으로,
     * 주축 길이는 **첫 page** 의 주축 길이, 교차축 길이는 **문서 교차축 최대 길이**다.
     *
     * - 상하: (문서 최대 폭, 첫 page 높이)
     * - 좌우: (첫 page 폭, 문서 최대 높이)
     *
     * fit-whole 초기 scale([TransformState.computeFitScale])과 중앙 배치([TransformState.centered])가
     * 같은 상자를 쓴다 — 상자의 중심이 곧 첫 page 의 중심이다(교차축은 중심축 정렬이라 첫 page
     * 중심이 문서 교차축 중심과 같다). 주축 누적 전체를 쓰지 않는 이유는 긴 문서에서 과축소되기
     * 때문이다 — pan / padding / culling 은 누적 크기를 쓴다.
     *
     * `pageSize` 는 실효 치수(가로 page 는 width > height 로 저장) 원값이다 — 별도 방향 개념이
     * 없으므로 ViewportManager 전 메서드가 이 값을 그대로 소비한다.
     *
     * 반환값은 **원값**이다. 노드 치수 예산 절사는 소비측(EditorCanvas) 의 파생이며 이 값 자체는
     * 절사되지 않는다. (renderer Spec §21 ⑧)
     *
     * @param document 산출 대상 [Document].
     * @param dpi 매체 dpi.
     * @return fit 상자 `(폭 px, 높이 px)`. 빈 pages 케이스는 `(0f, 0f)`.
     *
     * @see computeCumulativeContentHeightPx
     */
    override fun computeFitBoxPx(document: Document, dpi: Float): Pair<Float, Float> {
        val firstPage = document.pages.firstOrNull() ?: return Pair(0f, 0f)
        val firstMain = axis.main(pageWidthPx(firstPage, dpi), pageHeightPx(firstPage, dpi))
        val crossExtent = computeCrossExtentPx(document, dpi)
        return Pair(
            axis.xOf(main = firstMain, cross = crossExtent),
            axis.yOf(main = firstMain, cross = crossExtent)
        )
    }

    /**
     * [Document] / [TransformState] / [IntSize] 기반 transform clamp — 배율을 `[MIN_SCALE, MAX_SCALE]`
     * 로 자르고 offset 을 축 역할(주축 · 교차축 — [PageFlowAxis]) 마다 다른 규칙으로 clamp 한다. 상하는
     * 주축 = Y · 교차축 = X, 좌우는 주축 = X · 교차축 = Y 다.
     *
     * viewport 중앙 screen pivot forward 모델 (`screen = (c − offset)·scale + P·(1 − scale)`,
     * `Px = viewportW/2`, `Py = viewportH/2`) 위에서:
     *
     * - **주축** — 화면 중앙의 content 좌표가 문서 주축 범위 `[0, 주축 누적 길이]` 안
     *   ([TransformState.clampMainAxisOffset]). 배율과 무관하고 밴드가 비지 않으며, page 가장자리가
     *   화면 중앙까지 온다(화면 절반 여유). 짧은 문서도 주축으로 움직인다.
     * - **교차축** — `scale · 교차축 최대 길이 + 2 · 여유 ≤ viewport` 이면 중앙 수렴, 아니면 끝단에
     *   화면 여유([TransformState.CROSS_AXIS_EDGE_MARGIN_FACTOR] · viewport 교차축 길이)만큼 회색이
     *   보이는 데까지 pan([TransformState.clampCrossAxisOffset]). 맞춤 배율에서도 문서 교차축이 여유를 뺀
     *   화면에 다 들지 않으면 교차축으로 움직인다.
     *
     * 값이 바뀌지 않으면 입력 [TransformState] 인스턴스를 그대로 돌려준다(멱등 — 재-clamp 무write).
     *
     * @param document 렌더링 대상 [Document] (누적 · 교차축 최대 길이 산출 source).
     * @param transformState clamp 대상 [TransformState].
     * @param viewportSize viewport pixel 크기 — 0 이면 [transformState] 를 그대로 반환.
     * @param dpi 매체 dpi (content 영역 pixel 환산 + pan boundary 정합 source).
     * @return scale clamp + 축별 offset clamp 를 적용한 [TransformState].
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

        val clampedScale = transformState.scale.coerceIn(
            TransformState.MIN_SCALE,
            TransformState.MAX_SCALE
        )
        val rescaled = if (clampedScale != transformState.scale) {
            transformState.copy(scale = clampedScale)
        } else {
            transformState
        }

        val viewportWidthPx = viewportSize.width.toFloat()
        val viewportHeightPx = viewportSize.height.toFloat()
        // (Px, Py) = ViewportPivot.center(viewportSize) 직접 소비 (단일 SSoT).
        val pivotCenter = ViewportPivot.center(viewportSize)

        val constrainedMain = TransformState.clampMainAxisOffset(
            offsetPx = axis.main(rescaled.offsetX, rescaled.offsetY),
            contentLengthPx = computeMainExtentPx(document, dpi),
            pivotPx = axis.main(pivotCenter.x, pivotCenter.y)
        )
        val crossViewportPx = axis.cross(viewportWidthPx, viewportHeightPx)
        val constrainedCross = TransformState.clampCrossAxisOffset(
            offsetPx = axis.cross(rescaled.offsetX, rescaled.offsetY),
            contentLengthPx = computeCrossExtentPx(document, dpi),
            viewportLengthPx = crossViewportPx,
            pivotPx = axis.cross(pivotCenter.x, pivotCenter.y),
            scale = rescaled.scale,
            marginPx = TransformState.CROSS_AXIS_EDGE_MARGIN_FACTOR * crossViewportPx
        )

        val constrainedOffsetX = axis.xOf(main = constrainedMain, cross = constrainedCross)
        val constrainedOffsetY = axis.yOf(main = constrainedMain, cross = constrainedCross)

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
     * 문서 교차축 최대 길이가 바뀐 확대 상태에서 교차축 중심축을 고정한 채 clamp 를 재적용한다
     * (얇은 위임, [ViewportCalculator.constrainTransformKeepingCenterAxis]). 상하는 문서 최대 폭 ·
     * 가로 중심축, 좌우는 문서 최대 높이 · 세로 중심축이다.
     *
     * 보정량은 [halfDifferencePx] (새 교차축 최대 길이, [previousCrossExtentPx]) — [forEachPageOrigin]
     * 의 page 원점 교차축 성분 산출과 같은 식을 공유한다(DRY). [transformState] 의 교차축 offset 에
     * 그 보정을 더한 뒤 [constrainTransform] 을 그대로 통과시킨다 — 문서가 끝단 여유까지 viewport
     * 교차축 안에 들어 clamp 가 새 중앙값을 전면 대입하는 구간에서는 보정값이 그 대입에 흡수되어 무관해진다(옛
     * offset 을 기준 삼지 않으므로).
     *
     * 측정 게이트는 [constrainTransform] 의 (width<=0 || height<=0) 계약과 동일하다 — 본
     * 메서드가 그 계약을 상속한다.
     *
     * @see ViewportCalculator.constrainTransformKeepingCenterAxis
     */
    override fun constrainTransformKeepingCenterAxis(
        document: Document,
        transformState: TransformState,
        previousCrossExtentPx: Float,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) {
            return transformState
        }
        val shift = halfDifferencePx(computeCrossExtentPx(document, dpi), previousCrossExtentPx)
        val mainOffset = axis.main(transformState.offsetX, transformState.offsetY)
        val crossOffset = axis.cross(transformState.offsetX, transformState.offsetY) + shift
        val shifted = transformState.copy(
            offsetX = axis.xOf(main = mainOffset, cross = crossOffset),
            offsetY = axis.yOf(main = mainOffset, cross = crossOffset)
        )
        return constrainTransform(
            document = document,
            transformState = shifted,
            viewportSize = viewportSize,
            dpi = dpi
        )
    }

    /**
     * fit-whole 배율 초기 배치 [TransformState] 산출 — 목표점은 뷰포트 앵커 지점, 앵커가
     * 없으면 첫 페이지 중앙 (얇은 위임, [ViewportCalculator.computeInitialTransform]).
     *
     * fit 상자 = [computeFitBoxPx] (document, dpi) — 첫 page 의 주축 길이 × 문서 교차축 최대 길이
     * — 를 재사용 (DRY / SSoT) 하여 (1) [TransformState.computeFitScale] 로 그 상자 전체가
     * 가로·세로 모두 viewport 안에 들어오는 fit-whole scale 을 산출하고, (2) 그 scale 로
     * [TransformState.centered] 양축 중앙 배치(상자 중심 = 첫 page 중심)에 위임한 뒤, (3) [anchor]
     * 가 있으면 그 배치의 offsetX·offsetY 만 [anchorContentPointPx] 가 해상한 앵커 지점을 pivot 에
     * 두는 값으로 바꾸고(scale 불변), (4) [constrainTransform] 정합 (clamp) 을 적용하여 반환한다.
     * fit 상자는 fit scale 과 중앙 offset 양쪽에서 같은 값을 공유한다 (SSoT).
     *
     * [viewportSize][IntSize] 의 width <= 0 또는 height <= 0 또는 fit 상자 폭 <= 0 이면
     * [TransformState.IDENTITY] 를 반환한다 (측정 전 / 퇴화 프레임 / 빈 문서 no-op). 측정 차원
     * 가드는 [constrainTransform] 의 (width <= 0 || height <= 0) 계약과 대칭이다 — 퇴화 측정
     * 프레임에서 비-clamp transform 누출을 차단한다. 게이트 통과 후 fit 상자의 두 변은 항상 > 0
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
     * @param dpi 매체 dpi (fit 상자 환산 + clamp boundary 정합 source).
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
        val (fitWidthPx, fitHeightPx) = computeFitBoxPx(document, dpi)
        if (fitWidthPx <= 0f) return TransformState.IDENTITY
        val viewportWidthPx = viewportSize.width.toFloat()
        val viewportHeightPx = viewportSize.height.toFloat()
        val fitScale = TransformState.computeFitScale(
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            fitWidthPx = fitWidthPx,
            fitHeightPx = fitHeightPx
        )
        val centered = TransformState.IDENTITY.centered(
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            fitWidthPx = fitWidthPx,
            fitHeightPx = fitHeightPx,
            scale = fitScale
        )
        val target = anchor
            ?.let { anchorContentPointPx(document, it, dpi) }
            ?.let { anchorContentPx -> placeContentPointAtCenter(centered, anchorContentPx, viewportSize) }
            ?: centered
        return constrainTransform(document, target, viewportSize, dpi)
    }

    /**
     * 앵커 중앙 배치 — [anchor] 지점을 이 산출점의 축 배치에서 화면 중앙에 두고 배율은 [scale]
     * 그대로 쓴다 (얇은 위임, [ViewportCalculator.computeAnchorCenteredTransform] — 방향 전환과 페이지
     * 명령 뒤 화면 유지가 부른다).
     *
     * 앵커 해상([anchorContentPointPx])과 목표점 산식([placeContentPointAtCenter])은
     * [computeInitialTransform] 의 앵커 갈래와 같은 함수다 — 다른 점은 배율이 fit-whole 이 아니라
     * 호출 직전 배율이라는 것뿐이다. 결과는 [constrainTransform] 을 지난다.
     *
     * [viewportSize] 의 width 또는 height <= 0(측정 전), 또는 빈 [Document.pages] 이면
     * [TransformState.IDENTITY].
     *
     * @see ViewportCalculator.computeAnchorCenteredTransform
     */
    override fun computeAnchorCenteredTransform(
        document: Document,
        anchor: ViewportAnchor,
        scale: Float,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return TransformState.IDENTITY
        val anchorContentPx = anchorContentPointPx(document, anchor, dpi) ?: return TransformState.IDENTITY
        val base = TransformState(scale = scale.coerceIn(TransformState.MIN_SCALE, TransformState.MAX_SCALE))
        return constrainTransform(document, placeContentPointAtCenter(base, anchorContentPx, viewportSize), viewportSize, dpi)
    }

    /**
     * [base] 의 offset 을 content 점 [contentPointPx] 가 화면 중앙(pivot)에 오는 값으로 바꾼다(배율
     * 불변). 두 축 모두 [TransformState.segmentCenterOffset]`(c, 0, 그 축 viewport 길이)` 다 — 목표점 =
     * pivot 이라 배율 항이 소거되는 중앙 배치를 점 하나(길이 0 구간)에 적용한 것이다.
     */
    private fun placeContentPointAtCenter(base: TransformState, contentPointPx: PointPx, viewportSize: IntSize): TransformState {
        return base.copy(
            offsetX = TransformState.segmentCenterOffset(
                segmentStartPx = contentPointPx.x,
                segmentLengthPx = 0f,
                viewportLengthPx = viewportSize.width.toFloat()
            ),
            offsetY = TransformState.segmentCenterOffset(
                segmentStartPx = contentPointPx.y,
                segmentLengthPx = 0f,
                viewportLengthPx = viewportSize.height.toFloat()
            )
        )
    }

    /**
     * [anchor] 가 가리키는 페이지 지점을 content pixel 좌표로 해상한다
     * ([computeInitialTransform] 의 앵커 목표점 · [computeAnchorCenteredTransform] 산출 전용).
     *
     * 페이지 해상 순서 — ① [anchor].[ViewportAnchor.pageId] 로 [document] 안에서 찾는다.
     * ② 없으면 [anchor].[ViewportAnchor.pageIndex] 를 `[0, document.pages.lastIndex]` 로
     * clamp 해 그 순번의 페이지를 쓴다. [document] 의 [Document.pages] 가 비어 있으면 null
     * (해상 대상 자체가 없음).
     *
     * 해상된 페이지 위에서 [anchor].[ViewportAnchor.point] 를 그 페이지 사각형으로
     * [PointEMU.clampTo] 한 뒤(페이지 밖 저장값 방어), **주축 성분만** 그 page 주축 길이에서 content 1 px
     * ([ANCHOR_MAIN_AXIS_END_INSET_PX] 의 EMU 환산) 안쪽까지로 다시 자른다. 그 다음
     * [pageLocalToContentPx] 로 content pixel 화한다 — [pageLocalEmuToScreenPx] 의 page-local →
     * content 원점 가산 산식을 그대로 공유한다(DRY).
     *
     * 주축 끝 1 px 안쪽인 이유: 주축 끝 변의 점은 그 page 소속 띠의 반열린 끝(마지막 page 면 문서 주축 끝,
     * 아니면 다음 page 와의 간격 중간점 — [screenPixelToPageLocalEMU])에 가까운 content 좌표라, 그 점을 화면
     * 중앙에 둔 배치에서 float 반올림이 띠 경계를 넘기면 현재 페이지(소속 띠 판정)와 이탈 캡처가 그 page 가
     * 아닌 쪽을 고른다. 안쪽 1 px 는 그 경계와의 거리를 반올림 오차보다 크게 남긴다. 이탈 캡처가 교차축 회색 위의
     * 중앙을 page 변으로 접은 점이 축을 바꾼 뒤 이 주축 끝 변이 되는 경로가 대표다. 1 EMU 가 아니라 1 px 인 이유는 float32 content 좌표
     * 해상도다 — dpi 254 에서 1 EMU 는 0.000278 px 인데 content 4,096 px 이상에서 float32 간격이
     * 0.000488 px 이상이라 원점 가산에서 반올림으로 사라진다. 1 px 는 content 약 100만 px 까지 남는다.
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
        val pageSize = page.pageSettings.pageSize
        val clampedPoint = anchor.point.clampTo(pageSize.toRectEMU())
        val mainLengthEmu = axis.main(pageSize.widthEmu, pageSize.heightEmu)
        val endInsetEmu = CoordinateSystem.pixelToEMU(ANCHOR_MAIN_AXIS_END_INSET_PX, dpi)
        val main = axis.main(clampedPoint.x, clampedPoint.y).coerceAtMost((mainLengthEmu - endInsetEmu).coerceAtLeast(0L))
        val cross = axis.cross(clampedPoint.x, clampedPoint.y)
        val insetPoint = PointEMU(axis.xOf(main = main, cross = cross), axis.yOf(main = main, cross = cross))
        return pageLocalToContentPxOn(document, page.id, insetPoint, dpi)
    }

    /**
     * page-local EMU 좌표를 [pageId] 의 원점 위 content pixel 로 놓는다 — 원점을 [pageOriginContentPx]
     * 로 찾고, 합성은 위치 계산 권위 [com.starpiece.docunote.presentation.layout.pageLocalToContentPx] 에
     * 맡긴다. [pageLocalEmuToScreenPx] (pageId 키 overload) 의 1~2 단계이며, [anchorContentPointPx] 와
     * [pageLocalEmuToScreenPx] 가 이 산출점을 공유한다.
     *
     * @param document 원점 조회 대상 [Document].
     * @param pageId [point] 가 속한 page 의 [PageId].
     * @param point page-local EMU 좌표.
     * @param dpi 매체 dpi.
     * @return content pixel [PointPx], 또는 null([pageId] 가 [Document.pages] 에 없음).
     *
     * @see pageOriginContentPx
     */
    private fun pageLocalToContentPxOn(document: Document, pageId: PageId, point: PointEMU, dpi: Float): PointPx? {
        val origin = pageOriginContentPx(document, pageId, dpi) ?: return null
        return pageLocalToContentPx(point, origin, dpi)
    }

    /**
     * viewport 중앙이 가리키는 문서 지점을 [ViewportAnchor] 로 캡처한다 (얇은 위임,
     * [InputCoordinateResolver.captureViewportAnchor]).
     *
     * pivot = [ViewportPivot.center] ([viewportSize]) 을 pointer 좌표로도 transformOrigin
     * provider 로도 그대로 [screenPixelToNearestPageLocalEMU] 에 넘긴다 — 화면 중앙 자체를
     * 해상하는 호출이다. 최근접 해상이라 화면 중앙이 문서 주축 범위의 끝값(문서 끝까지 민 상태 —
     * 반열린 소속 판정의 밖)이나 float 오차로 범위 밖에 놓여도 가까운 끝 page 로 귀속된다. null 은
     * 빈 [Document.pages] 뿐이다. hit page 를 [document] 안 순번으로 찾아 [ViewportAnchor.pageIndex]
     * 로 함께 담는다 (hit 은 [Document.pages] 에서 나오므로 순번은 항상 발견된다).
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
        val hit = screenPixelToNearestPageLocalEMU(
            document = document,
            screenX = pivot.x,
            screenY = pivot.y,
            dpi = dpi,
            transformStateProvider = { transformState },
            transformOriginScreenXProvider = { pivot.x },
            transformOriginScreenYProvider = { pivot.y }
        ) ?: return null
        val pageIndex = document.pages.indexOfFirst { it.id == hit.pageId }
        return ViewportAnchor(pageId = hit.pageId, pageIndex = pageIndex, point = hit.point)
    }

    /**
     * viewport 중앙을 [pageId] 페이지의 page-local 점으로 캡처한다 (얇은 위임,
     * [InputCoordinateResolver.captureViewportAnchorOn]).
     *
     * pivot = [ViewportPivot.center] ([viewportSize]) 을 pointer 좌표로도 transformOrigin provider 로도
     * 그대로 [screenPixelToOwnerPageLocalEMU] 에 넘긴다 — [captureViewportAnchor] 와 같은 화면 중앙
     * 해상이고, 기준 페이지만 호출자가 고른다. 점은 자르지 않는다.
     *
     * [viewportSize] 의 width 또는 height <= 0(측정 전)이거나 [pageId] 가 [document] 에 없으면 null.
     */
    override fun captureViewportAnchorOn(
        document: Document,
        pageId: PageId,
        transformState: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): ViewportAnchor? {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return null
        val pageIndex = document.pages.indexOfFirst { it.id == pageId }
        if (pageIndex < 0) return null
        val pivot = ViewportPivot.center(viewportSize)
        val point = screenPixelToOwnerPageLocalEMU(
            document = document,
            screenX = pivot.x,
            screenY = pivot.y,
            ownerPageId = pageId,
            dpi = dpi,
            transformStateProvider = { transformState },
            transformOriginScreenXProvider = { pivot.x },
            transformOriginScreenYProvider = { pivot.y }
        ) ?: return null
        return ViewportAnchor(pageId = pageId, pageIndex = pageIndex, point = point)
    }

    /**
     * 대상 page 를 viewport 의 **주축** 중앙에 배치하는 [TransformState] 산출 (얇은 위임).
     *
     * 주축 구간 = [pageOriginContentPx] 의 주축 성분([forEachPageOrigin] SSoT 재사용 — 신규 누적 loop
     * 없음)부터 [targetPageId] 의 주축 길이만큼이다. 이 구간을 [TransformState.segmentCenterOffset] 에
     * 넘겨 주축 offset 을 얻고, [currentTransform] 의 교차축 offset · scale 은 보존한 뒤
     * [constrainTransform] 으로 clamp 한다([computeInitialTransform] 의 "도메인 산식 위임 +
     * constrainTransform 정합" 과 동형). 교차축 보존은 교차축 위치 보존 계약(크기가 다른 page 로
     * 점프해도 화면 교차축 위치는 바뀌지 않는다)의 귀결이다 — 상하는 가로 위치 보존이다. 주축
     * clamp 는 화면 중앙이 문서 안에 있기만 하면 되므로 첫 · 끝 page 도 정확히 가운데에 놓인다.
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
        val origin = pageOriginContentPx(document, targetPageId, dpi) ?: return currentTransform
        // firstOrNull + no-op — 미발견 처분을 pageOriginContentPx 의 null 계약과 같은 형태로 맞춘다.
        //   first{} 였다면 그 계약이 바뀌는 순간 no-op 이 NoSuchElementException 으로 전이된다.
        val targetPage = document.pages.firstOrNull { it.id == targetPageId } ?: return currentTransform
        val mainOffset = TransformState.segmentCenterOffset(
            segmentStartPx = axis.main(origin.x, origin.y),
            segmentLengthPx = axis.main(pageWidthPx(targetPage, dpi), pageHeightPx(targetPage, dpi)),
            viewportLengthPx = axis.main(viewportSize.width.toFloat(), viewportSize.height.toFloat())
        )
        val crossOffset = axis.cross(currentTransform.offsetX, currentTransform.offsetY)
        val target = currentTransform.copy(
            offsetX = axis.xOf(main = mainOffset, cross = crossOffset),
            offsetY = axis.yOf(main = mainOffset, cross = crossOffset)
        )
        return constrainTransform(document, target, viewportSize, dpi)
    }

    /**
     * page-local EMU 사각형을 여백 밴드([TransformState.FOLLOW_EDGE_INSET_FACTOR] 만큼 각 축 양 끝을
     * 들여놓은 가시 영역) 안으로 축별 최소 이동으로 들여오는 [TransformState] 산출 (얇은 위임).
     *
     * 사각형 px = 위치 계산 권위 [pageLocalRectToContentPx] 로 rectPageLocal 을 page 원점([pageOriginContentPx]
     * 의 2D 값 — [forEachPageOrigin] SSoT 재사용) 위에 놓은 content px(page 치수 환산과 같은 dpi). 이를
     * [TransformState.bringRectIntoViewOffset] 에 viewport 크기 + [ViewportPivot.center] pivot 과 함께
     * 넘겨 축별 정렬 offset 을 얻는다. 두 축 모두 이미 여백 밴드 안이면 [currentTransform] 그대로,
     * 아니면 이탈한 축만 바꾸고 scale 은 보존한 뒤 [constrainTransform] 으로 clamp 한다
     * ([computePageJumpTransform] 과 동형 합성). 커서 추종과 Undo/Redo 되돌림 노출이 이 산출 하나를
     * 쓰며, 두 페이지 배열 축 모두 양축으로 움직인다.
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
        val origin = pageOriginContentPx(document, pageId, dpi) ?: return currentTransform
        val pivot = ViewportPivot.center(viewportSize)
        val rectContentPx = pageLocalRectToContentPx(rectPageLocal, origin, dpi)
        val (targetOffsetX, targetOffsetY) = currentTransform.bringRectIntoViewOffset(
            rectLeftPx = rectContentPx.left,
            rectTopPx = rectContentPx.top,
            rectRightPx = rectContentPx.right,
            rectBottomPx = rectContentPx.bottom,
            viewportWidthPx = viewportSize.width.toFloat(),
            viewportHeightPx = viewportSize.height.toFloat(),
            transformOriginX = pivot.x,
            transformOriginY = pivot.y
        )
        if (targetOffsetX == null && targetOffsetY == null) return currentTransform
        val target = currentTransform.copy(
            offsetX = targetOffsetX ?: currentTransform.offsetX,
            offsetY = targetOffsetY ?: currentTransform.offsetY
        )
        return constrainTransform(document, target, viewportSize, dpi)
    }

    // ==============================
    // Screen-pixel -> Page-local EMU 변환
    // ==============================

    /**
     * screen pixel 좌표(viewport-local)를 [PageLocalHit] (대상 [PageId] +
     * page-local [PointEMU]) 로 변환한다.
     *
     * 변환 흐름:
     * 1. [transformStateProvider] invoke -> [TransformState.screenToContent] inverse 로
     *    screen space -> content space 환산.
     * 2. [forEachPageOrigin] 순회로 hit page 검색 — 주축 **소속 띠** 판정. page 는 교차축에서 자기 원점부터
     *    자기 교차축 길이만큼 존재하므로 소속은 주축만으로 정한다. 띠는 page 주축 구간 `[pageStart, pageEnd)`
     *    를 이웃한 page 와의 간격 중간점까지 넓힌 반열린 구간이다 — 시작은 첫 page 면 `pageStart`, 아니면
     *    [PageGap.bandStartMainPx]`(pageStart, dpi)`, 끝은 마지막 page 면 `pageEnd`, 아니면
     *    [PageGap.bandStartMainPx]`(pageEnd + 간격, dpi)`(다음 page 원점과 같은 float 연산이라 다음 띠 시작과 비트
     *    단위로 같다 — 두 띠 사이에 틈 · 겹침이 없다). 띠 안이지만 page 주축 구간 밖이면 간격 안이다
     *    ([PageLocalHit.inPageGap]).
     * 3. Page-local 주축 pixel 좌표 산출 (원점 주축 성분 평행 이동 — subtract-then-convert, 간격 안이면 음수 ·
     *    길이 초과 — 아래 5 의 clamp 가 page 변에 붙인다). 교차축은
     *    EMU 화 이후 원점 교차축 성분을 감산한다 (convert-then-subtract — 아래 4).
     * 4. [CoordinateSystem.pixelToEMU] 로 page-local pixel -> EMU 환산. 교차축은
     *    `pixelToEMU(unzoomed 교차축) − pixelToEMU(origin 교차축)` ([screenPixelToOwnerPageLocalEMU] 와
     *    같은 순서라 in-page 교차축 정확 동치). 상하는 주축 = Y(px 차 후 EMU 화) · 교차축 = X(EMU 화
     *    후 차)다.
     * 5. Page width/height 안으로 clamp ([PointEMU.clampTo] — 도형 그리기 끝점의 owner 사각형
     *    clamp 와 공유하는 산출점).
     *
     * @param document 대상 [Document].
     * @param screenX pointer event X 좌표 (px, screen space).
     * @param screenY pointer event Y 좌표 (px, screen space).
     * @param dpi 매체 dpi.
     * @param transformStateProvider [TransformState] 를 제공하는 lambda. 매 호출 fresh read
     *   보장 (closure stale capture 차단).
     * @param transformOriginScreenXProvider 화면 변환 layer pivot X in screen
     *   pixels (Px = viewportWidth / 2). [TransformState.screenToContent] inverse 에 직접 공급.
     * @param transformOriginScreenYProvider 화면 변환 layer pivot Y in screen
     *   pixels (Py = viewportHeight / 2). [TransformState.screenToContent] inverse 에 직접 공급.
     * @return [PageLocalHit], 또는 null (문서 주축 범위 `[0, 주축 누적 길이)` 밖 — 간격은 범위 안이다).
     *
     * @see PageLocalHit
     * @see CoordinateSystem.pixelToEMU
     * @see TransformState.screenToContent
     */
    override fun screenPixelToPageLocalEMU(
        document: Document,
        screenX: Float,
        screenY: Float,
        dpi: Float,
        transformStateProvider: () -> TransformState,
        transformOriginScreenXProvider: () -> Float,
        transformOriginScreenYProvider: () -> Float
    ): PageLocalHit? {
        if (document.pages.isEmpty()) return null

        val transformState = transformStateProvider()

        // provider 가 화면 변환 layer pivot 을 screen pixels (Px = viewportWidth/2,
        // Py = viewportHeight/2) 로 직접 공급한다. screenToContent inverse 가 동일 screen-px pivot
        // 을 소비하므로 환산 없이 그대로 전달한다.
        val transformOriginX = transformOriginScreenXProvider()
        val transformOriginY = transformOriginScreenYProvider()

        val (unzoomedX, unzoomedY) = transformState.screenToContent(
            screenX,
            screenY,
            transformOriginX,
            transformOriginY
        )

        val unzoomedMain = axis.main(unzoomedX, unzoomedY)
        val unzoomedCross = axis.cross(unzoomedX, unzoomedY)

        val lastIndex = document.pages.lastIndex
        val gapPx = PageGap.contentPx(dpi)
        var index = 0
        forEachPageOrigin(document, dpi) { page, originXPx, originYPx, widthPx, heightPx ->
            val pageStart = axis.main(originXPx, originYPx)
            val pageEnd = pageStart + axis.main(widthPx, heightPx)
            val bandStart = if (index == 0) pageStart else PageGap.bandStartMainPx(pageStart, dpi)
            val bandEnd = if (index == lastIndex) pageEnd else PageGap.bandStartMainPx(pageEnd + gapPx, dpi)
            index++

            if (unzoomedMain >= bandStart && unzoomedMain < bandEnd) {
                val localMainPx = unzoomedMain - pageStart

                val rawEmuMain = CoordinateSystem.pixelToEMU(localMainPx, dpi)
                val rawEmuCross = CoordinateSystem.pixelToEMU(unzoomedCross, dpi) -
                    CoordinateSystem.pixelToEMU(axis.cross(originXPx, originYPx), dpi)

                val clamped = PointEMU(
                    axis.xOf(main = rawEmuMain, cross = rawEmuCross),
                    axis.yOf(main = rawEmuMain, cross = rawEmuCross)
                ).clampTo(page.pageSettings.pageSize.toRectEMU())

                return PageLocalHit(
                    pageId = page.id,
                    point = clamped,
                    inPageGap = unzoomedMain < pageStart || unzoomedMain >= pageEnd
                )
            }
        }

        return null
    }

    /**
     * screen pixel 좌표를 **가장 가까운 page** 의 [PageLocalHit] 로 해상한다 — 문서 주축 범위 안(간격 포함)이면
     * [screenPixelToPageLocalEMU] 와 같고, 문서 주축 범위 밖이면 주축 부호로 첫/끝 page 에 귀속한다
     * ([InputCoordinateResolver.screenPixelToNearestPageLocalEMU]).
     *
     * 1. [screenPixelToPageLocalEMU] 가 hit 을 내면 그대로 반환한다(같은 산출 · 같은 clamp · 같은 간격 표지).
     * 2. null 이면 같은 [TransformState.screenToContent] inverse 로 content 좌표를 구해, 주축 성분이
     *    `0` 미만이면 첫 page, 그 밖(문서 주축 끝 이상)이면 마지막 page 를 고른다.
     * 3. 그 page 기준 owner page-local 좌표([screenPixelToOwnerPageLocalEMU] — clamp 없음)를 그
     *    page 사각형으로 [PointEMU.clampTo] 한다. 문서 밖은 간격이 아니므로 [PageLocalHit.inPageGap] 은 false 다.
     *
     * 빈 [Document.pages] 만 null 이다.
     *
     * @see InputCoordinateResolver.screenPixelToNearestPageLocalEMU
     */
    override fun screenPixelToNearestPageLocalEMU(
        document: Document,
        screenX: Float,
        screenY: Float,
        dpi: Float,
        transformStateProvider: () -> TransformState,
        transformOriginScreenXProvider: () -> Float,
        transformOriginScreenYProvider: () -> Float
    ): PageLocalHit? {
        screenPixelToPageLocalEMU(
            document,
            screenX,
            screenY,
            dpi,
            transformStateProvider,
            transformOriginScreenXProvider,
            transformOriginScreenYProvider
        )?.let { return it }
        if (document.pages.isEmpty()) return null

        val (unzoomedX, unzoomedY) = transformStateProvider().screenToContent(
            screenX,
            screenY,
            transformOriginScreenXProvider(),
            transformOriginScreenYProvider()
        )
        // 주축 구간 판정 null = 문서 주축 범위 밖 — 주축 부호로 끝 page 를 고른다.
        val endPage = if (axis.main(unzoomedX, unzoomedY) < 0f) document.pages.first() else document.pages.last()
        val local = screenPixelToOwnerPageLocalEMU(
            document,
            screenX,
            screenY,
            endPage.id,
            dpi,
            transformStateProvider,
            transformOriginScreenXProvider,
            transformOriginScreenYProvider
        ) ?: return null
        return PageLocalHit(
            pageId = endPage.id,
            point = local.clampTo(endPage.pageSettings.pageSize.toRectEMU())
        )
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
     * [screenPixelToPageLocalEMU] 의 단계별 정확한 역이다). 단계 대응:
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
        val contentPoint = pageLocalToContentPxOn(document, pageId, anchor, dpi) ?: return null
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
     * screen pixel 좌표(viewport-local)를 content-global unzoomed EMU [PointEMU] 로
     * 변환한다 (inverse).
     *
     * [screenPixelToPageLocalEMU] 와 동일한 [TransformState.screenToContent] pivot 흡수를
     * 재사용하되, per-page banding (페이지 원점 감산) 과 page bound clamp 를 적용하지 않고
     * unzoomed content 좌표를 곧바로 [CoordinateSystem.pixelToEMU] 로 EMU 화한다:
     *
     * 1. [transformStateProvider] invoke -> [TransformState.screenToContent] inverse (pivot 흡수).
     * 2. [CoordinateSystem.pixelToEMU] 로 unzoomed content pixel -> content-global EMU (X·Y 모두).
     *
     * page 경계에서 좌표공간이 전환되지 않는 단일 연속 좌표이므로 owner≠band element 이동의
     * frame-delta / total-delta 를 원점·clamp 왜곡 없이 산출한다. 문서 주축 범위 밖(상하는 첫 page 위 /
     * 마지막 page 아래)도 같은 연속 좌표(음수 Y / 문서 높이 이상 Y)를 낸다 — 계약은
     * [InputCoordinateResolver.screenPixelToContentGlobalEMU] "null 의미".
     *
     * @param document 대상 [Document]. 빈 pages 는 null.
     * @param screenX pointer event X 좌표 (px, screen space).
     * @param screenY pointer event Y 좌표 (px, screen space).
     * @param dpi 매체 dpi.
     * @param transformStateProvider [TransformState] 를 제공하는 lambda. 매 호출 fresh read
     *   보장 (closure stale capture 차단).
     * @param transformOriginScreenXProvider 화면 변환 layer pivot X in screen
     *   pixels (Px = viewportWidth / 2). [screenPixelToPageLocalEMU] 와 동일 pivot 공유.
     * @param transformOriginScreenYProvider 화면 변환 layer pivot Y in screen
     *   pixels (Py = viewportHeight / 2). [screenPixelToPageLocalEMU] 와 동일 pivot 공유.
     * @return content-global unzoomed [PointEMU], 또는 null (빈 pages).
     *
     * @see screenPixelToPageLocalEMU
     * @see pageLocalToContentGlobalEMU
     * @see CoordinateSystem.pixelToEMU
     * @see TransformState.screenToContent
     */
    override fun screenPixelToContentGlobalEMU(
        document: Document,
        screenX: Float,
        screenY: Float,
        dpi: Float,
        transformStateProvider: () -> TransformState,
        transformOriginScreenXProvider: () -> Float,
        transformOriginScreenYProvider: () -> Float
    ): PointEMU? {
        if (document.pages.isEmpty()) return null

        val transformState = transformStateProvider()

        // screenPixelToPageLocalEMU 와 동일 screen-px pivot 소비 (환산 없이 그대로 전달).
        val transformOriginX = transformOriginScreenXProvider()
        val transformOriginY = transformOriginScreenYProvider()

        val (unzoomedX, unzoomedY) = transformState.screenToContent(
            screenX,
            screenY,
            transformOriginX,
            transformOriginY
        )

        // per-page banding / clamp 미적용 — unzoomed content pixel 을 곧바로 EMU 화. 문서 주축 누적
        //   extent 밖도 그대로 잇는다(문서 밖 판정은 screenPixelToPageLocalEMU 의 band null 이 맡는다).
        val globalX = CoordinateSystem.pixelToEMU(unzoomedX, dpi)
        val globalY = CoordinateSystem.pixelToEMU(unzoomedY, dpi)

        return PointEMU(globalX, globalY)
    }

    /**
     * Screen pixel(viewport-local) -> [ownerPageId] 기준 page-local unclamped EMU (inverse).
     *
     * [screenPixelToContentGlobalEMU] (연속 content-global 공간) 에서 [ownerPageId] 의 원점
     * ([pageOriginContentPx]) 을 EMU 로 감산하는 순수 합성이다 (신규 산식 없음, X·Y 모두
     * convert-then-subtract). band-search·clamp 미적용이라 owner page 밖 (음수 / page 초과)
     * 좌표도 절단 없이 산출한다. [pageLocalToContentGlobalEMU]([ownerPageId], ...) 의 역이며,
     * 문서 주축 범위 밖(상하는 위 · 아래 밖)도 좌표를 낸다. null 은 빈 pages / [ownerPageId] 미발견뿐이다.
     *
     * @see InputCoordinateResolver.screenPixelToOwnerPageLocalEMU
     */
    override fun screenPixelToOwnerPageLocalEMU(
        document: Document,
        screenX: Float,
        screenY: Float,
        ownerPageId: PageId,
        dpi: Float,
        transformStateProvider: () -> TransformState,
        transformOriginScreenXProvider: () -> Float,
        transformOriginScreenYProvider: () -> Float
    ): PointEMU? {
        // 연속 content-global (clamp 없음 · 문서 주축 범위 밖 포함). 빈 pages 면 null.
        val global = screenPixelToContentGlobalEMU(
            document,
            screenX,
            screenY,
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
        // 순서다(X 성분은 [screenPixelToPageLocalEMU] 와 같은 순서).
        return PointEMU(global.x - originXEmu, global.y - originYEmu)
    }

    /**
     * Page-local EMU 좌표를 content-global unzoomed EMU [PointEMU] 로 변환한다 (forward).
     *
     * [pageLocalEmuToScreenPx] 와 동일한 [pageOriginContentPx] SSoT 로 [pageId] 의 원점을 얻어,
     * [screenPixelToContentGlobalEMU] inverse 의 EMU 화 지점 (screen 변환 직전) 까지만 되돌린다:
     *
     * 1. [pageId] 의 원점 `origin = pageOriginContentPx(pageId)`.
     * 2. 주축: `content = emuToPixel(local 주축) + origin 주축` 을 [CoordinateSystem.pixelToEMU] 로
     *    content-global EMU 환산 — inverse 와 동일 px 누적 순서라 round-trip 정합한다.
     * 3. 교차축: `global = local 교차축 + pixelToEMU(origin 교차축)` — EMU 도메인 가산 한 단계.
     *    주축과 같은 px 왕복 형태를 쓰면 교차축 크기가 같은 문서(원점 교차축 성분이 0)에서도
     *    `pixelToEMU(emuToPixel(x))` 절삭 왕복이 끼어 비트 동일 보존이 깨지므로 교차축은 이 형태를
     *    쓰지 않는다. 상하는 주축 = Y(px 왕복) · 교차축 = X(EMU 가산)다.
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
     * @see screenPixelToContentGlobalEMU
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

        val localMainPx = CoordinateSystem.emuToPixel(axis.main(localPoint.x, localPoint.y), dpi)
        val contentMain = localMainPx + axis.main(origin.x, origin.y)
        val globalMain = CoordinateSystem.pixelToEMU(contentMain, dpi)

        // 교차축은 EMU 도메인 가산 — 교차축 크기 동일 문서에서 px 왕복 절삭 없이 비트 동일 보존.
        val originCrossEmu = CoordinateSystem.pixelToEMU(axis.cross(origin.x, origin.y), dpi)
        val globalCross = axis.cross(localPoint.x, localPoint.y) + originCrossEmu
        return PointEMU(
            axis.xOf(main = globalMain, cross = globalCross),
            axis.yOf(main = globalMain, cross = globalCross)
        )
    }

    /**
     * 두 page 원점의 차 `from − to` 를 EMU 로 산출한다
     * ([InputCoordinateResolver.pageOriginDeltaEmu]).
     *
     * 환산 순서는 [pageLocalToContentGlobalEMU] 와 같은 역할 기준이다 — 교차축은 각 원점을 EMU 로
     * 바꾼 뒤 차(EMU 공간 차), 주축은 px 차를 구한 뒤 EMU 로 바꾼다. 상하는
     * `(pixelToEMU(from.x) − pixelToEMU(to.x), pixelToEMU(from.y − to.y))` 다.
     *
     * @param document 원점 조회 대상 [Document].
     * @param fromPageId 차의 피감수 page.
     * @param toPageId 차의 감수 page.
     * @param dpi 매체 dpi.
     * @return `origin(from) − origin(to)` (EMU), 또는 null(어느 한쪽 page 미발견).
     */
    override fun pageOriginDeltaEmu(document: Document, fromPageId: PageId, toPageId: PageId, dpi: Float): PointEMU? {
        val from = pageOriginContentPx(document, fromPageId, dpi) ?: return null
        val to = pageOriginContentPx(document, toPageId, dpi) ?: return null
        val deltaCross = CoordinateSystem.pixelToEMU(axis.cross(from.x, from.y), dpi) -
            CoordinateSystem.pixelToEMU(axis.cross(to.x, to.y), dpi)
        val deltaMain = CoordinateSystem.pixelToEMU(axis.main(from.x, from.y) - axis.main(to.x, to.y), dpi)
        return PointEMU(
            axis.xOf(main = deltaMain, cross = deltaCross),
            axis.yOf(main = deltaMain, cross = deltaCross)
        )
    }

    /**
     * [pageId] 의 page 원점(page-local `(0, 0)` 이 content 좌표에서 갖는 위치) 을 반환한다.
     *
     * [forEachPageOrigin] 의 유일한 누적 순회를 위임 노출한다 — 주축 성분은 [pageId] 앞선 page
     * 들의 주축 길이와 그 사이 간격의 누적, 교차축 성분은 문서 교차축 최대 길이 중심축 정렬이다(상하: x 중심축 ·
     * y 누적). [getPageViewports] · [pageLocalEmuToScreenPx] ·
     * [pageLocalToContentGlobalEMU] · [screenPixelToOwnerPageLocalEMU] 가 이 값을 공유한다
     * (DRY — 누적 loop 를 복제하지 않는다). [pageId] 가 [Document.pages] 에 없으면 null.
     *
     * `inline` [forEachPageOrigin] 위에서 id 일치 시 non-local `return` 한다 — 별도 결과 변수 없이
     * 첫 일치에서 즉시 반환.
     */
    override fun pageOriginContentPx(document: Document, pageId: PageId, dpi: Float): PointPx? {
        forEachPageOrigin(document, dpi) { page, originXPx, originYPx, _, _ ->
            if (page.id == pageId) return PointPx(originXPx, originYPx)
        }
        return null
    }

    /**
     * EMU [Long] -> pixel 길이 변환 helper (page 치수 환산 전용).
     *
     * [CoordinateSystem.emuToPixel] 에 위임한다. 호출 site 가독성(치수 변환 의도 명시)을 위해 보존 —
     * page height/width 산출([computeCumulativeContentHeightPx] 등)이 이 helper 하나를 공유한다.
     */
    private fun emuLongToPixel(emuLong: Long, dpi: Float): Float {
        return CoordinateSystem.emuToPixel(emuLong, dpi)
    }

    private companion object {
        /**
         * 앵커 해상에서 주축 끝 변의 점을 그 page 안에 남기는 안쪽 여유 (content px) —
         * [anchorContentPointPx] 가 이 값을 dpi 로 EMU 환산해 주축 성분 상한에서 뺀다.
         */
        const val ANCHOR_MAIN_AXIS_END_INSET_PX = 1f
    }
}

// PageLocalHit 는 InputCoordinateResolver.kt 에 동반 선언된다.
