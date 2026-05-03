package com.starpiece.docunote.domain.editor.fixtures

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.document.model.ParagraphId as ParagraphIdAlias
import com.starpiece.docunote.domain.layout.exception.MergeFailureException
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.exception.SplitFailureException
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.PageBoundaryMetric
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.domain.layout.model.TextHitResult

/**
 * DOCUNOTE-155 Stage 3 — EditorEngineImpl 단위 테스트 표준 fixture (UDQ-5 권장 A — 별도 파일).
 *
 * # 책임
 *
 * - EditorEngineImpl 단위 테스트 (`EditorEngineImplInsertDeleteTest` 등) 전용 fixture.
 * - Mock [LayoutEngine] 제공 — `applyTextFlowChange` 가 입력 Document 를 그대로 반환 (reflow
 *   영향 0 시나리오 단순화).
 * - Document fixture builder 제공 — PermanentPage 1 개 / 2 개 + paragraph N 개 / Run 분할
 *   다양한 초기 상태.
 *
 * # 책임 분리 (PromotionFixtures sibling)
 *
 * - `domain/layout/fixtures/PromotionFixtures.kt` (DOCUNOTE-153) — 격상 시나리오 영역.
 * - 본 fixture — Editor 의 Insert / Delete / Backspace / Format 시나리오 영역.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock 도 동일.
 */
internal object EditorEngineFixtures {

    // =============================================================
    // PageSettings — 단순 시나리오 전용 (reflow 시뮬레이션 무관 — Mock LayoutEngine 사용).
    // =============================================================

    /**
     * 단위 테스트 전용 default PageSettings — A4 + default margins.
     *
     * 본 fixture 의 단위 테스트는 Mock LayoutEngine 을 사용하므로 PageSettings 의 실 layout
     * 영향은 없습니다 (reflow / EphemeralPage 자동 생성·소멸 시뮬레이션 0).
     */
    fun defaultPageSettings(): PageSettings = PageSettings()

    // =============================================================
    // Document builder — 단일 PermanentPage / 2 PermanentPage 시나리오.
    // =============================================================

    /**
     * 단일 PermanentPage + 단일 paragraph + 단일 Run 의 단순 Document 생성.
     *
     * @param paragraphText 초기 paragraph 의 단일 Run 텍스트.
     */
    fun singleParagraphDocument(paragraphText: String): DocumentBuilderResult {
        val pageId = PageId.generate()
        val paragraphId = ParagraphId.generate()
        val runId = RunId.generate()

        val paragraph = Paragraph(
            id = paragraphId,
            format = ParagraphFormat(),
            runs = listOf(
                Run(id = runId, text = paragraphText, format = TextFormat())
            )
        )
        val permanentPage = PermanentPage(
            id = pageId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(permanentPage),
            metadata = null
        )
        return DocumentBuilderResult(
            document = document,
            permanentPageIds = listOf(pageId),
            paragraphIds = listOf(paragraphId),
            runIds = listOf(runId)
        )
    }

