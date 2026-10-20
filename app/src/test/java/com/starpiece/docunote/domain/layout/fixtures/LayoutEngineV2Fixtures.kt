package com.starpiece.docunote.domain.layout.fixtures

import com.starpiece.docunote.domain.layout.model.FormulaBox
import com.starpiece.docunote.domain.layout.FormulaBoxes
import com.starpiece.docunote.TEST_FORMULA_FONT_DIGEST
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.ILineBreaker
import com.starpiece.docunote.domain.layout.ITextMeasurement
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.domain.layout.model.LineSegment
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout

/**
 * LayoutEngine 단위 + 통합 테스트용 fixture .
 *
 * # 책임
 *
 * - entity (Document / PermanentPage / EphemeralPage / FlowRange / TextFlow / Paragraph / Run)
 *   생성 helper 의  영역 한정 fixture.
 * - Mock [ITextMeasurement] / Mock [ILineBreaker] (단위 테스트 격리용 — Domain Layer 순수성
 *   보존, `androidx.*` 미사용).
 *
 * # 본 fixture 영역 외
 *
 * - 직렬화 / 파일 I/O fixture (TestUtils / DnoteFixtureFactory) — Data Layer 소관
 * - Editor 명령 동작 fixture (Hit Test / 격상 시나리오 조립) —
 *   `com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures` 소관
 *
 * 단, **오버플로 문서 구성** fixture 는 층 무관하게 본 객체가 소유한다 — Editor 축 테스트도
 * [overflowDocument] 계열을 본 객체에서 가져다 쓴다 (복제 재생성 방지).
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. Mock 도 동일.
 */
internal object LayoutEngineV2Fixtures {

    // =============================================================
    // Run / Paragraph / TextFlow / Page / Document 생성 helper
    // =============================================================

    /**
     * Run 생성 — 기본값 (`text = ""`, default [TextFormat]).
     *
     * @param id RunId (default: 신규 generate)
     * @param text 텍스트 (default: 빈 문자열)
     * @param format TextFormat (default: 기본 포맷)
     */
    fun run(
        id: RunId = RunId.generate(),
        text: String = "",
        format: TextFormat = TextFormat()
    ): Run = Run(id = id, text = text, format = format)

    /**
     * Paragraph 생성 — 단일 [Run] 보유.
     *
     * @param id ParagraphId (default: 신규 generate)
     * @param text Run 텍스트 (default: 빈 문자열)
     * @param format ParagraphFormat (default: 기본)
     */
    fun paragraph(
        id: ParagraphId = ParagraphId.generate(),
        text: String = "",
        format: ParagraphFormat = ParagraphFormat()
    ): Paragraph = Paragraph(
        id = id,
        format = format,
        runs = listOf(run(text = text))
    )

    /**
     * TextFlow 생성 — 인자 paragraph 들 보유.
     */
    fun textFlow(vararg paragraphs: Paragraph): TextFlow =
        TextFlow(paragraphs = paragraphs.toList())

    /**
     * PermanentPage 생성 — paragraph + 자식 EphemeralPage Ids.
     *
     * @param id PageId (default: 신규 generate)
     * @param pageSettings PageSettings (default: A4 + 40mm + Portrait)
     * @param paragraphs flow.paragraphs (default: empty)
     * @param ephemeralPageIds 자식 EphemeralPage PageIds (default: empty)
     */
    fun permanentPage(
        id: PageId = PageId.generate(),
        pageSettings: PageSettings = PageSettings.DEFAULT,
        paragraphs: List<Paragraph> = emptyList(),
        ephemeralPageIds: List<PageId> = emptyList()
    ): PermanentPage = PermanentPage(
        id = id,
        pageSettings = pageSettings,
        overlays = emptyList(),
        flow = TextFlow(paragraphs = paragraphs),
        ephemeralPageIds = ephemeralPageIds
    )

    /**
     * EphemeralPage 생성 — flowRange + 부모 사본 pageSettings.
     */
    fun ephemeralPage(
        id: PageId = PageId.generate(),
        pageSettings: PageSettings = PageSettings.DEFAULT,
        flowRange: FlowRange
    ): EphemeralPage = EphemeralPage(
        id = id,
        pageSettings = pageSettings,
        overlays = emptyList(),
        flowRange = flowRange
    )

    /**
     * Document 생성 — pages.
     */
    fun document(
        id: DocumentId = DocumentId.generate(),
        pages: List<Page>
    ): Document = Document(id = id, pages = pages, metadata = null)

