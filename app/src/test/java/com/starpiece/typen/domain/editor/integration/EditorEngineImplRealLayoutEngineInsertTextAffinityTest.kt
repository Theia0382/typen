package com.starpiece.typen.domain.editor.integration

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.FlowRange
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ILineBreaker
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.RegistryLineBreaker
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.fixtures.caretOf
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 텍스트 편집 협력 객체(`TextEditing.insertText`)의 입력 직후 축 조립(caret 은 무조건 upstream)을 실
 * [LayoutEngineImpl] 위에서 관통 검증한다 — 값 자체(affinity 필드)는 [EditorEngineImplSelectionReplacementTest]
 * 가 이미 pin 했으므로, 이 파일의 판정 하중은 **그 값이 실제로 같은 줄에 caret 을 그리는지**
 * (편집 엔진이 쥔 엔진의 caret 질의 `LayoutEngine.resolveCaretPosition` 의 `rect.top`)에 있다 — 실엔진 leg.
 *
 * 공통 조립 — "ABCDEFGHIJK"(11자) 를 4/4/3 3-line 으로 나눈 단일 문단
 * 단일 페이지, margins 0, W = 1,000 EMU/글자, lineHeight 50,000 EMU.
 */
class EditorEngineImplRealLayoutEngineInsertTextAffinityTest {

    private fun newLayoutEngine(breaker: ILineBreaker): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = breaker,
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    private fun zeroMarginSettings(heightEmu: Long = 400_000L, widthEmu: Long = 400_000L): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = Emu(widthEmu), heightEmu = Emu(heightEmu)),
        margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
    )

    /** "ABCDEFGHIJK"(11자) 를 4/4/3 3-line 으로 나눈 단일 문단 단일 페이지 문서. */
    private fun elevenCharThreeLineDocument(breaker: RegistryLineBreaker): Pair<Document, Paragraph> {
        val para = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        breaker.register(para, segmentedLineLayout(para, List(3) { 50_000L }, charSplits = listOf(4, 4, 3)))
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(para))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        return document to para
    }

    /**
     * line 0 안(offset 3, "ABCD" 의 D 앞)에 1 글자를 입력하면 line 0 이 꽉 차(4 글자) 그
     * 끝(offset 4)이 곧 line 0/line 1 wrap 경계다. 축 조립이 없다면(구 downstream 기본값) caret 은
     * line 1 로 넘어가 `rect.top == 50_000L` 이 됐을 것 — 입력 직후의 upstream 이 caret 을 방금 친
     * 글자 바로 뒤(line 0 끝)에 묶어 `rect.top == 0L`(입력 전과 같은 줄)을 유지시킨다.
     */
    @Test
    fun `InsertText that fills a non-terminal line keeps the caret on that same line (ADR-0106)`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker)
        val layoutEngine = newLayoutEngine(breaker)
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, pageTranslation = DefaultElementPageTranslation())
        val cursor = Cursor(para.id, 3)

        val result = engine.execute(document, cursor, Selection.collapsed(cursor), EditorCommand.InsertText("X"))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.cursor).isEqualTo(Cursor(para.id, 4, CursorAffinity.Upstream))
        val caret = layoutEngine.caretOf(result.document, result.cursor)!!
        assertThat(caret.rect.top).isEqualTo(Emu(0L))
        assertThat(caret.rect.left).isEqualTo(Emu(4_000L))

        // 대조군 — 같은 offset(4) 을 downstream 으로 질의하면 line 1 로 넘어가 top 이 다르다
        // (upstream 조립이 없었다면 caret 이 실제로 이 자리에 그려졌을 값).
        val downstreamCaret =
            layoutEngine.caretOf(result.document, Cursor(para.id, 4, CursorAffinity.Downstream))!!
        assertThat(downstreamCaret.rect.top).isEqualTo(Emu(50_000L))
    }

    /**
     * 입력 직후 축 × 페이지 fit 경계 × 파괴적 명령 대상 교차 — 부모 2줄 fit(`lastFitCharInPara
     * = 4`)의 마지막 줄 끝에서 InsertText 가 채우는 형상. 자식 EphemeralPage 는 char [4, 8) 를
     * 담당한다. 입력이 offset 4 를 Upstream 으로 묶으면, fit 술어(inclusiveEnd)가 그 경계를
     * 여전히 **부모**로 판정해 caret 이 부모에 남는다 — caret 질의 `LayoutEngine.resolveCaretPosition`(ADR-0107 5항이 겨눈
     * ㉠·㉢ 파괴적 명령의 대상 표시 페이지 산출과 같은 표면)이 그 부모 pageId·rect 를 낸다.
     */
    @Test
    fun `InsertText that fills the parent's last fit line keeps the display page on the parent (ADR-0106 x ADR-0107)`() {
        val breaker = RegistryLineBreaker()
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = "AAAABBBB")
        breaker.register(paragraph, segmentedLineLayout(paragraph, listOf(50_000L, 50_000L, 50_000L, 50_000L)))
        val ephemeralId = PageId.generate()
        val parentPermanent = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(widthEmu = 1_000_000L, heightEmu = 100_000L),
            paragraphs = listOf(paragraph),
            ephemeralPageIds = listOf(ephemeralId)
        )
        val ephemeralPage = LayoutEngineV2Fixtures.ephemeralPage(
            id = ephemeralId,
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(widthEmu = 1_000_000L, heightEmu = 100_000L),
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 4, endParaIndex = 0, endCharInPara = 8)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(parentPermanent, ephemeralPage))
        val layoutEngine = newLayoutEngine(breaker)
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, pageTranslation = DefaultElementPageTranslation())
        val cursor = Cursor(paragraph.id, 3)

        val result = engine.execute(document, cursor, Selection.collapsed(cursor), EditorCommand.InsertText("X"))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.cursor).isEqualTo(Cursor(paragraph.id, 4, CursorAffinity.Upstream))
        val caret = layoutEngine.caretOf(result.document, result.cursor)!!
        assertThat(caret.pageId).isEqualTo(parentPermanent.id)
        assertThat(caret.rect.top).isEqualTo(Emu(50_000L))
    }

    /**
     * 붙여넣기(다중 문자 `InsertText`, 개행 없음)도 같은 규칙 — `'\n' in text` 가 거짓이라
     * 재귀 경로(`TextEditing.insertTextWithLineBreaks`)를 타지 않고 그대로 [EditorCommand.InsertText]
     * 본 경로를 지나 같은 축 조립이 적용된다.
     */
    @Test
    fun `pasting multiple characters that land exactly on the wrap boundary also keeps the caret on that line (paste path)`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker)
        val layoutEngine = newLayoutEngine(breaker)
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, pageTranslation = DefaultElementPageTranslation())
        val cursor = Cursor(para.id, 2)

        val result = engine.execute(document, cursor, Selection.collapsed(cursor), EditorCommand.InsertText("XY"))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.cursor).isEqualTo(Cursor(para.id, 4, CursorAffinity.Upstream))
        val caret = layoutEngine.caretOf(result.document, result.cursor)!!
        assertThat(caret.rect.top).isEqualTo(Emu(0L))
    }
}
