package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import org.junit.Test

/**
 * LayoutEngineImpl 책임 J (PermanentPage 별 흐름 격리 — I-FP5 — spec v0.3 §6.4) 단위 테스트.
 *
 * # 검증 매트릭스
 *
 * | Test | 검증 항목 |
 * |------|----------|
 * | P1 reflow 가 P2 의 paragraph 인스턴스 영향 X (instance equality) | I-FP5 |
 * | P1 reflow 가 P2 의 boundary metric 캐시 영향 X | I-FP5 + spec §12.4 |
 * | 다른 PermanentPage 의 paragraph.bounds / lineLayout 캐시 영향 X | I-FP5 + spec §12.1 |
 * | P1 reflow 후 P2 의 EphemeralPage 자식 chain 인스턴스 보존 | I-FP5 + replacePermanentPage |
 * | 다중 PermanentPage layout 후 각 자체 boundary metric 독립 산출 | spec §12.3 |
 *
 * # 본 영역 외
 *
 * - Auto-Creation / Auto-Disposal 단독 검증 — 다른 테스트 클래스
 * - 캐시 LRU eviction 단독 검증 — [LayoutEngineImplCacheTest]
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class LayoutEngineImplIsolationTest {

    private fun newEngine(
        cacheConfig: LayoutCacheConfig = LayoutCacheConfig.default()
    ): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000),
        defaultDpi = CoordinateSystem.DEFAULT_DPI,
        cacheConfig = cacheConfig
    )

    // ============================================================
    // P1 reflow 후 P2 인스턴스 보존
    // ============================================================

    @Test
    fun `applyTextFlowChange on P1 preserves P2 PermanentPage instance`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val p1 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..4).map { LayoutEngineV2Fixtures.paragraph(text = "A$it") }
        )
        val p2 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..2).map { LayoutEngineV2Fixtures.paragraph(text = "B$it") }
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(p1, p2))

        val result = engine.applyTextFlowChange(
            document = doc,
            changedPermanentPageIds = setOf(p1.id)
        )

        // P2 인스턴스 그대로 보존 — instance identity 비교
        val resultP2 = result.pages.first { it.id == p2.id }
        assertThat(resultP2).isSameInstanceAs(p2)
    }

    @Test
    fun `applyTextFlowChange on P1 preserves P2 paragraph instances`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val p2Paragraphs = (1..2).map { LayoutEngineV2Fixtures.paragraph(text = "B$it") }
        val p1 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..4).map { LayoutEngineV2Fixtures.paragraph(text = "A$it") }
        )
        val p2 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = p2Paragraphs
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(p1, p2))

        val result = engine.applyTextFlowChange(
            document = doc,
            changedPermanentPageIds = setOf(p1.id)
        )

        // P2 의 paragraph 인스턴스도 동일 (P2 인스턴스 자체가 보존되므로)
        val resultP2 = result.pages.first { it.id == p2.id } as PermanentPage
        for ((index, originalPara) in p2Paragraphs.withIndex()) {
            assertThat(resultP2.flow.paragraphs[index]).isSameInstanceAs(originalPara)
        }
    }

    @Test
    fun `applyTextFlowChange on P1 preserves P2 EphemeralPage chain instances`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val p1 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..4).map { LayoutEngineV2Fixtures.paragraph(text = "A$it") }
        )

        // P2 가 자식 EphemeralPage 보유
        val p2Child = LayoutEngineV2Fixtures.ephemeralPage(
            pageSettings = settings,
            flowRange = com.starpiece.docunote.domain.document.model.FlowRange(
                startParaIndex = 1,
                startCharInPara = 0,
                endParaIndex = 2,
                endCharInPara = 0
            )
        )
        val p2 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..2).map { LayoutEngineV2Fixtures.paragraph(text = "B$it") },
            ephemeralPageIds = listOf(p2Child.id)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(p1, p2, p2Child))

        val result = engine.applyTextFlowChange(
            document = doc,
            changedPermanentPageIds = setOf(p1.id)
        )

        // P2 의 자식 EphemeralPage 인스턴스도 그대로 보존
        val p2ChildResult = result.pages.firstOrNull { it.id == p2Child.id }
        assertThat(p2ChildResult).isSameInstanceAs(p2Child)
    }

    // ============================================================
    // P1 reflow 후 P2 의 boundary metric cache 영향 X
    // ============================================================

    @Test
    fun `applyTextFlowChange on P1 preserves P2 boundary metric cache entry`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val p1 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..4).map { LayoutEngineV2Fixtures.paragraph(text = "A$it") }
        )
        val p2 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..2).map { LayoutEngineV2Fixtures.paragraph(text = "B$it") }
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(p1, p2))

        // 1차: layoutDocument 로 양쪽 모두 cache populate
        engine.layoutDocument(doc)
        val p2MetricBefore = engine.getBoundaryMetric(p2.id)
        assertThat(p2MetricBefore).isNotNull()

        // 2차: P1 만 reflow
        engine.applyTextFlowChange(
            document = doc,
            changedPermanentPageIds = setOf(p1.id)
        )

        // P2 의 boundary metric cache entry 그대로 (값 동일)
        val p2MetricAfter = engine.getBoundaryMetric(p2.id)
        assertThat(p2MetricAfter).isEqualTo(p2MetricBefore)
    }

    // ============================================================
    // P1 reflow 후 P2 의 paragraph lineLayout cache 영향 X
    // ============================================================

    @Test
    fun `applyTextFlowChange on P1 preserves P2 paragraph lineLayout cache`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val p1Para = LayoutEngineV2Fixtures.paragraph(text = "A1")
        val p2Para = LayoutEngineV2Fixtures.paragraph(text = "B1")
        val p1 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(p1Para)
        )
        val p2 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(p2Para)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(p1, p2))

        // 1차: layoutDocument 로 lineLayout cache populate
        engine.layoutDocument(doc)
        val p2LayoutBefore = engine.getLineLayout(doc, p2Para.id, contentWidthEmu = settings.pageSize.widthEmu.toInt())

        // 2차: P1 만 reflow (P1 paragraph 만 invalidate, P2 paragraph 는 invalidate 안 함)
        engine.applyTextFlowChange(
            document = doc,
            changedPermanentPageIds = setOf(p1.id),
            invalidatedParagraphIds = setOf(p1Para.id)
        )

        // P2 의 paragraph lineLayout cache 그대로 (값 동일)
        val p2LayoutAfter = engine.getLineLayout(doc, p2Para.id, contentWidthEmu = settings.pageSize.widthEmu.toInt())
        assertThat(p2LayoutAfter).isEqualTo(p2LayoutBefore)
    }

    // ============================================================
    // 다중 PermanentPage 독립 layout
    // ============================================================

    @Test
    fun `multiple PermanentPages produce independent boundary metrics`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val p1 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..3).map { LayoutEngineV2Fixtures.paragraph(text = "A$it") }
        )
        val p2 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..2).map { LayoutEngineV2Fixtures.paragraph(text = "B$it") }
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(p1, p2))

        engine.layoutDocument(doc)

        val p1Metric = engine.getBoundaryMetric(p1.id)
        val p2Metric = engine.getBoundaryMetric(p2.id)

        // 두 PermanentPage 모두 cache 에 entry 존재 — 서로 독립
        assertThat(p1Metric).isNotNull()
        assertThat(p2Metric).isNotNull()
        assertThat(p1Metric!!.pageId).isEqualTo(p1.id)
        assertThat(p2Metric!!.pageId).isEqualTo(p2.id)
        // paragraphTopOffsets size 는 각자 paragraph 수와 일치
        assertThat(p1Metric.paragraphTopOffsets).hasSize(3)
        assertThat(p2Metric.paragraphTopOffsets).hasSize(2)
    }

    // ============================================================
    // P1 EphemeralPage chain 변경이 P2 영향 0
    // ============================================================

    @Test
    fun `Auto-Creation cascading on P1 does not affect P2 EphemeralPage children`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        // P1 — 4 paragraph 로 cascading 발생
        val p1 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..4).map { LayoutEngineV2Fixtures.paragraph(text = "A$it") }
        )
        // P2 — 자식 EphemeralPage 보유
        val p2Child = LayoutEngineV2Fixtures.ephemeralPage(
            pageSettings = settings,
            flowRange = com.starpiece.docunote.domain.document.model.FlowRange(
                startParaIndex = 1,
                startCharInPara = 0,
                endParaIndex = 2,
                endCharInPara = 0
            )
        )
        val p2 = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..2).map { LayoutEngineV2Fixtures.paragraph(text = "B$it") },
            ephemeralPageIds = listOf(p2Child.id)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(p1, p2, p2Child))

        // P1 만 Auto-Create 트리거
        val result = engine.autoCreateForPermanentPage(doc, p1)

        // P2 와 P2Child 인스턴스 그대로 보존
        val p2Result = result.pages.first { it.id == p2.id }
        assertThat(p2Result).isSameInstanceAs(p2)
        val p2ChildResult = result.pages.first { it.id == p2Child.id }
        assertThat(p2ChildResult).isSameInstanceAs(p2Child)
    }
}
