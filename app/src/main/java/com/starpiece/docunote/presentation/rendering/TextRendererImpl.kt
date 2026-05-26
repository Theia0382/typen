package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.layout.PaintPool

/**
 * [TextRenderer] 의 표준 구현 (DOCUNOTE-157 Stage 5).
 *
 * # 책임 (Renderer spec v0.1 §5.1 / §11.3)
 *
 * 본 클래스는 paragraph 단위 진입점의 표준 구현이다. multi-line / segment 단위 알고리즘
 * (DOCUNOTE-115 Stage 5 기반) 을 [renderParagraph] 안에 응집하여, [DefaultPageRenderer]
 * 가 paragraph 단위 sub-renderer 로 위임할 수 있게 한다.
 *
 * # 알고리즘 (Spec §5.1)
 *
 * 1. **paragraph-local origin** — 호출자 ([DefaultPageRenderer]) 는 본 메서드 호출 전
 *    [Canvas] 좌표계를 page-local 로 정렬해 둔다. 본 메서드는 [paragraphTopPageLocal]
 *    (page-local EMU) 을 [Canvas] pixel 로 변환하여 paragraph 좌상단 기준으로 그린다.
 * 2. **line-by-line 순회** — [ParagraphLineLayout.lines] 를 0 부터 마지막까지 순회.
 * 3. **baseline 산출** — 각 line 의 `currentTopY + line.baselineOffset (EMU → pixel)`.
 * 4. **alignment 적용** — `paragraph.format.alignment` 에 따라 line 의 시작 X 산출:
 *    - `LEFT`: `paragraphLeftX`
 *    - `CENTER`: `paragraphLeftX + (contentWidthPixel - lineWidthPixel) / 2f`
 *    - `RIGHT`: `paragraphLeftX + contentWidthPixel - lineWidthPixel`
 *    - `JUSTIFY`: `LEFT` 와 동일 fallback (Phase 3+ 영역)
 * 5. **segment 단위 렌더링** — 각 [com.starpiece.docunote.domain.layout.model.LineSegment]
 *    의 `text` / `run.format` / `widthEMU` 를 사용하여 [PaintPool.acquirePaint] 로
 *    획득한 [android.graphics.Paint] 로 [Canvas.drawText] 호출.
 * 6. **다음 line advance** — `currentTopY += line.lineHeight (EMU → pixel)`.
 *
 * # contentWidth 산출 (UDQ-1 정책 정합)
 *
 * 본 Stage 5 의 [renderParagraph] 시그니처는 `contentWidthEmu` 인자를 받지 않는다 — Spec
 * §11.3 의 시그니처 (Stage 2 정의) 정합. contentWidth 는 본 메서드 내부에서 `lineLayout`
 * 의 모든 line 들 가운데 최댓값 (`lines.maxOf { it.width }`) 으로 산출한다. 이는 Spec
 * §5.1 의 의사코드와 동등 — alignment 기준 영역 (paragraph 안 contentWidth) 의 자연 정의
 * 가 "wrap 결과 line 들이 차지할 수 있는 최대 너비" 이며, [com.starpiece.docunote.domain.layout.LayoutEngine]
 * 의 line-break 가 contentWidthEmu 안 fit 을 보장한 결과이므로 line 들의 `width` 최댓값이
 * contentWidthEmu 의 자연 fallback 이다. (호출자 [DefaultPageRenderer] 가 paragraph 의
 * page-local bounds 를 산출할 때 사용한 contentWidthEmu 와 의미가 일치.)
 *
 * # PaintPool 위임 (Stage 5 SRP 정합)
 *
 * Paint 생성 / Typeface 캐싱 / fake italic / underline / strikethrough / color 설정은
 * 모두 [PaintPool] 가 단일 책임으로 처리한다 (DOCUNOTE-69 Stage 3 / DOCUNOTE-142 Stage 3
 * 정합). 본 클래스는 [PaintPool.acquirePaint] 결과를 [Canvas.drawText] 에 전달만 한다.
 *
 * # 매체 시각 동등성 (UDQ-6 정합)
 *
 * Editor / Thumbnail / PDF 매체 모두 동일 [Paragraph] / [ParagraphLineLayout] /
 * [paragraphTopPageLocal] 입력에 대해 시각 동등 결과를 보장한다.
 * [RenderMediaContext.dpi] 차이는 [CoordinateSystem.emuToPixel] 의 두 번째 인자로 전달
 * 되어 좌표 변환에 흡수된다.
 *
 * # dirtyRect culling 정책 (Stage 4 / Stage 5 책임 분리)
 *
 * paragraph 단위 dirtyRect culling 은 호출자 [DefaultPageRenderer] 가 수행한다 (Stage 4
 * 책임). 본 클래스는 paragraph 가 호출되었으면 line 전체를 결정론적으로 그린다 (line 단위
 * culling 은 본 Stage 5 영역 외 — Spec §5.1 의 base 알고리즘).
 *
 * # 도메인 명명 — `TextRendererImpl`
 *
 * 약식 식별자 (`TR`, `Renderer`) 사용 금지. Renderer spec v0.1 §11.3 의 도메인 명명 강제.
 *
 * @property paintPool [Paint] / Typeface / FontMetric 풀링 위임 — 이미 fake italic /
 *                     underline / strikethrough / color 처리를 단일 책임으로 흡수한다.
 *
 * @see TextRenderer
 * @see PaintPool
 * @see DefaultPageRenderer
 */
