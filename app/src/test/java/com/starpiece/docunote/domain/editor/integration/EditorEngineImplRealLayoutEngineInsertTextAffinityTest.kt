package com.starpiece.docunote.domain.editor.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.layout.ILineBreaker
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.fixtures.RegistryLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.segmentedLineLayout
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import org.junit.Test

/**
 * `EditorEngineImpl.executeInsertText` 의 D7=A(caret 은 무조건 upstream) 를 실 [LayoutEngineImpl]
 * 위에서 관통 검증한다 — 값 자체(affinity 필드)는 [EditorEngineImplSelectionReplacementTest] 가
 * 이미 pin 했으므로, 이 파일의 판정 하중은 **그 값이 실제로 같은 줄에 caret 을 그리는지**
 * (`queryCaretScreenPosition` 의 `rect.top`)에 있다 — G9 의 실엔진 leg.
 *
 * 공통 조립은 이슈 §2.5 조립과 같다 — "ABCDEFGHIJK"(11자) 를 4/4/3 3-line 으로 나눈 단일 문단
 * 단일 페이지, margins 0, W = 1,000 EMU/글자, lineHeight 50,000 EMU.
 */
class EditorEngineImplRealLayoutEngineInsertTextAffinityTest {

    private fun newEngine(breaker: ILineBreaker): EditorEngineImpl = EditorEngineImpl(
        layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = breaker,
            cacheConfig = LayoutCacheConfig.default()
        )
    )

    private fun zeroMarginSettings(heightEmu: Long = 400_000L, widthEmu: Long = 400_000L): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = widthEmu, heightEmu = heightEmu),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    /** "ABCDEFGHIJK"(11자) 를 4/4/3 3-line 으로 나눈 단일 문단 단일 페이지 문서. */
    private fun elevenCharThreeLineDocument(breaker: RegistryLineBreaker): Pair<com.starpiece.docunote.domain.document.model.Document, Paragraph> {
        val para = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        breaker.register(para, segmentedLineLayout(para, List(3) { 50_000L }, charSplits = listOf(4, 4, 3)))
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(para))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        return document to para
    }

    /**
     * line 0 안(offset 3, "ABCD" 의 D 앞)에 1 글자를 입력하면 line 0 이 꽉 차(4 글자) 그
     * 끝(offset 4)이 곧 line 0/line 1 wrap 경계다. D7 이 없다면(구 downstream 기본값) caret 은
     * line 1 로 넘어가 `rect.top == 50_000L` 이 됐을 것 — D7 의 upstream 이 caret 을 방금 친
     * 글자 바로 뒤(line 0 끝)에 묶어 `rect.top == 0L`(입력 전과 같은 줄)을 유지시킨다.
     */
    @Test
    fun `InsertText that fills a non-terminal line keeps the caret on that same line (D7)`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker)
        val engine = newEngine(breaker)
        val cursor = Cursor(para.id, 3)

        val result = engine.execute(document, cursor, Selection.collapsed(cursor), EditorCommand.InsertText("X"))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.cursor).isEqualTo(Cursor(para.id, 4, CursorAffinity.Upstream))
        val caret = engine.queryCaretScreenPosition(result.document, result.cursor)!!
        assertThat(caret.rect.top).isEqualTo(0L)
        assertThat(caret.rect.left).isEqualTo(4_000L)

        // 대조군 — 같은 offset(4) 을 downstream 으로 질의하면 line 1 로 넘어가 top 이 다르다
        // (D7 이 없었다면 caret 이 실제로 이 자리에 그려졌을 값).
        val downstreamCaret = engine.queryCaretScreenPosition(result.document, Cursor(para.id, 4, CursorAffinity.Downstream))!!
        assertThat(downstreamCaret.rect.top).isEqualTo(50_000L)
    }

    /**
     * 붙여넣기(다중 문자 `InsertText`, 개행 없음)도 같은 규칙 — `'\n' in text` 가 거짓이라
     * 재귀 경로(`executeInsertTextWithLineBreaks`)를 타지 않고 그대로 [EditorCommand.InsertText]
     * 본 경로를 지나 D7 이 동일하게 적용된다.
     */
    @Test
    fun `pasting multiple characters that land exactly on the wrap boundary also keeps the caret on that line (D7, paste path)`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker)
        val engine = newEngine(breaker)
        val cursor = Cursor(para.id, 2)

        val result = engine.execute(document, cursor, Selection.collapsed(cursor), EditorCommand.InsertText("XY"))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.cursor).isEqualTo(Cursor(para.id, 4, CursorAffinity.Upstream))
        val caret = engine.queryCaretScreenPosition(result.document, result.cursor)!!
        assertThat(caret.rect.top).isEqualTo(0L)
    }
}
