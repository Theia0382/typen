package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockMultiLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import org.junit.Test

/**
 * `computeFitRange` 의 spacing regime 계약 가드.
 *
 * `computeFitRange` 는 private 이므로 [LayoutEngineImpl.layoutDocument] 를 구동해 그 결과로
 * 생성되는 첫 자식 [EphemeralPage.flowRange] 리터럴을 통해 간접 관측한다. 부분 fit line 예산은
 * 그 문단 자신의 spaceBefore 를 먼저 차감한 값이고, spaceAfter 만으로 경계를 넘는 문단은 통째
 * 표시된 뒤 다음 문단 시작 `(i+1, 0)` 으로 경계가 난다.
 *
 * # 검증 매트릭스 (D-G1 · D-G2 · D-G3)
 *
 * | ID | 시나리오 | 계약 |
 * |:-:|---|---|
 * | **D-G1** | spaceBefore>0 문단의 부분 fit | 부분 fit line 예산은 그 문단 자신의 spaceBefore 를 차감한 값이다 |
 * | **D-G2** | spaceAfter 만으로 경계를 넘는 문단 | 통째 fit 판정 실패 시에도 그 문단 자체는 전부 표시되고 경계는 다음 문단 시작이다 |
 * | **D-G3** | 빈 문단(lines.isEmpty()) 을 낀 경계 | 빈 문단은 spacing 만 가산하고 예산 초과와 무관하게 전진한다 |
 *
 * @see LayoutEngineImpl
 */
class LayoutEngineImplFitSpacingGuardTest {

    private fun newEngine(lineBreaker: ILineBreaker): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = lineBreaker,
        cacheConfig = LayoutCacheConfig.default()
    )

    /**
     * D-G1 — 5-line(각 50,000 EMU) 문단 1개, `spaceBefore = 40,000`, `contentArea.height =
     * 200,000`.
     *
     * 부분 fit 예산은 `contentArea.height - spaceBefore = 160,000` 이라 3 line 만 fit 하고
     * (`lastFitCharInPara = 30`), 4번째 line 은 spaceBefore 를 반영하면 페이지에 들어가지
     * 않으므로 자식 페이지로 넘어간다.
     */
    @Test
    fun `D-G1 partial fit line budget deducts the straddling paragraph's own spaceBefore`() {
        val engine = newEngine(MockMultiLineBreaker(linesPerParagraph = 5, lineHeight = 50_000L))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val para = LayoutEngineV2Fixtures.paragraph(
            text = "0123456789".repeat(5), // 50 chars, 5 line × 10 char
            format = ParagraphFormat(spaceBefore = 40_000L)
        )
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(para))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)

        val children = result.pages.drop(1).filterIsInstance<EphemeralPage>()
        assertThat(children).hasSize(1)
        assertThat(children.single().flowRange).isEqualTo(
            FlowRange(startParaIndex = 0, startCharInPara = 30, endParaIndex = 1, endCharInPara = 0)
        )
    }

    /**
     * D-G2 — 2-line(각 50,000 EMU) 문단 2개, `P0.spaceAfter = 150,000`,
     * `contentArea.height = 200,000`.
     *
     * `P0` 자체(totalHeight 100,000)는 line 전부가 들어가지만 `spaceAfter`(150,000)를 더하면
     * 250,000 > 200,000 이라 통째 fit 판정이 실패한다. 두 line 모두 예산(200,000,
     * spaceBefore 0) 안에 들어가므로 `P0` 자체는 전부 표시되고, 경계는 다음 문단(P1) 시작인
     * `(1, 0)` 이다.
     */
    @Test
    fun `D-G2 boundary of a paragraph overflowing only by spaceAfter resolves to the next paragraph start`() {
        val engine = newEngine(MockMultiLineBreaker(linesPerParagraph = 2, lineHeight = 50_000L))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val p0 = LayoutEngineV2Fixtures.paragraph(
            text = "0123456789", // 10 chars, 2 line × 5 char
            format = ParagraphFormat(spaceAfter = 150_000L)
        )
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "01234")
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(p0, p1))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)

        val children = result.pages.drop(1).filterIsInstance<EphemeralPage>()
        assertThat(children).hasSize(1)
        assertThat(children.single().flowRange).isEqualTo(
            FlowRange(startParaIndex = 1, startCharInPara = 0, endParaIndex = 2, endCharInPara = 0)
        )
    }

    /**
     * D-G3 — `P0`(1 line, height 정확히 `contentArea.height = 200,000`) · `P1`(빈 문단,
     * `spaceBefore = 500,000`) · `P2`(1 line, height 50,000) 3 문단.
     *
     * `P0` 는 예산을 정확히 소진해 통째 fit 한다. 빈 문단 `P1` 은 line 이 없어 예산 초과
     * 검사 없이 `spaceBefore` 만 가산하고(누적 700,000) 다음 문단으로 전진한다 — 이 전진이
     * 위임 산식의 수용된 거동이다(빈 문단은 예산 초과와 무관하게 통과). 그 결과 `P2` 의 첫
     * line 은 이미 초과한 예산 위에서 판정돼 fit 하지 못하고, 부모의 fit 경계는 `P2` 시작인
     * `(2, 0)` 이다.
     */
    @Test
    fun `D-G3 an empty paragraph advances past budget overrun and the next paragraph starts the child`() {
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "0123456789")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "", format = ParagraphFormat(spaceBefore = 500_000L))
        val p2 = LayoutEngineV2Fixtures.paragraph(text = "01234")

        val breaker = RegistryLineBreaker()
        breaker.register(p0, singleLine(p0, height = 200_000L))
        breaker.register(p1, ParagraphLineLayout(paragraphId = p1.id.raw, lines = emptyList(), totalHeight = 0L))
        breaker.register(p2, singleLine(p2, height = 50_000L))

        val engine = newEngine(breaker)
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(p0, p1, p2))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)

        val children = result.pages.drop(1).filterIsInstance<EphemeralPage>()
        assertThat(children).hasSize(1)
        assertThat(children.single().flowRange).isEqualTo(
            FlowRange(startParaIndex = 2, startCharInPara = 0, endParaIndex = 3, endCharInPara = 0)
        )
    }

    private fun singleLine(paragraph: Paragraph, height: Long): ParagraphLineLayout {
        val textLength = paragraph.runs.sumOf { it.text.length }
        return ParagraphLineLayout(
            paragraphId = paragraph.id.raw,
            lines = listOf(
                LineInfo(
                    lineIndex = 0,
                    segments = emptyList(),
                    lineHeight = height,
                    baselineOffset = (height * 0.8).toLong(),
                    width = textLength * 1_000L,
                    endCharOffset = textLength
                )
            ),
            totalHeight = height
        )
    }
}

/**
 * registry 기반 [ILineBreaker] — paragraph [Paragraph.id] 별 사전 등록된 [ParagraphLineLayout]
 * 을 그대로 반환한다. 등록 안 된 paragraph 조회는 즉시 실패한다(fixture 오조립 fail-loud).
 */
private class RegistryLineBreaker : ILineBreaker {
    private val registry = mutableMapOf<ParagraphId, ParagraphLineLayout>()

    fun register(paragraph: Paragraph, layout: ParagraphLineLayout) {
        registry[paragraph.id] = layout
    }

    override fun calculateLineLayout(
        paragraph: Paragraph,
        contentWidthEmu: Long
    ): ParagraphLineLayout = registry[paragraph.id]
        ?: error("RegistryLineBreaker: no registered layout for paragraph ${paragraph.id.raw}")
}
