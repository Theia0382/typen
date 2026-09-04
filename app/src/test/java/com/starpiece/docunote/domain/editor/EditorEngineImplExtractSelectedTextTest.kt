package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * 단위 테스트 — [EditorEngine.extractSelectedText] (`EditorEngineImpl` → [SelectionText.extract]
 * 위임).
 */
class EditorEngineImplExtractSelectedTextTest {

    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        engine = EditorEngineImpl(layoutEngine = StubLayoutEngine())
    }

    @Test
    fun `collapsed selection extracts empty string`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor = Cursor(builder.paragraphIds[0], 5)

        val extracted = engine.extractSelectedText(builder.document, Selection.collapsed(cursor))

        assertEquals("", extracted)
    }

    @Test
    fun `same-paragraph selection extracts substring`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val paragraphId = builder.paragraphIds[0]
        val selection = Selection(Cursor(paragraphId, 6), Cursor(paragraphId, 11))

        val extracted = engine.extractSelectedText(builder.document, selection)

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

        val extracted = engine.extractSelectedText(builder.document, selection)

        assertEquals("brave World", extracted)
    }

    @Test
    fun `cross-paragraph selection within same PermanentPage joins with newline`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("First line", "Second line", "Third line"))
        val selection = Selection(
            Cursor(builder.paragraphIds[0], 6),
            Cursor(builder.paragraphIds[2], 5)
        )

        val extracted = engine.extractSelectedText(builder.document, selection)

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

        val extracted = engine.extractSelectedText(builder.document, selection)

        assertEquals("First line\nSecond", extracted)
    }

    // =================================================================================
    // CLAMP-1~4 — 범위 밖 charOffset clamp (SelectionText.kt:37/:38/:49/:50). 정렬 단계
    // (SelectionOrdering) 는 charOffset 을 검증하지 않아 원시 범위 초과 offset 이 그대로
    // SelectionText.extract 에 도달한다.
    // :37 단독 격리 입력은 이 진입 경로에서 성립하지 않는다(정렬이 charOffset 원시 비교라
    // start 가 범위 밖이면 end 도 범위 밖). :38 변이는 CLAMP-1·CLAMP-2 가 함께 RED 이며,
    // :37 은 CLAMP-2 가 단독으로 지목한다.
    // =================================================================================

    @Test
    fun `CLAMP-1 same-paragraph endOffset beyond text length clamps to text end`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val paragraphId = builder.paragraphIds[0]
        val selection = Selection(Cursor(paragraphId, 6), Cursor(paragraphId, 99))

        val extracted = engine.extractSelectedText(builder.document, selection)

        assertEquals("World", extracted)
    }

    @Test
    fun `CLAMP-2 same-paragraph startOffset and endOffset both beyond text length clamp to empty`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val paragraphId = builder.paragraphIds[0]
        val selection = Selection(Cursor(paragraphId, 99), Cursor(paragraphId, 100))

        val extracted = engine.extractSelectedText(builder.document, selection)

        assertEquals("", extracted)
    }

    @Test
    fun `CLAMP-3 cross-paragraph startOffset beyond first paragraph length clamps to its end`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("First line", "Second line"))
        val selection = Selection(
            Cursor(builder.paragraphIds[0], 99),
            Cursor(builder.paragraphIds[1], 6)
        )

        val extracted = engine.extractSelectedText(builder.document, selection)

        assertEquals("\nSecond", extracted)
    }

    @Test
    fun `CLAMP-4 cross-paragraph endOffset beyond last paragraph length clamps to its end`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("First line", "Second line"))
        val selection = Selection(
            Cursor(builder.paragraphIds[0], 6),
            Cursor(builder.paragraphIds[1], 99)
        )

        val extracted = engine.extractSelectedText(builder.document, selection)

        assertEquals("line\nSecond line", extracted)
    }
}
