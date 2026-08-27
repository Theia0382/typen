package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.RecordingLogger
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `AddOverlay` 의 `targetPageId` dangling 폴백 사다리(D3=A) 가드 — 순수 JVM, [StubLayoutEngine]
 * 조립.
 *
 * `targetPageId` 는 손글씨 / 도형이 그려진 band 의 ownerPageId 또는 이미지 삽입 시점의
 * 커서 유래 값이며, 선행 명령의 mutation 으로 그 페이지가 소멸한 뒤 dispatch 되면 dangling
 * 상태가 된다. `executeAddOverlay` 는 이 국면에서 크래시하는 대신 사다리(① cursor 소유
 * PermanentPage → ② 첫 PermanentPage → ③ NoOp)로 element 귀속을 보존한다.
 *
 * # leg 구성
 *
 * - **leg A**: dangling targetPageId + 유효 cursor.paragraphId → cursor 소유 PermanentPage
 *   귀속(사다리 ①) + warning 1 회 + 관측 tag.
 * - **leg A2**: 사다리 ① 의 산출원 판별 — `cursor.pageId` 와 `cursor.paragraphId` 의 소유
 *   페이지를 **서로 다른 리터럴**로 갈라, 귀속이 `paragraphId`(ADR-0031 SSoT) 를 따르고
 *   `pageId` 를 따르지 않음을 고정한다.
 * - **leg B**: dangling targetPageId + 무효 paragraphId → 첫 PermanentPage 귀속(사다리 ②) +
 *   warning 1 회.
 * - **leg C**: 유효 EphemeralPage targetPageId → 격상 직행(사다리 미경유 — warning 0 회).
 * - **leg D**: PermanentPage 전무 문서(EphemeralPage 1장) → NoOp + document 무변동 + warning 0 회.
 * - **leg D2**: `pages` 자체가 빈 문서 → 동일 NoOp 계약 (삭제된 presentation
 *   `resolveTargetPageIdForOverlay` 의 "empty document resolves to null" 계약 승계).
 *
 * @see EditorEngineImpl.executeAddOverlay
 * @see <a href="/Docs/Decisions/ADR-0031-커서식별자계약과소비시점재해석">ADR-0031</a>
 */
class AddOverlayStaleTargetGuardTest {

