package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.RecordingLogger
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * paragraph 식별자(cursor / backspace impact / selection 끝점)가 어느 PermanentPage 에도
 * 해상되지 않는 국면의 공통 강등 가드 — 순수 JVM, [StubLayoutEngine] 조립.
 *
 * `EditorEngineImpl` 의 명령별 실행부는 `findOwningPermanentPage` lookup 이 실패하면
 * `degradeCursorUnresolvable` 로 합류해 (i) throw 없이 (ii) `ExecutionOutcome.NoOp` 반환하고
 * (iii) document / cursor / selection 을 무변동으로 보존하며 (iv) 실제로 해상에 실패한
 * paragraph id(`unresolvedParagraphId`) 를 도메인 warning 에 각인한다. 이 국면은 정상 경로
 * (promote 재매핑)에서는 도달 불가능한 방어선이므로, 각 leg 는 dangling paragraphId 를
 * 직접 조립한 cursor / selection / [BackspaceImpact] 로 방어선을 직접 구동한다.
 *
 * # leg 구성 (호출부 11곳 전축 커버 + default 정책 throw 채널 대조 leg 2건)
 *
 * - **leg a**: InsertText — `cursor.paragraphId` 미해상.
 * - **leg b**: DeleteBackward (`BackspaceImpact.None` when arm) — `cursor.paragraphId` 미해상.
 * - **leg c-within / c-merge**: `resolveBackspaceImpactRange` 가 성공적으로 산출한 impact 의
 *   paragraph id 가 이후 lookup 에서 미해상되는 국면은 동일 `document` 안에서 재현 불가능한
 *   방어선(같은 document·같은 key 의 결정론적 재조회는 항상 같은 결과)이라, `deleteWithinParagraph`
 *   / `mergeWithPreviousParagraph` 를 리플렉션으로 직접 구동해 fabricated dangling impact 로
 *   방어선을 겨냥한다(선례: `LayoutEngineImplMergeTest` 의 `isAccessible = true` 기법).
 * - **leg d**: DeleteForward — `cursor.paragraphId` 미해상.
 * - **leg e-orderNull / e-orderedStart**: ApplyTextFormat — `orderSelectionEndpoints` 자체가
 *   `null` 을 내는 국면(anchor / focus 상이한 paragraph 중 하나 미해상)과, 그 함수가 성공
 *   반환한 뒤 `document.flowSegmentsBetween` 의 owner lookup 이 실패하는 국면(anchor == focus
 *   인 단일 paragraph selection 이 그 자체로 미해상)을 각각 분리 구동한다. `cursorPolicy`
 *   구성(default / `crossPermanentSelectionAllowed = true`)에 무관하게 같은 강등으로
 *   귀결되므로 어느 쪽으로 구동해도 무방하다 — **leg e-defaultPolicy-orderNull /
 *   e-defaultPolicy-orderedStart** 가 default 정책 구성으로 같은 두 국면을 대조 구동한다(§6.3
 *   cross-page precheck 는 ApplyTextFormat 에서 소거됐다 — 두 구성이 더 이상 다른 채널로
 *   갈라지지 않음을 봉인).
 * - **leg f**: ApplyParagraphFormat (collapsed selection) — `cursor.paragraphId` 미해상
 *   (owner lookup 실패).
 * - **leg f-selection**: ApplyParagraphFormat (non-collapsed selection, anchor 미해상 +
 *   focus 와 상이 paragraph) — `orderSelectionEndpoints` 의 `null` 을 그대로 전파하는 별도
 *   호출부(collapsed 분기의 leg f 와 다른 owner 해상 경로). leg e-orderNull 과 동형.
 * - **leg g**: InsertParagraphBreak — `cursor.paragraphId` 미해상.
 * - **leg h**: ExtendSelection — cross-PermanentPage clamp 진입 후 `anchor.paragraphId` 미해상
 *   (`clampFocusToAnchorOwnerPermanentPage` 의 nullable 반환 경로).
 *
 * @see EditorEngineImpl.execute
 * @see <a href="/Docs/Decisions/ADR-0031-커서식별자계약과소비시점재해석">ADR-0031</a>
 * @see <a href="/Docs/Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약">ADR-0037</a>
 */
