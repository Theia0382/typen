package com.starpiece.docunote.domain.editor.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.DefaultUndoStack
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * `EditorEngineImpl.execute(DeletePage)` 의 (b) 경로 (자식 승계 / 무자식) 를 실
 * [LayoutEngineImpl] 로 경유하는 통합 가드.
 *
 * # 책임
 *
 * [com.starpiece.docunote.domain.editor.EditorEngineImplDeletePageTest] 의 무자식 케이스는
 * `StubLayoutEngine` 으로 충분히 검증 가능하지만, 자식 보유 [PermanentPage] 삭제((b) 경로)는
 * `LayoutEngine.promote` 가 실제로 paragraph 를 이관해야 의미 있는 검증이 된다 —
 * `StubLayoutEngine.promote` 의 단순화된 시뮬레이션(빈 flow 반환)으로는 승계된 paragraph 내용을
 * 검증할 수 없다. 본 파일은 [LayoutEngineV2Fixtures.overflowDocumentSingleChild] (Auto-Creation
 * 오버플로 fixture — 단일 진실 공급원, 4 fit/page + 6 paragraph → 자식 1 개) 를 실
 * [LayoutEngineImpl] 로 경유시켜 T16 (자식 승계 삭제) / T20(b) (Undo 왕복) / T30 (fit 경계
 * offset 대상 해상 규약) 을 봉인한다. T22(해당분 — (b) 커서 착지 3 케이스)는 본 파일의 T16
 * (승계 페이지 선두) 과
 * [com.starpiece.docunote.domain.editor.EditorEngineImplDeletePageTest] 의 T17 (무자식 다음
 * 페이지 선두 / 마지막 삭제 → document end) 이 나눠 봉인한다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` import 0 — 실 [LayoutEngineImpl] + Mock [MockTextMeasurement] /
 * [MockSingleLineBreaker] 만 사용.
 */
class EditorEngineImplRealLayoutEngineDeletePageIntegrationTest {

    private lateinit var layoutEngine: LayoutEngineImpl
    private lateinit var undoStack: DefaultUndoStack
    private lateinit var editorEngine: EditorEngineImpl

    @Before
    fun setUp() {
        layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default()
        )
        undoStack = DefaultUndoStack()
        editorEngine = EditorEngineImpl(layoutEngine = layoutEngine, undoStack = undoStack)
    }

    // =================================================================================
    // T16 — DeletePage (b) — 자식 보유 PermanentPage 삭제
    // =================================================================================

    /**
     * 자식 [EphemeralPage] 1 개를 보유한 [PermanentPage] 를 대상으로 `DeletePage` 를 dispatch
     * 하면, 첫 자식이 [LayoutEngine.promote] 로 격상되어 그 PageId(I-FP3)를 승계한 채 남고
     * 원래 부모(자기 fit 분량 P1~P4)는 완전히 제거된다 — 총 페이지 수 −1, Permanent 수 불변
     * (1→1), 소멸하는 것은 부모가 표시하던 fit 분량뿐.
     */
    @Test
    fun `T16 - 자식 보유 PermanentPage 삭제는 첫 자식을 격상 승계하고 부모를 제거한다`() {
        val (rawDocument, parentId) = LayoutEngineV2Fixtures.overflowDocumentSingleChild()
        val materializedDocument = layoutEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == parentId } as PermanentPage
        // non-vacuity 선행 단언 — fixture 가 실제로 자식 1 개를 형성했는지.
        assertThat(parent.ephemeralPageIds).hasSize(1)
        val childId = parent.ephemeralPageIds.single()
        val child = materializedDocument.pages.first { it.id == childId } as EphemeralPage
        assertThat(child.flowRange.startParaIndex).isEqualTo(4)
        assertThat(child.flowRange.endParaIndex).isEqualTo(6)

        val cursor = Cursor(
            pageId = parentId,
            paragraphId = parent.flow.paragraphs.first().id,
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = materializedDocument,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        // 총 페이지 수 −1 (2 → 1), Permanent 수 불변 (1 → 1 — child 가 promoted 로 대체).
        assertThat(result.document.pages).hasSize(1)
        val survivor = result.document.pages.single()
        assertThat(survivor).isInstanceOf(PermanentPage::class.java)
        survivor as PermanentPage
        // I-FP3 — PageId 승계.
        assertThat(survivor.id).isEqualTo(childId)
        assertThat(survivor.ephemeralPageIds).isEmpty()
        // 승계 내용 — 자식이 표시하던 P5/P6 그대로 (부모의 fit 분량 P1~P4 는 소멸).
        assertThat(survivor.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } })
            .containsExactly("P5", "P6")
            .inOrder()
        // 커서 — 승계 페이지 첫 paragraph 선두 (T22 해당분).
        assertThat(result.cursor.pageId).isEqualTo(childId)
        assertThat(result.cursor.paragraphId).isEqualTo(survivor.flow.paragraphs.first().id)
        assertThat(result.cursor.charOffset).isEqualTo(0)
        assertThat(result.selection.isCollapsed).isTrue()
    }

    // =================================================================================
    // T20(b) — 실엔진 DeletePage (b) → Undo 왕복
    // =================================================================================

    /**
     * (b) 경로 삭제 성공 후 `Undo` dispatch 시, 페이지 수·자식 chain·PageId·paragraph 구성이
     * 삭제 직전 상태로 복원되고 cursor/selection 도 원본 그대로 복원된다.
     */
    @Test
    fun `T20b - 자식 승계 삭제 후 Undo 는 페이지 수 자식 chain PageId paragraph 를 복원한다`() {
        val (rawDocument, parentId) = LayoutEngineV2Fixtures.overflowDocumentSingleChild()
        val materializedDocument = layoutEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == parentId } as PermanentPage
        val childId = parent.ephemeralPageIds.single()

        val cursor = Cursor(
            pageId = parentId,
            paragraphId = parent.flow.paragraphs.first().id,
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val afterDelete = editorEngine.execute(
            document = materializedDocument,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage
        )
        assertThat(afterDelete.outcome).isEqualTo(ExecutionOutcome.Success)
        // non-vacuity 선행 단언 — Undo 가 아무것도 안 해도 우연히 통과하지 않도록.
        assertThat(afterDelete.document.pages.any { it.id == parentId }).isFalse()

        val afterUndo = editorEngine.execute(
            document = afterDelete.document,
            cursor = afterDelete.cursor,
            selection = afterDelete.selection,
            command = EditorCommand.Undo
        )

        assertThat(afterUndo.outcome).isEqualTo(ExecutionOutcome.Success)
        // cursor / selection — 삭제 직전(원본) 값 그대로 복원 (스냅샷은 dispatch 직전 캡처).
        assertThat(afterUndo.cursor).isEqualTo(cursor)
        assertThat(afterUndo.selection).isEqualTo(selection)

        // 페이지 수 복원.
        assertThat(afterUndo.document.pages.size).isEqualTo(materializedDocument.pages.size)
        assertThat(afterUndo.document.pages.map { it.id }.toSet())
            .isEqualTo(materializedDocument.pages.map { it.id }.toSet())

        // 자식 chain 복원.
        val restoredParent = afterUndo.document.pages.first { it.id == parentId } as PermanentPage
        assertThat(restoredParent.ephemeralPageIds).isEqualTo(parent.ephemeralPageIds)
        val restoredChild = afterUndo.document.pages.first { it.id == childId } as EphemeralPage
        val originalChild = materializedDocument.pages.first { it.id == childId } as EphemeralPage
        assertThat(restoredChild.flowRange).isEqualTo(originalChild.flowRange)

        // paragraph 구성 복원 (id + text).
        assertThat(restoredParent.flow.paragraphs.map { it.id })
            .isEqualTo(parent.flow.paragraphs.map { it.id })
        assertThat(restoredParent.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } })
            .isEqualTo(parent.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } })
    }

    // =================================================================================
    // T30 — fit 경계 offset 대상 해상 (R17)
    // =================================================================================

    /**
     * 커서가 owner 의 fit 경계 tuple (= 첫 자식 [EphemeralPage.flowRange] 의 start 와 동일
     * tuple) 에 있을 때: (1) [LayoutEngine.resolveCaretPosition] 은 규약대로 후행(자식)
     * 페이지로 해상하고, 경계 바로 앞(owner 자신의 fit 마지막 paragraph 끝)은 owner 로
     * 해상된다(대조군). (2) 그 경계 커서로 `DeletePage` 를 dispatch 하면 (b) 경로가 아니라
     * (c) 경로((EphemeralPage 미구현 분기)로 진입한다 — (b) 경로였다면
     * [ExecutionOutcome.Success] 로 조용히 부모 전체가 삭제됐을 것이므로, [NotImplementedError]
     * 가 곧 "반대 경로 미발동"의 증거다.
     */
    @Test
    fun `T30 - fit 경계 offset 는 후행 자식 페이지로 해상되고 b 경로는 발동하지 않는다`() {
        val (rawDocument, parentId) = LayoutEngineV2Fixtures.overflowDocumentSingleChild()
        val materializedDocument = layoutEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == parentId } as PermanentPage
        val childId = parent.ephemeralPageIds.single()
        val child = materializedDocument.pages.first { it.id == childId } as EphemeralPage
        val boundaryParagraph = parent.flow.paragraphs[child.flowRange.startParaIndex]

        // (1) 경계 tuple 자체 — 후행(자식) 페이지로 해상.
        val boundaryCaret = layoutEngine.resolveCaretPosition(
            document = materializedDocument,
            paragraphId = boundaryParagraph.id,
            charOffset = child.flowRange.startCharInPara
        )
        assertThat(boundaryCaret).isNotNull()
        assertThat(boundaryCaret!!.pageId).isEqualTo(childId)

        // 대조군 — 경계 바로 앞(owner 자신의 fit 마지막 paragraph 끝)은 owner 로 해상.
        val ownerLastFitParagraph = parent.flow.paragraphs[child.flowRange.startParaIndex - 1]
        val ownerLastFitCharOffset = ownerLastFitParagraph.runs.sumOf { it.text.length }
        val ownerCaret = layoutEngine.resolveCaretPosition(
            document = materializedDocument,
            paragraphId = ownerLastFitParagraph.id,
            charOffset = ownerLastFitCharOffset
        )
        assertThat(ownerCaret).isNotNull()
        assertThat(ownerCaret!!.pageId).isEqualTo(parentId)

        // (2) 반대 경로 미발동 — 경계 커서의 DeletePage 는 (c) 미구현 분기(NotImplementedError)
        // 로 귀결되어야 한다. (b) 경로(Success)로 귀결되면 이는 R17 오삭제 재발이다.
        val boundaryCursor = Cursor(
            pageId = parentId,
            paragraphId = boundaryParagraph.id,
            charOffset = child.flowRange.startCharInPara
        )
        val boundarySelection = Selection.collapsed(boundaryCursor)
        try {
            val result = editorEngine.execute(
                document = materializedDocument,
                cursor = boundaryCursor,
                selection = boundarySelection,
                command = EditorCommand.DeletePage
            )
            fail(
                "경계 커서의 DeletePage 는 (c) 미구현 분기(NotImplementedError)로 귀결돼야 한다 " +
                    "— (b) 경로 Success 로 귀결되면 R17 오삭제 재발 (outcome=${result.outcome})"
            )
        } catch (e: NotImplementedError) {
            assertThat(e.message).contains(childId.raw)
        }
    }
}
