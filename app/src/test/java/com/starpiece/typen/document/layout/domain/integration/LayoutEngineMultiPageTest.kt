package com.starpiece.typen.document.layout.domain.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * LayoutEngine multi-page 통합 시나리오 #2.
 *
 * # 시나리오
 *
 * 여러 paragraph + EphemeralPage 자동 생성 + Reflow + Auto-Disposal 통합 시나리오.
 *
 * 단계:
 * 1. 다수 paragraph (10개) 의 PermanentPage 생성 — 자체 EphemeralPage chain 자동 생성
 * 2. paragraph 일부 invalidate + Reflow — 자식 chain 갱신
 * 3. paragraph 모두 삭제 (시뮬레이션 — 빈 paragraph 만 남음) → Auto-Disposal 트리거
 *
 * # 검증 항목
 *
 * - layoutDocument: 다수 paragraph 의 자식 chain 정확 생성 (cascading)
 * - applyTextFlowChange: changedPermanentPageIds 의 reflow 정확
 * - I-D4 (등장 순서) / I-PP4 (인접 결합) / I-EP1 (overlays empty) / I-EP2 (pageSettings 사본)
 *
 * # 본 영역 외
 *
 * - Cache 통합 시나리오 — [LayoutEngineCacheIntegrationTest]
 * - 단일 PermanentPage end-to-end — [LayoutEngineEndToEndTest]
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class LayoutEngineMultiPageTest {

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    @Test
    fun `multi-page scenario — 10 paragraphs cascade into PermanentPage and EphemeralPage chain`() {
        val engine = newEngine()
        // 10 paragraph, page height = 100,000 EMU (2 fit per page) → P (2) + E1 (2) + E2 (2) + E3 (2) + E4 (2) = 5 페이지
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..10).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)

        assertThat(result.pages).hasSize(5)
        // 첫 페이지 PermanentPage, 나머지 4 페이지 EphemeralPage
        assertThat(result.pages[0]).isInstanceOf(PermanentPage::class.java)
        for (i in 1..4) {
            assertThat(result.pages[i]).isInstanceOf(EphemeralPage::class.java)
        }
        // I-D4: ephemeralPageIds 순서 == Document.pages 안 EphemeralPage 등장 순서
        val perm = result.pages[0] as PermanentPage
        val ephemeralPageIdsInDocOrder = result.pages.drop(1).filterIsInstance<EphemeralPage>().map { it.id }
        assertThat(ephemeralPageIdsInDocOrder).isEqualTo(perm.ephemeralPageIds)
    }

    @Test
    fun `multi-page scenario — Reflow on changed PermanentPage updates child chain`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..6).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        // 1차: layoutDocument
        val firstResult = engine.layoutDocument(doc)
        val perm1 = firstResult.pages[0] as PermanentPage
        val children1Count = perm1.ephemeralPageIds.size

        // 2차: applyTextFlowChange (전체 paragraph invalidate + 동일 entity 위에서 reflow)
        val secondResult = engine.applyTextFlowChange(
            document = firstResult,
            changedPermanentPageIds = setOf(page.id),
            invalidatedParagraphIds = perm1.flow.paragraphs.map { it.id }.toSet()
        )

        // 동일 paragraph 구성이므로 결과 자식 chain 도 동일 size
        val perm2 = secondResult.pages.first { it.id == page.id } as PermanentPage
        assertThat(perm2.ephemeralPageIds).hasSize(children1Count)
    }

    @Test
    fun `multi-page scenario — adjacent EphemeralPage flowRanges are contiguous`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..8).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)
        val children = result.pages.filterIsInstance<EphemeralPage>()

        // I-PP4: 인접 결합 — prev.endChar == next.startChar
        for (i in 0 until children.size - 1) {
            val prev = children[i].flowRange
            val next = children[i + 1].flowRange
            assertThat(next.startParaIndex).isEqualTo(prev.endParaIndex)
            assertThat(next.startCharInPara).isEqualTo(prev.endCharInPara)
        }
    }

    @Test
    fun `multi-page scenario — all EphemeralPage children have empty overlays (I-EP1)`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..6).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)
        val children = result.pages.filterIsInstance<EphemeralPage>()

        for (child in children) {
            assertThat(child.overlays).isEmpty()
        }
    }

    @Test
    fun `multi-page scenario — all EphemeralPage children inherit parent pageSettings (I-EP2)`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..6).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)
        val children = result.pages.filterIsInstance<EphemeralPage>()

        for (child in children) {
            assertThat(child.pageSettings.pageSize.widthEmu).isEqualTo(settings.pageSize.widthEmu)
            assertThat(child.pageSettings.pageSize.heightEmu).isEqualTo(settings.pageSize.heightEmu)
            assertThat(child.pageSettings.margins).isEqualTo(settings.margins)
        }
    }

    @Test
    fun `multi-page scenario — multiple PermanentPages each with own children`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val pageA = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..4).map { LayoutEngineV2Fixtures.paragraph(text = "A$it") }
        )
        val pageB = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..6).map { LayoutEngineV2Fixtures.paragraph(text = "B$it") }
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(pageA, pageB))

        val result = engine.layoutDocument(doc)

        // 두 PermanentPage 모두 보존 + 각자 자식 chain 보유
        val resultA = result.pages.first { it.id == pageA.id } as PermanentPage
        val resultB = result.pages.first { it.id == pageB.id } as PermanentPage
        // pageA: 4 paragraph / 2 fit = P + 1 child
        assertThat(resultA.ephemeralPageIds).hasSize(1)
        // pageB: 6 paragraph / 2 fit = P + 2 child
        assertThat(resultB.ephemeralPageIds).hasSize(2)
    }
}