    @Test
    fun `leg A - dangling targetPageId with valid cursor paragraphId falls back to cursor-owned PermanentPage`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument("Page1Text", "Page2Text")
        val page1Id = builder.permanentPageIds[0]
        val page2Id = builder.permanentPageIds[1]
        val cursor = Cursor(pageId = page2Id, paragraphId = builder.paragraphIds[1], charOffset = 0)
        val selection = Selection.collapsed(cursor)
        val staleId = PageId.generate()
        val newOverlay = EditorEngineFixtures.newStrokeOverlay()
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), logger = logger)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(pageId = staleId, element = newOverlay)
        )

        val outcome = result.outcome
        assertTrue(outcome is ExecutionOutcome.OverlayAdded)
        assertEquals(
            OverlayAddResult.AddedToPermanent,
            (outcome as ExecutionOutcome.OverlayAdded).result
        )
        val page2After = result.document.pages.first { it.id == page2Id } as PermanentPage
        assertTrue("element must be added to cursor-owned page2", page2After.overlays.contains(newOverlay))
        val page1After = result.document.pages.first { it.id == page1Id } as PermanentPage
        assertTrue("page1 must be untouched by the fallback", page1After.overlays.isEmpty())

        // D3=A 관측 필수 — stale id 와 폴백 대상 id 가 함께 채록된다.
        assertEquals(1, logger.warnings.size)
        val warning = logger.warnings.single()
        assertEquals("EditorEngineImpl", warning.tag)
        assertTrue(warning.message.contains(staleId.raw))
        assertTrue(warning.message.contains(page2Id.raw))
        assertTrue("byCursor fallback must be recorded as true", warning.message.contains("byCursor=true"))
    }

    @Test
    fun `leg A2 - fallback ladder rung 1 resolves by cursor paragraphId not by cursor pageId`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument("Page1Text", "Page2Text")
        val page1Id = builder.permanentPageIds[0]
        val page2Id = builder.permanentPageIds[1]
        // 판별 각인 — pageId 는 page1(유효하지만 문단 소유자가 아님), paragraphId 는 page2 소유.
        //   사다리 ① 이 pageId 를 읽으면 page1 에, paragraphId 를 읽으면 page2 에 귀속된다.
        val cursor = Cursor(pageId = page1Id, paragraphId = builder.paragraphIds[1], charOffset = 0)
        val selection = Selection.collapsed(cursor)
        val staleId = PageId.generate()
        val newOverlay = EditorEngineFixtures.newStrokeOverlay()
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), logger = logger)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(pageId = staleId, element = newOverlay)
        )

        assertTrue(result.outcome is ExecutionOutcome.OverlayAdded)
        val page2After = result.document.pages.first { it.id == page2Id } as PermanentPage
        assertTrue(
            "element must be added to the paragraphId-owning page2 (ADR-0031 SSoT), " +
                "not to the page named by cursor.pageId",
            page2After.overlays.contains(newOverlay)
        )
        val page1After = result.document.pages.first { it.id == page1Id } as PermanentPage
        assertTrue(
            "page1 (cursor.pageId) must stay untouched — pageId is not authoritative",
            page1After.overlays.isEmpty()
        )

        val warning = logger.warnings.single()
        assertTrue(
            "warning must record the paragraphId-owning page as the fallback target",
            warning.message.contains(page2Id.raw)
        )
        assertTrue("byCursor fallback must be recorded as true", warning.message.contains("byCursor=true"))
    }

    @Test
    fun `leg B - dangling targetPageId with unresolvable paragraphId falls back to first PermanentPage`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument("Page1Text", "Page2Text")
        val page1Id = builder.permanentPageIds[0]
        val cursor = Cursor(
            pageId = PageId.generate(),
            paragraphId = ParagraphId.generate(),
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)
        val staleId = PageId.generate()
        val newOverlay = EditorEngineFixtures.newStrokeOverlay()
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), logger = logger)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(pageId = staleId, element = newOverlay)
        )

        val outcome = result.outcome
        assertTrue(outcome is ExecutionOutcome.OverlayAdded)
        val page1After = result.document.pages.first { it.id == page1Id } as PermanentPage
        assertTrue("element must fall back to the first PermanentPage", page1After.overlays.contains(newOverlay))

        assertEquals(1, logger.warnings.size)
        val warning = logger.warnings.single()
        assertTrue(warning.message.contains(staleId.raw))
        assertTrue(warning.message.contains(page1Id.raw))
        assertTrue(
            "byCursor fallback must be recorded as false (paragraphId unresolvable)",
            warning.message.contains("byCursor=false")
        )
    }

    @Test
    fun `leg C - valid EphemeralPage targetPageId promotes directly without touching the fallback ladder`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val cursor = Cursor(
            pageId = scenario.ephemeralPageId,
            paragraphId = scenario.paragraphIds[1],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)
        val newOverlay = EditorEngineFixtures.newStrokeOverlay()
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), logger = logger)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(pageId = scenario.ephemeralPageId, element = newOverlay)
        )

        val outcome = result.outcome
        assertTrue(outcome is ExecutionOutcome.OverlayAdded)
        val overlayResult = (outcome as ExecutionOutcome.OverlayAdded).result
        assertTrue(overlayResult is OverlayAddResult.PromotedAndAdded)
        assertEquals(
            scenario.ephemeralPageId,
            (overlayResult as OverlayAddResult.PromotedAndAdded).promotedPageId
        )

        // 유효 targetPageId 는 재해석하지 않는다 — 폴백 사다리 미경유, warning 0 건.
        assertEquals(0, logger.warnings.size)
    }

    @Test
    fun `leg D - document with no PermanentPage NoOps without mutating document, cursor or selection`() {
        val orphanEphemeral = EphemeralPage(
            id = PageId.generate(),
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 0, endParaIndex = 1, endCharInPara = 0)
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(orphanEphemeral),
            metadata = null
        )
        val cursor = Cursor(
            pageId = PageId.generate(),
            paragraphId = ParagraphId.generate(),
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)
        val staleId = PageId.generate()
        val newOverlay = EditorEngineFixtures.newStrokeOverlay()
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), logger = logger)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(pageId = staleId, element = newOverlay)
        )

        assertTrue(result.outcome is ExecutionOutcome.NoOp)
        assertSame("document must be the same instance (no mutation)", document, result.document)
        assertSame(cursor, result.cursor)
        assertSame(selection, result.selection)
        assertEquals(0, logger.warnings.size)
    }

    @Test
    fun `leg D2 - document with no pages at all NoOps without mutating document, cursor or selection`() {
        // 삭제된 presentation resolveTargetPageIdForOverlay 의 "empty document resolves to
        //   null" 계약 승계 — Document 는 init 검증이 없어 pages 가 빈 상태로 구성 가능하다.
        val document = Document(id = DocumentId.generate(), pages = emptyList(), metadata = null)
        val cursor = Cursor(
            pageId = PageId.generate(),
            paragraphId = ParagraphId.generate(),
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), logger = logger)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                pageId = PageId.generate(),
                element = EditorEngineFixtures.newStrokeOverlay()
            )
        )

        assertTrue(result.outcome is ExecutionOutcome.NoOp)
        assertSame("document must be the same instance (no mutation)", document, result.document)
        assertSame(cursor, result.cursor)
        assertSame(selection, result.selection)
        assertEquals(0, logger.warnings.size)
    }
}
