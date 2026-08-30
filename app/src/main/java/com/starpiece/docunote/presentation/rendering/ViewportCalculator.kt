package com.starpiece.docunote.presentation.rendering

import androidx.compose.ui.unit.IntSize
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.TransformState

/**
 * Viewport 산출 + transform clamp + cumulative content size 산출 interface.
 *
 * [EditorCanvas][com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 를 주 소비자로
 * 하는 7 메서드를 분리한 ISP (Interface Segregation Principle) 정합 interface.
 *
 * # 책임
 *
 * 1. **가시 page 산출** ([getPageViewports]) -- scroll state + [TransformState] + viewport
 *    pixel size 인자 -> 가시 [PageViewport] list 산출.
 * 2. **transform boundary clamp** ([constrainTransform]) -- Document content 영역 +
 *    viewport size 기반으로 [TransformState] 의 scale / offset 을 clamp.
 * 3. **cumulative content height 산출** ([computeCumulativeContentHeightPx]) -- 모든 page
 *    height 누적.
 * 4. **cumulative content width 산출** ([computeCumulativeContentWidthPx]) -- 모든 page
 *    max width 산출.
 * 5. **첫 page height 산출** ([computeFirstPageContentHeightPx]) -- fit/center 대상인 단일
 *    (첫) page height.
 * 6. **초기 배치 transform 산출** ([computeInitialTransform]) -- fit-whole scale + 양축 중앙
 *    배치 + clamp 를 합성한 얇은 위임.
 * 7. **페이지 점프 transform 산출** ([computePageJumpTransform]) -- 대상 page 를 viewport
 *    세로 중앙에 배치하는 transform + clamp 를 합성한 얇은 위임.
 *
 * # ISP 소비자 매트릭스 (수용된 긴장)
 *
 * [EditorCanvas] 는 7 메서드 모두를 소비한다. [constrainTransform] 의 직접 호출자는 둘이다 —
 * [EditorInputLayer]
 * [com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer] (제스처 cascade
 * 경유 — pan/zoom 판정 결과를 clamp) 와 [EditorCanvas] 자신(재-clamp write effect — 문서·viewport
 * 기하 변화 시 사용자 조작과 무관하게 clamp 를 재적용). [EditorInputLayer] 는 그 한 메서드만을
 * 목적으로 본 인터페이스에 의존한다 — content-pixel -> page-local EMU 변환
 * ([InputCoordinateResolver.contentPixelToPageLocalEMU]) 은 별도로 [InputCoordinateResolver] 를
 * 사용하지만, transform clamp 자체는 본 인터페이스가 유일한 공급원이기 때문이다 (ISP 긴장은
 * [EditorInputLayer] 쪽에만 남는다 — [EditorCanvas] 는 7 메서드 전부의 실 소비자). 단일
 * [ViewportManagerImpl] 이 두 interface 를 구현하며, 이 긴장은 추가 인터페이스 분할 없이 수용한다
 * (구현체 단일 — LSP 대체 후보 0, 분할 시 DI/배선/fake 3중화 비용이 ISP 순도보다 크다).
 *
 * @see ViewportManagerImpl
 * @see InputCoordinateResolver
 * @see PageViewport
 */
interface ViewportCalculator {

    /**
     * 가시 영역 안 Page 들을 각 page 의 cumulative content space page top Y 와 함께 산출한다.
     *
     * @param document 렌더링 대상 [Document].
     * @param scrollOffsetY viewport 의 content space top Y (pixel).
     * @param transformState 현재 transform 상태.
     * @param viewportSize viewport 의 pixel 크기 -- 0 이면 빈 list 반환.
     * @param dpi 매체 dpi (page dimension pixel 환산 + culling 정합 source).
     * @return 가시 영역 안 [PageViewport] list.
     *
     * @see PageViewport
     */
    fun getPageViewports(
        document: Document,
        scrollOffsetY: Float,
        transformState: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): List<PageViewport>

