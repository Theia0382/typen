package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import com.starpiece.docunote.application.viewmodel.element.CropRotationDrag
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.layout.model.RectPx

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
     * crop 모드 미리보기를 렌더링한다 (편집 화면 전용 경로 — PDF · 썸네일에는 쓰이지 않는다).
     *
     * committed [render] 는 crop rect 안만 그리지만, crop 모드에서는 이미지 원본 전체를 보며 crop rect 를 조정하므로 다른 그림을
     * 그린다. source rect 는 [element] 의 `bounds`(crop rect)와 `style.crop`(crop 평행사변형)에서 구한다
     * ([com.starpiece.docunote.application.viewmodel.element.ImageCropGeometry.sourcePlacement]) — crop rect 가 source 에 대해
     * 돌았으면 기운 사각형이다.
     *
     * # 그리는 순서
     *
     * 1. [dim] 의 바깥 사각형에서 source rect 를 뺀 영역을 2단계 dim 으로 덮는다(element 변환을 거친 source 다각형이 구멍).
     * 2. element 변환 안에서 이미지 원본 전체를 source rect 에 그린다.
     * 3. source rect 안 · crop rect 밖을 1단계 dim 으로 덮는다.
     * 4. crop rect 외곽선, crop 마크 뒤 흰 반투명 원, crop 마크를 그린다.
     * 5. 회전 핸들 원 — 끄지 않을 때는 crop rect 상단 중앙 위, 끄는 동안([rotationDrag])은 grab 반높이 + 오프셋 자리
     *    ([com.starpiece.docunote.domain.layout.model.HandlePosition]). 둘 다 element 로컬 점이라 화면의 회전은 element 변환이
     *    준다.
     *
     * 2 ~ 5 는 committed [render] 와 같은 element 변환 공간이라 미리보기 · committed · 핸들 판정이 정합한다. bitmap 은
     * committed 렌더와 같은 캐시를 쓴다. bitmap 이 없으면(디코딩 실패) 이미지 원본은 그리지 않고 나머지를 그린다.
     *
     * @param canvas 렌더링 대상 [Canvas]. 호출자가 page-local 좌표계로 정렬한 상태.
     * @param element crop 모드의 [ImageElement] (`bounds` = crop rect, `style.crop` = crop 평행사변형).
     * @param mediaContext 매체별 DPI / 색상 공간 / target context.
     * @param cropChrome 표시 시점 배율로 역보정된 crop rect 외곽선 · crop 마크 시각 규격.
     * @param handleChrome 표시 시점 배율로 역보정된 회전 핸들 원 · 오프셋 규격.
     * @param dim 두 단계 dim 의 바깥 사각형과 색.
     * @param rotationDrag 회전 핸들을 끄는 동안의 표시 입력 — 끌지 않으면 null.
     */
    fun renderCropPreview(
        canvas: Canvas,
        element: ImageElement,
        mediaContext: RenderMediaContext,
        cropChrome: ResolvedCropChrome,
        handleChrome: ResolvedHandleChrome,
        dim: CropDim,
        rotationDrag: CropRotationDrag?
    )
}

/**
 * crop 미리보기의 dim 입력.
 *
 * @property outerPx 2단계 dim 이 덮는 바깥 사각형 — 호출 Canvas 좌표(owner 페이지 page-local px). 편집 화면의 보이는 영역을
 *   넉넉히 덮는 크기다.
 * @property strongArgb 2단계 dim 색(ARGB) — source rect 밖.
 * @property lightArgb 1단계 dim 색(ARGB) — source rect 안 · crop rect 밖.
 */
data class CropDim(val outerPx: RectPx, val strongArgb: Int, val lightArgb: Int)
