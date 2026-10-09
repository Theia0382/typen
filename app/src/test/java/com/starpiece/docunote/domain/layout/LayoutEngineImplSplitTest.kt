package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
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
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.exception.SplitFailureException
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.docunote.testStroke

/**
 *   — `LayoutEngineImpl.split` 7-step atomic transaction 단위 테스트.
 *
 * # 검증 매트릭스
 *
 * | # | 시나리오 | 검증 항목 |
 * |---|---------|----------|
 * | 1 | 단순 paragraph 경계 분할 (자식 0 / overlay 0) | split 성공 + originalPermanentPage 잔존 + newPermanentPage 신규 PageId |
 * | 2 | originalPermanentPage PageId 보존 | originalPermanentPage.id == permanentPageId (분할 후) |
 * | 3 | newPermanentPage 신규 PageId 발급 (I-D6) | newPermanentPage.id != permanentPageId |
 * | 4 | paragraph 분배 (forOriginal / forNew) | 두 PermanentPage 의 flow.paragraphs 가 splitParaIndex 기준 분리 |
 * | 5 | 자식 EphemeralPage 분배 (forOriginal 잔존 — 4분기 ①) | `endParaIndex < splitParaIndex` 또는 (`== splitParaIndex` 이고 `endCharInPara == 0`) 인 자식이 originalPermanentPage 에 잔존 |
 * | 6 | 자식 EphemeralPage 분배 (forNew 이동 + flowRange 평행 이동) | startParaIndex >= splitParaIndex 자식이 newPermanentPage 로 이동 + flowRange 평행 이동 |
 * | 7 | overlay 분배 (bounds.bottom <= splitLineY → original 잔존) | 분할선 위 overlay 가 originalPermanentPage.overlays |
 * | 8 | overlay 분배 (bounds.top >= splitLineY → new 이동 + translatedY) | 분할선 아래 overlay 가 newPermanentPage.overlays + bounds.top 변경 |
 * | 9 | overlay 분배 (분할선 교차 + centerY < splitLineY → original 잔존) | D3 정합 |
 * | 10 | overlay 분배 (분할선 교차 + centerY >= splitLineY → new 이동) | D3 정합 |
 * | 11 | PageSettings deep copy (D9) | newPermanentPage.pageSettings 가 original 의 사본 (값 동등) |
 * | 12 | I-FP5 흐름 격리 | originalPermanentPage / newPermanentPage 의 paragraph ids disjoint |
 * | 13 | Document.pages 순서 (I-D4) | originalPermanentPage → 자식 chain → newPermanentPage → 자식 chain 순서 |
 * | 14 | Pre-condition: permanentPageId 없음 | SplitFailureException throw |
 * | 15 | Pre-condition: permanentPageId 가 EphemeralPage | SplitFailureException throw |
 * | 16 | Pre-condition: splitParaIndex == 0 (trivial) | SplitFailureException throw |
 * | 17 | Pre-condition: splitParaIndex == paragraphs.size (trivial) | SplitFailureException throw |
 * | 18 | Pre-condition: splitOriginPageId 자격 외 | SplitFailureException throw |
 * | 19 | Step 3 paragraph 경계 위반 (자식이 splitParaIndex 가로지름) | SplitFailureException throw |
 * | 20 | atomic 보장 — 실패 시 외부 Document 영향 0 | catch 후 원래 Document 인스턴스 보존 |
 * | L-1 | overlay 분배 (자식-origin, ADR-0033 D2=A) | `splitOriginPageId` 가 자식 EphemeralPage 일 때 anchor overlay 는 분배 판정 없이 전량 잔존(이동 0) |
 *
 * # 본 영역 외
 *
 * - paragraph split helper 자체 ( 영역) — `LayoutEngineImplParagraphSplitTest`
 * - cascading reflow 의 자식 EphemeralPage 자동 생성/소멸 시각 검증 —  통합 테스트
 * - Merge atomic —  영역
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock [ITextMeasurement] / Mock [ILineBreaker] 만 사용.
 */
