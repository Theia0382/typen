package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.Paint
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.FormulaBoxes
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.domain.layout.model.LineSegment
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
 * 3. **baseline 산출** — 각 line 의 `currentTopY + line.baselineOffset (EMU → pixel)` — baselineOffset 은
 *    줄 간격으로 늘어난 공간([LineInfo.leading], 줄 박스 위쪽)을 포함하므로 글자가 줄 박스 아래쪽에 놓인다.
 * 4. **줄 시작 X** — `paragraphLeftX + emuToPixel(line.startX)`. 정렬 · 첫 줄 들여쓰기는 도메인의
 *    줄 가로 배치([com.starpiece.docunote.domain.layout.engine.LineHorizontalPlacement])가 [LineInfo.startX]
 *    에 이미 실어 두었다 — 렌더러는 정렬 산식을 갖지 않으며, caret · 선택 · hit test 가 같은 값을 쓴다.
 * 5. **segment 단위 렌더링** — 양쪽 정렬 간격이 없는 줄은 각
 *    [com.starpiece.docunote.domain.layout.model.LineSegment] 를 [PaintPool.acquirePaint] 의 Paint 로
 *    [Canvas.drawText] 한 번에 그리고 `widthEMU` 만큼 전진한다(밑줄 · 취소선은 Paint 플래그).
 * 6. **양쪽 정렬 줄** ([LineInfo.justifyGap] > 0) — 분배 단위([LineInfo.justifyUnitStarts] 가 경계)마다
 *    따로 그린다. 단위 `u` 의 X = 줄 시작 X + 그 segment 시작까지의 `widthEMU` 합(px) + segment 안 앞 단위들의
 *    래스터 advance + 간격(px) × u — segment 경계는 측정 EMU, segment 안은 래스터 advance 라는 세그먼트
 *    그리기의 오차 구조를 그대로 따른다. 글자는 장식 플래그를 끈 [PaintPool.acquireGlyphPaint] 로 그리고,
 *    밑줄 · 취소선은 [PaintPool.decorationLines] 의 치수로 segment 의 시각 구간(첫 단위 X ~ 다음 segment
 *    시작 X, 마지막 segment 는 줄 시각 끝)에 사각형 하나로 긋는다 — 간격 위로 장식이 이어진다.
 * 7. **다음 line advance** — `currentTopY += line.lineHeight (EMU → pixel)`.
 * 8. **인라인 수식 segment** ([com.starpiece.docunote.domain.layout.model.LineSegment.formula]) — 두 경로 모두
 *    대체 문자를 그리지 않는다. 상자에 결과가 있으면 [formulaRenderer] 로 segment X · 줄 baseline 에 그리고(색 = 그
 *    Run 의 글자 색), 결과가 없으면(조판 전 · 실패 · 무효) 자리 표지 문자열을 자리 표지 서식 + 오류 색 · 밑줄로 그린다.
 *    수식 위에는 밑줄 · 취소선을 긋지 않는다 — 수식에 쓰는 서식은 글자 크기 · 색뿐이다(ADR-0281).
 *
 * # PaintPool 위임 (SRP 정합)
 *
 * Paint 생성 / Typeface 캐싱 / fake italic / underline / strikethrough / color 설정과 장식 치수(여부 ·
 * 위치 · 두께 · 색)는 모두 [PaintPool] 가 단일 책임으로 처리한다. 본 클래스는 Paint 를 [Canvas.drawText]
 * 에 전달하고, 양쪽 정렬 줄에서만 [PaintPool.decorationLines] 가 낸 치수대로 장식 구간을 긋는다.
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
 * @property formulaRenderer 인라인 수식 결과를 그리는 sub-renderer — 화면 · PDF · 썸네일 공통(매체 차이는 dpi)
 *
 * @see TextRenderer
 * @see PaintPool
 * @see DefaultPageRenderer
 */
