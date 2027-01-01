package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.DomainInvariantViolation
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.LineInfo
import com.starpiece.typen.document.ParagraphLineLayout
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.document.ILineBreaker

/**
 * LayoutEngineImpl — 퇴화 구성 강제 1줄 배치(layout-engine Spec §3.4 계약, D9=A)의 두 경계.
 *
 * # 검증 항목
 *
 * 1. **정상 경로 — 페이지 수 절대값**: 각 paragraph 가 정확히 1 line(강제 배치)씩 그
 *    소유 페이지에 놓여 cascading 이 paragraph 수만큼 페이지를 생성한다.
 * 2. **방어선 존치 — 결함 breaker**: [ILineBreaker] 가 진행 없는 line
 *    (`endCharOffset` 이 시작 위치의 char offset 과 동일)을 반환하면, 강제 1줄 배치도
 *    진행을 만들지 못해 [autoCreateForPermanentPage] 의 I-LE1 검증이 여전히 throw 한다 —
 *    강제 배치는 "정상 breaker" 를 전제하는 계약이지 breaker 결함 자체를 흡수하지 않는다.
 *
 * `LayoutEngineV2Fixtures` 는 268 append 접점이라 결함 breaker mock 은 본 파일 안에 둔다.
 *
 * # 본 영역 외
 *
 * - 강제 1줄 배치의 boundary 산식 자체 — [LayoutEngineImplAutoCreationTest] ·
 *   `LayoutEngineImplDegenerateContentAreaTest`
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class LayoutEngineImplDegenerateProgressTest {

    private fun newEngine(lineBreaker: ILineBreaker): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = lineBreaker,
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    // ============================================================
    // 정상 경로 — 페이지 수 절대값 (강제 1줄 배치가 paragraph 수만큼 페이지를 만든다)
    // ============================================================

    @Test
    fun `퇴화 구성 — paragraph 3개가 강제 1줄씩 배치돼 페이지 3개(부모+자식 2)로 나뉜다`() {
        val engine = newEngine(MockSingleLineBreaker(singleLineHeight = 100_000))
        // contentArea.height = 50,000 EMU — line(100,000) 보다 작아 매 paragraph 가 강제 배치.
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 50_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(
                LayoutEngineV2Fixtures.paragraph(text = "P0"),
                LayoutEngineV2Fixtures.paragraph(text = "P1"),
                LayoutEngineV2Fixtures.paragraph(text = "P2")
            )
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)

        assertThat(result.pages).hasSize(3)
        val updatedPage = result.pages[0] as PermanentPage
        val children = result.pages.drop(1).filterIsInstance<EphemeralPage>()
        assertThat(children).hasSize(2)

        // 각 페이지(부모 포함)의 표시 슬라이스는 강제 배치된 line 정확히 1개만 가시.
        for (pageId in listOf(updatedPage.id) + children.map { it.id }) {
            val slice = engine.computePageTextSlice(result, pageId)
            assertThat(slice).isNotNull()
            val visibleLineCount = slice!!.entries.sumOf { it.visibleLines.count() }
            assertThat(visibleLineCount).isEqualTo(1)
        }
    }

    @Test
    fun `대조 — contentArea 가 충분하면 강제 배치 없이 paragraph 3개가 한 페이지에 정상 fit`() {
        val engine = newEngine(MockSingleLineBreaker(singleLineHeight = 100_000))
        // 3 line × 100,000 = 300,000 < contentArea.height(350,000) — 강제 분기 도달 안 함.
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 350_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(
                LayoutEngineV2Fixtures.paragraph(text = "P0"),
                LayoutEngineV2Fixtures.paragraph(text = "P1"),
                LayoutEngineV2Fixtures.paragraph(text = "P2")
            )
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)

        assertThat(result.pages).hasSize(1)
        assertThat((result.pages[0] as PermanentPage).ephemeralPageIds).isEmpty()
    }

    // ============================================================
    // 방어선 존치 — 진행 없는 line 을 내는 결함 breaker (I-LE1 이 계속 잡는다)
    // ============================================================

    /**
     * 결함 [ILineBreaker] — 매 paragraph 에 line 2개를 반환하되, 첫 line 이 진행을 만들지
     * 못한다(`endCharOffset = 0`, paragraph 의 실제 텍스트 길이와 무관). 강제 1줄 배치가
     * 이 첫 line 을 강제로 앉혀도 `lastFitEndChar == startChar` 라 위치가 전진하지 않는다 —
     * 정상 breaker 라면 나오지 않는 결함 산출을 흉내낸다.
     */
    private class NoProgressLineBreaker(private val brokenLineHeight: Long) : ILineBreaker {
        override fun calculateLineLayout(
            paragraph: Paragraph,
            contentWidthEmu: Emu
        ): ParagraphLineLayout = ParagraphLineLayout(
            paragraphId = paragraph.id.raw,
            lines = listOf(
                LineInfo(
                    lineIndex = 0,
                    segments = emptyList(),
                    lineHeight = Emu(brokenLineHeight),
                    baselineOffset = Emu((brokenLineHeight * 0.8).toLong()),
                    width = Emu(0),
                    endCharOffset = 0 // 결함 — 진행 없음
                ),
                LineInfo(
                    lineIndex = 1,
                    segments = emptyList(),
                    lineHeight = Emu(brokenLineHeight),
                    baselineOffset = Emu((brokenLineHeight * 0.8).toLong()),
                    width = Emu(0),
                    endCharOffset = paragraph.runs.sumOf { it.text.length }
                )
            ),
            totalHeight = Emu(brokenLineHeight * 2)
        )
    }

    @Test
    fun `결함 breaker — 진행 없는 line 은 강제 배치로도 흡수되지 않아 I-LE1 이 여전히 throw 한다`() {
        // brokenLineHeight(100,000) > contentArea.height(50,000) — 첫 line 조차 fit 안 되고,
        // 강제 배치도 endCharOffset=0 이라 위치가 전진하지 않는다.
        val engine = newEngine(NoProgressLineBreaker(brokenLineHeight = 100_000))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 50_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "Hello"))
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val ex = assertThrows(DomainInvariantViolation::class.java) {
            engine.layoutDocument(doc)
        }
        assertThat(ex.invariantId).isEqualTo("I-LE1")
    }
}
