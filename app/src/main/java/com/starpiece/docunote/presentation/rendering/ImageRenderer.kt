package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import com.starpiece.docunote.domain.document.model.ImageElement

/**
 * 이미지 sub-renderer interface.
 *
 * # 책임 (Renderer spec v0.1 §11.3)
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
 * 약식 식별자 사용 금지. Renderer spec v0.1 §11.3 의 도메인 명명 강제.
 *
 * # 패키지 분리 주의 (DRY 정책)
 *
 * 본 interface 는 `presentation.rendering` 패키지에 위치한다. 표준 구현체는 동일 명칭의
 * `presentation.image.rendering.ImageRendererImpl` (legacy class 가
 * Kotlin convention `Interface + InterfaceImpl` 패턴 정합 안 rename) — 패키지가 다르므로
 * import 경로로 식별 가능하다.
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
     * @param element 렌더링할 [ImageElement]. media reference / anchor / size 정보를 담는다.
     * @param mediaContext 매체 (Editor / Thumbnail / PDF) 별 DPI / 색상 공간 / target context.
     */
    fun render(canvas: Canvas, element: ImageElement, mediaContext: RenderMediaContext)

    /**
     * 선택된 이미지의 편집 핸들 (리사이즈 + 회전) 을 렌더링한다.
     *
     * 핸들 위치는 [ImageElement.bounds] 기반으로 산출되며, 흰색 채우기 + 파란색 테두리의
     * 원으로 표시된다. [ShapeRenderer.renderHandles] 와 동일한 시각을 보장한다.
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param element 선택된 [ImageElement]
     */
    fun renderHandles(canvas: Canvas, element: ImageElement)
}