    /**
     * 단일 PermanentPage + N 개 paragraph (각 1 Run) Document.
     */
    fun singlePagePhraseDocument(paragraphTexts: List<String>): DocumentBuilderResult {
        val pageId = PageId.generate()
        val paragraphIds = paragraphTexts.map { ParagraphId.generate() }
        val runIds = paragraphTexts.map { RunId.generate() }

        val paragraphs = paragraphTexts.mapIndexed { index, text ->
            Paragraph(
                id = paragraphIds[index],
                format = ParagraphFormat(),
                runs = listOf(
                    Run(id = runIds[index], text = text, format = TextFormat())
                )
            )
        }
        val permanentPage = PermanentPage(
            id = pageId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = paragraphs),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(permanentPage),
            metadata = null
        )
        return DocumentBuilderResult(
            document = document,
            permanentPageIds = listOf(pageId),
            paragraphIds = paragraphIds,
            runIds = runIds
        )
    }

    /**
     * 단일 paragraph + 다중 Run (각 Run 의 text / format 명시) Document.
     */
    fun singleParagraphMultiRunDocument(runs: List<Pair<String, TextFormat>>): DocumentBuilderResult {
        val pageId = PageId.generate()
        val paragraphId = ParagraphId.generate()
        val runIds = runs.map { RunId.generate() }

        val runEntities = runs.mapIndexed { index, pair ->
            Run(id = runIds[index], text = pair.first, format = pair.second)
        }
        val paragraph = Paragraph(
            id = paragraphId,
            format = ParagraphFormat(),
            runs = runEntities
        )
        val permanentPage = PermanentPage(
            id = pageId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(permanentPage),
            metadata = null
        )
        return DocumentBuilderResult(
            document = document,
            permanentPageIds = listOf(pageId),
            paragraphIds = listOf(paragraphId),
            runIds = runIds
        )
    }

    /**
     * 2 개 PermanentPage 각각 단일 paragraph 1 개 (각 1 Run) — cross-PermanentPage 시나리오용.
     *
     * AC3 핵심 검증: cursor 가 page2 의 첫 paragraph 의 charOffset == 0 일 때 Backspace 가
     * NoOp 인지 검증.
     */
    fun twoPermanentPagesDocument(
        page1ParagraphText: String,
        page2ParagraphText: String
    ): DocumentBuilderResult {
        val page1Id = PageId.generate()
        val page2Id = PageId.generate()
        val paragraph1Id = ParagraphId.generate()
        val paragraph2Id = ParagraphId.generate()
        val run1Id = RunId.generate()
        val run2Id = RunId.generate()

        val paragraph1 = Paragraph(
            id = paragraph1Id,
            format = ParagraphFormat(),
            runs = listOf(Run(id = run1Id, text = page1ParagraphText, format = TextFormat()))
        )
        val paragraph2 = Paragraph(
            id = paragraph2Id,
            format = ParagraphFormat(),
            runs = listOf(Run(id = run2Id, text = page2ParagraphText, format = TextFormat()))
        )
        val page1 = PermanentPage(
            id = page1Id,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph1)),
            ephemeralPageIds = emptyList()
        )
        val page2 = PermanentPage(
            id = page2Id,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph2)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page1, page2),
            metadata = null
        )
        return DocumentBuilderResult(
            document = document,
            permanentPageIds = listOf(page1Id, page2Id),
            paragraphIds = listOf(paragraph1Id, paragraph2Id),
            runIds = listOf(run1Id, run2Id)
        )
    }

    /**
     * 빈 paragraph (runs 가 비어 있는 paragraph) 단일 PermanentPage Document.
     */
    fun emptyParagraphDocument(): DocumentBuilderResult {
        val pageId = PageId.generate()
        val paragraphId = ParagraphId.generate()

        val paragraph = Paragraph(
            id = paragraphId,
            format = ParagraphFormat(),
            runs = emptyList()
        )
        val permanentPage = PermanentPage(
            id = pageId,
            pageSettings = defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(permanentPage),
            metadata = null
        )
        return DocumentBuilderResult(
            document = document,
            permanentPageIds = listOf(pageId),
            paragraphIds = listOf(paragraphId),
            runIds = emptyList()
        )
    }

    /**
     * Cursor / Selection 빌더 helper — fixture 결과의 첫 paragraph 위치에 cursor 생성.
     */
    fun cursorAt(builder: DocumentBuilderResult, paragraphIndex: Int, charOffset: Int): Cursor {
        val pageId = builder.permanentPageIds.first()
        return Cursor(
            pageId = pageId,
            paragraphId = builder.paragraphIds[paragraphIndex],
            charOffset = charOffset
        )
    }
}

/**
 * Document fixture builder 결과 — Document 인스턴스 + 식별자 목록.
 *
 * @property document 생성된 [Document] 인스턴스.
 * @property permanentPageIds 생성된 PermanentPage 의 [PageId] 목록 (등장 순서).
 * @property paragraphIds 생성된 paragraph 의 [ParagraphId] 목록 (등장 순서, 모든 PermanentPage
 *                       의 paragraph 합산).
 * @property runIds 생성된 Run 의 [RunId] 목록 (등장 순서, 모든 paragraph 의 Run 합산).
 */
internal data class DocumentBuilderResult(
    val document: Document,
    val permanentPageIds: List<PageId>,
    val paragraphIds: List<ParagraphIdAlias>,
    val runIds: List<RunId>
)

/**
 * Mock [LayoutEngine] — `applyTextFlowChange` 가 입력 Document 를 그대로 반환 (reflow 영향 0).
 *
 * # 단순화 정책
 *
 * EditorEngineImpl 단위 테스트는 Editor 의 mutation 결과 (Document / Cursor / Selection /
 * outcome) 만 검증하므로, LayoutEngine 의 reflow / EphemeralPage 자동 생성·소멸은 시뮬레이션
 * 하지 않습니다. 본 mock 은 모든 호출을 입력 그대로 통과시키며, 호출 횟수 / 인자만 기록하여
 * 테스트가 verify 할 수 있게 합니다.
 *
 * # 본 영역 외
 *
 * - Auto-Creation / Auto-Disposal / Reflow 시뮬레이션 — DOCUNOTE-152 [LayoutEngineV2Fixtures]
 * - 격상 시뮬레이션 — DOCUNOTE-153 [com.starpiece.docunote.domain.layout.fixtures.PromotionFixtures]
 * - Split / Merge 시뮬레이션 — DOCUNOTE-154 [com.starpiece.docunote.domain.layout.fixtures.SplitMergeFixtures]
 */
