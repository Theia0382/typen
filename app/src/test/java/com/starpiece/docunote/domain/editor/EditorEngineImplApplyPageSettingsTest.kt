package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.findPage
import com.starpiece.docunote.domain.document.model.Orientation
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * DOCUNOTE-158 Iteration 3 Stage 2 단위 테스트 — EditorEngineImpl 의 Editor v0.5 spec §11.1
 * `EditorCommand.ApplyPageSettings` 본문 (`executeApplyPageSettings`).
 *
 * # 검증 영역 (D_ITER3-3 = A 정합)
 *
 * - **PermanentPage 정상 적용** — pageSettings 교체 + LayoutEngine.applyTextFlowChange 호출
 *   (UDQ_ITER3-9 = A — 변경 PermanentPage 만 reflow).
 * - **EphemeralPage 입력 NoOp** — UDQ_ITER3-4 = B 정합 (Iteration 3 한정 PermanentPage 만 허용).
 * - **PageId 미발견 NoOp** — Document 에 없는 PageId 입력 시 무변동.
 * - **cursor / selection 보존** — pageSettings 변경은 paragraph 식별자 / charOffset 영향 0.
 * - **흐름 격리 (I-FP5 / UDQ_ITER3-9 = A)** — 다른 PermanentPage 영향 0 (changedPermanentPageIds
 *   에 대상 PageId 만 포함).
 *
 * # AC 정합
 *
 * | AC | 검증 |
 * |----|------|
 * | AC1 | EditorCommand.ApplyPageSettings sealed 자식 신설 (sealed when exhaustive — 컴파일러 검증) |
 * | AC2 | executeApplyPageSettings 본문 (UDQ_ITER3-4 = B / UDQ_ITER3-9 = A) |
 *
 * @see com.starpiece.docunote.domain.editor.EditorEngineImpl.executeApplyPageSettings
 */
class EditorEngineImplApplyPageSettingsTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    // =================================================================================
    // PermanentPage 정상 적용 — pageSettings 교체 + reflow
    // =================================================================================

    /**
     * AC2 핵심 — PermanentPage 입력 + 새 PageSettings → Document.pages 안 PermanentPage 의
     * pageSettings 가 갱신 + LayoutEngine.applyTextFlowChange 호출 + outcome = Success.
     */
    @Test
    fun `applyPageSettings on PermanentPage should replace pageSettings and reflow`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)
        val targetPageId = builder.permanentPageIds.first()
        val newPageSettings = PageSettings(
            pageSize = PageSize.A5,
            margins = PageMargins.DEFAULT_40MM,
            orientation = Orientation.Landscape
        )

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.ApplyPageSettings(
                pageId = targetPageId,
                pageSettings = newPageSettings
            )
        )

        // outcome = Success
        assertEquals(ExecutionOutcome.Success, result.outcome)

        // Document.pages 안 PermanentPage 의 pageSettings 가 갱신됨.
        val updatedPage = result.document.findPage(targetPageId)
        assertTrue("Updated page must remain PermanentPage", updatedPage is PermanentPage)
        val updatedPermanentPage = updatedPage as PermanentPage
        assertEquals(newPageSettings, updatedPermanentPage.pageSettings)

        // immutable copy-on-write — 새 인스턴스 산출.
        val originalPermanentPage = builder.document.findPage(targetPageId) as PermanentPage
        assertNotSame(
            "PermanentPage 인스턴스가 새로 생성되어야 함 (immutable copy-on-write)",
            originalPermanentPage,
            updatedPermanentPage
        )

        // flow / overlays / ephemeralPageIds 보존 — instance identity 정합 (구조적 sharing).
        assertSame(
            "flow 인스턴스 보존 (UDQ_ITER3-9 = A — 본 command 의 영향 범위 한정)",
            originalPermanentPage.flow,
            updatedPermanentPage.flow
        )

        // LayoutEngine.applyTextFlowChange 호출 1 회 + changedPermanentPageIds = setOf(targetPageId).
        assertEquals(1, stubLayoutEngine.applyTextFlowChangeCalls.size)
        val recordedCall = stubLayoutEngine.applyTextFlowChangeCalls.first()
        assertEquals(setOf(targetPageId), recordedCall.changedPermanentPageIds)
    }

    /**
     * cursor / selection 보존 — pageSettings 변경은 paragraph 식별자 / charOffset 영향 0.
     */
    @Test
    fun `applyPageSettings should preserve cursor and selection`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)
        val targetPageId = builder.permanentPageIds.first()

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.ApplyPageSettings(
                pageId = targetPageId,
                pageSettings = PageSettings(pageSize = PageSize.A5)
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        // cursor 보존 — paragraphId / charOffset / pageId 모두 동일.
        assertEquals(cursor, result.cursor)
        // selection 보존 — collapsed 상태 유지.
        assertEquals(selection, result.selection)
    }

    // =================================================================================
    // EphemeralPage 입력 NoOp — UDQ_ITER3-4 = B 정합
    // =================================================================================

    /**
     * UDQ_ITER3-4 = B 정합 — EphemeralPage PageId 입력 시 NoOp + Document 무변동.
     *
     * EphemeralPage 의 pageSettings 는 부모 PermanentPage 사본 (I-EP2) — 자식 EphemeralPage 의
     * pageSettings 변경은 반드시 부모 PermanentPage PageId 입력으로만 수행. Iteration 3 영역
     * 한정 PermanentPage 만 허용 (EphemeralPage 입력은 NoOp).
     */
    @Test
    fun `applyPageSettings on EphemeralPage should be NoOp without document mutation`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val cursor = Cursor(
            pageId = scenario.parentPermanentPageId,
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)
        val newPageSettings = PageSettings(pageSize = PageSize.A5)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.ApplyPageSettings(
                pageId = scenario.ephemeralPageId,
                pageSettings = newPageSettings
            )
        )

        // outcome = NoOp (UDQ_ITER3-4 = B)
        assertTrue(
            "Outcome must be NoOp for EphemeralPage input (UDQ_ITER3-4 = B), was: ${result.outcome}",
            result.outcome is ExecutionOutcome.NoOp
        )

        // Document referential equality 보존 — 무변동.
        assertSame(
            "Document instance must be unchanged for EphemeralPage NoOp",
            scenario.document,
            result.document
        )

        // cursor / selection 보존.
        assertEquals(cursor, result.cursor)
        assertEquals(selection, result.selection)

        // LayoutEngine.applyTextFlowChange 호출 0 — 무변동.
        assertEquals(
            "applyTextFlowChange must not be called for EphemeralPage NoOp",
            0,
            stubLayoutEngine.applyTextFlowChangeCalls.size
        )
    }

    // =================================================================================
    // 미발견 PageId NoOp
    // =================================================================================

    /**
     * Document 안에 없는 PageId 입력 시 NoOp + Document 무변동.
     */
    @Test
    fun `applyPageSettings with unknown pageId should be NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)
        val unknownPageId = PageId.generate()
        val newPageSettings = PageSettings(pageSize = PageSize.A5)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.ApplyPageSettings(
                pageId = unknownPageId,
                pageSettings = newPageSettings
            )
        )

        // outcome = NoOp (page-not-found)
        assertTrue(
            "Outcome must be NoOp for unknown pageId, was: ${result.outcome}",
            result.outcome is ExecutionOutcome.NoOp
        )

        // Document referential equality 보존.
        assertSame(
            "Document instance must be unchanged for unknown pageId NoOp",
            builder.document,
            result.document
        )

        // cursor / selection 보존.
        assertEquals(cursor, result.cursor)
        assertEquals(selection, result.selection)

        // LayoutEngine.applyTextFlowChange 호출 0.
        assertEquals(0, stubLayoutEngine.applyTextFlowChangeCalls.size)
    }

    // =================================================================================
    // 흐름 격리 — UDQ_ITER3-9 = A (변경 PermanentPage 만 reflow)
    // =================================================================================

    /**
     * UDQ_ITER3-9 = A 정합 — 2 PermanentPage Document 에서 한쪽만 변경 시 다른 PermanentPage 의
     * pageSettings 는 영향 0 + applyTextFlowChange.changedPermanentPageIds 에 대상 PageId 만 포함.
     */
    @Test
    fun `applyPageSettings on one PermanentPage should not affect other PermanentPage`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "First page text",
            page2ParagraphText = "Second page text"
        )
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)
        val targetPageId = builder.permanentPageIds[0]
        val otherPageId = builder.permanentPageIds[1]
        val newPageSettings = PageSettings(pageSize = PageSize.A5)

        val originalOtherPage = builder.document.findPage(otherPageId) as PermanentPage
        val originalOtherPageSettings = originalOtherPage.pageSettings

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.ApplyPageSettings(
                pageId = targetPageId,
                pageSettings = newPageSettings
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)

        // 대상 PermanentPage — pageSettings 갱신.
        val updatedTargetPage = result.document.findPage(targetPageId) as PermanentPage
        assertEquals(newPageSettings, updatedTargetPage.pageSettings)

        // 다른 PermanentPage — pageSettings 보존 (referential equality 정합).
        val updatedOtherPage = result.document.findPage(otherPageId) as PermanentPage
        assertEquals(
            "Other PermanentPage 의 pageSettings 가 변경되지 않아야 함 (UDQ_ITER3-9 = A — 흐름 격리)",
            originalOtherPageSettings,
            updatedOtherPage.pageSettings
        )

        // 다른 PermanentPage 인스턴스 자체도 referential equality 보존 (구조적 sharing).
        assertSame(
            "Other PermanentPage 인스턴스가 보존되어야 함 (immutable copy-on-write 의 구조적 sharing)",
            originalOtherPage,
            updatedOtherPage
        )

        // applyTextFlowChange 호출 1 회 + changedPermanentPageIds = setOf(targetPageId) — 다른
        // PermanentPage 영향 0 (UDQ_ITER3-9 = A 정합).
        assertEquals(1, stubLayoutEngine.applyTextFlowChangeCalls.size)
        val recordedCall = stubLayoutEngine.applyTextFlowChangeCalls.first()
        assertEquals(
            "changedPermanentPageIds 는 대상 PageId 만 포함해야 함 (다른 PermanentPage 영향 0)",
            setOf(targetPageId),
            recordedCall.changedPermanentPageIds
        )
    }

    /**
     * Editor v0.5 spec §11.1 — sealed interface exhaustive 정합 검증 (smoke test).
     *
     * EditorCommand.ApplyPageSettings 가 sealed interface 의 자식으로 신설되었음을 검증
     * (when exhaustive — 미구현 시 컴파일러 오류).
     */
    @Test
    fun `applyPageSettings should be a sealed child of EditorCommand`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val targetPageId = builder.permanentPageIds.first()
        val command: EditorCommand = EditorCommand.ApplyPageSettings(
            pageId = targetPageId,
            pageSettings = PageSettings(pageSize = PageSize.A5)
        )

        // sealed when 분기 — ApplyPageSettings 자식 정합 (컴파일러가 exhaustive 검증).
        val isApplyPageSettings: Boolean = when (command) {
            is EditorCommand.ApplyPageSettings -> {
                assertEquals(targetPageId, command.pageId)
                assertEquals(PageSize.A5, command.pageSettings.pageSize)
                true
            }
            else -> false
        }
        assertTrue("EditorCommand.ApplyPageSettings sealed 자식이어야 함", isApplyPageSettings)
    }

    /**
     * UDQ_ITER3-4 = B 정합 — NoOp outcome 의 reason 안에 도메인 명명 포함 검증.
     */
    @Test
    fun `applyPageSettings on EphemeralPage should report ephemeral input reason`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val cursor = Cursor(
            pageId = scenario.parentPermanentPageId,
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.ApplyPageSettings(
                pageId = scenario.ephemeralPageId,
                pageSettings = PageSettings(pageSize = PageSize.A5)
            )
        )

        val outcome = result.outcome
        assertTrue(
            "Outcome must be NoOp for EphemeralPage input, was: $outcome",
            outcome is ExecutionOutcome.NoOp
        )
        val noOp = outcome as ExecutionOutcome.NoOp
        assertTrue(
            "NoOp reason must indicate ephemeral page input, was: ${noOp.reason}",
            noOp.reason.contains("ephemeral")
        )
    }
}
