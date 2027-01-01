package com.starpiece.typen.document.layout.domain.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * LayoutEngine end-to-end 통합 시나리오 #1.
 *
 * # 시나리오
 *
 * `Document.createEmpty()` → `layoutDocument(document)` → 단일 PermanentPage 1 페이지 cover 검증.
 *
 * # 검증 항목
 *
 * - [Document.createEmpty] 결과의 단일 PermanentPage 가 layoutDocument 후에도 보존
 * - 자식 EphemeralPage 가 생성되지 않음 (빈 paragraph 1 개는 단일 페이지 안 fit)
 * - Tier 3 boundary metric cache 에 PermanentPage entry 가 저장됨
 *
 * # 본 영역 외
 *
 * - Multi-page Reflow 통합 시나리오 — [LayoutEngineMultiPageTest]
 * - Cache 통합 시나리오 — [LayoutEngineCacheIntegrationTest]
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class LayoutEngineEndToEndTest {

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    @Test
    fun `Document createEmpty layoutDocument produces single PermanentPage with no EphemeralPage`() {
        val engine = newEngine()
        val doc = Document.createEmpty()

        val result = engine.layoutDocument(doc)

        // PermanentPage 1 + EphemeralPage 0
        assertThat(result.pages).hasSize(1)
        assertThat(result.pages[0]).isInstanceOf(PermanentPage::class.java)
        val perm = result.pages[0] as PermanentPage
        assertThat(perm.ephemeralPageIds).isEmpty()
    }

    @Test
    fun `Document createEmpty PermanentPage id is preserved through layout`() {
        val engine = newEngine()
        val doc = Document.createEmpty()
        val originalPageId = doc.pages[0].id

        val result = engine.layoutDocument(doc)

        assertThat(result.pages[0].id).isEqualTo(originalPageId)
    }

    @Test
    fun `Document createEmpty paragraph remains single empty paragraph`() {
        val engine = newEngine()
        val doc = Document.createEmpty()

        val result = engine.layoutDocument(doc)

        val perm = result.pages[0] as PermanentPage
        assertThat(perm.flow.paragraphs).hasSize(1)
        assertThat(perm.flow.paragraphs[0].runs).hasSize(1)
        assertThat(perm.flow.paragraphs[0].runs[0].text).isEqualTo("")
    }

    @Test
    fun `layoutDocument populates Tier 3 boundary metric cache for PermanentPage`() {
        val engine = newEngine()
        val doc = Document.createEmpty()
        val pageId = doc.pages[0].id

        engine.layoutDocument(doc)

        val metric = engine.metrics.getBoundaryMetric(pageId)
        assertThat(metric).isNotNull()
        assertThat(metric!!.pageId).isEqualTo(pageId)
    }

    @Test
    fun `layoutDocument is idempotent — second call produces same structure`() {
        val engine = newEngine()
        val doc = Document.createEmpty()

        val result1 = engine.layoutDocument(doc)
        val result2 = engine.layoutDocument(result1)

        // 두 호출 모두 동일 구조 (PermanentPage 1 + child 0)
        assertThat(result1.pages).hasSize(1)
        assertThat(result2.pages).hasSize(1)
        val perm1 = result1.pages[0] as PermanentPage
        val perm2 = result2.pages[0] as PermanentPage
        assertThat(perm1.ephemeralPageIds).isEqualTo(perm2.ephemeralPageIds)
    }
}
