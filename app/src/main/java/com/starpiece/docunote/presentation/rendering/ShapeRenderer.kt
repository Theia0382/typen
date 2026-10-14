package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType

/**
 * 도형 sub-renderer interface.
 *
 * # 책임
 *
 * Page-First Domain Model 의 [ShapeElement] 를 page-local 좌표계 안에서 단일 책임으로
 * 렌더링한다. 직선, 다각형, 곡선 등 도형 카테고리의 시각 결과를 책임진다.
 *
 * 본 interface 는 다음을 명시적으로 책임지지 않는다 (책임 분리):
 *
 * - 좌표 변환 (EMU ↔ pixel) — `CoordinateSystem` 책임
 * - Shape 입력 / 편집 / 자료 구조 — `ShapeEngine` 책임
 * - 텍스트 / 손글씨 / 이미지 / 배경 — 별도 sub-renderer 책임
 *
 * # 좌표 계약
 *
 * - [element] 의 모든 vertex / control point 는 **page-local EMU** 기준이다. 호출자
 *   (RenderingPipeline) 가 상위 multi-page 변환을 담당한다.
 * - Pixel 변환은 [mediaContext.dpi] 를 통해 구현체 내부에서 수행한다.
 *
 * # 매체 시각 동등성
 *
 * Editor / Thumbnail / PDF 매체 모두 동일 [ShapeElement] 입력에 대해 시각 동등 결과를
 * 보장한다. PDF Export 시에는 vector path operator 로 출력되어 무한 확대에서도 시각 정합을
 * 유지한다.
 *
 * @see TextRenderer
 * @see StrokeRenderer
 * @see ImageRenderer
 * @see RenderMediaContext
 */
interface ShapeRenderer {

    /**
     * [ShapeElement] 단일 인스턴스를 page-local 좌표계 안에서 렌더링한다.
     *
     * 호출자는 본 메서드 호출 전 [canvas] 를 element 가 속한 page 의 page-local 좌표계로
     * 정렬해 두어야 한다 (RenderingPipeline 책임).
     *
     * @param canvas 렌더링 대상 [Canvas]. 호출자가 page-local 좌표계로 정렬해야 한다.
     * @param element 렌더링할 [ShapeElement]. shape kind / vertex / 색상 / stroke style 정보를 담는다.
     * @param mediaContext 매체 (Editor / Thumbnail / PDF) 별 DPI / 색상 공간 / target context.
     * @param strokeWidthMarginPt 선(외곽선·화살촉)의 **두께에만** 더하는 여유(pt, 총 폭 가산 — 편측은
     *   절반). 경로 형상·화살촉 길이·dash 간격 같은 선 폭 종속 기하는 [element] 의 원본
     *   `style.lineStyle.width` 기준으로 산출되며 이 값의 영향을 받지 않는다. 음수는 거부한다.
     */
    fun render(
        canvas: Canvas,
        element: ShapeElement,
        mediaContext: RenderMediaContext,
        strokeWidthMarginPt: Float = 0f
    )

    /**
     * 도형 그리기 중인 실시간 프리뷰를 렌더링한다.
     *
     * Compose ShapeLayer 에서 호출되며, 캐시를 사용하지 않는다 (실시간 변경).
     * 프리뷰 시 채우기 투명도가 50% 감소한다.
     *
     * 호출 계약은 [render] 와 동형이다 — 호출자는 본 메서드 호출 전 [canvas] 를 **그리기를 시작한
     * owner page** 의 page-local 좌표계로 정렬해 두어야 한다(`translate(origin.x, origin.y)`).
     * [start] / [end] 는 그 owner page-local 절대 EMU 이며, owner 는
     * [com.starpiece.docunote.application.viewmodel.LiveShapeState.ownerPageId] 가 각인한 값이다.
     *
     * @param canvas Android Canvas (nativeCanvas). 호출자가 owner page 의 page-local 좌표계로
     *   정렬해야 한다.
     * @param type 도형 타입
     * @param start 시작점 (owner page-local 절대 EMU)
     * @param end 현재 끝점 (owner page-local 절대 EMU)
     * @param style 도형 스타일
     * @param mediaContext 매체 문맥 — 픽셀 환산은 그 dpi([RenderMediaContext.dpi]).
     */
    fun renderLiveShape(
        canvas: Canvas,
        type: ShapeType,
        start: PointEMU,
        end: PointEMU,
        style: ShapeStyle,
        mediaContext: RenderMediaContext
    )

    /**
     * 선택된 도형의 편집 핸들 (리사이즈 + 회전) 을 렌더링한다.
     *
     * 핸들 위치는 [ShapeElement.bounds] 기반으로 산출되며, 흰색 채우기 + 파란색 테두리의
     * 원으로 표시된다. 시각 크기(반지름·테두리 두께·회전 오프셋)는 [chrome] 이 호출부의 화면
     * dp 규격을 표시 시점 배율로 역보정해 넘긴 값을 그대로 쓴다 — 배율(zoom)이 몇이든 화면에서
     * 항상 같은 크기로 보인다.
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param element 선택된 [ShapeElement]
     * @param chrome 표시 시점 배율로 역보정된 핸들·테두리 시각 규격.
     * @param mediaContext 매체 문맥 — 핸들 위치의 픽셀 환산은 그 dpi([RenderMediaContext.dpi]).
     */
    fun renderHandles(canvas: Canvas, element: ShapeElement, chrome: ResolvedHandleChrome, mediaContext: RenderMediaContext)

    /**
     * 지정 [id] 의 도형 Path 캐시 항목을 능동 무효화한다.
     *
     * 본 렌더러는 [ShapeElement] geometry 로부터 산출한 Path 를 **합성 key(id + geometry 서명)** 기준으로
     * 캐싱한다. 같은 id 라도 geometry 가 바뀌면(리사이즈) 합성 key 가 달라져 **구조적 cache miss** 로
     * 자동 재생성되므로, geometry 변화에 대한 명시 무효화는 불필요하다.
     *
     * 따라서 본 메서드는 geometry 변화와 무관하게 능동 무효화가 필요한 시점을 위한 API 표면이다
     * (현재 production callsite 0). 해당 id 의 현재 합성 key 를 찾아 캐시 항목을 제거한다.
     *
     * 무효화는 멱등이다 — 캐시에 항목이 없으면 no-op 이며, 반복 호출도 안전하다.
     *
     * @param id 캐시를 무효화할 [ShapeElement] 의 [ElementId].
     */
    fun invalidatePath(id: ElementId)
}
