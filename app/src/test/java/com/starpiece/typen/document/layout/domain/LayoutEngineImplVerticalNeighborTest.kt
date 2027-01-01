package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.FlowRange
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.VerticalDirection
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.RegistryLineBreaker
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.document.ILineBreaker

/**
 * [LayoutEngineImpl.resolveVerticalNeighbor] 단위 가드 — P8 순회 규칙(문단 안 다음 라인 → 같은
 * 페이지 인접 entry → 다음 페이지 전진 → 문서 끝 null) + D5 wrap 경계 상한 + P22 fail-loud.
 *
 * 조립은 이 이슈 공통 조립(§2.5 — `LayoutEngineImpl(MockTextMeasurement, RegistryLineBreaker,
 * LayoutCacheConfig.default())`, margins 0 이면 page-local = contentArea-local, W = 1,000
 * EMU/글자)의 케이스별 최소 변형이다.
 */
class LayoutEngineImplVerticalNeighborTest {

    private fun newEngine(breaker: ILineBreaker): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = breaker,
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    /** 길이 [length] 의 결정론적 텍스트 (A..Z 순환) — 실제 문자 값은 문제되지 않는다 (MockTextMeasurement 는 길이만 본다). */
    private fun charText(length: Int): String =
        (0 until length).joinToString("") { ('A' + it % 26).toString() }

