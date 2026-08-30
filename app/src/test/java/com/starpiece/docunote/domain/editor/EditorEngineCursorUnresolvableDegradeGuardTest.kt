package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.RecordingLogger
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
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
 *   반환한 뒤 `orderedStart.paragraphId` lookup 이 실패하는 국면(anchor == focus 인 단일
 *   paragraph selection 이 그 자체로 미해상)을 각각 분리 구동한다. cross-PermanentPage
 *   selection 사전 차단(§6.3)을 우회하기 위해 `cursorPolicy.crossPermanentSelectionAllowed`
 *   를 켠 엔진을 사용한다(정책 자체가 노출하는 합법적 구성 — 테스트 우회 아님).
 *
 *   이 두 명령(과 아래 leg f-selection)의 미해상 강등은 `crossPermanentSelectionAllowed = true`
 *   구성에서만 관측된다 — `CursorPolicy.default()`(false, 프로덕션 DI 기본값) 구성에서는
 *   `isWithinSinglePermanentPage` 가 미해상 endpoint 를 owner=null 로 판정해 §6.3 cross-page
 *   precheck 가 강등보다 먼저 발화(`IllegalArgumentException` throw)한다 — 이 throw 채널은
 *   본 모수(11 호출부) 밖의 잔존 국면이며, **leg e-defaultPolicy-orderNull /
 *   e-defaultPolicy-orderedStart** 가 ApplyTextFormat 축에서 default 정책의 이 throw 채널을
 *   명시 봉인한다.
 * - **leg f**: ApplyParagraphFormat (collapsed selection) — `cursor.paragraphId` 미해상
 *   (owner lookup 실패).
 * - **leg f-selection**: ApplyParagraphFormat (non-collapsed selection, anchor 미해상 +
 *   focus 와 상이 paragraph) — `collectParagraphsInSelection` 이 `orderSelectionEndpoints`
 *   의 `null` 을 그대로 전파하는 별도 호출부. leg e-orderNull 과 동형(crossPermanentSelectionAllowed
 *   를 켜 §6.3 precheck 를 우회).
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
     * 기본값) 로 구동하면, anchor 미해상으로 `isWithinSinglePermanentPage` 가 false 를 내
     * §6.3 cross-page precheck 가 `orderSelectionEndpoints` 호출보다 먼저 발화한다 —
     * 강등이 아니라 `IllegalArgumentException` throw 로 귀결되는 채널을 봉인한다.
     */
    @Test
    fun `leg e-defaultPolicy-orderNull - ApplyTextFormat with unresolvable anchor paragraphId throws via the section 6-3 precheck under the default policy`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument("Page1Text", "Page2Text")
        val danglingId = ParagraphId.generate()
        val anchor = Cursor(paragraphId = danglingId, charOffset = 0)
        val focus = EditorEngineFixtures.cursorAt(builder, 1, 3)
        val selection = Selection(anchor = anchor, focus = focus)
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine())

        assertThrows(IllegalArgumentException::class.java) {
            engine.execute(
                document = builder.document,
                cursor = focus,
                selection = selection,
                command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
            )
        }
    }

    /**
     * 대조 leg — `leg e-orderedStart` 와 동일 fixture(anchor == focus 인 danglingId, 서로 다른
     * charOffset)를 `CursorPolicy.default()` 로 구동하면 동일하게 §6.3 precheck 가 먼저
     * 발화한다 — `orderSelectionEndpoints` 가 anchor == focus 분기로 성공 반환할 여지 자체가
     * precheck 단계에서 차단된다.
     */
    @Test
    fun `leg e-defaultPolicy-orderedStart - ApplyTextFormat with same unresolvable paragraphId on both endpoints throws via the section 6-3 precheck under the default policy`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val danglingId = ParagraphId.generate()
        val anchor = Cursor(paragraphId = danglingId, charOffset = 0)
        val focus = Cursor(paragraphId = danglingId, charOffset = 3)
        val selection = Selection(anchor = anchor, focus = focus)
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine())

        assertThrows(IllegalArgumentException::class.java) {
            engine.execute(
                document = builder.document,
                cursor = anchor,
                selection = selection,
                command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
            )
        }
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
