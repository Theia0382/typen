package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockMultiLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.domain.layout.model.LineSegment
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import org.junit.Test

/**
 * [LayoutEngineImpl.computePageTextSlice] 신설 계약의 도메인 리터럴 오라클.
 *
 * # 검증 매트릭스 (D-S1 ~ D-S9)
 *
 * | ID | 시나리오 |
 * |:-:|---|
 * | D-S1 | 부모(PermanentPage) 걸침 — 2줄 문단 중 line 0 만 fit |
 * | D-S2 | 자식(EphemeralPage) 걸침 — `startCharInPara > 0` |
 * | D-S3 | 문단 경계 정렬 오버플로(regime 2) — 부모 entries 에 over-fit 문단 부재 |
 * | D-S4 | chain 중간 자식 — start·endChar 양측 절단 |
 * | D-S5 | 경계 케이스 5종 — orphan / page 미발견 / 빈 fit / `lines.isEmpty()` / segments 0 단일 빈 line |
 * | D-S6 | spacing 가산 위치 (자식 fixture, `spaceBefore`/`spaceAfter` > 0) |
 * | D-S7 | 부모(PermanentPage) 걸침 + `spaceBefore` > 0 — 부모 fit regime 오라클 |
 * | D-S8 | 전제 불변식 — `totalHeight == lines.sumOf { it.lineHeight }` |
 * | D-S9 | `findLineIndexForOffset` 이 segments 정합 fixture 에서 실제로 작동함을 직접 관측 |
 *
 * spacing 리터럴은 자식 fixture(D-S6)와 부모 fit regime(D-S7) 양측으로 검증한다 —
 * `computeFitRange` 는 `computeFitRangeForViewport` 위임으로 fit 산식이 통합돼 있어, D-S7 이
 * 그 위임된 산식의 슬라이스층 귀결을 고정한다.
 *
 * # fixture 전략
 *
 * 실 [LayoutEngineImpl] + [StubLineBreaker](본 파일 전용 registry 기반 [ILineBreaker]) 조합 — 신설
 * API 라 pre-fix RED 개념이 없고, 정직성은 손계산 리터럴로 확보한다. 공유 [MockMultiLineBreaker]
 * 는 `segments = emptyList()` 라 [ParagraphLineLayout.findLineIndexForOffset] 이 걸침 fixture 에서
 * 항상 마지막 line 으로 퇴화한다 — [segmentedLineLayout] 이 실제 char offset 과 정합하는
 * `segments` 를 채워 이 퇴화를 피한다(D-S8 은 그 퇴화 위험이 없는 `totalHeight` 단일 불변식만
 * 검증하므로 [MockMultiLineBreaker] 를 그대로 쓴다).
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 *
 * @see LayoutEngineImpl.computePageTextSlice
 */
class LayoutEngineImplPageTextSliceTest {

