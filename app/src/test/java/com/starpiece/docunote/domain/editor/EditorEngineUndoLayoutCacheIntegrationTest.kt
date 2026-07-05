package com.starpiece.docunote.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import org.junit.Test

/**
 * 통합 테스트 — [EditorEngineImpl] + real [LayoutEngineImpl] 의 Undo / Redo ↔ layout 배선.
 *
 * # 목적
 *
 * 텍스트 Undo / Redo 후 렌더가 소비하는 [LayoutEngineImpl.getLineLayout] 이 복원된
 * (fresh) paragraph 콘텐츠의 line layout 을 반환하고 **stale 캐시 값을 반환하지 않음** 을
 * 도메인 end-to-end 로 봉인한다.
 *
 * [EditorEngineImplUndoRedoTest] 는 [StubLayoutEngine](identity passthrough, 캐시 미보유) 로
 * Undo 스택 본문만 검증한다. 본 통합 테스트는 **real** [LayoutEngineImpl] 을 배선하여
 * `undo()` / `redo()` 가 실제로 호출하는 `layoutDocument`(무효화 호출 0, cache-read only) 가
 * 콘텐츠-aware 캐시 키 위에서 자동으로 fresh layout 을 획득함을 확인한다. 실제 결함은
 * 안정 `ParagraphId` 아래 콘텐츠가 바뀔 때(undo) 캐시 키가 동일하여 옛 line layout 이
 * 재사용되던 것이며, 캐시 키의 콘텐츠 해시가 이를 구조적으로 차단한다.
 *
 * # 배선 사슬 (근본 원인의 나머지 절반)
 *
 * `execute(InsertText)` → `applyTextFlowChange`(변이 콘텐츠 캐시 populate) →
 * `execute(Undo)` → `undo()` → `layoutDocument(snapshot)`(복원 콘텐츠, 무효화 0) →
 * 렌더 소비 `getLineLayout`. content-hash 키가 없으면 마지막 `getLineLayout` 이 변이 콘텐츠의
 * stale line layout 을 반환한다.
 *
 * # force-value oracle
 *
 * [MockSingleLineBreaker] 는 line layout 을 콘텐츠 길이로 인코딩한다
 * (`endCharOffset = textLength`, `width = textLength * 1,000 EMU`). 따라서 복원 콘텐츠의
 * 길이가 산출 `ParagraphLineLayout` 에 독립 리터럴로 관측되어, 캐시 로직 재유도 없이
 * fresh / stale 을 판별한다. pre-fix(lineSpacing-only 키)에서는 "abc"(3) ↔ "abcd"(4) 가
 * 동일 키로 충돌하여 stale hit → RED, post-fix(content-hash 키)에서는 자동 miss → GREEN.
 *
 * # overlay 비회귀 대조
 *
 * overlay(StrokeElement 등)는 `getLineLayout` 을 미경유하는 page-level [PageElement] 이므로
 * layout 캐시 fix 와 직교한다. `AddOverlay` → `Undo` 가 동일 `undo()` 경로에서 정상 복원됨을
 * 대조하여, 본 fix 가 element/overlay Undo 를 손상시키지 않음을 확인한다.
 *
 * # 실기기 manual 로 남는 항목
 *
 * 본 도메인 테스트는 `getLineLayout` 반환 콘텐츠로 stale-cache 를 포착하나, **실 렌더 프레임의
 * 즉시성**(Ctrl+Z / Ctrl+Y 직후 화면 픽셀이 지연 없이 갱신, overlay 와 동등 즉시성)은 실
 * 캔버스 draw 경로를 관측하지 못하므로 실기기 manual(M-AC2)로 검증한다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — real [LayoutEngineImpl] + Mock [MockTextMeasurement] /
 * [MockSingleLineBreaker].
 */
class EditorEngineUndoLayoutCacheIntegrationTest {

