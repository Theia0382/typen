package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import org.junit.Test

/**
 * `resolveCaretPosition` 의 PermanentPage spaceBefore pre-fix RED 가드.
 *
 * # D-G3
 *
 * `PageBoundaryMetric.paragraphTopOffsets[i]` 는 문단 `i` 진입 *전* 누적치라 문단 자신의
 * spaceBefore 를 배제한다(`computeAndCachePermanentPageLayout` — offset 을 기록한 *뒤에*
 * spaceBefore 를 누적한다). `resolveCaretPosition` 의 PermanentPage 분기
 * (`computeParagraphTopOffsetInDisplayPage`)는 이 값을 그대로 반환해 문단 자신의
 * spaceBefore 를 caret Y 산출에서 누락한다 — 렌더(`DefaultPageRenderer`)와 hitTest 는 이미
 * 자기 spaceBefore 를 가산하므로, 이 결함은 캐럿과 렌더/hitTest 사이의 Y 불일치다.
 *
 * @see LayoutEngineImpl
 */
class LayoutEngineImplCaretSpacingGuardTest {

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default()
    )

    /**
     * fixture: margin 0 인 [LayoutEngineV2Fixtures.smallPageSettings] 위 2 문단 — `P0`(기본
     * 포맷), `P1`(`spaceBefore = 25,000`). 둘 다 1-line(50,000 EMU) 이라
     * `paragraphTopOffsets = [0, 50,000]`(각 문단 진입 *전* 누적치).
     *
     * `P1` charOffset=0 의 caret `rect.top` 은 `paragraphTopOffsets[1](50,000) + P1 자기
     * spaceBefore(25,000) = 75,000` 이어야 한다. 현재 구현은 `paragraphTopOffsets[1]` 을
     * 그대로 반환해 50,000 을 낸다.
     */
    @Test
    fun `D-G3 caret rect top includes the paragraph's own spaceBefore for a PermanentPage-displayed paragraph`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "P0")
        val p1 = LayoutEngineV2Fixtures.paragraph(
            text = "P1",
            format = ParagraphFormat(spaceBefore = 25_000L)
        )
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(p0, p1))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val caret = engine.resolveCaretPosition(document = doc, paragraphId = p1.id, charOffset = 0)

        assertThat(caret).isNotNull()
        assertThat(caret!!.rect.top).isEqualTo(75_000L)
    }
}
