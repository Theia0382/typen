package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.TextHitResult
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 단위 테스트 — `ExtendSelection` 이 `PermanentPage`(흐름) 경계를 넘어 selection 을 확장한다.
 *
 * F3 fixture([EditorEngineFixtures.crossFlowF3Document], 흐름 A `["Hello","Alpha"]` · M
 * `["Mid1","Mid2"]` · E(빈 흐름) · B `["World","Beta"]`) 위에서 Shift+방향키(Direction) 와
 * 핸들 드래그(Coordinate) 두 경로 모두 clamp 없이 흐름을 횡단한다 — `executeExtendSelection`
 * 은 `selection.anchor.paragraphId` 가 어느 PermanentPage 에도 없을 때만 NoOp 로 강등되고,
 * 그 외에는 focus 의 흐름 소속과 무관하게 항상 `Success` 다.
 */
class EditorEngineImplCrossFlowExtendSelectionTest {

    @Test
    fun `E-1 collapsed at A1,5 Shift-Right extends focus across the A-M flow boundary`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val start = Cursor(paragraphId = builder.paragraphIds[1], charOffset = 5) // A1 "Alpha" 끝
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine())

        val result = engine.execute(
            document = builder.document,
            cursor = start,
            selection = Selection.collapsed(start),
            command = EditorCommand.ExtendSelection(
                target = CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character)
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(start, result.selection.anchor)
        assertEquals(builder.paragraphIds[2], result.selection.focus.paragraphId) // M0 "Mid1"
        assertEquals(0, result.selection.focus.charOffset)
    }

    @Test
    fun `E-2 selection anchored at A1,5 focus M0,0 Shift-Right extends focus one char into M0`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = Cursor(paragraphId = builder.paragraphIds[1], charOffset = 5) // A1 끝
        val focus = Cursor(paragraphId = builder.paragraphIds[2], charOffset = 0) // M0 시작
        val selection = Selection(anchor = anchor, focus = focus)
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine())

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.ExtendSelection(
                target = CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character)
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(anchor, result.selection.anchor)
        assertEquals(builder.paragraphIds[2], result.selection.focus.paragraphId)
        assertEquals(1, result.selection.focus.charOffset)
    }

    @Test
    fun `E-3 handle drag from A0,2 to a hit in PB extends selection across three flow boundaries`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = Cursor(paragraphId = builder.paragraphIds[0], charOffset = 2) // A0
        val stubLayoutEngine = StubLayoutEngine()
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = builder.paragraphIds[4], // B0
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 3
        )
        val engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)

        val result = engine.execute(
            document = builder.document,
            cursor = anchor,
            selection = Selection.collapsed(anchor),
            command = EditorCommand.ExtendSelection(
                target = CursorTarget.Coordinate(
                    pageId = builder.permanentPageIds[3], // B
                    pointPageLocal = PointEMU(x = 100, y = 100)
                )
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(anchor, result.selection.anchor)
        assertEquals(builder.paragraphIds[4], result.selection.focus.paragraphId)
        assertEquals(3, result.selection.focus.charOffset)
    }

    @Test
    fun `E-4 handle drag from B0,3 to a hit in PA extends selection backward across three flow boundaries`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = Cursor(paragraphId = builder.paragraphIds[4], charOffset = 3) // B0
        val stubLayoutEngine = StubLayoutEngine()
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = builder.paragraphIds[0], // A0
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 2
        )
        val engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)

        val result = engine.execute(
            document = builder.document,
            cursor = anchor,
            selection = Selection.collapsed(anchor),
            command = EditorCommand.ExtendSelection(
                target = CursorTarget.Coordinate(
                    pageId = builder.permanentPageIds[0], // A
                    pointPageLocal = PointEMU(x = 100, y = 100)
                )
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(anchor, result.selection.anchor)
        assertEquals(builder.paragraphIds[0], result.selection.focus.paragraphId)
        assertEquals(2, result.selection.focus.charOffset)
    }
}
