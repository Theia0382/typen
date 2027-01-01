package com.starpiece.typen.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.FlowRange
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import com.starpiece.typen.domain.editor.fixtures.caretOf
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.document.Emu

/**
 * [EditorEngineImpl.rebindLayoutEngine] — 재-layout 채택 시 편집 엔진의 [com.starpiece.typen.document.LayoutEngine]
 * 참조 재바인딩을 검증한다.
 *
 * 픽스처는 전부 [LayoutEngineV2Fixtures.crossGridEmptyEntryChain]([CrossGridEmptyEntryChain.engineA]
 * 가 문서를 각인한 warm 엔진, `p2LayoutUnderB` 로 구동하는 [CrossGridEmptyEntryChain.engineB] 가
 * 발산 격자)에서 가져온다. 오라클 리터럴은 재계산하지 않는다 — 이 클래스가
 * 커밋되기 전 별도로 관측해 소스에 상수로 고정한 값이다(구세대 질의 엔진 재현 테스트의 `pre` ·
 * 좌표 히트 테스트의 두 hit charOffset · Undo 승계 테스트의 caret pageId).
 *
 * 재바인딩의 관측은 모두 편집 엔진의 [EditorEngineImpl.execute] 를 거친다 — 상하 · 행 끝 이동,
 * 좌표 커서 이동, Undo 가 재바인딩된 엔진의 격자로 해상되는지를 결과 커서 · 문서로 본다. caret
 * pageId 는 그 결과 문서를 해당 세대 엔진에 직접 질의해 얻는다(화면이 caret 을 산출하는 경로).
 */
class EditorEngineImplRebindLayoutEngineGuardTest {

    private fun moveDown(goalXInContent: Emu?) = EditorCommand.MoveCursor(
        CursorTarget.Direction(direction = MoveDirection.Down, granularity = MoveGranularity.Line, goalXInContent = goalXInContent)
    )

    private fun moveLineStart() = EditorCommand.MoveCursor(
        CursorTarget.Direction(direction = MoveDirection.LineStart, granularity = MoveGranularity.Line)
    )

    private fun moveLineEnd() = EditorCommand.MoveCursor(
        CursorTarget.Direction(direction = MoveDirection.LineEnd, granularity = MoveGranularity.Line)
    )

    // =================================================================================
    // T-12a′ — 결함 형상 재현(구세대 질의 엔진 × 신세대 각인 문서) → 재바인딩 해소
    // =================================================================================

