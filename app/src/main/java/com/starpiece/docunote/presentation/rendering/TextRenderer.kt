package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.PointEMU

/**
 * 텍스트 sub-renderer interface.
 *
 * # 책임 (Renderer spec §11.3)
 *
 * Page-First Domain Model 의 [Paragraph] 를 page-local 좌표계 안에서 단일 책임으로
 * 렌더링한다. 책임은 다음과 같이 좁게 한정된다:
 *
 * - 입력으로 받은 [paragraph] / [lineLayout] / [visibleLines] / [paragraphTopPageLocal] /
 *   [mediaContext] 만 참조하여 렌더링
 * - Run 단위 / Line 단위 segment 렌더링
 * - 멀티 line wrap, 줄 가로 배치(정렬 · 첫 줄 들여쓰기 · 양쪽 정렬 — 도메인이 [ParagraphLineLayout] 에 실어 준 값) 적용
 * - 매체 (Editor / Thumbnail / PDF) 별 시각 정합은 [mediaContext] 가 강제
 *
 * 본 interface 는 다음을 명시적으로 책임지지 않는다 (책임 분리):
 *
 * - 좌표 변환 (EMU ↔ pixel) — `CoordinateSystem` 책임
 * - Paint 생성 — `PaintPool` 책임
 * - 줄 바꿈 계산 — `ILineBreaker` / `LayoutEngine` 책임
 * - Page 배경 (용지) — [BackgroundRenderer] 책임
 * - 손글씨 / 도형 / 이미지 — [StrokeRenderer] / [ShapeRenderer] / [ImageRenderer] 책임
 *
 * # 좌표 계약 (Renderer spec §11.3)
 *
 * - 모든 좌표는 **page-local EMU** 기준이다. 호출자 (RenderingPipeline) 가 상위 multi-page
 *   변환을 담당한다.
 * - [paragraphTopPageLocal] 은 [visibleLines] 의 첫 line 좌상단 page-local EMU 좌표다
 *   (paragraph 의 line 0 좌상단이 아니다).
 * - Pixel 변환은 [mediaContext.dpi] 를 통해 구현체 내부에서 수행한다.
 *
 * 본 interface 의 표준 구현은 [TextRendererImpl] 이다.
 *
 * # 도메인 명명 — `TextRenderer`
 *
 * 약식 식별자 (`TR`, `Renderer`) 사용 금지. Renderer spec §11.3 의 도메인 명명 강제.
 *
 * @see StrokeRenderer
 * @see ShapeRenderer
 * @see ImageRenderer
 * @see BackgroundRenderer
 * @see RenderMediaContext
 */
interface TextRenderer {

    /**
     * Paragraph 의 [visibleLines] 범위 line 을 page-local 좌표계 안에서 렌더링한다.
     *
     * 호출자는 본 메서드 호출 전 [canvas] 를 paragraph 의 page 격자 안 좌표계로 정렬해
     * 두어야 한다 (RenderingPipeline 책임). 본 메서드는 paragraph 자체의 line layout 중
     * [visibleLines] 구간만 그린다 — 페이지 경계로 걸친 paragraph 의 경우 부모 page 는
     * fit 되는 앞부분만, 자식 page 는 나머지 뒷부분만 각자의 [visibleLines] 로 호출된다.
     *
     * # 책임 분리
     *
     * - 본 메서드는 **paragraph 단위** 렌더링만 수행한다. paragraph 간 vertical advance,
     *   page break, multi-page composition 은 호출자 (RenderingPipeline) 책임이다.
     * - paragraph 의 background fill / border 등은 본 메서드 책임이 아니다 — 향후 별도
     *   sub-renderer 가 도입될 수 있다.
     *
     * @param canvas 렌더링 대상 [Canvas]. 호출자가 page-local 좌표계로 정렬해야 한다.
     * @param paragraph 렌더링할 [Paragraph]. Run 시퀀스를 담는다 — 정렬 · 줄 간격은 [lineLayout] 의 줄 배치 · 높이로 이미 반영돼 있다.
     * @param lineLayout [paragraph] 의 사전 계산된 line wrap 결과 ([ParagraphLineLayout]).
     * @param visibleLines [lineLayout.lines] 안에서 그릴 line index 범위 (inclusive). 전체
     *   line 을 그리려면 `0..lineLayout.lines.lastIndex` 를 명시한다.
     * @param paragraphTopPageLocal [visibleLines] 의 첫 line 좌상단의 page-local EMU 좌표
     *   ([PointEMU]).
     * @param mediaContext 매체 (Editor / Thumbnail / PDF) 별 DPI / 색상 공간 / target context.
     */
    fun renderParagraph(
        canvas: Canvas,
        paragraph: Paragraph,
        lineLayout: ParagraphLineLayout,
        visibleLines: IntRange,
        paragraphTopPageLocal: PointEMU,
        mediaContext: RenderMediaContext
    )
}