    private fun newEngine(lineBreaker: ILineBreaker): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = lineBreaker,
        cacheConfig = LayoutCacheConfig.default()
    )

    // ==================== D-S1 ====================

    /**
     * 부모(PermanentPage) 걸침 — 2줄 문단(line0 100,000 / line1 150,000, 총 10 char 5/5 분할)
     * 이 contentArea.height 180,000 안에서 line0 만 fit.
     */
    @Test
    fun `D-S1 permanentPage straddle — last entry carries only the fitting line`() {
        val breaker = StubLineBreaker()
        val para = LayoutEngineV2Fixtures.paragraph(text = "0123456789")
        breaker.register(para, segmentedLineLayout(para, listOf(100_000L, 150_000L)))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 180_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(para))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val slice = engine.computePageTextSlice(doc, page.id)

        assertThat(slice).isNotNull()
        assertThat(slice!!.entries).hasSize(1)
        val last = slice.entries.last()
        assertThat(last.visibleLines).isEqualTo(0..0)
        assertThat(last.partialHeight).isEqualTo(100_000L)
        assertThat(last.topYInContent).isEqualTo(0L)
    }

    // ==================== D-S2 ====================

    /**
     * 자식(EphemeralPage) 걸침 — `startCharInPara = 5`(2줄 문단 P0 의 line1 부터) 로 시작해
     * P1 전체까지 이어지는 flowRange.
     */
    @Test
    fun `D-S2 ephemeralPage straddle — first entry starts mid-paragraph, next entry accumulates its height`() {
        val breaker = StubLineBreaker()
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "0123456789")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "next")
        breaker.register(p0, segmentedLineLayout(p0, listOf(100_000L, 150_000L)))
        breaker.register(p1, segmentedLineLayout(p1, listOf(80_000L)))
        val childId = PageId.generate()
        val parent = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(p0, p1),
            ephemeralPageIds = listOf(childId)
        )
        val child = LayoutEngineV2Fixtures.ephemeralPage(
            id = childId,
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 5, endParaIndex = 2, endCharInPara = 0)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(parent, child))
        val engine = newEngine(breaker)

        val slice = engine.computePageTextSlice(doc, childId)

        assertThat(slice).isNotNull()
        assertThat(slice!!.entries).hasSize(2)
        val first = slice.entries[0]
        assertThat(first.visibleLines).isEqualTo(1..1)
        assertThat(first.topYInContent).isEqualTo(0L)
        val next = slice.entries[1]
        assertThat(next.paraIndex).isEqualTo(1)
        assertThat(next.topYInContent).isEqualTo(150_000L) // = P0 의 line1 높이(그 다음 문단이 이어지는 위치)
    }

    // ==================== D-S3 ====================

    /**
     * 문단 경계 정렬 오버플로(regime 2) — P0(1줄, 100,000)가 contentArea.height(100,000)를
     * 정확히 채워 P1 은 첫 줄도 못 들어간다.
     */
    @Test
    fun `D-S3 boundary-aligned overflow — parent entries exclude the over-fit paragraph`() {
        val breaker = StubLineBreaker()
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "fit")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "AB")
        breaker.register(p0, segmentedLineLayout(p0, listOf(100_000L)))
        breaker.register(p1, segmentedLineLayout(p1, listOf(50_000L, 50_000L)))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(p0, p1))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val slice = engine.computePageTextSlice(doc, page.id)

        assertThat(slice).isNotNull()
        assertThat(slice!!.entries.map { it.paraIndex }).containsExactly(0)
    }

    // ==================== D-S4 ====================

    /**
     * chain 중간 자식 — flowRange 가 P0 의 두 번째 line 부터(`startCharInPara = 7`) P2 의 첫
     * line 중간까지(`endCharInPara = 2`) 걸쳐, 첫·끝 entry 모두 절단된다.
     */
    @Test
    fun `D-S4 mid-chain child truncates both the first and the last entry`() {
        val breaker = StubLineBreaker()
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "0123456789") // 10 chars, 5/5 분할
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "mid")
        val p2 = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGH") // 8 chars, 4/4 분할
        breaker.register(p0, segmentedLineLayout(p0, listOf(100_000L, 90_000L)))
        breaker.register(p1, segmentedLineLayout(p1, listOf(70_000L)))
        breaker.register(p2, segmentedLineLayout(p2, listOf(60_000L, 50_000L)))
        val childId = PageId.generate()
        val parent = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(p0, p1, p2),
            ephemeralPageIds = listOf(childId)
        )
        val child = LayoutEngineV2Fixtures.ephemeralPage(
            id = childId,
            // p0 의 line1(char[5,10)) 부터 시작(7 은 line1 중간) — p2 의 line0(char[0,4)) 중간(2)에서 종료.
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 7, endParaIndex = 2, endCharInPara = 2)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(parent, child))
        val engine = newEngine(breaker)

        val slice = engine.computePageTextSlice(doc, childId)

        assertThat(slice).isNotNull()
        assertThat(slice!!.entries.map { it.paraIndex }).containsExactly(0, 1, 2).inOrder()
        assertThat(slice.entries.first().visibleLines).isEqualTo(1..1)
        assertThat(slice.entries.last().visibleLines).isEqualTo(0..0)
    }

    // ==================== D-S5 (경계 케이스 5종) ====================

    /** D-S5a — orphan EphemeralPage(어떤 PermanentPage 에도 등록되지 않음) → null. */
    @Test
    fun `D-S5a orphan ephemeralPage resolves to null`() {
        val orphanId = PageId.generate()
        val orphan = LayoutEngineV2Fixtures.ephemeralPage(
            id = orphanId,
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 0, endParaIndex = 1, endCharInPara = 0)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(orphan))
        val engine = newEngine(StubLineBreaker())

        assertThat(engine.computePageTextSlice(doc, orphanId)).isNull()
    }

    /** D-S5b — document 안에 없는 PageId → null. */
    @Test
    fun `D-S5b page not found resolves to null`() {
        val page = LayoutEngineV2Fixtures.permanentPage()
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(StubLineBreaker())

        assertThat(engine.computePageTextSlice(doc, PageId.generate())).isNull()
    }

    /** D-S5c — 빈 fit(`computeFitRange` → `(0, 0)`, contentArea.height < 첫 line 높이) → entries 빈 list. */
    @Test
    fun `D-S5c empty fit yields empty entries`() {
        val breaker = StubLineBreaker()
        val para = LayoutEngineV2Fixtures.paragraph(text = "Hello")
        breaker.register(para, segmentedLineLayout(para, listOf(50_000L)))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 30_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(para))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val slice = engine.computePageTextSlice(doc, page.id)

        assertThat(slice).isNotNull()
        assertThat(slice!!.entries).isEmpty()
    }

    /**
     * D-S5d — `lineLayout.lines.isEmpty()`(LineInfo 0개) 인 문단 → `visibleLines` 빈 범위 +
     * `partialHeight == 0`. (`computeParagraphPartialHeight` 의 `lines.isEmpty()` 가드가
     * 개입하는 쪽.)
     */
    @Test
    fun `D-S5d paragraph with zero LineInfo yields empty visibleLines and zero partialHeight`() {
        val breaker = StubLineBreaker()
        val para = LayoutEngineV2Fixtures.paragraph(text = "x")
        breaker.register(
            para,
            ParagraphLineLayout(paragraphId = para.id.raw, lines = emptyList(), totalHeight = 0L)
        )
        val page = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(para))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val slice = engine.computePageTextSlice(doc, page.id)

        assertThat(slice).isNotNull()
        assertThat(slice!!.entries).hasSize(1)
        val entry = slice.entries.single()
        assertThat(entry.visibleLines).isEqualTo(IntRange.EMPTY)
        assertThat(entry.partialHeight).isEqualTo(0L)
    }

    /**
     * D-S5e — segments 0 인 "단일 빈 line"(빈 문단의 통상 표현, `lines.size == 1`) →
     * `visibleLines == 0..0` + `partial == lines[0].lineHeight`. (`computeParagraphPartialHeight`
     * 의 `lines.isEmpty()` 가드가 개입하지 않는 쪽.)
     */
    @Test
    fun `D-S5e blank paragraph single empty-segment line yields visibleLines 0-0 with its own lineHeight`() {
        val breaker = StubLineBreaker()
        val para = LayoutEngineV2Fixtures.paragraph(text = "")
        breaker.register(para, segmentedLineLayout(para, listOf(40_000L)))
        val page = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(para))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val slice = engine.computePageTextSlice(doc, page.id)

        assertThat(slice).isNotNull()
        val entry = slice!!.entries.single()
        assertThat(entry.visibleLines).isEqualTo(0..0)
        assertThat(entry.partialHeight).isEqualTo(40_000L)
    }

    // ==================== D-S6 ====================

    /**
     * spacing 가산 위치 — 자식(EphemeralPage) fixture, P0 `spaceBefore = 30,000` /
     * `spaceAfter = 20,000`, P1 `spaceBefore = 0`. 걸침 없이 두 문단 전체를 표시.
     */
    @Test
    fun `D-S6 spacing accumulates spaceBefore at entry, spaceAfter before the next entry`() {
        val breaker = StubLineBreaker()
        val p0 = LayoutEngineV2Fixtures.paragraph(
            text = "P0",
            format = ParagraphFormat(spaceBefore = 30_000L, spaceAfter = 20_000L)
        )
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "P1", format = ParagraphFormat(spaceBefore = 0L))
        breaker.register(p0, segmentedLineLayout(p0, listOf(100_000L)))
        breaker.register(p1, segmentedLineLayout(p1, listOf(90_000L)))
        val childId = PageId.generate()
        val parent = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(p0, p1),
            ephemeralPageIds = listOf(childId)
        )
        val child = LayoutEngineV2Fixtures.ephemeralPage(
            id = childId,
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 0, endParaIndex = 2, endCharInPara = 0)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(parent, child))
        val engine = newEngine(breaker)

        val slice = engine.computePageTextSlice(doc, childId)

        assertThat(slice).isNotNull()
        assertThat(slice!!.entries).hasSize(2)
        assertThat(slice.entries[0].topYInContent).isEqualTo(30_000L) // = P0 의 spaceBefore
        assertThat(slice.entries[1].topYInContent).isEqualTo(150_000L) // = 30,000 + 100,000 + 20,000
    }

    // ==================== D-S7 ====================

    /**
     * 부모(PermanentPage) 걸침 + `spaceBefore > 0` — `computeFitRange` 가 위임하는
     * `computeFitRangeForViewport` 의 슬라이스층 오라클.
     *
     * P0(spacing 없음, 1줄 50,000) 은 통째 fit. P1(`spaceBefore = 40,000`, 5줄 각 50,000 — D-G1
     * 과 동일 fixture) 은 spaceBefore 를 차감한 예산에서 3줄만 fit(150,000)한다. `spaceBefore` 를
     * 차감하지 않는 결함 있는 산식이라면 4줄이 fit 한다고 오판(`endParaIndex=1,
     * endCharInPara=40`)해 존재하지 않는 4번째 line 이 부모·자식 어디에도 그려지지 않는
     * 결과를 낳는다 — D-G1 이 고정하는 결함과 동일 원천을, 그 결함이 슬라이스층까지
     * 정확히 전파됨을 보여 검증한다.
     */
    @Test
    fun `D-S7 permanentPage straddle with spaceBefore deducts its own spacing from the partial-fit budget`() {
        val breaker = StubLineBreaker()
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "P0")
        val p1 = LayoutEngineV2Fixtures.paragraph(
            text = "0123456789".repeat(5), // 50 chars, 5 line × 10 char
            format = ParagraphFormat(spaceBefore = 40_000L)
        )
        breaker.register(p0, segmentedLineLayout(p0, listOf(50_000L)))
        breaker.register(p1, segmentedLineLayout(p1, listOf(50_000L, 50_000L, 50_000L, 50_000L, 50_000L)))
        // P0(50,000) + P1.spaceBefore(40,000) + 3 line(150,000) = 240,000 <= 250,000 이나
        // + 4번째 line(50,000) = 290,000 > 250,000 — 3줄까지만 fit.
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 250_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(p0, p1))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val slice = engine.computePageTextSlice(doc, page.id)

        assertThat(slice).isNotNull()
        assertThat(slice!!.entries.map { it.paraIndex }).containsExactly(0, 1).inOrder()
        assertThat(slice.entries.last().visibleLines).isEqualTo(0..2)
        assertThat(slice.entries[0].topYInContent).isEqualTo(0L)
        assertThat(slice.entries[1].topYInContent).isEqualTo(90_000L) // = P0 높이(50,000) + P1.spaceBefore(40,000)
    }

    // ==================== D-S8 ====================

    /**
     * 전제 불변식 — [MockMultiLineBreaker] 산출 [ParagraphLineLayout] 의
     * `totalHeight == lines.sumOf { it.lineHeight }`. 비걸침 경로의 렌더 높이 산출이 이 동치에
     * 의존하므로 직접 고정한다.
     */
    @Test
    fun `D-S8 totalHeight equals the sum of line heights`() {
        val para = LayoutEngineV2Fixtures.paragraph(text = "0123456789012345678901234567890")
        val layout = MockMultiLineBreaker(linesPerParagraph = 3, lineHeight = 50_000L)
            .calculateLineLayout(para, contentWidthEmu = 500_000L)

        assertThat(layout.totalHeight).isEqualTo(layout.lines.sumOf { it.lineHeight })
    }

    // ==================== D-S9 ====================

    /**
     * `findLineIndexForOffset` 이 segments 누적으로 line 을 찾으므로, segments 를 char 범위와
     * 정합시킨 fixture 에서 실제로 char offset → line index 를 정확히 산출함을 직접 관측한다 —
     * [MockMultiLineBreaker] 의 `segments = emptyList()` 였다면 항상 마지막 line(2) 으로
     * 퇴화했을 offset 들이다.
     */
    @Test
    fun `D-S9 findLineIndexForOffset resolves the correct line for segment-consistent fixtures`() {
        val para = LayoutEngineV2Fixtures.paragraph(text = "01234567890") // 11 chars → 4/4/3 분할
        val layout = segmentedLineLayout(para, listOf(10_000L, 10_000L, 10_000L))

        // line0=[0,4) line1=[4,8) line2=[8,11)
        assertThat(layout.findLineIndexForOffset(5)).isEqualTo(1)
        assertThat(layout.findLineIndexForOffset(9)).isEqualTo(2)
    }
}