    /**
     * B 각인 문서(`chain.engineB.layoutDocument(chain.document)`) 위에 구세대 질의 엔진
     * (`chain.engineA`) 을 세운 편집 엔진으로 `(p2,5)` 부터 goal X 0 Down 을 관측하면(pre) A
     * 자신의 line 문법(`[5,4]` 가 아니라 A 등록 `[4,3,2]`)으로 line1→line2 경계(char 7)를
     * 넘는다. `rebindLayoutEngine(chain.engineB)` 뒤 같은 명령을 같은 문서·같은 커서에 다시
     * 실행하면(post) B 자신의 `[5,4]` 격자(line1 이 말단 줄)로 즉시 그 줄 끝(char 9)까지
     * clamp 된다 — `pre != post` 가 재바인딩이 질의 결과를 실제로 바꾼다는 단일 leg 증거다.
     *
     * M-b 변형(`[4,1,1,1,2]`, `(p2,4)`)은 이 좌표에서 `pre == post == 5`(항진)라 배제했다 —
     * A 의 자체 line 문법이 이 오프셋에서는 B 각인 문서의 표시 페이지 경계와 우연히 같은
     * charOffset 에 착지한다. M-a 변형(`[5,4]`, `(p2,5)`)으로 좌표를 바꿔 `pre=7 · post=9` 로
     * 재고정했다(관측 커밋 시점 확정 — 이 클래스는 재계산하지 않는다).
     */
    @Test
    fun `T-12a prime - stale query engine over freshly imprinted document reproduces the divergence then rebind resolves it`() {
        val chain = LayoutEngineV2Fixtures.crossGridEmptyEntryChain(
            p2LayoutUnderB = { segmentedLineLayout(it, List(2) { 50_000L }, charSplits = listOf(5, 4)) }
        )
        val docB = chain.engineB.layoutDocument(chain.document)
        val editor = EditorEngineImpl(layoutEngine = chain.engineA, pageTranslation = DefaultElementPageTranslation())
        val cursor = Cursor(chain.p2.id, 5)

        val pre = editor.execute(docB, cursor, Selection.collapsed(cursor), moveDown(goalXInContent = Emu(0L)))
        assertThat(pre.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(pre.cursor.charOffset).isEqualTo(7)

        editor.rebindLayoutEngine(chain.engineB)

        val post = editor.execute(docB, cursor, Selection.collapsed(cursor), moveDown(goalXInContent = Emu(0L)))
        assertThat(post.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(post.cursor.charOffset).isEqualTo(9)

        assertThat(pre.cursor.charOffset).isNotEqualTo(post.cursor.charOffset)
    }

    // =================================================================================
    // T-12a — 질의 세대 전환(같은 문서, 엔진만 교체)
    // =================================================================================

    /**
     * `chain.document`(A 각인) 위에서 `chain.engineA` 로 질의하면 A 자신의 격자로 line1→line2
     * 경계(char 7, lastChild)에 착지한다. `rebindLayoutEngine(chain.engineB)` 뒤 같은 문서·
     * 같은 커서에 같은 명령을 실행하면 B 격자(`[4,1,1,1,2]`)로 char 5(middleChild)에 착지한다
     * — 문서는 그대로이고 질의 엔진만 세대 전환됐다는 leg.
     */
    @Test
    fun `T-12a - rebinding switches the query grid on the same imprinted document`() {
        val chain = LayoutEngineV2Fixtures.crossGridEmptyEntryChain(
            p2LayoutUnderB = { segmentedLineLayout(it, List(5) { 50_000L }, charSplits = listOf(4, 1, 1, 1, 2)) }
        )
        val editor = EditorEngineImpl(layoutEngine = chain.engineA, pageTranslation = DefaultElementPageTranslation())
        val cursor = Cursor(chain.p2.id, 4)

        val beforeRebind = editor.execute(chain.document, cursor, Selection.collapsed(cursor), moveDown(goalXInContent = Emu(0L)))
        assertThat(beforeRebind.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(beforeRebind.cursor.charOffset).isEqualTo(7)
        // 픽스처 전제 확인 — A 격자는 이 offset 을 lastChild 에 놓는다(재바인딩 판정은 위 charOffset 리터럴).
        assertThat(chain.engineA.caretOf(beforeRebind.document, beforeRebind.cursor)!!.pageId)
            .isEqualTo(chain.lastChild.id)

        editor.rebindLayoutEngine(chain.engineB)

        val afterRebind = editor.execute(chain.document, cursor, Selection.collapsed(cursor), moveDown(goalXInContent = Emu(0L)))
        assertThat(afterRebind.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(afterRebind.cursor.charOffset).isEqualTo(5)
        // 픽스처 전제 확인 — B 격자는 이 offset 을 middleChild 에 놓는다(재바인딩 판정은 위 charOffset 리터럴).
        assertThat(chain.engineB.caretOf(afterRebind.document, afterRebind.cursor)!!.pageId)
            .isEqualTo(chain.middleChild.id)
    }

    // =================================================================================
    // T-12b — Undo 히스토리 승계(참조만 바뀐다, 스냅샷은 재-layout 됨)
    // =================================================================================

    /**
     * 재바인딩 전 A 로 InsertText 한 mutation 은 UndoStack 에 push 된다. 재바인딩은 그
     * 히스토리를 건드리지 않는다(`canUndo` 불변) — Undo 는 스냅샷 문서를 재바인딩된 엔진
     * (B)으로 재-layout 해 복원한다(Undo 이력 협력 객체 `UndoHistory.undo` 의 `layoutEngine().layoutDocument`
     * 위임).
     *
     * 재바인딩의 판정은 복원 문서의 middleChild `flowRange` 리터럴이 진다. B 격자([4,1,1,1,2])로
     * 재-layout 하면 middleChild 가 p2 의 offset 5 에서 끝나고(`FlowRange(1, 3, 2, 5)`), 재바인딩이
     * 무시되어 A 로 재-layout 하면 offset 7 에서 끝난다(`FlowRange(1, 3, 2, 7)`) — 두 값은 이 클래스가
     * 커밋되기 전 별도로 관측해 고정했다. caret pageId(middleChild)는 offset 4 가 두 세대 모두
     * middleChild 안이라 세대를 가르지 못하는 픽스처 전제 확인이다.
     */
    @Test
    fun `T-12b - undo history survives rebinding and restores through the new generation`() {
        val chain = LayoutEngineV2Fixtures.crossGridEmptyEntryChain(
            p2LayoutUnderB = { segmentedLineLayout(it, List(5) { 50_000L }, charSplits = listOf(4, 1, 1, 1, 2)) }
        )
        val editor = EditorEngineImpl(layoutEngine = chain.engineA, pageTranslation = DefaultElementPageTranslation())
        val cursor = Cursor(chain.p2.id, 4)

        val afterInsert = editor.execute(
            chain.document, cursor, Selection.collapsed(cursor),
            EditorCommand.InsertText("X")
        )
        assertThat(afterInsert.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(editor.canUndo).isTrue()

        editor.rebindLayoutEngine(chain.engineB)
        assertThat(editor.canUndo).isTrue()

        val afterUndo = editor.execute(
            afterInsert.document, afterInsert.cursor, afterInsert.selection, EditorCommand.Undo
        )
        assertThat(afterUndo.outcome).isEqualTo(ExecutionOutcome.Success)
        val restoredP2Text = afterUndo.document.findParagraph(chain.p2.id)!!.runs.joinToString("") { it.text }
        assertThat(restoredP2Text).isEqualTo("GGGHHHIII")
        val restoredMiddle = afterUndo.document.pages.first { it.id == chain.middleChild.id } as EphemeralPage
        assertThat(restoredMiddle.flowRange).isEqualTo(FlowRange(1, 3, 2, 5))
        // 픽스처 전제 확인 — offset 4 는 두 세대 모두 middleChild 에 놓인다(재바인딩 판정은 위 flowRange 리터럴).
        assertThat(chain.engineB.caretOf(afterUndo.document, afterUndo.cursor)!!.pageId)
            .isEqualTo(chain.middleChild.id)
    }

    // =================================================================================
    // T-12c — LineStart/LineEnd 의 세대 전환(ⓑ Home/End 축)
    // =================================================================================

    /**
     * `(p2,5)` 의 LineStart/LineEnd 는 A 격자(`[4,3,2]`, line1=`[4,7)`, 비말단)로는 4·7(I-EE8 —
     * clamp 없이 `endCharOffset` 그대로, 구 6) 이고, B 격자(`[5,4]`, line1=`[5,9)` 가 말단 줄)로는
     * 5·9(말단 줄이라 `lineEndCaretOffset` 이 곧 `endCharOffset`, clamp 유무와 무관)다. rebind
     * 전 A 값을 먼저 관측해 두 격자의 차를 같은 테스트 안에서 고정한다.
     */
    @Test
    fun `T-12c - LineStart and LineEnd switch grids across rebinding`() {
        val chain = LayoutEngineV2Fixtures.crossGridEmptyEntryChain(
            p2LayoutUnderB = { segmentedLineLayout(it, List(2) { 50_000L }, charSplits = listOf(5, 4)) }
        )
        val editor = EditorEngineImpl(layoutEngine = chain.engineA, pageTranslation = DefaultElementPageTranslation())
        val cursor = Cursor(chain.p2.id, 5)

        val startA = editor.execute(chain.document, cursor, Selection.collapsed(cursor), moveLineStart())
        assertThat(startA.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(startA.cursor.charOffset).isEqualTo(4)
        val endA = editor.execute(chain.document, cursor, Selection.collapsed(cursor), moveLineEnd())
        assertThat(endA.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(endA.cursor.charOffset).isEqualTo(7)

        editor.rebindLayoutEngine(chain.engineB)

        val startB = editor.execute(chain.document, cursor, Selection.collapsed(cursor), moveLineStart())
        assertThat(startB.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(startB.cursor.charOffset).isEqualTo(5)
        val endB = editor.execute(chain.document, cursor, Selection.collapsed(cursor), moveLineEnd())
        assertThat(endB.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(endB.cursor.charOffset).isEqualTo(9)
    }

    // =================================================================================
    // 탭(hit test) 의 세대 전환
    // =================================================================================

    /**
     * `chain.middleChild` 안의 고정 `PointEMU(2000,150000)`(A 격자로 char 6 째 caret 의
     * top-left) 를 rebind 전(A)·후(B) 같은 좌표로 hit test 하면 A 는 6, B 는 5 로 갈린다 —
     * lastChild 안에서는 이 M-b 변형(`[4,1,1,1,2]`) 이 어느 관측 좌표에서도 갈리지 않아
     * (관측 커밋 시점 3 지점 전수 확인) middleChild 안의 이 좌표로 확정했다.
     *
     * B=5 는 재도출 가능하다 — `entry.topYInContent`(p1 잔여 2 line, 100,000) 를 뺀
     * `yInParagraph = 150,000 − 100,000 = 50,000` 은 B 격자(5×50,000 EMU/line) 의 line0
     * 상한(`yInParagraph < accumulatedLineY + lineHeight` → `50,000 < 0 + 50,000` 은 거짓)과
     * 정확히 겹쳐 line0 을 벗어나 line1(`[4,5)`, 폭 1,000 EMU 단일 문자)을 hit 한다 — line1 폭이
     * `xInContent`(2,000) 보다 좁아 그 line 끝 offset 5 로 clamp 된다.
     */
    @Test
    fun `coordinate cursor move switches grids across rebinding`() {
        val chain = LayoutEngineV2Fixtures.crossGridEmptyEntryChain(
            p2LayoutUnderB = { segmentedLineLayout(it, List(5) { 50_000L }, charSplits = listOf(4, 1, 1, 1, 2)) }
        )
        val editor = EditorEngineImpl(layoutEngine = chain.engineA, pageTranslation = DefaultElementPageTranslation())
        val point = PointEMU(x = Emu(2_000L), y = Emu(150_000L))

        val start = Cursor(chain.p2.id, 0)
        val tap = EditorCommand.MoveCursor(CursorTarget.Coordinate(chain.middleChild.id, point))

        val hitA = editor.execute(chain.document, start, Selection.collapsed(start), tap).cursor
        assertThat(hitA).isEqualTo(Cursor(chain.p2.id, 6))

        editor.rebindLayoutEngine(chain.engineB)

        val hitB = editor.execute(chain.document, start, Selection.collapsed(start), tap).cursor
        // B 격자 line1([4,5), 비말단, 폭 1,000)의 X 초과 clamp 산출이라 압축 규칙이 upstream 을
        // 싣는다 — offset 5 는 line1 의 endCharOffset.
        assertThat(hitB).isEqualTo(Cursor(chain.p2.id, 5, CursorAffinity.Upstream))
    }
}
