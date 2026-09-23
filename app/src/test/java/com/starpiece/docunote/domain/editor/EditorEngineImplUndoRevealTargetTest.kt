package com.starpiece.docunote.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import org.junit.Before
import org.junit.Test

/**
 * 단위 테스트 — [EditorEngineImpl.undo] / [EditorEngineImpl.redo] 가 [EditorResult.revealTarget]
 * 을 싣는 결선.
 *
 * [computeRevealTarget] 자신의 알고리즘 정확성은 [RevealTargetScannerTest] 가 전담한다(순수
 * 함수의 6단계·우선순위는 여기서 재검증하지 않는다). 본 파일은 `undo`/`redo` 본문이 그 함수를
 * **올바른 인자**로 호출해 결과를 [EditorResult] 에 정확히 싣는지, 그리고 [EditorCommand.RollbackToSnapshot]
 * (IME composing cancel 의 단일 진입점)이 그 신호를 **절대** 새지 않게 하는지를 검증한다.
 */
class EditorEngineImplUndoRevealTargetTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var undoStack: DefaultUndoStack
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        undoStack = DefaultUndoStack(bufferWindowMs = 0L)
        engine = EditorEngineImpl(
            layoutEngine = stubLayoutEngine,
            undoStack = undoStack
        )
    }

    // =================================================================================
    // undo / redo 가 revealTarget 을 싣는다
    // =================================================================================

    @Test
    fun `Undo carries a revealTarget for the restored paragraph`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection0 = Selection.collapsed(cursor0)
        val pageId = builder.permanentPageIds.first()
        val paragraphId = builder.paragraphIds.first()

        val afterInsert = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText(" World"))
        assertThat(afterInsert.revealTarget).isNull() // InsertText 자체는 Undo/Redo 가 아니다.

        val afterUndo = engine.execute(
            afterInsert.document, afterInsert.cursor, afterInsert.selection, EditorCommand.Undo
        )

        // removedRuns — 되돌림 직전 문서(afterInsert.document, "Hello World")의 해당 문단 runs
        // 인스턴스 그대로(Run 은 참조 동일성).
        val removedRuns = (afterInsert.document.pages.first { it.id == pageId } as PermanentPage)
            .flow.paragraphs.first { it.id == paragraphId }.runs

        // after(= snapshot.document, 복원된 "Hello")의 paragraphId, 길이 5(endCharOffset).
        assertThat(afterUndo.revealTarget).isEqualTo(
            RevealTarget(
                ownerPageId = pageId,
                area = RevealArea.ParagraphSpan(
                    startParagraphId = paragraphId,
                    startCharOffset = 0,
                    endParagraphId = paragraphId,
                    endCharOffset = 5,
                    removedRuns = removedRuns
                )
            )
        )
    }

    @Test
    fun `Redo carries a revealTarget symmetric to the undone change`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection0 = Selection.collapsed(cursor0)
        val pageId = builder.permanentPageIds.first()
        val paragraphId = builder.paragraphIds.first()

        val afterInsert = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText(" World"))
        val afterUndo = engine.execute(
            afterInsert.document, afterInsert.cursor, afterInsert.selection, EditorCommand.Undo
        )

        val afterRedo = engine.execute(
            afterUndo.document, afterUndo.cursor, afterUndo.selection, EditorCommand.Redo
        )

        // removedRuns — 되돌림 직전 문서(afterUndo.document, "Hello")의 해당 문단 runs 인스턴스
        // 그대로(Run 은 참조 동일성).
        val removedRuns = (afterUndo.document.pages.first { it.id == pageId } as PermanentPage)
            .flow.paragraphs.first { it.id == paragraphId }.runs

        // after(= redo 의 snapshot.document, "Hello World" 복원) 의 paragraphId, 길이 11.
        assertThat(afterRedo.revealTarget).isEqualTo(
            RevealTarget(
                ownerPageId = pageId,
                area = RevealArea.ParagraphSpan(
                    startParagraphId = paragraphId,
                    startCharOffset = 0,
                    endParagraphId = paragraphId,
                    endCharOffset = 11,
                    removedRuns = removedRuns
                )
            )
        )
    }

    // =================================================================================
    // NoOp 갈래 (빈 stack) — revealTarget null
    // =================================================================================

    @Test
    fun `Undo on empty UndoStack carries no revealTarget`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection0 = Selection.collapsed(cursor0)

        val result = engine.execute(builder.document, cursor0, selection0, EditorCommand.Undo)

        assertThat(result.outcome).isInstanceOf(ExecutionOutcome.NoOp::class.java)
        assertThat(result.revealTarget).isNull()
    }

    @Test
    fun `Redo on empty RedoStack carries no revealTarget`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection0 = Selection.collapsed(cursor0)

        val result = engine.execute(builder.document, cursor0, selection0, EditorCommand.Redo)

        assertThat(result.outcome).isInstanceOf(ExecutionOutcome.NoOp::class.java)
        assertThat(result.revealTarget).isNull()
    }

    // =================================================================================
    // 정의역 한정 — RollbackToSnapshot(IME composing cancel) 은 revealTarget 을 절대 싣지 않는다
    // =================================================================================

    /**
     * 되돌림 형태(`layoutDocument(snapshot.document)` + `Success`)는 [EditorEngineImpl.undo]
     * 와 동일하지만, [EditorCommand.RollbackToSnapshot] 은 문단 텍스트가 실제로 바뀌는
     * 시나리오(만약 이 경로가 `undo`였다면 비어있지 않은 [RevealTarget] 을 냈을 조건)에서도
     * `revealTarget == null` 이어야 한다 — vacuous 회피를 위해 diff 가 실제로 성립하는
     * 시나리오를 쓴다.
     */
    @Test
    fun `RollbackToSnapshot never carries a revealTarget even when the restore changes the paragraph`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection0 = Selection.collapsed(cursor0)
        val snapshot = DocumentSnapshot(
            document = builder.document,
            cursor = cursor0,
            selection = selection0
        )

        val afterInsert = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText("!"))

        val result = engine.execute(
            afterInsert.document, afterInsert.cursor, afterInsert.selection,
            EditorCommand.RollbackToSnapshot(snapshot)
        )

        // sanity — 이 복원이 실제로 문단을 바꾸었다(Document 무변동 no-op 이 아니다).
        assertThat(result.document).isNotSameInstanceAs(afterInsert.document)
        assertThat(result.revealTarget).isNull()
    }

    // =================================================================================
    // after 인자 판별 leg — after 인자가 snapshot.document(재계산 전) 임을 stub 주입으로 판별한다
    // =================================================================================

    /**
     * [EditorEngineImpl.undo] 의 `revealTarget` 계산이 `after = snapshot.document`(재계산 전)
     * 를 쓰는지 `after = recalculatedDocument`(재계산 후)를 쓰는지는 일반 fixture 로는
     * 구별되지 않는다(두 인자 선택이 같은 diff 결과를 낸다). [StubLayoutEngine.layoutDocumentTransform]
     * 에 **항등이 아닌 변환**(PermanentPage 하나를 문서 맨 앞에 덧붙이는 변환)을 주입해
     * 두 구현을 실제로 갈라 보인다.
     *
     * - `after = recalculatedDocument` 라면 그 변환이 덧붙인 새 PermanentPage 가
     *   [computeRevealTarget] 우선순위 1("before 에 없는 PermanentPage → WholePage")에 걸려
     *   **그 덧붙인 페이지**를 대상으로 낸다.
     * - `after = snapshot.document`(계약대로)라면 그 변환은 diff 인자에 전혀 관여하지 않고
     *   **실제 변경 페이지**(InsertText 가 바꾼 페이지)를 낸다.
     *
     * 단언은 후자 — 전자가 나오면 이 leg 가 실패해 `after` 인자 계약(재계산 전 snapshot 문서)의 위반을 드러낸다.
     */
    @Test
    fun `Undo revealTarget after argument is the pre-recalculation snapshot document (C-D1)`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "A",
            page2ParagraphText = "B"
        )
        val page1Id = builder.permanentPageIds[0]
        val paragraph1Id = builder.paragraphIds[0]
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 1)
        val selection0 = Selection.collapsed(cursor0)

        val afterInsert = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText("X"))

        // layoutDocument 가 받는 어떤 문서 앞에도 새 PermanentPage 를 덧붙이는 비항등 변환 —
        // after=recalculatedDocument 였다면 이 새 페이지가 우선순위 1 에 걸려 즉시 반환된다.
        val injectedPageId = PageId.generate()
        stubLayoutEngine.layoutDocumentTransform = { document ->
            val injectedParagraph = Paragraph(
                id = ParagraphId.generate(),
                format = ParagraphFormat(),
                runs = listOf(Run(id = RunId.generate(), text = "Injected", format = TextFormat()))
            )
            val injectedPage = PermanentPage(
                id = injectedPageId,
                pageSettings = EditorEngineFixtures.defaultPageSettings(),
                overlays = emptyList(),
                flow = TextFlow(paragraphs = listOf(injectedParagraph)),
                ephemeralPageIds = emptyList()
            )
            Document(
                id = document.id,
                pages = listOf(injectedPage) + document.pages,
                metadata = document.metadata
            )
        }

        val afterUndo = engine.execute(
            afterInsert.document, afterInsert.cursor, afterInsert.selection, EditorCommand.Undo
        )

        // removedRuns — 되돌림 직전 문서(afterInsert.document, "AX")의 해당 문단 runs 인스턴스
        // 그대로(Run 은 참조 동일성).
        val removedRuns = (afterInsert.document.pages.first { it.id == page1Id } as PermanentPage)
            .flow.paragraphs.first { it.id == paragraph1Id }.runs

        // after 인자 판별 — 계약대로면 injectedPageId 가 전혀 등장하지 않고, 실제 변경 페이지(page1)
        // 의 ParagraphSpan 이 나온다.
        assertThat(afterUndo.revealTarget).isEqualTo(
            RevealTarget(
                ownerPageId = page1Id,
                area = RevealArea.ParagraphSpan(
                    startParagraphId = paragraph1Id,
                    startCharOffset = 0,
                    endParagraphId = paragraph1Id,
                    endCharOffset = 1,
                    removedRuns = removedRuns
                )
            )
        )
    }
}
