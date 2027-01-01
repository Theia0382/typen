package com.starpiece.typen.document.layout.domain

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.RegistryLineBreaker
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * [LayoutEngineImpl.locateVisualLine] 단위 가드 — (paragraphId, charOffset) 이 놓인 시각 라인의
 * 시작/끝 caret offset · contentArea-local caret X 산출을 검증한다.
 *
 * 조립: `LayoutEngineImpl(MockTextMeasurement(), RegistryLineBreaker(), LayoutCacheConfig.default())`
 * + 단일 PermanentPage(margins 0, 3-line fit 안) — 이 이슈 공통 조립(§2.5)의 최소형. W = 1,000
 * EMU/글자.
 */
class LayoutEngineImplVisualLineBoundsTest {

    private fun newEngine(breaker: RegistryLineBreaker): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = breaker,
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    /** 11자 "ABCDEFGHIJK" 4/4/3 분할 단일 문단 문서 + 그 문단을 등록한 엔진. */
    private fun fourFourThreeFixture(): Pair<LayoutEngineImpl, com.starpiece.typen.document.model.Document> {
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
    fun `offset 5 lands on line 1 with lineStart 4, lineEndCaret 8, x 1000`() {
        val (engine, document) = fourFourThreeFixture()
        val paragraphId = (document.pages.first() as com.starpiece.typen.document.model.PermanentPage)
            .flow.paragraphs.first().id

        val location = engine.locateVisualLine(document, paragraphId, 5, CursorAffinity.Downstream)!!

        assertThat(location.lineIndex).isEqualTo(1)
        assertThat(location.lineStartCharOffset).isEqualTo(4)
        // I-EE8 — clamp 없이 line 1 의 endCharOffset(8) 그대로(구 7).
        assertThat(location.lineEndCaretOffset).isEqualTo(8)
        assertThat(location.xInContent.value).isEqualTo(1_000L)
        // line 1 은 비말단이라 그 끝은 upstream 으로도 그려질 수 있는 경계다.
        assertThat(location.lineEndAffinity).isEqualTo(CursorAffinity.Upstream)
    }

    @Test
    fun `boundary offset 4 attributes to the next line (line 1) with x 0 under Downstream`() {
        val (engine, document) = fourFourThreeFixture()
        val paragraphId = (document.pages.first() as com.starpiece.typen.document.model.PermanentPage)
            .flow.paragraphs.first().id

        val location = engine.locateVisualLine(document, paragraphId, 4, CursorAffinity.Downstream)!!

        assertThat(location.lineIndex).isEqualTo(1)
        assertThat(location.xInContent.value).isEqualTo(0L)
    }

    /**
     * ADR-0106 — 같은 경계 offset(4) 을 [CursorAffinity.Upstream] 으로 조회하면 line 0(그 줄의
     * upstream 경계)으로 그려진다. `xInContent` 는 caret X 와 같은 `xInContentAt` 산식을
     * 지나 — line 0 이 4 문자 전부를 채우므로 그 값이 곧 line 0 의 끝 X(4,000) 다(별도 산식
     * 없음).
     */
    @Test
    fun `boundary offset 4 with Upstream attributes to line 0 with x at that line's end`() {
        val (engine, document) = fourFourThreeFixture()
        val paragraphId = (document.pages.first() as com.starpiece.typen.document.model.PermanentPage)
            .flow.paragraphs.first().id

        val location = engine.locateVisualLine(document, paragraphId, 4, CursorAffinity.Upstream)!!

        assertThat(location.lineIndex).isEqualTo(0)
        assertThat(location.xInContent.value).isEqualTo(4_000L)
        assertThat(location.lineEndCaretOffset).isEqualTo(4)
        assertThat(location.lineEndAffinity).isEqualTo(CursorAffinity.Upstream)
    }

    @Test
    fun `offset 11 (paragraph end) lands on the terminal line 2 with lineStart 8, lineEndCaret 11, x 3000`() {
        val (engine, document) = fourFourThreeFixture()
        val paragraphId = (document.pages.first() as com.starpiece.typen.document.model.PermanentPage)
            .flow.paragraphs.first().id

        val location = engine.locateVisualLine(document, paragraphId, 11, CursorAffinity.Downstream)!!

        assertThat(location.lineIndex).isEqualTo(2)
        assertThat(location.lineStartCharOffset).isEqualTo(8)
        assertThat(location.lineEndCaretOffset).isEqualTo(11)
        assertThat(location.xInContent.value).isEqualTo(3_000L)
        // 말단 line 이라 정규화가 항상 기각된다 — Upstream 질의도 Downstream 과 같다.
        assertThat(location.lineEndAffinity).isEqualTo(CursorAffinity.Downstream)
        val upstreamQuery = engine.locateVisualLine(document, paragraphId, 11, CursorAffinity.Upstream)!!
        assertThat(upstreamQuery.lineIndex).isEqualTo(2)
        assertThat(upstreamQuery.xInContent.value).isEqualTo(3_000L)
    }

    @Test
    fun `unknown paragraphId returns null`() {
        val (engine, document) = fourFourThreeFixture()

        val location = engine.locateVisualLine(document, ParagraphId.generate(), 0, CursorAffinity.Downstream)

        assertThat(location).isNull()
    }
}