    /**
     * 작은 PageSettings — 100,000 × 200,000 EMU + margin 0.
     *
     * boundary 검출 / cascading 테스트의 height 한도를 작게 잡아 자식 EphemeralPage chain 을
     * 빠르게 생성하기 위함.
     */
    fun smallPageSettings(
        widthEmu: Long = 100_000L,
        heightEmu: Long = 200_000L
    ): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = widthEmu, heightEmu = heightEmu),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    /**
     * PageSettings A4 + margins 0 (contentArea = pageSize 자체).
     *
     * Layout 계산 테스트에서 contentArea 산출 식이 명확하게 매칭되도록 margin 0 사용.
     */
    fun pageSettingsZeroMargin(): PageSettings = PageSettings(
        pageSize = PageSize.A4,
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    /**
     * 4 fit/page (height 200,000 EMU / lineHeight 50,000 EMU), 10 paragraph 문서 —
     * 실 [com.starpiece.docunote.domain.layout.LayoutEngineImpl] 로 `layoutDocument` 구동 시
     * 자식 [EphemeralPage] 2 개 (첫 자식 flowRange=[4,8), 둘째 자식 flowRange=[8,10)) 를
     * 형성하는 Auto-Creation 오버플로 fixture.
     *
     * 이 구성(`smallPageSettings(heightEmu = 200_000L)` + `"P1".."P10"` + 단일
     * [com.starpiece.docunote.domain.document.model.PermanentPage])의 단일 진실 공급원이다 —
     * `PromoteValidatorCrossCheckTest` / `AutoCreationValidatorCrossCheckTest` /
     * `AutoSaveOverflowPersistenceIntegrationTest` / `EditorEngineAddOverlayPromotionChainTest` /
     * `DefaultPageRendererAutoCreationParityTest` / `EphemeralIdSerializationRoundTripTest` /
     * `EphemeralIdCursorAbsorptionTest` / `LayoutEngineImplAutoCreationTest` /
     * `LayoutEngineImplEphemeralIdStabilityTest`(leg a·b·c·f-3) /
     * `PromotedPageRenderReachabilityTest` / `LayoutEngineImplPromoteSlotPreservationTest`
     * (leg A·B) / `EditorEngineAddOverlayImagePromotionSlotTest` /
     * `PromotedDocumentReadingOrderParityTest` / `PromotedPageOriginGuardTest` 가 모두 이
     * 함수를 경유한다 (복제 재생성 방지). 같은 파일의 leg d(15 paragraph)는 [overflowDocument15]
     * 소관, leg e(6 paragraph + 명시 빈 range 자식)는 별도 구성이라 본 함수 소관이 아니다.
     *
     * @return 미분산 상태의 [Document] (단일 [PermanentPage], `ephemeralPageIds` 는 비어
     *         있음)와 그 [PermanentPage.id]. 자식 chain 형성은 호출자가
     *         `LayoutEngineImpl.layoutDocument` 등으로 구동해야 관측된다.
     */
    fun overflowDocument(): Pair<Document, PageId> {
        val settings = smallPageSettings(heightEmu = 200_000L)
        val paragraphs = (1..10).map { paragraph(text = "P$it") }
        val page = permanentPage(pageSettings = settings, paragraphs = paragraphs)
        val doc = document(pages = listOf(page))
        return doc to page.id
    }

    /**
     * 4 fit/page (height 200,000 EMU / lineHeight 50,000 EMU), 15 paragraph 문서 — 실
     * [com.starpiece.docunote.domain.layout.LayoutEngineImpl] 로 `applyTextFlowChange` 구동 시
     * 자식 [EphemeralPage] 3 개(flowRange=[4,8)·[8,12)·[12,15)) 를 형성하는 Auto-Creation
     * 오버플로 fixture.
     *
     * [overflowDocument] 와 같은 `smallPageSettings(heightEmu = 200_000L)` 을 쓰되 paragraph
     * 수만 15 개로 늘려, chain 3개 형성 국면(chain 감소 가드의 기준선 — 15→10 축소로 chain
     * 3→2)을 구성한다 — `LayoutEngineImplEphemeralIdStabilityTest`(leg d) 가 이 함수를 경유한다.
     *
     * @return 미분산 상태의 [Document] (단일 [PermanentPage], `ephemeralPageIds` 는 비어
     *         있음)와 그 [PermanentPage.id]. 자식 chain 형성은 호출자가
     *         `LayoutEngineImpl.applyTextFlowChange` 등으로 구동해야 관측된다.
     */
    fun overflowDocument15(): Pair<Document, PageId> {
        val settings = smallPageSettings(heightEmu = 200_000L)
        val paragraphs = (1..15).map { paragraph(text = "P$it") }
        val page = permanentPage(pageSettings = settings, paragraphs = paragraphs)
        val doc = document(pages = listOf(page))
        return doc to page.id
    }

    /**
     * [document] 안 [parent] 를 찾아 flow.paragraphs 만 [newParagraphs] 로 교체한 새
     * [Document].
     *
     * [PermanentPage] 의 나머지 필드([PermanentPage.pageSettings] · [PermanentPage.overlays] ·
     * [PermanentPage.ephemeralPageIds])는 원형 보존한다 — reflow 재구동 전 flow 만 갈아끼워
     * chain 증가/감소를 유도하는 시나리오 전용 helper.
     *
     * 매칭은 인스턴스가 아니라 [PermanentPage.id] 기준이다 — 같은 id 를 가진 페이지가
     * [document] 안에 없으면 조용한 무변동 대신 즉시 실패한다(fixture 오조립 fail-loud).
     *
     * @param document [parent] 와 같은 [PermanentPage.id] 를 가진 페이지를 포함하는 원본 Document
     * @param parent flow 를 교체할 대상 PermanentPage (그 [PermanentPage.id] 를 가진 페이지가
     *        [document] 안에 존재해야 함)
     * @param newParagraphs 교체할 새 paragraph 목록
     * @return [parent] 자리의 페이지만 교체된 새 [Document] (나머지 페이지는 인스턴스 보존)
     */
    fun replaceParentFlow(
        document: Document,
        parent: PermanentPage,
        newParagraphs: List<Paragraph>
    ): Document {
        require(document.pages.any { it.id == parent.id }) {
            "replaceParentFlow: parent ${parent.id.raw} not found in document ${document.id.raw}"
        }
        val updatedParent = PermanentPage(
            id = parent.id,
            pageSettings = parent.pageSettings,
            overlays = parent.overlays,
            flow = TextFlow(newParagraphs),
            ephemeralPageIds = parent.ephemeralPageIds
        )
        return Document(
            id = document.id,
            pages = document.pages.map { if (it.id == parent.id) updatedParent else it },
            metadata = document.metadata
        )
    }

    /**
     * 4 fit/page (height 200,000 EMU / lineHeight 50,000 EMU), 6 paragraph 문서 — 실
     * [com.starpiece.docunote.domain.layout.LayoutEngineImpl] 로 `layoutDocument` 구동 시
     * 자식 [EphemeralPage] 정확히 1 개(flowRange=[4,6))를 형성하는 Auto-Creation 오버플로
     * fixture.
     *
     * [overflowDocument] 와 같은 `smallPageSettings(heightEmu = 200_000L)` 을 쓰되 paragraph
     * 수만 6 개로 줄여, 선행·후행 형제가 모두 없는 단일 자식 격상 시나리오(변위 0 대조군)를
     * 구성한다 — `LayoutEngineImplPromoteSlotPreservationTest`(leg C) 전용 소비자.
     *
     * @return 미분산 상태의 [Document] (단일 [PermanentPage], `ephemeralPageIds` 는 비어
     *         있음)와 그 [PermanentPage.id]. 자식 chain 형성은 호출자가
     *         `LayoutEngineImpl.layoutDocument` 등으로 구동해야 관측된다.
     */
    fun overflowDocumentSingleChild(): Pair<Document, PageId> {
        val settings = smallPageSettings(heightEmu = 200_000L)
        val paragraphs = (1..6).map { paragraph(text = "P$it") }
        val page = permanentPage(pageSettings = settings, paragraphs = paragraphs)
        val doc = document(pages = listOf(page))
        return doc to page.id
    }

    /**
     * 단일 paragraph(50 자, 5 line × [MockMultiLineBreaker] 로 구동 시)가 페이지 높이
     * (100,000 EMU, 2 line/page)를 초과해 char-level [FlowRange] 로 분할되는 문서 — parent
     * fit 경계(char 20)가 문단 중간에서 끝나는 조합. `EditorEngineImplRealLayoutEngineDeletePageIntegrationTest`
     * 의 T18 케이스① fixture 와 동형이며, `EditorEngineImplRealLayoutEngineSelectionDeleteIntegrationTest`
     * 도 같은 구성을 공유한다.
     *
     * @param text 50 자 단일 paragraph 텍스트 — 5 line × 10 char 격자 전제를 [require] 로
     *        구조적으로 고정한다. 기본값(`"0123456789".repeat(5)`)은 두 자식([20,40)·[40,50))
     *        삭제 잔여가 우연히 같은 30 자 문자열이 되므로, 그 둘을 텍스트로 구분해야 하는
     *        호출자는 블록별로 구분되는 값을 직접 넘긴다.
     * @return 미분산 상태의 [Document] (단일 [PermanentPage])와 그 유일한 [Paragraph]. 자식
     *         chain 형성은 호출자가 `LayoutEngineImpl.layoutDocument` 등으로 구동해야
     *         관측된다.
     */
    fun midParagraphBoundaryDocument(text: String = "0123456789".repeat(5)): Pair<Document, Paragraph> {
        require(text.length == 50) { "midParagraphBoundaryDocument: text must be 50 chars (5 line x 10 char grid), was ${text.length}" }
        val settings = smallPageSettings(heightEmu = 100_000L)
        val paragraph = paragraph(text = text)
        val page = permanentPage(pageSettings = settings, paragraphs = listOf(paragraph))
        return document(pages = listOf(page)) to paragraph
    }

    /**
     * [document] 안 [pageId] 의 [PermanentPage] 를 [overlays] 로 재구성한 사본 반환 — 그 외
     * 무변경.
     *
     * 매칭은 [PageId] 기준이다 — 같은 id 를 가진 [PermanentPage] 가 [document] 안에 없거나
     * 대상이 [PermanentPage] 가 아니면 조용한 무변동 대신 즉시 실패한다(fixture 오조립
     * fail-loud). overlay 는 [PermanentPage] 만 보유하므로([EphemeralPage] 는 I-EP1 로 항상
     * 빈 list) 본 helper 의 대상도 [PermanentPage] 로 한정한다.
     *
     * @param document [pageId] 를 가진 [PermanentPage] 를 포함하는 원본 Document
     * @param pageId overlays 를 교체할 대상 [PermanentPage] 의 [PageId]
     * @param overlays 교체할 새 overlay 목록
     * @return [pageId] 자리의 페이지만 overlays 교체된 새 [Document] (나머지 페이지는 인스턴스 보존)
     */
    fun withOverlays(
        document: Document,
        pageId: PageId,
        overlays: List<PageElement>
    ): Document {
        val target = document.pages.firstOrNull { it.id == pageId }
            ?: error("withOverlays: page ${pageId.raw} not found in document ${document.id.raw}")
        require(target is PermanentPage) {
            "withOverlays: page ${pageId.raw} is not a PermanentPage " +
                "(actual=${target::class.simpleName})"
        }
        val updated = PermanentPage(
            id = target.id,
            pageSettings = target.pageSettings,
            overlays = overlays,
            flow = target.flow,
            ephemeralPageIds = target.ephemeralPageIds
        )
        return Document(
            id = document.id,
            pages = document.pages.map { if (it.id == pageId) updated else it },
            metadata = document.metadata
        )
    }

    /**
     * 이음매 경계 EMPTY entry 교차 격자 3-페이지 chain — parent + middleChild + lastChild.
     *
     * 엔진 A(생산 격자)로 [LayoutEngineImpl.layoutDocument] 를 구동해 `p0`(3-line 균등) ·
     * `p1`(3-line 균등) · `p2`(`[4,3,2]`, 이음매 char 7) 3-paragraph 문서를 오버플로시켜
     * parent + middleChild + lastChild 를 만들고, 조회용 [CrossGridEmptyEntryChain.engineB] 는
     * `p2` 를 단일 9자 line 으로 등록한 별도 breaker 로 구성한다 — middleChild 의 char 구간
     * `[0,7)` 이 B 의 유일한 line(`[0,9)`) 을 하나도 완결시키지 못해 middleChild 의 `p2` entry 가
     * B 관점에서 EMPTY(`visibleLines.isEmpty()`) 가 되는 형상. `LayoutEngineImplVerticalNeighborTest`
     * `h` 와 `LayoutEngineImplCrossEngineVerticalMoveGuardTest` AC3(b) 가 이 조립을 공유한다
     * (복제 재생성 방지).
     *
     * @param p2LayoutUnderB `p2` 를 B 관점 격자에 등록할 [ParagraphLineLayout] (default: 단일
     *        9자 line — A 의 `[4,3,2]` 와 발산하는 현행 형상)
     * @param trailingPageParagraphTexts 비어있지 않으면 chain 뒤에 각 텍스트를 단일 line 으로
     *        가진 [PermanentPage] 1개를 추가한다 (breakerA·breakerB 양쪽에 등록)
     * @param breakerBDecorator `engineB` 의 [ILineBreaker] 를 감싼다 (기본값 항등)
     * @return chain 조립 결과 — [CrossGridEmptyEntryChain.engineA] 는 `p2` 를 `[4,3,2]` 격자로
     *         등록해 [document] 를 각인한 warm 엔진, [CrossGridEmptyEntryChain.engineB] 는 발산
     *         격자로 조회하는 냉 엔진, [CrossGridEmptyEntryChain.middleChild] /
     *         [CrossGridEmptyEntryChain.lastChild] 는 그 위에서 관측된 자식 [EphemeralPage] 2개,
     *         [CrossGridEmptyEntryChain.trailingPage] 는 [trailingPageParagraphTexts] 가 비어있지
     *         않을 때만 채워지는 후속 [PermanentPage].
     */
    fun crossGridEmptyEntryChain(
        p2LayoutUnderB: (Paragraph) -> ParagraphLineLayout = { segmentedLineLayout(it, listOf(50_000L)) },
        trailingPageParagraphTexts: List<String> = emptyList(),
        breakerBDecorator: (ILineBreaker) -> ILineBreaker = { it }
    ): CrossGridEmptyEntryChain {
        val chainHeight = 220_000L
        fun threeLineUniform(p: Paragraph) = segmentedLineLayout(p, List(3) { 50_000L })

        val breakerA = RegistryLineBreaker()
        val p0 = paragraph(text = "AAABBBCCC")
        val p1 = paragraph(text = "DDDEEEFFF")
        val p2 = paragraph(text = "GGGHHHIII")
        breakerA.register(p0, threeLineUniform(p0))
        breakerA.register(p1, threeLineUniform(p1))
        breakerA.register(p2, segmentedLineLayout(p2, List(3) { 50_000L }, charSplits = listOf(4, 3, 2)))
        val page = permanentPage(
            pageSettings = smallPageSettings(heightEmu = chainHeight),
            paragraphs = listOf(p0, p1, p2)
        )

        val breakerB = RegistryLineBreaker()
        breakerB.register(p0, threeLineUniform(p0))
        breakerB.register(p1, threeLineUniform(p1))
        breakerB.register(p2, p2LayoutUnderB(p2)) // 단일 9자 line(default) — A 의 [4,3,2] 와 발산

        val trailingParagraphs = trailingPageParagraphTexts.map { paragraph(text = it) }
        trailingParagraphs.forEach { tp ->
            val singleLine = segmentedLineLayout(tp, listOf(50_000L))
            breakerA.register(tp, singleLine)
            breakerB.register(tp, singleLine)
        }
        val trailingPage = if (trailingParagraphs.isNotEmpty()) {
            permanentPage(pageSettings = smallPageSettings(heightEmu = chainHeight), paragraphs = trailingParagraphs)
        } else {
            null
        }
        val pages = if (trailingPage != null) listOf(page, trailingPage) else listOf(page)

        val engineA = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = breakerA,
            cacheConfig = LayoutCacheConfig.default()
        )
        val laidOut = engineA.layoutDocument(document(pages = pages))
        val parent = laidOut.pages.first { it.id == page.id } as PermanentPage
        require(parent.ephemeralPageIds.size == 2) {
            "fixture precondition: expected 2 ephemeral children, got ${parent.ephemeralPageIds.size}"
        }
        val middleChild = laidOut.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        val lastChild = laidOut.pages.first { it.id == parent.ephemeralPageIds[1] } as EphemeralPage
        val laidOutTrailingPage = trailingPage?.let { tp -> laidOut.pages.first { it.id == tp.id } as PermanentPage }

        val engineB = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = breakerBDecorator(breakerB),
            cacheConfig = LayoutCacheConfig.default()
        )

        return CrossGridEmptyEntryChain(
            document = laidOut,
            engineA = engineA,
            engineB = engineB,
            middleChild = middleChild,
            lastChild = lastChild,
            p0 = p0,
            p1 = p1,
            p2 = p2,
            trailingPage = laidOutTrailingPage
        )
    }

    /**
     * 11자 문단("ABCDEFGHIJK", `[4,4,3]` 분할) + `heightEmu 120,000` 오버플로 — 부모
     * [PermanentPage] + 단일 자식 [EphemeralPage] 를 형성하는 조립. `LayoutEngineImplVerticalNeighborTest`
     * ⓖ(오버플로 착지)와 `LayoutEngineImplVerticalNeighborCostGuardTest`(a)(정상 형상 비용
     * 가드)가 이 조립을 공유한다 (복제 재생성 방지).
     *
     * @param breakerDecorator 조립에 쓰이는 [ILineBreaker] 를 감싼다 (기본값 항등) — 호출 횟수
     *        계측이 필요하면 [CountingLineBreaker] 로 감싸 캡처한다.
     * @return laid-out [Document] · 그 위에서 구동한 [engine] · 부모 [PermanentPage] · 단일 자식
     *         [EphemeralPage] · 대상 [Paragraph] 를 담은 조립 결과.
     */
    fun elevenCharOverflowChain(
        breakerDecorator: (ILineBreaker) -> ILineBreaker = { it }
    ): ElevenCharOverflowChain {
        val delegate = RegistryLineBreaker()
        val para = paragraph(text = "ABCDEFGHIJK")
        delegate.register(para, segmentedLineLayout(para, List(3) { 50_000L }, charSplits = listOf(4, 4, 3)))
        val page = permanentPage(
            pageSettings = PageSettings(
                pageSize = PageSize(widthEmu = 400_000L, heightEmu = 120_000L),
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            paragraphs = listOf(para)
        )
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = breakerDecorator(delegate),
            cacheConfig = LayoutCacheConfig.default()
        )
        val laidOut = engine.layoutDocument(document(pages = listOf(page)))
        val parent = laidOut.pages.first { it.id == page.id } as PermanentPage
        require(parent.ephemeralPageIds.size == 1) {
            "fixture precondition: expected 1 ephemeral child, got ${parent.ephemeralPageIds.size}"
        }
        val child = laidOut.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        return ElevenCharOverflowChain(
            document = laidOut,
            engine = engine,
            parent = parent,
            child = child,
            paragraph = para
        )
    }
}

