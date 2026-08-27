package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 단위 테스트 — EditorEngineImpl 의 §5 AddOverlay 본문 (격상 트리거).
 *
 * # 검증 영역 (AC2 핵심 — 격상 트리거 detection)
 *
 * - PermanentPage 단순 추가 — 격상 트리거 0 (AddedToPermanent)
 * - EphemeralPage 격상 트리거 — PromotedAndAdded + PageId 승계 (I-FP3)
 * - PromotionFailureException catch — PromotionFailed outcome + Document 무변동
 * - cursor / selection 보존 (격상 후 ParagraphId 보존)
 * - PermanentPage 분기에서 LayoutEngine.applyTextFlowChange 호출 0 (overlays 흐름 무관)
 * - EphemeralPage 분기에서 LayoutEngine.promote 호출 1 (StubLayoutEngine spy)
 * - 3 종 PageElement (Stroke / Shape / Image) 모두 동일 path
 *
 * # AC2 핵심
 *
 * EphemeralPage 위에 overlay 추가 시 격상 트리거가 누락 없이 발화되어야 합니다 (Editor spec
 * v0.3 §5). 본 테스트는 StubLayoutEngine 의 spy 카운트로 격상 트리거 발화를 검증합니다.
 */
class EditorEngineImplPromotionTriggerTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    // =================================================================================
    // §5 — PermanentPage 단순 추가 (격상 트리거 0)
    // =================================================================================

    /**
     * AC2 — PermanentPage 분기 검증 : overlay 단순 append + AddedToPermanent outcome.
     */
    @Test
    fun `addOverlay to PermanentPage should append overlay with AddedToPermanent outcome`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val targetPermanentPageId = builder.permanentPageIds.first()
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)
        val newOverlay = EditorEngineFixtures.newStrokeOverlay()

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(targetPermanentPageId),
                element = newOverlay
            )
        )

        // outcome : OverlayAdded(AddedToPermanent)
        val outcome = result.outcome
        assertTrue(
            "Outcome must be OverlayAdded for AddOverlay",
            outcome is ExecutionOutcome.OverlayAdded
        )
        assertEquals(
            OverlayAddResult.AddedToPermanent,
            (outcome as ExecutionOutcome.OverlayAdded).result
        )

        // PermanentPage 의 overlays 에 정확히 추가됨.
        val updatedPermanentPage = result.document.pages
            .filterIsInstance<PermanentPage>()
            .first { it.id == targetPermanentPageId }
        assertEquals(1, updatedPermanentPage.overlays.size)
        assertSame(newOverlay, updatedPermanentPage.overlays.single())
    }

    /**
     * AC2 — PermanentPage 분기에서 LayoutEngine.applyTextFlowChange 호출 0
     * (overlays 는 텍스트 흐름과 무관).
     */
    @Test
    fun `addOverlay to PermanentPage should not invoke applyTextFlowChange`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val targetPermanentPageId = builder.permanentPageIds.first()
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(targetPermanentPageId),
                element = EditorEngineFixtures.newStrokeOverlay()
            )
        )

        assertEquals(
            "applyTextFlowChange must not be invoked for PermanentPage overlay add",
            0,
            stubLayoutEngine.applyTextFlowChangeCalls.size
        )
        assertEquals(
            "promote must not be invoked for PermanentPage overlay add",
            0,
            stubLayoutEngine.promoteCalls.size
        )
    }

    /**
     * AC2 — PermanentPage 분기에서 cursor / selection 보존.
     */
    @Test
    fun `addOverlay to PermanentPage should preserve cursor and selection`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val targetPermanentPageId = builder.permanentPageIds.first()
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 3)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(targetPermanentPageId),
                element = EditorEngineFixtures.newStrokeOverlay()
            )
        )

        assertEquals(cursor, result.cursor)
        assertEquals(selection, result.selection)
    }

    // =================================================================================
    // §5 — EphemeralPage 격상 트리거 (AC2 핵심)
    // =================================================================================

    /**
     * AC2 핵심 — EphemeralPage 분기 : 격상 트리거 발동 (LayoutEngine.promote 호출 + spy 카운트 1).
     */
    @Test
    fun `addOverlay to EphemeralPage should trigger promotion and invoke layoutEngine promote once`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val cursor = Cursor(
            pageId = scenario.ephemeralPageId,
            paragraphId = scenario.paragraphIds[1],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)
        val newOverlay = EditorEngineFixtures.newStrokeOverlay()

        engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(scenario.ephemeralPageId),
                element = newOverlay
            )
        )

        // AC2 핵심 — promote 호출 정확히 1 회 (격상 트리거 누락 없이 발화).
        assertEquals(
            "LayoutEngine.promote must be invoked exactly once for EphemeralPage overlay add",
            1,
            stubLayoutEngine.promoteCalls.size
        )
        val promoteCall = stubLayoutEngine.promoteCalls.single()
        assertEquals(scenario.ephemeralPageId, promoteCall.ephemeralPageId)
        assertSame(newOverlay, promoteCall.newOverlay)
    }

    /**
     * AC2 핵심 — EphemeralPage 격상 후 PromotedAndAdded outcome + PageId 승계 (I-FP3).
     */
    @Test
    fun `addOverlay to EphemeralPage should yield PromotedAndAdded outcome with promoted PageId equal to ephemeral PageId`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val cursor = Cursor(
            pageId = scenario.ephemeralPageId,
            paragraphId = scenario.paragraphIds[1],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(scenario.ephemeralPageId),
                element = EditorEngineFixtures.newStrokeOverlay()
            )
        )

        val outcome = result.outcome
        assertTrue(
            "Outcome must be OverlayAdded for AddOverlay on EphemeralPage",
            outcome is ExecutionOutcome.OverlayAdded
        )
        val overlayResult = (outcome as ExecutionOutcome.OverlayAdded).result
        assertTrue(
            "OverlayAddResult must be PromotedAndAdded for EphemeralPage path",
            overlayResult is OverlayAddResult.PromotedAndAdded
        )
        // I-FP3 — promoted PageId 가 격상 전 EphemeralPage 의 PageId 와 동일.
        assertEquals(
            scenario.ephemeralPageId,
            (overlayResult as OverlayAddResult.PromotedAndAdded).promotedPageId
        )
    }

    /**
     * AC2 — StubLayoutEngine happy path(`splitMappings` 미주입 — 기본값 emptyMap)에서 cursor /
     * selection 이 무변경으로 보존됨을 확인한다.
     *
     * splitMappings 가 비어 있으므로 [EditorEngineImpl] 의 `remapCursorAfterPromotion` 은 항상
     * 조기 반환 leg 를 탄다 — 재매핑이 실제로 동작하는 leg(paragraph split 대상)는 real
     * [com.starpiece.docunote.domain.layout.LayoutEngineImpl] 로 구동하는
     * [EditorEnginePromoteCursorRemapGuardTest] 가 담당한다.
     */
    @Test
    fun `addOverlay to EphemeralPage should preserve cursor and selection`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val cursor = Cursor(
            pageId = scenario.ephemeralPageId,
            paragraphId = scenario.paragraphIds[1],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(scenario.ephemeralPageId),
                element = EditorEngineFixtures.newStrokeOverlay()
            )
        )

        assertEquals(
            "Cursor must be preserved across EphemeralPage promotion (relocate is separate)",
            cursor,
            result.cursor
        )
        assertEquals(
            "Selection must be preserved across EphemeralPage promotion",
            selection,
            result.selection
        )
    }

    /**
     * AC2 — EphemeralPage 격상 후 새 Document 인스턴스가 반환됨 (immutable copy-on-write).
     */
    @Test
    fun `addOverlay to EphemeralPage should return new Document instance from layoutEngine promote`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val cursor = Cursor(
            pageId = scenario.ephemeralPageId,
            paragraphId = scenario.paragraphIds[1],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(scenario.ephemeralPageId),
                element = EditorEngineFixtures.newStrokeOverlay()
            )
        )

        assertNotSame(
            "Promoted Document must be a new instance (StubLayoutEngine.promote happy path)",
            scenario.document,
            result.document
        )
        // 격상 후 ephemeralPageId 자리에 PermanentPage (PageId 승계) 가 위치.
        val promotedPage = result.document.pages.firstOrNull { it.id == scenario.ephemeralPageId }
        assertNotNull("Promoted page must exist with the same PageId", promotedPage)
        assertTrue(
            "Promoted page must be PermanentPage (격상 결과)",
            promotedPage is PermanentPage
        )
    }

    // =================================================================================
    // §5 — 격상 atomic transaction 실패 (PromotionFailureException catch)
    // =================================================================================

    /**
     * AC2 — PromotionFailureException catch : PromotionFailed outcome + Document 무변동.
     */
    @Test
    fun `addOverlay to EphemeralPage with promotion failure should yield PromotionFailed outcome and preserve Document`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        stubLayoutEngine.shouldFailPromotion = true
        val cursor = Cursor(
            pageId = scenario.ephemeralPageId,
            paragraphId = scenario.paragraphIds[1],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(scenario.ephemeralPageId),
                element = EditorEngineFixtures.newStrokeOverlay()
            )
        )

        val outcome = result.outcome
        assertTrue(
            "Outcome must be OverlayAdded(PromotionFailed) on promotion failure",
            outcome is ExecutionOutcome.OverlayAdded
        )
        val overlayResult = (outcome as ExecutionOutcome.OverlayAdded).result
        assertTrue(
            "OverlayAddResult must be PromotionFailed",
            overlayResult is OverlayAddResult.PromotionFailed
        )
        // Document 무변동 (atomic transaction 부분 성공 불가능 — 모든 변경 폐기).
        assertSame(
            "Document must be unchanged on promotion failure (atomic transaction)",
            scenario.document,
            result.document
        )
    }

    /**
     * AC2 — PromotionFailureException catch : cursor / selection 무변동.
     */
    @Test
    fun `addOverlay to EphemeralPage with promotion failure should preserve cursor and selection`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        stubLayoutEngine.shouldFailPromotion = true
        val cursor = Cursor(
            pageId = scenario.ephemeralPageId,
            paragraphId = scenario.paragraphIds[1],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(scenario.ephemeralPageId),
                element = EditorEngineFixtures.newStrokeOverlay()
            )
        )

        assertEquals(
            "Cursor must be unchanged on promotion failure",
            cursor,
            result.cursor
        )
        assertEquals(
            "Selection must be unchanged on promotion failure",
            selection,
            result.selection
        )
    }

    // =================================================================================
    // §5 — 3 종 PageElement (Stroke / Shape / Image) 모두 동일 path
    // =================================================================================

    /**
     * AC2 — ShapeElement overlay 도 동일 path (PermanentPage 단순 추가).
     */
    @Test
    fun `addOverlay with ShapeElement to PermanentPage should follow the same AddedToPermanent path`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val targetPermanentPageId = builder.permanentPageIds.first()
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)
        val shapeOverlay = EditorEngineFixtures.newShapeOverlay()

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(targetPermanentPageId),
                element = shapeOverlay
            )
        )

        val outcome = result.outcome
        assertTrue(outcome is ExecutionOutcome.OverlayAdded)
        assertEquals(
            OverlayAddResult.AddedToPermanent,
            (outcome as ExecutionOutcome.OverlayAdded).result
        )
        val updatedPermanentPage = result.document.pages
            .filterIsInstance<PermanentPage>()
            .first { it.id == targetPermanentPageId }
        assertSame(shapeOverlay, updatedPermanentPage.overlays.single())
    }

    /**
     * AC2 — ImageElement overlay 도 동일 path (EphemeralPage 격상 트리거).
     */
    @Test
    fun `addOverlay with ImageElement to EphemeralPage should trigger the same promotion path`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val cursor = Cursor(
            pageId = scenario.ephemeralPageId,
            paragraphId = scenario.paragraphIds[1],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)
        val imageOverlay = EditorEngineFixtures.newImageOverlay()

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(scenario.ephemeralPageId),
                element = imageOverlay
            )
        )

        // 격상 path 동일 — promote 1 회 호출 + PromotedAndAdded outcome.
        assertEquals(1, stubLayoutEngine.promoteCalls.size)
        assertSame(imageOverlay, stubLayoutEngine.promoteCalls.single().newOverlay)

        val outcome = result.outcome
        assertTrue(outcome is ExecutionOutcome.OverlayAdded)
        val overlayResult = (outcome as ExecutionOutcome.OverlayAdded).result
        assertTrue(overlayResult is OverlayAddResult.PromotedAndAdded)
        assertEquals(
            scenario.ephemeralPageId,
            (overlayResult as OverlayAddResult.PromotedAndAdded).promotedPageId
        )
    }
}
