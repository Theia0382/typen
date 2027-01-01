package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * `resolveCaretPosition` 의 PermanentPage spaceBefore 정합 가드.
 *
 * # D-G3
 *
 * 문단 `i` 진입 *전* 누적치(앞 문단들의 spaceBefore + 높이 + spaceAfter 합)는 문단 자신의
 * spaceBefore 를 배제한다. `resolveCaretPosition` 은 그런 누적치를 쓰지 않고
 * `LayoutEngine.computePageTextSlice` 의 entry(`topYInContent` — spaceBefore 포함)로
 * caret Y 를 산출한다 — 렌더(`DefaultPageRenderer`)·hitTest 와 같은 값을 공유해 문단 자신의
 * spaceBefore 가 캐럿 Y 에도 반영된다.
 *
 * @see LayoutEngineImpl
 */
class LayoutEngineImplCaretSpacingGuardTest {

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    /**
     * fixture: margin 0 인 [LayoutEngineV2Fixtures.smallPageSettings] 위 2 문단 — `P0`(기본
     * 포맷), `P1`(`spaceBefore = 25,000`). 둘 다 1-line(50,000 EMU) 이라
     * 각 문단 진입 *전* 누적치는 `[0, 50,000]` 이다.
     *
     * `P1` charOffset=0 의 caret `rect.top` 은 `P1 진입 전 누적치(50,000) + P1 자기
     * spaceBefore(25,000) = 75,000` 이다.
     */
    @Test
    fun `D-G3 caret rect top includes the paragraph's own spaceBefore for a PermanentPage-displayed paragraph`() {
        val engine = newEngine()
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "P0")
        val p1 = LayoutEngineV2Fixtures.paragraph(
            text = "P1",
            format = ParagraphFormat(spaceBefore = Emu(25_000L))
        )
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(p0, p1))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val caret = engine.resolveCaretPosition(
            document = doc,
            paragraphId = p1.id,
            charOffset = 0,
            affinity = CursorAffinity.Downstream
        )

        assertThat(caret).isNotNull()
        assertThat(caret!!.rect.top).isEqualTo(Emu(75_000L))
    }
}