/**
 * [LayoutEngineV2Fixtures.crossGridEmptyEntryChain] 의 조립 결과.
 *
 * @property document 오버플로가 이미 반영된 [Document] (parent + middleChild + lastChild, 필요 시
 *           [trailingPage] 포함).
 * @property engineA `p2` 를 `[4,3,2]` 격자로 등록해 [document] 를 각인한 warm 엔진 — line layout 이
 *           이미 캐시돼 있어 조회해도 새로 산출하지 않는다.
 * @property engineB `p2` 를 발산 격자로 등록한 조회용 냉 엔진 (`p2LayoutUnderB`·`breakerBDecorator`
 *           반영).
 * @property middleChild 이음매 경계 char 7 이전 자식 [EphemeralPage] — `p2` entry 가 [engineB]
 *           관점에서 EMPTY(default 격자 한정 — 다른 `p2LayoutUnderB` 로는 달라질 수 있다).
 * @property lastChild 이음매 경계 char 7 이후 자식 [EphemeralPage] — `p2` entry 가 [engineB]
 *           관점에서 non-EMPTY(default 격자 한정).
 * @property trailingPage `trailingPageParagraphTexts` 가 비어있지 않을 때만 채워지는 chain 뒤
 *           [PermanentPage], 그 외 null.
 */
