package com.starpiece.typen.domain.editor

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.TextHitResult
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * 단위 테스트 — `ExtendSelection` 이 `PermanentPage`(흐름) 경계를 넘어 selection 을 확장한다.
 *
 * F3 fixture([EditorEngineFixtures.crossFlowF3Document], 흐름 A `["Hello","Alpha"]` · M
 * `["Mid1","Mid2"]` · E(빈 흐름) · B `["World","Beta"]`) 위에서 Shift+방향키(Direction) 와
 * 핸들 드래그(Coordinate) 두 경로 모두 clamp 없이 흐름을 횡단한다 — 확장(E-1~E-3)·역방향과
 * 빈 흐름 건너뜀(E-4·E-5)·경계 너머로의 축소(E-6)·anchor 앞뒤 교차(E-7) 모두 같다.
 * `CursorNavigation.extendSelection` 은 `selection.anchor.paragraphId` 가 어느 PermanentPage 에도 없을
 * 때만 NoOp 로 강등되고, 그 외에는 focus 의 흐름 소속과 무관하게 항상 `Success` 다(ADR-0134).
 */
class EditorEngineImplCrossFlowExtendSelectionTest {

    @Test
    fun `E-1 collapsed at A1,5 Shift-Right extends focus across the A-M flow boundary`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val start = Cursor(paragraphId = builder.paragraphIds[1], charOffset = 5) // A1 "Alpha" 끝
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), pageTranslation = DefaultElementPageTranslation())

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
        assertEquals(builder.paragraphIds[2], result.selection.focus.paragraphId) // M 흐름 첫 문단 "Mid1"
        assertEquals(0, result.selection.focus.charOffset)
    }

    @Test
    fun `E-2 selection anchored at A1,5 focus Mid1,0 Shift-Right extends focus one char into Mid1`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = Cursor(paragraphId = builder.paragraphIds[1], charOffset = 5) // A1 끝
        val focus = Cursor(paragraphId = builder.paragraphIds[2], charOffset = 0) // Mid1 시작
        val selection = Selection(anchor = anchor, focus = focus)
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), pageTranslation = DefaultElementPageTranslation())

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
        val engine = EditorEngineImpl(layoutEngine = stubLayoutEngine, pageTranslation = DefaultElementPageTranslation())

        val result = engine.execute(
            document = builder.document,
            cursor = anchor,
            selection = Selection.collapsed(anchor),
            command = EditorCommand.ExtendSelection(
                target = CursorTarget.Coordinate(
                    pageId = builder.permanentPageIds[3], // B
                    pointPageLocal = PointEMU(x = Emu(100), y = Emu(100))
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
        val engine = EditorEngineImpl(layoutEngine = stubLayoutEngine, pageTranslation = DefaultElementPageTranslation())

        val result = engine.execute(
            document = builder.document,
            cursor = anchor,
            selection = Selection.collapsed(anchor),
            command = EditorCommand.ExtendSelection(
                target = CursorTarget.Coordinate(
                    pageId = builder.permanentPageIds[0], // A
                    pointPageLocal = PointEMU(x = Emu(100), y = Emu(100))
                )
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(anchor, result.selection.anchor)
        assertEquals(builder.paragraphIds[0], result.selection.focus.paragraphId)
        assertEquals(2, result.selection.focus.charOffset)
    }

    @Test
    fun `E-5 collapsed at B0,0 Shift-Left extends focus backward across the empty flow E into Mid2 end`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val start = Cursor(paragraphId = builder.paragraphIds[4], charOffset = 0) // B0 "World" 시작
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), pageTranslation = DefaultElementPageTranslation())

        val result = engine.execute(
            document = builder.document,
            cursor = start,
            selection = Selection.collapsed(start),
            command = EditorCommand.ExtendSelection(
                target = CursorTarget.Direction(MoveDirection.Left, MoveGranularity.Character)
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(start, result.selection.anchor)
        assertEquals(builder.paragraphIds[3], result.selection.focus.paragraphId) // M 흐름 둘째 문단 "Mid2"
        assertEquals(4, result.selection.focus.charOffset)
    }

    @Test
    fun `E-6 selection A0,2 to Mid1,1 shrinks back across the A-M flow boundary with two Shift-Left presses`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = Cursor(paragraphId = builder.paragraphIds[0], charOffset = 2) // A0
        val focus = Cursor(paragraphId = builder.paragraphIds[2], charOffset = 1) // Mid1
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), pageTranslation = DefaultElementPageTranslation())
        val shiftLeft = EditorCommand.ExtendSelection(
            target = CursorTarget.Direction(MoveDirection.Left, MoveGranularity.Character)
        )

        val first = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = Selection(anchor = anchor, focus = focus),
            command = shiftLeft
        )

        assertEquals(ExecutionOutcome.Success, first.outcome)
        assertEquals(anchor, first.selection.anchor)
        assertEquals(builder.paragraphIds[2], first.selection.focus.paragraphId) // Mid1 시작
        assertEquals(0, first.selection.focus.charOffset)

        val second = engine.execute(
            document = first.document,
            cursor = first.cursor,
            selection = first.selection,
            command = shiftLeft
        )

        assertEquals(ExecutionOutcome.Success, second.outcome)
        assertEquals(anchor, second.selection.anchor)
        assertEquals(builder.paragraphIds[1], second.selection.focus.paragraphId) // A1 "Alpha" 끝
        assertEquals(5, second.selection.focus.charOffset)
    }

    @Test
    fun `E-7 handle drag inverts a forward Mid1,2 to B0,3 selection to a hit in PA before the anchor`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = Cursor(paragraphId = builder.paragraphIds[2], charOffset = 2) // Mid1
        val focus = Cursor(paragraphId = builder.paragraphIds[4], charOffset = 3) // B0
        val stubLayoutEngine = StubLayoutEngine()
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = builder.paragraphIds[0], // A0
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 2
        )
        val engine = EditorEngineImpl(layoutEngine = stubLayoutEngine, pageTranslation = DefaultElementPageTranslation())

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = Selection(anchor = anchor, focus = focus),
            command = EditorCommand.ExtendSelection(
                target = CursorTarget.Coordinate(
                    pageId = builder.permanentPageIds[0], // A
                    pointPageLocal = PointEMU(x = Emu(100), y = Emu(100))
                )
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(anchor, result.selection.anchor)
        assertEquals(builder.paragraphIds[0], result.selection.focus.paragraphId)
        assertEquals(2, result.selection.focus.charOffset)
    }
}