class EditorEngineCursorUnresolvableDegradeGuardTest {

    @Test
    fun `leg a - InsertText with unresolvable cursor paragraphId degrades to NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val danglingId = ParagraphId.generate()
        val cursor = Cursor(paragraphId = danglingId, charOffset = 0)
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), logger = logger)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.InsertText("x")
        )

        assertEquals(
            ExecutionOutcome.NoOp("cursor-paragraph-unresolvable(${danglingId.raw})"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals(cursor, result.cursor)
        assertEquals(Selection.collapsed(cursor), result.selection)

        assertEquals(1, logger.warnings.size)
        val warning = logger.warnings.single()
        assertEquals("EditorEngineImpl", warning.tag)
        assertTrue(warning.message.contains(danglingId.raw))
        assertTrue(warning.message.contains("InsertText"))
    }

    @Test
    fun `leg b - DeleteBackward with unresolvable cursor paragraphId degrades to NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val danglingId = ParagraphId.generate()
        val cursor = Cursor(paragraphId = danglingId, charOffset = 0)
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), logger = logger)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.DeleteBackward
        )

        assertEquals(
            ExecutionOutcome.NoOp("cursor-paragraph-unresolvable(${danglingId.raw})"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals(cursor, result.cursor)

        assertEquals(1, logger.warnings.size)
        assertTrue(logger.warnings.single().message.contains("DeleteBackward"))
    }

    @Test
    fun `leg c-within - deleteWithinParagraph with unresolvable impact paragraphId degrades to NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 3)
        val danglingId = ParagraphId.generate()
        val impact = BackspaceImpact.WithinParagraph(pageId = PageId.generate(), paragraphId = danglingId)
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), logger = logger)

        val method = EditorEngineImpl::class.java.declaredMethods
            .single { it.name == "deleteWithinParagraph" }
        method.isAccessible = true
        val result = method.invoke(engine, builder.document, cursor, impact) as EditorResult

        assertEquals(
            ExecutionOutcome.NoOp("cursor-paragraph-unresolvable(${danglingId.raw})"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals(cursor, result.cursor)

        // impact.paragraphId(방어선 각인 대상)는 cursor.paragraphId(유효)와 다르다 —
        // unresolvedParagraphId 가 cursor 의 것이 아닌 실제 실패 id 를 각인함을 검증.
        assertTrue(cursor.paragraphId != danglingId)
        assertEquals(1, logger.warnings.size)
        val warning = logger.warnings.single()
        assertTrue(warning.message.contains(danglingId.raw))
        assertTrue(!warning.message.contains(cursor.paragraphId.raw))
    }

    @Test
    fun `leg c-merge - mergeWithPreviousParagraph with unresolvable previousParagraphId degrades to NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 0)
        val danglingPreviousId = ParagraphId.generate()
        val impact = BackspaceImpact.MergeWithPreviousParagraph(
            pageId = PageId.generate(),
            previousParagraphId = danglingPreviousId,
            currentParagraphId = ParagraphId.generate()
        )
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), logger = logger)

        val method = EditorEngineImpl::class.java.declaredMethods
            .single { it.name == "mergeWithPreviousParagraph" }
        method.isAccessible = true
        val result = method.invoke(engine, builder.document, cursor, impact) as EditorResult

        assertEquals(
            ExecutionOutcome.NoOp("cursor-paragraph-unresolvable(${danglingPreviousId.raw})"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals(cursor, result.cursor)

        assertEquals(1, logger.warnings.size)
        assertTrue(logger.warnings.single().message.contains(danglingPreviousId.raw))
    }

    @Test
    fun `leg d - DeleteForward with unresolvable cursor paragraphId degrades to NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val danglingId = ParagraphId.generate()
        val cursor = Cursor(paragraphId = danglingId, charOffset = 0)
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), logger = logger)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.DeleteForward
        )

        assertEquals(
            ExecutionOutcome.NoOp("cursor-paragraph-unresolvable(${danglingId.raw})"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals(cursor, result.cursor)

        assertEquals(1, logger.warnings.size)
        assertTrue(logger.warnings.single().message.contains("DeleteForward"))
    }

    @Test
    fun `leg e-orderNull - ApplyTextFormat with unresolvable anchor paragraphId degrades to NoOp`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument("Page1Text", "Page2Text")
        val danglingId = ParagraphId.generate()
        val anchor = Cursor(paragraphId = danglingId, charOffset = 0)
        val focus = EditorEngineFixtures.cursorAt(builder, 1, 3)
        val selection = Selection(anchor = anchor, focus = focus)
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(
            layoutEngine = StubLayoutEngine(),
            cursorPolicy = CursorPolicy.default().copy(crossPermanentSelectionAllowed = true),
            logger = logger
        )

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )

        assertEquals(
            ExecutionOutcome.NoOp("cursor-paragraph-unresolvable(${danglingId.raw})"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals(focus, result.cursor)
        assertEquals(selection, result.selection)

        assertEquals(1, logger.warnings.size)
        val warning = logger.warnings.single()
        assertTrue(warning.message.contains(danglingId.raw))
        assertTrue(warning.message.contains("ApplyTextFormat"))
    }

    @Test
    fun `leg e-orderedStart - ApplyTextFormat with same unresolvable paragraphId on both endpoints degrades to NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val danglingId = ParagraphId.generate()
        val anchor = Cursor(paragraphId = danglingId, charOffset = 0)
        val focus = Cursor(paragraphId = danglingId, charOffset = 3)
        val selection = Selection(anchor = anchor, focus = focus)
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(
            layoutEngine = StubLayoutEngine(),
            cursorPolicy = CursorPolicy.default().copy(crossPermanentSelectionAllowed = true),
            logger = logger
        )

        val result = engine.execute(
            document = builder.document,
            cursor = anchor,
            selection = selection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )

        assertEquals(
            ExecutionOutcome.NoOp("cursor-paragraph-unresolvable(${danglingId.raw})"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals(anchor, result.cursor)
        assertEquals(selection, result.selection)

        assertEquals(1, logger.warnings.size)
        assertTrue(logger.warnings.single().message.contains(danglingId.raw))
    }

    /**
     * 대조 leg — `leg e-orderNull` 과 동일 fixture 를 `CursorPolicy.default()`(프로덕션 DI
     * 기본값, override 없음) 로 구동해도 같은 강등으로 귀결됨을 봉인한다 — §6.3 cross-page
     * precheck 가 ApplyTextFormat 에서 소거돼, 두 `cursorPolicy` 구성이 더 이상 다른 채널로
     * 갈라지지 않는다.
     */
    @Test
    fun `leg e-defaultPolicy-orderNull - ApplyTextFormat with unresolvable anchor paragraphId degrades to NoOp under the default policy`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument("Page1Text", "Page2Text")
        val danglingId = ParagraphId.generate()
        val anchor = Cursor(paragraphId = danglingId, charOffset = 0)
        val focus = EditorEngineFixtures.cursorAt(builder, 1, 3)
        val selection = Selection(anchor = anchor, focus = focus)
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), logger = logger)

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )

        assertEquals(
            ExecutionOutcome.NoOp("cursor-paragraph-unresolvable(${danglingId.raw})"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals(focus, result.cursor)
        assertEquals(selection, result.selection)

        assertEquals(1, logger.warnings.size)
        val warning = logger.warnings.single()
        assertTrue(warning.message.contains(danglingId.raw))
        assertTrue(warning.message.contains("ApplyTextFormat"))
    }

    /**
     * 대조 leg — `leg e-orderedStart` 와 동일 fixture(anchor == focus 인 danglingId, 서로 다른
     * charOffset)를 `CursorPolicy.default()` 로 구동해도 같은 강등으로 귀결됨을 봉인한다.
     */
    @Test
    fun `leg e-defaultPolicy-orderedStart - ApplyTextFormat with same unresolvable paragraphId on both endpoints degrades to NoOp under the default policy`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val danglingId = ParagraphId.generate()
        val anchor = Cursor(paragraphId = danglingId, charOffset = 0)
        val focus = Cursor(paragraphId = danglingId, charOffset = 3)
        val selection = Selection(anchor = anchor, focus = focus)
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), logger = logger)

        val result = engine.execute(
            document = builder.document,
            cursor = anchor,
            selection = selection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )

        assertEquals(
            ExecutionOutcome.NoOp("cursor-paragraph-unresolvable(${danglingId.raw})"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals(anchor, result.cursor)
        assertEquals(selection, result.selection)

        assertEquals(1, logger.warnings.size)
        assertTrue(logger.warnings.single().message.contains(danglingId.raw))
    }

    @Test
    fun `leg f - ApplyParagraphFormat with unresolvable cursor paragraphId degrades to NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val danglingId = ParagraphId.generate()
        val cursor = Cursor(paragraphId = danglingId, charOffset = 0)
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), logger = logger)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.ApplyParagraphFormat(ParagraphFormatPatch(alignment = TextAlignment.CENTER))
        )

        assertEquals(
            ExecutionOutcome.NoOp("cursor-paragraph-unresolvable(${danglingId.raw})"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals(cursor, result.cursor)

        assertEquals(1, logger.warnings.size)
        assertTrue(logger.warnings.single().message.contains("ApplyParagraphFormat"))
    }

    /**
     * leg f 는 collapsed selection(owner lookup 실패) 만 구동한다 — non-collapsed selection
     * 에서 `collectParagraphsInSelection` 이 `orderSelectionEndpoints` 의 `null` 을 전파하는
     * 별도 호출부는 이 leg 이 겨냥한다. leg e-orderNull 과 동형 fixture(anchor 미해상 +
     * focus 와 상이 paragraph)를 `crossPermanentSelectionAllowed = true` 엔진으로 구동해
     * §6.3 precheck 를 우회한다.
     */
    @Test
    fun `leg f-selection - ApplyParagraphFormat with unresolvable anchor paragraphId in a non-collapsed selection degrades to NoOp`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument("Page1Text", "Page2Text")
        val danglingId = ParagraphId.generate()
        val anchor = Cursor(paragraphId = danglingId, charOffset = 0)
        val focus = EditorEngineFixtures.cursorAt(builder, 1, 3)
        val selection = Selection(anchor = anchor, focus = focus)
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(
            layoutEngine = StubLayoutEngine(),
            cursorPolicy = CursorPolicy.default().copy(crossPermanentSelectionAllowed = true),
            logger = logger
        )

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.ApplyParagraphFormat(ParagraphFormatPatch(alignment = TextAlignment.CENTER))
        )

        assertEquals(
            ExecutionOutcome.NoOp("cursor-paragraph-unresolvable(${danglingId.raw})"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals(focus, result.cursor)
        assertEquals(selection, result.selection)

        assertEquals(1, logger.warnings.size)
        val warning = logger.warnings.single()
        assertTrue(warning.message.contains(danglingId.raw))
        assertTrue(warning.message.contains("ApplyParagraphFormat"))
    }

    @Test
    fun `leg g - InsertParagraphBreak with unresolvable cursor paragraphId degrades to NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val danglingId = ParagraphId.generate()
        val cursor = Cursor(paragraphId = danglingId, charOffset = 0)
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), logger = logger)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.InsertParagraphBreak
        )

        assertEquals(
            ExecutionOutcome.NoOp("cursor-paragraph-unresolvable(${danglingId.raw})"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals(cursor, result.cursor)

        assertEquals(1, logger.warnings.size)
        assertTrue(logger.warnings.single().message.contains("InsertParagraphBreak"))
    }

    @Test
    fun `leg h - ExtendSelection cross-PermanentPage clamp with unresolvable anchor paragraphId degrades to NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val danglingId = ParagraphId.generate()
        val anchor = Cursor(paragraphId = danglingId, charOffset = 0)
        val selection = Selection.collapsed(anchor)
        val logger = RecordingLogger()
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), logger = logger)

        val result = engine.execute(
            document = builder.document,
            cursor = anchor,
            selection = selection,
            command = EditorCommand.ExtendSelection(
                CursorTarget.Direction(MoveDirection.DocumentEnd, MoveGranularity.Paragraph)
            )
        )

        assertEquals(
            ExecutionOutcome.NoOp("cursor-paragraph-unresolvable(${danglingId.raw})"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals(anchor, result.cursor)
        assertEquals(selection, result.selection)

        assertEquals(1, logger.warnings.size)
        val warning = logger.warnings.single()
        assertTrue(warning.message.contains(danglingId.raw))
        assertTrue(warning.message.contains("ExtendSelection"))
    }
}