internal data class CrossGridEmptyEntryChain(
    val document: Document,
    val engineA: LayoutEngineImpl,
    val engineB: LayoutEngineImpl,
    val middleChild: EphemeralPage,
    val lastChild: EphemeralPage,
    val p0: Paragraph,
    val p1: Paragraph,
    val p2: Paragraph,
    val trailingPage: PermanentPage? = null
)

/**
 * [LayoutEngineV2Fixtures.elevenCharOverflowChain] 의 조립 결과.
 *
 * @property document 오버플로가 이미 반영된 [Document] (부모 [PermanentPage] + 단일 자식
 *           [EphemeralPage]).
 * @property engine [document] 를 구동한 [LayoutEngineImpl] (`breakerDecorator` 반영).
 * @property parent 부모 [PermanentPage].
 * @property child 단일 자식 [EphemeralPage].
 * @property paragraph 11자 대상 [Paragraph].
 */
internal data class ElevenCharOverflowChain(
    val document: Document,
    val engine: LayoutEngineImpl,
    val parent: PermanentPage,
    val child: EphemeralPage,
    val paragraph: Paragraph
)

// =============================================================
// Mock ILineBreaker — fixed line height + segments per paragraph
// =============================================================

/**
 * 단위 테스트용 Mock [ILineBreaker].
 *
 * # 동작
 *
 * 모든 paragraph 에 대해 동일 line 1 개를 반환 (height = [singleLineHeight]).
 * paragraph 안 textLength = `runs.sumOf { it.text.length }`.
 *
 * - lines.size = 1 (paragraph 가 단일 line 으로 계산됨 — 단순 테스트 시나리오)
 * - lines[0].endCharOffset = paragraph 안 textLength
 * - totalHeight = singleLineHeight
 *
 * # 빈 paragraph
 *
 * `paragraph.runs.isEmpty()` 또는 모든 run.text 가 빈 문자열인 경우, lines.size = 1
 * (높이 [singleLineHeight], endCharOffset = 0).
 *
 * @property singleLineHeight 모든 line 의 height (EMU). 기본값 50,000 (~5mm).
 */
