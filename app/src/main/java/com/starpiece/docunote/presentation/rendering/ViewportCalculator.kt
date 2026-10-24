package com.starpiece.docunote.presentation.rendering

import androidx.compose.ui.unit.IntSize
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * Viewport 산출 + transform clamp + cumulative content size 산출 interface.
 *
 * [EditorCanvas][com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 를 주 소비자로
 * 하는 12 메서드를 분리한 ISP (Interface Segregation Principle) 정합 interface.
 *
 * # 책임
 *
 * 0. **페이지 배열 축** ([axis]) -- 이 산출점이 묶인 축(상하 / 좌우). 아래 모든 산출이 이 축의
 *    주축(page 누적) · 교차축(중심축 정렬) 역할로 계산된다. 화면은 현재 축의 산출점을 고른다.
 * 1. **가시 page 산출** ([getPageViewports]) -- [TransformState] + viewport pixel size 인자 ->
 *    가시 [PageViewport] list 산출. 두 단계로도 쓴다 — 화면이 덮는 주축 구간([visibleMainRangeContentPx])과
 *    주축 구간에 걸친 page 산출([getPageViewportsInMainRange]). 편집 화면의 원본 비트맵 보존 범위가 화면 구간을
 *    넓힌 띠의 page 를 이 둘로 얻는다(가시 page culling 과 같은 산식).
 * 2. **transform boundary clamp** ([constrainTransform]) -- Document content 영역 +
 *    viewport size 기반으로 [TransformState] 의 scale / offset 을 clamp.
 * 3. **content 세로 크기 산출** ([computeCumulativeContentHeightPx]) -- 상하는 page height 와
 *    이웃한 page 사이 간격의 누적, 좌우는 page height 최대.
 * 4. **content 가로 크기 산출** ([computeCumulativeContentWidthPx]) -- 상하는 page width 최대,
 *    좌우는 page width 와 이웃한 page 사이 간격의 누적.
 * 5. **fit 상자 산출** ([computeFitBoxPx]) -- fit + 첫 페이지 anchor 대상인 (첫 page 주축 길이 ×
 *    문서 교차축 최대 길이) 상자. clamp 의 주축 경계는 누적을 쓴다.
 * 6. **초기 배치 transform 산출** ([computeInitialTransform]) -- fit-whole scale + 목표점(뷰포트
 *    앵커 지점, 앵커가 없으면 첫 페이지 중앙) 배치 + clamp 를 합성한 얇은 위임.
 * 7. **페이지 점프 transform 산출** ([computePageJumpTransform]) -- 대상 page 를 viewport
 *    주축 중앙에 배치하는 transform + clamp 를 합성한 얇은 위임.
 * 8. **사각형 bring-into-view transform 산출** ([computeBringIntoViewTransform]) -- page-local
 *    EMU 사각형을 여백 밴드(각 축 양 끝 [TransformState.FOLLOW_EDGE_INSET_FACTOR] 만큼 들여놓은
 *    가시 영역) 안으로 축별 최소 이동으로 들여오는 transform + clamp 를 합성한 얇은 위임.
 * 8-b. **앵커 중앙 배치 transform 산출** ([computeAnchorCenteredTransform]) -- 화면 중앙 앵커를 이
 *    축 배치의 화면 중앙에 두고 배율을 유지하는 transform + clamp (방향 전환 · 페이지 명령 뒤 화면 유지).
 * 9. **중심축 보존 재-clamp** ([constrainTransformKeepingCenterAxis]) -- 문서 교차축 최대 길이가
 *    바뀐 확대 상태에서, 옛 길이 기준 교차축 offset 을 새 중심축으로 이동시키는 보정을 더한 뒤
 *    [constrainTransform] 으로 clamp 하는 얇은 위임.
 *
 * # ISP 소비자 매트릭스 (수용된 긴장)
 *
 * 편집 캔버스([EditorCanvas])가 고른 한 인스턴스를 캔버스와 그 뷰포트 중재기
 * ([EditorViewportArbiter][com.starpiece.docunote.presentation.compose.screens.EditorViewportArbiter])가 나눠 12 메서드
 * 모두를 소비한다 — 캔버스는 축 · 가시 page · 누적 크기 · fit 상자를, 중재기는 변환 산출 · clamp 를 부른다
 * ([computeAnchorCenteredTransform] 은 방향 전환 writer 와 페이지 명령 뒤 화면 유지 writer).
 * [constrainTransform] 의 직접 호출자는 셋이다 —
 * [EditorInputLayer]
 * [com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer] (제스처 cascade
 * 경유 — pan/zoom 판정 결과를 clamp), 뷰포트 중재기의 재-clamp writer (문서·viewport
 * 기하 변화 시 사용자 조작과 무관하게 clamp 를 재적용 — 단 문서 교차축 최대 길이가 바뀐 사용자 변형
 * 상태에서는 [constrainTransformKeepingCenterAxis] 가 중심축 보정 뒤 이 메서드를 대신 경유한다),
 * 그리고 뷰포트 중재기의 초기 배치
 * writer ([computeInitialTransform] 호출 결과를 유효 viewport 로 한 번 더
 * clamp 합성 — basis 높이로 산출된 fit 결과를 유효 밴드 안으로 접어 넣는다). [EditorInputLayer] 는
 * 그 한 메서드만을 목적으로 본 인터페이스에 의존한다 — screen-pixel -> page-local EMU 변환
 * ([InputCoordinateResolver.screenPixelToPageLocalEMU]) 은 별도로 [InputCoordinateResolver] 를
 * 사용하지만, transform clamp 자체는 본 인터페이스가 유일한 공급원이기 때문이다 (ISP 긴장은
 * [EditorInputLayer] 쪽에만 남는다 — 캔버스와 중재기가 함께 12 메서드 전부의 실 소비자). 단일
 * [ViewportManagerImpl] 이 두 interface 를 구현하며, 이 긴장은 추가 인터페이스 분할 없이 수용한다
 * (구현체 단일 — LSP 대체 후보 0, 분할 시 DI/배선/fake 3중화 비용이 ISP 순도보다 크다).
 *
 * @see ViewportManagerImpl
 * @see InputCoordinateResolver
 * @see PageViewport
 */
interface ViewportCalculator {

    /** 이 산출점이 묶인 페이지 배열 축 — 주축 · 교차축 역할의 기준. */
    val axis: PageFlowAxis

    /**
     * 가시 영역 안 Page 들을 각 page 의 content space 원점(주축 = 앞 page 누적 · 교차축 = 문서
     * 교차축 최대 길이 중심축 정렬)과 함께 산출한다. culling 은 [transformState] 의 주축 offset 과
     * 배율로 정한 주축 구간 교차다.
     *
     * @param document 렌더링 대상 [Document].
     * @param transformState 현재 transform 상태 — 주축 offset · 배율의 source.
     * @param viewportSize viewport 의 pixel 크기 -- 0 이면 빈 list 반환.
     * @param dpi 매체 dpi (page dimension pixel 환산 + culling 정합 source).
     * @return 가시 영역 안 [PageViewport] list.
     *
     * @see PageViewport
     */
    fun getPageViewports(
        document: Document,
        transformState: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): List<PageViewport>

    /**
     * 화면이 덮는 주축 구간 (content px) — [getPageViewports] 의 culling 구간. 시작은 화면 시작 변, 끝은 화면 끝 변의
     * 주축 content 좌표다(viewport 중앙 pivot 정합 · 배율은 [TransformState.MIN_SCALE] ~ [TransformState.MAX_SCALE] 로
     * 묶는다).
     *
     * @param transformState 현재 transform 상태 — 주축 offset · 배율의 source.
     * @param viewportSize viewport 의 pixel 크기.
     * @return 주축 구간, viewport 가 비면(폭 · 높이 0 이하) `null`.
     */
    fun visibleMainRangeContentPx(
        transformState: TransformState,
        viewportSize: IntSize
    ): ClosedFloatingPointRange<Float>?

    /**
     * 주축 구간 [range] 와 겹치는(교차 길이 > 0) page 들을 각 page 의 content space 원점과 함께 산출한다 — 원점 규칙은
     * [getPageViewports] 와 같다.
     *
     * @param document 대상 [Document].
     * @param range 주축 구간 (content px).
     * @param dpi 매체 dpi.
     * @return 구간에 걸친 [PageViewport] list (문서 순서).
     */
    fun getPageViewportsInMainRange(
        document: Document,
        range: ClosedFloatingPointRange<Float>,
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
     * content 공간의 세로 크기 (px) — 상하는 전 page height 와 이웃한 page 사이 간격의 합(주축 누적), 좌우는
     * 최대(교차축).
     *
     * 반환값은 **원값**이다. 노드 치수 예산 절사는 소비측(EditorCanvas) 의 파생이며 이 값 자체는
     * 절사되지 않는다. (renderer Spec §21 ⑧)
     *
     * @param document 누적 산출 대상 [Document].
     * @param dpi 매체 dpi.
     * @return content 공간 세로 크기 (px). 빈 pages 케이스는 0f.
     */
    fun computeCumulativeContentHeightPx(document: Document, dpi: Float): Float

    /**
     * content 공간의 가로 크기 (px) — 상하는 전 page width 의 최대(교차축), 좌우는 전 page width 와 이웃한
     * page 사이 간격의 합(주축 누적).
     *
     * 반환값은 **원값**이다. 노드 치수 예산 절사는 소비측(EditorCanvas) 의 파생이며 이 값 자체는
     * 절사되지 않는다. (renderer Spec §21 ⑧)
     *
     * @param document 누적 산출 대상 [Document].
     * @param dpi 매체 dpi.
     * @return content 공간 가로 크기 (px). 빈 pages 케이스는 0f.
     */
    fun computeCumulativeContentWidthPx(document: Document, dpi: Float): Float

    /**
     * 초기 fit 의 대상 상자 `(폭, 높이)` (px) — 주축은 **첫 page** 의 주축 길이, 교차축은 **문서
     * 교차축 최대 길이**다(상하: 최대 폭 × 첫 page 높이, 좌우: 첫 page 폭 × 최대 높이).
     *
     * fit-whole 초기 scale + 첫 페이지 anchor 치수의 대상이다. 누적 크기
     * ([computeCumulativeContentHeightPx] · [computeCumulativeContentWidthPx]) 와 의미적으로 구분되는
     * 1급 개념으로 — pan/padding/culling 은 물론 clamp 의 주축 경계도 누적을 사용한다 (긴 문서
     * 과축소 차단). 빈 pages 케이스는 `(0f, 0f)`.
     *
     * 반환값은 **원값**이다. 노드 치수 예산 절사는 소비측(EditorCanvas) 의 파생이며 이 값 자체는
     * 절사되지 않는다. (renderer Spec §21 ⑧)
     *
     * @param document 산출 대상 [Document].
     * @param dpi 매체 dpi.
     * @return fit 상자 `(폭 px, 높이 px)`. 빈 pages 케이스는 `(0f, 0f)`.
     */
    fun computeFitBoxPx(document: Document, dpi: Float): Pair<Float, Float>

    /**
     * fit-whole 배율 초기 배치 [TransformState] 산출 — 목표점은 뷰포트 앵커 지점, 앵커가
     * 없으면 첫 페이지 중앙이다 (얇은 위임).
     *
     * fit 상자 = [computeFitBoxPx] (document, dpi) 를
     * 재사용 (DRY / SSoT) 하여 fit-whole 배율과 [TransformState.centered] 양축 중앙 배치를
     * 산출하고, [anchor] 가 있으면 그 배치의 목표점만 앵커 지점으로 바꾼 뒤 [constrainTransform]
     * 정합 (clamp) 을 적용하여 반환한다.
     *
     * # 목표점 규칙 — [anchor] 유무로 갈린다
     *
     * 배율은 [anchor] 유무와 무관하게 항상 fit-whole([TransformState.computeFitScale])
     * 이다 — 본 메서드가 나르는 것은 목표점(화면 정중앙에 둘 문서 지점)뿐이다.
     *
     * - [anchor] 가 `null` 이면 목표점은 첫 페이지 중앙([TransformState.centered]).
     * - [anchor] 가 있으면 목표점은 해상된 페이지(해상 순서는 아래)의 [ViewportAnchor.point]
     *   (page 경계 밖이면 그 페이지 사각형으로 clamp, 주축 성분은 그 page 주축 끝에서 content 1 px
     *   안쪽까지 — 끝 변의 점이 그 page 소속 띠 경계에 가까워 float 반올림으로 화면 중앙이 다른 page
     *   소속이 되는 것을 막는다) — 두 축 모두 [TransformState.segmentCenterOffset] (`segmentStartPx` = 앵커의
     *   그 축 content 좌표, `segmentLengthPx = 0f`) 로 첫 페이지 중앙과 같은 원리(목표점 = pivot) 를
     *   앵커 지점에 적용한다.
     *
     * 페이지 해상 순서 — ① [anchor].[ViewportAnchor.pageId] 로 [document] 안에서 찾는다.
     * ② 없으면 [anchor].[ViewportAnchor.pageIndex] 를 `[0, document.pages.lastIndex]` 로
     * clamp 해 그 순번의 페이지를 쓴다. 따라서 페이지가 하나라도 있는 문서에서 앵커는 언제나
     * 어떤 페이지로 해상된다 — 이 해상은 [InputCoordinateResolver.captureViewportAnchor] 가
     * 산출한 [ViewportAnchor] 뿐 아니라 손상되었거나 다른 문서에서 온 임의의 [anchor] 입력에도
     * 그대로 적용되며 예외를 던지지 않는다. 빈 [Document.pages] 는 아래 측정 게이트가
     * [TransformState.IDENTITY] 로 먼저 끝낸다.
     *
     * [viewportSize][IntSize] 의 width <= 0 또는 height <= 0 또는 fit 상자 폭 <= 0 이면
     * [TransformState.IDENTITY] 를 반환한다 (측정 전 / 퇴화 프레임 / 빈 문서 no-op). 본 메서드는
     * 입력 transform 을 받지 않으므로 no-op 규약을 [constrainTransform] (입력 transform 그대로 반환)
     * 과 달리 IDENTITY 반환으로 표현하며, 측정 차원 가드는 [constrainTransform] 의
     * (width <= 0 || height <= 0) 계약과 대칭이다.
     *
     * **두 공간 규칙**: 본 메서드에 전달되는 [viewportSize] 의 세로 성분은 소프트 키보드
     * (IME) inset 이 반영되기 이전의 측정 높이(basis)다 — 키보드 표출로 실제 가시 영역이
     * 줄어도 이 기준 높이는 불변이므로 fit scale·중앙 배치가 표출 여부와 무관하게 고정된다.
     * 나머지 모든 viewport 소비처(재-clamp / 컬링 / 현재 page 파생 / 추종 여백 분모 / pivot)는
     * 축소된 유효 높이를 그대로 쓴다 — 두 공간이 이 인자 하나의 경계에서만 갈린다.
     *
     * @param document 초기 배치 대상 [Document].
     * @param viewportSize viewport 의 pixel 크기 — IME inset 이전 측정 높이(basis, 위 두 공간
     *   규칙 참고). width 또는 height <= 0 이면 [TransformState.IDENTITY] 반환.
     * @param dpi 매체 dpi (fit 상자 환산 + clamp boundary 정합 source).
     * @param anchor 목표점을 대신할 뷰포트 앵커. `null` 이면 첫 페이지 중앙(위 규칙).
     * @return 양축 중앙 또는 앵커 지점 적용 + clamp 통과한 [TransformState].
     *
     * @see TransformState.centered
     * @see constrainTransform
     */
    fun computeInitialTransform(
        document: Document,
        viewportSize: IntSize,
        dpi: Float,
        anchor: ViewportAnchor? = null
    ): TransformState

    /**
     * 대상 page 를 viewport 의 **주축** 중앙에 배치하는 [TransformState] 산출 (얇은 위임).
     *
     * 주축 offset = [TransformState.segmentCenterOffset] (대상 page 원점의 주축 성분, 대상 page 주축
     * 길이, viewport 주축 길이) — scale 이 forward 모델 양변에서 약분되어 결과에 영향을 주지 않는다
     * (center-pivot 의 귀결, 확대 상태에서도 항상 순수 주축 중앙 — 페이지가 viewport 보다 크면 페이지
     * 중앙부가 보이는 것이 "중앙 배치"의 자연 귀결이며 분기 조건은 없다). [currentTransform] 의 교차축
     * offset · scale 은 보존한다 (교차축 위치 불변 + scale 보존 — 상하는 가로 위치 보존).
     *
     * [viewportSize] 의 width 또는 height <= 0 이면 [currentTransform] 을 그대로 반환한다
     * ([constrainTransform] no-op 계약과 대칭). [targetPageId] 가 [document] 에 없으면
     * [currentTransform] 을 그대로 반환한다 (미발견 no-op).
     *
     * 최종 결과는 [constrainTransform] 을 경유한다 — 주축 clamp 는 화면 중앙이 문서 주축 범위 안에
     * 있기만 하면 되므로 대상 page 중앙(언제나 문서 안)은 clamp 에 걸리지 않고, 첫 · 끝 page 도 정확히
     * 주축 가운데에 놓인다. 교차축은 보존한 offset 이 그대로 clamp 를 지난다.
     *
     * @param document 대상 [Document].
     * @param targetPageId 점프 대상 [PageId].
     * @param currentTransform 점프 전 [TransformState] (교차축 offset · scale 보존 대상).
     * @param viewportSize viewport pixel 크기 -- 0 이면 [currentTransform] 을 그대로 반환.
     * @param dpi 매체 dpi.
     * @return 대상 page 주축 중앙 배치 + clamp 통과한 [TransformState]. (targetPageId 미발견 /
     *   viewportSize 퇴화 시 [currentTransform] 그대로.)
     *
     * @see TransformState.segmentCenterOffset
     * @see constrainTransform
     */
    fun computePageJumpTransform(
        document: Document,
        targetPageId: PageId,
        currentTransform: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState

    /**
     * page-local EMU 사각형을 여백 밴드([TransformState.FOLLOW_EDGE_INSET_FACTOR] 만큼 각 축 양 끝을
     * 들여놓은 가시 영역) 안으로 **축별** 최소 이동으로 들여오는 [TransformState] 산출 (얇은 위임) —
     * 커서 추종과 Undo/Redo 되돌림 노출의 공통 산출점이다. 두 페이지 배열 축 모두 가로 · 세로 양축으로
     * 움직인다.
     *
     * 사각형 px = 위치 계산 권위 [pageLocalRectToContentPx][com.starpiece.docunote.presentation.layout.pageLocalRectToContentPx]
     * 로 rectPageLocal 을 page 원점([pageOriginContentPx][InputCoordinateResolver.pageOriginContentPx] 의 2D 값)
     * 위에 놓은 content px(page 치수 환산과 같은 dpi).
     * [TransformState.bringRectIntoViewOffset] 에 사각형 px + viewport 크기 +
     * [ViewportPivot.center][com.starpiece.docunote.presentation.layout.ViewportPivot.center] pivot 을
     * 전달해 축별 정렬 offset 을 얻고, 이탈한 축의 offset 만 바꾼 뒤(scale 보존) [constrainTransform] 으로
     * clamp 한다 ([computePageJumpTransform] 과 동형 합성).
     *
     * no-op 은 **3갈래** 다 — ① 퇴화 viewport(미측정, width 또는 height <= 0) ② [pageId] 가
     * [document] 에 없음(원점 산출 불가) ③ [TransformState.bringRectIntoViewOffset] 의 두 성분이 모두
     * null(사각형이 이미 두 축 모두 여백 밴드 안). 세 갈래 모두 write 자체가 없으므로 "모든 write 는
     * [constrainTransform] 을 경유한다" 계약과 무모순이다. ([computePageJumpTransform] 의 no-op 은
     * ①② 2갈래뿐이다 — 그쪽은 "이미 중앙이면 건너뛴다" 갈래가 없다.)
     *
     * 정렬 산식은 **scale 의존** 이다 — center-pivot 목표점이 여백 밴드의 가장자리라
     * [TransformState.segmentCenterOffset] (목표점 = pivot) 와 달리 pivot 항이 소거되지 않는다.
     *
     * 정렬 결과와 [constrainTransform] 의 관계 (출발 변환이 clamp 밴드 안이고 사각형이 문서 안일 때):
     * **주축**에서는 정렬값이 clamp 밴드(화면 중앙이 문서 주축 범위 안) 안에 든다 — 위 · 왼쪽 정렬의
     * 화면 중앙은 `시작 − p + 가시 길이/2 > 시작 ≥ 0`, 아래 · 오른쪽 정렬은 `끝 + p − 가시 길이/2 <
     * 끝 ≤ 문서 길이` 이고 출발 중앙보다 그 끝 쪽으로만 움직이기 때문이다(p < 가시 길이/2).
     * **교차축**에서는 문서가 화면에 (여유까지) 들어오는 배율이면 문서 교차축 전체가 여백 밴드 안이라
     * 이동할 일이 없다(교차축 clamp 는 중앙 수렴 상수). 그보다 확대하면 정렬값이 교차축 pan 밴드 안에
     * 든다 — 끝단 여유([TransformState.CROSS_AXIS_EDGE_MARGIN_FACTOR])가 여백 이상의 화면 폭이라 문서
     * 교차축 끝의 사각형도 여백을 남긴 채 정렬된다.
     *
     * @param document 대상 [Document].
     * @param pageId 사각형이 속한 [PageId].
     * @param rectPageLocal 사각형 [RectEMU] (owner page-local EMU — 네 변 모두 사용).
     * @param currentTransform bring-into-view 전 [TransformState] (scale 보존 대상, 여백 밴드 안인 축의
     *   offset 도 보존).
     * @param viewportSize viewport pixel 크기 -- 0 이면 [currentTransform] 을 그대로 반환.
     * @param dpi 매체 dpi (사각형 EMU→px 환산 + clamp boundary 정합 source).
     * @return 축별 최소 이동 배치 + clamp 통과한 [TransformState]. (두 축 모두 여백 밴드 안 / pageId
     *   미발견 / viewportSize 퇴화 시 [currentTransform] 그대로.)
     *
     * @see TransformState.bringRectIntoViewOffset
     * @see constrainTransform
     */
    fun computeBringIntoViewTransform(
        document: Document,
        pageId: PageId,
        rectPageLocal: RectEMU,
        currentTransform: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState

    /**
     * 앵커 중앙 배치 — [anchor] 지점을 **이 산출점의 축** 배치에서 화면 중앙에 두고 배율은 [scale]
     * 그대로 쓴다. 호출자는 둘이다:
     *
     * - 페이지 배열 축 전환 — 전환 전 축의 산출점으로 화면 중앙을 캡처한 앵커
     *   ([InputCoordinateResolver.captureViewportAnchor] — 축과 무관한 page-local 값)를 전환 뒤 축의
     *   산출점에 넘긴다.
     * - 페이지 명령(삭제 · LAYOUT 적용) 뒤 화면 유지 — 명령 직전 화면 중앙 앵커
     *   ([InputCoordinateResolver.captureViewportAnchorOn], 내용 기준이면 새 문서에서 다시 해상한 값)를
     *   같은 축의 산출점에 명령 뒤 문서와 함께 넘긴다. 앵커 페이지가 사라졌으면 평탄 순번 폴백이 그
     *   슬롯의 페이지를 가리킨다.
     *
     * 앵커 해상과 목표점 산식은 [computeInitialTransform] 의 앵커 갈래와 같다(pageId → pageIndex 폴백 →
     * page 사각형 clamp → 주축 끝 1 px 안쪽 → content px, 목표점 = pivot). 결과는 [constrainTransform] 을
     * 지난다 — 앵커 지점이 문서 교차축 끝 가까이면 교차축 clamp 가 그 점을 중앙에서 비켜 놓을 수 있다.
     *
     * @param document 대상 [Document].
     * @param anchor 화면 중앙에 둘 [ViewportAnchor].
     * @param scale 유지할 배율 (`[MIN_SCALE, MAX_SCALE]` 로 자른다).
     * @param viewportSize viewport pixel 크기 (유효 크기 — 소프트 키보드 반영). width 또는 height <= 0 이면
     *   [TransformState.IDENTITY].
     * @param dpi 매체 dpi.
     * @return 앵커 지점 중앙 + 배율 유지 + clamp 통과한 [TransformState]. 빈 [Document.pages] 이면
     *   [TransformState.IDENTITY].
     *
     * @see computeInitialTransform
     */
    fun computeAnchorCenteredTransform(
        document: Document,
        anchor: ViewportAnchor,
        scale: Float,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState

    /**
     * 문서 교차축 최대 길이가 바뀐 확대 상태에서 교차축 중심축을 고정한 채 clamp 를 재적용한다
     * (얇은 위임). 상하는 최대 폭 · 가로 중심축, 좌우는 최대 높이 · 세로 중심축이다.
     *
     * 보정량은 원점 교차축 성분 산출과 같은 부호 있는 반-차 식(새 교차축 최대 길이 −
     * [previousCrossExtentPx] 의 절반)이다 — 길이가 늘면 옛 중심을 새 중심축으로 밀어내고(양수),
     * 줄면 당긴다(음수). [transformState] 의 교차축 offset 에 그 보정을 더한 뒤 [constrainTransform] 을 그대로 통과시켜
     * clamp 밴드 안으로 접는다 — 보정을 clamp **이전**에 더하므로, clamp 가 새 중앙값으로
     * 수렴하는 구간(문서가 끝단 여유까지 viewport 교차축 안에 드는 상태로 전이)에서는 보정값이 clamp 결과에 흡수되어
     * 무관해진다.
     *
     * 호출 여부(사용자 변형 상태·같은 문서·같은 dpi·폭 변화 게이트)는 호출자(뷰포트 중재기의 재-clamp
     * writer)가 정한다 — 본 메서드 자신은 무조건 보정을 더한다.
     *
     * @param document 렌더링 대상 [Document] (새 교차축 최대 길이 산출 source).
     * @param transformState 보정 + clamp 대상 [TransformState].
     * @param previousCrossExtentPx 보정 직전(길이 변화 이전) 문서 교차축 최대 길이 (px).
     * @param viewportSize viewport pixel 크기 -- 0 이면 [transformState] 를 그대로 반환
     *   ([constrainTransform] no-op 계약과 동형).
     * @param dpi 매체 dpi (새 교차축 최대 길이 환산 + clamp boundary 정합 source).
     * @return 중심축 보정 + clamp 통과한 [TransformState].
     *
     * @see constrainTransform
     */
    fun constrainTransformKeepingCenterAxis(
        document: Document,
        transformState: TransformState,
        previousCrossExtentPx: Float,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState
}
