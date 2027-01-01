package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.TextAlignment
import com.starpiece.typen.document.layout.domain.testing.CountingLineBreaker
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 줄 레이아웃 생성 지점이 줄바꿈 직후 가로 배치를 채워 캐시에 넣는지 —
 * [LayoutEngineImpl.getLineLayout] 이 렌더러와 질의에 같은 배치를 주는 통로다.
 *
 * 페이지 100,000 × 200,000 EMU · 여백 0(본문 폭 100,000), 글자당 1,000 EMU 한 줄 줄바꿈기.
 * "abcd" (4,000 EMU) 의 기대 시작 X: CENTER (100,000 − 4,000)/2 = 48,000 · RIGHT 96,000.
 */
class LayoutEngineImplLinePlacementCacheTest {

    private val contentWidth = 100_000L

    @Test
    fun `getLineLayout returns the placed layout and caches it`() {
        val counting = CountingLineBreaker(MockSingleLineBreaker())
        val engine = LayoutEngineImpl(MockTextMeasurement(), counting, formulaFonts = TestFormulaFonts, logger = NoOpLogger)
        val para = LayoutEngineV2Fixtures.paragraph(text = "abcd", format = ParagraphFormat(alignment = TextAlignment.CENTER))
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(),
            paragraphs = listOf(para)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val first = engine.getLineLayout(doc, para.id, Emu(contentWidth))
        val second = engine.getLineLayout(doc, para.id, Emu(contentWidth))

        assertThat(first!!.lines[0].startX.value).isEqualTo(48_000L)
        assertThat(second).isSameInstanceAs(first)
        assertThat(counting.callCount).isEqualTo(1)
    }

    @Test
    fun `changing the alignment misses the cache and re-places`() {
        val counting = CountingLineBreaker(MockSingleLineBreaker())
        val engine = LayoutEngineImpl(MockTextMeasurement(), counting, formulaFonts = TestFormulaFonts, logger = NoOpLogger)
        val centered = LayoutEngineV2Fixtures.paragraph(text = "abcd", format = ParagraphFormat(alignment = TextAlignment.CENTER))
        val right = LayoutEngineV2Fixtures.paragraph(
            id = centered.id,
            text = "abcd",
            format = ParagraphFormat(alignment = TextAlignment.RIGHT)
        )
        fun docOf(paragraph: com.starpiece.typen.document.model.Paragraph) =
            LayoutEngineV2Fixtures.document(
                pages = listOf(
                    LayoutEngineV2Fixtures.permanentPage(
                        pageSettings = LayoutEngineV2Fixtures.smallPageSettings(),
                        paragraphs = listOf(paragraph)
                    )
                )
            )

        engine.getLineLayout(docOf(centered), centered.id, Emu(contentWidth))
        val afterChange = engine.getLineLayout(docOf(right), right.id, Emu(contentWidth))

        assertThat(afterChange!!.lines[0].startX.value).isEqualTo(96_000L)
        assertThat(counting.callCount).isEqualTo(2)
    }
}
