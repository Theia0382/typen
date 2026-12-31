package com.starpiece.typen.domain.editor

import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.core.layout.DefaultElementPageTranslation

/**
 * 단위 테스트 — [EditorEngine.extractSelectedFragment] (`EditorEngineImpl` → [SelectionFragment.extract]
 * 위임)의 평문([com.starpiece.typen.core.document.fragment.FlowFragment.plainText]). 수식이 없는 문서의 평문이
 * 선택 범위의 문단 텍스트를 문단 경계마다 `"\n"` 1 자로 이은 것과 글자 단위로 같은지 지킨다.
 */
class EditorEngineImplExtractSelectedFragmentTest {

    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), pageTranslation = DefaultElementPageTranslation())
    }

    @Test
    fun `collapsed selection extracts no fragment`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor = Cursor(builder.paragraphIds[0], 5)

        val extracted = engine.extractSelectedFragment(builder.document, Selection.collapsed(cursor))

        assertNull(extracted)
    }

    @Test
    fun `same-paragraph selection extracts substring`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val paragraphId = builder.paragraphIds[0]
        val selection = Selection(Cursor(paragraphId, 6), Cursor(paragraphId, 11))

        val extracted = engine.extractSelectedFragment(builder.document, selection)?.plainText()

        assertEquals("World", extracted)
    }

    @Test
    fun `selection spanning multiple Run boundaries extracts full text regardless of Run split`() {
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf(
                "Hello " to TextFormat(bold = true),
                "brave " to TextFormat(),
                "World" to TextFormat(italic = true)
            )
        )
        val paragraphId = builder.paragraphIds[0]
        // "Hello brave World" — offsets 6..17 span the "brave " / "World" run boundary.
        val selection = Selection(Cursor(paragraphId, 6), Cursor(paragraphId, 17))

        val extracted = engine.extractSelectedFragment(builder.document, selection)?.plainText()

        assertEquals("brave World", extracted)
    }

    @Test
    fun `cross-paragraph selection within same PermanentPage joins with newline`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("First line", "Second line", "Third line"))
        val selection = Selection(
            Cursor(builder.paragraphIds[0], 6),
            Cursor(builder.paragraphIds[2], 5)
        )

        val extracted = engine.extractSelectedFragment(builder.document, selection)?.plainText()

        assertEquals("line\nSecond line\nThird", extracted)
    }

    @Test
    fun `reversed selection (focus before anchor) still extracts forward text`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("First line", "Second line"))
        // anchor 는 뒤쪽 문단, focus 는 앞쪽 문단 — 역순 입력.
        val selection = Selection(
            anchor = Cursor(builder.paragraphIds[1], 6),
            focus = Cursor(builder.paragraphIds[0], 0)
        )

        val extracted = engine.extractSelectedFragment(builder.document, selection)?.plainText()

        assertEquals("First line\nSecond", extracted)
    }

    // =================================================================================
    // CLAMP-1~4 — 범위 밖 charOffset clamp (SelectionFragment.kt 의 sliceStart · sliceEnd clamp). 정렬 단계
    // (SelectionOrdering) 는 charOffset 을 검증하지 않아 원시 범위 초과 offset 이 그대로
    // SelectionFragment.extract 에 도달한다.
    // sliceStart 단독 격리 입력은 이 진입 경로에서 성립하지 않는다(정렬이 charOffset 원시 비교라
    // start 가 범위 밖이면 end 도 범위 밖). sliceEnd clamp 변이는 CLAMP-1·CLAMP-2 가 함께 RED 이며,
    // sliceStart clamp 변이는 CLAMP-2 가 단독으로 지목한다.
    // =================================================================================

    @Test
    fun `CLAMP-1 same-paragraph endOffset beyond text length clamps to text end`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val paragraphId = builder.paragraphIds[0]
        val selection = Selection(Cursor(paragraphId, 6), Cursor(paragraphId, 99))

        val extracted = engine.extractSelectedFragment(builder.document, selection)?.plainText()

        assertEquals("World", extracted)
    }

    @Test
    fun `CLAMP-2 same-paragraph startOffset and endOffset both beyond text length clamp to empty`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val paragraphId = builder.paragraphIds[0]
        val selection = Selection(Cursor(paragraphId, 99), Cursor(paragraphId, 100))

        val extracted = engine.extractSelectedFragment(builder.document, selection)?.plainText()

        assertEquals("", extracted)
    }

    @Test
    fun `CLAMP-3 cross-paragraph startOffset beyond first paragraph length clamps to its end`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("First line", "Second line"))
        val selection = Selection(
            Cursor(builder.paragraphIds[0], 99),
            Cursor(builder.paragraphIds[1], 6)
        )

        val extracted = engine.extractSelectedFragment(builder.document, selection)?.plainText()

        assertEquals("\nSecond", extracted)
    }

    @Test
    fun `CLAMP-4 cross-paragraph endOffset beyond last paragraph length clamps to its end`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("First line", "Second line"))
        val selection = Selection(
            Cursor(builder.paragraphIds[0], 6),
            Cursor(builder.paragraphIds[1], 99)
        )

        val extracted = engine.extractSelectedFragment(builder.document, selection)?.plainText()

        assertEquals("line\nSecond line", extracted)
    }

    // =================================================================================
    // 흐름(PermanentPage) 횡단 선택 추출 — F3 fixture(A `["Hello","Alpha"]` · M
    // `["Mid1","Mid2"]` · E `[]` · B `["World","Beta"]`). 흐름 경계는 줄바꿈 1자, 빈 흐름은
    // 기여 0.
    // =================================================================================

    @Test
    fun `X1 forward selection across three flows joins flow segments with newlines`() {
        val fixture = EditorEngineFixtures.crossFlowF3Document()
        val a0 = fixture.paragraphIds[0] // "Hello"
        val b0 = fixture.paragraphIds[4] // "World"
        val selection = Selection(Cursor(a0, 2), Cursor(b0, 3))

        val extracted = engine.extractSelectedFragment(fixture.document, selection)?.plainText()

        assertEquals("llo\nAlpha\nMid1\nMid2\nWor", extracted)
    }

    @Test
    fun `X2 backward selection (focus before anchor) across three flows extracts the same forward text`() {
        val fixture = EditorEngineFixtures.crossFlowF3Document()
        val a0 = fixture.paragraphIds[0]
        val b0 = fixture.paragraphIds[4]
        val selection = Selection(anchor = Cursor(b0, 3), focus = Cursor(a0, 2))

        val extracted = engine.extractSelectedFragment(fixture.document, selection)?.plainText()

        assertEquals("llo\nAlpha\nMid1\nMid2\nWor", extracted)
    }

    @Test
    fun `X3 selection covering only a flow boundary extracts a single newline`() {
        val fixture = EditorEngineFixtures.crossFlowF3Document()
        val a1 = fixture.paragraphIds[1] // "Alpha" 끝
        val m0 = fixture.paragraphIds[2] // "Mid1" 시작
        val selection = Selection(Cursor(a1, 5), Cursor(m0, 0))

        val extracted = engine.extractSelectedFragment(fixture.document, selection)?.plainText()

        assertEquals("\n", extracted)
    }

    @Test
    fun `X4 empty middle flow paragraph contributes an empty line`() {
        val fixture = EditorEngineFixtures.multiFlowDocument(
            listOf("Hello", "Alpha"),
            listOf(""),
            emptyList(),
            listOf("World", "Beta")
        )
        val a0 = fixture.paragraphIds[0] // "Hello"
        val b0 = fixture.paragraphIds[3] // A(2) + M(1) + E(0) 뒤 첫 B 문단 "World"
        val selection = Selection(Cursor(a0, 2), Cursor(b0, 3))

        val extracted = engine.extractSelectedFragment(fixture.document, selection)?.plainText()

        assertEquals("llo\nAlpha\n\nWor", extracted)
    }
}