    /**
     * [Document] / [TransformState] / [IntSize] 기반 transform clamp.
     *
     * @param document 렌더링 대상 [Document].
     * @param transformState clamp 대상 [TransformState].
     * @param viewportSize viewport pixel 크기 -- 0 이면 [transformState] 를 그대로 반환.
     * @param dpi 매체 dpi (cumulative content 영역 pixel 환산 + clamp boundary 정합 source).
     * @return clamp 후의 [TransformState].
     */
    fun constrainTransform(
        document: Document,
        transformState: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState

    /**
     * Document 의 모든 Page 의 height 를 누적하여 cumulative content height (px) 를 산출한다.
     *
     * @param document 누적 산출 대상 [Document].
     * @param dpi 매체 dpi.
     * @return cumulative content height (px). 빈 pages 케이스는 0f.
     */
    fun computeCumulativeContentHeightPx(document: Document, dpi: Float): Float

    /**
     * Document 의 모든 Page 의 max width 를 산출하여 cumulative content width (px) 를 환산한다.
     *
     * @param document 누적 산출 대상 [Document].
     * @param dpi 매체 dpi.
     * @return cumulative content width (px). 빈 pages 케이스는 0f.
     */
    fun computeCumulativeContentWidthPx(document: Document, dpi: Float): Float

    /**
     * Document 의 **첫 (단일) Page** height (px) 를 산출한다.
     *
     * fit-whole 초기 scale + 세로 중앙 offset 의 대상 높이다. cumulative 전체 높이
     * ([computeCumulativeContentHeightPx]) 와 의미적으로 구분되는 1급 개념으로,
     * fit/center 는 단일 첫 페이지 높이를, pan/padding/culling 은 cumulative 높이를
     * 사용한다 (긴 문서 과축소 차단). 빈 pages 케이스는 0f.
     *
     * @param document 산출 대상 [Document].
     * @param dpi 매체 dpi.
     * @return 첫 페이지 height (px). 빈 pages 케이스는 0f.
     */
    fun computeFirstPageContentHeightPx(document: Document, dpi: Float): Float

    /**
     * 가로 + 세로 양축 중앙 정렬 초기 배치 [TransformState] 산출 (얇은 위임).
     *
     * contentWidthPx = [computeCumulativeContentWidthPx] (document, dpi),
     * pageHeightPx = [computeFirstPageContentHeightPx] (document, dpi) 단일 첫 페이지 높이를
     * 재사용 (DRY / SSoT) 하여 [TransformState.centered] 양축 중앙 배치에 위임한 뒤
     * [constrainTransform] 정합 (clamp) 을 적용하여 반환한다.
     *
     * [viewportSize][IntSize] 의 width <= 0 또는 height <= 0 또는 contentWidthPx <= 0 이면
     * [TransformState.IDENTITY] 를 반환한다 (측정 전 / 퇴화 프레임 / 빈 문서 no-op). 본 메서드는
     * 입력 transform 을 받지 않으므로 no-op 규약을 [constrainTransform] (입력 transform 그대로 반환)
     * 과 달리 IDENTITY 반환으로 표현하며, 측정 차원 가드는 [constrainTransform] 의
     * (width <= 0 || height <= 0) 계약과 대칭이다.
     *
     * @param document 초기 배치 대상 [Document].
     * @param viewportSize viewport 의 pixel 크기 — width 또는 height <= 0 이면 [TransformState.IDENTITY] 반환.
     * @param dpi 매체 dpi (contentWidthPx 환산 + clamp boundary 정합 source).
     * @return 양축 중앙 적용 + clamp 통과한 [TransformState].
     *
     * @see TransformState.centered
     * @see constrainTransform
     */
    fun computeInitialTransform(
        document: Document,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState

    /**
     * 대상 page 를 viewport 세로 중앙에 배치하는 [TransformState] 산출 (얇은 위임).
     *
     * offsetY = [TransformState.pageVerticalCenterOffsetY] ([targetPageId] 앞 누적 높이,
     * [targetPageId] page height, viewport height) — scale 이 forward 모델 양변에서 약분되어
     * 결과에 영향을 주지 않는다 (center-pivot 의 귀결, 확대 상태에서도 항상 순수 세로 중앙 —
     * 페이지가 viewport 보다 크면 페이지 중앙부가 보이는 것이 "중앙 배치"의 자연 귀결이며 분기
     * 조건은 없다). [currentTransform] 의 offsetX·scale 은 보존한다 (가로 위치 불변 + scale
     * 보존, D3=B).
     *
     * [viewportSize] 의 width 또는 height <= 0 이면 [currentTransform] 을 그대로 반환한다
     * ([constrainTransform] no-op 계약과 대칭). [targetPageId] 가 [document] 에 없으면
     * [currentTransform] 을 그대로 반환한다 (미발견 no-op).
     *
     * 최종 결과는 [constrainTransform] 을 경유한다 — 첫/마지막 page 근접 점프는 clamp 로 top-pin
     * / bottom-pin 될 수 있고, degenerate band (viewport 가 cumulative 보다 훨씬 큰 극단 축소)
     * 에서는 clamp 자체의 세로 중앙 안전 수렴값(첫 page 기준)으로 떨어질 수 있다 — 이는 target
     * page 와 무관한 [constrainTransform] 고유 거동이며 본 메서드가 그 계약을 그대로 상속한다.
     *
     * @param document 대상 [Document].
     * @param targetPageId 점프 대상 [PageId].
     * @param currentTransform 점프 전 [TransformState] (offsetX·scale 보존 대상).
     * @param viewportSize viewport pixel 크기 -- 0 이면 [currentTransform] 을 그대로 반환.
     * @param dpi 매체 dpi.
     * @return 대상 page 세로 중앙 배치 + clamp 통과한 [TransformState]. (targetPageId 미발견 /
     *   viewportSize 퇴화 시 [currentTransform] 그대로.)
     *
     * @see TransformState.pageVerticalCenterOffsetY
     * @see constrainTransform
     */
    fun computePageJumpTransform(
        document: Document,
        targetPageId: PageId,
        currentTransform: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState
}
