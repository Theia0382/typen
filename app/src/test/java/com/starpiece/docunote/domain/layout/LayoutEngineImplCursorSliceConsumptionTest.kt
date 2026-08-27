package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.domain.layout.model.LineSegment
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * `resolveCaretPosition` / `resolveSelectionBounds` 의 `computePageTextSlice` entry 소비
 * 전환을 직접 겨냥한 테스트 — `LayoutEngineImplCursorQueryTest` (spacing=0 전건) 이 커버하지
 * 않는 세 축을 보강한다: ⑴ selection 의 spaceBefore 정합, ⑵ caret 의 displayPage 귀속
 * (페이지 자체가 틀리는 결함과 같은 페이지 안 Y 가 틀리는 결함의 구분), ⑶ slice entry 부재
 * 처분(caret fail-loud / selection skip).
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock [ITextMeasurement] / Mock [ILineBreaker] 만 사용.
 */
class LayoutEngineImplCursorSliceConsumptionTest {

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default()
    )

    private fun newEngine(lineBreaker: ILineBreaker): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = lineBreaker,
        cacheConfig = LayoutCacheConfig.default()
    )

    private fun paragraphWith(text: String, format: ParagraphFormat = ParagraphFormat()): Paragraph =
        Paragraph(
            id = ParagraphId.generate(),
            format = format,
            runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
        )

    /** margin 0 — contentArea = pageSize 전체. */
    private fun pageSettings(heightEmu: Long): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 1_000_000L, heightEmu = heightEmu),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    // =============================================================
    // selection — PermanentPage-표시 문단의 spaceBefore 정합 (entry.topYInContent 소비)
    // =============================================================

    /**
     * fixture: 2 문단 — `P0`(기본 포맷), `P1`(`spaceBefore = 25,000`). 둘 다 1-line
     * (50,000 EMU) 이라 `P1` 의 슬라이스 진입 Y 는 `P0` 높이(50,000) + `P1` 자기
     * spaceBefore(25,000) = 75,000.
     *
     * `resolveSelectionBounds` 가 `entry.topYInContent` 를 그대로 소비하면 selection rect
     * 의 top 도 75,000 이어야 한다 — caret 의 D-G3 와 같은 fixture 로 selection 경로를 pin.
     */
    @Test
    fun `resolveSelectionBounds within a PermanentPage-displayed paragraph includes the paragraph's own spaceBefore`() {
        val engine = newEngine()
        val p0 = paragraphWith("P0")
        val p1 = paragraphWith("P1", format = ParagraphFormat(spaceBefore = 25_000L))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings(heightEmu = 1_000_000L),
            overlays = emptyList(),
            flow = TextFlow(listOf(p0, p1)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)

        val fragments = engine.resolveSelectionBounds(
            document = document,
            startParagraphId = p1.id,
            startCharOffset = 0,
            endParagraphId = p1.id,
            endCharOffset = 2
        )

        assertThat(fragments).hasSize(1)
        assertThat(fragments[0].pageId).isEqualTo(page.id)
        assertThat(fragments[0].rects).hasSize(1)
        assertThat(fragments[0].rects[0].top).isEqualTo(75_000L)
        assertThat(fragments[0].rects[0].bottom).isEqualTo(125_000L)
    }

    // =============================================================
    // caret — findParagraphLocation 의 displayPage 귀속 (264 축과의 판별)
    // =============================================================

    /**
     * fixture: 단일 문단 "AAAABBBB"(8 char, 4-line × 2 char, line height 50,000) — 부모
     * contentArea.height = 100,000 (2 line 만 fit) → `lastFitCharInPara = 4`. 자식
     * EphemeralPage 의 flowRange 는 char [4, 8).
     *
     * `charOffset = 3`(< 4)과 `charOffset = 4`(>= 4)는 같은 문단 안 인접 위치이지만
     * `findParagraphLocation` 의 disambiguate 가 정확히 이 경계에서 caret 의 displayPage
     * (`CaretPosition.pageId`)를 부모 ↔ 자식으로 가른다 — 페이지 귀속 자체가 틀리는 결함
     * (264 축)과 같은 페이지 안 Y 좌표가 틀리는 결함(본 이슈 축)을 구분하는 지점을 직접 pin.
     */
    @Test
    fun `resolveCaretPosition attributes displayPage to the parent just before the fit boundary and to the child at it`() {
        val paragraph = paragraphWith("AAAABBBB")
        val breaker = StubLineBreaker()
        breaker.register(paragraph, segmentedLineLayout(paragraph, listOf(50_000L, 50_000L, 50_000L, 50_000L)))
        val engine = newEngine(breaker)
        val ephemeralId = PageId.generate()
        val parentPermanent = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings(heightEmu = 100_000L),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraph)),
            ephemeralPageIds = listOf(ephemeralId)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralId,
            pageSettings = pageSettings(heightEmu = 100_000L),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 0, startCharInPara = 4,
                endParaIndex = 0, endCharInPara = 8
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parentPermanent, ephemeralPage),
            metadata = null
        )

        val justBeforeBoundary = engine.resolveCaretPosition(document, paragraph.id, charOffset = 3)
        val atBoundary = engine.resolveCaretPosition(document, paragraph.id, charOffset = 4)

        assertThat(justBeforeBoundary).isNotNull()
        assertThat(justBeforeBoundary!!.pageId).isEqualTo(parentPermanent.id)
        // charOffset 3 은 line1([2,4)) 안 — 부모 slice 는 paragraph 0 을 topYInContent=0 로 표시하므로
        // line1 의 top 은 line0 의 높이(50,000) 그대로.
        assertThat(justBeforeBoundary.rect.top).isEqualTo(50_000L)
        assertThat(atBoundary).isNotNull()
        assertThat(atBoundary!!.pageId).isEqualTo(ephemeralId)
        // 자식의 flowRange 시작 line(line2, [4,6))이 곧 자식 slice 의 첫 가시 line — contentArea.top
        // 정렬 계약(AC2) 의 정직한 리터럴.
        assertThat(atBoundary.rect.top).isEqualTo(0L)
    }

    // =============================================================
    // slice entry 부재 처분 — caret fail-loud / selection skip
    // =============================================================

    /**
     * 두 PermanentPage(`ownerClaimant`, `realOwner`)가 같은 EphemeralPage id 를 자기
     * `ephemeralPageIds` 에 등록한 (I-D4/I-D6 관계 invariant 위반 — 단일 인스턴스 `init` 은
     * 검사하지 않아 직접 구성 가능한) 손상 Document 를 만든다. `findParagraphLocation` 은
     * 실제 문단을 보유한 `realOwner` 를 통해 자식을 찾지만, `computePageTextSlice` 의
     * `document.findParentPermanentPage` 는 `document.pages` 순서상 먼저 나오는
     * `ownerClaimant` 를 부모로 오인한다 — `ownerClaimant` 는 문단이 1개뿐이라 slice 산출
     * 구간이 `paraIndex` 를 포함하지 못해 entries 가 빈 list 가 된다 (§3.1.3 `lastPara` clamp).
     *
     * 이 손상 상태에서 caret 은 entry 부재를 불변식 위반으로 보고 fail-loud, selection 은
     * 그 displayPage 를 조용히 skip 한다는 계약을 각각 pin.
     */
    private fun buildDocumentWithMismatchedSliceOwner(): Triple<Document, PermanentPage, ParagraphId> {
        val ephemeralId = PageId.generate()
        val ownerClaimant = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings(heightEmu = 30_000L), // < lineHeight — 무관 (owner 로 오인만 됨)
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraphWith("X0"))),
            ephemeralPageIds = listOf(ephemeralId)
        )
        val y2 = paragraphWith("Y2")
        val realOwner = PermanentPage(
            id = PageId.generate(),
            // contentArea.height(30,000) < lineHeight(50,000) — 아무 것도 fit 하지 않음
            // (LayoutEngineImplDegenerateContentAreaTest 와 동일 패턴), paraIndex 2 가
            // 완전히 자식 안으로 판정되도록 함.
            pageSettings = pageSettings(heightEmu = 30_000L),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraphWith("Y0"), paragraphWith("Y1"), y2)),
            ephemeralPageIds = listOf(ephemeralId)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralId,
            pageSettings = pageSettings(heightEmu = 30_000L),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 2, startCharInPara = 0,
                endParaIndex = 3, endCharInPara = 0
            )
        )
        // ownerClaimant 가 realOwner 보다 앞선 순서 — findParentPermanentPage 가 ownerClaimant 를 반환.
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(ownerClaimant, realOwner, ephemeralPage),
            metadata = null
        )
        return Triple(document, realOwner, y2.id)
    }

    @Test
    fun `resolveCaretPosition fails loud when the slice owner resolved by computePageTextSlice omits the paragraph`() {
        val engine = newEngine()
        val (document, _, y2Id) = buildDocumentWithMismatchedSliceOwner()

        val exception = assertThrows(IllegalStateException::class.java) {
            engine.resolveCaretPosition(document, y2Id, charOffset = 0)
        }
        assertThat(exception.message).contains("paraIndex=2")
        assertThat(exception.message).contains("slice entry missing")
    }

    @Test
    fun `resolveSelectionBounds skips a displayPage when the slice owner it resolves omits the paragraph`() {
        val engine = newEngine()
        val (document, _, y2Id) = buildDocumentWithMismatchedSliceOwner()

        val fragments = engine.resolveSelectionBounds(
            document = document,
            startParagraphId = y2Id,
            startCharOffset = 0,
            endParagraphId = y2Id,
            endCharOffset = 1
        )

        assertThat(fragments).isEmpty()
    }
}

// =============================================================
// 본 파일 전용 fixture — registry 기반 ILineBreaker + segments 정합 line 분할
// =============================================================

/**
 * registry 기반 [ILineBreaker] — paragraph 별로 사전 등록된 [ParagraphLineLayout] 을 그대로
 * 반환한다. 등록되지 않은 paragraph 조회는 fixture 오조립 fail-loud.
 *
 * 공유 `MockMultiLineBreaker` 는 `segments = emptyList()` 라 [ParagraphLineLayout.findLineIndexForOffset]
 * 이 char offset 과 무관하게 항상 마지막 line 으로 퇴화한다 — caret 의 displayPage 판별처럼 line
 * 경계 자체를 검증해야 하는 fixture 는 이 registry 기반 breaker 로 실제 char 범위와 정합하는
 * `segments` 를 채워야 한다.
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
