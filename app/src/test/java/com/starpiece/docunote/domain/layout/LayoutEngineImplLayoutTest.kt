package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.CountingLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import org.junit.Test

/**
 * LayoutEngineImpl 책임 A (Layout 계산 — spec v0.3 §3) 단위 테스트.
 *
 * # 검증 매트릭스
 *
 * | Test | 검증 항목 |
 * |------|----------|
 * | computeContentArea — pageSize - margins 정합 | spec §3.1 |
 * | computeContentArea — margins 0 케이스 | edge — contentArea = pageSize |
 * | computeContentArea — A4 + 40mm 표준 |  default |
 * | computeContentArea — A5 케이스 | PageSizePreset.A5 정합 |
 * | layoutDocument — 단일 PermanentPage / 단일 paragraph | 가장 단순 시나리오 |
 * | layoutDocument — 단일 PermanentPage / 빈 paragraph | edge — 빈 흐름 |
 * | layoutDocument — 단일 PermanentPage / 여러 paragraph fit | paragraph 통째 fit |
 * | layoutDocument — 입력 / 출력 모두 동일 PermanentPage 인스턴스 보존 | I-FP3 |
 * | getLineLayout — Tier 1 캐시 hit (두 번 호출 → callCount 1) | spec §12.1 |
 * | getLineLayout — Tier 1 캐시 miss (paragraph 미발견) | null 반환 |
 * | getLineLayout — 다른 contentWidth → cache miss (key 차원) | spec §12.1 |
 *
 * # 본 영역 외
 *
 * - Auto-Creation / Auto-Disposal — [LayoutEngineImplAutoCreationTest] / [LayoutEngineImplAutoDisposalTest]
 * - Reflow — [LayoutEngineImplReflowTest]
 * - 격리 (I-FP5) — [LayoutEngineImplIsolationTest]
 * - 캐시 LRU eviction — [LayoutEngineImplCacheTest]
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class LayoutEngineImplLayoutTest {

    private fun newEngine(
        lineBreaker: ILineBreaker = MockSingleLineBreaker(),
        cacheConfig: LayoutCacheConfig = LayoutCacheConfig.default()
    ): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = lineBreaker,
        defaultDpi = CoordinateSystem.DEFAULT_DPI,
        cacheConfig = cacheConfig
    )

    // ============================================================
    // computeContentArea (spec §3.1)
    // ============================================================

    @Test
    fun `computeContentArea returns pageSize - margins`() {
        val engine = newEngine()
        val settings = PageSettings(
            pageSize = PageSize(widthEmu = 1_000_000L, heightEmu = 2_000_000L),
            margins = PageMargins(top = 100_000L, right = 50_000L, bottom = 100_000L, left = 50_000L)
        )
        val area = engine.computeContentArea(settings)

        assertThat(area.left).isEqualTo(50_000)
        assertThat(area.top).isEqualTo(100_000)
        assertThat(area.right).isEqualTo(950_000)
        assertThat(area.bottom).isEqualTo(1_900_000)
        assertThat(area.width).isEqualTo(900_000)
        assertThat(area.height).isEqualTo(1_800_000)
    }

    @Test
    fun `computeContentArea with zero margins equals pageSize itself`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.pageSettingsZeroMargin()
        val area = engine.computeContentArea(settings)

        assertThat(area.left).isEqualTo(0)
        assertThat(area.top).isEqualTo(0)
        assertThat(area.right).isEqualTo(PageSize.A4.widthEmu.toInt())
        assertThat(area.bottom).isEqualTo(PageSize.A4.heightEmu.toInt())
    }

    @Test
    fun `computeContentArea for A4 plus 40mm produces standard contentArea`() {
        val engine = newEngine()
        val area = engine.computeContentArea(PageSettings.DEFAULT)

        // A4 = 7,560,000 × 10,692,000 EMU, margin 40mm = 1,440,000 EMU
        assertThat(area.left).isEqualTo(1_440_000)
        assertThat(area.top).isEqualTo(1_440_000)
        assertThat(area.right).isEqualTo(7_560_000 - 1_440_000)
        assertThat(area.bottom).isEqualTo(10_692_000 - 1_440_000)
    }

    @Test
    fun `computeContentArea for A5 page returns correct dimensions`() {
        val engine = newEngine()
        val settings = PageSettings(
            pageSize = PageSize.A5,
            margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
        )
        val area = engine.computeContentArea(settings)
        // A5 = 5,328,000 × 7,560,000 EMU
        assertThat(area.width).isEqualTo(5_328_000)
        assertThat(area.height).isEqualTo(7_560_000)
    }

    // ============================================================
    // layoutDocument (spec §3 — 단일 PermanentPage 시나리오)
    // ============================================================

    @Test
    fun `layoutDocument with single PermanentPage and single paragraph returns same instance count`() {
        val engine = newEngine()
        val page = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "Hello"))
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)

        assertThat(result.pages).hasSize(1)
        assertThat(result.pages[0].id).isEqualTo(page.id)
    }

    @Test
    fun `layoutDocument with empty paragraph list yields no auto-created EphemeralPages`() {
        val engine = newEngine()
        val page = LayoutEngineV2Fixtures.permanentPage(paragraphs = emptyList())
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)

        assertThat(result.pages).hasSize(1)  // EphemeralPage 0
    }

    @Test
    fun `layoutDocument with multiple paragraphs all fit yields no EphemeralPage`() {
        val engine = newEngine(
            // single line per paragraph — height = 50,000 EMU
            lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000)
        )
        // Page height = 200,000 EMU → 4 paragraph 까지 fit (200,000 / 50,000)
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(
                LayoutEngineV2Fixtures.paragraph(text = "P1"),
                LayoutEngineV2Fixtures.paragraph(text = "P2"),
                LayoutEngineV2Fixtures.paragraph(text = "P3")
            )
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)

        assertThat(result.pages).hasSize(1)  // 모든 paragraph fit → EphemeralPage 0
    }

    @Test
    fun `layoutDocument preserves other pages id`() {
        val engine = newEngine()
        val page1 = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "A"))
        )
        val page2 = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "B"))
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page1, page2))

        val result = engine.layoutDocument(doc)

        // 두 PermanentPage 모두 보존
        assertThat(result.pages.map { it.id }).contains(page1.id)
        assertThat(result.pages.map { it.id }).contains(page2.id)
    }

    // ============================================================
    // getLineLayout (spec §3.2 + §12.1 — Tier 1 캐시 hit / miss)
    // ============================================================

    @Test
    fun `getLineLayout twice returns cached result on second call`() {
        val counting = CountingLineBreaker(MockSingleLineBreaker())
        val engine = newEngine(lineBreaker = counting)
        val para = LayoutEngineV2Fixtures.paragraph(text = "ABC")
        val page = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(para))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        // 첫 호출 — miss
        val first = engine.getLineLayout(doc, para.id, contentWidthEmu = 1_000_000L)
        // 두 번째 호출 — hit (callCount 그대로)
        val second = engine.getLineLayout(doc, para.id, contentWidthEmu = 1_000_000L)

        assertThat(first).isNotNull()
        assertThat(second).isNotNull()
        assertThat(counting.callCount).isEqualTo(1)
        assertThat(second).isEqualTo(first)
    }

    @Test
    fun `getLineLayout with unknown paragraphId returns null`() {
        val engine = newEngine()
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(LayoutEngineV2Fixtures.permanentPage()))
        val unknownId = ParagraphId.generate()

        val result = engine.getLineLayout(doc, unknownId, contentWidthEmu = 1_000_000L)

        assertThat(result).isNull()
    }

    @Test
    fun `getLineLayout different contentWidth produces cache miss`() {
        val counting = CountingLineBreaker(MockSingleLineBreaker())
        val engine = newEngine(lineBreaker = counting)
        val para = LayoutEngineV2Fixtures.paragraph(text = "X")
        val page = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(para))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        engine.getLineLayout(doc, para.id, contentWidthEmu = 1_000_000L)
        engine.getLineLayout(doc, para.id, contentWidthEmu = 2_000_000L)  // 다른 contentWidth

        assertThat(counting.callCount).isEqualTo(2)
    }

    // ============================================================
    // getDocumentHeight (legacy wrapper, but 책임 A 일부 검증)
    // ============================================================

    @Test
    @Suppress("DEPRECATION")
    fun `getDocumentHeight before calculateLayout returns 0`() {
        val engine = newEngine()

        assertThat(engine.getDocumentHeight()).isEqualTo(0L)
    }

    @Test
    @Suppress("DEPRECATION")
    fun `getDocumentHeight after calculateLayout sums page heights`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "X"))
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        engine.calculateLayout(doc)
        // 단일 페이지 200,000 EMU → 200,000
        assertThat(engine.getDocumentHeight()).isEqualTo(200_000L)
    }

    // ============================================================
    // getParagraphBounds (legacy 호환, paragraph cache hit / miss)
    // ============================================================

    @Test
    @Suppress("DEPRECATION")
    fun `getParagraphBounds returns null when calculateLayout not called`() {
        val engine = newEngine()
        val unknownId = ParagraphId.generate()

        assertThat(engine.getParagraphBounds(unknownId)).isNull()
    }

    @Test
    @Suppress("DEPRECATION")
    fun `getParagraphBounds returns bounds for known paragraph after layoutDocument`() {
        val engine = newEngine()
        val para = LayoutEngineV2Fixtures.paragraph(text = "P")
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = LayoutEngineV2Fixtures.pageSettingsZeroMargin(),
            paragraphs = listOf(para)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        engine.calculateLayout(doc)
        val bounds = engine.getParagraphBounds(para.id)

        assertThat(bounds).isNotNull()
        // contentArea.top = 0, paragraph 0 — top = 0, bottom = contentArea.height (단일 paragraph)
        assertThat(bounds!!.top).isEqualTo(0)
    }
}
