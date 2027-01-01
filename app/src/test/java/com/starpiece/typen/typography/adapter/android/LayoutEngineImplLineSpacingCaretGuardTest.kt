package com.starpiece.typen.typography.adapter.android

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import org.junit.Test
import com.starpiece.typen.document.layout.domain.engine.LineBreaker
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 줄 간격이 1.0 보다 클 때 caret 은 글자 높이(줄 박스 아래쪽)에 서고 선택 하이라이트는 줄 박스 전체를
 * 덮는지 — 공개 질의만으로 단언하는 수정 가드.
 *
 * 조립: 실 [LineBreaker] + [MockTextMeasurement](글자 높이 50,000 · baseline 40,000 · 글자 폭
 * 1,000). 페이지 12,000 × 800,000, 여백 왼쪽 1,000 · 오른쪽 1,000 · 위 2,000 → contentArea top 2,000 ·
 * 폭 10,000. 줄 간격 2.0 이면 줄 박스 100,000 중 위쪽 50,000 이 늘어난 공간이다.
 */
class LayoutEngineImplLineSpacingCaretGuardTest {

    private val engine = LayoutEngineImpl(MockTextMeasurement(), LineBreaker(MockTextMeasurement(), TestFormulaFonts), formulaFonts = TestFormulaFonts, logger = NoOpLogger)

    private fun para(text: String, lineSpacing: Float): Paragraph =
        LayoutEngineV2Fixtures.paragraph(text = text, format = ParagraphFormat(lineSpacing = lineSpacing))

    private fun docOf(vararg paragraphs: Paragraph): Document =
        LayoutEngineV2Fixtures.document(
            pages = listOf(
                LayoutEngineV2Fixtures.permanentPage(
                    pageSettings = PageSettings(
                        pageSize = PageSize(widthEmu = Emu(12_000L), heightEmu = Emu(800_000L)),
                        margins = PageMargins(top = Emu(2_000L), right = Emu(1_000L), bottom = Emu(0L), left = Emu(1_000L))
                    ),
                    paragraphs = paragraphs.toList()
                )
            )
        )

    @Test
    fun `single spacing caret spans the whole line box`() {
        val single = para("ab", 1.0f)
        val rect = engine.resolveCaretPosition(docOf(single), single.id, 1, CursorAffinity.Downstream)!!.rect
        assertThat(rect.top).isEqualTo(Emu(2_000L))
        assertThat(rect.bottom).isEqualTo(Emu(52_000L))
    }

    @Test
    fun `double spacing caret covers only the glyph height at the bottom of the line box`() {
        val spaced = para("ab", 2.0f)
        val caret = engine.resolveCaretPosition(docOf(spaced), spaced.id, 1, CursorAffinity.Downstream)!!
        // 줄 top 2,000 + leading 50,000 · 줄 박스 아래 끝 2,000 + 100,000
        assertThat(caret.rect.top).isEqualTo(Emu(52_000L))
        assertThat(caret.rect.bottom).isEqualTo(Emu(102_000L))
        // baseline 은 caret top 기준 40,000(글자 baseline)
        assertThat(caret.baselineOffsetEmu.value).isEqualTo(40_000L)
    }

    @Test
    fun `double spacing caret on the second wrapped line skips that line's extra space`() {
        // 12 글자 → 10 + 2. 둘째 줄 top = 2,000 + 100,000, caret top = + 50,000
        val spaced = para("abcdefghijkl", 2.0f)
        val rect = engine.resolveCaretPosition(docOf(spaced), spaced.id, 11, CursorAffinity.Downstream)!!.rect
        assertThat(rect.top).isEqualTo(Emu(152_000L))
        assertThat(rect.bottom).isEqualTo(Emu(202_000L))
    }

    @Test
    fun `double spacing selection still covers the whole line box`() {
        val spaced = para("ab", 2.0f)
        val rect = engine.resolveSelectionBounds(docOf(spaced), spaced.id, 0, spaced.id, 2).single().rects.single()
        assertThat(rect.top).isEqualTo(Emu(2_000L))
        assertThat(rect.bottom).isEqualTo(Emu(102_000L))
    }
}
