package com.starpiece.typen.domain.editor.integration

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.ILineBreaker
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.RegistryLineBreaker
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON
import com.starpiece.typen.domain.editor.MoveDirection
import com.starpiece.typen.domain.editor.MoveGranularity
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.fixtures.caretOf
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * `EditorEngineImpl` 의 커서 상하 이동(Up/Down) + 시각 라인 의미의 `LineStart`/`LineEnd` +
 * `PermanentPage` 흐름 횡단(Up/Down·Left/Right)을 실 [LayoutEngineImpl] 위에서 관통 검증한다.
 *
 * 공통 조립은 이 이슈의 §2.5 조립(`LayoutEngineImpl(MockTextMeasurement, RegistryLineBreaker,
 * LayoutCacheConfig.default())`, margins 0 이면 page-local = contentArea-local, W = 1,000
 * EMU/글자, lineHeight 50,000 EMU)의 케이스별 최소 변형이다.
 *
 * # T-V1 — AC1·P1
 *
 * 시각 라인 단위 Up/Down 이 wrap 경계 안에서 정확한 charOffset 과 caret 화면 좌표로 착지하는지,
 * `Line` 이외의 granularity 로 열린 Up/Down 은 `NoOp` 으로 강등되는지(P1) 검증한다.
 *
 * # T-V3 — AC3 (a)(b)(c)(d)(e)
 *
 * 문단 간격 경계 / 부모↔자식 EphemeralPage 경계 / `PermanentPage` 흐름 경계(Up·Down·Left·Right)
 * / 문서 최상단·최하단 clamp / 빈 문단 진입을 검증한다.
 *
 * # T-V6 — AC6 (도메인)
 *
 * bare `LineStart`/`LineEnd` 가 문단 시작/끝이 아니라 시각 라인의 시작/끝 caret 상한으로
 * 정정되었는지 검증한다.
 */
class EditorEngineImplRealLayoutEngineVerticalMoveIntegrationTest {

