package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockMultiLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import org.junit.Test

/**
 * `computeFitRange` 의 spacing regime pre-fix RED 가드.
 *
 * `computeFitRange` 는 private 이므로 [LayoutEngineImpl.layoutDocument] 를 구동해 그 결과로
 * 생성되는 첫 자식 [EphemeralPage.flowRange] 리터럴을 통해 간접 관측한다. GREEN 전환은
 * `computeFitRange` 본문을 `computeFitRangeForViewport` 위임으로 대체하는 fit 산식 통합
 * (F8) 소관이다.
 *
 * # 검증 매트릭스 (D-G1 · D-G2)
 *
 * | ID | 시나리오 | 결함 |
 * |:-:|---|---|
 * | **D-G1** | spaceBefore>0 문단의 부분 fit | 부분 fit line 예산 산출이 그 문단 자신의 spaceBefore 를 차감하지 않는다 |
 * | **D-G2** | spaceAfter 만으로 경계를 넘는 문단 | 통째 fit 판정 실패 후 line-loop 가 전 line 을 fit 시켜 `(i, 전체 char 수)` 퇴화 경계를 반환한다 |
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
     * 올바른 부분 fit 예산은 `contentArea.height - spaceBefore = 160,000` 이라 3 line 만 fit
     * 하고(`lastFitCharInPara = 30`), 현재 구현은 예산에서 spaceBefore 를 차감하지 않아(전체
     * `contentArea.height = 200,000`) 4 line 이 fit 한다고 오판한다(`lastFitCharInPara = 40`)
     * — 그 4번째 line 은 실제로는 spaceBefore 를 반영하면 페이지에 들어가지 않는, "부모·자식
     * 어디에도 없는 line" 이다.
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
     * 250,000 > 200,000 이라 통째 fit 판정이 실패해 line-loop 분기로 진입한다. 두 line 모두
     * 예산(200,000, spaceBefore 0) 안에 들어가므로 line-loop 는 마지막 line 에서 fit 판정을
     * 내리는데, 이때 경계는 "P0 자체는 전부 표시되고 다음 문단(P1)부터 이어진다"
     * (`(1, 0)`)여야 하나, 현재 구현은 spaceAfter 초과 여부와 무관하게 그 line 의
     * `endCharOffset`(=문단 전체 char 수 10)을 그대로 반환해 `(0, 10)` 퇴화 경계를 만든다.
     * 그 결과 실제로는 내용이 하나도 없는 자식 EphemeralPage(`FlowRange(0, 10, 1, 0)`)가
     * 먼저 생성된다.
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
}