class TextRendererImpl(
    private val rasterPoolFor: (Float) -> PaintPool,
    private val formulaRenderer: FormulaRenderer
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

        // line-by-line 순회 — visibleLines 구간만, currentTopY 는 paragraphTopPageLocal
        // (visibleLines.first line 좌상단) 에서 시작해 누적 (paragraph-local pixel).
        var currentTopY = paragraphTopPixel

        for (lineIndex in startIndex..endIndex) {
            val line = lineLayout.lines[lineIndex]
            val baselineY = currentTopY + CoordinateSystem.emuToPixel(line.baselineOffset, dpi)

            // 줄 시작 X — 도메인 줄 가로 배치(정렬 · 첫 줄 들여쓰기)가 LineInfo.startX 에 실어 둔 값.
            val lineStartX = paragraphLeftPixel + CoordinateSystem.emuToPixel(line.startX, dpi)

            if (line.justifyGap > 0L) {
                drawJustifiedLine(canvas, line, lineStartX, baselineY, mediaContext, paintPool)
            } else {
                // segment 단위 렌더링 — Run.format → PaintPool.acquirePaint() → Canvas.drawText.
                var currentX = lineStartX
                for (segment in line.segments) {
                    if (segment.formula != null) {
                        drawFormula(canvas, segment, currentX, baselineY, mediaContext, paintPool)
                        currentX += CoordinateSystem.emuToPixel(segment.widthEMU, dpi)
                        continue
                    }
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
            }

            // 다음 line advance.
            currentTopY += CoordinateSystem.emuToPixel(line.lineHeight, dpi)
        }
    }

    /** 양쪽 정렬 줄의 segment 글자 버퍼 — [segmentAdvances] 가 segment 길이만큼 키워 다시 쓴다(그리기마다 할당하지 않음). */
    private var charBuffer = CharArray(0)

    /** [charBuffer] 의 글자별 래스터 advance 를 받는 버퍼 — 같은 수명. */
    private var advanceBuffer = FloatArray(0)

    /**
     * [text] 의 `[start, end)` 를 한 번 셰이핑한 글자별 래스터 advance — 앞 `end − start` 칸만 유효하다.
     *
     * 셰이핑 컨텍스트는 그 구간(segment) 전체다. 반환 배열은 다음 호출이 덮어쓰는 공유 버퍼다.
     */
    private fun segmentAdvances(paint: Paint, text: String, start: Int, end: Int): FloatArray {
        val count = end - start
        if (charBuffer.size < count) charBuffer = CharArray(count)
        if (advanceBuffer.size < count) advanceBuffer = FloatArray(count)
        text.toCharArray(charBuffer, 0, start, end)
        paint.getTextRunAdvances(charBuffer, 0, count, 0, count, false, advanceBuffer, 0)
        return advanceBuffer
    }

    /** 양쪽 정렬 줄의 밑줄 · 취소선 사각형을 그리는 채움 Paint — 색은 그릴 때마다 장식 치수의 색으로 정한다. */
    private val decorationPaint = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = true
    }

    /**
     * 양쪽 정렬 줄 — 분배 단위마다 글자를 그리고, 밑줄 · 취소선은 segment 시각 구간에 한 번 긋는다.
     *
     * 단위 `u` 의 X = [lineStartX] + segment 시작까지의 `widthEMU` 합(px) + segment 안 앞 단위들의 래스터
     * advance + 간격(px) × u. segment 시작 X 에는 그 segment 시작 이하에서 시작하는 단위 수만큼의 간격이
     * 들어 있다(단위 시작에 놓인 글자는 그 앞 간격을 넘은 자리).
     *
     * 래스터 advance 는 segment 하나를 한 번 셰이핑한 글자별 advance([Paint.getTextRunAdvances] — 정수 px
     * 올림이 없는 서브픽셀 값, ADR-0124)의 앞부분 합이다. `Paint.measureText` 는 폭을 정수 px 로 올리므로
     * 단위마다 따로 재 누적하면 올림이 쌓여 줄 끝이 본문 끝을 넘는다.
     */
    private fun drawJustifiedLine(
        canvas: Canvas,
        line: LineInfo,
        lineStartX: Float,
        baselineY: Float,
        mediaContext: RenderMediaContext,
        paintPool: PaintPool
    ) {
        val dpi = mediaContext.dpi
        val gapPx = CoordinateSystem.emuToPixel(line.justifyGap, dpi)
        val starts = line.justifyUnitStarts
        val lineVisualEndX = lineStartX + CoordinateSystem.emuToPixel(line.visualWidth, dpi)
        var segmentStartEmu = 0L
        var segmentStartChar = 0
        for ((segmentIndex, segment) in line.segments.withIndex()) {
            val segmentLength = segment.length
            // segment 시작 이하에서 시작하는 단위 수 — starts 가 오름차순이라 segment 안쪽 첫 단위 시작의 인덱스이기도 하다
            val unitsBeforeSegment = starts.count { it <= segmentStartChar }
            val segmentX = lineStartX + CoordinateSystem.emuToPixel(segmentStartEmu, dpi) + gapPx * unitsBeforeSegment
            if (segment.formula != null) {
                // 인라인 수식은 그 자체로 한 분배 단위 — 단위 X 에 통째로 그리고 장식을 긋지 않는다
                drawFormula(canvas, segment, segmentX, baselineY, mediaContext, paintPool)
            } else if (segmentLength > 0) {
                val format = segment.run.format
                val paint = paintPool.acquireGlyphPaint(format)
                val text = segment.run.text
                val advances = segmentAdvances(paint, text, segment.startOffset, segment.startOffset + segmentLength)
                // segment 안 단위를 차례로 — 단위 경계는 0 · segment 안쪽 단위 시작들 · segment 길이(segment-local)
                var nextStartIndex = unitsBeforeSegment
                var pieceStart = 0
                var piece = 0
                var prefix = 0f
                var consumed = 0
                while (true) {
                    val nextStart = starts.getOrNull(nextStartIndex)
                    val pieceEnd = if (nextStart != null && nextStart < segmentStartChar + segmentLength) {
                        nextStart - segmentStartChar
                    } else {
                        segmentLength
                    }
                    // segment 시작부터 이 단위 시작까지의 글자 advance 합
                    while (consumed < pieceStart) {
                        prefix += advances[consumed]
                        consumed++
                    }
                    canvas.drawText(
                        text,
                        segment.startOffset + pieceStart,
                        segment.startOffset + pieceEnd,
                        segmentX + prefix + gapPx * piece,
                        baselineY,
                        paint
                    )
                    if (pieceEnd == segmentLength) break
                    pieceStart = pieceEnd
                    piece++
                    nextStartIndex++
                }

                val decorations = paintPool.decorationLines(format)
                if (decorations.isNotEmpty()) {
                    val segmentEndX = if (segmentIndex == line.segments.lastIndex) {
                        lineVisualEndX
                    } else {
                        lineStartX + CoordinateSystem.emuToPixel(segmentStartEmu + segment.widthEMU, dpi) +
                            gapPx * starts.count { it <= segmentStartChar + segmentLength }
                    }
                    for (decoration in decorations) {
                        val top = baselineY + decoration.offsetFromBaselinePx
                        decorationPaint.color = decoration.color
                        canvas.drawRect(segmentX, top, segmentEndX, top + decoration.thicknessPx, decorationPaint)
                    }
                }
            }
            segmentStartEmu += segment.widthEMU
            segmentStartChar += segmentLength
        }
    }

    /**
     * 인라인 수식 segment 하나를 [x] · [baselineY] 에 그린다 — 결과가 있으면 [formulaRenderer], 없으면 자리 표지.
     *
     * 자리 표지는 레이아웃이 잰 것과 같은 문자열 · 서식([FormulaBoxes.placeholderText] · [FormulaBoxes.placeholderFormat])에
     * 오류 색 · 밑줄만 얹어 그린다 — 밑줄은 폭을 바꾸지 않는다.
     */
    private fun drawFormula(
        canvas: Canvas,
        segment: LineSegment,
        x: Float,
        baselineY: Float,
        mediaContext: RenderMediaContext,
        paintPool: PaintPool
    ) {
        val box = requireNotNull(segment.formula)
        val run = segment.run
        val layout = box.layout
        if (layout != null) {
            formulaRenderer.render(canvas, layout, x, baselineY, run.format.color, mediaContext)
            return
        }
        val piece = requireNotNull(run.formula) { "formula segment without a formula piece (run=${run.id.raw})" }
        val format = FormulaBoxes.placeholderFormat(run.format).copy(color = FORMULA_ERROR_COLOR, underline = true)
        canvas.drawText(FormulaBoxes.placeholderText(piece), x, baselineY, paintPool.acquirePaint(format))
    }

    companion object {
        /** 결과 없는 인라인 수식 자리 표지의 글자 색(ARGB) — 렌더 상수(레이아웃 무관). */
        const val FORMULA_ERROR_COLOR: Int = 0xFFC62828.toInt()
    }
}
