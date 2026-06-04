package com.starpiece.docunote.presentation.rendering

import androidx.compose.ui.unit.IntSize
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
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
     * 가시 영역 안 [Page][com.starpiece.docunote.domain.document.model.Page] 들을 page-local
     * clip rect 와 함께 산출한다.
     *
     * 본 메서드는 [Document.pages] 를 평탄 (flat) sequence 로 순회하며 cumulative top Y
     * (페이지 간 vertical advance) 를 누적한다. 각 Page 의 높이는
     * `pageSettings.pageSize.heightEmu / EMU_PER_INCH * dpi` 로 산출한다 (content pixel
     * 단위). [scrollOffsetY] 와 [viewportSize.height] 로 정의되는 viewport content range
     * 와 각 페이지의 cumulative content range 의 교차를 계산하여:
     *
     * 1. **viewport 외 page** -> 결과 list 미포함 (page-level culling).
     * 2. **viewport 안 page** -> [PageViewport] 생성 — page-local clip rect ([RectEMU]) 는
     *    viewport 교차 page 영역을 page-local origin (page 좌상단 = (0, 0)) 으로 평행 이동하여
     *    EMU 좌표계로 환산한다.
     *
     * Zoom-aware culling: viewport content range = `viewportSize.height / clampedScale`.
     * Scale > 1 시점에 viewport content range 작아짐 (확대된 영역만 culling),
     * scale < 1 시점에 viewport content range 커짐 (축소된 영역 모두 culling).
     *
     * X 축 정책: 본 v0.x 구현에서 page-local clip 의 left = 0, right = page width (EMU).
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
        val viewportContentHeight = viewportSize.height.toFloat() / clampedScale

        val viewportTopContent = scrollOffsetY
        val viewportBottomContent = scrollOffsetY + viewportContentHeight

        var cumulativeTop = 0f
        val result = mutableListOf<PageViewport>()

        for (page in document.pages) {
            val pageHeightEmu = page.pageSettings.pageSize.heightEmu
            val pageWidthEmu = page.pageSettings.pageSize.widthEmu
            val pageHeightPixel = emuLongToPixel(pageHeightEmu, dpi)
            val pageTop = cumulativeTop
            val pageBottom = cumulativeTop + pageHeightPixel

            val intersectionTopPixel = max(viewportTopContent, pageTop)
            val intersectionBottomPixel = min(viewportBottomContent, pageBottom)

            if (intersectionTopPixel < intersectionBottomPixel) {
                val localTopPixel = intersectionTopPixel - pageTop
                val localBottomPixel = intersectionBottomPixel - pageTop

                val localTopEmu = CoordinateSystem.pixelToEMU(localTopPixel, dpi)
                val localBottomEmu = CoordinateSystem.pixelToEMU(localBottomPixel, dpi)

                val pageLocalClip = RectEMU(
                    left = 0L,
                    top = localTopEmu,
                    right = pageWidthEmu,
                    bottom = localBottomEmu
                )

                result.add(
                    PageViewport(
                        page = page,
                        pageLocalClip = pageLocalClip,
                        pageTopContentPx = pageTop
                    )
                )
            }

            cumulativeTop = pageBottom
        }

        return result
    }

    /**
     * Document 의 모든 Page 의 height 를 누적하여 cumulative content space 의 content height
     * 를 산출한다.
     *
     * EditorCanvas 의 Box 안 Canvas 가 `.height(cumulativeContentHeightPx.toDp())` 로 본
     * 산출 결과를 명시 — Box (viewport) 와 Canvas (content) 의 size 가 분리된다.
     *
     * 결과는 px ([Float], [dpi] 기준). `getPageViewports` 본문 안 cumulative top 산출과
     * 동일 누적 정책 (DRY / SSoT 정합).
     *
     * @param document 누적 산출 대상 [Document].
     * @param dpi 매체 dpi.
     * @return cumulative content space 의 content height (px). 빈 pages 케이스는 0f.
     *
     * @see PageViewport.pageTopContentPx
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
     * Vertical scrolling 모델에서 모든 페이지가 동일한 X 영역을 공유하므로 가장 넓은 페이지가
     * canvas width 를 결정한다 (max 정책). Height 는 sum 정책 ([computeCumulativeContentHeightPx]).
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
     * Document 의 **첫 (단일) Page** height (px) 를 산출한다.
     *
     * fit-whole 초기 scale + 세로 중앙 offset 의 대상 높이다. cumulative 전체 높이
     * ([computeCumulativeContentHeightPx]) 와 분리된 1급 개념으로, fit/center 는 단일
     * 첫 페이지 높이를, pan/padding/culling 은 cumulative 높이를 사용한다 (긴 문서
     * 과축소 차단).
     *
     * Orientation convention 은 ViewportManager 전 메서드와 동일 (non-swap) — Portrait-base
     * `pageSize.heightEmu` 를 직접 사용하여 [computeCumulativeContentWidthPx] / culling 의
     * 좌표 기준과 일치시킨다.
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
     * [Document] / [TransformState] / [IntSize] 기반 transform clamp.
     *
     * Document 영역 (cumulative pages content height) 와 [viewportSize] 를 토대로
     * [TransformState] 의 scale 과 offset (pan boundary) 을 clamp 한다.
     *
     * Viewport-padding 1 viewport-worth 정책:
     * - `minOffsetX = -visibleWidthPx`, `maxOffsetX = max(-visibleWidthPx, contentWidthPixel)`
     * - `minOffsetY = -visibleHeightPx`, `maxOffsetY = max(-visibleHeightPx, contentHeightPixel)`
     *
     * @param document 렌더링 대상 [Document] (cumulative content height 산출 source).
     * @param transformState clamp 대상 [TransformState].
     * @param viewportSize viewport pixel 크기 — 0 이면 [transformState] 를 그대로 반환.
     * @param dpi 매체 dpi (cumulative content 영역 pixel 환산 + clamp boundary 정합 source).
     * @return clamp 후의 [TransformState].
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

        val contentHeightPixel = computeCumulativeContentHeightPx(document, dpi)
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

        val visibleWidthPx = viewportSize.width.toFloat() / clampedScale
        val visibleHeightPx = viewportSize.height.toFloat() / clampedScale

        val minOffsetX = -visibleWidthPx
        val maxOffsetX = maxOf(-visibleWidthPx, contentWidthPixel)
        val minOffsetY = -visibleHeightPx
        val maxOffsetY = maxOf(-visibleHeightPx, contentHeightPixel)

        val constrainedOffsetX = rescaled.offsetX.coerceIn(minOffsetX, maxOffsetX)
        val constrainedOffsetY = rescaled.offsetY.coerceIn(minOffsetY, maxOffsetY)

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
     * 첫 페이지 전체가 viewport 정중앙에 보이는 초기 배치 [TransformState] 산출 (얇은 위임).
     *
     * contentWidthPx = [computeCumulativeContentWidthPx] (document, dpi),
     * pageHeightPx = [computeFirstPageContentHeightPx] (document, dpi) 단일 첫 페이지 높이를
     * 재사용 (DRY / SSoT) 하여 (1) [TransformState.computeFitScale] 로 첫 페이지 전체가
     * 가로·세로 모두 viewport 안에 들어오는 fit-whole scale 을 산출하고, (2) 그 scale 로
     * [TransformState.centered] 양축 중앙 배치에 위임한 뒤 (3) [constrainTransform]
     * 정합 (clamp) 을 적용하여 반환한다. pageHeightPx 는 fit scale 과 세로 중앙 offset
     * 양쪽에서 동일 단일 페이지 높이를 공유한다 (SSoT).
     *
     * [viewportSize][IntSize] 의 width <= 0 또는 height <= 0 또는 contentWidthPx <= 0 이면
     * [TransformState.IDENTITY] 를 반환한다 (측정 전 / 퇴화 프레임 / 빈 문서 no-op). 측정 차원
     * 가드는 [constrainTransform] 의 (width <= 0 || height <= 0) 계약과 대칭이다 — 퇴화 측정
     * 프레임에서 비-clamp transform 누출을 차단한다. 게이트 통과 후 pageHeightPx 는 항상 > 0
     * (pages 비어있지 않음) 이므로 [computeFitScale] 의 나눗셈은 안전하다.
     *
     * @param document 초기 배치 대상 [Document].
     * @param viewportSize viewport pixel 크기 — width 또는 height <= 0 이면 [TransformState.IDENTITY] 반환.
     * @param dpi 매체 dpi (contentWidthPx / pageHeightPx 환산 + clamp boundary 정합 source).
     * @return fit-whole scale + 양축 중앙 적용 + clamp 통과한 [TransformState].
     *
     * @see TransformState.computeFitScale
     * @see TransformState.centered
     * @see constrainTransform
     */
    override fun computeInitialTransform(
        document: Document,
        viewportSize: IntSize,
        dpi: Float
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
        return constrainTransform(document, centered, viewportSize, dpi)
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
     * 2. 누적 page top 산출로 hit page 검색.
     * 3. Page-local pixel 좌표 산출 (page top 평행 이동).
     * 4. [CoordinateSystem.pixelToEMU] 로 page-local pixel -> EMU 환산.
     * 5. Page width/height 안으로 clamp.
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

        var cumulativeTop = 0f
        for (page in document.pages) {
            val pageHeightPixel = emuLongToPixel(page.pageSettings.pageSize.heightEmu, dpi)
            val pageBottom = cumulativeTop + pageHeightPixel

            if (unzoomedY >= cumulativeTop && unzoomedY < pageBottom) {
                val localPixelX = unzoomedX
                val localPixelY = unzoomedY - cumulativeTop

                val rawEmuX = CoordinateSystem.pixelToEMU(localPixelX, dpi)
                val rawEmuY = CoordinateSystem.pixelToEMU(localPixelY, dpi)

                val pageWidthEmu = page.pageSettings.pageSize.widthEmu
                val pageHeightEmu = page.pageSettings.pageSize.heightEmu

                val clampedX = rawEmuX.coerceIn(0L, pageWidthEmu)
                val clampedY = rawEmuY.coerceIn(0L, pageHeightEmu)

                return PageLocalHit(
                    pageId = page.id,
                    point = PointEMU(clampedX, clampedY)
                )
            }

            cumulativeTop = pageBottom
        }

        return null
    }

    /**
     * EMU [Long] -> content space pixel 변환 helper (page height/width 산출 전용).
     *
     * [CoordinateSystem.emuToPixel] 에 위임한다. 호출 site 가독성 (page dimension 변환 의도
     * 명시) 을 위해 보존.
     */
    private fun emuLongToPixel(emuLong: Long, dpi: Float): Float {
        return CoordinateSystem.emuToPixel(emuLong, dpi)
    }
}

// PageLocalHit 는 InputCoordinateResolver.kt 에 동반 선언 (UDQ-1=A 정합).
