package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.fixtures.RegistryLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.segmentedLineLayout
import com.starpiece.docunote.domain.layout.model.VerticalDirection
import org.junit.Assert.assertThrows
import org.junit.Test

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
        cacheConfig = LayoutCacheConfig.default()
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
        pageSize = PageSize(widthEmu = widthEmu, heightEmu = heightEmu),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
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

        val down = engine.resolveVerticalNeighbor(document, para.id, 5, VerticalDirection.Down, 1_000L)!!
        assertThat(down.lineIndex).isEqualTo(2)
        assertThat(down.charOffset).isEqualTo(9)

        val up = engine.resolveVerticalNeighbor(document, para.id, 5, VerticalDirection.Up, 1_000L)!!
        assertThat(up.lineIndex).isEqualTo(0)
        assertThat(up.charOffset).isEqualTo(1)
    }

    // ==================== ⓑ D5 wrap 경계 상한 — 비말단 clamp vs 말단 exact ====================

    @Test
    fun `b - goal exceeding a non-terminal line width clamps to caretOffsetAtLineEnd (endCharOffset minus 1)`() {
        val breaker = RegistryLineBreaker()
        val para = LayoutEngineV2Fixtures.paragraph(text = charText(29))
        breaker.register(para, segmentedLineLayout(para, List(3) { 50_000L }, charSplits = listOf(12, 5, 12)))
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(para))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val neighbor = engine.resolveVerticalNeighbor(document, para.id, 0, VerticalDirection.Down, 10_000L)!!

        assertThat(neighbor.lineIndex).isEqualTo(1)
        assertThat(neighbor.charOffset).isEqualTo(16)
    }

    @Test
    fun `b - goal within a non-terminal line width maps via locateXInLine (no clamp)`() {
        val breaker = RegistryLineBreaker()
        val para = LayoutEngineV2Fixtures.paragraph(text = charText(29))
        breaker.register(para, segmentedLineLayout(para, List(3) { 50_000L }, charSplits = listOf(12, 5, 12)))
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(para))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val neighbor = engine.resolveVerticalNeighbor(document, para.id, 12, VerticalDirection.Down, 10_000L)!!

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

        val neighbor = engine.resolveVerticalNeighbor(document, para.id, 0, VerticalDirection.Down, 10_000L)!!

        assertThat(neighbor.lineIndex).isEqualTo(1)
        assertThat(neighbor.charOffset).isEqualTo(17)
    }

    // ==================== ⓒ 문단 경계 (spacing) — Y 무관, 인접 entry 로만 전진 ====================

    @Test
    fun `c - paragraph boundary with spacing advances to the next paragraph's first line unaffected by spacing`() {
        val breaker = RegistryLineBreaker()
        val p1 = LayoutEngineV2Fixtures.paragraph(text = charText(4))
        val p2 = paragraph(charText(5), format = ParagraphFormat(spaceBefore = 20_000L))
        breaker.register(p1, segmentedLineLayout(p1, listOf(50_000L)))
        breaker.register(p2, segmentedLineLayout(p2, listOf(50_000L)))
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(p1, p2))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val neighbor = engine.resolveVerticalNeighbor(document, p1.id, 2, VerticalDirection.Down, 2_000L)!!

        assertThat(neighbor.paragraphId).isEqualTo(p2.id)
        assertThat(neighbor.lineIndex).isEqualTo(0)
        assertThat(neighbor.charOffset).isEqualTo(2)

        // Up 대칭 — spacing 은 여전히 Y 산식에 무관, 같은 픽스처에서 p2 offset 2 Up → p1 line 0.
        val up = engine.resolveVerticalNeighbor(document, p2.id, 2, VerticalDirection.Up, 2_000L)!!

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
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(p1, p2))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val neighbor = engine.resolveVerticalNeighbor(document, p2.id, 1, VerticalDirection.Up, 2_500L)!!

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
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(nonEmpty, empty))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)

        val neighbor = engine.resolveVerticalNeighbor(document, nonEmpty.id, 1, VerticalDirection.Down, 500L)!!

        assertThat(neighbor.paragraphId).isEqualTo(empty.id)
        assertThat(neighbor.charOffset).isEqualTo(0)

        // Up 대칭 — empty 에서 Up 하면 nonEmpty (4 char, W = 1,000 EMU/글자) 로 진입. goalX
        // 1,500 → floor(1,500 / 1,000) = 1.
        val up = engine.resolveVerticalNeighbor(document, empty.id, 0, VerticalDirection.Up, 1_500L)!!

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

        assertThat(engine.resolveVerticalNeighbor(document, para.id, 10, VerticalDirection.Down, 0L)).isNull()
        assertThat(engine.resolveVerticalNeighbor(document, para.id, 1, VerticalDirection.Up, 0L)).isNull()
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
                pageSize = PageSize(widthEmu = 2_000_000L, heightEmu = 400_000L),
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 500_000L)
            ),
            paragraphs = listOf(p2)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page1, page2))
        val engine = newEngine(breaker)

        val neighbor = engine.resolveVerticalNeighbor(document, p1.id, 1, VerticalDirection.Down, 7_000L)!!

        assertThat(neighbor.paragraphId).isEqualTo(p2.id)
        assertThat(neighbor.lineIndex).isEqualTo(0)
        assertThat(neighbor.charOffset).isEqualTo(7)
    }

    // ==================== ⓖ 오버플로 — 부모 fit 경계 초과분이 자식 EphemeralPage 로 착지 ====================

    @Test
    fun `g - overflow into child EphemeralPage lands there, reciprocal Up returns to the parent`() {
        val breaker = RegistryLineBreaker()
        val para = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        breaker.register(para, segmentedLineLayout(para, List(3) { 50_000L }, charSplits = listOf(4, 4, 3)))
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = zeroMarginSettings(heightEmu = 120_000L),
            paragraphs = listOf(para)
        )
        val engine = newEngine(breaker)
        val laidOut = engine.layoutDocument(LayoutEngineV2Fixtures.document(pages = listOf(page)))
        val parent = laidOut.pages.first { it.id == page.id } as PermanentPage
        require(parent.ephemeralPageIds.size == 1) {
            "fixture precondition: expected 1 ephemeral child, got ${parent.ephemeralPageIds.size}"
        }
        val child = laidOut.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage

        val down = engine.resolveVerticalNeighbor(laidOut, para.id, 5, VerticalDirection.Down, 1_000L)!!
        assertThat(down.lineIndex).isEqualTo(2)
        assertThat(down.charOffset).isEqualTo(9)
        assertThat(engine.resolveCaretPosition(laidOut, down.paragraphId, down.charOffset)!!.pageId).isEqualTo(child.id)

        val up = engine.resolveVerticalNeighbor(laidOut, para.id, 9, VerticalDirection.Up, 1_000L)!!
        assertThat(up.lineIndex).isEqualTo(1)
        assertThat(up.charOffset).isEqualTo(5)
        assertThat(engine.resolveCaretPosition(laidOut, up.paragraphId, up.charOffset)!!.pageId).isEqualTo(parent.id)
    }

    // ==================== ⓗ EMPTY entry 건너뛰기 (교차 격자) ====================

    /**
     * 조립은 [LayoutEngineV2Fixtures.crossGridEmptyEntryChain] 공유 helper 소관(복제 재생성
     * 방지 — `LayoutEngineImplCrossEngineVerticalMoveGuardTest` AC3(b) 와 동일 chain 을 쓴다).
     * middleChild 안에서 p1 의 이어지는 마지막 라인(line 2)에서 Down 하면 (b) 로 같은 슬라이스의
     * 다음 entry(p2, EMPTY)를 만나 건너뛰고, (c) 로 다음 페이지(lastChild)까지 전진해 그 p2
     * entry(line 0)에 착지한다.
     *
     * 기대 리터럴(goalX 3,000 → charOffset 3)은 구현 실행 결과가 아니라 독립 손계산이다 — B 의
     * p2 line 0 은 폭 9,000 EMU 단일 line(9자, W = 1,000 EMU/글자)이고 lineStart charOffset 은
     * 0 이므로 `floor(3,000 / 1,000) = 3`.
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
            VerticalDirection.Down,
            3_000L
        )!!

        assertThat(neighbor.paragraphId).isEqualTo(fixture.p2.id)
        assertThat(neighbor.lineIndex).isEqualTo(0)
        assertThat(neighbor.charOffset).isEqualTo(3)

        // 현행 거동 봉인 — 이 산출 커서(fixture.p2.id, offset 3)를 resolveCaretPosition 으로
        // 재질의하면 middleChild 의 p2 entry 가 B 관점 EMPTY 라 IllegalStateException 이 된다
        // (이 가드는 resolveVerticalNeighbor 반환값만 단언하고 표시 페이지는 재질의하지 않는다
        // — 동작 변경·assertThrows 승격은 처분 확정 전이라 하지 않는다).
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
            engine.resolveVerticalNeighbor(document, ParagraphId.generate(), 0, VerticalDirection.Down, 0L)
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

        val up = engine.resolveVerticalNeighbor(document, p3.id, 2, VerticalDirection.Up, 2_500L)!!
        assertThat(up.paragraphId).isEqualTo(p1.id)
        assertThat(up.lineIndex).isEqualTo(0)
        assertThat(up.charOffset).isEqualTo(2)

        val down = engine.resolveVerticalNeighbor(document, p1.id, 1, VerticalDirection.Down, 3_500L)!!
        assertThat(down.paragraphId).isEqualTo(p3.id)
        assertThat(down.lineIndex).isEqualTo(0)
        assertThat(down.charOffset).isEqualTo(3)
    }
}
