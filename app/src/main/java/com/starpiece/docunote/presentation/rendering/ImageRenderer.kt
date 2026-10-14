package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import com.starpiece.docunote.domain.document.model.ImageElement

/**
 * 이미지 sub-renderer interface.
 *
 * # 책임 (Renderer spec §11.3)
 *
 * Page-First Domain Model 의 [ImageElement] 를 page-local 좌표계 안에서 단일 책임으로
 * 렌더링한다. .dnote 의 `media/` 첨부 자원 (PNG / JPEG 등) 을 [Canvas] 에 그리는 책임을
 * 가진다.
 *
 * 본 interface 는 다음을 명시적으로 책임지지 않는다 (책임 분리):
 *
 * - 좌표 변환 (EMU ↔ pixel) — `CoordinateSystem` 책임
 * - Image 입력 / 편집 / 자료 구조 — `ImageEngine` 책임
 * - Bitmap 캐싱 / 디코딩 — `ImageBitmapCache` 책임
 * - 텍스트 / 손글씨 / 도형 / 배경 — 별도 sub-renderer 책임
 *
 * # 좌표 계약
 *
 * - [element] 의 anchor / size 는 **page-local EMU** 기준이다. 호출자 (RenderingPipeline) 가
 *   상위 multi-page 변환을 담당한다.
 * - Pixel 변환은 [mediaContext.dpi] 를 통해 구현체 내부에서 수행한다.
 *
 * # 매체 시각 동등성
 *
 * Editor / Thumbnail / PDF 매체 모두 동일 [ImageElement] 입력에 대해 시각 동등 결과를
 * 보장한다. PDF Export 시에는 raster image 가 PDF 내부에 임베딩된다.
 *
 * # 도메인 명명 — `ImageRenderer`
 *
 * 약식 식별자 사용 금지. Renderer spec §11.3 의 도메인 명명 강제.
 *
 * # 패키지 분리 주의 (DRY 정책)
 *
 * 본 interface 는 `presentation.rendering` 패키지에 위치한다. 표준 구현체는 동일 명칭의
 * `presentation.image.rendering.ImageRendererImpl` (`Interface + InterfaceImpl` 패턴) — 패키지가
 * 다르므로 import 경로로 식별 가능하다.
 *
 * @see TextRenderer
 * @see StrokeRenderer
 * @see ShapeRenderer
 * @see RenderMediaContext
 */
interface ImageRenderer {

    /**
     * [ImageElement] 단일 인스턴스를 page-local 좌표계 안에서 렌더링한다.
     *
     * 호출자는 본 메서드 호출 전 [canvas] 를 element 가 속한 page 의 page-local 좌표계로
     * 정렬해 두어야 한다 (RenderingPipeline 책임).
     *
     * @param canvas 렌더링 대상 [Canvas]. 호출자가 page-local 좌표계로 정렬해야 한다.
     * @param element 렌더링할 [ImageElement]. 원본 키 · LOD · bounds · 변환 · 스타일을 담는다 — 원본은 [mediaContext] 의 원본 조회에서 찾는다.
     * @param mediaContext 매체 (Editor / Thumbnail / PDF) 별 DPI / 색상 공간 / target context.
     */
    fun render(canvas: Canvas, element: ImageElement, mediaContext: RenderMediaContext)

    /**
     * 선택된 이미지의 편집 핸들 (리사이즈 + 회전) 을 렌더링한다.
     *
     * 핸들 위치는 [ImageElement.bounds] 기반으로 산출되며, 흰색 채우기 + 파란색 테두리의
     * 원으로 표시된다. [ShapeRenderer.renderHandles] 와 동일한 시각을 보장한다. 시각 크기는
     * [chrome] 이 호출부의 화면 dp 규격을 표시 시점 배율로 역보정해 넘긴 값을 그대로 쓴다.
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param element 선택된 [ImageElement]
     * @param chrome 표시 시점 배율로 역보정된 핸들·테두리 시각 규격.
     * @param mediaContext 매체 문맥 — 핸들 위치의 픽셀 환산은 그 dpi([RenderMediaContext.dpi]).
     */
    fun renderHandles(canvas: Canvas, element: ImageElement, chrome: ResolvedHandleChrome, mediaContext: RenderMediaContext)

    /**
     * crop 편집-중 프리뷰를 렌더링한다 (편집 전용 경로).
     *
     * committed [render] 는 잘린 부분영역(crop window)만 그리지만, crop 편집 중에는 사용자가
     * 전체 소스를 보며 crop 창을 조정해야 하므로 **divergent 한 프리뷰**가 필요하다. 본 메서드는
     * 그 편집 전용 렌더를 담당하며, [render] / [renderHandles] 시그니처와 committed draw 경로는
     * 변경하지 않는다 (SRP — committed 순수성 보존).
     *
     * # 렌더 구성 (편집-중, committed 와 divergent)
     *
     * 1. full-source frame `F` 를 [element] 의 `bounds` 와 `style.crop` 로부터 역산한다
     *    (재편집 시 committed `bounds` 는 이미 잘린 부분영역이므로 소스 전체 프레임을 복원).
     * 2. `F` 안에 full bitmap(src=null, 전체 소스)을 그린다.
     * 3. `F` 안·crop 창(=`bounds`) 밖 영역을 반투명 dim overlay 로 덮는다.
     * 4. crop 창 outline + crop 조정 핸들(resize 핸들과 시각 구분)을 그린다.
     *
     * 모든 draw 는 committed draw 와 동일한 element transform 공간 안에서 수행되므로, 회전/스케일된
     * 이미지의 crop 편집에서도 프리뷰가 committed·핸들 hit 판정 공간과 정합한다.
     *
     * bitmap 획득은 committed 렌더와 동일한 캐시를 재사용한다 (DRY — 중복 디코딩 0).
     * bitmap 디코딩 실패 시에는 소스 부재로 프리뷰 본체를 그리지 않는다.
     *
     * @param canvas 렌더링 대상 [Canvas]. 호출자가 page-local 좌표계로 정렬한 상태.
     * @param element crop 편집 중인 ephemeral [ImageElement] (`bounds` = 현 crop 창, `style.crop` = 분율).
     * @param mediaContext 매체별 DPI / 색상 공간 / target context.
     * @param cropChrome 표시 시점 배율로 역보정된 crop outline·조정 핸들 마커의 시각 규격.
     */
    fun renderCropPreview(
        canvas: Canvas,
        element: ImageElement,
        mediaContext: RenderMediaContext,
        cropChrome: ResolvedCropChrome
    )
}
