package com.starpiece.docunote.domain.editor.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.fixtures.RegistryLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.segmentedLineLayout
import org.junit.Test

/**
 * `ExtendSelection` 이 실 [LayoutEngineImpl] 위에서 `PermanentPage`(흐름) 경계를 넘어 selection
 * 을 확장하고, `querySelectionBounds` 가 걸친 흐름 전부의 fragment 를 돌려주는지 관통 검증한다.
 *
 * 조립은 `EditorEngineImplRealLayoutEngineVerticalMoveIntegrationTest` 의 "T-V3 c" 형상(흐름
 * 2 개, 각 1 문단, `segmentedLineLayout` 1 줄, margins 0 이면 page-local = contentArea-local)
 * 을 그대로 쓴다.
 */
class EditorEngineImplRealLayoutEngineCrossFlowSelectionIntegrationTest {

    @Test
    fun `RL-2 Shift-Down crosses a PermanentPage flow boundary and selection bounds span both flows`() {
        val breaker = RegistryLineBreaker()
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "ABC")
        val p2 = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJ")
        breaker.register(p1, segmentedLineLayout(p1, listOf(50_000L)))
        breaker.register(p2, segmentedLineLayout(p2, listOf(50_000L)))
        val settings = LayoutEngineV2Fixtures.pageSettingsZeroMargin()
        val pageA = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(p1))
        val pageB = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(p2))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(pageA, pageB))
        val engine = EditorEngineImpl(
            layoutEngine = LayoutEngineImpl(
                textMeasurement = MockTextMeasurement(),
                lineBreaker = breaker,
                cacheConfig = LayoutCacheConfig.default()
            )
        )
        val cursor = Cursor(p1.id, 1)

        val result = engine.execute(
            document, cursor, Selection.collapsed(cursor),
            EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Down, MoveGranularity.Line))
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.selection.anchor).isEqualTo(cursor)
        // 같은 열(문자 폭 1,000 EMU × 1)로 착지 — clamp 였다면 p1 끝(3)에 머문다.
        assertThat(result.selection.focus.paragraphId).isEqualTo(p2.id)
        assertThat(result.selection.focus.charOffset).isEqualTo(1)

        val fragments = engine.querySelectionBounds(result.document, result.selection)

        assertThat(fragments.map { it.pageId }).containsExactly(pageA.id, pageB.id).inOrder()
    }
}