    private fun newEngine(breaker: ILineBreaker): EditorEngineImpl = EditorEngineImpl(
        layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = breaker,
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        ),
        pageTranslation = DefaultElementPageTranslation()
    )

    private fun rawEngine(breaker: ILineBreaker): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = breaker,
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    /** margins = 0 — page-local = contentArea-local (손계산 리터럴 단순화). */
    private fun zeroMarginSettings(
        heightEmu: Long = 400_000L,
        widthEmu: Long = 400_000L
    ): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = Emu(widthEmu), heightEmu = Emu(heightEmu)),
        margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
    )

    /** 길이 [length] 의 결정론적 텍스트 (A..Z 순환). */
    private fun charText(length: Int): String =
        (0 until length).joinToString("") { ('A' + it % 26).toString() }

    private fun paragraph(text: String, format: ParagraphFormat = ParagraphFormat()): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = format,
        runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
    )

    /**
     * "ABCDEFGHIJK"(11자) 를 4/4/3 3-line 으로 나눈 단일 문단 문서. 기본값은 단일 PermanentPage 다.
     *
     * [withTrailingPage] 가 `true` 면 빈 flow PermanentPage 를 두 번째 페이지로 덧붙인다 —
     * 후보 pageId 가 둘 이상이라야 caret 의 pageId 단언에 판별력이 생긴다(단일 페이지 문서에서는
     * 어떤 값이 나와도 유일한 pageId 와 우연히 일치한다).
     */
    private fun elevenCharThreeLineDocument(
        breaker: RegistryLineBreaker,
        heightEmu: Long = 400_000L,
        withTrailingPage: Boolean = false
    ): Pair<com.starpiece.typen.document.model.Document, Paragraph> {
        val para = LayoutEngineV2Fixtures.paragraph(text = "ABCDEFGHIJK")
        breaker.register(para, segmentedLineLayout(para, List(3) { 50_000L }, charSplits = listOf(4, 4, 3)))
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(heightEmu = heightEmu), paragraphs = listOf(para))
        val pages = if (withTrailingPage) {
            listOf(page, LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(heightEmu = heightEmu)))
        } else {
            listOf(page)
        }
        val document = LayoutEngineV2Fixtures.document(pages = pages)
        return document to para
    }

    private fun moveCursor(direction: MoveDirection, granularity: MoveGranularity = MoveGranularity.Line) =
        EditorCommand.MoveCursor(CursorTarget.Direction(direction = direction, granularity = granularity))

    // =================================================================================
    // T-V1 — AC1·P1 (Line 단위 Up/Down + granularity 게이트)
    // =================================================================================

    @Test
    fun `T-V1 - Up from a mid-document line moves to the previous visual line preserving column`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker, withTrailingPage = true)
        assertThat(document.pages.size).isEqualTo(2)
        val layoutEngine = rawEngine(breaker)
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, pageTranslation = DefaultElementPageTranslation())
        val cursor = Cursor(para.id, 5)

        val result = engine.execute(document, cursor, Selection.collapsed(cursor), moveCursor(MoveDirection.Up))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.cursor.charOffset).isEqualTo(1)
        val caret = layoutEngine.caretOf(result.document, result.cursor)!!
        assertThat(caret.rect.top).isEqualTo(Emu(0L))
        assertThat(caret.pageId).isEqualTo(document.pages[0].id)
    }

    @Test
    fun `T-V1 - Down from a mid-document line moves to the next visual line preserving column`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker, withTrailingPage = true)
        assertThat(document.pages.size).isEqualTo(2)
        val layoutEngine = rawEngine(breaker)
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, pageTranslation = DefaultElementPageTranslation())
        val cursor = Cursor(para.id, 5)

        val result = engine.execute(document, cursor, Selection.collapsed(cursor), moveCursor(MoveDirection.Down))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.cursor.charOffset).isEqualTo(9)
        val caret = layoutEngine.caretOf(result.document, result.cursor)!!
        assertThat(caret.rect.top).isEqualTo(Emu(100_000L))
        assertThat(caret.pageId).isEqualTo(document.pages[0].id)
    }

    @Test
    fun `T-V1 - Up with Paragraph granularity is a NoOp (only Line opens vertical movement)`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker)
        val engine = newEngine(breaker)
        val cursor = Cursor(para.id, 5)

        val result = engine.execute(
            document, cursor, Selection.collapsed(cursor),
            moveCursor(MoveDirection.Up, MoveGranularity.Paragraph)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.NoOp(MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON))
        assertThat(result.cursor).isEqualTo(cursor)
    }

    @Test
    fun `T-V1 - Down with Character granularity is a NoOp (only Line opens vertical movement)`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker)
        val engine = newEngine(breaker)
        val cursor = Cursor(para.id, 5)

        val result = engine.execute(
            document, cursor, Selection.collapsed(cursor),
            moveCursor(MoveDirection.Down, MoveGranularity.Character)
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.NoOp(MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON))
        assertThat(result.cursor).isEqualTo(cursor)
    }

    // =================================================================================
    // T-V3 (a) — 문단 간격 경계, Y 무관
    // =================================================================================

    @Test
    fun `T-V3 a - Down across a paragraph boundary with spacing lands at the same column`() {
        val breaker = RegistryLineBreaker()
        val p1 = LayoutEngineV2Fixtures.paragraph(text = charText(4))
        val p2 = paragraph(charText(5), format = ParagraphFormat(spaceBefore = Emu(20_000L)))
        breaker.register(p1, segmentedLineLayout(p1, listOf(50_000L)))
        breaker.register(p2, segmentedLineLayout(p2, listOf(50_000L)))
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(p1, p2))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val layoutEngine = rawEngine(breaker)
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, pageTranslation = DefaultElementPageTranslation())
        val cursor = Cursor(p1.id, 2)

        val result = engine.execute(document, cursor, Selection.collapsed(cursor), moveCursor(MoveDirection.Down))

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.cursor.paragraphId).isEqualTo(p2.id)
        assertThat(result.cursor.charOffset).isEqualTo(2)
        // p1 1 line(50,000) + p2.spaceBefore(20,000) = 70,000 — spaceBefore 가 실제로 레이아웃에
        // 반영되지 않으면(누락) 50,000 이 되어 이 단언이 RED 가 된다.
        val caret = layoutEngine.caretOf(result.document, result.cursor)!!
        assertThat(caret.rect.top).isEqualTo(Emu(70_000L))
    }

    // =================================================================================
    // T-V3 (b) — 부모 PermanentPage ↔ 자식 EphemeralPage 경계
    // =================================================================================

    @Test
    fun `T-V3 b - Down crosses into the child EphemeralPage and Up returns to the parent`() {
        val breaker = RegistryLineBreaker()
        val (unlaidDocument, para) = elevenCharThreeLineDocument(breaker, heightEmu = 120_000L)
        val layoutEngine = rawEngine(breaker)
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, pageTranslation = DefaultElementPageTranslation())
        val rawLayoutEngine = rawEngine(breaker)
        val laidOut = rawLayoutEngine.layoutDocument(unlaidDocument)
        val parent = laidOut.pages.first { it.id == unlaidDocument.pages[0].id } as PermanentPage
        require(parent.ephemeralPageIds.size == 1) {
            "fixture precondition: expected 1 ephemeral child, got ${parent.ephemeralPageIds.size}"
        }
        val child = laidOut.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        val cursor = Cursor(para.id, 5)

        val down = engine.execute(laidOut, cursor, Selection.collapsed(cursor), moveCursor(MoveDirection.Down))

        assertThat(down.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(down.cursor.charOffset).isEqualTo(9)
        assertThat(layoutEngine.caretOf(down.document, down.cursor)!!.pageId).isEqualTo(child.id)

        val up = engine.execute(down.document, down.cursor, Selection.collapsed(down.cursor), moveCursor(MoveDirection.Up))

        assertThat(up.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(up.cursor.charOffset).isEqualTo(5)
        assertThat(layoutEngine.caretOf(up.document, up.cursor)!!.pageId).isEqualTo(parent.id)
    }

    // =================================================================================
    // T-V3 (c) — PermanentPage 흐름 경계 (Up/Down·Left/Right) + 빈 flow 건너뛰기
    // =================================================================================

    @Test
    fun `T-V3 c - Down and Up cross a PermanentPage flow boundary`() {
        val breaker = RegistryLineBreaker()
        val p1 = LayoutEngineV2Fixtures.paragraph(text = charText(3))
        val p2 = LayoutEngineV2Fixtures.paragraph(text = charText(10))
        breaker.register(p1, segmentedLineLayout(p1, listOf(50_000L)))
        breaker.register(p2, segmentedLineLayout(p2, listOf(50_000L)))
        val page1 = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(p1))
        val page2 = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(p2))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page1, page2))
        val engine = newEngine(breaker)
        val cursor = Cursor(p1.id, 1)

        val down = engine.execute(document, cursor, Selection.collapsed(cursor), moveCursor(MoveDirection.Down))

        assertThat(down.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(down.cursor.paragraphId).isEqualTo(p2.id)
        // p1 offset 1 → x = 1,000 EMU(W=1,000/글자). goal X 1,000 을 p2(10 자, width 10,000) 에
        // 역매핑하면 offset 1 — goal X 역매핑이 무너지면 offset 0 등 다른 값이 나와 이 단언이 잡는다.
        assertThat(down.cursor.charOffset).isEqualTo(1)

        val up = engine.execute(down.document, down.cursor, Selection.collapsed(down.cursor), moveCursor(MoveDirection.Up))

        assertThat(up.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(up.cursor.paragraphId).isEqualTo(p1.id)
        assertThat(up.cursor.charOffset).isEqualTo(1)
    }

    @Test
    fun `T-V3 c - Right and Left round trip across a PermanentPage boundary`() {
        val p1 = paragraph(charText(10))
        val p2 = paragraph(charText(5))
        val page1 = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(p1))
        val page2 = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(p2))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page1, page2))
        val engine = newEngine(RegistryLineBreaker())
        val cursor = Cursor(p1.id, 10)

        val right = engine.execute(document, cursor, Selection.collapsed(cursor), moveCursor(MoveDirection.Right, MoveGranularity.Character))

        assertThat(right.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(right.cursor.paragraphId).isEqualTo(p2.id)
        assertThat(right.cursor.charOffset).isEqualTo(0)

        val left = engine.execute(right.document, right.cursor, Selection.collapsed(right.cursor), moveCursor(MoveDirection.Left, MoveGranularity.Character))

        assertThat(left.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(left.cursor.paragraphId).isEqualTo(p1.id)
        assertThat(left.cursor.charOffset).isEqualTo(10)
    }

    @Test
    fun `T-V3 c - Left and Right skip a PermanentPage with an empty flow`() {
        val p1 = paragraph(charText(4))
        val p3 = paragraph(charText(6))
        val page1 = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(p1))
        val page2 = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings()) // flow.paragraphs 빈 리스트
        val page3 = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(p3))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page1, page2, page3))
        val engine = newEngine(RegistryLineBreaker())
        val cursor = Cursor(p3.id, 0)

        val left = engine.execute(document, cursor, Selection.collapsed(cursor), moveCursor(MoveDirection.Left, MoveGranularity.Character))

        assertThat(left.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(left.cursor.paragraphId).isEqualTo(p1.id)
        assertThat(left.cursor.charOffset).isEqualTo(4)

        val right = engine.execute(left.document, left.cursor, Selection.collapsed(left.cursor), moveCursor(MoveDirection.Right, MoveGranularity.Character))

        assertThat(right.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(right.cursor.paragraphId).isEqualTo(p3.id)
        assertThat(right.cursor.charOffset).isEqualTo(0)
    }

    // =================================================================================
    // T-V3 (d) — 문서 최상단/최하단 clamp (goal X 보존 레그는 구현 후 이어 추가)
    // =================================================================================

    @Test
    fun `T-V3 d - Up at the top-most visual line clamps to the line start and preserves goal X for the next Down`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker)
        val engine = newEngine(breaker)
        val cursor = Cursor(para.id, 2)

        val up = engine.execute(document, cursor, Selection.collapsed(cursor), moveCursor(MoveDirection.Up))

        assertThat(up.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(up.cursor.charOffset).isEqualTo(0)
        assertThat(up.goalXInContent).isEqualTo(Emu(2_000L))

        // goal X 보존 레그 — clamp 로 얻은 goal X 를 다음 Down 에 그대로 넘기면 원래 열(2)로 복귀한다.
        val down = engine.execute(
            up.document, up.cursor, Selection.collapsed(up.cursor),
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Down, MoveGranularity.Line, up.goalXInContent))
        )
        assertThat(down.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(down.cursor.charOffset).isEqualTo(6)
    }

    @Test
    fun `T-V3 d - Down at the bottom-most visual line clamps to the line end and preserves goal X for the next Up`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker)
        val engine = newEngine(breaker)
        val cursor = Cursor(para.id, 9)

        val down = engine.execute(document, cursor, Selection.collapsed(cursor), moveCursor(MoveDirection.Down))

        assertThat(down.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(down.cursor.charOffset).isEqualTo(11)
        assertThat(down.goalXInContent).isEqualTo(Emu(1_000L))

        // goal X 보존 레그 — clamp 로 얻은 goal X 를 다음 Up 에 그대로 넘기면 원래 열(1)로 복귀한다.
        val up = engine.execute(
            down.document, down.cursor, Selection.collapsed(down.cursor),
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Up, MoveGranularity.Line, down.goalXInContent))
        )
        assertThat(up.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(up.cursor.charOffset).isEqualTo(5)
    }

    @Test
    fun `T-V3 d - Up already at offset 0 of the top-most line is idempotent Success (P18)`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker)
        val engine = newEngine(breaker)
        val cursor = Cursor(para.id, 0)

        val up = engine.execute(document, cursor, Selection.collapsed(cursor), moveCursor(MoveDirection.Up))

        // 커서 값이 이동 전후로 같아도(0 → 0) NoOp 이 아니라 Success 로 돌려 goal X 슬롯을
        // 유지한다 — clamp 성공을 커서 불변과 혼동해 NoOp 으로 강등하면 이 단언이 잡는다.
        assertThat(up.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(up.cursor.charOffset).isEqualTo(0)
        assertThat(up.goalXInContent).isEqualTo(Emu(0L))
    }

    @Test
    fun `T-V3 d - Down already at the terminal offset of the bottom-most line is idempotent Success (P18)`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker)
        val engine = newEngine(breaker)
        val cursor = Cursor(para.id, 11)

        val down = engine.execute(document, cursor, Selection.collapsed(cursor), moveCursor(MoveDirection.Down))

        // 커서 값이 이동 전후로 같아도(11 → 11) NoOp 이 아니라 Success 로 돌려 goal X 슬롯을
        // 유지한다.
        assertThat(down.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(down.cursor.charOffset).isEqualTo(11)
        assertThat(down.goalXInContent).isEqualTo(Emu(3_000L))
    }

    // =================================================================================
    // T-V3 (e) — 빈 문단 진입 (원래 열 복귀 레그는 구현 후 이어 추가)
    // =================================================================================

    @Test
    fun `T-V3 e - Down into an empty paragraph lands at offset 0 regardless of the goal column`() {
        val breaker = RegistryLineBreaker()
        val top = LayoutEngineV2Fixtures.paragraph(text = charText(4))
        val empty = LayoutEngineV2Fixtures.paragraph(text = "")
        val bottom = LayoutEngineV2Fixtures.paragraph(text = charText(4))
        breaker.register(top, segmentedLineLayout(top, listOf(50_000L)))
        breaker.register(empty, segmentedLineLayout(empty, listOf(50_000L), charSplits = listOf(0)))
        breaker.register(bottom, segmentedLineLayout(bottom, listOf(50_000L)))
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(top, empty, bottom))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = newEngine(breaker)
        val cursor = Cursor(top.id, 1)

        val down = engine.execute(document, cursor, Selection.collapsed(cursor), moveCursor(MoveDirection.Down))

        assertThat(down.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(down.cursor.paragraphId).isEqualTo(empty.id)
        assertThat(down.cursor.charOffset).isEqualTo(0)
        assertThat(down.goalXInContent).isEqualTo(Emu(1_000L))

        // 원래 열 복귀 — 빈 문단에서 보존된 goal X(1,000, 원 col 1)를 다음 Down 에 넘기면
        // 다음 non-empty 문단에서 같은 열로 복귀한다.
        val nextDown = engine.execute(
            down.document, down.cursor, Selection.collapsed(down.cursor),
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Down, MoveGranularity.Line, down.goalXInContent))
        )
        assertThat(nextDown.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(nextDown.cursor.paragraphId).isEqualTo(bottom.id)
        assertThat(nextDown.cursor.charOffset).isEqualTo(1)
    }

    // =================================================================================
    // T-V6 — AC6 (도메인) bare LineStart/LineEnd 는 시각 라인 경계 (R21 은 구현 후 이어 추가)
    // =================================================================================

    @Test
    fun `T-V6 - bare LineStart and LineEnd resolve to the visual line boundary caret offsets`() {
        val breaker = RegistryLineBreaker()
        val (document, para) = elevenCharThreeLineDocument(breaker)
        val layoutEngine = rawEngine(breaker)
        val engine = EditorEngineImpl(layoutEngine = layoutEngine, pageTranslation = DefaultElementPageTranslation())

        val lineStart = engine.execute(
            document, Cursor(para.id, 5), Selection.collapsed(Cursor(para.id, 5)),
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.LineStart, MoveGranularity.Line))
        )
        assertThat(lineStart.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(lineStart.cursor.charOffset).isEqualTo(4)

        val lineEnd = engine.execute(
            document, Cursor(para.id, 5), Selection.collapsed(Cursor(para.id, 5)),
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.LineEnd, MoveGranularity.Line))
        )
        assertThat(lineEnd.outcome).isEqualTo(ExecutionOutcome.Success)
        // I-EE8 — clamp 없이 line 1 의 endCharOffset(8) 그대로(구 7).
        assertThat(lineEnd.cursor.charOffset).isEqualTo(8)
        // 관통 — 그 커서가 실제로 **그 줄 끝**에 그려진다. 4/4/3 격자에서 line 1 의 top 은 line 0
        // 높이 50,000, X 는 line 1 의 4자 폭 4,000 이다(수기 리터럴).
        assertThat(lineEnd.cursor.affinity).isEqualTo(CursorAffinity.Upstream)
        val lineEndCaret = layoutEngine.caretOf(lineEnd.document, lineEnd.cursor)
        assertThat(lineEndCaret).isNotNull()
        assertThat(lineEndCaret!!.rect.top).isEqualTo(Emu(50_000L))
        assertThat(lineEndCaret.rect.left).isEqualTo(Emu(4_000L))
        // 대조 — 같은 offset 을 Downstream 으로 들고 있으면 다음 줄 첫머리에 그려진다.
        val downstreamAtSameOffset = Cursor(para.id, 8, CursorAffinity.Downstream)
        val downstreamCaret = layoutEngine.caretOf(lineEnd.document, downstreamAtSameOffset)
        assertThat(downstreamCaret).isNotNull()
        assertThat(downstreamCaret!!.rect.top).isEqualTo(Emu(100_000L))
        assertThat(downstreamCaret.rect.left).isEqualTo(Emu(0L))

        val lineEndTerminal = engine.execute(
            document, Cursor(para.id, 9), Selection.collapsed(Cursor(para.id, 9)),
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.LineEnd, MoveGranularity.Line))
        )
        assertThat(lineEndTerminal.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(lineEndTerminal.cursor.charOffset).isEqualTo(11)

        val lineStartBoundary = engine.execute(
            document, Cursor(para.id, 4), Selection.collapsed(Cursor(para.id, 4)),
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.LineStart, MoveGranularity.Line))
        )
        assertThat(lineStartBoundary.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(lineStartBoundary.cursor.charOffset).isEqualTo(4)

        // 경계 offset 4 는 affinity 로 소속 줄이 갈린다 — Upstream 은 line0(끝) 이라
        // LineStart 가 0, Downstream 은 line1(시작) 이라 LineStart 가 그대로 4(위 leg 와 동일).
        val upstreamCursor = Cursor(para.id, 4, CursorAffinity.Upstream)
        val lineStartFromUpstream = engine.execute(
            document, upstreamCursor, Selection.collapsed(upstreamCursor),
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.LineStart, MoveGranularity.Line))
        )
        assertThat(lineStartFromUpstream.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(lineStartFromUpstream.cursor.charOffset).isEqualTo(0)

        val downstreamCursor = Cursor(para.id, 4, CursorAffinity.Downstream)
        val lineStartFromDownstream = engine.execute(
            document, downstreamCursor, Selection.collapsed(downstreamCursor),
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.LineStart, MoveGranularity.Line))
        )
        assertThat(lineStartFromDownstream.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(lineStartFromDownstream.cursor.charOffset).isEqualTo(4)
    }

    /**
     * RL-3 — `ExtendSelection(Direction(Down, Line))` 이 `PermanentPage` 경계를
     * 넘을 때 `Success` 로 귀결하고 goal X 를 그대로 실어 나른다(ADR-0134). focus 는 실
     * [LayoutEngine.resolveVerticalNeighbor] 가 경계 너머에서 같은 열로 착지시킨 위치다.
     */
    @Test
    fun `RL-3 - ExtendSelection Down crosses a PermanentPage boundary carrying goal X across`() {
        val breaker = RegistryLineBreaker()
        val p1 = LayoutEngineV2Fixtures.paragraph(text = charText(4))
        val p2 = LayoutEngineV2Fixtures.paragraph(text = charText(5))
        breaker.register(p1, segmentedLineLayout(p1, listOf(50_000L)))
        breaker.register(p2, segmentedLineLayout(p2, listOf(50_000L)))
        val page1 = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(p1))
        val page2 = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(p2))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page1, page2))
        val engine = newEngine(breaker)
        val cursor = Cursor(p1.id, 2)

        val result = engine.execute(
            document, cursor, Selection.collapsed(cursor),
            EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Down, MoveGranularity.Line))
        )

        assertThat(result.outcome).isEqualTo(ExecutionOutcome.Success)
        assertThat(result.selection.anchor).isEqualTo(cursor)
        assertThat(result.selection.focus.paragraphId).isEqualTo(p2.id)
        assertThat(result.selection.focus.charOffset).isEqualTo(2)
        assertThat(result.goalXInContent).isEqualTo(Emu(2_000L))
    }
}
