package com.starpiece.typen.domain.editor

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * [EditorEngineImpl.rebindLayoutEngine] 뒤 모든 협력 객체가 새 엔진을 쓰는지 — 협력 객체가 엔진 참조를
 * 생성 시점에 잡아 두면 재바인딩 뒤에도 옛 엔진으로 reflow · 격상 · 질의를 하게 된다.
 *
 * 각 테스트는 엔진 A 로 편집 엔진을 만들고 [EditorEngineImpl.rebindLayoutEngine] 으로 B 로 바꾼 뒤 명령
 * 하나를 실행해, 재바인딩 이후 A 의 호출 기록이 하나도 늘지 않고 B 에 그 명령이 부르는 엔진 멤버의 호출
 * 기록이 남는지 본다. 명령이 NoOp 으로 끝나도(스텁의 히트 · 캐럿 질의는 기본 `null`) 엔진 호출 자체는
 * 기록되므로 판정은 성립한다. 협력 객체 8개(텍스트 편집 · 선택 대체 · 선택 · 커서 이동 · 서식 · overlay ·
 * 페이지 구조 · Undo 이력)를 모두 한 번 이상 지난다.
 */
class EditorEngineImplRebindCollaboratorGuardTest {

    /** 편집 엔진이 부르는 8개 엔진 멤버의 호출 기록 합. */
    private fun StubLayoutEngine.totalCalls(): Int =
        applyTextFlowChangeCalls.size + layoutDocumentCalls.size + promoteCalls.size + hitTestTextCalls.size +
            resolveSelectionBoundsCalls.size + resolveCaretPositionCalls.size + locateVisualLineCalls.size +
            resolveVerticalNeighborCalls.size

    /**
     * 엔진 A 로 만든 편집 엔진에 [prepare](재바인딩 전 준비 명령)를 실행하고 B 로 재바인딩한 뒤 [act] 를
     * 실행한다. 재바인딩 뒤 A 의 호출 기록 증분이 0 이고 B 의 [targetCalls] 기록이 1 이상인지 단언한다.
     */
    private fun assertCommandUsesReboundEngine(
        label: String,
        prepare: (EditorEngineImpl) -> Unit = {},
        targetCalls: (StubLayoutEngine) -> Int,
        act: (EditorEngineImpl) -> Unit
    ) {
        val engineA = StubLayoutEngine()
        val engineB = StubLayoutEngine()
        val editor = EditorEngineImpl(layoutEngine = engineA, pageTranslation = DefaultElementPageTranslation())
        prepare(editor)
        editor.rebindLayoutEngine(engineB)
        val engineACallsAtRebind = engineA.totalCalls()

        act(editor)

        assertWithMessage("$label: 재바인딩 뒤 옛 엔진 호출 증분").that(engineA.totalCalls() - engineACallsAtRebind)
            .isEqualTo(0)
        assertWithMessage("$label: 새 엔진의 대상 멤버 호출 수").that(targetCalls(engineB)).isAtLeast(1)
    }

    // ---------------------------------------------------------------- 텍스트 편집

