package com.starpiece.typen.domain.editor.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockMultiLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.PromotionFixtures
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON
import com.starpiece.typen.domain.editor.fixtures.caretOf
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.platform.logging.api.testing.RecordingLogger
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * `EditorEngineImpl.execute(DeletePage)` 의 (b)/(c) 경로 (자식 승계 / 무자식 / EphemeralPage
 * char-level 삭제) 를 실 [LayoutEngineImpl] 로 경유하는 통합 가드.
 *
 * # 책임
 *
 * [com.starpiece.typen.domain.editor.EditorEngineImplDeletePageTest] /
 * [com.starpiece.typen.domain.editor.EditorEngineImplDeletePageEphemeralTest] 의
 * `StubLayoutEngine` 기반 케이스는 `promote` · `resolveCaretPosition` 이 실제 fit 계산 없이
 * 단순화된 응답을 돌려주므로 fit · 밴드 경계를 표현할 수 없다. (b) 경로는 `LayoutEngine.promote` 가
 * 실제로 paragraph 를 이관해야 의미 있는 검증이 되고, (c) 경로는 실제 fit 이 만든 밴드
 * `flowRange` 를 지워야 가드가 무의미해지지 않는다.
 * 본 파일은 [LayoutEngineV2Fixtures.overflowDocumentSingleChild] / [LayoutEngineV2Fixtures.overflowDocument]
 * (Auto-Creation 오버플로 fixture — 단일 진실 공급원) 와, 단일 paragraph 가 페이지 높이를
 * 초과해 char-level [com.starpiece.typen.document.model.FlowRange] 로 분할되는
 * [MockMultiLineBreaker] 조합 fixture 를 실 [LayoutEngineImpl] 로 경유시켜 T16/T20(b)/T30
 * ((b) 경로) 와 T18/T20(c)/T22(해당분) ((c) 경로) 를 봉인한다. T22 의 (b) 분은 본 파일의 T16
 * (승계 페이지 선두) 과 [com.starpiece.typen.domain.editor.EditorEngineImplDeletePageTest]
 * 의 T17 (무자식 다음 페이지 선두 / 마지막 삭제 → document end) 이 나눠 봉인한다.
 *
 * 삭제 대상은 명령이 싣는 `PageId` 다(커서 · selection 은 대상 해상에 쓰이지 않는다, editor
 * Spec §8.7.1). 커서가 보이는 페이지를 지우는 시나리오는 그 페이지를 커서 지점의 caret 질의
 * (`LayoutEngine.resolveCaretPosition` 의 pageId)로 구해 싣는다 — 단언은 삭제 결과(페이지 ·
 * 텍스트 · 커서)의 리터럴이다. `SelectPageText` 로 만든 비-collapsed 선택의 표시 페이지가 boundary
 * focus cursor 가 아니라 anchorPoint(document-order 시작점)의 페이지(parent)임은 전체 선택 결과로
 * 관측하고(다시 전체 선택하면 이미 전부 선택된 NoOp, 접은 뒤 전체 선택하면 parent 범위), 그
 * parent 를 실은 `DeletePage` 가 자식 승계 경로로 parent fit 만 지움을 본다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` import 0 — 실 [LayoutEngineImpl] + Mock [MockTextMeasurement] /
 * [MockSingleLineBreaker] / [MockMultiLineBreaker] 만 사용.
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
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        undoStack = DefaultUndoStack()
        editorEngine = EditorEngineImpl(layoutEngine = layoutEngine, undoStack = undoStack, pageTranslation = DefaultElementPageTranslation())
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
            paragraphId = parent.flow.paragraphs.first().id,
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = materializedDocument,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage(layoutEngine.caretOf(materializedDocument, cursor)!!.pageId)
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
        assertThat(result.cursor.paragraphId).isEqualTo(survivor.flow.paragraphs.first().id)
        assertThat(result.cursor.charOffset).isEqualTo(0)
        assertThat(result.selection.isCollapsed).isTrue()
        // 표시 권위 — 승계 페이지(childId, I-FP3 로 PageId 승계)로 재산출된다(ADR-0037).
        assertThat(
            layoutEngine.resolveCaretPosition(
                result.document,
                result.cursor.paragraphId,
                result.cursor.charOffset,
                result.cursor.affinity
            )
                ?.pageId
        ).isEqualTo(childId)
    }

    /**
     * (b) 경로의 **다자식** 케이스 + overlays 파괴/복원 + R3(생존 페이지 질의 정상) 봉인.
     *
     * `PageStructureEditing.deletePagePermanent` KDoc 은 "[target] 이 자식을 몇 개 보유했든 첫 자식 1 회 격상
     * 호출로 자식 0 상태에 도달한다"([LayoutEngine.promote] 가 후행 형제 전량을 함께 이관)를
     * 하중 있는 계약으로 선언하는데, T16 fixture 는 자식이 정확히 1 개라 그 계약을 측정하지
     * 못한다. 본 가드는 자식 2 개 fixture 로 그 계약을 직접 태운다.
     *
     * 함께 봉인하는 축:
     * - **overlays 파괴**: 부모가 보유한 overlay 는 부모와 함께 소멸한다 (삭제 전 존재 →
     *   삭제 후 어느 생존 page 의 overlays 에도 없음, non-vacuity 선행 단언 포함).
     * - **overlays 복원**: `Undo` 는 [com.starpiece.typen.domain.editor.DocumentSnapshot]
     *   전량 복원이므로 그 overlay 가 원 page 로 되돌아온다 (M8 실기기 항목의 자동 대응축).
     * - **R3**: 삭제 직후 생존 페이지에 대한 `resolveCaretPosition` 질의가 삭제 **후** 기준으로
     *   정상 산출된다 (제거된 페이지의 stale 레이아웃 캐시가 질의를 오염시키지 않는다).
     */
    @Test
    fun `T16 확장 - 다자식 PermanentPage 삭제는 1회 격상으로 자식0에 도달하고 overlays 를 파괴한다`() {
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val paragraphs = (1..10).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }
        val overlay = PromotionFixtures.newStrokeOverlay()
        val parentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = settings,
            overlays = listOf(overlay),
            flow = TextFlow(paragraphs = paragraphs),
            ephemeralPageIds = emptyList()
        )
        val parentId = parentPage.id
        val materializedDocument =
            layoutEngine.layoutDocument(LayoutEngineV2Fixtures.document(pages = listOf(parentPage)))
        val parent = materializedDocument.pages.first { it.id == parentId } as PermanentPage

        // non-vacuity 선행 단언 — 자식 2 개 ∧ overlay 실재.
        assertThat(parent.ephemeralPageIds).hasSize(2)
        assertThat(parent.overlays.map { it.id }).containsExactly(overlay.id)
        val firstChildId = parent.ephemeralPageIds.first()
        val secondChildId = parent.ephemeralPageIds[1]

        val cursor = Cursor(
            paragraphId = parent.flow.paragraphs.first().id,
            charOffset = 0
        )
        val result = editorEngine.execute(
            document = materializedDocument,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.DeletePage(layoutEngine.caretOf(materializedDocument, cursor)!!.pageId)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        // 1 회 격상으로 자식 0 도달 — 부모 제거 후 promoted 1 개 + 그 자식 chain 만 남는다.
        assertThat(result.document.pages.any { it.id == parentId }).isFalse()
        val promoted = result.document.pages.filterIsInstance<PermanentPage>().single()
        assertThat(promoted.id).isEqualTo(firstChildId) // I-FP3 승계.
        // 후행 형제(2 번째 자식)는 소멸하지 않고 promoted 아래로 이관된다 (id pool 재사용).
        assertThat(result.document.pages.map { it.id }).contains(secondChildId)
        // 부모 fit 분량(P1~P4)만 소멸.
        assertThat(promoted.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } })
            .containsExactly("P5", "P6", "P7", "P8", "P9", "P10")
            .inOrder()

        // overlays 파괴 — 어느 생존 page 도 그 ElementId 를 보유하지 않는다.
        assertThat(result.document.pages.flatMap { page -> page.overlays.map { it.id } })
            .doesNotContain(overlay.id)

        // R3 — 생존 페이지 질의가 삭제 후 기준으로 정상 산출.
        val survivingCaret = layoutEngine.resolveCaretPosition(
            document = result.document,
            paragraphId = promoted.flow.paragraphs.first().id,
            charOffset = 0,
            affinity = CursorAffinity.Downstream
        )
        assertThat(survivingCaret).isNotNull()
        assertThat(survivingCaret!!.pageId).isEqualTo(promoted.id)

        // overlays 복원 — Undo 는 snapshot 전량 복원.
        val afterUndo = editorEngine.execute(
            document = result.document,
            cursor = result.cursor,
            selection = result.selection,
            command = EditorCommand.Undo
        )
        assertThat(afterUndo.outcome).isEqualTo(ExecutionOutcome.Success)
        val restoredParent = afterUndo.document.pages.first { it.id == parentId } as PermanentPage
        assertThat(restoredParent.overlays.map { it.id }).containsExactly(overlay.id)
        assertThat(restoredParent.overlays.single().bounds).isEqualTo(overlay.bounds)
    }

    /**
     * 연속 입력 묶음 제외(명령 속성 `traits().bufferable = false`) 봉인 — 타이핑 직후 `DeletePage` →
     * `Undo` 1 회가 **삭제만** 되돌리고 직전 타이핑은 유지한다 (구조 변경 명령은 타이핑 group 에
     * 흡수되지 않는 별도 entry).
     *
     * `traits()` 의 `DeletePage` 행은 `else` 없는 `when` 이라 **누락**은 컴파일러가 잡고, **값**은
     * `CommandTraitsTest` 의 속성 표가 리터럴로 고정한다. 이 테스트는 그 값이 실 레이아웃 엔진 위의
     * Undo 묶음 행동으로 이어지는지를 고정한다.
     */
    @Test
    fun `타이핑 직후 DeletePage 의 Undo 1회는 삭제만 되돌리고 직전 타이핑은 유지한다`() {
        val (rawDocument, parentId) = LayoutEngineV2Fixtures.overflowDocumentSingleChild()
        val materializedDocument = layoutEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == parentId } as PermanentPage
        val firstParagraph = parent.flow.paragraphs.first()

        val cursor = Cursor(paragraphId = firstParagraph.id, charOffset = 2)
        val afterTyping = editorEngine.execute(
            document = materializedDocument,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.InsertText("X")
        )
        assertThat(afterTyping.outcome).isEqualTo(ExecutionOutcome.Success)
        val typedText = { doc: com.starpiece.typen.document.model.Document ->
            (doc.pages.first { it.id == parentId } as PermanentPage)
                .flow.paragraphs.first().runs.joinToString("") { it.text }
        }
        // non-vacuity 선행 단언 — 타이핑이 실제로 반영됐다.
        assertThat(typedText(afterTyping.document)).isEqualTo("P1X")

        val afterDelete = editorEngine.execute(
            document = afterTyping.document,
            cursor = afterTyping.cursor,
            selection = afterTyping.selection,
            command = EditorCommand.DeletePage(layoutEngine.caretOf(afterTyping.document, afterTyping.cursor)!!.pageId)
        )
        assertThat(afterDelete.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(afterDelete.document.pages.any { it.id == parentId }).isFalse()

        val afterUndo = editorEngine.execute(
            document = afterDelete.document,
            cursor = afterDelete.cursor,
            selection = afterDelete.selection,
            command = EditorCommand.Undo
        )

        assertThat(afterUndo.outcome).isEqualTo(ExecutionOutcome.Success)
        // 삭제만 되돌아왔다 — 페이지 복원 ∧ 직전 타이핑("X") 유지.
        assertThat(afterUndo.document.pages.any { it.id == parentId }).isTrue()
        assertThat(typedText(afterUndo.document)).isEqualTo("P1X")
    }

    // =================================================================================
    // T20(b) — 실엔진 DeletePage (b) → Undo 왕복
    // =================================================================================

    /**
     * (b) 경로 삭제 성공 후 `Undo` dispatch 시, 페이지 수·자식 chain·PageId·paragraph 구성이
     * 삭제 직전 상태로 복원되고 cursor 도 원본 그대로 복원된다. selection 은 그 cursor 에서
     * collapsed 로 복원된다 (삭제 직전 selection 이 이미 collapsed 였으므로 값은 동일).
     */
    @Test
    fun `T20b - 자식 승계 삭제 후 Undo 는 페이지 수 자식 chain PageId paragraph 를 복원한다`() {
        val (rawDocument, parentId) = LayoutEngineV2Fixtures.overflowDocumentSingleChild()
        val materializedDocument = layoutEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == parentId } as PermanentPage
        val childId = parent.ephemeralPageIds.single()

        val cursor = Cursor(
            paragraphId = parent.flow.paragraphs.first().id,
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val afterDelete = editorEngine.execute(
            document = materializedDocument,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage(layoutEngine.caretOf(materializedDocument, cursor)!!.pageId)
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
        // cursor — 삭제 직전(원본) 값 그대로 복원 (스냅샷은 dispatch 직전 캡처). selection 은
        // 그 cursor 에서 collapsed 로 복원 (삭제 직전 selection 이 이미 collapsed 였으므로
        // 값은 동일).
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
     * 해상된다(대조군). (2) 그 경계 커서가 보이는 자식을 실은 `DeletePage` 는 (b) 경로가 아니라
     * (c) 경로로 진입해 [ExecutionOutcome.Success] 로 귀결된다 — owner
     * [PermanentPage]([parentId]) 는 제거되지 않고 그대로 생존하며(자식 승계 promote 도
     * 미호출), 오직 그 자식이 표시하던 P5/P6 콘텐츠만 owner flow 에서 소멸한다. (b) 경로였다면
     * owner 자체가 제거되고 자식이 그 PageId 를 승계했을 것이므로, owner 의 생존이 곧
     * "반대 경로 미발동"의 증거다.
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
            charOffset = child.flowRange.startCharInPara,
            affinity = CursorAffinity.Downstream
        )
        assertThat(boundaryCaret).isNotNull()
        assertThat(boundaryCaret!!.pageId).isEqualTo(childId)

        // 대조군 — 경계 바로 앞(owner 자신의 fit 마지막 paragraph 끝)은 owner 로 해상.
        val ownerLastFitParagraph = parent.flow.paragraphs[child.flowRange.startParaIndex - 1]
        val ownerLastFitCharOffset = ownerLastFitParagraph.runs.sumOf { it.text.length }
        val ownerCaret = layoutEngine.resolveCaretPosition(
            document = materializedDocument,
            paragraphId = ownerLastFitParagraph.id,
            charOffset = ownerLastFitCharOffset,
            affinity = CursorAffinity.Downstream
        )
        assertThat(ownerCaret).isNotNull()
        assertThat(ownerCaret!!.pageId).isEqualTo(parentId)

        // (2) 반대 경로 미발동 — 경계 커서가 보이는 자식(childId)을 지우면 (c) 경로로 귀결되어
        // owner(parentId) 가 생존해야 한다. (b) 경로로 귀결되면(=owner 소멸) 밴드 삭제가 owner
        // 삭제로 번진 것이다.
        val boundaryCursor = Cursor(
            paragraphId = boundaryParagraph.id,
            charOffset = child.flowRange.startCharInPara
        )
        val boundarySelection = Selection.collapsed(boundaryCursor)

        val result = editorEngine.execute(
            document = materializedDocument,
            cursor = boundaryCursor,
            selection = boundarySelection,
            command = EditorCommand.DeletePage(childId)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        // owner(parentId) 생존 — (b) 경로였다면 이 PageId 는 문서에서 제거됐을 것이다.
        assertThat(result.document.pages.any { it.id == parentId }).isTrue()
        // Permanent 수 불변(1) — (c) 는 promotion 없음(D1(c)), 신규 PermanentPage 0.
        assertThat(result.document.pages.filterIsInstance<PermanentPage>()).hasSize(1)
        // AC2(a) — 밴드가 실제로 사라진다. 이 fixture 는 sc==0 ∧ 케이스④(flow 끝) 조합이라
        // 선행 break 를 소비하지 않으면 빈 잔여 paragraph 가 owner 를 다시 포화시켜
        // EphemeralPage 가 즉시 재생성되고 페이지 수가 그대로 남는다 — 즉 본 이슈의 원 증상
        // ("삭제해도 페이지가 줄지 않음")이 삭제 경로에서 재현된다. 이 단언이 그 재발 봉인이다.
        assertThat(materializedDocument.pages).hasSize(2)
        assertThat(result.document.pages).hasSize(1)
        assertThat(
            result.document.pages.filterIsInstance<PermanentPage>().single().ephemeralPageIds
        ).isEmpty()
        // owner 가 표시하던 P5/P6 콘텐츠는 소멸 — 생존 owner 의 paragraph 들 중 "P5"/"P6" 텍스트
        // 는 더 이상 존재하지 않는다(P1~P4 만 남거나, autoCreate 가 재구성한 빈 접합 paragraph).
        val survivingOwner = result.document.pages.first { it.id == parentId } as PermanentPage
        assertThat(
            survivingOwner.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } }
        ).containsNoneOf("P5", "P6")
    }

    // =================================================================================
    // T18 — DeletePage (c) 경계 4 케이스 + T22(해당분) — (c) 커서 착지
    // =================================================================================

    /**
     * T18 케이스 ②+③ — sc==0 (head 잔여 빈 runs) ∧ ec==0 ∧ ep<size (끝 경계 paragraph 전체가
     * tail 로 접합). [LayoutEngineV2Fixtures.overflowDocument] (10 paragraph, 4 fit/page →
     * 자식 2 개: 1 번째 [4,8), 2 번째 [8,10)) 의 **첫 번째(중간) 자식**을 삭제 대상으로 삼는다 —
     * 자식이 flow 끝이 아닌 중간에 있어야 ec==0 이면서 ep(8) < paragraphs.size(10) 조건이
     * 성립한다.
     *
     * 삭제 후: P5~P8(자식이 표시하던 4 개 paragraph)이 소멸하고, head(P5, sc=0 이라 빈 runs)와
     * tail(P9, ec=0 이라 전체)이 [com.starpiece.typen.domain.editor.engine.ParagraphRunEdits.mergeContent] 로 접합되어 P5 의
     * [ParagraphId] 를 승계한 채 "P9" 콘텐츠를 담는다 (§2.1.4 접합 규칙). owner flow 는
     * [P1,P2,P3,P4,(P5 id·"P9" 콘텐츠),P10] 6 개로 줄고, 자식 chain 은 표준 reflow
     * (Auto-Disposal + Auto-Creation) 가 전체 재계산해 1 개로 수렴(6 개 남은 paragraph 중
     * 처음 4 개만 owner fit)한다 — Auto-Creation 의 id pool 재사용(ADR-0025)으로 새 자식은
     * 원래 1 번째 자식의 [com.starpiece.typen.document.PageId] 를 그대로
     * 승계한다.
     */
    @Test
    fun `T18 - 케이스 2와3 중간 자식 삭제는 head와 끝경계paragraph를 접합하고 chain을 재계산한다`() {
        val (rawDocument, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val materializedDocument = layoutEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == parentId } as PermanentPage
        assertThat(parent.ephemeralPageIds).hasSize(2)
        val firstChildId = parent.ephemeralPageIds[0]
        val firstChild = materializedDocument.pages.first { it.id == firstChildId } as EphemeralPage
        // non-vacuity 선행 단언 — 정확히 case②+③ 조건(sc==0, ec==0, ep<size).
        assertThat(firstChild.flowRange.startParaIndex).isEqualTo(4)
        assertThat(firstChild.flowRange.startCharInPara).isEqualTo(0)
        assertThat(firstChild.flowRange.endParaIndex).isEqualTo(8)
        assertThat(firstChild.flowRange.endCharInPara).isEqualTo(0)
        assertThat(firstChild.flowRange.endParaIndex).isLessThan(parent.flow.paragraphs.size)

        val p5Paragraph = parent.flow.paragraphs[4]
        assertThat(p5Paragraph.runs.joinToString("") { it.text }).isEqualTo("P5")

        val cursor = Cursor(
            paragraphId = p5Paragraph.id,
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = materializedDocument,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage(layoutEngine.caretOf(materializedDocument, cursor)!!.pageId)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        val survivingOwner = result.document.pages.first { it.id == parentId } as PermanentPage
        // 콘텐츠 정합 — P5~P8 소멸, P9 는 P5 의 ParagraphId 를 승계한 채 생존.
        assertThat(survivingOwner.flow.paragraphs.map { it.id })
            .containsExactly(
                parent.flow.paragraphs[0].id,
                parent.flow.paragraphs[1].id,
                parent.flow.paragraphs[2].id,
                parent.flow.paragraphs[3].id,
                p5Paragraph.id,
                parent.flow.paragraphs[9].id
            )
            .inOrder()
        assertThat(survivingOwner.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } })
            .containsExactly("P1", "P2", "P3", "P4", "P9", "P10")
            .inOrder()
        // Permanent 수 불변(1) — (c) 는 promotion 없음.
        assertThat(result.document.pages.filterIsInstance<PermanentPage>()).hasSize(1)
        // 자식 chain 재계산 — 6 paragraph 중 4 개만 owner fit, 나머지 2 개(joined+P10)가 1 개
        // 자식으로 수렴 (원래 1 번째 자식 id 재사용 — Auto-Creation pool 순번 정책).
        val newChildIds = survivingOwner.ephemeralPageIds
        assertThat(newChildIds).hasSize(1)
        assertThat(newChildIds.single()).isEqualTo(firstChildId)

        // T22(해당분) — 접합점 커서: P5 의 id, charOffset 0 (head 잔여 길이 = sc = 0).
        assertThat(result.cursor.paragraphId).isEqualTo(p5Paragraph.id)
        assertThat(result.cursor.charOffset).isEqualTo(0)
        assertThat(result.selection.isCollapsed).isTrue()
        // 표시 권위 — 접합점은 재계산된 자식 chain 의 유일 자식(firstChildId, id pool 재사용)
        // 으로 재산출된다(ADR-0037).
        assertThat(
            layoutEngine.resolveCaretPosition(
                result.document,
                result.cursor.paragraphId,
                result.cursor.charOffset,
                result.cursor.affinity
            )
                ?.pageId
        ).isEqualTo(firstChildId)
    }

    /**
     * T20(c) — (c) 경로 삭제 성공 후 Undo 왕복. 위 케이스②+③ 시나리오를 재사용해 삭제 →
     * Undo 시 owner flow(paragraph id·텍스트 전량) / 자식 chain(원래 2 개) / 페이지 수가 삭제
     * 직전 상태로 완전 복원됨을 검증한다.
     */
    @Test
    fun `T20c - 중간 자식 삭제 후 Undo 는 owner flow 자식 chain 페이지 수를 복원한다`() {
        val (rawDocument, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val materializedDocument = layoutEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == parentId } as PermanentPage
        val firstChildId = parent.ephemeralPageIds[0]
        val p5Paragraph = parent.flow.paragraphs[4]

        val cursor = Cursor(paragraphId = p5Paragraph.id, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val afterDelete = editorEngine.execute(
            document = materializedDocument,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage(layoutEngine.caretOf(materializedDocument, cursor)!!.pageId)
        )
        assertThat(afterDelete.outcome).isEqualTo(ExecutionOutcome.Success)
        // non-vacuity 선행 단언 — Undo 가 아무것도 안 해도 우연히 통과하지 않도록.
        assertThat(afterDelete.document.pages.size).isNotEqualTo(materializedDocument.pages.size)

        val afterUndo = editorEngine.execute(
            document = afterDelete.document,
            cursor = afterDelete.cursor,
            selection = afterDelete.selection,
            command = EditorCommand.Undo
        )

        assertThat(afterUndo.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(afterUndo.cursor).isEqualTo(cursor)
        assertThat(afterUndo.selection).isEqualTo(selection)

        assertThat(afterUndo.document.pages.size).isEqualTo(materializedDocument.pages.size)
        assertThat(afterUndo.document.pages.map { it.id }.toSet())
            .isEqualTo(materializedDocument.pages.map { it.id }.toSet())

        val restoredParent = afterUndo.document.pages.first { it.id == parentId } as PermanentPage
        assertThat(restoredParent.ephemeralPageIds).isEqualTo(parent.ephemeralPageIds)
        assertThat(restoredParent.flow.paragraphs.map { it.id })
            .isEqualTo(parent.flow.paragraphs.map { it.id })
        assertThat(restoredParent.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } })
            .isEqualTo(parent.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } })
    }

    /**
     * T18 케이스 ① — sc>0 ∧ ec>0 (양측 mid-paragraph). 단일 paragraph(50 자, 5 line ×
     * [MockMultiLineBreaker])가 페이지 높이(100,000 EMU, 2 line/page)를 초과해 char-level
     * [com.starpiece.typen.document.model.FlowRange] 로 분할된 첫 자식(chars
     * [20,40), 2 번째 line 묶음)을 삭제 대상으로 삼는다 — `startParaIndex == endParaIndex == 0`
     * (paragraph 가 하나뿐이라 head/tail split 이 동일 원본 paragraph 위에서 독립 수행된다).
     * 삭제 후 owner 는 단일 paragraph(원본 [0,20) + [40,50) 접합, 원본 id 승계) 만 보유한다.
     */
    @Test
    fun `T18 - 케이스1 양측mid-paragraph 삭제는 원본 id를 승계한 채 head와 tail을 접합한다`() {
        val multiLineEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockMultiLineBreaker(linesPerParagraph = 5, lineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val multiLineEditorEngine = EditorEngineImpl(layoutEngine = multiLineEngine, pageTranslation = DefaultElementPageTranslation())
        val (rawDocument, paragraph) = LayoutEngineV2Fixtures.midParagraphBoundaryDocument()
        val page = rawDocument.pages.single()
        val originalText = paragraph.plainText()

        val materializedDocument = multiLineEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == page.id } as PermanentPage
        val children = parent.ephemeralPageIds.map {
            materializedDocument.pages.first { p -> p.id == it } as EphemeralPage
        }
        // non-vacuity 선행 단언 — 2 개 자식(chars [20,40) / [40,50))이 실제로 형성됐는지.
        assertThat(children).hasSize(2)
        val midChild = children[0]
        assertThat(midChild.flowRange.startParaIndex).isEqualTo(0)
        assertThat(midChild.flowRange.startCharInPara).isEqualTo(20)
        assertThat(midChild.flowRange.endParaIndex).isEqualTo(0)
        assertThat(midChild.flowRange.endCharInPara).isEqualTo(40)

        val cursor = Cursor(paragraphId = paragraph.id, charOffset = 25)
        val selection = Selection.collapsed(cursor)

        val result = multiLineEditorEngine.execute(
            document = materializedDocument,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage(multiLineEngine.caretOf(materializedDocument, cursor)!!.pageId)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        val survivingOwner = result.document.pages.first { it.id == page.id } as PermanentPage
        assertThat(survivingOwner.flow.paragraphs).hasSize(1)
        val survivor = survivingOwner.flow.paragraphs.single()
        // id 승계 — head(원본 paragraph 좌측 잔여)가 원본 ParagraphId 를 유지.
        assertThat(survivor.id).isEqualTo(paragraph.id)
        val expectedText = originalText.substring(0, 20) + originalText.substring(40, 50)
        assertThat(survivor.runs.joinToString("") { it.text }).isEqualTo(expectedText)

        // T22(해당분) — 접합점 커서: 원본 paragraph id, charOffset = sc(20).
        assertThat(result.cursor.paragraphId).isEqualTo(paragraph.id)
        assertThat(result.cursor.charOffset).isEqualTo(20)
        assertThat(result.selection.isCollapsed).isTrue()
    }

    /**
     * T18 케이스 ④ — `endParaIndex == paragraphs.size` (flow 끝, 접합 상대 없음). 위와 동일
     * fixture 구성에서 **마지막(2 번째)** 자식(chars [40,50))을 삭제 대상으로 삼는다. 삭제 후
     * owner 는 head 잔여([0,40) 만) 단독 paragraph 를 보유하고, tail 접합은 발생하지 않는다.
     */
    @Test
    fun `T18 - 케이스4 flow끝 삭제는 접합 상대 없이 head 잔여만 남긴다`() {
        val multiLineEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockMultiLineBreaker(linesPerParagraph = 5, lineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val multiLineEditorEngine = EditorEngineImpl(layoutEngine = multiLineEngine, pageTranslation = DefaultElementPageTranslation())
        val (rawDocument, paragraph) = LayoutEngineV2Fixtures.midParagraphBoundaryDocument()
        val page = rawDocument.pages.single()
        val originalText = paragraph.plainText()

        val materializedDocument = multiLineEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == page.id } as PermanentPage
        val children = parent.ephemeralPageIds.map {
            materializedDocument.pages.first { p -> p.id == it } as EphemeralPage
        }
        assertThat(children).hasSize(2)
        val lastChild = children[1]
        // non-vacuity 선행 단언 — flow 끝(paragraphs.size == 1) 도달 확인.
        assertThat(lastChild.flowRange.startParaIndex).isEqualTo(0)
        assertThat(lastChild.flowRange.startCharInPara).isEqualTo(40)
        assertThat(lastChild.flowRange.endParaIndex).isEqualTo(parent.flow.paragraphs.size)
        assertThat(lastChild.flowRange.endCharInPara).isEqualTo(0)

        val cursor = Cursor(paragraphId = paragraph.id, charOffset = 45)
        val selection = Selection.collapsed(cursor)

        val result = multiLineEditorEngine.execute(
            document = materializedDocument,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage(multiLineEngine.caretOf(materializedDocument, cursor)!!.pageId)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        val survivingOwner = result.document.pages.first { it.id == page.id } as PermanentPage
        assertThat(survivingOwner.flow.paragraphs).hasSize(1)
        val survivor = survivingOwner.flow.paragraphs.single()
        assertThat(survivor.id).isEqualTo(paragraph.id)
        assertThat(survivor.runs.joinToString("") { it.text })
            .isEqualTo(originalText.substring(0, 40))

        // 페이지 수는 이 fixture 의 오라클이 아니다 — MockMultiLineBreaker 는 텍스트 길이와
        // 무관하게 항상 linesPerParagraph(5) 개 line 을 만들므로 삭제로 텍스트가 줄어도 줄 수가
        // 그대로다. 관측값을 리터럴로 고정해 그 사실을 코드에 남긴다 (침묵하면 "페이지 수가
        // 안 줄어드는 것이 정상" 으로 오독될 수 있다). 페이지 수 귀결의 오라클은 줄 수가
        // 텍스트에 반응하는 MockSingleLineBreaker 기반 가드들이 소유한다.
        assertThat(materializedDocument.pages).hasSize(3)
        assertThat(result.document.pages).hasSize(3)

        // T22(해당분) — 접합점 커서: 원본 paragraph id, charOffset = sc(40).
        assertThat(result.cursor.paragraphId).isEqualTo(paragraph.id)
        assertThat(result.cursor.charOffset).isEqualTo(40)
        assertThat(result.selection.isCollapsed).isTrue()
    }

    // =================================================================================
    // T-V — SelectPageText 뒤 표시 페이지 (anchorPoint 권위, boundary cursor 아님) 와 그 페이지 삭제
    // =================================================================================

    /**
     * parent 자기 fit 안(char 5)에서 `SelectPageText` 를 실행하면 표시
     * 페이지 전체(anchor=`(para,0)`, focus=`(para,20)` — 경계 tuple)가 선택되고 cursor 는
     * focus 에 놓인다. 그 선택의 표시 페이지(전체 선택이 대상 범위를 정하는 기준)는
     * 그 focus(경계 tuple — 후행 자식으로 자연 해상)가 아니라 선택의 document-order
     * 시작점(anchorPoint, 여기선 anchor 와 같은 `(para,0)`)의 페이지 — 곧 parent 자신 — 이다
     * (editor Spec §24.8). 그 parent 를 실은 `DeletePage` 는 (b) 경로로 귀속되어 parent 의 자기
     * fit 분량(`chars[0,20)`)만 소멸하고 두 자식(`[20,40)`·`[40,50)`)이 승계 체인으로 생존한다.
     */
    @Test
    fun `T-V after SelectPageText the display page is the selection start page, and deleting it keeps both children`() {
        val multiLineEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockMultiLineBreaker(linesPerParagraph = 5, lineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val multiLineEditorEngine = EditorEngineImpl(layoutEngine = multiLineEngine, pageTranslation = DefaultElementPageTranslation())
        // 블록별로 구분되는 50 자 — parent 자기 fit([0,20)="A"x10+"B"x10) / 자식1([20,40)=
        // "C"x10+"D"x10) / 자식2([40,50)="E"x10) 세 조각이 서로 다른 문자라 어느 조각이
        // 소멸·생존했는지 텍스트만으로 판별 가능하다.
        val blockText = "A".repeat(10) + "B".repeat(10) + "C".repeat(10) + "D".repeat(10) + "E".repeat(10)
        val (rawDocument, paragraph) = LayoutEngineV2Fixtures.midParagraphBoundaryDocument(text = blockText)
        val parentPageId = rawDocument.pages.single().id

        val materializedDocument = multiLineEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == parentPageId } as PermanentPage
        val children = parent.ephemeralPageIds.map {
            materializedDocument.pages.first { p -> p.id == it } as EphemeralPage
        }
        // non-vacuity 선행 단언 — 자식 2 개, 첫 자식이 경계 char 20 에서 시작.
        assertThat(children).hasSize(2)
        assertThat(children[0].flowRange.startCharInPara).isEqualTo(20)
        assertThat(materializedDocument.pages).hasSize(3)
        assertThat(materializedDocument.canDeletePage()).isTrue()

        val cursorInParent = Cursor(paragraphId = paragraph.id, charOffset = 5)
        val selectResult = multiLineEditorEngine.execute(
            document = materializedDocument,
            cursor = cursorInParent,
            selection = Selection.collapsed(cursorInParent),
            command = EditorCommand.SelectPageText
        )
        assertThat(selectResult.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(selectResult.selection).isEqualTo(
            Selection(Cursor(paragraph.id, 0), Cursor(paragraph.id, 20))
        )
        assertThat(selectResult.cursor).isEqualTo(selectResult.selection.focus)
        // 표시 페이지가 parent 면 전체 선택 대상 범위가 이 경계 선택 자체라 이미 전부 선택돼 있다.
        assertThat(
            multiLineEditorEngine.execute(
                selectResult.document, selectResult.cursor, selectResult.selection, EditorCommand.SelectPageText
            ).outcome
        ).isEqualTo(ExecutionOutcome.NoOp("SelectPageText already fully selected"))

        val result = multiLineEditorEngine.execute(
            document = selectResult.document,
            cursor = selectResult.cursor,
            selection = selectResult.selection,
            command = EditorCommand.DeletePage(parentPageId)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.document.pages.none { it.id == parentPageId }).isTrue()
        val survivingText = result.document.pages.filterIsInstance<PermanentPage>()
            .joinToString("") { p -> p.flow.paragraphs.joinToString("") { it.plainText() } }
        assertThat(survivingText).isEqualTo("C".repeat(10) + "D".repeat(10) + "E".repeat(10))
    }

    /**
     * 바로 위 테스트에 `CollapseSelection` 을 중간 단계로 끼워 넣은 확장 — `SelectPageText` →
     * `CollapseSelection` → `DeletePage` 3단. `SelectPageText` 결과는 위 테스트와 같은 경계
     * selection(anchor=`(para,0)`, focus=`(para,20)`, cursor=focus)이며, 이 selection 을
     * 접으면 착지는 Document 순서 시작점인 anchor `(para,0)` 이어야 한다 — focus(경계
     * tuple, `charOffset==20`)는 후행 자식 fit 으로 귀속되므로 착지가 cursor 그대로였다면
     * 접힌 뒤 표시 페이지가 parent 가 아니라 첫 자식으로 갈린다. 접기 전후
     * 표시 페이지가 같은 parent 다(불변 — 접기 전 다시 전체 선택하면 이미 전부 선택된 NoOp, 접은 뒤
     * 전체 선택하면 parent 범위). 그 parent 를 실은 `DeletePage` 는 위 테스트와 같은 자식 승계 경로로
     * parent 만 소멸시키고 두 자식이 생존한다.
     */
    @Test
    fun `SelectPageText then CollapseSelection keeps the display page, and deleting it keeps both children`() {
        val multiLineEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockMultiLineBreaker(linesPerParagraph = 5, lineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val multiLineEditorEngine = EditorEngineImpl(layoutEngine = multiLineEngine, pageTranslation = DefaultElementPageTranslation())
        // T-V 와 같은 블록 구분 50 자 fixture — 어느 조각이 소멸·생존했는지 텍스트로 판별.
        val blockText = "A".repeat(10) + "B".repeat(10) + "C".repeat(10) + "D".repeat(10) + "E".repeat(10)
        val (rawDocument, paragraph) = LayoutEngineV2Fixtures.midParagraphBoundaryDocument(text = blockText)
        val parentPageId = rawDocument.pages.single().id

        val materializedDocument = multiLineEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == parentPageId } as PermanentPage
        val children = parent.ephemeralPageIds.map {
            materializedDocument.pages.first { p -> p.id == it } as EphemeralPage
        }
        // non-vacuity 선행 단언 — T-V 와 동일 형상(자식 2 개, 첫 자식이 경계 char 20 에서 시작).
        assertThat(children).hasSize(2)
        assertThat(children[0].flowRange.startCharInPara).isEqualTo(20)
        assertThat(materializedDocument.pages).hasSize(3)
        assertThat(materializedDocument.canDeletePage()).isTrue()

        val cursorInParent = Cursor(paragraphId = paragraph.id, charOffset = 5)
        val selectResult = multiLineEditorEngine.execute(
            document = materializedDocument,
            cursor = cursorInParent,
            selection = Selection.collapsed(cursorInParent),
            command = EditorCommand.SelectPageText
        )
        assertThat(selectResult.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(selectResult.selection).isEqualTo(
            Selection(Cursor(paragraph.id, 0), Cursor(paragraph.id, 20))
        )
        assertThat(selectResult.cursor).isEqualTo(selectResult.selection.focus)

        val selectAllBeforeCollapse = multiLineEditorEngine.execute(
            document = selectResult.document,
            cursor = selectResult.cursor,
            selection = selectResult.selection,
            command = EditorCommand.SelectPageText
        )
        assertThat(selectAllBeforeCollapse.outcome).isEqualTo(ExecutionOutcome.NoOp("SelectPageText already fully selected"))

        val collapseResult = multiLineEditorEngine.execute(
            document = selectResult.document,
            cursor = selectResult.cursor,
            selection = selectResult.selection,
            command = EditorCommand.CollapseSelection
        )
        assertThat(collapseResult.outcome).isEqualTo(ExecutionOutcome.Success)
        val landing = Cursor(paragraph.id, 0)
        assertThat(collapseResult.cursor).isEqualTo(landing)
        assertThat(collapseResult.selection).isEqualTo(Selection.collapsed(landing))

        val selectAllAfterCollapse = multiLineEditorEngine.execute(
            document = collapseResult.document,
            cursor = collapseResult.cursor,
            selection = collapseResult.selection,
            command = EditorCommand.SelectPageText
        )
        assertThat(selectAllAfterCollapse.selection).isEqualTo(
            Selection(Cursor(paragraph.id, 0), Cursor(paragraph.id, 20))
        )

        val result = multiLineEditorEngine.execute(
            document = collapseResult.document,
            cursor = collapseResult.cursor,
            selection = collapseResult.selection,
            command = EditorCommand.DeletePage(parentPageId)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.document.pages.none { it.id == parentPageId }).isTrue()
        val survivingText = result.document.pages.filterIsInstance<PermanentPage>()
            .joinToString("") { p -> p.flow.paragraphs.joinToString("") { it.plainText() } }
        assertThat(survivingText).isEqualTo("C".repeat(10) + "D".repeat(10) + "E".repeat(10))
    }

    /**
     * `SelectPageText` 뒤 `MoveCursor(Coordinate)` 가 contentArea 밖(하단 여백 — y ==
     * contentArea 하한, `RectEMU.contains` 제외)을 찍어 텍스트로 해상되지 않는 갈래 —
     * 위 두 테스트와 같은 경계 selection 을 이 미해상 tap 이 접어도 표시 페이지가
     * 여전히 parent 다. `MoveCursor` 는 히트 실패와 달리 selection 을 접기만 할 뿐
     * 표시 페이지를 바꾸지 않아야 한다 — anchor(문단 시작)가 parent 소유이므로 접힌 뒤에도 parent 를
     * 가리켜야 한다(접힌 뒤 전체 선택하면 parent 범위). 그 parent 를 실은 `DeletePage` 는 parent fit
     * 만 지운다.
     */
    @Test
    fun `MoveCursor Coordinate landing on unresolved bottom margin after SelectPageText keeps the display page at the parent`() {
        val multiLineEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockMultiLineBreaker(linesPerParagraph = 5, lineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val multiLineEditorEngine = EditorEngineImpl(layoutEngine = multiLineEngine, pageTranslation = DefaultElementPageTranslation())
        val blockText = "A".repeat(10) + "B".repeat(10) + "C".repeat(10) + "D".repeat(10) + "E".repeat(10)
        val (rawDocument, paragraph) = LayoutEngineV2Fixtures.midParagraphBoundaryDocument(text = blockText)
        val parentPageId = rawDocument.pages.single().id

        val materializedDocument = multiLineEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == parentPageId } as PermanentPage
        val children = parent.ephemeralPageIds.map {
            materializedDocument.pages.first { p -> p.id == it } as EphemeralPage
        }
        assertThat(children).hasSize(2)
        assertThat(children[0].flowRange.startCharInPara).isEqualTo(20)
        assertThat(materializedDocument.pages).hasSize(3)
        assertThat(materializedDocument.canDeletePage()).isTrue()

        val cursorInParent = Cursor(paragraphId = paragraph.id, charOffset = 5)
        val selectResult = multiLineEditorEngine.execute(
            document = materializedDocument,
            cursor = cursorInParent,
            selection = Selection.collapsed(cursorInParent),
            command = EditorCommand.SelectPageText
        )
        assertThat(selectResult.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(selectResult.selection).isEqualTo(
            Selection(Cursor(paragraph.id, 0), Cursor(paragraph.id, 20))
        )
        assertThat(
            multiLineEditorEngine.execute(
                selectResult.document, selectResult.cursor, selectResult.selection, EditorCommand.SelectPageText
            ).outcome
        ).isEqualTo(ExecutionOutcome.NoOp("SelectPageText already fully selected"))

        // 하단 여백 tap — parent 의 pageSettings 는 margin 0 · heightEmu 100_000 이므로
        // y == 100_000 은 contentArea 상한(exclusive)에 걸려 히트가 텍스트로 해상되지 않는다.
        val tapResult = multiLineEditorEngine.execute(
            document = selectResult.document,
            cursor = selectResult.cursor,
            selection = selectResult.selection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Coordinate(pageId = parentPageId, pointPageLocal = PointEMU(Emu(0L), Emu(100_000L)))
            )
        )
        assertThat((tapResult.outcome as? ExecutionOutcome.NoOp)?.reason)
            .isEqualTo(MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON)
        val landing = Cursor(paragraph.id, 0)
        assertThat(tapResult.cursor).isEqualTo(landing)
        assertThat(tapResult.selection).isEqualTo(Selection.collapsed(landing))

        val selectAllAfterTap = multiLineEditorEngine.execute(
            document = tapResult.document,
            cursor = tapResult.cursor,
            selection = tapResult.selection,
            command = EditorCommand.SelectPageText
        )
        assertThat(selectAllAfterTap.selection).isEqualTo(
            Selection(Cursor(paragraph.id, 0), Cursor(paragraph.id, 20))
        )

        val result = multiLineEditorEngine.execute(
            document = tapResult.document,
            cursor = tapResult.cursor,
            selection = tapResult.selection,
            command = EditorCommand.DeletePage(parentPageId)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.document.pages.none { it.id == parentPageId }).isTrue()
        val survivingText = result.document.pages.filterIsInstance<PermanentPage>()
            .joinToString("") { p -> p.flow.paragraphs.joinToString("") { it.plainText() } }
        assertThat(survivingText).isEqualTo("C".repeat(10) + "D".repeat(10) + "E".repeat(10))
    }

    /**
     * `PageStructureEditing.deletePage` 의 대상 · 유형 · selection · 페이지 수 계측이 정확히 debug 로그 1행으로
     * 남고 대상 페이지 id 8자 접두는 포함하되 paragraph 본문은 새지 않는다 — 이 형상은 마지막
     * 페이지 가드로 강등되지 않아야 로그가 실제로 남는다(`T62`(`EditorEngineImplRunBoundaryLandingTest`)
     * 와 동형 가드).
     */
    @Test
    fun `T70 - DeletePage 는 대상 유형 selection 페이지수를 debug 로그 1행으로 계측하고 본문은 새지 않는다`() {
        val recordingLogger = RecordingLogger()
        val multiLineEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockMultiLineBreaker(linesPerParagraph = 5, lineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val multiLineEditorEngine = EditorEngineImpl(layoutEngine = multiLineEngine, logger = recordingLogger, pageTranslation = DefaultElementPageTranslation())
        val blockText = "A".repeat(10) + "B".repeat(10) + "C".repeat(10) + "D".repeat(10) + "E".repeat(10)
        val (rawDocument, paragraph) = LayoutEngineV2Fixtures.midParagraphBoundaryDocument(text = blockText)
        val parentPageId = rawDocument.pages.single().id
        val materializedDocument = multiLineEngine.layoutDocument(rawDocument)
        assertThat(materializedDocument.canDeletePage()).isTrue()

        val cursorInParent = Cursor(paragraphId = paragraph.id, charOffset = 0)
        val result = multiLineEditorEngine.execute(
            document = materializedDocument,
            cursor = cursorInParent,
            selection = Selection.collapsed(cursorInParent),
            command = EditorCommand.DeletePage(multiLineEngine.caretOf(materializedDocument, cursorInParent)!!.pageId)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        val deletePageLogs = recordingLogger.debugs.filter { "deletePage target=" in it.message }
        assertThat(deletePageLogs).hasSize(1)
        val message = deletePageLogs.single().message
        assertThat(message).contains("target=${parentPageId.raw.take(8)}")
        assertThat(message).contains("type=permanent")
        assertThat(message).contains("collapsed=true")
        assertThat(message).contains("pages=3")
        assertThat(message).doesNotContain("AAAAAAAAAA")
        assertThat(
            recordingLogger.debugs.none { "last-page-guard" in it.message || "target unresolvable" in it.message }
        ).isTrue()
    }

    /**
     * 케이스 ④ ∧ `startCharInPara == 0` (paragraph 경계에서 시작해 flow 끝까지) —
     * `deleteFlowCharRange` 의 **선행 paragraph break 소비** 경로 회귀 가드.
     *
     * 이 조합은 소비할 후행 break 가 없어, 순수 문자열 의미론대로 처리하면 빈 runs 잔여
     * paragraph 하나가 owner flow 말미에 남는다. 빈 paragraph 는 `LineBreaker` 가 높이 있는
     * 빈 줄 1 개로 처리하므로, 삭제 직전 정확히 포화 상태였던 owner 가 그 빈 줄 때문에 다시
     * 넘치고 Auto-Creation 이 [EphemeralPage] 를 즉시 재생성한다 — **페이지 수가 줄지 않고,
     * 같은 밴드를 다시 삭제해도 동일 상태로 수렴해 영구히 지울 수 없는 페이지**가 된다
     * (DOCUNOTE-256 이 수리하는 원 증상의 재생산).
     *
     * 본 가드는 (1) 삭제 1 회로 밴드가 사라지고 (2) owner 가 삭제 전 fit 분량(P1~P4)을 그대로
     * 보유하며 (3) 접합점 커서가 P4 끝에 착지하고 (4) 그 상태에서 `canDeletePage()` 가 false 가
     * 되어(유일 page) 재삭제 자체가 NoOp 으로 차단됨을 봉인한다 — (4) 는 "반복 삭제 무한
     * 무변화" 증상이 구조적으로 불가능해졌음을 확인하는 축이다.
     */
    @Test
    fun `케이스4 이면서 sc0 인 마지막 밴드 삭제는 선행 break 를 소비해 페이지를 실제로 없앤다`() {
        val (rawDocument, parentId) = LayoutEngineV2Fixtures.overflowDocumentSingleChild()
        val materializedDocument = layoutEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == parentId } as PermanentPage
        val childId = parent.ephemeralPageIds.single()
        val child = materializedDocument.pages.first { it.id == childId } as EphemeralPage

        // non-vacuity 선행 단언 — 대상 조합(sc==0 ∧ endParaIndex == paragraphs.size) 도달 확인.
        assertThat(child.flowRange.startCharInPara).isEqualTo(0)
        assertThat(child.flowRange.endParaIndex).isEqualTo(parent.flow.paragraphs.size)
        assertThat(materializedDocument.pages).hasSize(2)

        val boundaryParagraph = parent.flow.paragraphs[child.flowRange.startParaIndex]
        val cursor = Cursor(paragraphId = boundaryParagraph.id, charOffset = 0)
        val result = editorEngine.execute(
            document = materializedDocument,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.DeletePage(layoutEngine.caretOf(materializedDocument, cursor)!!.pageId)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        // (1) 밴드 소멸 — 페이지 수 2 → 1.
        assertThat(result.document.pages).hasSize(1)
        val survivingOwner = result.document.pages.single() as PermanentPage
        assertThat(survivingOwner.id).isEqualTo(parentId)
        assertThat(survivingOwner.ephemeralPageIds).isEmpty()

        // (2) owner 는 삭제 전 fit 분량(P1~P4)을 그대로 보유 — 빈 잔여 paragraph 없음.
        assertThat(survivingOwner.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } })
            .containsExactly("P1", "P2", "P3", "P4")
            .inOrder()

        // (3) 접합점 커서 — 선행 paragraph(P4) 끝.
        val precedingParagraph = parent.flow.paragraphs[child.flowRange.startParaIndex - 1]
        assertThat(result.cursor.paragraphId).isEqualTo(precedingParagraph.id)
        assertThat(result.cursor.charOffset).isEqualTo(2) // "P4".length
        assertThat(result.selection.isCollapsed).isTrue()

        // (4) 재삭제 차단 — 유일 page 가 되어 D1(d) 가드가 NoOp 으로 막는다.
        val secondResult = editorEngine.execute(
            document = result.document,
            cursor = result.cursor,
            selection = result.selection,
            command = EditorCommand.DeletePage(layoutEngine.caretOf(result.document, result.cursor)!!.pageId)
        )
        assertThat(secondResult.outcome).isInstanceOf(ExecutionOutcome.NoOp::class.java)
        assertThat(secondResult.document).isSameInstanceAs(result.document)
    }

    /**
     * 자식 보유 PermanentPage 삭제(경로 1)에서 커서가 격상될 자식 밴드 쪽 글자에 있으면, 격상이
     * 문단을 둘로 나눠 id 를 다시 발급해도 커서는 같은 글자 앞에 남는다(editor Spec §8.7.5).
     *
     * 문단 하나("A"×10 … "E"×10, 5줄 × 10자 격자)가 세 장에 걸친다. 커서를 offset 45 — 마지막
     * 'E' 다섯 글자 앞 — 에 두고 첫 장(부모)을 지운다. 격상 뒤 그 글자는 우측 재발급 문단에 있고,
     * 커서 뒤 글은 여전히 "EEEEE" 다.
     */
    @Test
    fun `자식 보유 페이지 삭제에서 자식 밴드의 커서는 격상 split 재발급 문단의 같은 글자 앞에 남는다`() {
        val multiLineEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockMultiLineBreaker(linesPerParagraph = 5, lineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val multiLineEditorEngine = EditorEngineImpl(layoutEngine = multiLineEngine, pageTranslation = DefaultElementPageTranslation())
        val blockText = "A".repeat(10) + "B".repeat(10) + "C".repeat(10) + "D".repeat(10) + "E".repeat(10)
        val (rawDocument, paragraph) = LayoutEngineV2Fixtures.midParagraphBoundaryDocument(text = blockText)
        val parentPageId = rawDocument.pages.single().id
        val materializedDocument = multiLineEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == parentPageId } as PermanentPage
        // non-vacuity — 자식이 있어야 경로 1 의 격상 갈래다.
        assertThat(parent.ephemeralPageIds).isNotEmpty()
        val promotedPageId = parent.ephemeralPageIds.first()

        val cursor = Cursor(paragraphId = paragraph.id, charOffset = 45)
        val result = multiLineEditorEngine.execute(
            document = materializedDocument,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.DeletePage(parentPageId)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        val promoted = result.document.pages.first { it.id == promotedPageId } as PermanentPage
        val carried = promoted.flow.paragraphs.first { it.id == result.cursor.paragraphId }
        assertThat(carried.plainText().substring(result.cursor.charOffset)).isEqualTo("EEEEE")
        assertThat(result.selection).isEqualTo(Selection.collapsed(result.cursor))
    }

    /** 위 시나리오의 대조 — 커서가 지워지는 부모 fit 안이면 격상 페이지 선두로 옮긴다(현행 착지). */
    @Test
    fun `자식 보유 페이지 삭제에서 부모 fit 의 커서는 격상 페이지 선두로 옮긴다`() {
        val multiLineEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockMultiLineBreaker(linesPerParagraph = 5, lineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val multiLineEditorEngine = EditorEngineImpl(layoutEngine = multiLineEngine, pageTranslation = DefaultElementPageTranslation())
        val blockText = "A".repeat(10) + "B".repeat(10) + "C".repeat(10) + "D".repeat(10) + "E".repeat(10)
        val (rawDocument, paragraph) = LayoutEngineV2Fixtures.midParagraphBoundaryDocument(text = blockText)
        val parentPageId = rawDocument.pages.single().id
        val materializedDocument = multiLineEngine.layoutDocument(rawDocument)
        val promotedPageId = (materializedDocument.pages.first { it.id == parentPageId } as PermanentPage)
            .ephemeralPageIds.first()

        val cursor = Cursor(paragraphId = paragraph.id, charOffset = 3)
        val result = multiLineEditorEngine.execute(
            document = materializedDocument,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.DeletePage(parentPageId)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        val promoted = result.document.pages.first { it.id == promotedPageId } as PermanentPage
        assertThat(result.cursor).isEqualTo(Cursor(paragraphId = promoted.flow.paragraphs.first().id, charOffset = 0))
    }

    /**
     * 밴드 삭제(경로 2)에서 커서가 밴드 끝 문단 뒤의 문단에 있으면 그 문단은 id · 내용 그대로
     * 남으므로 커서도 그대로다(editor Spec §8.7.5). [LayoutEngineV2Fixtures.overflowDocument]
     * (P1~P10, 자식 [4,8)·[8,10)) 의 첫 자식을 지우고, 커서는 P10 의 offset 2('0' 앞)에 둔다.
     */
    @Test
    fun `밴드 삭제에서 밴드 끝 문단 뒤 문단의 커서는 그대로 남는다`() {
        val (rawDocument, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val materializedDocument = layoutEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == parentId } as PermanentPage
        val firstChildId = parent.ephemeralPageIds[0]
        val p10Paragraph = parent.flow.paragraphs[9]
        assertThat(p10Paragraph.plainText()).isEqualTo("P10")

        val cursor = Cursor(paragraphId = p10Paragraph.id, charOffset = 2)
        val result = editorEngine.execute(
            document = materializedDocument,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.DeletePage(firstChildId)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        val survivingOwner = result.document.pages.first { it.id == parentId } as PermanentPage
        assertThat(survivingOwner.flow.paragraphs.map { it.plainText() })
            .containsExactly("P1", "P2", "P3", "P4", "P9", "P10")
            .inOrder()
        assertThat(result.cursor).isEqualTo(Cursor(paragraphId = p10Paragraph.id, charOffset = 2))
        assertThat(result.selection).isEqualTo(Selection.collapsed(result.cursor))
    }
}