internal class StubLayoutEngine : LayoutEngine {

    /**
     * `applyTextFlowChange` 호출 기록 — 단위 테스트가 verify 시 사용.
     */
    val applyTextFlowChangeCalls: MutableList<ApplyTextFlowChangeCall> = mutableListOf()

    /**
     * `applyTextFlowChange` 한 번의 호출 정보.
     *
     * @property changedPermanentPageIds 호출 시점의 changedPermanentPageIds 인자.
     * @property invalidatedParagraphIds 호출 시점의 invalidatedParagraphIds 인자.
     */
    data class ApplyTextFlowChangeCall(
        val changedPermanentPageIds: Set<PageId>,
        val invalidatedParagraphIds: Set<ParagraphIdAlias>
    )

    override fun layoutDocument(document: Document): Document = document

    override fun applyTextFlowChange(
        document: Document,
        changedPermanentPageIds: Set<PageId>,
        invalidatedParagraphIds: Set<ParagraphIdAlias>
    ): Document {
        applyTextFlowChangeCalls.add(
            ApplyTextFlowChangeCall(changedPermanentPageIds, invalidatedParagraphIds)
        )
        return document
    }

    override fun computeContentArea(pageSettings: PageSettings): RectEMU {
        // Editor 단위 테스트 영역 외 — 호출 시 즉시 fail (Editor v2 는 호출하지 않음).
        error("StubLayoutEngine.computeContentArea must not be called from EditorEngineImpl tests")
    }

    override fun getLineLayout(
        document: Document,
        paragraphId: ParagraphIdAlias,
        contentWidthEmu: Int
    ): ParagraphLineLayout? {
        error("StubLayoutEngine.getLineLayout must not be called from EditorEngineImpl tests")
    }

    override fun invalidateAllCaches() {
        // Editor 가 cache 무효화를 직접 호출하지는 않으나, no-op 으로 안전 통과.
    }

    // ==================== 본 Stage 외 — Editor 가 호출하지 않음 (호출 시 즉시 fail) ====================

    override fun promote(
        document: Document,
        ephemeralPageId: PageId,
        newOverlay: PageElement
    ): Document {
        throw PromotionFailureException(
            message = "StubLayoutEngine.promote must not be called from EditorEngineImpl Stage 3 tests"
        )
    }

    override fun split(
        document: Document,
        permanentPageId: PageId,
        splitParaIndex: Int,
        splitOriginPageId: PageId,
        cursorCharOffset: Int
    ): Document {
        throw SplitFailureException(
            message = "StubLayoutEngine.split must not be called from EditorEngineImpl Stage 3 tests"
        )
    }

    override fun merge(
        document: Document,
        anchorPermanentPageId: PageId,
        mergedPermanentPageId: PageId
    ): Document {
        throw MergeFailureException(
            message = "StubLayoutEngine.merge must not be called from EditorEngineImpl Stage 3 tests"
        )
    }

    override fun queryCursorPageLocalPosition(
        document: Document,
        pageId: PageId,
        paragraphId: ParagraphIdAlias,
        charOffset: Int
    ): PointEMU? = null

    override fun resolveCaretPosition(
        document: Document,
        paragraphId: ParagraphIdAlias,
        charOffset: Int
    ): CaretPosition? = null

    override fun resolveSelectionBounds(
        document: Document,
        startParagraphId: ParagraphIdAlias,
        startCharOffset: Int,
        endParagraphId: ParagraphIdAlias,
        endCharOffset: Int
    ): List<SelectionFragment> = emptyList()

    override fun hitTestText(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): TextHitResult? = null

    override fun hitTestOverlay(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): PageElement? = null

    // ==================== v1 호환 wrapper — Editor 가 호출하지 않음 ====================

    @Suppress("OVERRIDE_DEPRECATION")
    override fun calculateLayout(document: Document) {
        // no-op (Editor v2 는 호출하지 않음).
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getPages(): List<Page> = emptyList()

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getPageCount(): Int = 0

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getPageForY(y: Int): Page? = null

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getVisiblePages(viewport: RectEMU): List<Page> = emptyList()

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getParagraphBounds(paragraphId: ParagraphIdAlias): RectEMU? = null

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getDocumentHeight(): Int = 0

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getLineLayout(paragraphId: ParagraphIdAlias): ParagraphLineLayout? = null
}
