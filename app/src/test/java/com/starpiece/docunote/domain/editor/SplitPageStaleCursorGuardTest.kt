package com.starpiece.docunote.domain.editor

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.domain.document.findParagraph
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Test

/**
 * `SplitPageAtCursor` 진입부의 `paragraphId` 권위 소비 정책 가드 — 실 [LayoutEngineImpl] +
 * [EditorEngineImpl] 2단 조립, 순수 JVM.
 *
 * [Cursor] 는 페이지 정체를 보유하지 않는다(구 D2=C, ADR-0031, ADR-0037) — `paragraphId` 만이
 * 유일한 권위 식별자다. split 진입부는 그 `paragraphId` 로부터 소유 페이지·표시 페이지를
 * 소비 시점에 재해석해야 한다. 이 재해석 계약이 깨지면(과거 pageId 캐시 축 잔존 시절처럼)
 * 자식 chain 이 축소돼 소유·표시 페이지가 문서에서 소멸한 상태로 페이지 나누기를 실행할 때
 * 결정론적으로 크래시할 수 있었다.
 *
 * # leg 구성
 *
 * - **G1-a** : 오버플로 자식 chain 이 축소된 뒤(과거 소멸 축이던 위치)에도 유효한
 *   `paragraphId`(straddle 없는 위치)로는 분할이 정상 성공해야 한다.
 * - **G1-b** : 동일 chain 축소 상태이지만 `paragraphId` 가 오버플로 자식 페이지의 내부(첫
 *   문단 아님)를 가리켜, `LayoutEngineImpl.split` 의 자식 경계 정렬 사전조건이 거부하는
 *   위치 — 이 국면은 우아한 실패(SplitFailed)로 남는다.
 * - **G1-c** : `paragraphId` 자체가 문서에 없는 최종 국면 — SplitFailed 로 강등돼야
 *   한다(무음 크래시가 아니다).
 * - **G1-d** : paragraph 의 소유 페이지(anchor)와 실제 표시 페이지가 다른 경우(자식-origin)
 *   — overlay 는 anchor 가시 밴드 불변에 따라 전량 anchor 에 잔존해야 한다(ADR-0033 D2=A,
 *   분배 판정 자체 생략).
 * - **G1-e** : 분할 성공 후 Undo 로 되돌린 cursor 로 재-분할해도 안전해야 한다.
 * - **G2** : `ApplyPageSettings` 로 실제 오버플로 자식 chain 이 축소되는 경로 — 합성 각인이
 *   아니라 실사용 흐름에서도 같은 축소 국면이 재현됨을 봉인한다.
 *
 * 전 leg 공통 조립은 [MockTextMeasurement] + [MockSingleLineBreaker] + 작은 `pageSettings`
 * ([LayoutEngineV2Fixtures.smallPageSettings]) 로 자식 chain 형성을 결정론으로 유도한다 —
 * `androidx.*` / `android.*` 의존 0.
 */
class SplitPageStaleCursorGuardTest {

