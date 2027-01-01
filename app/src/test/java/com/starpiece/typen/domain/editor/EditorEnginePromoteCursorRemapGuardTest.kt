package com.starpiece.typen.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockMultiLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * `LayoutEngine.promote` 의 `splitMappings` 가 cursor / selection 의 `paragraphId` 를 실제로
 * 재매핑하는지 검증하는 도메인 dispatch 사슬 가드 — Case B(시작 경계에서 paragraph 가 split
 * 되는 promote) 축.
 *
 * # 오라클 규율
 *
 * 입력은 [MockTextMeasurement] + [MockMultiLineBreaker] 로 구동한 실 [LayoutEngineImpl]
 * 산출물만 사용한다 — 손조립 stub 금지 (`EditorEngineAddOverlayImagePromotionSlotTest.kt:20-26`
 * 규율 승계). split 경계 leftLength(L) 는 fixture 산식에서 유도되는 literal(20)이며,
 * `remapCursorAfterPromotion` 이나 그 소비 경로를 재호출해 얻지 않는다.
 *
 * # 시나리오 — [caseBScenario]
 *
 * 단일 paragraph(50 char, `"0123456789"` × 5) + 2 line/page(height 100,000 / lineHeight
 * 50,000, [MockMultiLineBreaker] 로 5 line 균등 분할 — 각 line 10 char) 를 실
 * [LayoutEngineImpl.layoutDocument] 로 구동하면 paragraph 가운데(char 20)에서 시작하는
 * [EphemeralPage] 자식이 형성된다. 이 자식을 promote 대상으로 [EditorCommand.AddOverlay] 를
 * dispatch 하면 promote 의 Step 1(`extractCharRangeWithParagraphSplit`)이 원 paragraph 를
 * char 20 지점에서 좌/우로 물리 split 한다 — `splitMappings` 재매핑의 실 유발 조건.
 */
class EditorEnginePromoteCursorRemapGuardTest {

    private fun newLayoutEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockMultiLineBreaker(linesPerParagraph = 5, lineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    private class Scenario(
        val document: Document,
        val parentPageId: PageId,
        val originalParagraphId: ParagraphId,
        val targetChildId: PageId
    )

    /**
     * [caseBScenario] 의 split leftLength(L) — fixture 산식(5 line × 10 char/line, 2 line/page)
     * 의 독립 literal. `remapCursorAfterPromotion` 의 경계 3점 leg 3건(below-boundary /
     * exact-boundary / above-boundary — ④-b 섹션)이 이 상수를 offset 기준점으로 그대로 쓴다.
     */
    private companion object {
        const val LEFT_LENGTH = 20
    }

    /**
     * Case B 시작 경계 split fixture 조립 — 실 [LayoutEngineImpl.layoutDocument] 로 구동해
     * `startCharInPara > 0` 인 첫 자식 [EphemeralPage] 를 promote 대상으로 반환한다.
     *
     * `assertThat` 사전 확인 2건은 fixture 산식이 어긋나면 이 지점에서 즉시 실패하도록 하는
     * 방어적 sanity 단언이다 — `remapCursorAfterPromotion` 의 산출을 재는 오라클이 아니다.
     */
    private fun caseBScenario(): Scenario {
        val paragraphId = ParagraphId.generate()
        val paragraph = LayoutEngineV2Fixtures.paragraph(id = paragraphId, text = "0123456789".repeat(5))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(paragraph))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val overflowed = newLayoutEngine().layoutDocument(doc)

        val parent = overflowed.pages.first { it.id == page.id } as PermanentPage
        val children = parent.ephemeralPageIds.map { id -> overflowed.pages.first { it.id == id } as EphemeralPage }
        val targetChild = children.first { it.flowRange.startCharInPara > 0 }
        assertThat(targetChild.flowRange.startParaIndex).isEqualTo(0)
        assertThat(targetChild.flowRange.startCharInPara).isEqualTo(LEFT_LENGTH)

        return Scenario(overflowed, page.id, paragraphId, targetChild.id)
    }

    /**
     * split 결과 좌/우 [ParagraphId] 를 결과 [Document] 구조에서 독립 도출한다 —
     * `remapCursorAfterPromotion` 을 재호출하지 않는 구조적 오라클(오라클 규율 §4.3 준수).
     *
     * 원 시나리오가 단일 paragraph 문서이므로 promote 후 parent(원 [Scenario.parentPageId])
     * 의 잔존 flow 는 좌측 fragment 단독, promoted([Scenario.targetChildId] — 격상 후
     * PermanentPage)의 flow 는 우측 fragment 단독이다(§3.4-3 Step 1 — `[E.start, flow 끝)`
     * 로 넓힌 추출 범위가 이 fixture 에서 flow 전체와 일치).
     */
    private class SplitSides(val leftId: ParagraphId, val rightId: ParagraphId)