    /**
     * real [LayoutEngineImpl] 을 배선한 [EditorEngineImpl] + 동일 layout 엔진 인스턴스 반환.
     *
     * 렌더 소비 경로([LayoutEngineImpl.getLineLayout])를 직접 관측하려면 EditorEngine 이
     * 편집 / Undo / Redo 시 사용하는 것과 **동일 인스턴스** 의 layout 엔진이 필요하다
     * (캐시 SSoT 공유).
     */
    private fun newEngine(): Pair<EditorEngineImpl, LayoutEngineImpl> {
        val layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
        )
        // debounce 비활성화 — 단일 mutation 이 별도 undo entry 로 push 되도록.
        val undoStack = DefaultUndoStack(bufferWindowMs = 0L)
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine, undoStack = undoStack)
        return editorEngine to layoutEngine
    }

    /** PermanentPage 의 content width (EMU) — `computeContentArea` 와 동일한 좌우 margin 차감. */
    private fun contentWidthOf(page: PermanentPage): Long =
        page.pageSettings.pageSize.widthEmu - page.pageSettings.margins.left - page.pageSettings.margins.right

    private fun firstPermanentPage(document: com.starpiece.docunote.domain.document.model.Document): PermanentPage =
        document.pages.first { it is PermanentPage } as PermanentPage

    // =================================================================================
    // AC2 — 텍스트 Undo 후 fresh line layout (real engine end-to-end, stale-cache 차단)
    // =================================================================================

    @Test
    fun `Undo yields fresh line layout via real layoutDocument — stale cache blocked`() {
        val (engine, layoutEngine) = newEngine()
        val builder = EditorEngineFixtures.singleParagraphDocument("abc")
        val paragraphId = builder.paragraphIds[0]
        val width = contentWidthOf(firstPermanentPage(builder.document))
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 3)
        val selection = Selection.collapsed(cursor)

        // "abc" → InsertText("d") → "abcd" — applyTextFlowChange 가 변이 콘텐츠를 캐시에 populate.
        val afterInsert = engine.execute(builder.document, cursor, selection, EditorCommand.InsertText("d"))
        assertThat(afterInsert.outcome).isEqualTo(ExecutionOutcome.Success)

        // stale precondition — 변이 콘텐츠("abcd", length 4)가 캐시에 존재함을 명시적으로 봉인.
        val mutatedLayout = layoutEngine.getLineLayout(afterInsert.document, paragraphId, contentWidthEmu = width)
        assertThat(mutatedLayout).isNotNull()
        assertThat(mutatedLayout!!.lines[0].endCharOffset).isEqualTo(4)
        assertThat(mutatedLayout.lines[0].width).isEqualTo(4000L)

        // Undo → "abc" 복원 — undo() 가 layoutDocument(snapshot) 호출(무효화 0).
        val afterUndo = engine.execute(
            afterInsert.document, afterInsert.cursor, afterInsert.selection, EditorCommand.Undo
        )
        assertThat(afterUndo.outcome).isEqualTo(ExecutionOutcome.Success)

        // 렌더 소비 경로 — 복원 콘텐츠("abc", length 3)의 fresh line layout 을 반환해야 한다.
        // pre-fix(lineSpacing-only 키): stale hit → endCharOffset=4 / width=4000 → RED.
        // post-fix(content-hash 키): 자동 miss → endCharOffset=3 / width=3000.
        val restoredLayout = layoutEngine.getLineLayout(afterUndo.document, paragraphId, contentWidthEmu = width)
        assertThat(restoredLayout).isNotNull()
        assertThat(restoredLayout!!.lines[0].endCharOffset).isEqualTo(3)
        assertThat(restoredLayout.lines[0].width).isEqualTo(3000L)
    }

    // =================================================================================
    // AC2 — Redo 대칭 (Undo 후 Redo 가 변이 콘텐츠의 fresh line layout 복원)
    // =================================================================================

    @Test
    fun `Redo yields fresh line layout on forward restore — symmetric`() {
        val (engine, layoutEngine) = newEngine()
        val builder = EditorEngineFixtures.singleParagraphDocument("abc")
        val paragraphId = builder.paragraphIds[0]
        val width = contentWidthOf(firstPermanentPage(builder.document))
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 3)
        val selection = Selection.collapsed(cursor)

        val afterInsert = engine.execute(builder.document, cursor, selection, EditorCommand.InsertText("d"))
        val afterUndo = engine.execute(
            afterInsert.document, afterInsert.cursor, afterInsert.selection, EditorCommand.Undo
        )
        // Undo 후 캐시에 복원 콘텐츠("abc", length 3)를 populate — Redo 방향 stale precondition.
        val undoneLayout = layoutEngine.getLineLayout(afterUndo.document, paragraphId, contentWidthEmu = width)
        assertThat(undoneLayout!!.lines[0].endCharOffset).isEqualTo(3)

        // Redo → "abcd" 복원 — redo() 가 layoutDocument(snapshot) 호출(무효화 0).
        val afterRedo = engine.execute(
            afterUndo.document, afterUndo.cursor, afterUndo.selection, EditorCommand.Redo
        )
        assertThat(afterRedo.outcome).isEqualTo(ExecutionOutcome.Success)

        // 복원 콘텐츠("abcd", length 4)의 fresh line layout 을 반환해야 한다.
        // pre-fix: stale hit → endCharOffset=3 / width=3000 → RED. post-fix: 4 / 4000.
        val redoneLayout = layoutEngine.getLineLayout(afterRedo.document, paragraphId, contentWidthEmu = width)
        assertThat(redoneLayout).isNotNull()
        assertThat(redoneLayout!!.lines[0].endCharOffset).isEqualTo(4)
        assertThat(redoneLayout.lines[0].width).isEqualTo(4000L)
    }

    // =================================================================================
    // AC3 — overlay Undo 비회귀 대조 (element Undo 는 layout 캐시 fix 와 직교)
    // =================================================================================

    @Test
    fun `AddOverlay then Undo removes overlay via same undo path — non-regression contrast`() {
        val (engine, _) = newEngine()
        val builder = EditorEngineFixtures.singleParagraphDocument("abc")
        val pageId = builder.permanentPageIds[0]
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)
        val stroke = EditorEngineFixtures.newStrokeOverlay()

        // AddOverlay → PermanentPage.overlays 에 stroke 추가.
        val afterAdd = engine.execute(
            builder.document, cursor, selection, EditorCommand.AddOverlay(pageId, stroke)
        )
        val overlaysAfterAdd: List<PageElement> = firstPermanentPage(afterAdd.document).overlays
        assertThat(overlaysAfterAdd).hasSize(1)
        assertThat(overlaysAfterAdd[0].id).isEqualTo(stroke.id)

        // Undo → 동일 undo() 경로(layoutDocument 는 overlays 를 보존)로 overlay 제거.
        val afterUndo = engine.execute(
            afterAdd.document, afterAdd.cursor, afterAdd.selection, EditorCommand.Undo
        )
        assertThat(afterUndo.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(firstPermanentPage(afterUndo.document).overlays).isEmpty()
    }
}
