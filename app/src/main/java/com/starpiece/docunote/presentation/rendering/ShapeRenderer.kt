package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import com.starpiece.docunote.domain.document.model.ShapeElement

/**
 * 도형 sub-renderer interface (DOCUNOTE-157 Renderer Pipeline 재설계).
 *
 * # 책임 (Renderer spec v0.1 §11.3)
 *
 * Page-First Domain Model v2 의 [ShapeElement] 를 page-local 좌표계 안에서 단일 책임으로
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
 * # 도메인 명명 — `ShapeRenderer`
 *
 * 약식 식별자 사용 금지. Renderer spec v0.1 §11.3 의 도메인 명명 강제.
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
     */
    fun render(canvas: Canvas, element: ShapeElement, mediaContext: RenderMediaContext)
}
