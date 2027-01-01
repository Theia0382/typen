package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.CountingLineBreaker
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.document.ILineBreaker

/**
 * LayoutEngineImpl 책임 A (Layout 계산 — spec §3) 단위 테스트.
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
        cacheConfig = cacheConfig,
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    // ============================================================
    // computeContentArea (spec §3.1)
    // ============================================================

    @Test
    fun `computeContentArea returns pageSize - margins`() {
        val engine = newEngine()
        val settings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(1_000_000L), heightEmu = Emu(2_000_000L)),
            margins = PageMargins(top = Emu(100_000L), right = Emu(50_000L), bottom = Emu(100_000L), left = Emu(50_000L))
        )
        val area = engine.computeContentArea(settings)

        assertThat(area.left).isEqualTo(Emu(50_000))
        assertThat(area.top).isEqualTo(Emu(100_000))
        assertThat(area.right).isEqualTo(Emu(950_000))
        assertThat(area.bottom).isEqualTo(Emu(1_900_000))
        assertThat(area.width).isEqualTo(Emu(900_000))
        assertThat(area.height).isEqualTo(Emu(1_800_000))
    }

    @Test
    fun `computeContentArea with zero margins equals pageSize itself`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.pageSettingsZeroMargin()
        val area = engine.computeContentArea(settings)

        assertThat(area.left).isEqualTo(Emu(0))
        assertThat(area.top).isEqualTo(Emu(0))
        assertThat(area.right).isEqualTo(PageSize.A4.widthEmu)
        assertThat(area.bottom).isEqualTo(PageSize.A4.heightEmu)
    }

    @Test
    fun `computeContentArea for A4 plus 40mm produces standard contentArea`() {
        val engine = newEngine()
        val area = engine.computeContentArea(PageSettings.DEFAULT)

        // A4 = 7,560,000 × 10,692,000 EMU, margin 40mm = 1,440,000 EMU
        assertThat(area.left).isEqualTo(Emu(1_440_000))
        assertThat(area.top).isEqualTo(Emu(1_440_000))
        assertThat(area.right).isEqualTo(Emu((7_560_000 - 1_440_000).toLong()))
        assertThat(area.bottom).isEqualTo(Emu((10_692_000 - 1_440_000).toLong()))
    }

    @Test
    fun `computeContentArea for A5 page returns correct dimensions`() {
        val engine = newEngine()
        val settings = PageSettings(
            pageSize = PageSize.A5,
            margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
        )
        val area = engine.computeContentArea(settings)
        // A5 = 5,328,000 × 7,560,000 EMU
        assertThat(area.width).isEqualTo(Emu(5_328_000))
        assertThat(area.height).isEqualTo(Emu(7_560_000))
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
        val first = engine.getLineLayout(doc, para.id, contentWidthEmu = Emu(1_000_000L))
        // 두 번째 호출 — hit (callCount 그대로)
        val second = engine.getLineLayout(doc, para.id, contentWidthEmu = Emu(1_000_000L))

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

        val result = engine.getLineLayout(doc, unknownId, contentWidthEmu = Emu(1_000_000L))

        assertThat(result).isNull()
    }

    @Test
    fun `getLineLayout different contentWidth produces cache miss`() {
        val counting = CountingLineBreaker(MockSingleLineBreaker())
        val engine = newEngine(lineBreaker = counting)
        val para = LayoutEngineV2Fixtures.paragraph(text = "X")
        val page = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(para))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        engine.getLineLayout(doc, para.id, contentWidthEmu = Emu(1_000_000L))
        engine.getLineLayout(doc, para.id, contentWidthEmu = Emu(2_000_000L))  // 다른 contentWidth

        assertThat(counting.callCount).isEqualTo(2)
    }
}
