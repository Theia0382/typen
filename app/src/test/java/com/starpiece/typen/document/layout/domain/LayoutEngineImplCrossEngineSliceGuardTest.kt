package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.FlowRange
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.ParagraphLineLayout
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.RegistryLineBreaker
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.typen.document.layout.domain.engine.LineBreaker
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.document.ILineBreaker

/**
 * 교차 엔진(생산 격자 ≠ 소비 격자) 경계 불일치 — 도메인층 발산 격자 전역 분할 불변식 가드.
 *
 * # 검증 매트릭스 (XE-1 ~ XE-6)
 *
 * | ID | 시나리오 | pre-fix (`c0d21ca8`) |
 * |:-:|---|---|
 * | XE-1 | 발산 격자 — ephemeral 이음매 걸침 문단의 전역 분할(서로소+합집합) | RED |
 * | XE-2 | 발산 격자(±1줄 regime) — 페이지 예산(각 entry 마지막 bottom ≤ contentArea.height) | RED |
 * | XE-3 | 자기정합 regime(생산 격자 == 질의 격자, production 형상) — 항구 불변식 | GREEN (RED 개념 없음 — 스냅과 무관하게 성립) |
 * | XE-4 | legacy 퇴화 경계(pre-F8 `(i, 문단전체char)`) — 소비자 4축(렌더·hitTest·캐럿·선택) | RED |
 * | XE-5 | 빈 문단·spacing 문단 혼입(발산 축 XE-5a · 리터럴 축 XE-5c) + hitTest 가로채기 축(XE-5b) | XE-5a RED · XE-5c 는 스냅과 무관해 GREEN(RED 개념 없음) · XE-5b 는 pre-fix 에서도 실패하나(RED) 이 축이 겨냥하는 결함의 표현이 아니라 무관한 사유의 실패라 AC5 RED 증거로 청구하지 않음 |
 * | XE-6 | `findLineBoundaryIndex` 단위 오라클 | 신설 API — RED 개념 없음 |
 *
 * # guard-first — pre-fix RED (측정 트리 `c0d21ca8`)
 *
 * XE-1·XE-2·XE-4·XE-5a(발산 문단 축)는 `buildParagraphSliceEntries` 가 아직 경계 스냅
 * (`ParagraphLineLayout.findLineBoundaryIndex`)을 적용하지 않으므로 **assertion RED** 다.
 * XE-5c(빈 문단·spacing 리터럴 축)는 스냅과 무관하게 pre/post-fix 모두 성립해 RED 개념이 없다
 * — XE-5a 의 fail-fast 와 독립적으로 관측되도록 별도 @Test 로 분리했다. XE-5 의 hitTest
 * 가로채기 축(XE-5b)은 pre-fix 트리에서도 이 단언이 실패한다(RED — 실측 `expected 0 but
 * was 1`). 그러나 스냅 산출물(EMPTY entry) 자체가 스냅 이전에는 존재하지 않으므로, 그 실패는
 * 이 축이 겨냥하는 결함(EMPTY entry 가로채기)의 다른 표현이 아니라 무관한 사유(가로챌 EMPTY
 * entry 가 없어 hitTest 가 애초에 다른 경로로 빠짐)에서 온다 — 그래서 post-fix 계약으로
 * 문서화하고 pre-fix RED 를 AC5 증거로 청구하지 않는다.
 *
 * # 발산 fixture 설계 — [buildDivergentChain]
 *
 * 엔진 A(생산 격자)로 [LayoutEngineImpl.layoutDocument] 를 구동해 3 페이지 chain
 * (PermanentPage + Ephemeral×2) 을 만든다. Permanent↔첫 자식 이음매 문단(P0·P1)은 양 격자
 * 균등 3-line 분할로 **고정**(② 의 보장 범위 밖 축이 가드를 오염하지 않게 하는 구성). 발산은
 * ephemeral↔ephemeral 이음매 문단(P2) 에만 심는다 — A 격자는 `[4,3,2]`(경계 char 7),
 * B(소비) 격자는 `[3,3,3]`(경계 char 6/3). 이 비대칭이 middleChild 의 `find(6)=2` 가
 * B 격자 3 line 전부를 끌어와 lastChild 의 `find(2)=2` 와 line 2 를 중복시킨다(XE-1) 그리고
 * middleChild 자체 총합(250,000)이 contentArea.height(220,000)를 넘긴다(XE-2) — 두
 * 시나리오 모두 실기기 결함 신호("39 슬롯 > 38 예산")의 도메인 대응이다.
 */