internal class MockSingleLineBreaker(
    private val singleLineHeight: Long = 50_000L
) : ILineBreaker {
    override fun calculateLineLayout(
        paragraph: Paragraph,
        contentWidthEmu: Long
    ): ParagraphLineLayout {
        val textLength = paragraph.runs.sumOf { it.text.length }
        val firstRun = paragraph.runs.firstOrNull()
        val segment = if (firstRun != null && textLength > 0) {
            LineSegment(
                run = firstRun,
                startOffset = 0,
                endOffset = firstRun.text.length,
                widthEMU = (firstRun.text.length * 1_000L) // 1 char = 1,000 EMU
            )
        } else null

        return ParagraphLineLayout(
            paragraphId = paragraph.id.raw,
            lines = listOf(
                LineInfo(
                    lineIndex = 0,
                    segments = listOfNotNull(segment),
                    lineHeight = singleLineHeight,
                    baselineOffset = (singleLineHeight * 0.8).toLong(),
                    width = textLength * 1_000L,
                    endCharOffset = textLength
                )
            ),
            totalHeight = singleLineHeight
        )
    }
}

/**
 * 단위 테스트용 Mock [ILineBreaker] — paragraph 가 N 줄로 분할.
 *
 * # 동작
 *
 * 모든 paragraph 에 대해 [linesPerParagraph] 개의 line 을 반환. 각 line 의 height =
 * [lineHeight]. paragraph 안 textLength 를 [linesPerParagraph] 등분하여 endCharOffset
 * 계산.
 *
 * 예: textLength = 30, linesPerParagraph = 3 → endCharOffsets = [10, 20, 30]
 *
 * # 빈 paragraph
 *
 * textLength 가 0 인 paragraph 도 [linesPerParagraph] 개의 line 을 반환 (각 endCharOffset = 0).
 * 본 mock 은 단순화된 fixed-line 시나리오 — 빈 paragraph 도 균일하게 처리.
 *
 * @property linesPerParagraph 각 paragraph 의 line 수
 * @property lineHeight 각 line 의 height (EMU)
 */
