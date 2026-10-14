package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.layout.PaintPool
import com.starpiece.docunote.presentation.layout.PaintPoolRole

/**
 * [TextRenderer] 의 표준 구현.
 *
 * # 책임 (Renderer spec §5.1 / §11.3)
 *
 * 본 클래스는 paragraph 단위 진입점의 표준 구현이다. multi-line / segment 단위 알고리즘을
 * [renderParagraph] 안에 응집하여, [DefaultPageRenderer]
 * 가 paragraph 단위 sub-renderer 로 위임할 수 있게 한다.
 *
 * # 알고리즘 (Spec §5.1)
 *
 * 1. **paragraph-local origin** — 호출자 ([DefaultPageRenderer]) 는 본 메서드 호출 전
 *    [Canvas] 좌표계를 page-local 로 정렬해 둔다. 본 메서드는 [paragraphTopPageLocal]
 *    (page-local EMU) 을 [Canvas] pixel 로 변환하여 첫 가시 line(`visibleLines.first`)
 *    좌상단 기준으로 그린다.
 * 2. **line-by-line 순회** — [ParagraphLineLayout.lines] 를 `visibleLines` 구간(경계 clamp
 *    후)만 순회.
 * 3. **baseline 산출** — 각 line 의 `currentTopY + line.baselineOffset (EMU → pixel)`.
 * 4. **alignment 적용** — `paragraph.format.alignment` 에 따라 line 의 시작 X 산출:
 *    - `LEFT`: `paragraphLeftX`
 *    - `CENTER`: `paragraphLeftX + (contentWidthPixel - lineWidthPixel) / 2f`
 *    - `RIGHT`: `paragraphLeftX + contentWidthPixel - lineWidthPixel`
 *    - `JUSTIFY`: `LEFT` 와 동일 fallback
 * 5. **segment 단위 렌더링** — 각 [com.starpiece.docunote.domain.layout.model.LineSegment]
 *    의 `text` / `run.format` / `widthEMU` 를 사용하여 [PaintPool.acquirePaint] 로
 *    획득한 [android.graphics.Paint] 로 [Canvas.drawText] 호출.
 * 6. **다음 line advance** — `currentTopY += line.lineHeight (EMU → pixel)`.
 *
 * # contentWidth 산출
 *
 * 본 클래스의 [renderParagraph] 시그니처는 `contentWidthEmu` 인자를 받지 않는다 — Spec
 * §11.3 의 시그니처 정의와 정합. contentWidth 는 본 메서드 내부에서
 * [ParagraphLineLayout.maxLineWidth] 로 산출한다. 이는 Spec §5.1 의 의사코드와 동등 —
 * alignment 기준 영역 (paragraph 안 contentWidth) 의 자연 정의가 "wrap 결과 line 들이
 * 차지할 수 있는 최대 너비" 이며, [com.starpiece.docunote.domain.layout.LayoutEngine]
 * 의 line-break 가 contentWidthEmu 안 fit 을 보장한 결과이므로 line 들의 `width` 최댓값이
 * contentWidthEmu 의 자연 fallback 이다. (호출자 [DefaultPageRenderer] 가 paragraph 의
 * page-local bounds 를 산출할 때 사용한 contentWidthEmu 와 의미가 일치.)
 *
 * # PaintPool 위임 (SRP 정합)
 *
 * Paint 생성 / Typeface 캐싱 / fake italic / underline / strikethrough / color 설정은
 * 모두 [PaintPool] 가 단일 책임으로 처리한다. 본 클래스는 [PaintPool.acquirePaint] 결과를
 * [Canvas.drawText] 에 전달만 한다.
 *
 * # 매체 시각 동등성
 *
 * Editor / Thumbnail / PDF 매체 모두 동일 [Paragraph] / [ParagraphLineLayout] / `visibleLines` /
 * [paragraphTopPageLocal] 입력에 대해 시각 동등 결과를 보장한다.
 * [RenderMediaContext.dpi] 차이는 [CoordinateSystem.emuToPixel] 의 두 번째 인자로 전달
 * 되어 좌표 변환에 흡수된다.
 *
 * # dirtyRect culling 정책 (책임 분리)
 *
 * paragraph 단위 dirtyRect culling 은 호출자 [DefaultPageRenderer] 가 수행한다. 본 클래스는
 * paragraph 가 호출되었으면 `visibleLines` 구간을 결정론적으로 그린다 (line 단위 culling 은
 * 본 메서드 영역 외 — Spec §5.1 의 base 알고리즘).
 *
 * # 도메인 명명 — `TextRendererImpl`
 *
 * 약식 식별자 (`TR`, `Renderer`) 사용 금지. Renderer spec §11.3 의 도메인 명명 강제.
 *
 * @property rasterPoolFor 매체 dpi 의 래스터 풀([PaintPoolRole.RASTER])을 만드는 공급 함수 — [Paint] /
 *                     Typeface / FontMetric 풀링을 그 풀에 위임한다(fake italic / underline / strikethrough /
 *                     color 처리를 풀이 단일 책임으로 흡수). 래스터 풀은 dpi 를 생성 인자로 받는 인스턴스라
 *                     (글자 크기 = pt × dpi / 72), 본 클래스가 [RenderMediaContext.dpi] 의 풀을 보유하고 dpi 가
 *                     바뀔 때만 이 함수로 새로 만든다 — 한 프레임에서 글자 위치와 글자 크기가 같은 dpi 를 쓴다.
 *
 * @see TextRenderer
 * @see PaintPool
 * @see DefaultPageRenderer
 */
