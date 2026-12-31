package com.starpiece.typen.domain.editor.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.layout.LayoutEngineImpl
import com.starpiece.typen.core.layout.cache.LayoutCacheConfig
import com.starpiece.typen.core.layout.testing.MockSingleLineBreaker
import com.starpiece.typen.core.layout.testing.MockTextMeasurement
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.fixtures.LargePageFixtures
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.core.layout.testing.TestFormulaFonts
import com.starpiece.typen.core.layout.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * `EditorEngineImpl.execute(InsertNewPageAfter)` 를 실 [LayoutEngineImpl] 로 경유하는 실엔진
 * 왕복 통합 가드 (Stage 7, T28 — D4=B 삽입 축의 봉인).
 *
 * # 책임
 *
 * [EditorEngineImplPageBreakTest] 는 `StubLayoutEngine` 배선이라 `applyTextFlowChange` 의
 * 실 cascading reflow 를 경유하지 않는다. 본 테스트는 `EditorViewModel.insertNewPageAfterCurrentPage()`
 * 가 dispatch 하는 `InsertNewPageAfter` 를 실 [LayoutEngineImpl] + 실 [DefaultUndoStack] 조합으로
 * 삽입 → Undo 왕복시켜, 페이지 수 증가·chain 정합·커서 착지·Undo 복원을 실 파이프라인으로
 * 봉인한다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` import 0 — 실 [LayoutEngineImpl] + Mock [MockTextMeasurement] /
 * [MockSingleLineBreaker] 만 사용.
 */
class EditorEngineImplRealLayoutEngineInsertNewPageAfterIntegrationTest {

    private lateinit var layoutEngine: LayoutEngineImpl
    private lateinit var editorEngine: EditorEngineImpl

    @Before
    fun setUp() {
        layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        editorEngine = EditorEngineImpl(
            layoutEngine = layoutEngine,
            undoStack = DefaultUndoStack(),
            pageTranslation = DefaultElementPageTranslation()
        )
    }

    /** 자식 없는 단일 PermanentPage 문서 — largePageSettings 로 overflow 를 배제한다. */
    private fun singlePageDocument(): Document {
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(id = RunId.generate(), text = "Anchor content", format = TextFormat()))
        )
        val anchorPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = LargePageFixtures.largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(anchorPage), metadata = null)
    }

    /**
     * T28 — `InsertNewPageAfter` 를 실 [LayoutEngineImpl] 로 경유시켜 페이지 수 증가 +
     * chain 정합(anchor 직후 삽입) + 커서가 새 페이지 첫 paragraph 로 착지함을 검증한다.
     */
    @Test
    fun `T28 - InsertNewPageAfter through real LayoutEngineImpl increases page count and lands cursor on new page`() {
        val canonicalDocument = layoutEngine.layoutDocument(singlePageDocument())
        val anchorPage = canonicalDocument.pages.first() as PermanentPage
        val cursor = Cursor(
            paragraphId = anchorPage.flow.paragraphs.first().id,
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = canonicalDocument,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertNewPageAfter(anchorPageId = anchorPage.id)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.document.pages.size).isEqualTo(canonicalDocument.pages.size + 1)

        // I-D4 — anchor 자식이 0 개이므로 새 PermanentPage 는 anchor 바로 다음 슬롯.
        assertThat(result.document.pages[0].id).isEqualTo(anchorPage.id)
        val newPage = result.document.pages[1] as PermanentPage
        assertThat(newPage.id).isNotEqualTo(anchorPage.id)
        assertThat(newPage.pageSettings).isEqualTo(anchorPage.pageSettings)

        // 커서가 새 페이지의 첫 (빈) paragraph 로 착지.
        assertThat(result.cursor.paragraphId).isEqualTo(newPage.flow.paragraphs.first().id)
        assertThat(result.cursor.charOffset).isEqualTo(0)
        assertThat(result.selection).isEqualTo(Selection.collapsed(result.cursor))
    }

    /**
     * T28 — 삽입 성공 후 `Undo` dispatch 시 페이지 수와 anchor [PageId] 가 삽입 직전 상태로
     * 복원됨을 검증한다 (Undo 는 항상 `layoutEngine.layoutDocument(snapshot.document)` 로 전체 재계산을 위임하므로
     * 기준값은 그 정규화 고정점이다).
     */
    @Test
    fun `T28 - InsertNewPageAfter through real LayoutEngineImpl then Undo restores page count and anchor id`() {
        val canonicalDocument = layoutEngine.layoutDocument(singlePageDocument())
        val anchorPage = canonicalDocument.pages.first() as PermanentPage
        val cursor = Cursor(
            paragraphId = anchorPage.flow.paragraphs.first().id,
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val afterInsert = editorEngine.execute(
            document = canonicalDocument,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertNewPageAfter(anchorPageId = anchorPage.id)
        )
        assertThat(afterInsert.outcome).isEqualTo(ExecutionOutcome.Success)
        // non-vacuity 선행 단언 — 삽입이 실제로 페이지를 늘렸어야 Undo 복원 단언이 의미 있다.
        assertThat(afterInsert.document.pages.size).isGreaterThan(canonicalDocument.pages.size)

        val afterUndo = editorEngine.execute(
            document = afterInsert.document,
            cursor = afterInsert.cursor,
            selection = afterInsert.selection,
            command = EditorCommand.Undo
        )

        assertThat(afterUndo.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(afterUndo.cursor).isEqualTo(cursor)
        assertThat(afterUndo.selection).isEqualTo(selection)
        assertThat(afterUndo.document.pages.size).isEqualTo(canonicalDocument.pages.size)
        assertThat(afterUndo.document.pages.map { it.id }).isEqualTo(canonicalDocument.pages.map { it.id })
    }
}
