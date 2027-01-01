package com.starpiece.typen.domain.editor.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.ILineBreaker
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.RegistryLineBreaker
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.MoveDirection
import com.starpiece.typen.domain.editor.MoveGranularity
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.fixtures.caretOf
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.document.Emu

/**
 * 상하 이동의 세대 교차 가드(R2) + AC3(b) EMPTY entry 교차 격자 전진 종단 + 이음매 정합 종단
 * (D8=B) — [EditorEngineImpl.execute] 관통 3 축 판정.
 *
 * # R2 — 세대 교차
 *
 * 재생성 뒤 구세대 [LayoutEngineImpl] (gen-1, 편집 엔진)이 산출한 커서를 신세대(gen-2, 렌더 엔진)
 * 가 자신의 line 격자로 올바르게 해상해야 한다. 같은 breaker 를 두 엔진에 물리면 단언이 구현과
 * 무관하게 항상 성립해 공허해지므로, 선례 `LayoutEngineImplCrossEngineSliceGuardTest`·
 * [LayoutEngineImplCrossGenerationBoundaryMetricGuardTest] 와 같이 `charSplits` 2벌을
 * 명시적으로 어긋나게 심고, 소비 세대(B) 격자로 손계산한 **독립 리터럴**(lineIndex · `rect.top`
 * EMU · pageId)로 단언한다 — "gen-1 산출과 동일" 형 단언은 쓰지 않는다.
 *
 * # AC3(b) — EMPTY entry 교차 격자 전진 종단
 *
 * `LayoutEngineImplVerticalNeighborTest` `h` 의 EMPTY entry 교차 격자 조립(엔진 A 가
 * `layoutDocument` 로 parent + middleChild + lastChild chain 을 만들고, 질의 엔진 B 는 `p2` 를
 * 다른 격자로 등록해 middleChild 관점 `p2` entry 가 EMPTY 가 되는 형상)을 그대로 재사용해,
 * `LayoutEngine.resolveVerticalNeighbor` 단위 호출이 아니라 [EditorEngineImpl.execute] 관통
 * 호출로 같은 형상을 검증한다 — 전진이 EMPTY entry 에서 멈추지 않고(fail-loud 0) `middleChild`
 * 에서 `lastChild` 로 표시 페이지가 전이됨(`resolveCaretPosition` 권위)을 판정한다. 착지 offset
 * 이 lastChild 의 raw 귀속 구간 안(경계 char 8)이라 재확인이 정합해 보정이 개입하지 않는 축이다.
 *
 * # 이음매 정합 종단 — execute 관통 보정 (D8=B)
 *
 * AC3(b) 와 같은 EMPTY entry 교차 격자 조립을 goalX 3,000 으로 질의해, 착지 offset 이 lastChild
 * 의 raw 귀속 구간 밖(구조적으로는 middleChild 로 귀속)이라 **보정이 실제로 개입하는** 축을
 * [EditorEngineImpl.execute] 관통으로 재확인한다 — 단위 축은
 * `LayoutEngineImplVerticalNeighborTest` `h`·`AC7a`가 담당하고, 여기서는 `MoveCursor` 명령이
 * 실제로 만드는 커서가 편집 엔진이 쥔 엔진의 caret 질의(`LayoutEngine.resolveCaretPosition` —
 * 화면 소비 표면)로 해상됨을 검증해 커맨드 dispatch 층의 배선 누락을 배제한다.
 */
class LayoutEngineImplCrossEngineVerticalMoveGuardTest {

    private fun newLayoutEngine(breaker: ILineBreaker): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = breaker,
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    private fun moveCursor(goalXInContent: Emu? = null) = EditorCommand.MoveCursor(
        CursorTarget.Direction(
            direction = MoveDirection.Down,
            granularity = MoveGranularity.Line,
            goalXInContent = goalXInContent
        )
    )

    // ==================== R2 — 세대 교차 ====================