internal class MockMultiLineBreaker(
    private val linesPerParagraph: Int,
    private val lineHeight: Long = 50_000L
) : ILineBreaker {
    init {
        require(linesPerParagraph > 0) { "linesPerParagraph must be positive: $linesPerParagraph" }
    }

    override fun calculateLineLayout(
        paragraph: Paragraph,
        contentWidthEmu: Long
    ): ParagraphLineLayout {
        val textLength = paragraph.runs.sumOf { it.text.length }
        val charsPerLine = if (textLength > 0) {
            (textLength + linesPerParagraph - 1) / linesPerParagraph
        } else {
            0
        }
        val lines = (0 until linesPerParagraph).map { i ->
            val endChar = minOf(textLength, (i + 1) * charsPerLine)
            LineInfo(
                lineIndex = i,
                segments = emptyList(),
                lineHeight = lineHeight,
                baselineOffset = (lineHeight * 0.8).toLong(),
                width = charsPerLine * 1_000L,
                endCharOffset = endChar
            )
        }
        return ParagraphLineLayout(
            paragraphId = paragraph.id.raw,
            lines = lines,
            totalHeight = lineHeight * linesPerParagraph
        )
    }
}

/**
 * 단위 테스트용 Mock [ILineBreaker] — line 마다 서로 다른 `width` 를 [widths] 리터럴 그대로
 * 부여한다.
 *
 * # [MockMultiLineBreaker] 와의 차이
 *
 * [MockMultiLineBreaker] 는 모든 line 이 같은 폭(`charsPerLine × 1,000`)이라, "가시 line
 * 최댓값" 과 "문단 전체 line 최댓값"이 항상 같아 두 산식을 가르는 시나리오를 표현할 수 없다.
 * 본 mock 은 [widths] 를 그대로 각 line 의 `width` 로 실어 폭이 서로 다른 다줄 문단을 만든다
 * — `contentWidthEmu` 는 (다른 mock 과 동일하게) 무시한다.
 *
 * `endCharOffset` 은 `index + 1`(줄마다 1 씩 증가하는 경계) 로 두어 `findLineBoundaryIndex`
 * 가 line 을 구분할 수 있게만 한다 — 실 char 길이와는 무관한 테스트 전용 값이다.
 *
 * @param widths line 별 width(EMU), 순서대로 `lines[0].width`, `lines[1].width`, ...
 * @param lineHeight 전 line 공통 높이(EMU, 기본 50,000)
 */