// =============================================================
// 본 파일 전용 fixture — registry 기반 ILineBreaker + segments 정합 line 분할
// =============================================================

/**
 * registry 기반 [ILineBreaker] — paragraph 별로 사전 등록된 [ParagraphLineLayout] 을 그대로
 * 반환한다. 등록되지 않은 paragraph 조회는 fixture 오조립 fail-loud.
 */
private class StubLineBreaker : ILineBreaker {
    private val registry = mutableMapOf<String, ParagraphLineLayout>()

    fun register(paragraph: Paragraph, layout: ParagraphLineLayout) {
        registry[paragraph.id.raw] = layout
    }

    override fun calculateLineLayout(
        paragraph: Paragraph,
        contentWidthEmu: Long
    ): ParagraphLineLayout = registry[paragraph.id.raw]
        ?: error("StubLineBreaker: no registered layout for paragraph ${paragraph.id.raw}")
}

/**
 * [paragraph] 의 실제 run 텍스트를 [lineHeights].size 개 line 에 순서대로 균등 분배하고, 각
 * line 의 `segments`/`endCharOffset` 을 그 char 범위와 정확히 정합시킨다.
 *
 * [ParagraphLineLayout.findLineIndexForOffset] 은 `segments.sumOf { endOffset - startOffset }`
 * 누적으로 line 을 찾으므로, segments 가 비어 있으면 (공유 [MockMultiLineBreaker] 처럼) 항상
 * 마지막 line 으로 퇴화한다 — 본 helper 는 그 퇴화를 피하기 위한 이 파일 전용 fixture다.
 *
 * 문단 텍스트가 빈 문자열이면(길이 0) 모든 line 의 `segments` 는 빈 list, `endCharOffset` 은 0 —
 * "segments 0 인 단일 빈 line" 경계 케이스(D-S5e) 표현에 그대로 쓰인다.
 */
private fun segmentedLineLayout(paragraph: Paragraph, lineHeights: List<Long>): ParagraphLineLayout {
    require(lineHeights.isNotEmpty()) { "lineHeights must not be empty" }
    val run = paragraph.runs.first()
    val text = run.text
    val lineCount = lineHeights.size
    val base = text.length / lineCount
    val remainder = text.length % lineCount
    var offset = 0
    val lines = lineHeights.mapIndexed { idx, height ->
        val charCount = base + if (idx < remainder) 1 else 0
        val start = offset
        val end = (offset + charCount).coerceAtMost(text.length)
        offset = end
        LineInfo(
            lineIndex = idx,
            segments = if (end > start) {
                listOf(LineSegment(run = run, startOffset = start, endOffset = end, widthEMU = (end - start) * 1_000L))
            } else {
                emptyList()
            },
            lineHeight = height,
            baselineOffset = (height * 0.8).toLong(),
            width = (end - start) * 1_000L,
            endCharOffset = end
        )
    }
    return ParagraphLineLayout(paragraphId = paragraph.id.raw, lines = lines, totalHeight = lineHeights.sum())
}