    private fun resolveSplitSides(resultDocument: Document, scenario: Scenario): SplitSides {
        val parentPage = resultDocument.pages.first { it.id == scenario.parentPageId } as PermanentPage
        val promotedPage = resultDocument.pages.first { it.id == scenario.targetChildId } as PermanentPage
        assertThat(parentPage.flow.paragraphs).hasSize(1)
        assertThat(promotedPage.flow.paragraphs).hasSize(1)
        return SplitSides(
            leftId = parentPage.flow.paragraphs.single().id,
            rightId = promotedPage.flow.paragraphs.single().id
        )
    }

    private fun executeAddOverlay(scenario: Scenario, cursor: Cursor, selection: Selection): EditorResult =
        EditorEngineImpl(layoutEngine = newLayoutEngine(), pageTranslation = DefaultElementPageTranslation()).execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(scenario.targetChildId),
                element = EditorEngineFixtures.newStrokeOverlay()
            )
        )

    // =================================================================================
    // ④-a — Case B 커서 생존 (pre-fix RED 필수 실측)
    // =================================================================================

    /**
     * promote 가 시작 경계에서 paragraph 를 split 해도 cursor 의 `paragraphId` 가 결과 Document
     * 안에서 계속 resolve 되고, 그 cursor 로 후속 InsertText 를 dispatch 해도 크래시하지
     * 않는다.
     */
    @Test
    fun `promote across a paragraph start-side split keeps the cursor paragraphId resolvable`() {
        val scenario = caseBScenario()
        val editorEngine = EditorEngineImpl(layoutEngine = newLayoutEngine(), pageTranslation = DefaultElementPageTranslation())
        val cursor = Cursor(
            paragraphId = scenario.originalParagraphId,
            charOffset = 10
        )
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(scenario.targetChildId),
                element = EditorEngineFixtures.newStrokeOverlay()
            )
        )

        assertThat(result.document.findParagraph(result.cursor.paragraphId)).isNotNull()

        val insertResult = editorEngine.execute(
            document = result.document,
            cursor = result.cursor,
            selection = result.selection,
            command = EditorCommand.InsertText(text = "X")
        )
        assertThat(insertResult.document.findParagraph(insertResult.cursor.paragraphId)).isNotNull()
    }

    // =================================================================================
    // ④-b — 경계 3점 산식 leg (post-fix)
    // =================================================================================

    /** offset < L(20) → 좌측 [ParagraphId] + offset 유지. */
    @Test
    fun `promote across a paragraph split remaps a below-boundary offset to the left paragraph unchanged`() {
        val scenario = caseBScenario()
        val cursor = Cursor(
            paragraphId = scenario.originalParagraphId,
            charOffset = LEFT_LENGTH - 10
        )
        val result = executeAddOverlay(scenario, cursor, Selection.collapsed(cursor))
        val sides = resolveSplitSides(result.document, scenario)

        assertThat(result.cursor.paragraphId).isEqualTo(sides.leftId)
        assertThat(result.cursor.charOffset).isEqualTo(LEFT_LENGTH - 10)
    }

    /** offset == L(20) → 우측 [ParagraphId] + offset 0 (경계 수렴 규약). */
    @Test
    fun `promote across a paragraph split remaps an exact-boundary offset to the right paragraph at offset zero`() {
        val scenario = caseBScenario()
        val cursor = Cursor(
            paragraphId = scenario.originalParagraphId,
            charOffset = LEFT_LENGTH
        )
        val result = executeAddOverlay(scenario, cursor, Selection.collapsed(cursor))
        val sides = resolveSplitSides(result.document, scenario)

        assertThat(result.cursor.paragraphId).isEqualTo(sides.rightId)
        assertThat(result.cursor.charOffset).isEqualTo(0)
    }

    /** offset > L(20) → 우측 [ParagraphId] + offset−L. */
    @Test
    fun `promote across a paragraph split remaps an above-boundary offset to the right paragraph shifted by leftLength`() {
        val scenario = caseBScenario()
        val cursor = Cursor(
            paragraphId = scenario.originalParagraphId,
            charOffset = LEFT_LENGTH + 15
        )
        val result = executeAddOverlay(scenario, cursor, Selection.collapsed(cursor))
        val sides = resolveSplitSides(result.document, scenario)

        assertThat(result.cursor.paragraphId).isEqualTo(sides.rightId)
        assertThat(result.cursor.charOffset).isEqualTo(15)
    }

    // =================================================================================
    // ④-c — selection 재매핑 leg
    // =================================================================================

    /** collapsed selection — anchor / focus 가 동일 offset(< L)에서 함께 재매핑. */
    @Test
    fun `promote across a paragraph split remaps a collapsed selection spanning the boundary`() {
        val scenario = caseBScenario()
        val cursor = Cursor(
            paragraphId = scenario.originalParagraphId,
            charOffset = LEFT_LENGTH - 5
        )
        val result = executeAddOverlay(scenario, cursor, Selection.collapsed(cursor))
        val sides = resolveSplitSides(result.document, scenario)

        assertThat(result.selection.anchor.paragraphId).isEqualTo(sides.leftId)
        assertThat(result.selection.anchor.charOffset).isEqualTo(LEFT_LENGTH - 5)
        assertThat(result.selection.focus.paragraphId).isEqualTo(sides.leftId)
        assertThat(result.selection.focus.charOffset).isEqualTo(LEFT_LENGTH - 5)
    }

    /** non-collapsed selection — anchor(< L) / focus(> L) 양 endpoint 가 각각 다른 side 로 재매핑. */
    @Test
    fun `promote across a paragraph split remaps both endpoints of a non-collapsed selection spanning the boundary`() {
        val scenario = caseBScenario()
        val anchor = Cursor(
            paragraphId = scenario.originalParagraphId,
            charOffset = LEFT_LENGTH - 8
        )
        val focus = Cursor(
            paragraphId = scenario.originalParagraphId,
            charOffset = LEFT_LENGTH + 12
        )
        val selection = Selection(anchor = anchor, focus = focus)
        val result = executeAddOverlay(scenario, anchor, selection)
        val sides = resolveSplitSides(result.document, scenario)

        assertThat(result.selection.anchor.paragraphId).isEqualTo(sides.leftId)
        assertThat(result.selection.anchor.charOffset).isEqualTo(LEFT_LENGTH - 8)
        assertThat(result.selection.focus.paragraphId).isEqualTo(sides.rightId)
        assertThat(result.selection.focus.charOffset).isEqualTo(12)
    }

    // =================================================================================
    // ④-e — affinity 승계·강제 leg (copy 명시 규율의 유일 예외)
    // =================================================================================

    /**
     * 좌측 arm(`cursor.copy(paragraphId = leftId)`, affinity 인자 없음)은 입력 [Cursor.affinity]
     * 를 그대로 승계한다 — leftPart 격자는 원 격자의 접두라 wrap 경계가 보존된다는 KDoc 근거를
     * 직접 잰다. Upstream 입력이 그대로 Upstream 으로 나오지 않으면 이 승계 주장이 깨진 것이다.
     */
    @Test
    fun `promote across a paragraph split carries the input affinity through unchanged on the left arm`() {
        val scenario = caseBScenario()
        val cursor = Cursor(
            paragraphId = scenario.originalParagraphId,
            charOffset = LEFT_LENGTH - 10,
            affinity = CursorAffinity.Upstream
        )
        val result = executeAddOverlay(scenario, cursor, Selection.collapsed(cursor))
        val sides = resolveSplitSides(result.document, scenario)

        assertThat(result.cursor.paragraphId).isEqualTo(sides.leftId)
        assertThat(result.cursor.charOffset).isEqualTo(LEFT_LENGTH - 10)
        assertThat(result.cursor.affinity).isEqualTo(CursorAffinity.Upstream)
    }

    /**
     * 우측 arm(격상 페이지 선두, offset 0)은 입력 affinity 와 무관하게 항상
     * [CursorAffinity.Downstream] 으로 강제된다 — 그 자리는 문단 시작이라 upstream(앞 문단
     * 끝) 의미가 성립하지 않는다는 KDoc 근거를, Upstream 입력을 줘 뒤집히는지로 직접 잰다.
     */
    @Test
    fun `promote across a paragraph split forces Downstream affinity on the right arm regardless of the input`() {
        val scenario = caseBScenario()
        val cursor = Cursor(
            paragraphId = scenario.originalParagraphId,
            charOffset = LEFT_LENGTH,
            affinity = CursorAffinity.Upstream
        )
        val result = executeAddOverlay(scenario, cursor, Selection.collapsed(cursor))
        val sides = resolveSplitSides(result.document, scenario)

        assertThat(result.cursor.paragraphId).isEqualTo(sides.rightId)
        assertThat(result.cursor.charOffset).isEqualTo(0)
        assertThat(result.cursor.affinity).isEqualTo(CursorAffinity.Downstream)
    }

    // =================================================================================
    // ④-d — LayoutEngine.promote 반환 표면(splitMappings) 직접 검증
    // =================================================================================

    /**
     * `EditorEngineImpl` 을 경유하지 않고 [LayoutEngineImpl.promote] 를 직접 호출해
     * `PromotionResult.splitMappings` 자체를 재는 leg — 위 ④-b/④-c 는 이 배관의 소비 결과
     * (cursor/selection 재매핑)만 관측하므로, 배관의 산출 표면 자체는 이 leg 이 유일하게 덮는다.
     * key 는 fixture literal([Scenario.originalParagraphId]) 로 직접 대조하고, value 는
     * split 이 좌/우 2개 [ParagraphId] 를 재발급한다는 계약([PromotionResult] KDoc)만 크기로
     * 확인한다 — 재발급 id 값 자체는 ④-b/④-c 가 이미 독립 오라클([resolveSplitSides])로 잰다.
     */
    @Test
    fun `promote returns splitMappings keyed by the original paragraph id with two reassigned ids`() {
        val scenario = caseBScenario()

        val result = newLayoutEngine().promote(
            document = scenario.document,
            ephemeralPageId = scenario.targetChildId,
            newOverlay = null
        )

        assertThat(result.splitMappings.keys).containsExactly(scenario.originalParagraphId)
        assertThat(result.splitMappings.getValue(scenario.originalParagraphId)).hasSize(2)
    }
}
