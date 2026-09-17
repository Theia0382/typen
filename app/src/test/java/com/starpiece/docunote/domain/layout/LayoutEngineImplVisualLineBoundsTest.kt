package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.fixtures.RegistryLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.segmentedLineLayout
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import org.junit.Test

/**
 * [LayoutEngineImpl.locateVisualLine] 단위 가드 — (paragraphId, charOffset) 이 놓인 시각 라인의
 * 시작/끝 caret offset · contentArea-local caret X 산출을 검증한다.
 *
 * 조립: `LayoutEngineImpl(MockTextMeasurement(), RegistryLineBreaker(), LayoutCacheConfig.default())`
 * + 단일 PermanentPage(margins 0, 3-line fit 안) — 이 이슈 공통 조립(§2.5)의 최소형. W = 1,000
 * EMU/글자 (Stage 1 폭 인지화).
 */
class LayoutEngineImplVisualLineBoundsTest {

    private fun newEngine(breaker: RegistryLineBreaker): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = breaker,
        cacheConfig = LayoutCacheConfig.default()
    )

    /** 11자 "ABCDEFGHIJK" 4/4/3 분할 단일 문단 문서 + 그 문단을 등록한 엔진. */
    private fun fourFourThreeFixture(): Pair<LayoutEngineImpl, com.starpiece.docunote.domain.document.model.Document> {
        val breaker = RegistryLineBreaker()
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        breaker.register(paragraph, segmentedLineLayout(paragraph, List(3) { 50_000L }, charSplits = listOf(4, 4, 3)))
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L),
            paragraphs = listOf(paragraph)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        return newEngine(breaker) to document
    }

    @Test
    fun `offset 5 lands on line 1 with lineStart 4, lineEndCaret 7, x 1000`() {
        val (engine, document) = fourFourThreeFixture()
        val paragraphId = (document.pages.first() as com.starpiece.docunote.domain.document.model.PermanentPage)
            .flow.paragraphs.first().id

        val location = engine.locateVisualLine(document, paragraphId, 5, CursorAffinity.Downstream)!!

        assertThat(location.lineIndex).isEqualTo(1)
        assertThat(location.lineStartCharOffset).isEqualTo(4)
        assertThat(location.lineEndCaretOffset).isEqualTo(7)
        assertThat(location.xInContent).isEqualTo(1_000L)
    }

    @Test
    fun `boundary offset 4 attributes to the next line (line 1) with x 0`() {
        val (engine, document) = fourFourThreeFixture()
        val paragraphId = (document.pages.first() as com.starpiece.docunote.domain.document.model.PermanentPage)
            .flow.paragraphs.first().id

        val location = engine.locateVisualLine(document, paragraphId, 4, CursorAffinity.Downstream)!!

        assertThat(location.lineIndex).isEqualTo(1)
        assertThat(location.xInContent).isEqualTo(0L)
    }

    @Test
    fun `offset 11 (paragraph end) lands on the terminal line 2 with lineStart 8, lineEndCaret 11, x 3000`() {
        val (engine, document) = fourFourThreeFixture()
        val paragraphId = (document.pages.first() as com.starpiece.docunote.domain.document.model.PermanentPage)
            .flow.paragraphs.first().id

        val location = engine.locateVisualLine(document, paragraphId, 11, CursorAffinity.Downstream)!!

        assertThat(location.lineIndex).isEqualTo(2)
        assertThat(location.lineStartCharOffset).isEqualTo(8)
        assertThat(location.lineEndCaretOffset).isEqualTo(11)
        assertThat(location.xInContent).isEqualTo(3_000L)
    }

    @Test
    fun `unknown paragraphId returns null`() {
        val (engine, document) = fourFourThreeFixture()

        val location = engine.locateVisualLine(document, ParagraphId.generate(), 0, CursorAffinity.Downstream)

        assertThat(location).isNull()
    }
}