    private fun paragraph(text: String, format: ParagraphFormat = ParagraphFormat()): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = format,
        runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
    )

    private fun zeroMarginSettings(heightEmu: Long = 400_000L, widthEmu: Long = 400_000L): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = Emu(widthEmu), heightEmu = Emu(heightEmu)),
        margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
    )

    // ==================== ⓐ 문단 안 다음/이전 라인 (goal X 가 대상 라인 폭 미만) ====================

    @Test
    fun `a - within-paragraph Down and Up neighbor with mid-width goal`() {
        val breaker = RegistryLineBreaker()
        val para = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        breaker.register(para, segmentedLineLayout(para, List(3) { 50_000L }, charSplits = listOf(4, 4, 3)))
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = zeroMarginSettings(),
            paragraphs = listOf(para)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val down = engine.resolveVerticalNeighbor(
            document, para.id, 5, CursorAffinity.Downstream, VerticalDirection.Down, Emu(1_000L)
        )!!
        assertThat(down.lineIndex).isEqualTo(2)
        assertThat(down.charOffset).isEqualTo(9)

        val up = engine.resolveVerticalNeighbor(
            document, para.id, 5, CursorAffinity.Downstream, VerticalDirection.Up, Emu(1_000L)
        )!!
        assertThat(up.lineIndex).isEqualTo(0)
        assertThat(up.charOffset).isEqualTo(1)
    }

    // ==================== ⓑ I-EE8 wrap 경계 상한 — 비말단·말단 공통 endCharOffset ====================

    /**
     * I-EE8(ADR-0108) — 비말단 line 의 상한은 `endCharOffset` 그대로(clamp 없음)다. line 1(12자,
     * `startCharOffset` 12 + 5자 = `endCharOffset` 17)에 정확히 닿는다. 그 자리는 line 1 의
     * wrap 경계 끝이라 압축된 [CursorAffinity] 는 [CursorAffinity.Upstream] 이다(압축 규칙).
     */
    @Test
    fun `b - goal exceeding a non-terminal line width lands on lineEndCaretOffset with Upstream affinity`() {
        val breaker = RegistryLineBreaker()
        val para = LayoutEngineV2Fixtures.paragraph(text = charText(29))
        breaker.register(para, segmentedLineLayout(para, List(3) { 50_000L }, charSplits = listOf(12, 5, 12)))
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(para))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val neighbor = engine.resolveVerticalNeighbor(
            document, para.id, 0, CursorAffinity.Downstream, VerticalDirection.Down, Emu(10_000L)
        )!!

        assertThat(neighbor.lineIndex).isEqualTo(1)
        assertThat(neighbor.charOffset).isEqualTo(17)
        assertThat(neighbor.affinity).isEqualTo(CursorAffinity.Upstream)
    }

    /**
     * G7 신설 — 부모 fit 경계(G5 픽스처 "AAAABBBB" 4×2, 부모 2줄 fit, `lastFit = 4`)에서 Up
     * 착지가 그 경계에 정확히 닿으면 압축된 [CursorAffinity] 가 [CursorAffinity.Upstream] 이다
     * (ADR-0107 — wrap 경계와 페이지 fit 경계가 같은 압축 규칙을 공유한다). 자식 EphemeralPage 의
     * line 0(char [4,6))에서 Up 하면 부모의 마지막 가시 line(line 1, `endCharOffset = 4`)으로
     * 착지한다.
     */
    @Test
    fun `g2 - Up landing exactly on the parent fit boundary compresses to Upstream affinity`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "AAAABBBB")
        val breaker = RegistryLineBreaker()
        breaker.register(paragraph, segmentedLineLayout(paragraph, listOf(50_000L, 50_000L, 50_000L, 50_000L)))
        val engine = newEngine(breaker)
        val ephemeralId = PageId.generate()
        val parentPermanent = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(widthEmu = 1_000_000L, heightEmu = 100_000L),
            paragraphs = listOf(paragraph),
            ephemeralPageIds = listOf(ephemeralId)
        )
        val ephemeralPage = LayoutEngineV2Fixtures.ephemeralPage(
            id = ephemeralId,
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(widthEmu = 1_000_000L, heightEmu = 100_000L),
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 4, endParaIndex = 0, endCharInPara = 8)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(parentPermanent, ephemeralPage))

        // 자식의 첫 가시 line(line 2, offset 4)에서 Up — 같은 entry 안 위 line 이 없어 부모의
        // 마지막 가시 line(line 1)으로 전진한다. goalX 는 line 1 width(2,000) 이상으로 둬 상한
        // (lineEndCaretOffset(1) = 4)에 정확히 닿게 한다.
        val neighbor = engine.resolveVerticalNeighbor(
            document, paragraph.id, 4, CursorAffinity.Downstream, VerticalDirection.Up, Emu(10_000L)
        )!!

        assertThat(neighbor.charOffset).isEqualTo(4)
        assertThat(neighbor.affinity).isEqualTo(CursorAffinity.Upstream)
    }

    /**
     * G5 픽스처(g2 와 동일 조립, "AAAABBBB" 4×2, 부모 2줄 fit)의 반대 방향 — 부모의 마지막 가시
     * line(line 1, `endCharOffset = 4`) 끝에 선 [CursorAffinity.Upstream] 커서에서 Down 하면,
     * `location.displayPage` 가 부모인 채로 후보 라인 전진이 자식의 첫 가시 line(line 2, offset
     * [4,6))까지 이어져야 한다(fail-loud 3지점 실주행 — 페이지 경계 × 상하 이동 교차). goalX 500 은
     * line 2 width(2,000) 안이라 경계 압축이 개입하지 않는 무보정 착지다.
     */
    @Test
    fun `g2b - Down from the parent fit boundary Upstream cursor lands on the child's first line`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "AAAABBBB")
        val breaker = RegistryLineBreaker()
        breaker.register(paragraph, segmentedLineLayout(paragraph, listOf(50_000L, 50_000L, 50_000L, 50_000L)))
        val engine = newEngine(breaker)
        val ephemeralId = PageId.generate()
        val parentPermanent = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(widthEmu = 1_000_000L, heightEmu = 100_000L),
            paragraphs = listOf(paragraph),
            ephemeralPageIds = listOf(ephemeralId)
        )
        val ephemeralPage = LayoutEngineV2Fixtures.ephemeralPage(
            id = ephemeralId,
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(widthEmu = 1_000_000L, heightEmu = 100_000L),
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 4, endParaIndex = 0, endCharInPara = 8)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(parentPermanent, ephemeralPage))

        val neighbor = engine.resolveVerticalNeighbor(
            document, paragraph.id, 4, CursorAffinity.Upstream, VerticalDirection.Down, Emu(500L)
        )!!

        assertThat(neighbor.lineIndex).isEqualTo(2)
        assertThat(neighbor.charOffset).isEqualTo(4)
        assertThat(neighbor.affinity).isEqualTo(CursorAffinity.Downstream)
    }

    @Test
    fun `b - goal within a non-terminal line width maps via locateXInLine (no clamp)`() {
        val breaker = RegistryLineBreaker()
        val para = LayoutEngineV2Fixtures.paragraph(text = charText(29))
        breaker.register(para, segmentedLineLayout(para, List(3) { 50_000L }, charSplits = listOf(12, 5, 12)))
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(para))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val neighbor = engine.resolveVerticalNeighbor(
            document, para.id, 12, CursorAffinity.Downstream, VerticalDirection.Down, Emu(10_000L)
        )!!

        assertThat(neighbor.lineIndex).isEqualTo(2)
        assertThat(neighbor.charOffset).isEqualTo(27)
    }

    @Test
    fun `b - terminal line variant clamps to endCharOffset exactly (no minus-1)`() {
        val breaker = RegistryLineBreaker()
        val para = LayoutEngineV2Fixtures.paragraph(text = charText(17))
        breaker.register(para, segmentedLineLayout(para, List(2) { 50_000L }, charSplits = listOf(12, 5)))
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(para))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val neighbor = engine.resolveVerticalNeighbor(
            document, para.id, 0, CursorAffinity.Downstream, VerticalDirection.Down, Emu(10_000L)
        )!!

        assertThat(neighbor.lineIndex).isEqualTo(1)
        assertThat(neighbor.charOffset).isEqualTo(17)
    }

    // ==================== ⓒ 문단 경계 (spacing) — Y 무관, 인접 entry 로만 전진 ====================

    @Test
    fun `c - paragraph boundary with spacing advances to the next paragraph's first line unaffected by spacing`() {
        val breaker = RegistryLineBreaker()
        val p1 = LayoutEngineV2Fixtures.paragraph(text = charText(4))
        val p2 = paragraph(charText(5), format = ParagraphFormat(spaceBefore = Emu(20_000L)))
        breaker.register(p1, segmentedLineLayout(p1, listOf(50_000L)))
        breaker.register(p2, segmentedLineLayout(p2, listOf(50_000L)))
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = zeroMarginSettings(), paragraphs = listOf(p1, p2)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val neighbor = engine.resolveVerticalNeighbor(
            document, p1.id, 2, CursorAffinity.Downstream, VerticalDirection.Down, Emu(2_000L)
        )!!

        assertThat(neighbor.paragraphId).isEqualTo(p2.id)
        assertThat(neighbor.lineIndex).isEqualTo(0)
        assertThat(neighbor.charOffset).isEqualTo(2)

        // Up 대칭 — spacing 은 여전히 Y 산식에 무관, 같은 픽스처에서 p2 offset 2 Up → p1 line 0.
        val up = engine.resolveVerticalNeighbor(
            document, p2.id, 2, CursorAffinity.Downstream, VerticalDirection.Up, Emu(2_000L)
        )!!

        assertThat(up.paragraphId).isEqualTo(p1.id)
        assertThat(up.lineIndex).isEqualTo(0)
        assertThat(up.charOffset).isEqualTo(2)
    }

    /**
     * `findVerticalNeighborInSlice` 의 Up 경로 전용 가드 — 이전 문단이 다중 라인일 때 Up 이 그
     * 문단의 **마지막** 라인(`visibleLines.last`)으로 착지함을 독립 리터럴로 확인한다. p1 을
     * 단일 라인으로 둔 위 `c` 테스트는 `.first`·`.last` 가 같은 라인을 가리켜 이 분기를
     * 판별하지 못한다 — p1 을 3-line 균등 분할(`[3,3,3]`)로 바꿔 `.first`(line 0) 와
     * `.last`(line 2) 가 실제로 발산하게 한다.
     *
     * 기대 리터럴은 독립 손계산이다 — p1 line 2 는 char 구간 `[6,9)`(lineStart 6). goalX
     * 2,500 EMU, W = 1,000 EMU/글자 → `floor(2,500 / 1,000) = 2`, charOffset = lineStart(6) + 2
     * = 8. `.first`(line 0, lineStart 0) 였다면 charOffset 은 2 가 되어 판별 가능하게 발산한다.
     */
    @Test
    fun `c2 - within-paragraph boundary Up crossing lands on the previous paragraph's last line, not its first`() {
        val breaker = RegistryLineBreaker()
        val p1 = LayoutEngineV2Fixtures.paragraph(text = charText(9))
        val p2 = LayoutEngineV2Fixtures.paragraph(text = charText(3))
        breaker.register(p1, segmentedLineLayout(p1, List(3) { 50_000L }, charSplits = listOf(3, 3, 3)))
        breaker.register(p2, segmentedLineLayout(p2, listOf(50_000L)))
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = zeroMarginSettings(), paragraphs = listOf(p1, p2)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val neighbor = engine.resolveVerticalNeighbor(
            document, p2.id, 1, CursorAffinity.Downstream, VerticalDirection.Up, Emu(2_500L)
        )!!

        assertThat(neighbor.paragraphId).isEqualTo(p1.id)
        assertThat(neighbor.lineIndex).isEqualTo(2)
        assertThat(neighbor.charOffset).isEqualTo(8)
    }

    // ==================== ⓓ 빈 문단 진입 — width 0 이라 항상 offset 0 ====================

    @Test
    fun `d - entering an empty paragraph lands at offset 0 regardless of goal X`() {
        val breaker = RegistryLineBreaker()
        val nonEmpty = LayoutEngineV2Fixtures.paragraph(text = charText(4))
        val empty = LayoutEngineV2Fixtures.paragraph(text = "")
        breaker.register(nonEmpty, segmentedLineLayout(nonEmpty, listOf(50_000L)))
        breaker.register(empty, segmentedLineLayout(empty, listOf(50_000L), charSplits = listOf(0)))
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = zeroMarginSettings(), paragraphs = listOf(nonEmpty, empty)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val neighbor = engine.resolveVerticalNeighbor(
            document, nonEmpty.id, 1, CursorAffinity.Downstream, VerticalDirection.Down, Emu(500L)
        )!!

        assertThat(neighbor.paragraphId).isEqualTo(empty.id)
        assertThat(neighbor.charOffset).isEqualTo(0)

        // Up 대칭 — empty 에서 Up 하면 nonEmpty (4 char, W = 1,000 EMU/글자) 로 진입. goalX
        // 1,500 → floor(1,500 / 1,000) = 1.
        val up = engine.resolveVerticalNeighbor(
            document, empty.id, 0, CursorAffinity.Downstream, VerticalDirection.Up, Emu(1_500L)
        )!!

        assertThat(up.paragraphId).isEqualTo(nonEmpty.id)
        assertThat(up.lineIndex).isEqualTo(0)
        assertThat(up.charOffset).isEqualTo(1)
    }

    // ==================== ⓔ 문서 끝 — null (한 가지 뜻) ====================

    @Test
    fun `e - Down past the last line and Up past the first line both return null (document end)`() {
        val breaker = RegistryLineBreaker()
        val para = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        breaker.register(para, segmentedLineLayout(para, List(3) { 50_000L }, charSplits = listOf(4, 4, 3)))
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(para))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        assertThat(
            engine.resolveVerticalNeighbor(document, para.id, 10, CursorAffinity.Downstream, VerticalDirection.Down, Emu(0L))
        ).isNull()
        assertThat(
            engine.resolveVerticalNeighbor(document, para.id, 1, CursorAffinity.Downstream, VerticalDirection.Up, Emu(0L))
        ).isNull()
    }

    // ==================== ⓕ 흐름 횡단 — contentArea-local goal X 가 다른 margin 페이지에서도 보존 ====================

    /**
     * 한계 — [RegistryLineBreaker] 는 `contentWidthEmu` 를 무시하고 등록된 [ParagraphLineLayout]
     * 을 그대로 반환하므로, 이 오라클은 goal X 의 contentArea-local 성질(서로 다른 margin 을 가진
     * 페이지 사이에서도 같은 값으로 보존됨)만 판별한다 — 대상 격자의 폭 선택(폭에 따라 어느
     * line-break 격자를 골라 쓰는지) 은 이 테스트로 판별되지 않는다.
     */
    @Test
    fun `f - crossing a PermanentPage flow boundary preserves contentArea-local goal X`() {
        val breaker = RegistryLineBreaker()
        val p1 = LayoutEngineV2Fixtures.paragraph(text = charText(3))
        val p2 = LayoutEngineV2Fixtures.paragraph(text = charText(10))
        breaker.register(p1, segmentedLineLayout(p1, listOf(50_000L)))
        breaker.register(p2, segmentedLineLayout(p2, listOf(50_000L)))
        val page1 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = zeroMarginSettings(),
            paragraphs = listOf(p1)
        )
        val page2 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = PageSettings(
                pageSize = PageSize(widthEmu = Emu(2_000_000L), heightEmu = Emu(400_000L)),
                margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(500_000L))
            ),
            paragraphs = listOf(p2)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page1, page2))
        val engine = newEngine(breaker)

        val neighbor = engine.resolveVerticalNeighbor(
            document, p1.id, 1, CursorAffinity.Downstream, VerticalDirection.Down, Emu(7_000L)
        )!!

        assertThat(neighbor.paragraphId).isEqualTo(p2.id)
        assertThat(neighbor.lineIndex).isEqualTo(0)
        assertThat(neighbor.charOffset).isEqualTo(7)
    }

    // ==================== ⓖ 오버플로 — 부모 fit 경계 초과분이 자식 EphemeralPage 로 착지 ====================

    @Test
    fun `g - overflow into child EphemeralPage lands there, reciprocal Up returns to the parent`() {
        val fixture = LayoutEngineV2Fixtures.elevenCharOverflowChain()
        val engine = fixture.engine
        val laidOut = fixture.document
        val para = fixture.paragraph
        val parent = fixture.parent
        val child = fixture.child

        val down = engine.resolveVerticalNeighbor(
            laidOut, para.id, 5, CursorAffinity.Downstream, VerticalDirection.Down, Emu(1_000L)
        )!!
        assertThat(down.lineIndex).isEqualTo(2)
        assertThat(down.charOffset).isEqualTo(9)
        assertThat(engine.resolveCaretPosition(laidOut, down.paragraphId, down.charOffset, down.affinity)!!.pageId)
            .isEqualTo(child.id)

        val up = engine.resolveVerticalNeighbor(
            laidOut, para.id, 9, CursorAffinity.Downstream, VerticalDirection.Up, Emu(1_000L)
        )!!
        assertThat(up.lineIndex).isEqualTo(1)
        assertThat(up.charOffset).isEqualTo(5)
        assertThat(engine.resolveCaretPosition(laidOut, up.paragraphId, up.charOffset, up.affinity)!!.pageId)
            .isEqualTo(parent.id)
    }

    // ==================== ⓗ EMPTY entry 건너뛰기 (교차 격자) ====================

    /**
     * 조립은 [LayoutEngineV2Fixtures.crossGridEmptyEntryChain] 공유 helper 소관(복제 재생성
     * 방지 — `LayoutEngineImplCrossEngineVerticalMoveGuardTest` AC3(b) 와 동일 chain 을 쓴다).
     * middleChild 안에서 p1 의 이어지는 마지막 라인(line 2)에서 Down 하면 (b) 로 같은 슬라이스의
     * 다음 entry(p2, EMPTY)를 만나 건너뛰고, (c) 로 다음 페이지(lastChild)까지 전진해 그 p2
     * entry(line 0)에 착지한다.
     *
     * 기대 리터럴(goalX 3,000 → charOffset 7)은 구현 실행 결과가 아니라 독립 손계산이다 — B 의
     * p2 line 0 은 폭 9,000 EMU 단일 line(9자, W = 1,000 EMU/글자)이고 lineStart charOffset 은
     * 0 이므로 역매핑은 `floor(3,000 / 1,000) = 3`. 이 3 은 구조적 귀속(`findParagraphLocation`)
     * 으로는 middleChild(rawRange `[0,7)`)에 속해 후보 표시 페이지(lastChild)와 불일치하므로,
     * lastChild 의 raw 구간 `[7, MAX)` 과의 교집합 `[3,9] ∩ [7,MAX) = [7,9]` 로 보정돼 7 이
     * 된다.
     */
    @Test
    fun `h - a boundary-snap EMPTY entry under the querying engine's own grid is skipped`() {
        val fixture = LayoutEngineV2Fixtures.crossGridEmptyEntryChain()

        // 전제 확인 — middleChild 의 p2 entry 가 B 관점에서 실제로 EMPTY 인지 (구조 오라클, 산출값 아님).
        val middleSliceUnderB = fixture.engineB.computePageTextSlice(fixture.document, fixture.middleChild.id)!!
        val middleP2EntryUnderB = middleSliceUnderB.entries.first { it.paraIndex == 2 }
        assertThat(middleP2EntryUnderB.visibleLines.isEmpty()).isTrue()
        val lastSliceUnderB = fixture.engineB.computePageTextSlice(fixture.document, fixture.lastChild.id)!!
        val lastP2EntryUnderB = lastSliceUnderB.entries.first { it.paraIndex == 2 }
        assertThat(lastP2EntryUnderB.visibleLines.isEmpty()).isFalse()

        val neighbor = fixture.engineB.resolveVerticalNeighbor(
            fixture.document,
            fixture.p1.id,
            7,
            CursorAffinity.Downstream,
            VerticalDirection.Down,
            Emu(3_000L)
        )!!

        assertThat(neighbor.paragraphId).isEqualTo(fixture.p2.id)
        assertThat(neighbor.lineIndex).isEqualTo(0)
        assertThat(neighbor.charOffset).isEqualTo(7)

        val caret = fixture.engineB.resolveCaretPosition(
            fixture.document, neighbor.paragraphId, neighbor.charOffset, neighbor.affinity
        )!!
        assertThat(caret.pageId).isEqualTo(fixture.lastChild.id)
        assertThat(caret.rect.top).isEqualTo(Emu(0L))
    }

    // ==================== AC7 이음매 정합 보정 — 후보 표시 페이지 재확인 + 귀속 구간 보정 (D8=B) ====================

    /**
     * 후보 라인 전체(goalX 0~6,000 EMU 7 점 스윕)가 산출 offset 을 lastChild 의 raw 귀속 구간
     * `[7, MAX)` 과 교집합해 7 로 보정됨을 확인한다. 무보정 경계(goalX 7,000/8,000)는 역매핑
     * 자체가 이미 raw 구간 안이라 보정이 개입하지 않음을 대조군으로 확인한다.
     */
    @Test
    fun `AC7a - a sweep of goal X within the candidate line all corrects to the display page's raw range`() {
        val fixture = LayoutEngineV2Fixtures.crossGridEmptyEntryChain()

        for (goalX in 0L..6_000L step 1_000L) {
            val neighbor = fixture.engineB.resolveVerticalNeighbor(
                fixture.document, fixture.p1.id, 7, CursorAffinity.Downstream, VerticalDirection.Down, Emu(goalX)
            )!!
            assertThat(neighbor.paragraphId).isEqualTo(fixture.p2.id)
            assertThat(neighbor.lineIndex).isEqualTo(0)
            assertThat(neighbor.charOffset).isEqualTo(7)
            // 단일 9자 line(B 격자) 안 내부 offset 이라 upstream 경계가 아니다 — 재확인이 이
            // 값을 다시 압축해도 Downstream 그대로임을 pin 한다.
            assertThat(neighbor.affinity).isEqualTo(CursorAffinity.Downstream)
            val caret = fixture.engineB.resolveCaretPosition(
                fixture.document, neighbor.paragraphId, neighbor.charOffset, neighbor.affinity
            )!!
            assertThat(caret.pageId).isEqualTo(fixture.lastChild.id)
            assertThat(caret.rect.top).isEqualTo(Emu(0L))
        }

        // 무보정 경계 — 역매핑 자체가 이미 lastChild 의 raw 구간 [7, MAX) 안이면 보정이
        // 개입하지 않는다 (기존 ⓗ AC3(b) 대조군과 같은 축).
        val atSeven = fixture.engineB.resolveVerticalNeighbor(
            fixture.document, fixture.p1.id, 7, CursorAffinity.Downstream, VerticalDirection.Down, Emu(7_000L)
        )!!
        assertThat(atSeven.charOffset).isEqualTo(7)
        val atEight = fixture.engineB.resolveVerticalNeighbor(
            fixture.document, fixture.p1.id, 7, CursorAffinity.Downstream, VerticalDirection.Down, Emu(8_000L)
        )!!
        assertThat(atEight.charOffset).isEqualTo(8)
    }

    /**
     * 비말단 경계가 char 5 인 형상([5,4]) — 역매핑 c=5 는 lastChild 의 line 1 안(`[5,9]`)이라
     * 교집합 clamp 전에는 이미 그 line 범위 안에 있어 보이지만, 구조적 귀속(`findParagraphLocation`)
     * 은 여전히 middleChild 를 골라 재확인이 불일치한다 — 보정 없이는 caret 이 middleChild 로
     * 조용히 오배치된다(예외 없는 무음 오답).
     */
    @Test
    fun `AC7b - a non-terminal boundary at char 5 is corrected instead of silently landing on the wrong child`() {
        val fixture = LayoutEngineV2Fixtures.crossGridEmptyEntryChain(
            p2LayoutUnderB = { segmentedLineLayout(it, List(2) { 50_000L }, charSplits = listOf(5, 4)) }
        )

        val neighbor = fixture.engineB.resolveVerticalNeighbor(
            fixture.document, fixture.p2.id, 0, CursorAffinity.Downstream, VerticalDirection.Down, Emu(0L)
        )!!

        assertThat(neighbor.paragraphId).isEqualTo(fixture.p2.id)
        assertThat(neighbor.lineIndex).isEqualTo(1)
        assertThat(neighbor.charOffset).isEqualTo(7)
        // B 격자 line 1 은 `[5,4]` 분할의 line 1([5,9), 4 chars) 안 내부 offset(lineStart 5) —
        // upstream 경계가 아니다.
        assertThat(neighbor.affinity).isEqualTo(CursorAffinity.Downstream)
        val caret = fixture.engineB.resolveCaretPosition(
            fixture.document, neighbor.paragraphId, neighbor.charOffset, neighbor.affinity
        )!!
        assertThat(caret.pageId).isEqualTo(fixture.lastChild.id)
        assertThat(caret.rect.top).isEqualTo(Emu(0L))
    }

    /**
     * 말단 line 이 1자([8,1]) — 역매핑 c=3 은 middleChild 로 귀속돼 불일치하고, 보정 교집합은
     * line 0 이 비말단이라 `lineEndCaretOffset = 8`(I-EE8, clamp 없음) 이라 `[0,8] ∩ [7,MAX) =
     * [7,8]` 로 좁혀진다 — Option A(2 칸 점프) 없이 정확히 7 로 보정된다.
     */
    @Test
    fun `AC7c - a 1-char terminal line boundary corrects without a 2-slot jump`() {
        val fixture = LayoutEngineV2Fixtures.crossGridEmptyEntryChain(
            p2LayoutUnderB = { segmentedLineLayout(it, List(2) { 50_000L }, charSplits = listOf(8, 1)) }
        )

        val neighbor = fixture.engineB.resolveVerticalNeighbor(
            fixture.document, fixture.p1.id, 7, CursorAffinity.Downstream, VerticalDirection.Down, Emu(3_000L)
        )!!

        assertThat(neighbor.paragraphId).isEqualTo(fixture.p2.id)
        assertThat(neighbor.lineIndex).isEqualTo(0)
        assertThat(neighbor.charOffset).isEqualTo(7)
        // 재확인 대상 7 은 line 0([8,1] 분할, endCharOffset 8) 내부 offset — upstream 경계(8)가
        // 아니다.
        assertThat(neighbor.affinity).isEqualTo(CursorAffinity.Downstream)
        val caret = fixture.engineB.resolveCaretPosition(
            fixture.document, neighbor.paragraphId, neighbor.charOffset, neighbor.affinity
        )!!
        assertThat(caret.pageId).isEqualTo(fixture.lastChild.id)
    }

    /**
     * chain 뒤에 이어붙은 4번째 [com.starpiece.typen.document.model.PermanentPage] 의
     * 첫 문단에서 Up 으로 진입해도 같은 보정이 성립함을 확인한다 — 후보 탐색이 (c) 로 lastChild
     * 까지 전진(fromLast)하는 경로도 (a-Up)/(a-Down) 과 같은 `displayPageId` 공급을 받는다.
     */
    @Test
    fun `AC7f - Up crossing from a trailing page into the chain also corrects via the same raw range`() {
        val fixture = LayoutEngineV2Fixtures.crossGridEmptyEntryChain(
            trailingPageParagraphTexts = listOf("XYZ")
        )
        val trailingPage = fixture.trailingPage!!
        val trailingParagraph = trailingPage.flow.paragraphs.first()

        assertThat(fixture.document.pages.size).isEqualTo(4)
        assertThat(fixture.document.pages[3].id).isEqualTo(trailingPage.id)

        for (goalX in 0L..6_000L step 1_000L) {
            val neighbor = fixture.engineB.resolveVerticalNeighbor(
                fixture.document, trailingParagraph.id, 0, CursorAffinity.Downstream, VerticalDirection.Up, Emu(goalX)
            )!!
            assertThat(neighbor.paragraphId).isEqualTo(fixture.p2.id)
            assertThat(neighbor.lineIndex).isEqualTo(0)
            assertThat(neighbor.charOffset).isEqualTo(7)
            // 단일 9자 line 안 내부 offset — upstream 경계가 아니다.
            assertThat(neighbor.affinity).isEqualTo(CursorAffinity.Downstream)
            val caret = fixture.engineB.resolveCaretPosition(
                fixture.document, neighbor.paragraphId, neighbor.charOffset, neighbor.affinity
            )!!
            assertThat(caret.pageId).isEqualTo(fixture.lastChild.id)
            assertThat(caret.rect.top).isEqualTo(Emu(0L))
        }
    }

    /**
     * (방어 분기, R1) 비말단 0 자 줄에서 보정 교집합이 공집합이 되는 경로 — B 의 p2 격자를
     * `[7,0,2]`(line 1 이 char 7 에서 시작·종료하는 비말단 0 자 줄)로 등록하면, middleChild 관점
     * p2 line 1 의 `[lineStartCharOffset, lineEndCaretOffset] = [7,7]` 이 middleChild 의 raw
     * 구간 `[0,7)`(`last = 6`)과 겹치지 않는다 — `lo(7) > hi(6)`. 이 경로는 예외를 던지지 않고
     * 역매핑값을 그대로 반환한다(보정 미개입) — 그 값을 소비 시점에 재질의하면 여전히 fail-loud
     * 할 수 있음이 현행 거동으로 남는다(D8=B 의 범위 밖, layout-engine spec §10.1).
     */
    @Test
    fun `AC7d - a non-terminal zero-char line reaches the empty-intersection guard and returns the raw offset unchanged`() {
        val fixture = LayoutEngineV2Fixtures.crossGridEmptyEntryChain(
            p2LayoutUnderB = { segmentedLineLayout(it, List(3) { 50_000L }, charSplits = listOf(7, 0, 2)) }
        )

        val neighbor = fixture.engineB.resolveVerticalNeighbor(
            fixture.document, fixture.p2.id, 3, CursorAffinity.Downstream, VerticalDirection.Down, Emu(0L)
        )!!

        assertThat(neighbor.paragraphId).isEqualTo(fixture.p2.id)
        assertThat(neighbor.lineIndex).isEqualTo(1)
        assertThat(neighbor.charOffset).isEqualTo(7)
        // line 1 은 0자 줄(endCharOffset == lineStart == 7) — upstreamLineIndexOrNull(7) 이 그
        // 0자 줄을 건너뛰어 후보 라인이 1 이 아니게 되므로, 이 압축은 Downstream 이다.
        assertThat(neighbor.affinity).isEqualTo(CursorAffinity.Downstream)
    }

    // ==================== ⓘ 문단 미발견 — fail-loud (P22, null 이 아니다) ====================

    @Test
    fun `i - an unresolvable paragraph fails loud instead of returning null`() {
        val breaker = RegistryLineBreaker()
        val para = LayoutEngineV2Fixtures.paragraph(text = charText(4))
        breaker.register(para, segmentedLineLayout(para, listOf(50_000L)))
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(para))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        assertThrows(IllegalStateException::class.java) {
            engine.resolveVerticalNeighbor(
                document, ParagraphId.generate(), 0, CursorAffinity.Downstream, VerticalDirection.Down, Emu(0L)
            )
        }
    }

    // ==================== ⓙ 빈 flow PermanentPage 건너뛰기 ====================

    /**
     * 기대 리터럴은 독립 손계산이다(W = 1,000 EMU/글자, 각 문단 단일 line) — Up: goalX 2,500 →
     * page2 의 빈 flow 를 건너뛰고 page1 의 p1(4 char) 에 착지, `floor(2,500 / 1,000) = 2`.
     * Down: goalX 3,500 → page2 를 건너뛰고 page3 의 p3(6 char) 에 착지,
     * `floor(3,500 / 1,000) = 3`.
     */
    @Test
    fun `j - a PermanentPage with an empty flow is skipped during page traversal (Up and Down)`() {
        val breaker = RegistryLineBreaker()
        val p1 = LayoutEngineV2Fixtures.paragraph(text = charText(4))
        val p3 = LayoutEngineV2Fixtures.paragraph(text = charText(6))
        breaker.register(p1, segmentedLineLayout(p1, listOf(50_000L)))
        breaker.register(p3, segmentedLineLayout(p3, listOf(50_000L)))
        val page1 = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(p1))
        val page2 = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings()) // flow.paragraphs 빈 리스트
        val page3 = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(p3))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page1, page2, page3))
        val engine = newEngine(breaker)

        val up = engine.resolveVerticalNeighbor(
            document, p3.id, 2, CursorAffinity.Downstream, VerticalDirection.Up, Emu(2_500L)
        )!!
        assertThat(up.paragraphId).isEqualTo(p1.id)
        assertThat(up.lineIndex).isEqualTo(0)
        assertThat(up.charOffset).isEqualTo(2)

        val down = engine.resolveVerticalNeighbor(
            document, p1.id, 1, CursorAffinity.Downstream, VerticalDirection.Down, Emu(3_500L)
        )!!
        assertThat(down.paragraphId).isEqualTo(p3.id)
        assertThat(down.lineIndex).isEqualTo(0)
        assertThat(down.charOffset).isEqualTo(3)
    }
}
