package com.starpiece.typen.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.EphemeralPageScenario
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.core.layout.DefaultElementPageTranslation

/**
 * 단위 테스트 — `EditorEngineImpl.execute(DeletePage)` 의 (c) 경로 (StubLayoutEngine 경유).
 *
 * # 검증 영역
 *
 * - **접합 문단의 캐시 무효화 인자** — `deleteFlowCharRange` 가 반환하는 `invalidatedParagraphIds` 가
 *   [com.starpiece.typen.core.layout.LayoutEngine.applyTextFlowChange] 에 그대로(명시)
 *   전달되는지 — 접합 paragraph id 단일 원소 집합, 빈 집합이 아님을 직접 확인한다. 접합 문단은
 *   head 의 ParagraphId 를 재사용하면서 runs 만 바뀐다. `FlowPagination.applyTextFlowChange` 는
 *   `if (invalidatedParagraphIds.isNotEmpty())` 게이트로 이 인자가 비면 Tier-1 line layout 캐시의
 *   명시 무효화를 건너뛴다 — 캐시 키의 콘텐츠 해시가 바뀐 runs 를 자동으로 miss 시키므로 결과가
 *   틀리지는 않지만 옛 runs 의 entry 를 미리 지우지 못한다. 이 호출 인자가 그 전달의 증거다.
 * - orphan fail-safe — 대상 [EphemeralPage] 가 어떤 [PermanentPage] 의 `ephemeralPageIds` 에도
 *   등록되어 있지 않으면 (I-D3 위반, 유효 Document 에서는 도달 불가) `NoOp` + 원본 무변동.
 * - 삭제 뒤 커서 — 밴드 앞 문단의 커서는 그대로, 밴드 끝 문단 꼬리의 커서는 접합 문단의 같은
 *   글자 앞, 밴드 안의 커서는 접합점. 밴드 끝 문단 뒤 문단의 커서(그대로)는 chain 재계산이
 *   필요해 실엔진 통합 테스트가 맡는다.
 *
 * 경계 4 케이스(T18)의 실제 산출 정합성 · Undo 왕복(T20(c)) · fit 경계 offset 의 표시 페이지(T30) 는
 * `StubLayoutEngine.resolveCaretPosition` 이 입력과 무관하게 고정 응답을 반환해 실제 fit 계산을
 * 표현할 수 없으므로 실엔진 통합 테스트
 * ([com.starpiece.typen.domain.editor.integration.EditorEngineImplRealLayoutEngineDeletePageIntegrationTest])
 * 영역이다.
 *
 * @see EditorEngineImpl
 * @see <a href="docs/Specs/editor/editor-spec.md">editor Spec §8.7</a>
 */
class EditorEngineImplDeletePageEphemeralTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine, pageTranslation = DefaultElementPageTranslation())
    }

    // =================================================================================
    // R15 — invalidatedParagraphIds 명시 전달
    // =================================================================================

    /**
     * 대상 밴드는 **중간** 자식(`endParaIndex < paragraphs.size`)이다 — 마지막 자식(flow 끝)을
     * 쓰면 `deleteFlowCharRange` 의 선행 break 소비 경로가 owner paragraph 수를 줄이는데,
     * [StubLayoutEngine] 의 `applyTextFlowChange` 는 입력 Document 를 그대로 반환(reflow 0)해
     * 자식의 stale `flowRange` 가 남고 `DocumentValidator` 가 I-EP4 로 거부한다. 그 경로의
     * 실제 산출 정합은 Auto-Disposal 을 수행하는 실엔진 통합 가드 소관이며, 본 테스트의 검증
     * 대상은 어디까지나 호출 인자(R15)다.
     */
    @Test
    fun `EphemeralPage 삭제는 applyTextFlowChange 에 접합 paragraph id 를 invalidatedParagraphIds 로 명시 전달한다`() {
        // parent = ["Hello", "World", "Bye"], 자식 EphemeralPage flowRange = (1,0,2,0) — "World" 전체.
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val worldParagraphId = scenario.paragraphIds[1]
        val document = withTrailingParagraph(scenario)
        val cursor = Cursor(
            paragraphId = worldParagraphId,
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage(scenario.ephemeralPageId)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)

        // R15 — 정확히 1 회 호출, changedPermanentPageIds = owner 단일, invalidatedParagraphIds
        // 는 빈 집합이 아니라 접합 paragraph(= "World" 의 id, head 승계) 단일 원소.
        assertThat(stubLayoutEngine.applyTextFlowChangeCalls).hasSize(1)
        val call = stubLayoutEngine.applyTextFlowChangeCalls.single()
        assertThat(call.changedPermanentPageIds).containsExactly(scenario.parentPermanentPageId)
        assertThat(call.invalidatedParagraphIds).isNotEmpty()
        assertThat(call.invalidatedParagraphIds).containsExactly(worldParagraphId)

        // owner flow — "Hello" 는 무변동, "World" 자리는 head 잔여(빈 runs, id 승계)에 tail
        // ("Bye" 전체)이 접합된 단일 paragraph 로 교체된다.
        val owner = result.document.pages.first { it.id == scenario.parentPermanentPageId }
            as PermanentPage
        assertThat(owner.flow.paragraphs.map { it.id })
            .containsExactly(scenario.paragraphIds[0], worldParagraphId)
            .inOrder()
        assertThat(owner.flow.paragraphs[1].runs.joinToString("") { it.text }).isEqualTo("Bye")

        // 접합점 커서.
        assertThat(result.cursor.paragraphId).isEqualTo(worldParagraphId)
        assertThat(result.cursor.charOffset).isEqualTo(0)
        assertThat(result.selection.isCollapsed).isTrue()
    }

    // =================================================================================
    // 삭제 뒤 커서 — 지워지는 밴드 밖의 커서는 같은 글자 앞에 남는다 (editor Spec §8.7.5)
    // =================================================================================

    /**
     * owner = ["Hello", "World", "Bye"], 대상 밴드 = "World" 전체(`(1,0)..(2,0)`). 커서가 밴드
     * 끝 문단("Bye")의 offset 2 — 'e' 앞 — 에 있으면, "World" 가 지워지고 "Bye" 가 "World" 의
     * id 로 접합되므로 커서는 접합 문단의 offset 2 에 남는다(같은 글자 'e' 앞).
     */
    @Test
    fun `밴드 끝 문단 꼬리의 커서는 접합 문단으로 옮겨 같은 글자 앞에 남는다`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val worldParagraphId = scenario.paragraphIds[1]
        val document = withTrailingParagraph(scenario)
        val owner = document.pages.first { it.id == scenario.parentPermanentPageId } as PermanentPage
        val byeParagraphId = owner.flow.paragraphs[2].id
        val cursor = Cursor(paragraphId = byeParagraphId, charOffset = 2)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.DeletePage(scenario.ephemeralPageId)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.cursor.paragraphId).isEqualTo(worldParagraphId)
        assertThat(result.cursor.charOffset).isEqualTo(2)
        val joined = (result.document.pages.first { it.id == scenario.parentPermanentPageId } as PermanentPage)
            .flow.paragraphs.first { it.id == worldParagraphId }
        assertThat(joined.runs.joinToString("") { it.text }.substring(2)).isEqualTo("e")
        assertThat(result.selection).isEqualTo(Selection.collapsed(result.cursor))
    }

    @Test
    fun `밴드 앞 문단의 커서는 그대로 남는다`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val document = withTrailingParagraph(scenario)
        val cursor = Cursor(paragraphId = scenario.paragraphIds[0], charOffset = 3)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.DeletePage(scenario.ephemeralPageId)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.cursor).isEqualTo(cursor)
    }

    @Test
    fun `밴드 안의 커서는 삭제 접합점으로 옮긴다`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val worldParagraphId = scenario.paragraphIds[1]
        val document = withTrailingParagraph(scenario)
        val cursor = Cursor(paragraphId = worldParagraphId, charOffset = 3)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.DeletePage(scenario.ephemeralPageId)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.cursor.paragraphId).isEqualTo(worldParagraphId)
        assertThat(result.cursor.charOffset).isEqualTo(0)
    }

    /**
     * [EditorEngineFixtures.ephemeralPageScenarioDocument] 의 owner 뒤에 "Bye" paragraph 를 하나
     * 덧붙여 대상 밴드를 **중간** 자식으로 만든다 (자식 `flowRange` 는 그대로 (1,0,2,0) —
     * `endParaIndex(2) < paragraphs.size(3)`).
     */
    private fun withTrailingParagraph(
        scenario: EphemeralPageScenario
    ): Document {
        val owner = scenario.document.pages
            .first { it.id == scenario.parentPermanentPageId } as PermanentPage
        val extendedOwner = PermanentPage(
            id = owner.id,
            pageSettings = owner.pageSettings,
            overlays = owner.overlays,
            flow = TextFlow(
                paragraphs = owner.flow.paragraphs + Paragraph(
                    id = ParagraphId.generate(),
                    format = ParagraphFormat(),
                    runs = listOf(Run(id = RunId.generate(), text = "Bye", format = TextFormat()))
                )
            ),
            ephemeralPageIds = owner.ephemeralPageIds
        )
        return Document(
            id = scenario.document.id,
            pages = scenario.document.pages.map { if (it.id == owner.id) extendedOwner else it },
            metadata = scenario.document.metadata
        )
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
            paragraphId = scenario.paragraphIds[1],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = orphanDocument,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage(scenario.ephemeralPageId)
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
