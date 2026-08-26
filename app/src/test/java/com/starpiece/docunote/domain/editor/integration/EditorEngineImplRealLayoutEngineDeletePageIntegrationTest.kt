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
import com.starpiece.docunote.domain.layout.fixtures.MockMultiLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import org.junit.Before
import org.junit.Test

/**
 * `EditorEngineImpl.execute(DeletePage)` 의 (b)/(c) 경로 (자식 승계 / 무자식 / EphemeralPage
 * char-level 삭제) 를 실 [LayoutEngineImpl] 로 경유하는 통합 가드.
 *
 * # 책임
 *
 * [com.starpiece.docunote.domain.editor.EditorEngineImplDeletePageTest] /
 * [com.starpiece.docunote.domain.editor.EditorEngineImplDeletePageEphemeralTest] 의
 * `StubLayoutEngine` 기반 케이스는 `resolveCaretPosition` 이 입력과 무관한 고정 응답을
 * 반환하므로 대상 해상의 실제 fit 계산을 표현할 수 없다. (b) 경로는 `LayoutEngine.promote` 가
 * 실제로 paragraph 를 이관해야 의미 있는 검증이 되고, (c) 경로는 `resolveCaretPosition` 이
 * 커서를 실제로 EphemeralPage 로 해상해야 (D1(c) 대상) 가드가 무의미해지지 않는다
 * (`StubLayoutEngine.stubCaretPosition` 의 default 는 null — Planning worklog §2.9 T18 근거).
 * 본 파일은 [LayoutEngineV2Fixtures.overflowDocumentSingleChild] / [LayoutEngineV2Fixtures.overflowDocument]
 * (Auto-Creation 오버플로 fixture — 단일 진실 공급원) 와, 단일 paragraph 가 페이지 높이를
 * 초과해 char-level [com.starpiece.docunote.domain.document.model.FlowRange] 로 분할되는
 * [MockMultiLineBreaker] 조합 fixture 를 실 [LayoutEngineImpl] 로 경유시켜 T16/T20(b)/T30
 * ((b) 경로) 와 T18/T20(c)/T22(해당분) ((c) 경로) 를 봉인한다. T22 의 (b) 분은 본 파일의 T16
 * (승계 페이지 선두) 과 [com.starpiece.docunote.domain.editor.EditorEngineImplDeletePageTest]
 * 의 T17 (무자식 다음 페이지 선두 / 마지막 삭제 → document end) 이 나눠 봉인한다.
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
     * (c) 경로로 진입해 [ExecutionOutcome.Success] 로 귀결된다 — owner
     * [PermanentPage]([parentId]) 는 제거되지 않고 그대로 생존하며(자식 승계 promote 도
     * 미호출), 오직 그 자식이 표시하던 P5/P6 콘텐츠만 owner flow 에서 소멸한다. (b) 경로였다면
     * owner 자체가 제거되고 자식이 그 PageId 를 승계했을 것이므로, owner 의 생존이 곧
     * "반대 경로 미발동"의 증거다 (Stage 5 의 [NotImplementedError] 증거를 Stage 6 의 (c) 구현
     * 완료로 구조적 증거로 교체).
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

        // (2) 반대 경로 미발동 — 경계 커서의 DeletePage 는 (c) 경로로 귀결되어 owner
        // (parentId) 가 생존해야 한다. (b) 경로로 귀결되면(=owner 소멸) R17 오삭제 재발이다.
        val boundaryCursor = Cursor(
            pageId = parentId,
            paragraphId = boundaryParagraph.id,
            charOffset = child.flowRange.startCharInPara
        )
        val boundarySelection = Selection.collapsed(boundaryCursor)

        val result = editorEngine.execute(
            document = materializedDocument,
            cursor = boundaryCursor,
            selection = boundarySelection,
            command = EditorCommand.DeletePage
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        // owner(parentId) 생존 — (b) 경로였다면 이 PageId 는 문서에서 제거됐을 것이다.
        assertThat(result.document.pages.any { it.id == parentId }).isTrue()
        // Permanent 수 불변(1) — (c) 는 promotion 없음(D1(c)), 신규 PermanentPage 0.
        assertThat(result.document.pages.filterIsInstance<PermanentPage>()).hasSize(1)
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
     * tail(P9, ec=0 이라 전체)이 [EditorEngineImpl.mergeParagraphContent] 로 접합되어 P5 의
     * [ParagraphId] 를 승계한 채 "P9" 콘텐츠를 담는다 (§2.1.4 접합 규칙). owner flow 는
     * [P1,P2,P3,P4,(P5 id·"P9" 콘텐츠),P10] 6 개로 줄고, 자식 chain 은 표준 reflow
     * (Auto-Disposal + Auto-Creation) 가 전체 재계산해 1 개로 수렴(6 개 남은 paragraph 중
     * 처음 4 개만 owner fit)한다 — Auto-Creation 의 id pool 재사용(ADR-0025)으로 새 자식은
     * 원래 1 번째 자식의 [com.starpiece.docunote.domain.document.model.PageId] 를 그대로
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
            pageId = firstChildId,
            paragraphId = p5Paragraph.id,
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
        assertThat(result.cursor.pageId).isEqualTo(firstChildId)
        assertThat(result.selection.isCollapsed).isTrue()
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

        val cursor = Cursor(pageId = firstChildId, paragraphId = p5Paragraph.id, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val afterDelete = editorEngine.execute(
            document = materializedDocument,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage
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
     * [com.starpiece.docunote.domain.document.model.FlowRange] 로 분할된 첫 자식(chars
     * [20,40), 2 번째 line 묶음)을 삭제 대상으로 삼는다 — `startParaIndex == endParaIndex == 0`
     * (paragraph 가 하나뿐이라 head/tail split 이 동일 원본 paragraph 위에서 독립 수행된다).
     * 삭제 후 owner 는 단일 paragraph(원본 [0,20) + [40,50) 접합, 원본 id 승계) 만 보유한다.
     */
    @Test
    fun `T18 - 케이스1 양측mid-paragraph 삭제는 원본 id를 승계한 채 head와 tail을 접합한다`() {
        val multiLineEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockMultiLineBreaker(linesPerParagraph = 5, lineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default()
        )
        val multiLineEditorEngine = EditorEngineImpl(layoutEngine = multiLineEngine)
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val originalText = "0123456789".repeat(5) // 50 chars, 5 line x 10 chars.
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = originalText)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(paragraph)
        )
        val rawDocument = LayoutEngineV2Fixtures.document(pages = listOf(page))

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

        val cursor = Cursor(pageId = midChild.id, paragraphId = paragraph.id, charOffset = 25)
        val selection = Selection.collapsed(cursor)

        val result = multiLineEditorEngine.execute(
            document = materializedDocument,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage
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
            cacheConfig = LayoutCacheConfig.default()
        )
        val multiLineEditorEngine = EditorEngineImpl(layoutEngine = multiLineEngine)
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val originalText = "0123456789".repeat(5) // 50 chars, 5 line x 10 chars.
        val paragraph = LayoutEngineV2Fixtures.paragraph(text = originalText)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(paragraph)
        )
        val rawDocument = LayoutEngineV2Fixtures.document(pages = listOf(page))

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

        val cursor = Cursor(pageId = lastChild.id, paragraphId = paragraph.id, charOffset = 45)
        val selection = Selection.collapsed(cursor)

        val result = multiLineEditorEngine.execute(
            document = materializedDocument,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        val survivingOwner = result.document.pages.first { it.id == page.id } as PermanentPage
        assertThat(survivingOwner.flow.paragraphs).hasSize(1)
        val survivor = survivingOwner.flow.paragraphs.single()
        assertThat(survivor.id).isEqualTo(paragraph.id)
        assertThat(survivor.runs.joinToString("") { it.text })
            .isEqualTo(originalText.substring(0, 40))

        // T22(해당분) — 접합점 커서: 원본 paragraph id, charOffset = sc(40).
        assertThat(result.cursor.paragraphId).isEqualTo(paragraph.id)
        assertThat(result.cursor.charOffset).isEqualTo(40)
        assertThat(result.selection.isCollapsed).isTrue()
    }
}
