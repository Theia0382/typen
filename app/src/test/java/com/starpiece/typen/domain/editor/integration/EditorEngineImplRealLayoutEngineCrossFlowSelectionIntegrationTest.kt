package com.starpiece.typen.domain.editor.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.RegistryLineBreaker
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.MoveDirection
import com.starpiece.typen.domain.editor.MoveGranularity
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.orderSelectionByDocumentPosition
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 흐름 횡단 선택을 실 [LayoutEngineImpl] 위에서 관통 검증한다.
 *
 * - RL-2: `ExtendSelection` 이 `PermanentPage`(흐름) 경계를 넘어 selection 을 확장하고,
 *   선택 영역 질의(`LayoutEngine.resolveSelectionBounds`)가 걸친 흐름 전부의 fragment 를 돌려준다.
 * - RL-4~RL-6: `SelectPageText`(전체 선택)가 선택이 텍스트를 걸친 시각 페이지 2장 이상이면
 *   그 전 구간으로 확장된다(editor Spec §24.8, ADR-0136). RL-5·RL-6 은 실
 *   [LayoutEngineImpl.layoutDocument] 가 만든 자식 [EphemeralPage] 의 `flowRange` 위에서 판정한다.
 *
 * RL-2·RL-4 의 조립은 `EditorEngineImplRealLayoutEngineVerticalMoveIntegrationTest` 의 "T-V3 c"
 * 형상(흐름 2 개, 각 1 문단, `segmentedLineLayout` 1 줄, margins 0 이면 page-local =
 * contentArea-local)을 그대로 쓴다.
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
        val layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = breaker,
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, pageTranslation = DefaultElementPageTranslation())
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

        // 화면 소비자가 선택 영역을 그리는 경로와 같은 질의 — 정렬한 끝점으로 LayoutEngine 에 묻는다.
        val ordered = orderSelectionByDocumentPosition(result.document, result.selection)
        val fragments = layoutEngine.resolveSelectionBounds(
            result.document,
            ordered.start.paragraphId,
            ordered.start.charOffset,
            ordered.end.paragraphId,
            ordered.end.charOffset
        )

        assertThat(fragments.map { it.pageId }).containsExactly(pageA.id, pageB.id).inOrder()
    }

    /**
     * 실 [LayoutEngineImpl] 을 결선한 엔진에서 `SelectPageText` 가 흐름 횡단 선택을 걸친 시각
     * 페이지 전 구간(첫 걸친 페이지 시작 ~ 끝 걸친 페이지 끝, ADR-0136)으로 확장하는지 검증한다
     * — 조립은 RL-2 와 같은 두 흐름·각 1 문단 형상(자식 페이지 없음). 확장이 없으면 표시 페이지
     * 해상(실 `resolveCaretPosition`)이 선택 시작점의 pageA 하나로 줄인다.
     */
    @Test
    fun `RL-4 SelectPageText on a cross-flow selection spans the first and last overlapping visual page`() {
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
                cacheConfig = LayoutCacheConfig.default(),
                formulaFonts = TestFormulaFonts,
                logger = NoOpLogger
            ),
            pageTranslation = DefaultElementPageTranslation()
        )
        val selection = Selection(Cursor(p1.id, 1), Cursor(p2.id, 2))
        // 독립 리터럴 — 걸친 시각 페이지 pageA·pageB(둘뿐) 의 첫 시작(0) ~ 끝 끝(p2 길이 10).
        val expected = Selection(Cursor(p1.id, 0), Cursor(p2.id, 10))

        val result = engine.execute(document, selection.focus, selection, EditorCommand.SelectPageText)

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.selection).isEqualTo(expected)
        assertThat(result.cursor).isEqualTo(expected.focus)
    }

    /**
     * RL-5·RL-6 공용 — 실 [LayoutEngineImpl.layoutDocument] 가 자식 [EphemeralPage] 를 만든 두
     * 흐름 문서. 흐름 A 는 `LayoutEngineV2Fixtures.overflowDocument` 와 같은 설정의 10 문단
     * ("P1"~"P10", 4 fit/page → 자식 밴드 `[4,8)`·`[8,10)`), 흐름 B 는 1 문단("Q1")으로 자식이
     * 없다. 시각 페이지 순서는 PA · EA1 · EA2 · PB.
     */
    private fun overflowTwoFlowLayout(): Triple<LayoutEngineImpl, Document, Pair<PermanentPage, PermanentPage>> {
        val layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val rawA = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..10).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }
        )
        val rawB = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "Q1"))
        )
        val document = layoutEngine.layoutDocument(LayoutEngineV2Fixtures.document(pages = listOf(rawA, rawB)))
        val pageA = document.pages.first { it.id == rawA.id } as PermanentPage
        val pageB = document.pages.first { it.id == rawB.id } as PermanentPage
        // non-vacuity 선행 단언 — 실 layout 이 흐름 A 에만 자식 2개(밴드 [4,8)·[8,10))를 만들었는지.
        assertThat(pageA.ephemeralPageIds).hasSize(2)
        val firstChild = document.pages.first { it.id == pageA.ephemeralPageIds[0] } as EphemeralPage
        assertThat(firstChild.flowRange.startParaIndex).isEqualTo(4)
        assertThat(firstChild.flowRange.endParaIndex).isEqualTo(8)
        assertThat(pageB.ephemeralPageIds).isEmpty()
        return Triple(layoutEngine, document, pageA to pageB)
    }

    /**
     * 같은 흐름의 자동 분할 경계(PA → EA1)를 걸친 선택도 걸친 두 장 전 구간으로 확장된다 — 경계
     * 종류(흐름 경계 / 자동 분할 경계)와 무관한 "시각 페이지 2장 이상" 기준. 확장이 없으면 선택
     * 시작점("P2")의 표시 페이지 PA 하나("P1"~"P4")로 줄어든다.
     */
    @Test
    fun `RL-5 SelectPageText on a single-flow selection across an auto-split boundary spans both visual pages`() {
        val (layoutEngine, document, pages) = overflowTwoFlowLayout()
        val paragraphs = pages.first.flow.paragraphs
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, pageTranslation = DefaultElementPageTranslation())
        val selection = Selection(Cursor(paragraphs[1].id, 1), Cursor(paragraphs[5].id, 1)) // "P2"@1 → "P6"@1
        // 독립 리터럴 — PA 시작("P1"@0) ~ EA1 끝("P8"@2).
        val expected = Selection(Cursor(paragraphs[0].id, 0), Cursor(paragraphs[7].id, 2))

        val result = engine.execute(document, selection.focus, selection, EditorCommand.SelectPageText)

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.selection).isEqualTo(expected)
        assertThat(result.cursor).isEqualTo(expected.focus)
    }

    /**
     * 흐름 A 의 자식 밴드 안에서 시작해 흐름 B 로 넘어간 선택 — 걸친 시각 페이지 EA1·EA2·PB 세 장
     * (가운데 EA2 포함)의 첫 시작 ~ 끝 끝으로 확장되고 PA 는 제외된다.
     */
    @Test
    fun `RL-6 SelectPageText on a cross-flow selection from a child band spans three visual pages`() {
        val (layoutEngine, document, pages) = overflowTwoFlowLayout()
        val paragraphsA = pages.first.flow.paragraphs
        val q1 = pages.second.flow.paragraphs.single()
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, pageTranslation = DefaultElementPageTranslation())
        val selection = Selection(Cursor(paragraphsA[5].id, 1), Cursor(q1.id, 1)) // "P6"@1 → "Q1"@1
        // 독립 리터럴 — EA1 시작("P5"@0) ~ PB 끝("Q1"@2).
        val expected = Selection(Cursor(paragraphsA[4].id, 0), Cursor(q1.id, 2))

        val result = engine.execute(document, selection.focus, selection, EditorCommand.SelectPageText)

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.selection).isEqualTo(expected)
        assertThat(result.cursor).isEqualTo(expected.focus)
    }
}
