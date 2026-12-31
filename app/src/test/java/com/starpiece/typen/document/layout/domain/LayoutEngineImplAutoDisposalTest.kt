package com.starpiece.typen.document.layout.domain

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.FlowRange
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * LayoutEngineImpl 책임 C (EphemeralPage 자동 소멸 — spec §5) 단위 테스트.
 *
 * # 검증 매트릭스
 *
 * | Test | 검증 항목 |
 * |------|----------|
 * | 빈 char range (start == end) 자동 소멸 | spec §5.2 D10 트리거 |
 * | 비어있지 않은 자식 보존 | normal 케이스 |
 * | 모든 자식이 비어있을 때 일괄 소멸 | spec §5.3 |
 * | 자식이 없는 PermanentPage no-op | fast path |
 * | 단일 자식만 비어있는 경우 — 그 자식만 evict | partial cleanup |
 * | Document.pages 에서 disposed PageId 제거 | I-D3 보장 |
 * | parent.ephemeralPageIds 에서 disposed PageId 제거 | I-D3 보장 |
 * | 비어있지 않은 자식의 인스턴스 보존 (instance equality) | immutable copy-on-write |
 *
 * # 본 영역 외
 *
 * - Auto-Creation (책임 B) — [LayoutEngineImplAutoCreationTest]
 * - Reflow (책임 D) — [LayoutEngineImplReflowTest]
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class LayoutEngineImplAutoDisposalTest {

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    /**
     * 빈 FlowRange 의 EphemeralPage 생성 (예: para 0, char 0 ~ para 0, char 0).
     */
    private fun emptyFlowRange(paraIndex: Int = 0, charInPara: Int = 0): FlowRange =
        FlowRange(
            startParaIndex = paraIndex,
            startCharInPara = charInPara,
            endParaIndex = paraIndex,
            endCharInPara = charInPara
        )

    /**
     * 비어있지 않은 FlowRange.
     */
    private fun nonEmptyFlowRange(
        startPara: Int = 0,
        endPara: Int = 1,
        endChar: Int = 0
    ): FlowRange = FlowRange(
        startParaIndex = startPara,
        startCharInPara = 0,
        endParaIndex = endPara,
        endCharInPara = endChar
    )

    // ============================================================
    // 빈 char range 자동 소멸 (layout-engine Spec §5.1 트리거)
    // ============================================================

    @Test
    fun `EphemeralPage with empty char range is auto-disposed`() {
        val engine = newEngine()
        val emptyChild = LayoutEngineV2Fixtures.ephemeralPage(flowRange = emptyFlowRange())
        val parent = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "X")),
            ephemeralPageIds = listOf(emptyChild.id)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(parent, emptyChild))

        val result = engine.pagination.autoDisposeForPermanentPage(doc, parent)

        // 자식 EphemeralPage 가 Document.pages 에서 제거됨
        assertThat(result.pages).hasSize(1)
        assertThat(result.pages.firstOrNull { it.id == emptyChild.id }).isNull()
        // parent.ephemeralPageIds 에서도 제거됨
        val updatedParent = result.pages[0] as PermanentPage
        assertThat(updatedParent.ephemeralPageIds).isEmpty()
    }

    @Test
    fun `EphemeralPage with non-empty char range is preserved`() {
        val engine = newEngine()
        val nonEmptyChild = LayoutEngineV2Fixtures.ephemeralPage(
            flowRange = nonEmptyFlowRange(startPara = 0, endPara = 1, endChar = 0)
        )
        val parent = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(
                LayoutEngineV2Fixtures.paragraph(text = "X"),
                LayoutEngineV2Fixtures.paragraph(text = "Y")
            ),
            ephemeralPageIds = listOf(nonEmptyChild.id)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(parent, nonEmptyChild))

        val result = engine.pagination.autoDisposeForPermanentPage(doc, parent)

        // 자식 EphemeralPage 가 Document.pages 에 보존됨 (no-op)
        assertThat(result.pages).hasSize(2)
        assertThat(result.pages.firstOrNull { it.id == nonEmptyChild.id }).isNotNull()
    }

    // ============================================================
    // 모든 자식이 비어있을 때 일괄 소멸
    // ============================================================

    @Test
    fun `all empty EphemeralPage children are disposed in batch`() {
        val engine = newEngine()
        val empty1 = LayoutEngineV2Fixtures.ephemeralPage(flowRange = emptyFlowRange(paraIndex = 0))
        val empty2 = LayoutEngineV2Fixtures.ephemeralPage(flowRange = emptyFlowRange(paraIndex = 1))
        val empty3 = LayoutEngineV2Fixtures.ephemeralPage(flowRange = emptyFlowRange(paraIndex = 2))
        val parent = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(
                LayoutEngineV2Fixtures.paragraph(text = "A"),
                LayoutEngineV2Fixtures.paragraph(text = "B"),
                LayoutEngineV2Fixtures.paragraph(text = "C")
            ),
            ephemeralPageIds = listOf(empty1.id, empty2.id, empty3.id)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(parent, empty1, empty2, empty3))

        val result = engine.pagination.autoDisposeForPermanentPage(doc, parent)

        assertThat(result.pages).hasSize(1)  // PermanentPage 만 남음
        val updatedParent = result.pages[0] as PermanentPage
        assertThat(updatedParent.ephemeralPageIds).isEmpty()
    }

    // ============================================================
    // PermanentPage 자식 0 — no-op fast path
    // ============================================================

    @Test
    fun `PermanentPage with no children returns input document unchanged`() {
        val engine = newEngine()
        val parent = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "X"))
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(parent))

        val result = engine.pagination.autoDisposeForPermanentPage(doc, parent)

        // 변경 없음 — 인스턴스 그대로
        assertThat(result).isSameInstanceAs(doc)
    }

    // ============================================================
    // 일부 자식만 비어있는 partial cleanup
    // ============================================================

    @Test
    fun `partial cleanup — only empty children are disposed`() {
        val engine = newEngine()
        val nonEmpty = LayoutEngineV2Fixtures.ephemeralPage(
            flowRange = nonEmptyFlowRange(startPara = 0, endPara = 1, endChar = 0)
        )
        val empty = LayoutEngineV2Fixtures.ephemeralPage(
            flowRange = emptyFlowRange(paraIndex = 1)
        )
        val parent = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(
                LayoutEngineV2Fixtures.paragraph(text = "A"),
                LayoutEngineV2Fixtures.paragraph(text = "B")
            ),
            ephemeralPageIds = listOf(nonEmpty.id, empty.id)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(parent, nonEmpty, empty))

        val result = engine.pagination.autoDisposeForPermanentPage(doc, parent)

        // 비어있지 않은 자식만 보존
        assertThat(result.pages).hasSize(2)
        assertThat(result.pages.firstOrNull { it.id == nonEmpty.id }).isNotNull()
        assertThat(result.pages.firstOrNull { it.id == empty.id }).isNull()
        val updatedParent = result.pages[0] as PermanentPage
        assertThat(updatedParent.ephemeralPageIds).containsExactly(nonEmpty.id)
    }

    // ============================================================
    // I-D3 보장 (orphan 금지)
    // ============================================================

    @Test
    fun `auto-dispose preserves I-D3 — disposed PageId removed from both pages and ephemeralPageIds`() {
        val engine = newEngine()
        val emptyChild = LayoutEngineV2Fixtures.ephemeralPage(flowRange = emptyFlowRange())
        val parent = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "X")),
            ephemeralPageIds = listOf(emptyChild.id)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(parent, emptyChild))

        val result = engine.pagination.autoDisposeForPermanentPage(doc, parent)

        val updatedParent = result.pages[0] as PermanentPage
        // 정합성: pages 안의 EphemeralPage IDs == ephemeralPageIds
        val ephemeralIdsInPages = result.pages.filterIsInstance<EphemeralPage>().map { it.id }
        assertThat(ephemeralIdsInPages).isEqualTo(updatedParent.ephemeralPageIds)
    }

    // ============================================================
    // immutable copy-on-write
    // ============================================================

    @Test
    fun `auto-dispose with no changes returns input document instance (no-op)`() {
        val engine = newEngine()
        val nonEmptyChild = LayoutEngineV2Fixtures.ephemeralPage(
            flowRange = nonEmptyFlowRange()
        )
        val parent = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(
                LayoutEngineV2Fixtures.paragraph(text = "A"),
                LayoutEngineV2Fixtures.paragraph(text = "B")
            ),
            ephemeralPageIds = listOf(nonEmptyChild.id)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(parent, nonEmptyChild))

        val result = engine.pagination.autoDisposeForPermanentPage(doc, parent)

        // 변경 없음 — 인스턴스 그대로 반환
        assertThat(result).isSameInstanceAs(doc)
    }

    @Test
    fun `auto-dispose with changes returns new document instance`() {
        val engine = newEngine()
        val emptyChild = LayoutEngineV2Fixtures.ephemeralPage(flowRange = emptyFlowRange())
        val parent = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "X")),
            ephemeralPageIds = listOf(emptyChild.id)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(parent, emptyChild))

        val result = engine.pagination.autoDisposeForPermanentPage(doc, parent)

        // 변경 있음 — 새 인스턴스
        assertThat(result).isNotSameInstanceAs(doc)
        assertThat(result.id).isEqualTo(doc.id)  // id 보존
    }

    // ============================================================
    // 다른 PermanentPage 의 자식들은 영향 받지 않음 (I-FP5)
    // ============================================================

    @Test
    fun `auto-dispose for one PermanentPage does not affect other PermanentPages children`() {
        val engine = newEngine()
        // P1 — 자식 비어있음 (제거 대상)
        val emptyChild = LayoutEngineV2Fixtures.ephemeralPage(flowRange = emptyFlowRange())
        val p1 = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "A")),
            ephemeralPageIds = listOf(emptyChild.id)
        )
        // P2 — 자식 비어있지 않음 (보존 대상)
        val nonEmptyChild = LayoutEngineV2Fixtures.ephemeralPage(
            flowRange = nonEmptyFlowRange()
        )
        val p2 = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(
                LayoutEngineV2Fixtures.paragraph(text = "B"),
                LayoutEngineV2Fixtures.paragraph(text = "C")
            ),
            ephemeralPageIds = listOf(nonEmptyChild.id)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(p1, emptyChild, p2, nonEmptyChild))

        val result = engine.pagination.autoDisposeForPermanentPage(doc, p1)

        // P2 와 자식은 그대로 보존 (인스턴스 동일성)
        val resultP2 = result.pages.first { it.id == p2.id } as PermanentPage
        assertThat(resultP2).isSameInstanceAs(p2)
        assertThat(result.pages.firstOrNull { it.id == nonEmptyChild.id }).isSameInstanceAs(nonEmptyChild)
    }
}