    @Test
    fun `InsertText reflows through the rebound engine`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 5)
        assertCommandUsesReboundEngine("InsertText", targetCalls = { it.applyTextFlowChangeCalls.size }) { editor ->
            editor.execute(builder.document, cursor, Selection.collapsed(cursor), EditorCommand.InsertText("!"))
        }
    }

    @Test
    fun `DeleteBackward reflows through the rebound engine`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 5)
        assertCommandUsesReboundEngine("DeleteBackward", targetCalls = { it.applyTextFlowChangeCalls.size }) { editor ->
            editor.execute(builder.document, cursor, Selection.collapsed(cursor), EditorCommand.DeleteBackward)
        }
    }

    @Test
    fun `InsertParagraphBreak reflows through the rebound engine`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 2)
        assertCommandUsesReboundEngine("InsertParagraphBreak", targetCalls = { it.applyTextFlowChangeCalls.size }) {
            it.execute(builder.document, cursor, Selection.collapsed(cursor), EditorCommand.InsertParagraphBreak)
        }
    }

    // ---------------------------------------------------------------- 선택 대체 · 선택

    @Test
    fun `InsertText over a selection deletes and reflows through the rebound engine`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 1)
        val focus = EditorEngineFixtures.cursorAt(builder, 0, 4)
        assertCommandUsesReboundEngine("InsertText over selection", targetCalls = { it.applyTextFlowChangeCalls.size }) {
            it.execute(builder.document, focus, Selection(anchor = anchor, focus = focus), EditorCommand.InsertText("x"))
        }
    }

    @Test
    fun `SelectTextUnitAt hit-tests through the rebound engine`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 0)
        val command = EditorCommand.SelectTextUnitAt(
            builder.permanentPageIds.first(),
            PointEMU(Emu(1_000), Emu(1_000)),
            TextSelectionUnit.Sentence
        )
        assertCommandUsesReboundEngine("SelectTextUnitAt", targetCalls = { it.hitTestTextCalls.size }) {
            it.execute(builder.document, cursor, Selection.collapsed(cursor), command)
        }
    }

    @Test
    fun `canSelectPageText resolves the display page through the rebound engine`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 2)
        assertCommandUsesReboundEngine("canSelectPageText", targetCalls = { it.resolveCaretPositionCalls.size }) {
            it.canSelectPageText(builder.document, cursor, Selection.collapsed(cursor))
        }
    }

    // ---------------------------------------------------------------- 커서 이동

    @Test
    fun `MoveCursor to a coordinate hit-tests through the rebound engine`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 0)
        val command = EditorCommand.MoveCursor(
            CursorTarget.Coordinate(builder.permanentPageIds.first(), PointEMU(Emu(1_000), Emu(1_000)))
        )
        assertCommandUsesReboundEngine("MoveCursor Coordinate", targetCalls = { it.hitTestTextCalls.size }) {
            it.execute(builder.document, cursor, Selection.collapsed(cursor), command)
        }
    }

    @Test
    fun `MoveCursor down locates the visual line through the rebound engine`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 2)
        val command = EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Down, MoveGranularity.Line))
        assertCommandUsesReboundEngine("MoveCursor Down", targetCalls = { it.locateVisualLineCalls.size }) {
            it.execute(builder.document, cursor, Selection.collapsed(cursor), command)
        }
    }

    @Test
    fun `MoveCursor to the line end locates the visual line through the rebound engine`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 2)
        val command = EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.LineEnd, MoveGranularity.Line))
        assertCommandUsesReboundEngine("MoveCursor LineEnd", targetCalls = { it.locateVisualLineCalls.size }) {
            it.execute(builder.document, cursor, Selection.collapsed(cursor), command)
        }
    }

    // ---------------------------------------------------------------- 서식

    @Test
    fun `ApplyTextFormat reflows through the rebound engine`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 0)
        val focus = EditorEngineFixtures.cursorAt(builder, 0, 3)
        assertCommandUsesReboundEngine("ApplyTextFormat", targetCalls = { it.applyTextFlowChangeCalls.size }) {
            it.execute(
                builder.document,
                focus,
                Selection(anchor = anchor, focus = focus),
                EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
            )
        }
    }

    @Test
    fun `ApplyPageSettings reflows through the rebound engine`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 0)
        val command = EditorCommand.ApplyPageSettings(builder.permanentPageIds.first(), PageSettings())
        assertCommandUsesReboundEngine("ApplyPageSettings", targetCalls = { it.applyTextFlowChangeCalls.size }) {
            it.execute(builder.document, cursor, Selection.collapsed(cursor), command)
        }
    }

    // ---------------------------------------------------------------- overlay

    @Test
    fun `AddOverlay on an EphemeralPage promotes through the rebound engine`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val cursor = Cursor(scenario.paragraphIds.first(), 0)
        val command = EditorCommand.AddOverlay(
            EditorCommand.AddOverlay.Target.Page(scenario.ephemeralPageId),
            EditorEngineFixtures.newShapeOverlay()
        )
        assertCommandUsesReboundEngine("AddOverlay promote", targetCalls = { it.promoteCalls.size }) {
            it.execute(scenario.document, cursor, Selection.collapsed(cursor), command)
        }
    }

    // ---------------------------------------------------------------- 페이지 구조

    @Test
    fun `InsertNewPageAfter reflows through the rebound engine`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 0)
        val command = EditorCommand.InsertNewPageAfter(builder.permanentPageIds.first())
        assertCommandUsesReboundEngine("InsertNewPageAfter", targetCalls = { it.applyTextFlowChangeCalls.size }) {
            it.execute(builder.document, cursor, Selection.collapsed(cursor), command)
        }
    }

    @Test
    fun `DeletePage of a parent with children promotes through the rebound engine`() {
        val scenario = EditorEngineFixtures.parentWithEphemeralChildrenScenario(ephemeralChildCount = 2)
        val cursor = Cursor(scenario.paragraphIds.first(), 0)
        val command = EditorCommand.DeletePage(scenario.parentPermanentPageId)
        assertCommandUsesReboundEngine("DeletePage permanent", targetCalls = { it.promoteCalls.size }) {
            it.execute(scenario.document, cursor, Selection.collapsed(cursor), command)
        }
    }

    // ---------------------------------------------------------------- Undo 이력

    @Test
    fun `Undo restores through the rebound engine`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 5)
        var afterInsert: EditorResult? = null
        assertCommandUsesReboundEngine(
            "Undo",
            prepare = { editor ->
                afterInsert = editor.execute(
                    builder.document,
                    cursor,
                    Selection.collapsed(cursor),
                    EditorCommand.InsertText("!")
                )
                assertThat(editor.canUndo).isTrue()
            },
            targetCalls = { it.layoutDocumentCalls.size }
        ) { editor ->
            val inserted = afterInsert!!
            editor.execute(inserted.document, inserted.cursor, inserted.selection, EditorCommand.Undo)
        }
    }

    @Test
    fun `RollbackToSnapshot restores through the rebound engine`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 0)
        val snapshot = DocumentSnapshot(builder.document, cursor, Selection.collapsed(cursor))
        assertCommandUsesReboundEngine("RollbackToSnapshot", targetCalls = { it.layoutDocumentCalls.size }) {
            it.execute(builder.document, cursor, Selection.collapsed(cursor), EditorCommand.RollbackToSnapshot(snapshot))
        }
    }
}