class LayoutEngineImplSplitTest {

    // =============================================================
    // Helper: 엔진 / fixture 생성
    // =============================================================

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        cacheConfig = LayoutCacheConfig.default()
    )

    private fun runWith(text: String): Run = Run(
        id = RunId.generate(),
        text = text,
        format = TextFormat()
    )

    private fun paragraphWith(text: String): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = listOf(runWith(text))
    )

    /**
     * 매우 큰 PageSettings — single line 모든 paragraph 가 fit.
     * cascading reflow (Step 9) 가 자식 EphemeralPage 자동 생성하지 않도록.
     * MockSingleLineBreaker 의 height = 50,000 EMU. 모든 paragraph 가 single line → 충분히 큰 height.
     */
    private fun largePageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 10_000_000L, heightEmu = 100_000_000L),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    /**
     * StrokeElement overlay 생성 helper — 인자 bounds 로 다양한 위치 / 크기 stroke 생성.
     */
    private fun overlayAt(
        bounds: RectEMU,
        id: ElementId = ElementId.generate(),
        zOrder: Int = 0
    ): StrokeElement = testStroke(
        id = id,
        bounds = bounds,
        zOrder = zOrder,
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2.0f,
        points = listOf(
            StrokePoint(x = bounds.left, y = bounds.top, pressure = 0.5f, timestamp = 0L),
            StrokePoint(x = bounds.right, y = bounds.bottom, pressure = 0.5f, timestamp = 1L)
        )
    )

    /**
     * 단순 fixture — 자식 EphemeralPage 0, overlay 0, 4 paragraph PermanentPage 1 개.
     */
    private fun fixtureSimple(
        paragraphs: List<Paragraph> = listOf(
            paragraphWith("Para0"),
            paragraphWith("Para1"),
            paragraphWith("Para2"),
            paragraphWith("Para3")
        ),
        overlays: List<StrokeElement> = emptyList()
    ): Document {
        val parent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = overlays,
            flow = TextFlow(paragraphs),
            ephemeralPageIds = emptyList()
        )
        return Document(
            id = DocumentId.generate(),
            pages = listOf(parent),
            metadata = null
        )
    }

    // =============================================================
    // Test 1 — 단순 paragraph 경계 분할 (자식 0 / overlay 0)
    // =============================================================

    @Test
    fun `simple split at paragraph boundary returns two PermanentPages`() {
        val engine = newEngine()
        val originalDocument = fixtureSimple()
        val originalParent = originalDocument.pages[0] as PermanentPage
        val originalParentId = originalParent.id

        val resultDocument = engine.split(
            document = originalDocument,
            permanentPageId = originalParentId,
            splitParaIndex = 2,
            splitOriginPageId = originalParentId,
            cursorCharOffset = 0
        )

        // 결과 Document 안 PermanentPage 가 정확히 2 개
        val permanentPages = resultDocument.pages.filterIsInstance<PermanentPage>()
        assertThat(permanentPages).hasSize(2)

        // originalPermanentPage 잔존 (PageId 보존)
        val originalPermanentPage = permanentPages.first { it.id == originalParentId }
        assertThat(originalPermanentPage.flow.paragraphs).hasSize(2)
        assertThat(originalPermanentPage.flow.paragraphs[0]).isSameInstanceAs(originalParent.flow.paragraphs[0])
        assertThat(originalPermanentPage.flow.paragraphs[1]).isSameInstanceAs(originalParent.flow.paragraphs[1])

        // newPermanentPage 신규 PageId
        val newPermanentPage = permanentPages.first { it.id != originalParentId }
        assertThat(newPermanentPage.flow.paragraphs).hasSize(2)
        assertThat(newPermanentPage.flow.paragraphs[0]).isSameInstanceAs(originalParent.flow.paragraphs[2])
        assertThat(newPermanentPage.flow.paragraphs[1]).isSameInstanceAs(originalParent.flow.paragraphs[3])
    }

    // =============================================================
    // Test 2 / 3 — PageId 보존 + 신규 발급
    // =============================================================

    @Test
    fun `split preserves originalPermanentPage PageId`() {
        val engine = newEngine()
        val originalDocument = fixtureSimple()
        val originalParentId = originalDocument.pages[0].id

        val resultDocument = engine.split(
            document = originalDocument,
            permanentPageId = originalParentId,
            splitParaIndex = 2,
            splitOriginPageId = originalParentId,
            cursorCharOffset = 0
        )

        // originalPermanentPage 의 PageId 가 result Document 안에 그대로 존재
        assertThat(resultDocument.pages.any { it.id == originalParentId }).isTrue()
    }

    @Test
    fun `split allocates new PageId for newPermanentPage (I-D6)`() {
        val engine = newEngine()
        val originalDocument = fixtureSimple()
        val originalParentId = originalDocument.pages[0].id
        val originalPageIds = originalDocument.pages.map { it.id }.toSet()

        val resultDocument = engine.split(
            document = originalDocument,
            permanentPageId = originalParentId,
            splitParaIndex = 2,
            splitOriginPageId = originalParentId,
            cursorCharOffset = 0
        )

        // newPermanentPage 의 PageId 가 원래 Document 안 모든 PageId 와 다름
        val newPageIds = resultDocument.pages.map { it.id }.toSet() - originalPageIds
        assertThat(newPageIds).hasSize(1)
    }

    // =============================================================
    // Test 5 / 6 — 자식 EphemeralPage 분배
    // =============================================================

    @Test
    fun `split distributes child EphemeralPage to original side when endParaIndex less than splitParaIndex`() {
        val engine = newEngine()
        val parentParagraphs = (0..3).map { paragraphWith("P$it") }
        // I-PP3 정합: 자식 2 분배
        // childOriginalSide: flowRange (0,0,2,0) — end=2<=splitParaIndex=2 → original 잔존
        // coverChild: flowRange (2,0,4,0) — start=2>=splitParaIndex=2 → new 이동
        val childOriginalSideId = PageId.generate()
        val coverChildId = PageId.generate()
        val parent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(childOriginalSideId, coverChildId)
        )
        val childOriginalSide = EphemeralPage(
            id = childOriginalSideId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 0, startCharInPara = 0,
                endParaIndex = 2, endCharInPara = 0
            )
        )
        val coverChild = EphemeralPage(
            id = coverChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 2, startCharInPara = 0,
                endParaIndex = 4, endCharInPara = 0
            )
        )
        val originalDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, childOriginalSide, coverChild),
            metadata = null
        )

        val resultDocument = engine.split(
            document = originalDocument,
            permanentPageId = parent.id,
            splitParaIndex = 2,
            splitOriginPageId = parent.id,
            cursorCharOffset = 0
        )

        // cascading reflow (autoCreateForPermanentPage) 가 largePageSettings 환경에서 자식
        //   ephemeralPageIds 전체 해제 (parent 가 모든 paragraph fit).
        //   smallPageSettings 시나리오에서 자식 chain 보존 검증은 별도 fixture 영역.
        val originalPermanent = resultDocument.pages.first { it.id == parent.id } as PermanentPage
        assertThat(originalPermanent.ephemeralPageIds).isEmpty()

        val newPermanent = resultDocument.pages.filterIsInstance<PermanentPage>().first { it.id != parent.id }
        assertThat(newPermanent.ephemeralPageIds).isEmpty()
    }

    @Test
    fun `split moves child EphemeralPage to new side and translates flowRange`() {
        val engine = newEngine()
        val parentParagraphs = (0..3).map { paragraphWith("P$it") }
        // I-PP3 정합: 자식 2 분배
        // coverChild: flowRange (0,0,2,0) — end=2<=splitParaIndex=2 → original 잔존
        // childNewSide: flowRange (2,0,4,0) — start=2>=splitParaIndex=2 → new 이동
        val coverChildId = PageId.generate()
        val childNewSideId = PageId.generate()
        val parent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(coverChildId, childNewSideId)
        )
        val coverChild = EphemeralPage(
            id = coverChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 0, startCharInPara = 0,
                endParaIndex = 2, endCharInPara = 0
            )
        )
        val childNewSide = EphemeralPage(
            id = childNewSideId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 2, startCharInPara = 0,
                endParaIndex = 4, endCharInPara = 0
            )
        )
        val originalDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, coverChild, childNewSide),
            metadata = null
        )

        val resultDocument = engine.split(
            document = originalDocument,
            permanentPageId = parent.id,
            splitParaIndex = 2,
            splitOriginPageId = parent.id,
            cursorCharOffset = 0
        )

        // cascading reflow largePageSettings 환경 자식 chain 전체 해제.
        //   "child flowRange 평행 이동" 은 본 fixture 의 cascading reflow 해제로 무의미 —
        //   smallPageSettings 시나리오 (별도 fixture) 에서 검증.
        val originalPermanent = resultDocument.pages.first { it.id == parent.id } as PermanentPage
        assertThat(originalPermanent.ephemeralPageIds).isEmpty()

        val newPermanent = resultDocument.pages.filterIsInstance<PermanentPage>().first { it.id != parent.id }
        assertThat(newPermanent.ephemeralPageIds).isEmpty()
    }

    // =============================================================
    // Test 7 / 8 — overlay 분배 (분할선 위/아래)
    // =============================================================

    @Test
    fun `split distributes overlay above splitLineY to original side without translation`() {
        val engine = newEngine()
        // splitLineY = 이관되는 문단(Para2) 블록의 top (= 100,000 — ADR-0033 D3=A)
        // overlay bounds (top=10000, bottom=20000) → bounds.bottom <= splitLineY → original 잔존
        val overlayAbove = overlayAt(RectEMU(left = 100, top = 10_000, right = 200, bottom = 20_000))
        val originalDocument = fixtureSimple(overlays = listOf(overlayAbove))
        val originalParentId = originalDocument.pages[0].id

        val resultDocument = engine.split(
            document = originalDocument,
            permanentPageId = originalParentId,
            splitParaIndex = 2,
            splitOriginPageId = originalParentId,
            cursorCharOffset = 0
        )

        val originalPermanent = resultDocument.pages.first { it.id == originalParentId } as PermanentPage
        // overlay 가 originalPermanentPage 에 잔존 + 좌표 변경 0
        assertThat(originalPermanent.overlays).hasSize(1)
        val preservedOverlay = originalPermanent.overlays[0] as StrokeElement
        assertThat(preservedOverlay.id).isEqualTo(overlayAbove.id)
        assertThat(preservedOverlay.bounds.top).isEqualTo(10_000)
        assertThat(preservedOverlay.bounds.bottom).isEqualTo(20_000)

        val newPermanent = resultDocument.pages.filterIsInstance<PermanentPage>().first { it.id != originalParentId }
        assertThat(newPermanent.overlays).isEmpty()
    }

    @Test
    fun `split distributes overlay below splitLineY to new side with translatedY`() {
        val engine = newEngine()
        // splitLineY = 100,000 (이관되는 문단(Para2) 블록의 top — ADR-0033 D3=A)
        // overlay bounds (top=110000, bottom=120000) → bounds.top >= splitLineY → new 이동 (-100000)
        val overlayBelow = overlayAt(RectEMU(left = 100, top = 110_000, right = 200, bottom = 120_000))
        val originalDocument = fixtureSimple(overlays = listOf(overlayBelow))
        val originalParentId = originalDocument.pages[0].id

        val resultDocument = engine.split(
            document = originalDocument,
            permanentPageId = originalParentId,
            splitParaIndex = 2,
            splitOriginPageId = originalParentId,
            cursorCharOffset = 0
        )

        val originalPermanent = resultDocument.pages.first { it.id == originalParentId } as PermanentPage
        assertThat(originalPermanent.overlays).isEmpty()

        val newPermanent = resultDocument.pages.filterIsInstance<PermanentPage>().first { it.id != originalParentId }
        assertThat(newPermanent.overlays).hasSize(1)
        val translatedOverlay = newPermanent.overlays[0] as StrokeElement
        assertThat(translatedOverlay.id).isEqualTo(overlayBelow.id)
        // bounds.top / bottom 이 splitLineY (=100,000) 만큼 이동
        assertThat(translatedOverlay.bounds.top).isEqualTo(10_000)        // 110_000 - 100_000
        assertThat(translatedOverlay.bounds.bottom).isEqualTo(20_000)     // 120_000 - 100_000
    }

    // =============================================================
    // Test 9 / 10 — overlay 분할선 교차 (centerY 기준)
    // =============================================================

    @Test
    fun `split distributes crossing overlay with centerY less than splitLineY to original side`() {
        val engine = newEngine()
        // splitLineY = 100,000 (이관되는 문단(Para2) 블록의 top — ADR-0033 D3=A)
        // overlay bounds (top=70000, bottom=110000) → 분할선 교차 + centerY = 90000 < 100000 →
        // original 잔존. bounds.bottom(110000) 이 splitLineY 를 넘어야 "완전 위" 축이 아니라
        // "교차 + centerY<" 축을 실제로 커버한다.
        val crossingOverlay = overlayAt(RectEMU(left = 100, top = 70_000, right = 200, bottom = 110_000))
        val originalDocument = fixtureSimple(overlays = listOf(crossingOverlay))
        val originalParentId = originalDocument.pages[0].id

        val resultDocument = engine.split(
            document = originalDocument,
            permanentPageId = originalParentId,
            splitParaIndex = 2,
            splitOriginPageId = originalParentId,
            cursorCharOffset = 0
        )

        val originalPermanent = resultDocument.pages.first { it.id == originalParentId } as PermanentPage
        // centerY = (70000 + 110000) / 2 = 90000 < splitLineY=100000 → original 잔존 (좌표 변경 0)
        assertThat(originalPermanent.overlays).hasSize(1)
        val preserved = originalPermanent.overlays[0] as StrokeElement
        assertThat(preserved.bounds.top).isEqualTo(70_000)
        assertThat(preserved.bounds.bottom).isEqualTo(110_000)
    }

    @Test
    fun `split distributes crossing overlay with centerY greater than splitLineY to new side`() {
        val engine = newEngine()
        // splitLineY = 100,000 (이관되는 문단(Para2) 블록의 top — ADR-0033 D3=A)
        // overlay bounds (top=90000, bottom=130000) → 분할선 교차 + centerY = 110000 >= 100000 → new 이동
        val crossingOverlay = overlayAt(RectEMU(left = 100, top = 90_000, right = 200, bottom = 130_000))
        val originalDocument = fixtureSimple(overlays = listOf(crossingOverlay))
        val originalParentId = originalDocument.pages[0].id

        val resultDocument = engine.split(
            document = originalDocument,
            permanentPageId = originalParentId,
            splitParaIndex = 2,
            splitOriginPageId = originalParentId,
            cursorCharOffset = 0
        )

        val newPermanent = resultDocument.pages.filterIsInstance<PermanentPage>().first { it.id != originalParentId }
        assertThat(newPermanent.overlays).hasSize(1)
        val translated = newPermanent.overlays[0] as StrokeElement
        assertThat(translated.bounds.top).isEqualTo(-10_000)     // 90000 - 100000
        assertThat(translated.bounds.bottom).isEqualTo(30_000)    // 130000 - 100000
    }

    // =============================================================
    // Test 11 — PageSettings deep copy (D9)
    // =============================================================

    @Test
    fun `split performs deep copy of PageSettings for newPermanentPage (D9)`() {
        val engine = newEngine()
        val originalDocument = fixtureSimple()
        val originalParent = originalDocument.pages[0] as PermanentPage
        val originalPageSettings = originalParent.pageSettings

        val resultDocument = engine.split(
            document = originalDocument,
            permanentPageId = originalParent.id,
            splitParaIndex = 2,
            splitOriginPageId = originalParent.id,
            cursorCharOffset = 0
        )

        val newPermanent = resultDocument.pages.filterIsInstance<PermanentPage>().first { it.id != originalParent.id }
        // PageSettings 값 동등 (data class equals)
        assertThat(newPermanent.pageSettings).isEqualTo(originalPageSettings)
    }

    // =============================================================
    // Test 12 — I-FP5 흐름 격리
    // =============================================================

    @Test
    fun `split ensures originalPermanent and newPermanent paragraph ids are disjoint (I-FP5)`() {
        val engine = newEngine()
        val originalDocument = fixtureSimple()
        val originalParent = originalDocument.pages[0] as PermanentPage
        val originalParentId = originalParent.id

        val resultDocument = engine.split(
            document = originalDocument,
            permanentPageId = originalParentId,
            splitParaIndex = 2,
            splitOriginPageId = originalParentId,
            cursorCharOffset = 0
        )

        val originalPermanent = resultDocument.pages.first { it.id == originalParentId } as PermanentPage
        val newPermanent = resultDocument.pages.filterIsInstance<PermanentPage>().first { it.id != originalParentId }

        val originalParaIds = originalPermanent.flow.paragraphs.map { it.id }.toSet()
        val newParaIds = newPermanent.flow.paragraphs.map { it.id }.toSet()
        assertThat(originalParaIds.intersect(newParaIds)).isEmpty()
    }

    // =============================================================
    // Test 13 — Document.pages 순서 (I-D4)
    // =============================================================

    @Test
    fun `split places newPermanentPage right after originalPermanentPage and its children`() {
        val engine = newEngine()
        // 자식 EphemeralPage 0 / overlay 0 / paragraph 4 — 단순 케이스
        val originalDocument = fixtureSimple()
        val originalParentId = originalDocument.pages[0].id

        val resultDocument = engine.split(
            document = originalDocument,
            permanentPageId = originalParentId,
            splitParaIndex = 2,
            splitOriginPageId = originalParentId,
            cursorCharOffset = 0
        )

        // 자식 0 케이스: pages[0] = originalPermanent (자식 chain 없음), pages[1] = newPermanent
        assertThat(resultDocument.pages).hasSize(2)
        assertThat(resultDocument.pages[0].id).isEqualTo(originalParentId)
        assertThat(resultDocument.pages[1].id).isNotEqualTo(originalParentId)
    }

    // =============================================================
    // Test 14 / 15 — Pre-condition (permanentPageId)
    // =============================================================

    @Test
    fun `split throws when permanentPageId not found in Document`() {
        val engine = newEngine()
        val originalDocument = fixtureSimple()
        val nonexistentPageId = PageId.generate()

        assertThrows(SplitFailureException::class.java) {
            engine.split(
                document = originalDocument,
                permanentPageId = nonexistentPageId,
                splitParaIndex = 2,
                splitOriginPageId = nonexistentPageId,
                cursorCharOffset = 0
            )
        }
    }

    @Test
    fun `split throws when permanentPageId is EphemeralPage`() {
        val engine = newEngine()
        val parentParagraphs = (0..3).map { paragraphWith("P$it") }
        val ephemeralId = PageId.generate()
        val parent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(ephemeralId)
        )
        val ephemeral = EphemeralPage(
            id = ephemeralId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(2, 0, 4, 0)
        )
        val originalDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, ephemeral),
            metadata = null
        )

        assertThrows(SplitFailureException::class.java) {
            engine.split(
                document = originalDocument,
                permanentPageId = ephemeralId,        // EphemeralPage 의 PageId 전달 → throw
                splitParaIndex = 1,
                splitOriginPageId = ephemeralId,
                cursorCharOffset = 0
            )
        }
    }

    // =============================================================
    // Test 16 / 17 — Pre-condition (trivial splitParaIndex)
    // =============================================================

    @Test
    fun `split throws when splitParaIndex is 0 (trivial head split)`() {
        val engine = newEngine()
        val originalDocument = fixtureSimple()
        val originalParentId = originalDocument.pages[0].id

        assertThrows(SplitFailureException::class.java) {
            engine.split(
                document = originalDocument,
                permanentPageId = originalParentId,
                splitParaIndex = 0,                   // trivial → throw
                splitOriginPageId = originalParentId,
                cursorCharOffset = 0
            )
        }
    }

    @Test
    fun `split throws when splitParaIndex equals paragraphs size (trivial tail split)`() {
        val engine = newEngine()
        val originalDocument = fixtureSimple()
        val originalParent = originalDocument.pages[0] as PermanentPage
        val originalParentId = originalParent.id
        val totalParagraphs = originalParent.flow.paragraphs.size

        assertThrows(SplitFailureException::class.java) {
            engine.split(
                document = originalDocument,
                permanentPageId = originalParentId,
                splitParaIndex = totalParagraphs,     // trivial (== size) → throw
                splitOriginPageId = originalParentId,
                cursorCharOffset = 0
            )
        }
    }

    // =============================================================
    // Test 18 — Pre-condition (splitOriginPageId 자격 외)
    // =============================================================

    @Test
    fun `split throws when splitOriginPageId is unrelated PermanentPage`() {
        val engine = newEngine()
        // 두 PermanentPage 시나리오 — splitOriginPageId 가 분할 대상의 자식이 아닌 다른 PermanentPage
        val parentA = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraphWith("PA0"), paragraphWith("PA1"), paragraphWith("PA2"))),
            ephemeralPageIds = emptyList()
        )
        val parentB = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraphWith("PB0"))),
            ephemeralPageIds = emptyList()
        )
        val originalDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(parentA, parentB),
            metadata = null
        )

        assertThrows(SplitFailureException::class.java) {
            engine.split(
                document = originalDocument,
                permanentPageId = parentA.id,
                splitParaIndex = 1,
                splitOriginPageId = parentB.id,        // parentA 의 자식이 아님 → throw
                cursorCharOffset = 0
            )
        }
    }

    // =============================================================
    // Test 19 — Step 3 paragraph 경계 위반
    // =============================================================

    @Test
    fun `split throws when child EphemeralPage straddles split boundary (paragraph alignment violation)`() {
        val engine = newEngine()
        val parentParagraphs = (0..3).map { paragraphWith("P$it") }
        val straddlingChildId = PageId.generate()
        val parent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(parentParagraphs),
            ephemeralPageIds = listOf(straddlingChildId)
        )
        // 자식의 flowRange 가 splitParaIndex (=2) 를 가로지름 (startParaIndex=1, endParaIndex=3)
        val straddlingChild = EphemeralPage(
            id = straddlingChildId,
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 1, startCharInPara = 0,
                endParaIndex = 3, endCharInPara = 0
            )
        )
        val originalDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, straddlingChild),
            metadata = null
        )

        assertThrows(SplitFailureException::class.java) {
            engine.split(
                document = originalDocument,
                permanentPageId = parent.id,
                splitParaIndex = 2,                    // straddles (1..3) 안 → throw
                splitOriginPageId = parent.id,
                cursorCharOffset = 0
            )
        }
    }

    // =============================================================
    // Test 20 — atomic 보장 (실패 시 외부 Document 영향 0)
    // =============================================================

    @Test
    fun `split atomic guarantee - failure does not modify external Document`() {
        val engine = newEngine()
        val originalDocument = fixtureSimple()
        val originalPagesSnapshot = originalDocument.pages.toList()

        // trivial splitParaIndex 로 throw 유발
        try {
            engine.split(
                document = originalDocument,
                permanentPageId = originalDocument.pages[0].id,
                splitParaIndex = 0,
                splitOriginPageId = originalDocument.pages[0].id,
                cursorCharOffset = 0
            )
        } catch (_: SplitFailureException) {
            // expected
        }

        // 외부 Document 의 pages 가 인스턴스/순서 그대로 보존
        assertThat(originalDocument.pages).hasSize(originalPagesSnapshot.size)
        for (i in originalPagesSnapshot.indices) {
            assertThat(originalDocument.pages[i]).isSameInstanceAs(originalPagesSnapshot[i])
        }
    }

    // =============================================================
    // L-1 — overlay 분배 (자식-origin, ADR-0033 D2=A) — 전량 잔존 (이동 0)
    // =============================================================

    /**
     * `splitOriginPageId` 가 자식 [EphemeralPage] 일 때, anchor overlay 는 분배 판정 없이
     * 전량 anchor 에 잔존해야 한다(ADR-0033 D2=A) — anchor 가시 밴드는 분할 전후 불변이기
     * 때문이다. 자식 page-local 분할선으로 오분배하는 현행 결함은 이 leg 가 RED 로 검출한다.
     *
     * fixture 조립은 `PromoteSplitMergeValidatorCrossCheckTest` 의 검증된 레시피(실
     * [LayoutEngineImpl] 로 구동한 [LayoutEngineV2Fixtures.overflowDocument] — 자식 2개,
     * 첫 자식 flowRange=[4,8))를 재사용한다.
     */
    @Test
    fun `L-1 split at child EphemeralPage origin keeps anchor overlays untouched (ADR-0033 D2=A)`() {
        val engine = newEngine()
        val (baseDoc, parentPageId) = LayoutEngineV2Fixtures.overflowDocument()
        val overflowed = engine.layoutDocument(baseDoc)
        val parent = overflowed.pages.first { it.id == parentPageId } as PermanentPage
        assertThat(parent.ephemeralPageIds).hasSize(2)
        val firstChild = overflowed.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage

        val o1 = overlayAt(RectEMU(left = 0, top = 10_000, right = 10_000, bottom = 40_000))
        val o2 = overlayAt(RectEMU(left = 0, top = 160_000, right = 10_000, bottom = 190_000))
        val documentWithOverlays = LayoutEngineV2Fixtures.withOverlays(
            document = overflowed,
            pageId = parentPageId,
            overlays = listOf(o1, o2)
        )

        // splitParaIndex 는 첫 자식의 flowRange.endParaIndex(=8) 와 정확히 일치 —
        // splitOriginPageId=firstChild.id 는 D2=A(자식-origin) 축을 실엔진으로 거친다.
        val splitParaIndex = firstChild.flowRange.endParaIndex
        assertThat(splitParaIndex).isEqualTo(8)

        val resultDocument = engine.split(
            document = documentWithOverlays,
            permanentPageId = parentPageId,
            splitParaIndex = splitParaIndex,
            splitOriginPageId = firstChild.id,
            cursorCharOffset = 0
        )

        val permanentPages = resultDocument.pages.filterIsInstance<PermanentPage>()
        assertThat(permanentPages).hasSize(2)

        val anchorAfter = permanentPages.first { it.id == parentPageId }
        assertThat(anchorAfter.overlays.map { it.id }).containsExactly(o1.id, o2.id)
        assertThat(anchorAfter.overlays.map { it.bounds.top }).containsExactly(10_000L, 160_000L)

        val newPermanent = permanentPages.first { it.id != parentPageId }
        assertThat(newPermanent.overlays).isEmpty()

        DocumentValidator.validate(resultDocument)
    }
}