    @Test
    fun `R2 - a gen-1 vertical move result resolves under gen-2's own divergent grid, not gen-1's`() {
        // gen-1(A) — "GGGHHHIII"(9자) 를 [4,3,2] 로 분할(경계 char 4/7). 단일 PermanentPage,
        // 3-line 합계 150,000 EMU 는 contentArea 높이(200,000) 안이라 overflow 없음(자식 0).
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "GGGHHHIII")
        val breakerA = RegistryLineBreaker()
        breakerA.register(paragraph, segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 3, 2)))
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(widthEmu = 200_000L, heightEmu = 200_000L),
            paragraphs = listOf(paragraph)
        )
        val unlaidDocument = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engineA = newLayoutEngine(breakerA)
        val editorA = EditorEngineImpl(layoutEngine = engineA, pageTranslation = DefaultElementPageTranslation())
        val laidOut = engineA.layoutDocument(unlaidDocument)
        val parent = laidOut.pages.first { it.id == page.id } as PermanentPage
        require(parent.ephemeralPageIds.isEmpty()) {
            "fixture precondition: expected no overflow (0 ephemeral children), got ${parent.ephemeralPageIds.size}"
        }

        // offset 2 는 A 의 line0([0,4)) 안 — xInContent = 2,000. Down 은 line1([4,7), width
        // 3,000) 안 goalX 2,000 → charOffset = 4 + floor(2,000/1,000) = 6 (A 관점 line1).
        val cursor = Cursor(paragraph.id, 2)
        val down = editorA.execute(laidOut, cursor, Selection.collapsed(cursor), moveCursor())

        assertThat(down.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(down.cursor.charOffset).isEqualTo(6)

        // 전제 확인(구조 오라클) — A 자신의 관점에서 착지 offset 6 은 line1(A 의 [4,3,2] 경계
        // 4/7 안). 이 값이 아래 B 관점과 다름을 보여 fixture 가 실제로 발산함을 확인한다.
        assertThat(engineA.locateVisualLine(down.document, paragraph.id, 6, CursorAffinity.Downstream)!!.lineIndex)
            .isEqualTo(1)

        // gen-2(B) — 같은 문단을 [3,3,3] 균등 분할(경계 char 3/6/9)로 등록한 cold 엔진. offset 6
        // 은 B 의 line1([3,6)) 의 **비말단 경계**(endCharOffset=6) 라 다음 라인(line2)에 귀속된다
        // — A 관점 line1 과 명시적으로 발산한다.
        val breakerB = RegistryLineBreaker()
        breakerB.register(paragraph, segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(3, 3, 3)))
        val engineB = newLayoutEngine(breakerB)

        // B 격자 기준 손계산 독립 리터럴 — lineIndex 2(경계 귀속) · rect.top = line0+line1 높이
        // 합(50,000+50,000=100,000) · pageId = 단일 PermanentPage.
        val locationUnderB = engineB.locateVisualLine(
            down.document,
            paragraph.id,
            down.cursor.charOffset,
            down.cursor.affinity
        )!!
        assertThat(locationUnderB.lineIndex).isEqualTo(2)

        val caretUnderB = engineB.resolveCaretPosition(
            down.document,
            paragraph.id,
            down.cursor.charOffset,
            down.cursor.affinity
        )!!
        assertThat(caretUnderB.rect.top).isEqualTo(Emu(100_000L))
        // pageId 축은 이 픽스처에서 판별력이 없다 — 단일 PermanentPage(자식 0, 위 require 로
        // 확정)라 non-null 인 한 parent.id 외의 값을 가질 수 없다(non-null 확인용). pageId 축의
        // 실질 판별은 AC3(b) 픽스처(자식 EphemeralPage 위에서 표시 페이지 전이를 직접 단언)가
        // 담당한다.
        assertThat(caretUnderB.pageId).isEqualTo(parent.id)
    }

    // ==================== G15 — stale Upstream 커서의 교차 엔진 소비 ====================

    /**
     * 단일 PermanentPage(자식 없음, overflow 없음)에 같은 문단 "GGGHHHIII"(9자)를 두 엔진에
     * 서로 다른 격자로 등록한다 — 격자 A 는 `[4,3,2]`(offset 4 가 line 0 의 upstream 경계),
     * 격자 B 는 단일 9자 line(wrap 경계가 전혀 없음). 격자 A 에서 유효한
     * `Cursor(paragraphId, 4, Upstream)` 를 **그 커서를 산출하지 않은** 엔진 B 의
     * `resolveCaretPosition` 에 그대로 넣는다.
     *
     * `findParagraphLocation` 의 정규화는 **질의를 받은 엔진 자신의** line 격자로 수행되므로
     * ("검사는 질의를 받은 엔진 인스턴스의 격자를 본다"), B 아래에서는
     * `upstreamLineIndexOrNull(4)` 가 B 자신의 단일 line 격자에서 `null`(offset 4 는 그 9자
     * line 내부)이라 `effectiveAffinity` 가 즉시 Downstream 으로 정규화된다 — 격자
     * 불일치 재질의(같은 엔진 안 정규화 격자 vs 렌더 격자의 불일치)가 개입할 필요조차 없다.
     * 그 결과 예외 없이 `(paragraphId, 4, Downstream)` 질의와 완전히 같은 [CaretPosition] 이
     * 나온다.
     */
    @Test
    fun `G15 - a stale Upstream cursor from one engine resolves under another engine's own grid without throwing`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "GGGHHHIII")
        val breakerA = RegistryLineBreaker()
        breakerA.register(paragraph, segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 3, 2)))
        val breakerB = RegistryLineBreaker()
        breakerB.register(paragraph, segmentedLineLayout(paragraph, listOf(50_000L)))
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(widthEmu = 400_000L, heightEmu = 400_000L),
            paragraphs = listOf(paragraph)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engineA = newLayoutEngine(breakerA)
        val engineB = newLayoutEngine(breakerB)

        val viaUpstream = engineB.resolveCaretPosition(document, paragraph.id, 4, CursorAffinity.Upstream)
        val viaDownstream = engineB.resolveCaretPosition(document, paragraph.id, 4, CursorAffinity.Downstream)

        assertThat(viaUpstream).isNotNull()
        assertThat(viaUpstream).isEqualTo(viaDownstream)

        // 인접 안전 대조 — 이 커서를 실제로 산출한 격자 A(engineA) 로 해상하면 Upstream 이 살아
        // line 0 끝(x = 4,000)에 선다. B 아래에서만 Downstream 으로 수렴하는 것은 B 자신의
        // 격자 때문이지, 값 자체가 무효화된 것이 아니다.
        val viaEngineA = engineA.resolveCaretPosition(document, paragraph.id, 4, CursorAffinity.Upstream)
        assertThat(viaEngineA).isNotNull()
        assertThat(viaEngineA!!.pageId).isEqualTo(page.id)
        assertThat(viaEngineA.rect.left).isEqualTo(Emu(4_000L))
        assertThat(viaEngineA.rect.top).isEqualTo(Emu(0L))
    }

    /**
     * G15 의 판별력 보강 — 단일 [PermanentPage] 대신 [LayoutEngineV2Fixtures.crossGridEmptyEntryChain]
     * (부모 + middleChild + lastChild) 위에서 'stale Upstream 이 표시 페이지를 앞 페이지로 잘못
     * 옮긴다' 는 실패 모드를 직접 겨눈다. 격자 A(`[4,3,2]`) 에서 offset 7 은 line 1 의 끝(그 줄의
     * upstream 경계)이라, 이 커서를 산출한 engineA 아래에서는 middleChild 의 네 번째 표시 줄
     * (p1 의 두 줄 + p2 line 0 다음, top 150,000)에 선다. 같은 `Cursor(p2.id, 7, Upstream)` 을
     * 그 커서를 만들지 않은 engineB(`p2` 를 단일 9자 line 으로 등록 — wrap 경계 없음)로 해상하면
     * `upstreamLineIndexOrNull(7)` 이 B 자신의 격자에서 null 이라 `effectiveAffinity` 가
     * Downstream 으로 정규화돼, 같은 offset 의 Downstream 질의와 pageId·rect 가 완전히 같아야
     * 한다 — 다르면 stale Upstream 이 표시 페이지를 middleChild 로 잘못 끌어당긴 것이다.
     *
     * 이 발산 픽스처에서 `p2` 의 offset 0~6 은 **두 축 모두** 표시 슬라이스 EMPTY entry 의
     * fail-loud 대역이다 — B 격자에서 `p2` 는 한 줄이라 lastChild 의 raw 귀속 구간에만 걸리고
     * middleChild 관점 entry 는 비기 때문이며, 축과 무관한 격자 발산 자체의 귀결이다. 축
     * 판별에 쓸 수 없는 구간이므로 경계 offset 7 을 쓴다.
     */
    @Test
    fun `G15 - a stale Upstream cursor across a parent-child chain resolves to the same page and rect as Downstream`() {
        val chain = LayoutEngineV2Fixtures.crossGridEmptyEntryChain()

        val viaUpstream = chain.engineB.resolveCaretPosition(chain.document, chain.p2.id, 7, CursorAffinity.Upstream)
        val viaDownstream =
            chain.engineB.resolveCaretPosition(chain.document, chain.p2.id, 7, CursorAffinity.Downstream)

        assertThat(viaUpstream).isNotNull()
        assertThat(viaUpstream).isEqualTo(viaDownstream)
        assertThat(viaUpstream!!.pageId).isEqualTo(chain.lastChild.id)
        assertThat(viaUpstream.rect.top).isEqualTo(Emu(0L))
        assertThat(viaUpstream.rect.left).isEqualTo(Emu(7_000L))

        // 인접 안전 대조 — 이 커서를 산출한 격자 A 에서는 같은 Upstream 이 살아 middleChild 의
        // 네 번째 표시 줄에 선다. B 아래의 Downstream 수렴은 B 자신의 격자 때문이지 값이
        // 무효해서가 아니다.
        val viaEngineA = chain.engineA.resolveCaretPosition(chain.document, chain.p2.id, 7, CursorAffinity.Upstream)
        assertThat(viaEngineA).isNotNull()
        assertThat(viaEngineA!!.pageId).isEqualTo(chain.middleChild.id)
        assertThat(viaEngineA.rect.top).isEqualTo(Emu(150_000L))
    }

    // ==================== AC3(b) — EMPTY entry 교차 격자 전진 종단 ====================

    private class EmptyEntryChainFixture(
        val document: Document,
        val editorB: EditorEngineImpl,
        val engineB: LayoutEngineImpl,
        val middleChild: EphemeralPage,
        val lastChild: EphemeralPage,
        val p1: Paragraph,
        val p2: Paragraph
    )

    /**
     * `LayoutEngineImplVerticalNeighborTest` `h` 와 chain 조립을 공유한다 —
     * [LayoutEngineV2Fixtures.crossGridEmptyEntryChain] 소관(복제 재생성 방지). 여기서는 그
     * `engineB` 를 [EditorEngineImpl] 로 감싸 `execute` 관통 호출로 같은 EMPTY entry 형상을
     * 검증한다.
     */
    private fun buildEmptyEntryChainFixture(): EmptyEntryChainFixture {
        val chain = LayoutEngineV2Fixtures.crossGridEmptyEntryChain()

        return EmptyEntryChainFixture(
            document = chain.document,
            editorB = EditorEngineImpl(layoutEngine = chain.engineB, pageTranslation = DefaultElementPageTranslation()),
            engineB = chain.engineB,
            middleChild = chain.middleChild,
            lastChild = chain.lastChild,
            p1 = chain.p1,
            p2 = chain.p2
        )
    }

    @Test
    fun `AC3(b) - execute Down through a boundary-snap EMPTY entry does not halt and transitions the display page`() {
        val fixture = buildEmptyEntryChainFixture()

        // 전제 확인(구조 오라클) — middleChild 의 p2 entry 가 B 관점에서 실제로 EMPTY 인지.
        val middleSliceUnderB = fixture.engineB.computePageTextSlice(fixture.document, fixture.middleChild.id)!!
        val middleP2EntryUnderB = middleSliceUnderB.entries.first { it.paraIndex == 2 }
        assertThat(middleP2EntryUnderB.visibleLines.isEmpty()).isTrue()

        // p1 의 마지막 라인(line2, offset [6,9)) 끝 — goalX 8,000 explicit. (b) 가 같은
        // 슬라이스의 다음 entry(p2, EMPTY)를 만나 건너뛰고 (c) 로 다음 페이지(lastChild)까지
        // 전진해 그 p2 entry(line0)에 착지한다. goalX 8,000 은 B 의 단일 9자 line 안에서
        // charOffset 8 로 역매핑되며(floor(8,000/1,000)=8), 이는 middleChild 의 flowRange
        // 상한(char 7, 이음매)보다 크므로 lastChild 의 flowRange 안에 온전히 귀속된다 — 재확인이
        // 정합해 보정이 개입하지 않는 무보정 대조군이다. 역매핑이 middleChild flowRange 안(0 이상
        // 7 미만)에 착지해 재확인이 불일치하는 예외 구간 레그는 아래 `AC7 seam` 이 담당한다.
        val cursor = Cursor(fixture.p1.id, 7)
        val down = fixture.editorB.execute(
            fixture.document,
            cursor,
            Selection.collapsed(cursor),
            moveCursor(goalXInContent = Emu(8_000L))
        )

        assertThat(down.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(down.cursor.paragraphId).isEqualTo(fixture.p2.id)
        assertThat(down.cursor.charOffset).isEqualTo(8)
        assertThat(down.goalXInContent).isEqualTo(Emu(8_000L))

        val caret = fixture.engineB.resolveCaretPosition(
            down.document,
            down.cursor.paragraphId,
            down.cursor.charOffset,
            down.cursor.affinity
        )
        assertThat(caret).isNotNull()
        assertThat(caret!!.pageId).isEqualTo(fixture.lastChild.id)
    }

    // ==================== 이음매 정합 종단 — execute 관통 보정 (D8=B) ====================

    /**
     * `LayoutEngineImplVerticalNeighborTest` `AC7a` 의 단위 축(goalX 3,000 스윕 점 하나)을
     * [EditorEngineImpl.execute] 관통으로 재확인한다 — `resolveVerticalNeighbor` 산출이 아니라
     * `MoveCursor` 명령이 실제로 만드는 커서가 편집 엔진이 쥔 엔진의 caret 질의
     * (`LayoutEngine.resolveCaretPosition` — 화면 소비 표면)으로 해상됨을 검증해, 단위 가드가 잡지 않는 커맨드 dispatch 층의 배선
     * 누락을 배제한다.
     */
    @Test
    fun `AC7 seam - execute Down through the seam mismatch corrects the raw offset before caret query`() {
        val fixture = buildEmptyEntryChainFixture()

        val cursor = Cursor(fixture.p1.id, 7)
        val down = fixture.editorB.execute(
            fixture.document,
            cursor,
            Selection.collapsed(cursor),
            moveCursor(goalXInContent = Emu(3_000L))
        )

        assertThat(down.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(down.cursor.paragraphId).isEqualTo(fixture.p2.id)
        assertThat(down.cursor.charOffset).isEqualTo(7)
        assertThat(down.goalXInContent).isEqualTo(Emu(3_000L))

        val caret = fixture.engineB.caretOf(down.document, down.cursor)
        assertThat(caret).isNotNull()
        assertThat(caret!!.pageId).isEqualTo(fixture.lastChild.id)
    }
}
