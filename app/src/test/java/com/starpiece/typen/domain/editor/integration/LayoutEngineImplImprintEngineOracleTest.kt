package com.starpiece.typen.domain.editor.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.MoveDirection
import com.starpiece.typen.domain.editor.MoveGranularity
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.fixtures.caretOf
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.document.Emu

/**
 * 편집 엔진이 발산 격자([LayoutEngineV2Fixtures.crossGridEmptyEntryChain] 의 `engineB`)로 상하
 * 이동을 질의할 때, 문서를 각인한 엔진([CrossGridEmptyEntryChain.engineA])의 line layout 관점에서
 * 커서가 어떻게 전진하는지를 특성화한다.
 *
 * 오라클 리터럴은 이 클래스가 재계산하지 않는다 — 발산 격자 산술의 독립 손계산 값을 그대로
 * 박아 넣은 회귀 봉인이다. 이 클래스는 `rebindLayoutEngine` 을 호출하지 않는다 — 이음매 정합
 * 보정(Stage 10, `dce4b636`) 이전 산식에서는 `(p2,5)` 위 첫 Down 이 이음매 char 7 로 보정 착지하지
 * 않고 offset 5 에 고정돼 정체했다 — `T-11a` 가 그 회귀를 봉인한다.
 */
class LayoutEngineImplImprintEngineOracleTest {

    private fun moveDown(goalXInContent: Emu?) = EditorCommand.MoveCursor(
        CursorTarget.Direction(
            direction = MoveDirection.Down,
            granularity = MoveGranularity.Line,
            goalXInContent = goalXInContent
        )
    )

    private fun moveUp(goalXInContent: Emu?) = EditorCommand.MoveCursor(
        CursorTarget.Direction(
            direction = MoveDirection.Up,
            granularity = MoveGranularity.Line,
            goalXInContent = goalXInContent
        )
    )