class LayoutEngineImplCrossEngineSliceGuardTest {

    private val chainHeight = 220_000L

    private fun newEngine(breaker: ILineBreaker): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = breaker,
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    private fun threeLineLayoutUniform(paragraph: Paragraph, lineHeight: Long = 50_000L): ParagraphLineLayout =
        segmentedLineLayout(paragraph, List(3) { lineHeight })

    // ==================== 공유 발산 fixture (XE-1·XE-2·XE-5a) ====================

    private class ChainFixture(
        val document: Document,
        val engine: LayoutEngineImpl,
        val parent: PermanentPage,
        val middleChild: EphemeralPage,
        val lastChild: EphemeralPage,
        val p0: Paragraph,
        val p1: Paragraph,
        val p2: Paragraph
    )

    /**
     * 엔진 A(생산 격자) — p0·p1 균등 3-line, p2 `[4,3,2]` 비균등(경계 char 7). 실
     * [LayoutEngineImpl.layoutDocument] 구동으로 middleChild.flowRange = `(1,3)→(2,7)`,
     * lastChild.flowRange = `(2,7)→(3,0)` 을 얻는다(손계산 실측 — Worklog 채록).
     * [ChainFixture.engine] 은 이 chain 을 만든 바로 그 엔진(A) — XE-3 의 자기정합 질의가
     * 소비한다(코드 SSoT: 생산 격자와 질의 격자가 같은 인스턴스임을 타입으로 보장).
     */
    private fun buildDivergentChain(): ChainFixture {
        val breaker = RegistryLineBreaker()
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "AAABBBCCC")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "DDDEEEFFF")
        val p2 = LayoutEngineV2Fixtures.paragraph(text = "GGGHHHIII")
        breaker.register(p0, threeLineLayoutUniform(p0))
        breaker.register(p1, threeLineLayoutUniform(p1))
        breaker.register(p2, segmentedLineLayout(p2, List(3) { 50_000L }, charSplits = listOf(4, 3, 2)))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = chainHeight)
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(p0, p1, p2))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engineA = newEngine(breaker)
        val result = engineA.layoutDocument(doc)
        val parent = result.pages.first { it.id == page.id } as PermanentPage
        require(parent.ephemeralPageIds.size == 2) {
            "fixture precondition: expected 2 ephemeral children, got ${parent.ephemeralPageIds.size}"
        }
        val middleChild = result.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        val lastChild = result.pages.first { it.id == parent.ephemeralPageIds[1] } as EphemeralPage
        return ChainFixture(result, engineA, parent, middleChild, lastChild, p0, p1, p2)
    }

    /** [buildDivergentChain] 을 SAME p0/p1 + 균등(`[3,3,3]`) p2 로 소비하는 cold 엔진 B. */
    private fun coldConsumingEngine(fixture: ChainFixture): LayoutEngineImpl {
        val coldBreaker = RegistryLineBreaker()
        coldBreaker.register(fixture.p0, threeLineLayoutUniform(fixture.p0))
        coldBreaker.register(fixture.p1, threeLineLayoutUniform(fixture.p1))
        coldBreaker.register(fixture.p2, threeLineLayoutUniform(fixture.p2))
        return newEngine(coldBreaker)
    }

    @Test
    fun `XE-1 divergent grid — ephemeral seam paragraph line set stays disjoint and complete under the consuming engine`() {
        val fixture = buildDivergentChain()
        val coldEngine = coldConsumingEngine(fixture)

        val middleSlice = coldEngine.computePageTextSlice(fixture.document, fixture.middleChild.id)!!
        val lastSlice = coldEngine.computePageTextSlice(fixture.document, fixture.lastChild.id)!!
        val middleP2Lines = middleSlice.entries.first { it.paraIndex == 2 }.visibleLines.toSet()
        val lastP2Lines = lastSlice.entries.first { it.paraIndex == 2 }.visibleLines.toSet()

        // pre-fix: middleP2Lines={0,1,2}, lastP2Lines={2} — line 2 가 양쪽에 실린다(RED).
        assertThat(middleP2Lines.intersect(lastP2Lines)).isEmpty()
        assertThat(middleP2Lines union lastP2Lines).isEqualTo((0..2).toSet())
    }

    @Test
    fun `XE-2 divergent grid — each page's last entry stays within its own contentArea budget`() {
        val fixture = buildDivergentChain()
        val coldEngine = coldConsumingEngine(fixture)

        for (page in listOf(fixture.parent, fixture.middleChild, fixture.lastChild)) {
            val slice = coldEngine.computePageTextSlice(fixture.document, page.id)!!
            val last = slice.entries.last()
            // pre-fix: middleChild 의 마지막 entry bottom = 250,000 > 220,000 (RED).
            assertThat((last.topYInContent + last.partialHeight).value).isAtMost(chainHeight)
        }
    }

    /**
     * 자기정합 regime — 생산 격자와 질의 격자가 같은 엔진 인스턴스([ChainFixture.engine]).
     * `buildDivergentChain` 의 flowRange 는 이 엔진 자신의 `computeFitRange` 산출이므로 모든
     * 경계가 이 엔진 line 격자에 정렬돼(`정렬 B = e_k` regime) 스냅이 개입할 여지가 없다 —
     * 재-layout 산출을 그대로 렌더 대상으로 쓰는 진입점에서 실제 production 이 도달하는
     * 유일한 형상의 항구 불변식.
     */
    @Test
    fun `XE-3 self-consistent grid — a document laid out and queried by the same engine yields disjoint complete line coverage within budget`() {
        val fixture = buildDivergentChain()

        val middleSlice = fixture.engine.computePageTextSlice(fixture.document, fixture.middleChild.id)!!
        val lastSlice = fixture.engine.computePageTextSlice(fixture.document, fixture.lastChild.id)!!
        val middleP2Lines = middleSlice.entries.first { it.paraIndex == 2 }.visibleLines.toSet()
        val lastP2Lines = lastSlice.entries.first { it.paraIndex == 2 }.visibleLines.toSet()
        assertThat(middleP2Lines.intersect(lastP2Lines)).isEmpty()
        assertThat(middleP2Lines union lastP2Lines).isEqualTo((0..2).toSet())

        for (page in listOf(fixture.parent, fixture.middleChild, fixture.lastChild)) {
            val slice = fixture.engine.computePageTextSlice(fixture.document, page.id)!!
            val last = slice.entries.last()
            assertThat((last.topYInContent + last.partialHeight).value).isAtMost(chainHeight)
        }
    }

    private class ExtendedFixture(
        val document: Document,
        val engine: LayoutEngineImpl,
        val middleChild: EphemeralPage,
        val lastChild: EphemeralPage
    )

    /**
     * [buildDivergentChain] 뒤에 빈 문단(p3)·spacing 문단(p4) 을 ephemeral 이음매(lastChild)
     * 끝에 이어붙인 확장 fixture — XE-5a(발산 축) 와 XE-5c(빈 문단·spacing 축) 가 공유한다.
     */
    private fun buildExtendedFixture(): ExtendedFixture {
        val fixture = buildDivergentChain()
        val p3Blank = LayoutEngineV2Fixtures.paragraph(text = "")
        val p4Spacing = LayoutEngineV2Fixtures.paragraph(
            text = "SPACED",
            format = ParagraphFormat(spaceBefore = Emu(15_000L))
        )
        val coldBreaker = RegistryLineBreaker()
        coldBreaker.register(fixture.p0, threeLineLayoutUniform(fixture.p0))
        coldBreaker.register(fixture.p1, threeLineLayoutUniform(fixture.p1))
        coldBreaker.register(fixture.p2, threeLineLayoutUniform(fixture.p2))
        coldBreaker.register(p3Blank, segmentedLineLayout(p3Blank, listOf(30_000L)))
        coldBreaker.register(p4Spacing, segmentedLineLayout(p4Spacing, listOf(20_000L)))
        val extendedEngine = newEngine(coldBreaker)

        val extendedParent = LayoutEngineV2Fixtures.permanentPage(
            id = fixture.parent.id,
            pageSettings = fixture.parent.pageSettings,
            paragraphs = fixture.parent.flow.paragraphs + listOf(p3Blank, p4Spacing),
            ephemeralPageIds = fixture.parent.ephemeralPageIds
        )
        val extendedLastChild = LayoutEngineV2Fixtures.ephemeralPage(
            id = fixture.lastChild.id,
            pageSettings = fixture.lastChild.pageSettings,
            flowRange = fixture.lastChild.flowRange.copy(endParaIndex = 5, endCharInPara = 0)
        )
        val extendedDocument = Document(
            id = fixture.document.id,
            pages = listOf(extendedParent, fixture.middleChild, extendedLastChild),
            metadata = null
        )
        return ExtendedFixture(extendedDocument, extendedEngine, fixture.middleChild, extendedLastChild)
    }

    @Test
    fun `XE-5a divergent grid coexists with a blank paragraph and a spacing paragraph appended to the ephemeral seam`() {
        val extended = buildExtendedFixture()

        // 발산 문단(p2) 축 — XE-1 과 동일 전역 분할 불변식, 확장 후에도 유지되어야 한다(RED).
        val middleSlice = extended.engine.computePageTextSlice(extended.document, extended.middleChild.id)!!
        val lastSlice = extended.engine.computePageTextSlice(extended.document, extended.lastChild.id)!!
        val middleP2Lines = middleSlice.entries.first { it.paraIndex == 2 }.visibleLines.toSet()
        val lastP2Lines = lastSlice.entries.first { it.paraIndex == 2 }.visibleLines.toSet()
        assertThat(middleP2Lines.intersect(lastP2Lines)).isEmpty()
        assertThat(middleP2Lines union lastP2Lines).isEqualTo((0..2).toSet())
    }

    /**
     * 빈 문단·spacing 문단 축 — [buildExtendedFixture] 의 확장 chain 에서 스냅과 무관하게
     * 성립하는 정정 오라클(fixture 를 손으로 정한 리터럴). XE-5a 의 발산 축이 fail-fast 하더라도
     * 이 축이 독립적으로 관측되도록 별도 @Test 로 분리한다.
     */
    @Test
    fun `XE-5c blank paragraph and spacing paragraph literals hold independently of the divergent seam axis`() {
        val extended = buildExtendedFixture()
        val lastSlice = extended.engine.computePageTextSlice(extended.document, extended.lastChild.id)!!

        // 빈 문단(p3) — 정정 오라클(fixture 를 손으로 정한 리터럴): visibleLines == 0..0 +
        // partialHeight == 그 line 의 lineHeight (lines.isEmpty() 분기가 아니라 segments 0 인
        // 단일 line 분기 — production LineBreaker 와 동형). 이 축은 스냅과 무관 — GREEN.
        val p3Entry = lastSlice.entries.first { it.paraIndex == 3 }
        assertThat(p3Entry.visibleLines).isEqualTo(0..0)
        assertThat(p3Entry.partialHeight.value).isEqualTo(30_000L)

        // spacing 문단(p4) — topYInContent 리터럴: p2 line2(50,000, lastChild 안 스냅 불변)
        // + p3(30,000) + p4.spaceBefore(15,000). 이 축도 스냅과 무관 — GREEN.
        val p4Entry = lastSlice.entries.first { it.paraIndex == 4 }
        assertThat(p4Entry.topYInContent.value).isEqualTo(95_000L)
    }

    /**
     * hitTest 가로채기 축 — 스냅이 만드는 EMPTY entry(spacing 을 소비하지 않는다) 가 그 앞 spacing 간격의 탭을
     * 가로채지 않고 fallback clamp(마지막 비-EMPTY entry) 로 정확히 떨어짐을 요구하는 post-fix
     * 계약. 스냅(`findLineBoundaryIndex`) 만으로는 이 축이 GREEN 이 되지 않는다 — hitTest
     * 주 loop 의 명시 skip이 함께 있어야 한다. 스냅 이전엔 이 regime 의 EMPTY entry 자체가
     * 없으므로(XR-2 와 동형 분담) **pre-fix RED 를 청구하지 않는다**.
     */
    @Test
    fun `XE-5b post-fix contract — a snap-produced EMPTY entry must not intercept a tap meant for the fallback clamp`() {
        val breaker = RegistryLineBreaker()
        val pBefore = LayoutEngineV2Fixtures.paragraph(
            text = "X",
            format = ParagraphFormat(spaceAfter = Emu(10_000L))
        )
        val pSnap = LayoutEngineV2Fixtures.paragraph(text = "GGGHHHIII")
        breaker.register(pBefore, segmentedLineLayout(pBefore, listOf(40_000L)))
        breaker.register(pSnap, threeLineLayoutUniform(pSnap))
        val childId = PageId.generate()
        val parent = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(pBefore, pSnap),
            ephemeralPageIds = listOf(childId)
        )
        val child = LayoutEngineV2Fixtures.ephemeralPage(
            id = childId,
            // pSnap 의 line0 endCharOffset(3) 보다 작은 endCharInPara(1) — findLineBoundaryIndex(1)
            // 는 "완결된 line 0 개" 를 내어 스냅 후 이 entry 는 EMPTY 다.
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 0, endParaIndex = 1, endCharInPara = 1)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(parent, child))
        val engine = newEngine(breaker)
        val contentArea = engine.computeContentArea(child.pageSettings)

        // pBefore 콘텐츠(0..40,000) 뒤 spaceAfter 간격(40,000..50,000) 안의 탭 — 스냅 후
        // pSnap 의 EMPTY entry.topYInContent 는 50,000 이라 이 탭은 그 간격 안에 있다.
        val hit = engine.hitTestText(doc, childId, PointEMU(x = contentArea.left, y = contentArea.top + Emu(45_000L)))

        assertThat(hit).isNotNull()
        assertThat(hit!!.paragraphIndex).isEqualTo(0)
    }

    // ==================== legacy 퇴화 경계 (XE-4) ====================

    private class DegenerateBoundaryFixture(
        val document: Document,
        val engine: LayoutEngineImpl,
        val ephA: EphemeralPage,
        val ephB: EphemeralPage,
        val p0: Paragraph,
        val p1Index: Int
    )

    /**
     * legacy 퇴화 경계(pre-F8 `(i, 문단전체char)`) 재현 — Permanent(p_intro
     * 만) → EphemeralA("부모", p0 전체) → EphemeralB("자식", p0 의 퇴화 잔여 + p1).
     * EphemeralB.flowRange.startCharInPara = textLength(p0)(퇴화, B ≥ textLength) 를 손으로
     * 심는다 — 현재 `computeFitRange` 는 문단이 완전히 fit 하면 `(paraIndex+1, 0)` 으로
     * 정규화하고 이 형상을 더는 산출하지 않으므로(실측), 구식 .typen 로딩만 이 경로에
     * 도달한다. `findParagraphLocation` 이 p0 를 "완전히 P fit 안" 으로 판정하면(parent 가
     * p0 를 fit 하는 경우) 캐럿·선택 질의가 EphemeralB 를 전혀 경유하지 않으므로, parent 는
     * p_intro 만 fit 하고 p0 는 전혀 fit 하지 않게 만들어 caret/selection 질의가
     * `findChildEphemeralForParaIndexAndCharOffset` 를 경유해 EphemeralB 에 닿게 한다.
     */
    private fun buildDegenerateBoundaryFixture(): DegenerateBoundaryFixture {
        val breaker = RegistryLineBreaker()
        val pIntro = LayoutEngineV2Fixtures.paragraph(text = "Z")
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "AB")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "CD")
        breaker.register(pIntro, segmentedLineLayout(pIntro, listOf(60_000L)))
        breaker.register(p0, segmentedLineLayout(p0, listOf(50_000L)))
        breaker.register(p1, segmentedLineLayout(p1, listOf(40_000L)))
        // pIntro(60,000) 만 정확히 채우는 높이 — p0 는 parent fit 에서 완전히 배제된다
        // (boundary-aligned overflow, LayoutEngineImplPageTextSliceTest 의 D-S3 와 동형).
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 60_000L)
        val ephAId = PageId.generate()
        val ephBId = PageId.generate()
        val parent = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(pIntro, p0, p1),
            ephemeralPageIds = listOf(ephAId, ephBId)
        )
        val ephA = LayoutEngineV2Fixtures.ephemeralPage(
            id = ephAId,
            pageSettings = settings,
            // "부모" — p0(paraIndex 1) 전체(B−1=1<textLength, 비퇴화 — 정상 line 산출).
            flowRange = FlowRange(startParaIndex = 1, startCharInPara = 0, endParaIndex = 1, endCharInPara = 2)
        )
        val ephB = LayoutEngineV2Fixtures.ephemeralPage(
            id = ephBId,
            pageSettings = settings,
            // "자식" — p0 의 퇴화 잔여(startCharInPara = 2 = textLength(p0)) + p1 전체.
            flowRange = FlowRange(startParaIndex = 1, startCharInPara = 2, endParaIndex = 3, endCharInPara = 0)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(parent, ephA, ephB))
        val engine = newEngine(breaker)
        return DegenerateBoundaryFixture(doc, engine, ephA, ephB, p0, p1Index = 2)
    }

    @Test
    fun `XE-4a legacy degenerate boundary — snapped child entry is EMPTY, the shared line renders only on the parent`() {
        val fixture = buildDegenerateBoundaryFixture()

        val childSlice = fixture.engine.computePageTextSlice(fixture.document, fixture.ephB.id)!!
        val p0EntryInChild = childSlice.entries.first { it.paraIndex == 1 }
        // pre-fix: p0EntryInChild.visibleLines == 0..0 (p0 의 유일한 line 이 부모·자식 양쪽에
        // 중복 렌더) — RED.
        assertThat(p0EntryInChild.visibleLines).isEqualTo(IntRange.EMPTY)
        assertThat(p0EntryInChild.partialHeight.value).isEqualTo(0L)

        // sanity — "부모"(EphemeralA)는 두 경우 모두 p0 의 유일한 line 을 정상 렌더한다(불변식).
        val parentSlice = fixture.engine.computePageTextSlice(fixture.document, fixture.ephA.id)!!
        assertThat(parentSlice.entries.single().visibleLines).isEqualTo(0..0)
    }

    @Test
    fun `XE-4b legacy degenerate boundary — the EMPTY entry is naturally skipped, hitTest lands on the following paragraph`() {
        val fixture = buildDegenerateBoundaryFixture()
        val contentArea = fixture.engine.computeContentArea(fixture.ephB.pageSettings)

        // p1 은 post-fix topYInContent == 0(EMPTY 가 spacing 을 소비하지 않음) 이므로
        // y=20,000 은 p1 의 범위(0..40,000) 안 — pre-fix 는 p0 의 phantom 범위(0..50,000) 가
        // 이 y 를 가로채 paragraphIndex=1(p0) 을 오반환한다(RED).
        val hit = fixture.engine.hitTestText(
            fixture.document,
            fixture.ephB.id,
            PointEMU(x = contentArea.left, y = contentArea.top + Emu(20_000L))
        )

        assertThat(hit).isNotNull()
        assertThat(hit!!.paragraphIndex).isEqualTo(fixture.p1Index)
    }

    @Test
    fun `XE-4c legacy degenerate boundary — caret resolution against the EMPTY entry fails loud`() {
        val fixture = buildDegenerateBoundaryFixture()

        // pre-fix: 예외 없이 (잘못된) CaretPosition 을 반환한다 — assertThrows 자체가 RED.
        val exception = assertThrows(IllegalStateException::class.java) {
            fixture.engine.resolveCaretPosition(
                fixture.document,
                fixture.p0.id,
                charOffset = 2,
                affinity = CursorAffinity.Downstream
            )
        }

        // 예외 타입만으로는 resolveCaretPosition 의 다른 fail-loud 경로(slice null / entry
        // 부재 — `CaretQueries.resolveCaretPosition` 의 slice · entry 조회)와 구분되지 않는다. EMPTY entry
        // 사유를 메시지로 지목함을 함께 단언한다 (같은 함수의 EMPTY entry 실패 메시지).
        assertThat(exception.message).contains("empty visibleLines")
    }

    @Test
    fun `XE-4d legacy degenerate boundary — selection skips the EMPTY entry displayPage without duplicating the fragment`() {
        val fixture = buildDegenerateBoundaryFixture()

        val fragments = fixture.engine.resolveSelectionBounds(
            fixture.document,
            fixture.p0.id,
            0,
            fixture.p0.id,
            2
        )

        // pre-fix: fragments 가 ephA·ephB 양쪽에 실려 [ephA.id, ephB.id] 가 된다(RED).
        assertThat(fragments.map { it.pageId }).containsExactly(fixture.ephA.id)
    }

    // ==================== findLineBoundaryIndex 단위 오라클 (XE-6) ====================

    /**
     * `ParagraphLineLayout.findLineBoundaryIndex` 손계산 리터럴 — 5 regime.
     * 9-char 문단을 `[4,3,2]` 로 분할해 line0.endCharOffset=4 / line1.endCharOffset=7 /
     * line2.endCharOffset=9(=textLength) 를 얻는다(경계 char 산식은 [buildDivergentChain]
     * fixture 와 동형).
     */
    @Test
    fun `XE-6 findLineBoundaryIndex — aligned, internal, zero, degenerate, and blank-line regimes`() {
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "GGGHHHIII")
        val layout = segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 3, 2))

        // 정렬 B = e_k — line0 경계(4), line1 경계(7)
        assertThat(layout.findLineBoundaryIndex(4)).isEqualTo(1)
        assertThat(layout.findLineBoundaryIndex(7)).isEqualTo(2)

        // 내부 — line1(char[4,7)) 중간
        assertThat(layout.findLineBoundaryIndex(5)).isEqualTo(1)

        // B = 0 — 어떤 line 도 완결 안 됨
        assertThat(layout.findLineBoundaryIndex(0)).isEqualTo(0)

        // 퇴화 — B == textLength(9) 및 B > textLength 모두 전 line 완결(lines.size)
        assertThat(layout.findLineBoundaryIndex(9)).isEqualTo(3)
        assertThat(layout.findLineBoundaryIndex(100)).isEqualTo(3)

        // 빈 line — 빈 문단의 단일 line(segments 0, endCharOffset=0)은 B=0 에서 이미 완결
        val blankParagraph = LayoutEngineV2Fixtures.paragraph(text = "")
        val blankLayout = segmentedLineLayout(blankParagraph, listOf(30_000L))
        assertThat(blankLayout.findLineBoundaryIndex(0)).isEqualTo(1)
    }
}
