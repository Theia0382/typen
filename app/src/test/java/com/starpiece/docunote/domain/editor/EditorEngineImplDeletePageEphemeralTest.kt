package com.starpiece.docunote.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Before
import org.junit.Test

/**
 * 단위 테스트 — `EditorEngineImpl.execute(DeletePage)` 의 (c) 경로 (StubLayoutEngine 경유,
 * Stage 6).
 *
 * # 검증 영역
 *
 * - **R15** — `deleteFlowCharRange` 가 반환하는 `invalidatedParagraphIds` 가
 *   [com.starpiece.docunote.domain.layout.LayoutEngine.applyTextFlowChange] 에 그대로(명시)
 *   전달되는지 — 접합 paragraph id 단일 원소 집합, 빈 집합이 아님을 직접 확인한다.
 *   `LayoutEngineImpl.kt` 의 `if (invalidatedParagraphIds.isNotEmpty())` 게이트가 생략된 인자에
 *   대해서는 Tier-1 캐시 무효화를 아예 건너뛰므로(:1163), 이 호출 인자 자체가 R15 회귀의 1차
 *   증거다.
 * - orphan fail-safe — 대상 [EphemeralPage] 가 어떤 [PermanentPage] 의 `ephemeralPageIds` 에도
 *   등록되어 있지 않으면 (I-D3 위반, 유효 Document 에서는 도달 불가) `NoOp` + 원본 무변동.
 *
 * 경계 4 케이스(T18)의 실제 산출 정합성 · Undo 왕복(T20(c)) · fit 경계 대상 해상(T30) 은
 * `StubLayoutEngine.resolveCaretPosition` 이 입력과 무관하게 고정 응답을 반환해 실제 fit 계산을
 * 표현할 수 없으므로 실엔진 통합 테스트
 * ([com.starpiece.docunote.domain.editor.integration.EditorEngineImplRealLayoutEngineDeletePageIntegrationTest])
 * 영역이다.
 *
 * @see EditorEngineImpl
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.3">Editor spec v0.3 §8.7</a>
 */
class EditorEngineImplDeletePageEphemeralTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    private fun caretAt(pageId: com.starpiece.docunote.domain.document.model.PageId): CaretPosition =
        CaretPosition(
            pageId = pageId,
            rect = RectEMU(left = 0, top = 0, right = 0, bottom = 0),
            baselineOffsetEmu = 0L
        )

    // =================================================================================
    // R15 — invalidatedParagraphIds 명시 전달
    // =================================================================================

    @Test
    fun `EphemeralPage 삭제는 applyTextFlowChange 에 접합 paragraph id 를 invalidatedParagraphIds 로 명시 전달한다`() {
        // parent = ["Hello", "World"], 자식 EphemeralPage flowRange = (1,0,2,0) — "World" 전체.
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val worldParagraphId = scenario.paragraphIds[1]
        val cursor = Cursor(
            pageId = scenario.ephemeralPageId,
            paragraphId = worldParagraphId,
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubCaretPosition = caretAt(scenario.ephemeralPageId)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)

        // R15 — 정확히 1 회 호출, changedPermanentPageIds = owner 단일, invalidatedParagraphIds
        // 는 빈 집합이 아니라 접합 paragraph(= "World" 의 id, head 승계) 단일 원소.
        assertThat(stubLayoutEngine.applyTextFlowChangeCalls).hasSize(1)
        val call = stubLayoutEngine.applyTextFlowChangeCalls.single()
        assertThat(call.changedPermanentPageIds).containsExactly(scenario.parentPermanentPageId)
        assertThat(call.invalidatedParagraphIds).isNotEmpty()
        assertThat(call.invalidatedParagraphIds).containsExactly(worldParagraphId)

        // owner flow — "Hello" 는 무변동, "World" 자리는 head 잔여(빈 runs, id 승계)로 교체.
        val owner = result.document.pages.first { it.id == scenario.parentPermanentPageId }
            as PermanentPage
        assertThat(owner.flow.paragraphs.map { it.id })
            .containsExactly(scenario.paragraphIds[0], worldParagraphId)
            .inOrder()
        assertThat(owner.flow.paragraphs[1].runs).isEmpty()

        // 접합점 커서.
        assertThat(result.cursor.paragraphId).isEqualTo(worldParagraphId)
        assertThat(result.cursor.charOffset).isEqualTo(0)
        assertThat(result.selection.isCollapsed).isTrue()
    }

    // =================================================================================
    // orphan fail-safe
    // =================================================================================

    @Test
    fun `EphemeralPage 가 부모 미참조 orphan 이면 DeletePage 는 NoOp 이고 원본 무변동`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val orphanedParent = PermanentPage(
            id = scenario.parentPermanentPageId,
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = emptyList(),
            flow = (scenario.document.pages.first { it.id == scenario.parentPermanentPageId }
                as PermanentPage).flow,
            ephemeralPageIds = emptyList() // 자식 참조 제거 — orphan 유도.
        )
        val orphanDocument = Document(
            id = scenario.document.id,
            pages = scenario.document.pages.map {
                if (it.id == scenario.parentPermanentPageId) orphanedParent else it
            },
            metadata = scenario.document.metadata
        )
        val cursor = Cursor(
            pageId = scenario.ephemeralPageId,
            paragraphId = scenario.paragraphIds[1],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubCaretPosition = caretAt(scenario.ephemeralPageId)

        val result = engine.execute(
            document = orphanDocument,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage
        )

        org.junit.Assert.assertTrue(
            "outcome must be NoOp on orphan EphemeralPage (was: ${result.outcome})",
            result.outcome is ExecutionOutcome.NoOp
        )
        assertThat(stubLayoutEngine.applyTextFlowChangeCalls).isEmpty()
        // atomic 보수적 보장 — 입력 인스턴스 그대로.
        assertThat(result.document).isSameInstanceAs(orphanDocument)
        assertThat(result.cursor).isSameInstanceAs(cursor)
        assertThat(result.selection).isSameInstanceAs(selection)
    }
}