    /**
     * B 격자 `[5,4]`(경계 5·9) 위에서 `(p2,5)` 부터 goal X 0 으로 Down 을 두 번 누른다. 첫 이동은
     * 이음매 char 7 로 보정 착지하고(각인 엔진 A 관점 line 1 에서 line 2 로 1 증가), 두 번째
     * 이동은 line 1 이 B 격자의 말단 줄이라 그 줄 끝(offset 9)으로 clamp 된다.
     */
    @Test
    fun `T-11a - two Down presses land on the seam then clamp to the divergent grid's terminal line end`() {
        val chain = LayoutEngineV2Fixtures.crossGridEmptyEntryChain(
            p2LayoutUnderB = { segmentedLineLayout(it, List(2) { 50_000L }, charSplits = listOf(5, 4)) }
        )
        val editorB = EditorEngineImpl(layoutEngine = chain.engineB, pageTranslation = DefaultElementPageTranslation())
        val cursor = Cursor(chain.p2.id, 5)
        val lineIndexAt5 = chain.engineA.locateVisualLine(
            chain.document, chain.p2.id, 5, CursorAffinity.Downstream
        )!!.lineIndex
        assertThat(lineIndexAt5).isEqualTo(1)

        val down1 = editorB.execute(chain.document, cursor, Selection.collapsed(cursor), moveDown(goalXInContent = Emu(0L)))
        assertThat(down1.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(down1.cursor.paragraphId).isEqualTo(chain.p2.id)
        assertThat(down1.cursor.charOffset).isEqualTo(7)
        val lineIndexAt7 = chain.engineA.locateVisualLine(
            down1.document, chain.p2.id, 7, CursorAffinity.Downstream
        )!!.lineIndex
        assertThat(lineIndexAt7).isEqualTo(2)

        val down2 = editorB.execute(
            down1.document,
            down1.cursor,
            Selection.collapsed(down1.cursor),
            moveDown(goalXInContent = Emu(0L))
        )
        assertThat(down2.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(down2.cursor.paragraphId).isEqualTo(chain.p2.id)
        assertThat(down2.cursor.charOffset).isEqualTo(9)
    }

    /**
     * B 격자 `[4,1,1,1,2]`(경계 4/5/6/7/9) 위에서 `(p2,4)` 부터 goal X 0 으로 Down 을 세 번
     * 누른다 — charOffset 은 5 → 6 → 7 로 매번 전진하지만, 각인 엔진 A 관점(`[4,3,2]`, 경계
     * 4/7/9)의 line index 는 1 → 1 → 2 로 두 번 정체한 뒤에야 한 번 증가한다. "이동 1 회당 A
     * line 1 증가" 를 기대하면 이 정체 구간에서 항상 어긋난다.
     */
    @Test
    fun `T-11b - three Down presses advance charOffset every time but stall the imprint engine's line index twice`() {
        val chain = LayoutEngineV2Fixtures.crossGridEmptyEntryChain(
            p2LayoutUnderB = { segmentedLineLayout(it, List(5) { 50_000L }, charSplits = listOf(4, 1, 1, 1, 2)) }
        )
        val editorB = EditorEngineImpl(layoutEngine = chain.engineB, pageTranslation = DefaultElementPageTranslation())
        var result = editorB.execute(
            chain.document,
            Cursor(chain.p2.id, 4),
            Selection.collapsed(Cursor(chain.p2.id, 4)),
            moveDown(goalXInContent = Emu(0L))
        )
        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.cursor.charOffset).isEqualTo(5)
        val lineIndexAfter1stDown = chain.engineA.locateVisualLine(
            result.document, chain.p2.id, result.cursor.charOffset, CursorAffinity.Downstream
        )!!.lineIndex
        assertThat(lineIndexAfter1stDown).isEqualTo(1)

        result = editorB.execute(
            result.document, result.cursor, Selection.collapsed(result.cursor), moveDown(goalXInContent = Emu(0L))
        )
        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.cursor.charOffset).isEqualTo(6)
        val lineIndexAfter2ndDown = chain.engineA.locateVisualLine(
            result.document, chain.p2.id, result.cursor.charOffset, CursorAffinity.Downstream
        )!!.lineIndex
        assertThat(lineIndexAfter2ndDown).isEqualTo(1)

        result = editorB.execute(
            result.document, result.cursor, Selection.collapsed(result.cursor), moveDown(goalXInContent = Emu(0L))
        )
        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.cursor.charOffset).isEqualTo(7)
        val lineIndexAfter3rdDown = chain.engineA.locateVisualLine(
            result.document, chain.p2.id, result.cursor.charOffset, CursorAffinity.Downstream
        )!!.lineIndex
        assertThat(lineIndexAfter3rdDown).isEqualTo(2)
    }

    /**
     * 같은 B 격자([T-11b] 와 동일 조립) 위에서 관측되는 다른 두 비대칭 서명을 재구성한다 — Up
     * 은 `(p2,7)` 에서 한 번에 middleChild 로 통과하고([T-11b] 의 Down 정체와 대비), 발산 축
     * 밖의 `p1`(A·B 동일 grid)에서는 `(p1,0)` Down 이 부모→자식 경계 없이 정상 1 회 전진한다.
     */
    @Test
    fun `T-11c - Up passes through in one step and a same-grid paragraph advances normally`() {
        val chain = LayoutEngineV2Fixtures.crossGridEmptyEntryChain(
            p2LayoutUnderB = { segmentedLineLayout(it, List(5) { 50_000L }, charSplits = listOf(4, 1, 1, 1, 2)) }
        )
        val editorB = EditorEngineImpl(layoutEngine = chain.engineB, pageTranslation = DefaultElementPageTranslation())

        val lineIndexAt7Up = chain.engineA.locateVisualLine(
            chain.document, chain.p2.id, 7, CursorAffinity.Downstream
        )!!.lineIndex
        assertThat(lineIndexAt7Up).isEqualTo(2)
        val upCursor = Cursor(chain.p2.id, 7)
        val up = editorB.execute(chain.document, upCursor, Selection.collapsed(upCursor), moveUp(goalXInContent = Emu(0L)))
        assertThat(up.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(up.cursor.paragraphId).isEqualTo(chain.p2.id)
        assertThat(up.cursor.charOffset).isEqualTo(6)
        assertThat(chain.engineB.caretOf(up.document, up.cursor)!!.pageId).isEqualTo(chain.middleChild.id)
        val lineIndexAt6AfterUp = chain.engineA.locateVisualLine(
            up.document, chain.p2.id, 6, CursorAffinity.Downstream
        )!!.lineIndex
        assertThat(lineIndexAt6AfterUp).isEqualTo(1)

        val downCursor = Cursor(chain.p1.id, 0)
        val down = editorB.execute(
            chain.document, downCursor, Selection.collapsed(downCursor), moveDown(goalXInContent = Emu(0L))
        )
        assertThat(down.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(down.cursor.paragraphId).isEqualTo(chain.p1.id)
        assertThat(down.cursor.charOffset).isEqualTo(3)
        val lineIndexAt3AfterP1Down = chain.engineA.locateVisualLine(
            down.document, chain.p1.id, 3, CursorAffinity.Downstream
        )!!.lineIndex
        assertThat(lineIndexAt3AfterP1Down).isEqualTo(1)
    }
}