internal class MockVaryingLineWidthBreaker(
    private val widths: List<Long>,
    private val lineHeight: Long = 50_000L
) : ILineBreaker {
    init {
        require(widths.isNotEmpty()) { "widths must not be empty" }
    }

    override fun calculateLineLayout(
        paragraph: Paragraph,
        contentWidthEmu: Long
    ): ParagraphLineLayout {
        val lines = widths.mapIndexed { index, width ->
            LineInfo(
                lineIndex = index,
                segments = emptyList(),
                lineHeight = lineHeight,
                baselineOffset = (lineHeight * 0.8).toLong(),
                width = width,
                endCharOffset = index + 1
            )
        }
        return ParagraphLineLayout(
            paragraphId = paragraph.id.raw,
            lines = lines,
            totalHeight = lineHeight * widths.size
        )
    }
}

/**
 * 단위 테스트용 Mock [ILineBreaker] — 기록 호출 count 보유 (cache hit 검증용).
 *
 * # 동작
 *
 * [delegate] 에 위임하면서 호출 횟수를 [callCount] 에 누적. cache miss / hit 검증 시
 * `mock.callCount` 으로 실제 호출 여부 확인.
 *
 * # 사용 예
 *
 * ```kotlin
 * val mock = CountingLineBreaker(MockSingleLineBreaker())
 * engine.getLineLayout(doc, paraId, width)  // miss → callCount = 1
 * engine.getLineLayout(doc, paraId, width)  // hit → callCount 그대로 1
 * assertThat(mock.callCount).isEqualTo(1)
 * ```
 */
internal class CountingLineBreaker(
    private val delegate: ILineBreaker = MockSingleLineBreaker()
) : ILineBreaker {
    var callCount: Int = 0
        private set

    override fun calculateLineLayout(
        paragraph: Paragraph,
        contentWidthEmu: Long
    ): ParagraphLineLayout {
        callCount++
        return delegate.calculateLineLayout(paragraph, contentWidthEmu)
    }
}

// =============================================================
// Mock ITextMeasurement — 모든 측정 0 반환 (cache 측면 단위 테스트 격리)
// =============================================================

/**
 * 단위 테스트용 Mock [ITextMeasurement].
 *
 * # 동작
 *
 * 모든 측정 메서드가 단순 fixed value 반환 (Long/EMU 단위):
 * - [measureTextWidth] → text.length × 1,000L (1 char = 1,000 EMU)
 * - [getTextHeight] → 50,000L (50,000 EMU)
 * - [getBaselineOffset] → 40,000L (40,000 EMU)
 * - [breakText] → 폭 인지 — `min(end - start, floor(maxWidthEmu / 1,000))` (1 char = 1,000 EMU,
 *   `maxWidthEmu <= 0` 이면 0). `measureTextWidth` / [segmentedLineLayout] 의 widthEMU 산식과
 *   동일한 W = 1,000 EMU 라 X → offset 역매핑 오라클이 성립한다.
 *
 * # Domain Layer 순수성
 *
 * `android.Paint` / `androidx.*` 미사용. Domain Layer interface 에만 의존.
 *
 * # 본 mock 의 한계
 *
 * 본 mock 은 LayoutEngine 단위 테스트용 — `lineBreaker` 가 `textMeasurement` 를
 * 호출하지 않는 단순 시나리오에서만 사용 (대부분의 LayoutEngineImpl 단위 테스트는
 * `lineBreaker` 결과 자체에 의존하므로 textMeasurement 는 실 호출 없음). `breakText` 는
 * 폭 인지이므로 X → offset 역매핑을 검증하는 시나리오에서는 실 호출해도 오라클이 성립한다.
 */
internal class MockTextMeasurement : ITextMeasurement {
    override fun measureTextWidth(
        format: TextFormat,
        text: String
    ): Long = text.length * 1_000L

    override fun measureTextWidth(
        format: TextFormat,
        text: String,
        start: Int,
        end: Int
    ): Long = (end - start) * 1_000L

    override fun getTextHeight(format: TextFormat): Long = 50_000L

    override fun getBaselineOffset(format: TextFormat): Long = 40_000L

    override fun breakText(
        format: TextFormat,
        text: String,
        start: Int,
        end: Int,
        maxWidthEmu: Long
    ): Int = minOf(end - start, (maxWidthEmu / 1_000L).toInt().coerceAtLeast(0))

    override fun measureFormula(run: Run): FormulaBox =
        FormulaBoxes.measure(run, { TEST_FORMULA_FONT_DIGEST }, this)
}

/**
 * registry 기반 Mock [ILineBreaker] — paragraph 별로 사전 등록된 [ParagraphLineLayout] 을
 * 그대로 반환한다.
 *
 * # [MockMultiLineBreaker] 와의 차이
 *
 * [MockMultiLineBreaker] 는 모든 paragraph 에 같은 line 수·높이를 부여한다. 문단마다 서로
 * 다른 line 구성(높이·개수·char 범위)이 필요한 시나리오 — 페이지 경계가 특정 문단의 특정
 * line 에서 갈리는 경계 검증 — 은 본 breaker 로 paragraph 별 layout 을 개별 등록한다.
 *
 * 등록되지 않은 paragraph 조회는 즉시 실패한다 (fixture 오조립 fail-loud — 대역값을 반환해
 * 조립 실수를 통과시키지 않는다).
 *
 * # 사용 예
 *
 * ```kotlin
 * val breaker = RegistryLineBreaker()
 * breaker.register(para, segmentedLineLayout(para, listOf(50_000L, 50_000L)))
 * val engine = LayoutEngineImpl(MockTextMeasurement(), breaker, LayoutCacheConfig.default())
 * ```
 */
