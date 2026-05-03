package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import com.starpiece.docunote.domain.document.model.StrokeElement

/**
 * 손글씨 sub-renderer interface (DOCUNOTE-157 Renderer Pipeline 재설계).
 *
 * # 책임 (Renderer spec v0.1 §11.3)
 *
 * Page-First Domain Model v2 의 [StrokeElement] 를 page-local 좌표계 안에서 단일 책임으로
 * 렌더링한다. 결정론적 Brush 정책 (Catmull-Rom Spline 보간 + variable-width outline path +
 * tangent-continuous caps) 의 시각 결과를 책임진다.
 *
 * 본 interface 는 다음을 명시적으로 책임지지 않는다 (책임 분리):
 *
 * - 좌표 변환 (EMU ↔ pixel) — `CoordinateSystem` 책임
 * - Stroke 입력 / 편집 / 자료 구조 — `StrokeEngine` 책임
 * - 텍스트 / 도형 / 이미지 / 배경 — 별도 sub-renderer 책임
 *
 * # 좌표 계약
 *
 * - [element] 의 모든 stroke point 는 **page-local EMU** 기준이다. 호출자
 *   (RenderingPipeline) 가 상위 multi-page 변환을 담당한다.
 * - Pixel 변환은 [mediaContext.dpi] 를 통해 구현체 내부에서 수행한다.
 *
 * # 매체 시각 동등성 (멀티 디바이스 일관성)
 *
 * Editor / Thumbnail / PDF 매체 모두 동일 [StrokeElement] 입력에 대해 시각 동등 결과를
 * 보장한다. [mediaContext] 의 target / dpi / colorSpaceHint 차이는 구현체가 흡수한다.
 *
 * # 도메인 명명 — `StrokeRenderer`
 *
 * 약식 식별자 사용 금지. Renderer spec v0.1 §11.3 의 도메인 명명 강제.
 *
 * @see TextRenderer
 * @see ShapeRenderer
 * @see ImageRenderer
 * @see RenderMediaContext
 */
interface StrokeRenderer {

    /**
     * [StrokeElement] 단일 인스턴스를 page-local 좌표계 안에서 렌더링한다.
     *
     * 호출자는 본 메서드 호출 전 [canvas] 를 element 가 속한 page 의 page-local 좌표계로
     * 정렬해 두어야 한다 (RenderingPipeline 책임).
     *
     * @param canvas 렌더링 대상 [Canvas]. 호출자가 page-local 좌표계로 정렬해야 한다.
     * @param element 렌더링할 [StrokeElement]. brush / 색상 / pressure curve 정보를 담는다.
     * @param mediaContext 매체 (Editor / Thumbnail / PDF) 별 DPI / 색상 공간 / target context.
     */
    fun render(canvas: Canvas, element: StrokeElement, mediaContext: RenderMediaContext)
}
