package com.starpiece.typen.domain.editor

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
import com.starpiece.typen.core.layout.exception.PromotionFailureException
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.core.document.exception.DomainInvariantViolation
import com.starpiece.typen.core.layout.DefaultElementPageTranslation

/**
 * 단위 테스트 — `EditorEngineImpl.execute(DeletePage)` 의 §8.7 본문 (StubLayoutEngine 경유).
 *
 * # 검증 영역 ((b)/(d)/무자식 경로)
 *
 * - **T17** 무자식 [PermanentPage] 삭제 — 격상 없이 단순 제거 + 다음 [PermanentPage] 선두로
 *   커서 착지.
 * - **대상 · 삭제 뒤 커서** — 대상은 명령이 실은 페이지(커서 위치와 무관)이고, 지워지는 페이지
 *   밖의 커서는 그대로 남으며 안의 커서만 슬롯 승계 페이지 선두로 옮겨진다.
 * - **T19** D1(d) 마지막 page 가드 — `canDeletePage() == false` 시 [ExecutionOutcome.NoOp] +
 *   Document 무변동 + [LayoutEngine.promote] 미호출.
 * - **T21** [ExecutionOutcome.DeletePageFailed] — promote 실패 주입 / validator 위반 주입 각각
 *   원본 무변동 + cause 사슬의 invariantId 추출(또는 non-invariant fallback).
 * - **T29** D1(a) 회귀 — [EditorCommand.DeleteBackward] 는 승격 이력과 무관하게 PermanentPage
 *   선두에서 항상 no-op (I-FP5, ADR-0032 로 계약화된 거동의 가드).
 *
 * 자식 보유 [PermanentPage] 삭제((b) 경로, promote 가 실 paragraph 를 이관해야 하는 시나리오)와
 * (c) EphemeralPage 경로는 `StubLayoutEngine.promote` 의 단순화된 시뮬레이션(빈 flow 반환)으로는
 * 신뢰성 있게 표현할 수 없어 실엔진 통합 테스트
 * ([com.starpiece.typen.domain.editor.integration.EditorEngineImplRealLayoutEngineDeletePageIntegrationTest])
 * 영역이다.
 *
 * @see EditorEngineImpl
 * @see <a href="docs/Specs/editor/editor-spec.md">editor Spec §8.7</a>
 */
class EditorEngineImplDeletePageTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine, pageTranslation = DefaultElementPageTranslation())
    }

    // =================================================================================
    // T17 — 무자식 PermanentPage 삭제
    // =================================================================================

    @Test
    fun `T17 - 무자식 PermanentPage 삭제는 격상 없이 제거되고 다음 페이지 선두로 커서 착지`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "First",
            page2ParagraphText = "Second"
        )
        val page1Id = builder.permanentPageIds[0]
        val page2Id = builder.permanentPageIds[1]
        val cursor = Cursor(paragraphId = builder.paragraphIds[0], charOffset = 2)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage(page1Id)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        // 격상 미발동 — 무자식 target 은 promote 호출 없이 곧바로 제거된다.
        assertThat(stubLayoutEngine.promoteCalls).isEmpty()
        // page1 제거 — 남은 page 는 page2 뿐.
        assertThat(result.document.pages.map { it.id }).containsExactly(page2Id)
        // 커서 — 승계 페이지(page2) 선두 paragraph(fixture literal).
        assertThat(result.cursor.paragraphId).isEqualTo(builder.paragraphIds[1])
        assertThat(result.cursor.charOffset).isEqualTo(0)
        assertThat(result.selection.isCollapsed).isTrue()
        assertThat(result.selection.anchor).isEqualTo(result.cursor)
    }

    @Test
    fun `T17 - 삭제 대상이 마지막 page 면 커서는 document end 로 이동`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "First",
            page2ParagraphText = "Second"
        )
        val page1Id = builder.permanentPageIds[0]
        val page2Id = builder.permanentPageIds[1]
        val cursor = Cursor(paragraphId = builder.paragraphIds[1], charOffset = 1)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage(page2Id)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.document.pages.map { it.id }).containsExactly(page1Id)
        // document end — 남은 유일 page(page1)의 마지막 paragraph(fixture literal) 끝.
        assertThat(result.cursor.paragraphId).isEqualTo(builder.paragraphIds[0])
        assertThat(result.cursor.charOffset).isEqualTo("First".length)
    }

    // =================================================================================
    // 대상은 명령이 실은 페이지 — 커서 위치와 무관, 지워지지 않는 커서는 그대로 (editor Spec §8.7.1 · §8.7.5)
    // =================================================================================

    /** 무자식 PermanentPage 세 장 — 각 장에 문단 하나. */
    private fun threePermanentPages(): Triple<Document, List<PermanentPage>, List<ParagraphId>> {
        val paragraphIds = List(3) { ParagraphId.generate() }
        val texts = listOf("Alpha", "Bravo", "Charlie")
        val pages = paragraphIds.mapIndexed { i, pid ->
            PermanentPage(
                id = PageId.generate(),
                pageSettings = EditorEngineFixtures.defaultPageSettings(),
                overlays = emptyList(),
                flow = TextFlow(paragraphs = listOf(paragraphOf(pid, texts[i]))),
                ephemeralPageIds = emptyList()
            )
        }
        return Triple(Document(id = DocumentId.generate(), pages = pages, metadata = null), pages, paragraphIds)
    }

    @Test
    fun `커서가 2 페이지에 있어도 3 페이지를 지정하면 3 페이지가 지워지고 커서는 그대로`() {
        val (document, pages, paragraphIds) = threePermanentPages()
        val cursor = Cursor(paragraphId = paragraphIds[1], charOffset = 2)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.DeletePage(pages[2].id)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.document.pages.map { it.id }).containsExactly(pages[0].id, pages[1].id).inOrder()
        assertThat(result.cursor).isEqualTo(Cursor(paragraphId = paragraphIds[1], charOffset = 2))
        assertThat(result.selection).isEqualTo(Selection.collapsed(result.cursor))
    }

    @Test
    fun `커서가 지워지는 페이지 앞에 있으면 커서는 그대로`() {
        val (document, pages, paragraphIds) = threePermanentPages()
        val cursor = Cursor(paragraphId = paragraphIds[0], charOffset = 4)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.DeletePage(pages[1].id)
        )

        assertThat(result.document.pages.map { it.id }).containsExactly(pages[0].id, pages[2].id).inOrder()
        assertThat(result.cursor).isEqualTo(Cursor(paragraphId = paragraphIds[0], charOffset = 4))
    }

    @Test
    fun `커서가 지워지는 페이지 안이면 슬롯을 승계한 페이지 선두로 옮긴다`() {
        val (document, pages, paragraphIds) = threePermanentPages()
        val cursor = Cursor(paragraphId = paragraphIds[1], charOffset = 3)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.DeletePage(pages[1].id)
        )

        assertThat(result.document.pages.map { it.id }).containsExactly(pages[0].id, pages[2].id).inOrder()
        assertThat(result.cursor).isEqualTo(Cursor(paragraphId = paragraphIds[2], charOffset = 0))
    }

    // =================================================================================
    // T19 — D1(d) 마지막 page 가드
    // =================================================================================

    @Test
    fun `T19 - 유일 남은 무자식 PermanentPage 는 canDeletePage false`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Only")

        assertThat(builder.document.canDeletePage()).isFalse()
    }

    @Test
    fun `T19 - canDeletePage false 상태에서 DeletePage 는 NoOp 이고 Document 무변동`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Only")
        val pageId = builder.permanentPageIds[0]
        val cursor = Cursor(paragraphId = builder.paragraphIds[0], charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage(pageId)
        )

        assertTrue(
            "outcome must be NoOp (was: ${result.outcome})",
            result.outcome is ExecutionOutcome.NoOp
        )
        assertThat(stubLayoutEngine.promoteCalls).isEmpty()
        // atomic 보수적 보장 — 입력 인스턴스 그대로.
        assertThat(result.document).isSameInstanceAs(builder.document)
        assertThat(result.cursor).isSameInstanceAs(cursor)
        assertThat(result.selection).isSameInstanceAs(selection)
    }

    @Test
    fun `T19 - 문서에 없는 pageId 를 실은 DeletePage 는 대상 미해상 NoOp`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "First",
            page2ParagraphText = "Second"
        )
        val cursor = Cursor(
            paragraphId = builder.paragraphIds[0],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)
        // 문서에 없는 페이지 — 명령을 싣고 dispatch 하는 사이 대상이 사라진 경우의 시뮬레이션.
        val absentPageId = PageId.generate()

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage(absentPageId)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.NoOp("DeletePage target unresolvable"))
        assertThat(result.document).isSameInstanceAs(builder.document)
        assertThat(result.cursor).isSameInstanceAs(cursor)
    }

    // =================================================================================
    // T21 — DeletePageFailed (promote 실패 주입 / validator 위반 주입)
    // =================================================================================

    @Test
    fun `T21 - promote 실패 시 DeletePageFailed + 원본 무변동 + UndoStack 무push`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val cursor = Cursor(
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.shouldFailPromotion = true
        val undoStack = DefaultUndoStack()
        val engineWithUndo = EditorEngineImpl(layoutEngine = stubLayoutEngine, undoStack = undoStack, pageTranslation = DefaultElementPageTranslation())

        val result = engineWithUndo.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage(scenario.parentPermanentPageId)
        )

        assertTrue(
            "outcome must be DeletePageFailed (was: ${result.outcome})",
            result.outcome is ExecutionOutcome.DeletePageFailed
        )
        val failed = result.outcome as ExecutionOutcome.DeletePageFailed
        assertThat(failed.cause).isInstanceOf(DeletePageFailureException::class.java)
        assertThat(failed.cause.cause).isInstanceOf(PromotionFailureException::class.java)
        // StubLayoutEngine 의 주입 실패는 cause 를 남기지 않는 non-invariant 실패 — fallback.
        assertThat(DomainInvariantViolation.invariantIdOrNull(failed.cause)).isNull()
        // atomic 보수적 보장 — 입력 인스턴스 그대로.
        assertThat(result.document).isSameInstanceAs(scenario.document)
        assertThat(result.cursor).isSameInstanceAs(cursor)
        assertThat(result.selection).isSameInstanceAs(selection)
        // DeletePageFailed 는 push 대상이 아니다.
        assertThat(undoStack.canUndo).isFalse()
    }

    @Test
    fun `T21 - 삭제 후 invariant 위반 시 DeletePageFailed 가 cause 사슬에서 invariantId 추출`() {
        // target(무자식, 삭제 대상) 은 격상과 무관 — 삭제 후 생존하는 두 PermanentPage(A/B)가
        // 동일 ParagraphId 를 중복 보유하도록 구성해 I-D7(ParagraphId Document 전역 유일) 위반을
        // DocumentValidator.validate 시점에 발생시킨다.
        val duplicateParagraphId = ParagraphId.generate()
        val targetPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(
                    paragraphOf(ParagraphId.generate(), "Target")
                )
            ),
            ephemeralPageIds = emptyList()
        )
        val pageA = PermanentPage(
            id = PageId.generate(),
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraphOf(duplicateParagraphId, "A"))),
            ephemeralPageIds = emptyList()
        )
        val pageB = PermanentPage(
            id = PageId.generate(),
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraphOf(duplicateParagraphId, "B"))),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(targetPage, pageA, pageB),
            metadata = null
        )
        val cursor = Cursor(
            paragraphId = targetPage.flow.paragraphs.first().id,
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage(targetPage.id)
        )

        assertTrue(
            "outcome must be DeletePageFailed (was: ${result.outcome})",
            result.outcome is ExecutionOutcome.DeletePageFailed
        )
        val failed = result.outcome as ExecutionOutcome.DeletePageFailed
        assertThat(DomainInvariantViolation.invariantIdOrNull(failed.cause)).isEqualTo("I-D7")
        // atomic 보수적 보장 — 입력 인스턴스 그대로.
        assertThat(result.document).isSameInstanceAs(document)
        assertThat(result.cursor).isSameInstanceAs(cursor)
    }

    // =================================================================================
    // T29 — D1(a) 회귀: 승격 페이지 선두 DeleteBackward → 페이지 수 불변
    // =================================================================================

    @Test
    fun `T29 - PermanentPage 선두 DeleteBackward 는 I-FP5 로 항상 no-op — 페이지 수 불변`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "First",
            page2ParagraphText = "Second"
        )
        val page2Id = builder.permanentPageIds[1]
        // cursor: 두 번째 PermanentPage 의 첫 paragraph, charOffset 0 (선두).
        val cursor = Cursor(paragraphId = builder.paragraphIds[1], charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeleteBackward
        )

        assertTrue(
            "outcome must be BackspaceNoOp (was: ${result.outcome})",
            result.outcome is ExecutionOutcome.BackspaceNoOp
        )
        // 페이지 수 불변 — 그 PermanentPage 존치.
        assertThat(result.document.pages.map { it.id }).isEqualTo(builder.document.pages.map { it.id })
        assertThat(result.document.pages.any { it.id == page2Id }).isTrue()
        assertThat(result.document).isSameInstanceAs(builder.document)
    }

    // =================================================================================
    // 헬퍼
    // =================================================================================

    private fun paragraphOf(id: ParagraphId, text: String): Paragraph = Paragraph(
        id = id,
        format = ParagraphFormat(),
        runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
    )
}
