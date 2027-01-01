package com.starpiece.typen.domain.editor.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.DocumentValidator
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockMultiLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.MoveDirection
import com.starpiece.typen.domain.editor.MoveGranularity
import com.starpiece.typen.domain.editor.Selection
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * `EditorEngineImpl.execute` 의 `ExtendSelection` → `DeleteSelection` 사다리(다단락·페이지 경계 불변식)와
 * `SelectPageText`(전체 선택, editor Spec §24.8)를 실 [LayoutEngineImpl] 로 경유하는
 * 통합 가드.
 *
 * # 책임
 *
 * `StubLayoutEngine` 기반 단위 테스트(`EditorEngineImplDeleteSelectionTest` /
 * `EditorEngineImplSelectPageTextTest`)는 `resolveCaretPosition` / `applyTextFlowChange` 가
 * 입력과 무관한 고정 응답을 반환하므로, EphemeralPage 밴드 경계를 실제로 넘는 선택이나 삭제
 * 뒤의 자식 chain 재계산을 표현할 수 없다. 본 파일은
 * [LayoutEngineV2Fixtures.overflowDocument](10 paragraph, 4 fit/page → 자식 2개
 * `[4,8)`/`[8,10)`)와 [MockMultiLineBreaker] 조합 fixture(단일 paragraph 가 문단 중간에서
 * 페이지 fit 경계를 만나는 조합)를 실 [LayoutEngineImpl] 로 경유시켜 다단락·페이지 경계 불변식(T23)과 전체 선택(T36)을
 * 봉인한다.
 *
 * T24(수직 goal X 의 `ExtendSelection` 확장)는 VM 계층 관심사라
 * [com.starpiece.typen.application.viewmodel.EditorViewModelVerticalGoalIntegrationTest] 가
 * 담당한다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` import 0 — 실 [LayoutEngineImpl] + Mock
 * [MockTextMeasurement]/[MockSingleLineBreaker]/[MockMultiLineBreaker] 만 사용.
 */
class EditorEngineImplRealLayoutEngineSelectionDeleteIntegrationTest {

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

    private fun extendSelection(
        direction: MoveDirection,
        granularity: MoveGranularity = MoveGranularity.Line
    ) = EditorCommand.ExtendSelection(CursorTarget.Direction(direction = direction, granularity = granularity))

    private fun newMultiLineEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockMultiLineBreaker(linesPerParagraph = 5, lineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    // =================================================================================
    // T23 — 다단락·페이지 경계 불변식: ExtendSelection 사다리로 EphemeralPage 밴드 경계를 넘은 선택 → DeleteSelection
    // =================================================================================

    /**
     * `overflowDocument`(10 paragraph, 4 fit/page)에서 parent 자기 fit 안("P2", idx1)의 커서로
     * `ExtendSelection(Down)` 3회를 연속 dispatch해 첫 자식 밴드(idx `[4,8)`) 안("P5", idx4)까지
     * 선택을 늘린 뒤 `DeleteSelection` 을 dispatch한다.
     *
     * 삭제는 "P2" head("P")와 "P5" tail("5")를 "P2" 의 [com.starpiece.typen.document.ParagraphId]
     * 로 접합하고, 선택 밖("P1"·"P6~P10")은 완전히 무변동으로 보존하며, 밴드 밖 문단 수만큼
     * (`10 → 7`) paragraph 가 줄어 자식 chain 이 재계산(밴드 3개 `[4,7)`으로 수렴)된다 — 총
     * 페이지 수도 `3(parent+자식2) → 2(parent+자식1)`로 줄어든다.
     */
    @Test
    fun `T23 - ExtendSelection 사다리로 밴드 경계 걸친 선택을 DeleteSelection 하면 페이지 수가 줄고 접합된다`() {
        val (rawDocument, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val materializedDocument = layoutEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == parentId } as PermanentPage
        // non-vacuity 선행 단언 — fixture 가 실제로 자식 2개(밴드 `[4,8)`/`[8,10)`)를 형성했는지.
        assertThat(parent.ephemeralPageIds).hasSize(2)
        val firstChild = materializedDocument.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        assertThat(firstChild.flowRange.startParaIndex).isEqualTo(4)
        assertThat(materializedDocument.pages).hasSize(3)

        val paragraphs = parent.flow.paragraphs
        val startCursor = Cursor(paragraphs[1].id, 1) // "P2" offset 1 — parent 자기 fit 안.
        var doc: Document = materializedDocument
        var cur = startCursor
        var sel = Selection.collapsed(startCursor)
        repeat(3) {
            val step = editorEngine.execute(doc, cur, sel, extendSelection(MoveDirection.Down))
            assertThat(step.outcome).isEqualTo(ExecutionOutcome.Success)
            doc = step.document
            cur = step.cursor
            sel = step.selection
        }
        // non-vacuity 선행 단언 — 사다리가 실제로 밴드 경계(구 idx3→4)를 넘어 첫 자식 밴드
        // 안("P5", idx4)에 착지했는지.
        assertThat(sel.anchor.paragraphId).isEqualTo(paragraphs[1].id)
        assertThat(cur.paragraphId).isEqualTo(paragraphs[4].id)
        assertThat(cur.charOffset).isEqualTo(1)
        assertThat(sel.isCollapsed).isFalse()

        val result = editorEngine.execute(doc, cur, sel, EditorCommand.DeleteSelection)

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        val survivor = result.document.pages.first { it.id == parentId } as PermanentPage
        // 접합 — "P2" head("P") + "P5" tail("5") = "P5", "P2" 의 ParagraphId 승계. 중간("P3"·"P4")은
        // 선택 범위 안이라 완전히 소멸, 선택 밖("P1"·"P6~P10")은 무변동.
        assertThat(survivor.flow.paragraphs.map { it.id })
            .containsExactly(
                paragraphs[0].id,
                paragraphs[1].id,
                paragraphs[5].id,
                paragraphs[6].id,
                paragraphs[7].id,
                paragraphs[8].id,
                paragraphs[9].id
            )
            .inOrder()
        assertThat(survivor.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } })
            .containsExactly("P1", "P5", "P6", "P7", "P8", "P9", "P10")
            .inOrder()
        // 접합점 커서 — "P2" 의 id, offset 1(head 잔여 길이).
        assertThat(result.cursor.paragraphId).isEqualTo(paragraphs[1].id)
        assertThat(result.cursor.charOffset).isEqualTo(1)
        assertThat(result.selection.isCollapsed).isTrue()
        // 자식 chain 재계산 — 7 paragraph 중 4개만 parent fit, 나머지 3개("P8~P10")가 자식
        // 1개로 수렴.
        assertThat(survivor.ephemeralPageIds).hasSize(1)
        val newChild = result.document.pages.first { it.id == survivor.ephemeralPageIds.single() } as EphemeralPage
        assertThat(newChild.flowRange.startParaIndex).isEqualTo(4)
        assertThat(newChild.flowRange.endParaIndex).isEqualTo(7)
        // 페이지 수 감소 — 3(parent+자식2) → 2(parent+자식1).
        assertThat(result.document.pages).hasSize(2)
        // 구조 invariant(id 유일성 포함) — 위반 시 즉시 throw.
        DocumentValidator.create().validate(result.document)
    }

    // =================================================================================
    // T36(a)(b) — 자식 밴드 안 SelectPageText → DeleteSelection (editor Spec §24.8 끝점 정규형)
    // =================================================================================

    /**
     * 자식 밴드(`[4,8)`) 안의 커서("P6", offset 1)에서 `SelectPageText` 를 dispatch하면, 그 자식
     * [EphemeralPage.flowRange] 를 다시 읽어 조립하지 않는 **독립 리터럴**("P5" idx4 시작 ~ "P8"
     * idx7 끝)로 범위가 산출된다.
     */
    @Test
    fun `T36a - 자식 밴드 안 커서에서 SelectPageText 는 밴드 범위를 독립 리터럴로 선택한다`() {
        val (rawDocument, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val materializedDocument = layoutEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == parentId } as PermanentPage
        val paragraphs = parent.flow.paragraphs
        val firstChild = materializedDocument.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        // non-vacuity 선행 단언 — 밴드가 실제로 `[4,8)` 인지.
        assertThat(firstChild.flowRange.startParaIndex).isEqualTo(4)
        assertThat(firstChild.flowRange.endParaIndex).isEqualTo(8)

        val cursor = Cursor(paragraphs[5].id, 1) // 밴드 안, "P6" offset 1.
        val result = editorEngine.execute(
            materializedDocument,
            cursor,
            Selection.collapsed(cursor),
            EditorCommand.SelectPageText
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        // 독립 리터럴 — firstChild.flowRange 를 다시 읽지 않고 paragraphs[4]/[7] 을 직접
        // 못박는다(양쪽 다 동일한 index 라는 사실 자체가 이 가드의 유일한 근거다).
        assertThat(result.selection.anchor).isEqualTo(Cursor(paragraphs[4].id, 0))
        assertThat(result.selection.focus).isEqualTo(Cursor(paragraphs[7].id, 2))
        assertThat(result.cursor).isEqualTo(result.selection.focus)

        val extracted = editorEngine.extractSelectedFragment(result.document, result.selection)?.plainText()
        assertThat(extracted).isEqualTo("P5\nP6\nP7\nP8")
    }

    /**
     * T36a 의 선택을 그대로 이어 `DeleteSelection` 을 dispatch한다. 끝점 정규형(editor Spec §24.8 — 문단
     * break 제외) 귀결대로 밴드("P5~P8", 4개)가 빈 문단 1개(carrier)로 줄고, parent 자기 fit
     * ("P1~P4")은 무변동으로 보존된다 — 다음 문단("P9")과 접합되지 않는다.
     */
    @Test
    fun `T36b - 밴드 SelectPageText 이후 DeleteSelection 은 끝점 정규형대로 빈 문단 1개를 남긴다`() {
        val (rawDocument, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val materializedDocument = layoutEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == parentId } as PermanentPage
        val paragraphs = parent.flow.paragraphs
        val cursor = Cursor(paragraphs[5].id, 1)
        val selected = editorEngine.execute(
            materializedDocument,
            cursor,
            Selection.collapsed(cursor),
            EditorCommand.SelectPageText
        )
        assertThat(selected.outcome).isEqualTo(ExecutionOutcome.Success)

        val result = editorEngine.execute(
            selected.document,
            selected.cursor,
            selected.selection,
            EditorCommand.DeleteSelection
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        val survivor = result.document.pages.first { it.id == parentId } as PermanentPage
        // 밴드 문단 수 감소(4개 → 빈 문단 1개, 끝점 정규형 귀결) · 선행(parent 자기 fit) 무변동.
        assertThat(survivor.flow.paragraphs.map { it.id })
            .containsExactly(
                paragraphs[0].id,
                paragraphs[1].id,
                paragraphs[2].id,
                paragraphs[3].id,
                paragraphs[4].id,
                paragraphs[8].id,
                paragraphs[9].id
            )
            .inOrder()
        assertThat(survivor.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } })
            .containsExactly("P1", "P2", "P3", "P4", "", "P9", "P10")
            .inOrder()
        assertThat(result.cursor).isEqualTo(Cursor(paragraphs[4].id, 0))
        assertThat(result.selection.isCollapsed).isTrue()
        DocumentValidator.create().validate(result.document)
    }

    // =================================================================================
    // T36(c)(e) — 문단 중간에서 끝나는 parent fit 경계 (mid-paragraph split)
    // =================================================================================

    /**
     * parent fit 경계가 문단 중간(char 20)에서 끝나는 문서에서 parent 자기 fit 안(offset 5)의
     * 커서로 `SelectPageText` 를 dispatch하면 focus 는 그 경계 offset(20) 그대로다 — 그
     * 경계 tuple 자체는 [com.starpiece.typen.document.LayoutEngine.resolveCaretPosition]
     * 규약상 후행(자식) 페이지로 해상되지만, `canSelectPageText` 는 anchorPoint(=선택 시작점)
     * 기준으로 재질의하므로 "이미 전부 선택됨" 을 정확히 판정한다(editor Spec §24.8).
     */
    @Test
    fun `T36c - 문단 중간 fit 경계에서 parent SelectPageText 의 focus 는 e_k 이고 canSelectPageText 는 false 다`() {
        val multiLineEngine = newMultiLineEngine()
        val multiLineEditorEngine = EditorEngineImpl(layoutEngine = multiLineEngine, pageTranslation = DefaultElementPageTranslation())
        val (rawDocument, paragraph) = LayoutEngineV2Fixtures.midParagraphBoundaryDocument()
        val materializedDocument = multiLineEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == rawDocument.pages[0].id } as PermanentPage
        val children = parent.ephemeralPageIds.map {
            materializedDocument.pages.first { p -> p.id == it } as EphemeralPage
        }
        // non-vacuity 선행 단언 — 2 자식(chars `[20,40)`/`[40,50)`), fit 경계가 문단 중간(20)
        // 임을 확인.
        assertThat(children).hasSize(2)
        assertThat(children[0].flowRange.startCharInPara).isEqualTo(20)

        val cursor = Cursor(paragraph.id, 5) // parent 자기 fit 안(문단 시작 쪽).
        val result = multiLineEditorEngine.execute(
            materializedDocument,
            cursor,
            Selection.collapsed(cursor),
            EditorCommand.SelectPageText
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.selection.anchor).isEqualTo(Cursor(paragraph.id, 0))
        assertThat(result.selection.focus).isEqualTo(Cursor(paragraph.id, 20))

        val stillSelectable = multiLineEditorEngine.canSelectPageText(
            result.document,
            result.cursor,
            result.selection
        )
        assertThat(stillSelectable).isFalse()
    }

    /**
     * T36c 의 parent 전체 선택을 그대로 이어 `ExtendSelection(Right, Character)` 1회를
     * dispatch한다. 페이지 끝(offset 20)에서 끊긴 선택이 같은 문단 안에서 1글자만큼(21) 이어
     * 늘어난다 — 두 페이지에 걸친 문단은 페이지 끝에서 끊기며 Shift+방향키로 이어 늘린다는
     * 최소 재현.
     */
    @Test
    fun `T36e - parent 전체 선택 후 ExtendSelection Right 1회는 e_k+1 로 이어 늘린다`() {
        val multiLineEngine = newMultiLineEngine()
        val multiLineEditorEngine = EditorEngineImpl(layoutEngine = multiLineEngine, pageTranslation = DefaultElementPageTranslation())
        val (rawDocument, paragraph) = LayoutEngineV2Fixtures.midParagraphBoundaryDocument()
        val materializedDocument = multiLineEngine.layoutDocument(rawDocument)
        val cursor = Cursor(paragraph.id, 5)
        val selected = multiLineEditorEngine.execute(
            materializedDocument,
            cursor,
            Selection.collapsed(cursor),
            EditorCommand.SelectPageText
        )
        assertThat(selected.outcome).isEqualTo(ExecutionOutcome.Success)
        // non-vacuity 선행 단언 — T36c 와 동일한 경계(20)에서 시작하는지.
        assertThat(selected.selection.focus).isEqualTo(Cursor(paragraph.id, 20))

        val extended = multiLineEditorEngine.execute(
            selected.document,
            selected.cursor,
            selected.selection,
            EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
        )

        assertThat(extended.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(extended.selection.anchor).isEqualTo(Cursor(paragraph.id, 0))
        assertThat(extended.selection.focus).isEqualTo(Cursor(paragraph.id, 21))
    }

    // =================================================================================
    // T36(d) — rebindLayoutEngine 이후 신 세대 chain 기준 SelectPageText
    // =================================================================================

    /**
     * `overflowDocument` 를 구 세대 엔진(4 fit/page)으로 먼저 배치해 자식 경계(`[4,8)`)를
     * 확인한 뒤, `rebindLayoutEngine` 으로 완전히 다른 fit 밀도(2 fit/page)의 신 엔진을 설치하고
     * 그 엔진으로 재-`layoutDocument` 한 문서에 `SelectPageText` 를 dispatch한다. 결과 범위는
     * 신 세대 chain(`[4,6)`) 기준이어야 한다 — 구 세대 chain(`[4,8)`)을 캐시·재사용하면 안
     * 된다(261 세대 발산 교훈의 재발 방지 — ADR-0066 재바인딩 원칙).
     */
    @Test
    fun `T36d - rebindLayoutEngine 이후 SelectPageText 는 신 세대 chain 기준으로 범위를 산출한다`() {
        val (rawDocument, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val oldGenDocument = layoutEngine.layoutDocument(rawDocument)
        val oldParent = oldGenDocument.pages.first { it.id == parentId } as PermanentPage
        val paragraphs = oldParent.flow.paragraphs
        // non-vacuity 선행 단언 — 구 세대(4/page) 밴드 경계.
        assertThat(oldParent.ephemeralPageIds).hasSize(2)
        val oldFirstChild = oldGenDocument.pages.first { it.id == oldParent.ephemeralPageIds[0] } as EphemeralPage
        assertThat(oldFirstChild.flowRange.startParaIndex).isEqualTo(4)
        assertThat(oldFirstChild.flowRange.endParaIndex).isEqualTo(8)

        // 신 엔진 — lineHeight 100,000(page height 200,000 그대로, 2/page)으로 완전히 다른 chain.
        val newLayoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(singleLineHeight = 100_000L),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        editorEngine.rebindLayoutEngine(newLayoutEngine)
        val newGenDocument = newLayoutEngine.layoutDocument(rawDocument)
        val newParent = newGenDocument.pages.first { it.id == parentId } as PermanentPage
        // non-vacuity 선행 단언 — 신 세대(2/page) 밴드 경계가 구 세대와 실제로 다르다(자식 4개).
        assertThat(newParent.ephemeralPageIds).hasSize(4)
        val newFirstChild = newGenDocument.pages.first { it.id == newParent.ephemeralPageIds[0] } as EphemeralPage
        assertThat(newFirstChild.flowRange.startParaIndex).isEqualTo(2)
        assertThat(newFirstChild.flowRange.endParaIndex).isEqualTo(4)

        // "P3"(idx2) — 구 세대에서는 parent 자기 fit 판정(2<4, `[0,4)`) 이라 parent 로 귀속되고,
        // 신 세대에서는 parent 자기 fit 이 `[0,2)` 뿐이라 1번째 자식(`[2,4)`)에 귀속된다.
        // 두 갈래가 서로 다른 pageId(parent vs child) 로 갈리므로 `rebindLayoutEngine` 누락(구
        // 엔진 chain 잔존)이 있으면 다른 값(parent 자기 fit `[0,2)`, "P1"·"P2")으로 새 값이
        // 정확히 갈린다 — 판별력 있는 앵커.
        val cursor = Cursor(paragraphs[2].id, 0)
        val result = editorEngine.execute(
            newGenDocument,
            cursor,
            Selection.collapsed(cursor),
            EditorCommand.SelectPageText
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        // 신 세대 chain 기준 — 밴드 `[2,4)`("P3"·"P4"), 구 세대 기준(parent 자기 fit `[0,4)`,
        // "P1~P4")이 아니다.
        assertThat(result.selection.anchor).isEqualTo(Cursor(paragraphs[2].id, 0))
        assertThat(result.selection.focus).isEqualTo(Cursor(paragraphs[3].id, 2))
    }

    // =================================================================================
    // T36(f) — 끝점 정규형 판별 축: SelectPageText → InsertText 대체는 다음 문단과 무접합
    // =================================================================================

    /**
     * parent 자기 fit 전체("P1~P4")를 `SelectPageText` 로 선택한 뒤 `InsertText("X")` 로 대체한다.
     * 끝점 정규형(editor Spec §24.8 — 문단 break 제외) 귀결대로 그 자리는 "X" 1개 문단이 되고, 다음 문단
     * ("P5", 자식 밴드 첫 문단)은 리터럴 그대로 보존되어 접합되지 않는다. `Undo` 1회로 원문이
     * 완전히 복원되는 것 자체가 삭제+삽입이 단일 transaction(ADR-0086)이었다는 증거다 — 두
     * entry 로 나뉘었다면 삭제만 되돌아오고 carrier(빈 문단)가 그대로 남았을 것이다.
     */
    @Test
    fun `T36f - parent SelectPageText 이후 InsertText 대체는 다음 문단과 접합되지 않는다`() {
        val (rawDocument, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val materializedDocument = layoutEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == parentId } as PermanentPage
        val paragraphs = parent.flow.paragraphs
        val originalP5Id = paragraphs[4].id

        val cursor = Cursor(paragraphs[0].id, 0) // "P1", parent 자기 fit 안.
        val selected = editorEngine.execute(
            materializedDocument,
            cursor,
            Selection.collapsed(cursor),
            EditorCommand.SelectPageText
        )
        assertThat(selected.outcome).isEqualTo(ExecutionOutcome.Success)
        // non-vacuity 선행 단언 — parent 자기 fit 전체("P1~P4")가 선택 범위임을 확인.
        assertThat(selected.selection.anchor).isEqualTo(Cursor(paragraphs[0].id, 0))
        assertThat(selected.selection.focus).isEqualTo(Cursor(paragraphs[3].id, 2))

        val result = editorEngine.execute(
            selected.document,
            selected.cursor,
            selected.selection,
            EditorCommand.InsertText("X")
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        val survivor = result.document.pages.first { it.id == parentId } as PermanentPage
        // ⓐ "P1~P4" 전체가 "X" 1개 문단으로 대체되고, "P5~P10" 은 리터럴 그대로 이어진다 — 부분
        // 대체("P1~P4" 중 일부만 소멸)나 다음 문단 흡수가 없음을 문단 목록 전체로 못박는다.
        assertThat(survivor.flow.paragraphs.map { it.id })
            .containsExactly(
                paragraphs[0].id,
                paragraphs[4].id,
                paragraphs[5].id,
                paragraphs[6].id,
                paragraphs[7].id,
                paragraphs[8].id,
                paragraphs[9].id
            )
            .inOrder()
        assertThat(survivor.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } })
            .containsExactly("X", "P5", "P6", "P7", "P8", "P9", "P10")
            .inOrder()
        // ⓑ 다음 문단("P5") 리터럴 무변동 — 접합 미발생(끝점 정규형). E1(반대 극성)이었다면 "P5" 가 이 "X"
        // paragraph 로 흡수돼 별도 paragraph 로 남지 않았을 것이다.
        val untouchedP5 = survivor.flow.paragraphs.first { it.id == originalP5Id }
        assertThat(untouchedP5.runs.joinToString("") { it.text }).isEqualTo("P5")

        // ⓒ Undo 1회로 원문 완전 복원 — 단일 execute() 호출 안에서 삭제+삽입이 합쳐졌으므로
        // previousSnapshot 은 SelectPageText 직후 상태(=원본 10 paragraph)다(참고: editor Spec §10.1).
        // ⓓ undo 깊이 순변화 1(ADR-0086) — InsertText 직후 push 는 정확히 1건, Undo 직후 0건.
        assertThat(undoStack.canUndo).isTrue()
        val afterUndo = editorEngine.execute(
            result.document,
            result.cursor,
            result.selection,
            EditorCommand.Undo
        )
        assertThat(afterUndo.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(undoStack.canUndo).isFalse()
        val restoredParent = afterUndo.document.pages.first { it.id == parentId } as PermanentPage
        assertThat(restoredParent.flow.paragraphs.map { it.id }).isEqualTo(paragraphs.map { it.id })
        assertThat(restoredParent.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } })
            .isEqualTo(paragraphs.map { p -> p.runs.joinToString("") { it.text } })
    }

    /**
     * T36(f) ⓑ 전용 판별 — 위 `T36f` 는 InsertText 대체 전에 SelectPageText 직후 선택 범위가
     * parent 자기 fit 전체(첫 네 문단)인지를 먼저 non-vacuity 로 단정한다. 끝점 정규형
     * (editor Spec §24.8, 문단 break 제외)이 반대 극성으로 바뀌면 그 선행 단정이 먼저 실패해 abort
     * 하므로, ⓑ("다음 문단은 접합되지 않고 리터럴 그대로 남는다")가 그 변형에 대해 독립적으로
     * RED 를 내지 못한다. 이 테스트는 그 선행 단정을 두지 않고 InsertText 대체 결과에서
     * 다섯째 문단 리터럴 보존만 단독 확인해, 끝점 정규형이 반대 극성으로 바뀌면(문단 break 를
     * 범위에 포함) InsertText 가 다섯째 문단을 흡수해 이 단정에서만 실패하게 한다.
     */
    @Test
    fun `T36f(b) - parent SelectPageText 이후 InsertText 대체는 다음 문단 리터럴을 그대로 보존한다`() {
        val (rawDocument, parentId) = LayoutEngineV2Fixtures.overflowDocument()
        val materializedDocument = layoutEngine.layoutDocument(rawDocument)
        val parent = materializedDocument.pages.first { it.id == parentId } as PermanentPage
        val paragraphs = parent.flow.paragraphs
        val originalP5Id = paragraphs[4].id

        val cursor = Cursor(paragraphs[0].id, 0) // "P1", parent 자기 fit 안.
        val selected = editorEngine.execute(
            materializedDocument,
            cursor,
            Selection.collapsed(cursor),
            EditorCommand.SelectPageText
        )

        val result = editorEngine.execute(
            selected.document,
            selected.cursor,
            selected.selection,
            EditorCommand.InsertText("X")
        )

        val survivor = result.document.pages.first { it.id == parentId } as PermanentPage
        val untouchedP5 = survivor.flow.paragraphs.first { it.id == originalP5Id }
        assertThat(untouchedP5.runs.joinToString("") { it.text }).isEqualTo("P5")
        // 끝점 정규형 극성과 무관한 형상 단정 — parent 자기 fit 전체(4문단)가 "X" 1개 문단으로
        // 대체된 결과, 10문단 − 4문단 + 1문단 = 7문단. SelectPageText/InsertText 가 NoOp 으로
        // 퇴화하면 10, 끝점 정규형이 반대 극성이면 6 이 되어 위 리터럴 단정과 별도로 RED 다.
        assertThat(survivor.flow.paragraphs).hasSize(7)
    }

    // =================================================================================
    // RL-1 — 자식 chain 을 가진 두 흐름에 걸친 선택 삭제(참고: editor Spec §6.3 흐름 횡단 개방)
    // =================================================================================

    /**
     * [LayoutEngineV2Fixtures.overflowDocument] 와 같은 밀도(4 fit/page,
     * `smallPageSettings(heightEmu = 200_000L)`)의 PermanentPage 2 개로 된 문서 — 각 흐름이
     * 독립적으로 자식 EphemeralPage 2 개(밴드 `[4,8)`/`[8,10)`)를 형성한다. 흐름 A 는
     * `"A1".."A10"`, 흐름 B 는 `"B1".."B10"`.
     */
    private fun twoFlowOverflowDocument(): Triple<Document, PageId, PageId> {
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val flowA = (1..10).map { LayoutEngineV2Fixtures.paragraph(text = "A$it") }
        val flowB = (1..10).map { LayoutEngineV2Fixtures.paragraph(text = "B$it") }
        val pageA = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = flowA)
        val pageB = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = flowB)
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(pageA, pageB))
        return Triple(doc, pageA.id, pageB.id)
    }

    /**
     * A 흐름 첫 자식 밴드 안("A5", idx4, offset1)부터 B 흐름 parent 자기 fit 안("B3", idx2,
     * offset1)까지 걸친 선택을 삭제하면, 두 흐름이 각자 독립적으로 접합·재계산된다 — A 는
     * "A1~A4" 무변동 + "A5" 머리("A") 접합(5문단, 자식 chain 이 2개에서 1개로 축소), B 는
     * 선택 밖("B4~B10")이 무변동으로 보존되고 접합 문단("3")이 그 앞에 붙는다(8문단, 자식
     * chain 이 2개에서 1개로 축소) — [StubLayoutEngine] 의 항등 `applyTextFlowChange` 로는
     * 표현할 수 없는 실 자식 chain 재계산을 흐름별로 검증한다.
     */
    @Test
    fun `RL-1 - 자식 chain 을 가진 두 흐름에 걸친 선택 삭제는 흐름별로 재계산된다`() {
        val (rawDocument, pageAId, pageBId) = twoFlowOverflowDocument()
        val materializedDocument = layoutEngine.layoutDocument(rawDocument)
        val parentA = materializedDocument.pages.first { it.id == pageAId } as PermanentPage
        val parentB = materializedDocument.pages.first { it.id == pageBId } as PermanentPage
        // non-vacuity 선행 단언 — 두 흐름 모두 자식 2개(밴드 [4,8)/[8,10))를 형성했는지.
        assertThat(parentA.ephemeralPageIds).hasSize(2)
        assertThat(parentB.ephemeralPageIds).hasSize(2)

        val paragraphsA = parentA.flow.paragraphs
        val paragraphsB = parentB.flow.paragraphs
        val anchor = Cursor(paragraphsA[4].id, 1) // "A5" — 첫 자식 밴드 안.
        val focus = Cursor(paragraphsB[2].id, 1) // "B3" — parent 자기 fit 안.
        val selection = Selection(anchor = anchor, focus = focus)

        val result = editorEngine.execute(materializedDocument, anchor, selection, EditorCommand.DeleteSelection)

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        val survivorA = result.document.pages.first { it.id == pageAId } as PermanentPage
        val survivorB = result.document.pages.first { it.id == pageBId } as PermanentPage

        // A 흐름 — "A1~A4" 무변동, "A5" 머리("A")만 남아 접합.
        assertThat(survivorA.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } })
            .containsExactly("A1", "A2", "A3", "A4", "A")
            .inOrder()
        // B 흐름 — 선택 시작(idx0)부터 "B3" 앞부분(offset1)까지 삭제, "3" 접합 + "B4~B10" 존치.
        assertThat(survivorB.flow.paragraphs.map { p -> p.runs.joinToString("") { it.text } })
            .containsExactly("3", "B4", "B5", "B6", "B7", "B8", "B9", "B10")
            .inOrder()

        // 흐름별 자식 chain 재계산 — A 는 5문단(4/page)이라 자식 1(밴드 [4,5)), B 는 8문단이라
        // 자식 1(밴드 [4,8)) — 둘 다 원래의 자식 2개에서 줄었고 서로 다른 밴드다.
        assertThat(survivorA.ephemeralPageIds).hasSize(1)
        val survivorAChild = result.document.pages.first { it.id == survivorA.ephemeralPageIds.single() } as EphemeralPage
        assertThat(survivorAChild.flowRange.startParaIndex).isEqualTo(4)
        assertThat(survivorAChild.flowRange.endParaIndex).isEqualTo(5)

        assertThat(survivorB.ephemeralPageIds).hasSize(1)
        val survivorBChild = result.document.pages.first { it.id == survivorB.ephemeralPageIds.single() } as EphemeralPage
        assertThat(survivorBChild.flowRange.startParaIndex).isEqualTo(4)
        assertThat(survivorBChild.flowRange.endParaIndex).isEqualTo(8)

        assertThat(result.cursor).isEqualTo(Cursor(paragraphsA[4].id, 1))
        assertThat(result.selection.isCollapsed).isTrue()
        DocumentValidator.create().validate(result.document)
    }
}
