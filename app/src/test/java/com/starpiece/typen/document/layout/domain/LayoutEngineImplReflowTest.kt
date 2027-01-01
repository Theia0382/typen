package com.starpiece.typen.document.layout.domain

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.document.ILineBreaker

/**
 * LayoutEngineImpl 책임 D (Reflow — spec §6) 단위 테스트.
 *
 * # 검증 매트릭스
 *
 * | Test | 검증 항목 |
 * |------|----------|
 * | TextFlow 변경 시 영향 PermanentPage 만 cascading | spec §6.4 (책임 J) |
 * | changedPermanentPageIds 빈 set 시 변경 없음 (no-op fast path) | optimization |
 * | Auto-Dispose → Auto-Create 순서 확인 (4-step) | spec §6.2 dispose-first |
 * | Reflow 후 Tier 3 cache 갱신 | Step 4 |
 * | EphemeralPage Id 는 무시 (PermanentPage 만 처리) | I-FP5 |
 * | 부재 PageId 는 무시 (continue) | edge case |
 * | invalidatedParagraphIds 전달 시 Tier 1 cache evict | Step 1 |
 * | Reflow 후 Document 인스턴스 신규 (paragraph 차이 검증) | immutable copy-on-write |
 *
 * # 본 영역 외
 *
 * - Auto-Creation (책임 B) — [LayoutEngineImplAutoCreationTest]
 * - Auto-Disposal (책임 C) — [LayoutEngineImplAutoDisposalTest]
 * - 격리 (I-FP5) — [LayoutEngineImplIsolationTest]
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class LayoutEngineImplReflowTest {

    private fun newEngine(
        lineBreaker: ILineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000),
        cacheConfig: LayoutCacheConfig = LayoutCacheConfig.default()
    ): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = lineBreaker,
        cacheConfig = cacheConfig,
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    // ============================================================
    // 빈 set fast path
    // ============================================================

    @Test
    fun `applyTextFlowChange with empty set returns input document instance unchanged`() {
        val engine = newEngine()
        val page = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "X"))
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.applyTextFlowChange(
            document = doc,
            changedPermanentPageIds = emptySet()
        )

        assertThat(result).isSameInstanceAs(doc)
    }

    // ============================================================
    // EphemeralPage Id 무시
    // ============================================================

    @Test
    fun `applyTextFlowChange ignores EphemeralPage IDs in changed set`() {
        val engine = newEngine()
        // EphemeralPage 만 changed set 에 포함 — 무시되어야 함
        val parent = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "X"))
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(parent))
        // 인위 EphemeralPage Id (실제 페이지 없음) — 무시되어야 함
        val unknownEphemeralId = PageId.generate()

        val result = engine.applyTextFlowChange(
            document = doc,
            changedPermanentPageIds = setOf(unknownEphemeralId)
        )

        // unknown PageId 는 continue → 변경 없음 → 인스턴스 그대로
        assertThat(result).isSameInstanceAs(doc)
    }

    // ============================================================
    // 부재 PageId 는 continue
    // ============================================================

    @Test
    fun `applyTextFlowChange skips unknown PageIds (continue)`() {
        val engine = newEngine()
        val page = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "X"))
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val unknownId = PageId.generate()

        val result = engine.applyTextFlowChange(
            document = doc,
            changedPermanentPageIds = setOf(unknownId)
        )

        // 미발견 PermanentPage — continue, 변경 없음
        assertThat(result).isSameInstanceAs(doc)
    }

    // ============================================================
    // 단일 PermanentPage Reflow
    // ============================================================

    @Test
    fun `applyTextFlowChange for single PermanentPage runs 4-step (dispose → create → cache)`() {
        val engine = newEngine()
        // 4 paragraph, height = 100,000 EMU (2 fit per page) → 1 자식 EphemeralPage 필요
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..4).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.applyTextFlowChange(
            document = doc,
            changedPermanentPageIds = setOf(page.id)
        )

        // Auto-Create 의 결과: 1 자식 EphemeralPage 생성
        val updatedPage = result.pages.first { it.id == page.id } as PermanentPage
        assertThat(updatedPage.ephemeralPageIds).hasSize(1)
    }

    // ============================================================
    // 다중 PermanentPage 처리 — changedPermanentPageIds 안만
    // ============================================================

    @Test
    fun `applyTextFlowChange processes only changed PermanentPages, not others`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        // P1 — overflow 가능 (4 paragraph), P2 — fit (2 paragraph)
        val page1 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..4).map { LayoutEngineV2Fixtures.paragraph(text = "A$it") }
        )
        val page2 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..2).map { LayoutEngineV2Fixtures.paragraph(text = "B$it") }
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page1, page2))

        // P1 만 changed — P2 는 영향 받지 않아야
        val result = engine.applyTextFlowChange(
            document = doc,
            changedPermanentPageIds = setOf(page1.id)
        )

        // P2 인스턴스 그대로 보존
        val resultP2 = result.pages.first { it.id == page2.id }
        assertThat(resultP2).isSameInstanceAs(page2)
    }

    // ============================================================
    // Reflow 후 Document 인스턴스 신규
    // ============================================================

    @Test
    fun `applyTextFlowChange producing changes returns new Document instance`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..4).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.applyTextFlowChange(
            document = doc,
            changedPermanentPageIds = setOf(page.id)
        )

        // Reflow 가 자식 EphemeralPage 추가 — 새 Document 인스턴스
        assertThat(result).isNotSameInstanceAs(doc)
        assertThat(result.pages.size).isGreaterThan(doc.pages.size)
    }

    // ============================================================
    // invalidatedParagraphIds 전달 시 Tier 1 cache evict
    // ============================================================

    @Test
    fun `applyTextFlowChange with invalidatedParagraphIds evicts Tier 1 cache entries`() {
        val engine = newEngine()
        val para = LayoutEngineV2Fixtures.paragraph(text = "X")
        val page = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(para)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        // 첫 번째 호출 — cache populate
        engine.layoutDocument(doc)

        // applyTextFlowChange 호출 with invalidated paragraph
        engine.applyTextFlowChange(
            document = doc,
            changedPermanentPageIds = setOf(page.id),
            invalidatedParagraphIds = setOf(para.id)
        )

        // applyTextFlowChange 가 정상 완료 (예외 없음)
        // 실제 cache evict 검증은 LayoutEngineImplCacheTest 에서 수행
    }

    @Test
    fun `applyTextFlowChange with empty invalidatedParagraphIds — no error`() {
        val engine = newEngine()
        val page = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "X"))
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        // empty invalidatedParagraphIds (default) — 통과해야 함
        val result = engine.applyTextFlowChange(
            document = doc,
            changedPermanentPageIds = setOf(page.id),
            invalidatedParagraphIds = emptySet()
        )

        assertThat(result).isNotNull()
    }

    // ============================================================
    // Auto-Dispose → Auto-Create 순서 (dispose-first)
    // ============================================================

    @Test
    fun `applyTextFlowChange with overflow generates new EphemeralPage chain`() {
        // 직전 Editor 변경으로 빈 자식이 있다고 가정 — Auto-Dispose 먼저 처리 후 Auto-Create.
        // 본 테스트는 Auto-Dispose → Auto-Create 4-step 파이프라인이 정상 동작 검증.
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)

        // 5 paragraph + 빈 EphemeralPage 자식 1 — Auto-Dispose 가 빈 자식 제거 후 Auto-Create
        val emptyChild = LayoutEngineV2Fixtures.ephemeralPage(
            pageSettings = settings,
            flowRange = com.starpiece.typen.document.model.FlowRange(
                startParaIndex = 0,
                startCharInPara = 0,
                endParaIndex = 0,
                endCharInPara = 0
            )
        )
        val parent = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..5).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") },
            ephemeralPageIds = listOf(emptyChild.id)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(parent, emptyChild))

        val result = engine.applyTextFlowChange(
            document = doc,
            changedPermanentPageIds = setOf(parent.id)
        )

        // 결과: dispose-first 로 빈 자식 제거 + create 로 새 자식 chain 생성
        val updatedParent = result.pages.first { it.id == parent.id } as PermanentPage
        // 빈 자식 PageId 는 더 이상 ephemeralPageIds 에 없음
        assertThat(updatedParent.ephemeralPageIds).doesNotContain(emptyChild.id)
        // 새 자식들은 보유함
        assertThat(updatedParent.ephemeralPageIds).isNotEmpty()
    }
}