    private fun newLayoutEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default()
    )

    /**
     * G1 계열(a~e) 공통 문서 — 15 paragraph 오버플로(자식 3개) 를 10 paragraph 로 축소해
     * 자식 chain 을 3 → 2 로 줄인 결과.
     *
     * @property document 축소 후 Document (단일 [PermanentPage] + 자식 2개).
     * @property parentPageId 부모 [PermanentPage] 의 [PageId].
     * @property ids0 축소 전 자식 3개의 [PageId] 목록.
     * @property ids1 축소 후 자식 2개의 [PageId] 목록 (== `ids0.take(2)`).
     * @property discardedId 축소로 소멸한 자식 [PageId] (`ids0[2]`) — 문서 전체에서 부재.
     */
    private data class StaleCursorFixture(
        val document: Document,
        val parentPageId: PageId,
        val ids0: List<PageId>,
        val ids1: List<PageId>,
        val discardedId: PageId
    )

    private fun buildStaleCursorFixture(engine: LayoutEngineImpl): StaleCursorFixture {
        val (baseDoc, parentPageId) = LayoutEngineV2Fixtures.overflowDocument15()
        val baseResult = engine.applyTextFlowChange(baseDoc, setOf(parentPageId), emptySet())
        val baseParent = baseResult.pages.first { it.id == parentPageId } as PermanentPage
        val ids0 = baseParent.ephemeralPageIds
        assertWithMessage("전제 — 15 paragraphs/4-fit → 자식 3개").that(ids0).hasSize(3)

        val shrunkParagraphs = baseParent.flow.paragraphs.take(10)
        val shrunkDoc = LayoutEngineV2Fixtures.replaceParentFlow(baseResult, baseParent, shrunkParagraphs)
        val shrunkResult = engine.applyTextFlowChange(shrunkDoc, setOf(parentPageId), emptySet())
        val shrunkParent = shrunkResult.pages.first { it.id == parentPageId } as PermanentPage
        val ids1 = shrunkParent.ephemeralPageIds
        assertWithMessage("전제 — 10 paragraphs/4-fit → 자식 2개(chain 감소)").that(ids1).hasSize(2)
        assertWithMessage("전제 — chain 감소 후 앞 2개 id 는 보존돼야 한다")
            .that(ids1).isEqualTo(ids0.take(2))

        val discardedId = ids0[2]
        assertWithMessage("전제 — pool 말미 잉여 id 는 문서 전체에서 부재해야 한다")
            .that(shrunkResult.pages.map { it.id }).doesNotContain(discardedId)

        return StaleCursorFixture(shrunkResult, parentPageId, ids0, ids1, discardedId)
    }

    private fun paragraphIdAt(document: Document, parentPageId: PageId, index: Int): ParagraphId {
        val parent = document.pages.first { it.id == parentPageId } as PermanentPage
        return parent.flow.paragraphs[index].id
    }

    // =================================================================================
    // G1-a — chain 축소 후에도 유효한 straddle 없는 paragraphId → 정상 성공해야 한다
    // =================================================================================

    @Test
    fun `G1-a paragraph in shrunk chain with straddle-free position should split successfully`() {
        val layoutEngine = newLayoutEngine()
        val fixture = buildStaleCursorFixture(layoutEngine)
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)

        // P9(index 8) — 자식 [8,10) 의 시작 문단이라 straddle 없음.
        val p9Id = paragraphIdAt(fixture.document, fixture.parentPageId, index = 8)
        val cursor = Cursor(paragraphId = p9Id, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = fixture.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertWithMessage("outcome 은 Success 여야 한다 (was: ${result.outcome})")
            .that(result.outcome).isEqualTo(ExecutionOutcome.Success)

        val permanentPages = result.document.pages.filterIsInstance<PermanentPage>()
        assertWithMessage("분할 결과 PermanentPage 는 2개(anchor + 새 P')여야 한다")
            .that(permanentPages).hasSize(2)

        val anchorAfter = permanentPages.first { it.id == fixture.parentPageId }
        assertWithMessage("anchor 잔존 flow 는 P1..P8 (8개)여야 한다")
            .that(anchorAfter.flow.paragraphs.map { it.runs.joinToString("") { r -> r.text } })
            .isEqualTo((1..8).map { "P$it" })

        val newPermanent = permanentPages.first { it.id != fixture.parentPageId }
        assertWithMessage("새 P' 의 첫 문단은 \"P9\" 여야 한다")
            .that(newPermanent.flow.paragraphs.first().runs.joinToString("") { it.text })
            .isEqualTo("P9")

        assertWithMessage("결과 cursor 의 paragraphId 는 P9 여야 한다")
            .that(result.cursor.paragraphId).isEqualTo(p9Id)
        assertWithMessage("결과 cursor 의 charOffset 은 0 이어야 한다")
            .that(result.cursor.charOffset).isEqualTo(0)
        // 회귀 안전망 — AC1 증거로는 계상하지 않는다(진입 재해석은 paragraphId 로부터 소비
        // 시점에 산출하므로 이 단언이 통과해도 재해석 적용의 증거가 되지 못한다). 결과 커서가
        // 문서에 없는 paragraph 를 가리키는(dangling) 회귀만 막는다.
        assertWithMessage("결과 cursor.paragraphId 는 결과 문서 안에 존재해야 한다(회귀 안전망)")
            .that(result.document.findParagraph(result.cursor.paragraphId)).isNotNull()

        DocumentValidator.validate(result.document)
    }

    // =================================================================================
    // G1-b — 동일 chain 축소 상태 + 자식 내부(첫 문단 아님) paragraphId → 우아한 실패로 남는다
    // =================================================================================

    @Test
    fun `G1-b paragraph in shrunk chain with mid-child position should fail gracefully not crash`() {
        val layoutEngine = newLayoutEngine()
        val fixture = buildStaleCursorFixture(layoutEngine)
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)

        // P6(index 5) — 자식 [4,8) 의 내부(첫 문단 아님) → splitParaIndex=5 가 그 자식을 straddle.
        val p6Id = paragraphIdAt(fixture.document, fixture.parentPageId, index = 5)
        val cursor = Cursor(paragraphId = p6Id, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = fixture.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertWithMessage("outcome 은 SplitFailed 여야 한다 (was: ${result.outcome})")
            .that(result.outcome).isInstanceOf(ExecutionOutcome.SplitFailed::class.java)
        val cause = (result.outcome as ExecutionOutcome.SplitFailed).cause
        assertWithMessage("cause 문면에 straddle 대상 splitParaIndex=5 가 있어야 한다")
            .that(cause.message).contains("straddles splitParaIndex=5")

        assertWithMessage("document 는 입력과 동일 인스턴스여야 한다(atomic 보수적 보장)")
            .that(result.document).isSameInstanceAs(fixture.document)
        assertWithMessage("cursor 는 입력과 동일 인스턴스여야 한다")
            .that(result.cursor).isSameInstanceAs(cursor)
        assertWithMessage("selection 은 입력과 동일 인스턴스여야 한다")
            .that(result.selection).isSameInstanceAs(selection)
        assertWithMessage(
            "SplitFailed 강등 경로는 undo 스택을 오염시키지 않아야 한다 — 이 leg 는 전용 " +
                "EditorEngineImpl 인스턴스를 쓰므로 canUndo 는 push 0 을 뜻한다"
        ).that(editorEngine.canUndo).isFalse()
    }

    // =================================================================================
    // G1-c — 문서에 없는 paragraphId → 진입 최종 국면 강등
    // =================================================================================

    @Test
    fun `G1-c valid page but dangling paragraphId should degrade to SplitFailed at entry`() {
        val layoutEngine = newLayoutEngine()
        val fixture = buildStaleCursorFixture(layoutEngine)
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)

        val danglingParagraphId = ParagraphId.generate()
        val cursor = Cursor(paragraphId = danglingParagraphId, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = fixture.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertWithMessage("outcome 은 SplitFailed 여야 한다 (was: ${result.outcome})")
            .that(result.outcome).isInstanceOf(ExecutionOutcome.SplitFailed::class.java)
        val cause = (result.outcome as ExecutionOutcome.SplitFailed).cause
        assertWithMessage("cause 문면에 진입 최종 국면 표지 \"Split failed at entry\" 가 있어야 한다")
            .that(cause.message).contains("Split failed at entry")
        assertWithMessage("cause 문면에 소멸 paragraphId 원문이 있어야 한다")
            .that(cause.message).contains(danglingParagraphId.raw)

        assertWithMessage("document 는 입력과 동일 인스턴스여야 한다")
            .that(result.document).isSameInstanceAs(fixture.document)
        assertWithMessage("cursor 는 입력과 동일 인스턴스여야 한다")
            .that(result.cursor).isSameInstanceAs(cursor)
        assertWithMessage("selection 은 입력과 동일 인스턴스여야 한다")
            .that(result.selection).isSameInstanceAs(selection)
        assertWithMessage(
            "진입 최종 국면 강등도 undo 스택을 오염시키지 않아야 한다 — 이 leg 는 전용 " +
                "EditorEngineImpl 인스턴스를 쓰므로 canUndo 는 push 0 을 뜻한다"
        ).that(editorEngine.canUndo).isFalse()
    }

    // =================================================================================
    // G1-d — 소유 페이지와 실제 표시 페이지가 다른 paragraph → overlay 재분배 판별
    // =================================================================================

    /**
     * G1-d — paragraph 의 소유 페이지(anchor)는 문서에 존재하지만 그 실제 표시 페이지가
     * anchor 가 아닌 경우(자식-origin), overlay 분배가 Iter02 D2=A(자식-origin 은 분배 생략 —
     * 전량 잔존)를 따르는지 판별한다.
     *
     * 이중 overlay(o1 / o2, 둘 다 anchor 가시 밴드 0~200,000 안)로 "마지막 가시 line top
     * clamp" 계열 오수리(단일 overlay 로는 우연히 통과할 수 있는 D2=C 형 오수리)를 걸러낸다.
     * 오라클은 등치 리터럴이다 — `isAtLeast` 류 공허 단언은 이동량 0 을 증명하지 못한다.
     */
    @Test
    fun `G1-d paragraph owner valid but not display page - child-origin split keeps anchor overlays untouched`() {
        val layoutEngine = newLayoutEngine()
        val fixture = buildStaleCursorFixture(layoutEngine)

        // anchor(parent) 에 overlay 2개 각인 — 둘 다 anchor 가시 밴드(0~200,000) 안.
        val o1 = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 100_000L, right = 10_000L, bottom = 150_000L)
        )
        val o2 = EditorEngineFixtures.newStrokeOverlay(
            bounds = RectEMU(left = 0L, top = 160_000L, right = 10_000L, bottom = 190_000L)
        )
        val documentWithOverlay = LayoutEngineV2Fixtures.withOverlays(
            fixture.document, fixture.parentPageId, listOf(o1, o2)
        )
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)

        // cursor 의 paragraph(P9) 소유 페이지는 anchor 이지만, 실제 표시 페이지는 자식 ids0[1].
        val p9Id = paragraphIdAt(documentWithOverlay, fixture.parentPageId, index = 8)
        val cursor = Cursor(paragraphId = p9Id, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = documentWithOverlay,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertWithMessage("outcome 은 Success 여야 한다 (was: ${result.outcome})")
            .that(result.outcome).isEqualTo(ExecutionOutcome.Success)

        val permanentPages = result.document.pages.filterIsInstance<PermanentPage>()
        val newPermanent = permanentPages.first { it.id != fixture.parentPageId }
        assertWithMessage("새 P' 의 첫 문단은 \"P9\" 여야 한다")
            .that(newPermanent.flow.paragraphs.first().runs.joinToString("") { it.text })
            .isEqualTo("P9")

        val anchorAfter = permanentPages.first { it.id == fixture.parentPageId }
        assertWithMessage(
            "자식-origin 분할(D2=A) — anchor 가시 밴드는 분할 전후 불변이므로 overlay 는 " +
                "전량 anchor 에 잔존해야 한다(이동 0)"
        ).that(anchorAfter.overlays.map { it.id }).containsExactly(o1.id, o2.id)
        assertWithMessage("잔존 overlay 의 bounds 는 무변동이어야 한다(이동 0 을 등치로 봉인)")
            .that(anchorAfter.overlays.map { it.bounds.top }).containsExactly(100_000L, 160_000L)
        assertWithMessage("새 P' 에는 overlay 가 없어야 한다")
            .that(newPermanent.overlays).isEmpty()

        DocumentValidator.validate(result.document)
    }

    // =================================================================================
    // G1-e — 분할 성공 후 Undo 로 되돌린 cursor 로 재-분할해도 안전해야 한다
    // =================================================================================

    @Test
    fun `G1-e re-split with cursor restored by Undo after a successful split should still succeed`() {
        val layoutEngine = newLayoutEngine()
        val fixture = buildStaleCursorFixture(layoutEngine)
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)

        val p9Id = paragraphIdAt(fixture.document, fixture.parentPageId, index = 8)
        val cursor = Cursor(paragraphId = p9Id, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val splitResult = editorEngine.execute(
            document = fixture.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )
        assertWithMessage("split 1차는 Success 여야 한다 (was: ${splitResult.outcome})")
            .that(splitResult.outcome).isEqualTo(ExecutionOutcome.Success)

        val undoResult = editorEngine.execute(
            document = splitResult.document,
            cursor = splitResult.cursor,
            selection = splitResult.selection,
            command = EditorCommand.Undo
        )
        assertWithMessage("Undo 는 Success 여야 한다 (was: ${undoResult.outcome})")
            .that(undoResult.outcome).isEqualTo(ExecutionOutcome.Success)
        // Cursor 는 페이지 정체를 보유하지 않으므로(구 D2=C), Undo 복원 전제는
        // (paragraphId, charOffset) 완전 보존 + 생존 밴드(fixture 로 이미 산출된
        // fixture.document 의 page id 목록, resolveCaretPosition 재호출 금지)로 검증한다.
        assertWithMessage("전제 — Undo 는 split 이전 cursor 를 그대로 복원해야 한다")
            .that(undoResult.cursor).isEqualTo(cursor)
        assertWithMessage("전제 — Undo 는 split 이전 page 목록(생존 밴드 포함)으로 되돌아가야 한다")
            .that(undoResult.document.pages.map { it.id }).isEqualTo(fixture.document.pages.map { it.id })

        val resplitResult = editorEngine.execute(
            document = undoResult.document,
            cursor = undoResult.cursor,
            selection = undoResult.selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertWithMessage("재-split 은 Success 여야 한다 (was: ${resplitResult.outcome})")
            .that(resplitResult.outcome).isEqualTo(ExecutionOutcome.Success)
        val permanentPages = resplitResult.document.pages.filterIsInstance<PermanentPage>()
        assertWithMessage("재-split 결과 PermanentPage 는 2개여야 한다").that(permanentPages).hasSize(2)
        val newPermanent = permanentPages.first { it.id != fixture.parentPageId }
        assertWithMessage("재-split 결과 새 P' 의 첫 문단은 \"P9\" 여야 한다(1차와 동일 리터럴)")
            .that(newPermanent.flow.paragraphs.first().runs.joinToString("") { it.text })
            .isEqualTo("P9")
    }

    // =================================================================================
    // G2 — ApplyPageSettings 로 실사용 chain 축소 경로 재현 (합성 각인 아님)
    // =================================================================================

    @Test
    fun `G2 organic chain shrink via ApplyPageSettings should also split successfully after reinterpretation`() {
        val layoutEngine = newLayoutEngine()
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)

        val (baseDoc, parentPageId) = LayoutEngineV2Fixtures.overflowDocument15()
        val overflowed = layoutEngine.applyTextFlowChange(baseDoc, setOf(parentPageId), emptySet())
        val parent = overflowed.pages.first { it.id == parentPageId } as PermanentPage
        val ids0 = parent.ephemeralPageIds
        assertWithMessage("전제 — 15 paragraphs/4-fit → 자식 3개").that(ids0).hasSize(3)

        // 유기적 각인 — 마지막 자식의 시작 문단(P13, index 12)을 가리키는 커서 (탭 히트가
        //   만드는 정합 상태 재현).
        val lastChildId = ids0[2]
        val p13Id = paragraphIdAt(overflowed, parentPageId, index = 12)
        val cursor = Cursor(paragraphId = p13Id, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val settingsResult = editorEngine.execute(
            document = overflowed,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.ApplyPageSettings(
                pageId = parentPageId,
                pageSettings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 300_000L)
            )
        )
        assertWithMessage("ApplyPageSettings 는 Success 여야 한다 (was: ${settingsResult.outcome})")
            .that(settingsResult.outcome).isEqualTo(ExecutionOutcome.Success)
        assertWithMessage("전제 — ApplyPageSettings 는 cursor 를 원형 보존해야 한다")
            .that(settingsResult.cursor).isEqualTo(cursor)
        assertWithMessage("전제 — chain 축소로 마지막 자식은 문서에서 소멸해야 한다")
            .that(settingsResult.document.pages.map { it.id }).doesNotContain(lastChildId)
        assertWithMessage("전제 — P13 은 reflow 이후에도 생존해야 한다")
            .that(settingsResult.document.findParagraph(p13Id)).isNotNull()
        assertWithMessage("전제 — P13 의 표시 권위는 reflow 후 축소된 chain 의 두 번째 자식 밴드로 귀속돼야 한다")
            .that(
                layoutEngine.resolveCaretPosition(
                    settingsResult.document,
                    settingsResult.cursor.paragraphId,
                    settingsResult.cursor.charOffset,
                    settingsResult.cursor.affinity
                )?.pageId
            )
            .isEqualTo(ids0[1])

        val splitResult = editorEngine.execute(
            document = settingsResult.document,
            cursor = settingsResult.cursor,
            selection = settingsResult.selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertWithMessage("split 은 Success 여야 한다 (was: ${splitResult.outcome})")
            .that(splitResult.outcome).isEqualTo(ExecutionOutcome.Success)
        val permanentPages = splitResult.document.pages.filterIsInstance<PermanentPage>()
        assertWithMessage("split 결과 PermanentPage 는 2개여야 한다").that(permanentPages).hasSize(2)
        val newPermanent = permanentPages.first { it.id != parentPageId }
        assertWithMessage("새 P' 의 첫 문단은 \"P13\" 이어야 한다")
            .that(newPermanent.flow.paragraphs.first().runs.joinToString("") { it.text })
            .isEqualTo("P13")

        DocumentValidator.validate(splitResult.document)
    }
}