class TextRendererImpl(
    private val rasterPoolFor: (Float) -> PaintPool
) : TextRenderer {

    /** 마지막으로 쓴 매체 dpi 의 래스터 풀 — [rasterPoolOf] 가 dpi 가 바뀔 때만 교체한다. */
    private var rasterPool: PaintPool? = null

    /** [dpi] 의 래스터 풀 — 직전과 같은 dpi 면 그 풀을 그대로 쓰고, 다르면(최초 포함) 새로 만든다. */
    private fun rasterPoolOf(dpi: Float): PaintPool {
        val current = rasterPool
        if (current != null && current.dpi == dpi) return current
        val created = rasterPoolFor(dpi)
        require(created.role == PaintPoolRole.RASTER) {
            "TextRendererImpl requires a RASTER pool, got ${created.role}"
        }
        rasterPool = created
        return created
    }

    override fun renderParagraph(
        canvas: Canvas,
        paragraph: Paragraph,
        lineLayout: ParagraphLineLayout,
        visibleLines: IntRange,
        paragraphTopPageLocal: PointEMU,
        mediaContext: RenderMediaContext
    ) {
        // 빈 lineLayout(문단 자체가 0 line) 또는 visibleLines == IntRange.EMPTY 는 방어가 아니라
        // 정당 입력이다 — 경계 스냅(computePageTextSlice)이 이 문단을 이 페이지에서 완전히
        // 절단한 산출이며, 그릴 line 이 없으므로 즉시 return 한다.
        if (lineLayout.lines.isEmpty() || visibleLines.isEmpty()) return

        // 비-EMPTY 범위에서는 아래 coerceIn 이 도달 불가하다 — 경계 스냅이 산출하는 양 끝은
        // 구성상 항상 [0, lastIndex] 안(findLineBoundaryIndex 가 line 경계 index 만 반환)이므로,
        // 이 coerce 는 호출자 계약 위반(범위 밖 index)에 대한 잔존 방어선일 뿐이다.
        val startIndex = visibleLines.first.coerceIn(0, lineLayout.lines.lastIndex)
        val endIndex = visibleLines.last.coerceIn(0, lineLayout.lines.lastIndex)

        val dpi = mediaContext.dpi
        val paintPool = rasterPoolOf(dpi)

        // paragraph-local origin 산출 (page-local EMU → pixel).
        //   emuToPixel(Long) 시그니처와 PointEMU(Long) 동형 호출.
        val paragraphLeftPixel = CoordinateSystem.emuToPixel(paragraphTopPageLocal.x, dpi)
        val paragraphTopPixel = CoordinateSystem.emuToPixel(paragraphTopPageLocal.y, dpi)

        // contentWidth 산출 — ParagraphLineLayout.maxLineWidth 를 자연 fallback 으로 사용.
        // line-break 가 contentWidthEmu 안 fit 을 보장한 결과이므로 line 들의 width 최댓값이
        // 정렬 기준 영역 너비와 의미적으로 일치한다 (LayoutEngine spec §3.4 / Renderer spec §5.1).
        // ParagraphLineLayout 의 width / baselineOffset / lineHeight / widthEMU 모두 Long 이라
        // emuToPixel(Long) 와 동형 정합한다.
        val contentWidthEmu = lineLayout.maxLineWidth
        val contentWidthPixel = CoordinateSystem.emuToPixel(contentWidthEmu, dpi)

        // line-by-line 순회 — visibleLines 구간만, currentTopY 는 paragraphTopPageLocal
        // (visibleLines.first line 좌상단) 에서 시작해 누적 (paragraph-local pixel).
        var currentTopY = paragraphTopPixel

        for (lineIndex in startIndex..endIndex) {
            val line = lineLayout.lines[lineIndex]
            val baselineY = currentTopY + CoordinateSystem.emuToPixel(line.baselineOffset, dpi)

            // alignment 적용 — line 의 시작 X 산출.
            val lineWidthPixel = CoordinateSystem.emuToPixel(line.width, dpi)
            val lineStartX = when (paragraph.format.alignment) {
                TextAlignment.LEFT -> paragraphLeftPixel
                TextAlignment.CENTER ->
                    paragraphLeftPixel + (contentWidthPixel - lineWidthPixel) / 2f
                TextAlignment.RIGHT ->
                    paragraphLeftPixel + contentWidthPixel - lineWidthPixel
                TextAlignment.JUSTIFY ->
                    // JUSTIFY 는 LEFT fallback.
                    paragraphLeftPixel
            }

            // segment 단위 렌더링 — Run.format → PaintPool.acquirePaint() → Canvas.drawText.
            var currentX = lineStartX
            for (segment in line.segments) {
                val text = segment.text
                if (text.isEmpty()) {
                    currentX += CoordinateSystem.emuToPixel(segment.widthEMU, dpi)
                    continue
                }

                // PaintPool 이 fake italic / underline / strikethrough / color / typeface
                // 를 모두 단일 책임으로 처리 (SRP 정합).
                val paint = paintPool.acquirePaint(segment.run.format)
                canvas.drawText(text, currentX, baselineY, paint)
                currentX += CoordinateSystem.emuToPixel(segment.widthEMU, dpi)
            }

            // 다음 line advance.
            currentTopY += CoordinateSystem.emuToPixel(line.lineHeight, dpi)
        }
    }
}