internal class RegistryLineBreaker : ILineBreaker {
    private val registry = mutableMapOf<ParagraphId, ParagraphLineLayout>()

    fun register(paragraph: Paragraph, layout: ParagraphLineLayout) {
        registry[paragraph.id] = layout
    }

    override fun calculateLineLayout(
        paragraph: Paragraph,
        contentWidthEmu: Long
    ): ParagraphLineLayout = registry[paragraph.id]
        ?: error("RegistryLineBreaker: no registered layout for paragraph ${paragraph.id.raw}")
}

/**
 * [paragraph] 의 실제 run 텍스트를 [lineHeights].size 개 line 에 순서대로 분배하고, 각 line 의
 * `segments` / `endCharOffset` 을 그 char 범위와 정확히 정합시킨다.
 *
 * # segments 정합이 필요한 이유
 *
 * [ParagraphLineLayout.findLineIndexForOffset] 은 `segments` 의 char 폭 누적으로 line 을
 * 찾는다. `segments` 가 빈 layout ([MockMultiLineBreaker] / [MockSingleLineBreaker] 가
 * 그렇다) 위에서는 그 조회가 char offset 과 무관하게 항상 마지막 line 으로 퇴화한다 —
 * 캐럿의 line 귀속처럼 **line 경계 자체가 검증 대상**인 fixture 는 본 helper 로 실 char
 * 범위와 정합하는 `segments` 를 채워야 오라클이 성립한다.
 *
 * # [charSplits] — 명시 char 분할 (기본값 `null` = 균등 분배)
 *
 * `null` 이면 기존과 동일하게 텍스트 길이를 [lineHeights].size 개 line 에 균등 분배한다.
 * 비-null 이면 그 값을 line 별 char 개수로 그대로 쓴다 — 같은 line 수·텍스트 길이라도
 * 서로 다른 char 경계로 분할하는 layout 을 만들 수 있다 (교차 엔진 발산 fixture 용). 크기는
 * [lineHeights] 와 같아야 하고 합은 텍스트 길이와 같아야 한다. 빈 문단(텍스트 길이 0)에서는
 * 아래 "빈 문단" 절의 제약상 전 원소 0 인 [charSplits] 만 허용된다.
 *
 * # 빈 문단
 *
 * 문단 텍스트가 빈 문자열이면 모든 line 의 `segments` 는 빈 list, `endCharOffset` 은 0 이
 * 되어 "segments 0 인 단일 빈 line" 경계 케이스를 그대로 표현한다.
 *
 * @param paragraph 대상 문단 (첫 run 의 텍스트를 분배한다)
 * @param lineHeights 각 line 의 height (EMU) — 크기가 곧 line 수
 * @param charSplits line 별 char 개수 명시 분할 (기본값 `null` = 균등 분배). 비-null 이면
 *        `charSplits.size == lineHeights.size` 및 `charSplits.sum() == text.length` 필수
 */
internal fun segmentedLineLayout(
    paragraph: Paragraph,
    lineHeights: List<Long>,
    charSplits: List<Int>? = null
): ParagraphLineLayout {
    require(lineHeights.isNotEmpty()) { "lineHeights must not be empty" }
    val run = paragraph.runs.first()
    val text = run.text
    val lineCount = lineHeights.size
    val perLineCharCounts = if (charSplits != null) {
        require(charSplits.size == lineCount) {
            "charSplits.size (${charSplits.size}) must equal lineHeights.size ($lineCount)"
        }
        require(charSplits.sum() == text.length) {
            "charSplits.sum() (${charSplits.sum()}) must equal text.length (${text.length})"
        }
        charSplits
    } else {
        val base = text.length / lineCount
        val remainder = text.length % lineCount
        (0 until lineCount).map { idx -> base + if (idx < remainder) 1 else 0 }
    }
    var offset = 0
    val lines = perLineCharCounts.mapIndexed { idx, charCount ->
        val height = lineHeights[idx]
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
    return ParagraphLineLayout(
        paragraphId = paragraph.id.raw,
        lines = lines,
        totalHeight = lineHeights.sum()
    )
}

/**
 * 이 [ParagraphLineLayout] 의 line `0..uptoLineInclusive` 까지 `segments` 문자수
 * (`endOffset - startOffset`) 누적 합.
 *
 * `endCharOffset == 이 함수의 반환값`(전제: [LineInfo.endCharOffset] 이 그 line 까지 segment
 * 문자수 누적과 같다)을 검증하는 오라클 helper — [segmentedLineLayout] 픽스처의 자기검증
 * ([com.starpiece.docunote.domain.layout.model.ParagraphLineLayoutLineBoundsTest])과 실
 * [com.starpiece.docunote.presentation.layout.AndroidLineBreaker] 산출에 대한 증명
 * ([com.starpiece.docunote.presentation.layout.AndroidLineBreakerEndCharOffsetPremiseTest])
 * 양쪽이 공유한다 — Σ 정의가 두 곳에서 갈리면 같은 전제를 서로 다른 산식으로 재는 결과가 된다.
 *
 * @param uptoLineInclusive 누적 상한 line index (포함)
 * @return `0..uptoLineInclusive` line 의 segments 문자수 합
 */
internal fun ParagraphLineLayout.cumulativeSegmentChars(uptoLineInclusive: Int): Int =
    lines.subList(0, uptoLineInclusive + 1)
        .sumOf { line -> line.segments.sumOf { it.endOffset - it.startOffset } }