class TextRendererImpl(
    private val paintPool: PaintPool
) : TextRenderer {

    override fun renderParagraph(
        canvas: Canvas,
        paragraph: Paragraph,
        lineLayout: ParagraphLineLayout,
        paragraphTopPageLocal: PointEMU,
        mediaContext: RenderMediaContext
    ) {
        // 빈 lineLayout 은 그릴 line 이 없으므로 즉시 return (defensive).
        if (lineLayout.lines.isEmpty()) return

        val dpi = mediaContext.dpi

        // paragraph-local origin 산출 (page-local EMU → pixel).
        // DOCUNOTE-163 Phase 1 Stage 2 (D5=A) — emuToPixel(Long) 격상 후 PointEMU(Long) 동형 호출 (변환 부재).
        val paragraphLeftPixel = CoordinateSystem.emuToPixel(paragraphTopPageLocal.x, dpi)
        val paragraphTopPixel = CoordinateSystem.emuToPixel(paragraphTopPageLocal.y, dpi)

        // contentWidth 산출 (UDQ-1 정책 정합 — line.width 최댓값을 자연 fallback 으로 사용).
        // line-break 가 contentWidthEmu 안 fit 을 보장한 결과이므로 line 들의 width 최댓값이
        // 정렬 기준 영역 너비와 의미적으로 일치한다 (LayoutEngine spec §3.4 / Renderer spec §5.1).
        // NOTE: ParagraphLineLayout 의 width/baselineOffset/lineHeight/widthEMU(Int) → emuToPixel(Long) 호환을 위한 .toLong() 임시 변환 (175 영역에서 LineLayout API Long 격상 시 자연 해소 — DOCUNOTE-163 D4=B 영역 분리).
        val contentWidthEmu = lineLayout.lines.maxOf { it.width }
        val contentWidthPixel = CoordinateSystem.emuToPixel(contentWidthEmu.toLong(), dpi)

        // line-by-line 순회 — currentTopY 누적 (paragraph-local pixel).
        var currentTopY = paragraphTopPixel

        for (line in lineLayout.lines) {
            val baselineY = currentTopY + CoordinateSystem.emuToPixel(line.baselineOffset.toLong(), dpi)

            // alignment 적용 — line 의 시작 X 산출.
            val lineWidthPixel = CoordinateSystem.emuToPixel(line.width.toLong(), dpi)
            val lineStartX = when (paragraph.format.alignment) {
                TextAlignment.LEFT -> paragraphLeftPixel
                TextAlignment.CENTER ->
                    paragraphLeftPixel + (contentWidthPixel - lineWidthPixel) / 2f
                TextAlignment.RIGHT ->
                    paragraphLeftPixel + contentWidthPixel - lineWidthPixel
                TextAlignment.JUSTIFY ->
                    // JUSTIFY 는 Phase 3+ 영역 — LEFT fallback.
                    paragraphLeftPixel
            }

            // segment 단위 렌더링 — Run.format → PaintPool.acquirePaint() → Canvas.drawText.
            var currentX = lineStartX
            for (segment in line.segments) {
                val text = segment.text
                if (text.isEmpty()) {
                    currentX += CoordinateSystem.emuToPixel(segment.widthEMU.toLong(), dpi)
                    continue
                }

                // PaintPool 이 fake italic / underline / strikethrough / color / typeface
                // 를 모두 단일 책임으로 처리 (Stage 5 SRP 정합).
                val paint = paintPool.acquirePaint(segment.run.format)
                canvas.drawText(text, currentX, baselineY, paint)
                currentX += CoordinateSystem.emuToPixel(segment.widthEMU.toLong(), dpi)
            }

            // 다음 line advance.
            currentTopY += CoordinateSystem.emuToPixel(line.lineHeight.toLong(), dpi)
        }
    }
}
