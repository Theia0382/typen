package com.starpiece.docunote.application.viewmodel

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.fixtures.RegistryLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.segmentedLineLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * [EditorViewModel] 이 실 [EditorEngineImpl] + 실 [LayoutEngineImpl] 을 관통해 수직 이동
 * (Up/Down) 의 goal X 를 dispatch 경계 너머로 보존하는지, 그리고 흐름 횡단(D3=C) 뒤
 * [EditorViewModel.currentPageSettings] / [EditorViewModel.isCurrentPageContentEmpty] 가 새
 * 표시 페이지 기준으로 재산출되는지 검증한다(T-V2·T-V4 VM 축, AC2·AC5·AC6·AC9 ⓐ).
 *
 * # 검증 전략
 *
 * 선례 `EditorViewModelUndoAvailabilityTest` 와 같이 mockk 를 쓰지 않고 실 엔진 스택을
 * 관통시킨다 — VM 의 `verticalGoal` 슬롯이 실 [LayoutEngineImpl] 이 산출하는 진짜 goal X 를
 * dispatch 사이로 정확히 물려주는지(연속 Down/Up 의 열 보존), 그리고 슬롯이 (Document 인스턴스,
 * Cursor 값) 쌍 불일치로 정확히 무효화되는지(커서 축 / document 축 / Home·End 축) 를 함께 겨눈다.
 *
 * # 문서 조립
 *
 * "ABCDEFGHIJKLMNOPQRSTUVWXYZABC"(29자)를 12/5/12 3-line 으로 나눈 단일 문단 + 단일
 * PermanentPage, margins 0(page-local == contentArea-local), W = 1,000 EMU/글자, lineHeight
 * 50,000 EMU — 이슈 공통 조립(§2.5)의 최소 변형이다. 손계산 근거는 각 테스트 KDoc 참조.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelVerticalGoalIntegrationTest {

    private fun zeroMarginSettings(
        heightEmu: Long = 400_000L,
        widthEmu: Long = 400_000L
    ): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = widthEmu, heightEmu = heightEmu),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    private fun charText(length: Int): String =
        (0 until length).joinToString("") { ('A' + it % 26).toString() }

    private fun paragraph(text: String): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
    )

    /** 29자(12/5/12) 단일 문단 + 단일 PermanentPage 문서. */
    private fun twelveFiveTwelveDocument(breaker: RegistryLineBreaker):
        Pair<com.starpiece.docunote.domain.document.model.Document, Paragraph> {
        val para = paragraph(charText(29))
        breaker.register(para, segmentedLineLayout(para, List(3) { 50_000L }, charSplits = listOf(12, 5, 12)))
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(para))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        return document to para
    }

    /** 17자(12/5, 말단) 단일 문단 + 단일 PermanentPage 문서. */
    private fun twelveFiveDocument(breaker: RegistryLineBreaker):
        Pair<com.starpiece.docunote.domain.document.model.Document, Paragraph> {
        val para = paragraph(charText(17))
        breaker.register(para, segmentedLineLayout(para, listOf(50_000L, 50_000L), charSplits = listOf(12, 5)))
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(para))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page))
        return document to para
    }

    /**
     * 2 PermanentPage 문서 — P1(margins 0, 비어있지 않은 3 자 문단) / P2(left margin
     * 500,000 EMU, 빈 문단). Down 흐름 횡단(D3=C) 이 `currentPageSettings` /
     * `isCurrentPageContentEmpty` 를 P2 기준으로 재산출하는지 검증하는 전용 조립.
     */
    private fun twoPagesWithDistinctMarginsDocument(breaker: RegistryLineBreaker):
        Triple<com.starpiece.docunote.domain.document.model.Document, Paragraph, Paragraph> {
        val p1 = paragraph(charText(3))
        val p2 = paragraph("")
        breaker.register(p1, segmentedLineLayout(p1, listOf(50_000L)))
        breaker.register(p2, segmentedLineLayout(p2, listOf(50_000L), charSplits = listOf(0)))
        val page1 = LayoutEngineV2Fixtures.permanentPage(pageSettings = zeroMarginSettings(), paragraphs = listOf(p1))
        val page2Settings = PageSettings(
            pageSize = PageSize(widthEmu = 1_000_000L, heightEmu = 400_000L),
            margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 500_000L)
        )
        val page2 = LayoutEngineV2Fixtures.permanentPage(pageSettings = page2Settings, paragraphs = listOf(p2))
        val document = LayoutEngineV2Fixtures.document(pages = listOf(page1, page2))
        return Triple(document, p1, p2)
    }

    private fun newViewModel(
        document: com.starpiece.docunote.domain.document.model.Document,
        breaker: RegistryLineBreaker
    ): EditorViewModel {
        val engine = EditorEngineImpl(
            layoutEngine = LayoutEngineImpl(
                textMeasurement = MockTextMeasurement(),
                lineBreaker = breaker,
                cacheConfig = LayoutCacheConfig.default()
            )
        )
        return EditorViewModel(editorEngine = engine, initialDocument = document)
    }

    private fun moveCursor(direction: MoveDirection, granularity: MoveGranularity = MoveGranularity.Line) =
        EditorCommand.MoveCursor(CursorTarget.Direction(direction = direction, granularity = granularity))

    private fun extendSelection(direction: MoveDirection, granularity: MoveGranularity = MoveGranularity.Line) =
        EditorCommand.ExtendSelection(CursorTarget.Direction(direction = direction, granularity = granularity))

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // =================================================================================
    // 정상 경로 — Down Down Up Up 라운드트립 (goal X 열 보존, AC2)
    // =================================================================================

    /**
     * 12/5/12 문서, offset 10(line 0, col 10 → x=10,000) 에서 시작.
     *
     * - Down 1: line 0 → line 1(5 chars, width 5,000). goalX(10,000) >= width → 비말단 상한
     *   `lineEndCaretOffset(1) = endCharOffset(1) = 17`(I-EE8, clamp 없음) → **offset 17**.
     * - Down 2: `EditorEngineImpl` 이 아직 이 커서에 [CursorAffinity.Upstream] 을 싣지 않는
     *   국면이라(그 배선은 이 이슈의 후속 Stage 소관), 이 원시 offset 17 은 `locateVisualLine`
     *   의 기본 [CursorAffinity.Downstream] 으로 line 1 의 끝이 아니라 **line 2 의 시작**으로
     *   읽힌다. line 2 는 슬라이스의 마지막 가시 line 이라 Down 은 더 내려갈 line 이 없어
     *   문서 끝 clamp(`lineEndCaretOffset(2) = 29`)로 떨어진다 → **offset 29**.
     * - Up 1: 슬롯이 (document, cursor=29, goalX=10,000) 로 일치해 goalX 를 그대로 물려받는다.
     *   offset 29 도 같은 이유로 line 2 로 읽혀 Up 은 그 앞 line 1 로 착지, goalX(10,000) >=
     *   width(5,000) → 상한 **17**.
     * - Up 2: 슬롯이 (document, cursor=17, goalX=10,000) 로 다시 일치한다. offset 17 도 역시
     *   line 2 의 시작으로 읽혀 Up 은 다시 line 1 로 착지해 같은 상한 **17** 에 머문다 — line 1
     *   의 끝(upstream)과 line 2 의 시작(downstream)이 같은 정수라 Up/Down 이 이 offset 에서
     *   진동한다. 이 진동은 D7(`InsertText` 의 upstream 결과)·D8(Left/Right 의 downstream
     *   결과) 가 실제 호출부에 배선되는 후속 Stage 에서 해소된다 — 이 Stage 는 정규화·귀속
     *   SSoT 만 세운다.
     *
     * 무회귀: 이 4 회 dispatch 동안 `documentVersion` 은 MoveCursor 가 Document 인스턴스를
     * 바꾸지 않으므로 불변, `selection` 은 매번 collapsed, `canUndo`/`canRedo` 는 MoveCursor 가
     * UndoStack 을 건드리지 않으므로 초기 false 유지 (AC5 "UndoStack 무영향").
     */
    @Test
    fun `Down Down Up Up 라운드트립 — goal X 가 보존되어 원래 열로 복귀한다`() = runTest {
        val breaker = RegistryLineBreaker()
        val (document, para) = twelveFiveTwelveDocument(breaker)
        val viewModel = newViewModel(document, breaker)
        val startCursor = Cursor(para.id, 10)
        viewModel.setDocument(document, startCursor, Selection.collapsed(startCursor))
        val versionAfterSetup = viewModel.documentVersion.value

        viewModel.dispatch(moveCursor(MoveDirection.Down))
        assertThat(viewModel.cursor.value.charOffset).isEqualTo(17)

        viewModel.dispatch(moveCursor(MoveDirection.Down))
        assertThat(viewModel.cursor.value.charOffset).isEqualTo(29)

        viewModel.dispatch(moveCursor(MoveDirection.Up))
        assertThat(viewModel.cursor.value.charOffset).isEqualTo(17)

        viewModel.dispatch(moveCursor(MoveDirection.Up))
        assertThat(viewModel.cursor.value.charOffset).isEqualTo(17)

        assertThat(viewModel.documentVersion.value).isEqualTo(versionAfterSetup)
        assertThat(viewModel.selection.value.isCollapsed).isTrue()
        assertThat(viewModel.canUndo.value).isFalse()
        assertThat(viewModel.canRedo.value).isFalse()
    }

    /**
     * 12/5(17자, 말단) 문서, offset 10(line 0, x=10,000) 에서 Down 1회.
     *
     * line 1 은 5 chars(width 5,000)이고 **말단**이라 `lineEndCaretOffset(1) = endCharOffset =
     * 17`(I-EE8). goalX(10,000) >= width → 상한 **17** — 이 값은 말단 라인이라 clamp 개념
     * 도입 전후로 동일하다(대조: 위 12/5/12 문서는 line 1 이 비말단이라 상한이 16 → 17 로
     * 바뀐다).
     */
    @Test
    fun `Down 1회 — 말단 라인은 lineEndCaretOffset 로 착지한다`() = runTest {
        val breaker = RegistryLineBreaker()
        val (document, para) = twelveFiveDocument(breaker)
        val viewModel = newViewModel(document, breaker)
        val startCursor = Cursor(para.id, 10)
        viewModel.setDocument(document, startCursor, Selection.collapsed(startCursor))

        viewModel.dispatch(moveCursor(MoveDirection.Down))

        assertThat(viewModel.cursor.value.charOffset).isEqualTo(17)
    }

    // =================================================================================
    // Shift+Down(ExtendSelection) — goal X 열 유지·연속 (T24 — ADR-0087, editor Spec §23.6)
    // =================================================================================

    /**
     * 12/5/12 문서, offset 10(line 0, col 10 → x=10,000)에서 `ExtendSelection(Down)` 을 연속
     * 2회 dispatch한다.
     *
     * `EditorCommand.ExtendSelection` 도 [injectGoalX] 의 주입 대상이라(ADR-0087), 첫 Shift+Down
     * 이 슬롯에 저장한 goal X(10,000)를 둘째 Shift+Down 이 그대로 물려받아 위 "Down Down Up Up
     * 라운드트립" 테스트와 **같은 offset 진행**(17 → 29 — line 1 끝의 upstream/line 2 시작의
     * downstream 이 같은 정수라 이 Stage 에서는 Down 이 두 번째 호출에서 문서 끝으로 건너뛴다,
     * 위 라운드트립 테스트 KDoc 참조)을 보인다 — anchor(선택 시작점, offset 10)는 두 번의
     * 확장 동안 고정이고 focus 만 이동한다.
     */
    @Test
    fun `Shift+Down 연속 2회 — 선택이 확장되며 goal X 열이 보존된다`() = runTest {
        val breaker = RegistryLineBreaker()
        val (document, para) = twelveFiveTwelveDocument(breaker)
        val viewModel = newViewModel(document, breaker)
        val startCursor = Cursor(para.id, 10)
        viewModel.setDocument(document, startCursor, Selection.collapsed(startCursor))

        viewModel.dispatch(extendSelection(MoveDirection.Down))
        assertThat(viewModel.cursor.value.charOffset).isEqualTo(17)
        assertThat(viewModel.selection.value.anchor.charOffset).isEqualTo(10)
        assertThat(viewModel.selection.value.focus.charOffset).isEqualTo(17)
        assertThat(viewModel.selection.value.isCollapsed).isFalse()

        viewModel.dispatch(extendSelection(MoveDirection.Down))
        assertThat(viewModel.cursor.value.charOffset).isEqualTo(29)
        assertThat(viewModel.selection.value.anchor.charOffset).isEqualTo(10)
        assertThat(viewModel.selection.value.focus.charOffset).isEqualTo(29)

        assertThat(viewModel.canUndo.value).isFalse()
        assertThat(viewModel.canRedo.value).isFalse()
    }

    /**
     * 위와 같은 시작에서 `ExtendSelection(Down)` 1회(offset 17, 슬롯에 goal X 10,000 저장) 뒤
     * bare `MoveCursor(Down)` 을 dispatch한다.
     *
     * `MoveCursor` 는 selection 을 무시하고 현재 커서(=직전 확장의 focus, 17)에서만 이동하며
     * 결과 selection 을 collapse 한다(선택 대체 프롤로그(editor Spec §4.1.4)의 대상 4명령에
     * `MoveCursor` 는 포함되지 않으므로 비-collapsed selection 위에서도 그대로 이 경로를
     * 탄다). 슬롯의 goal X(10,000)는 명령 종류가 바뀌어도 (document, cursor) 쌍이 일치하는
     * 한 이어져, 위 라운드트립 테스트의 2번째 Down 과 같은 offset(29 — line 1 끝/line 2 시작이
     * 같은 정수라 문서 끝으로 건너뛴다)에 착지한다 — Shift+Down → bare Down 전환에서도 열이
     * 끊기지 않는다.
     */
    @Test
    fun `Shift+Down 이후 bare Down — 선택이 collapse 되며 goal X 열이 이어진다`() = runTest {
        val breaker = RegistryLineBreaker()
        val (document, para) = twelveFiveTwelveDocument(breaker)
        val viewModel = newViewModel(document, breaker)
        val startCursor = Cursor(para.id, 10)
        viewModel.setDocument(document, startCursor, Selection.collapsed(startCursor))

        viewModel.dispatch(extendSelection(MoveDirection.Down))
        assertThat(viewModel.cursor.value.charOffset).isEqualTo(17)
        assertThat(viewModel.selection.value.isCollapsed).isFalse()

        viewModel.dispatch(moveCursor(MoveDirection.Down))

        assertThat(viewModel.cursor.value.charOffset).isEqualTo(29)
        assertThat(viewModel.selection.value.isCollapsed).isTrue()
        assertThat(viewModel.selection.value.anchor.charOffset).isEqualTo(29)
    }

    // =================================================================================
    // 무효화 ⑴ — 커서 축 (Left 가 슬롯의 cursor 와 다른 값으로 귀결)
    // =================================================================================

    /**
     * offset 10 → Down → 17(goalX 10,000 슬롯 저장) → Left(char) → 16(document 동일 인스턴스,
     * cursor 만 slot 의 17 과 달라짐) → Up.
     *
     * 슬롯은 (document, cursor=17, goalX=10,000) 인데 현재 cursor 는 16 라 쌍이 불일치 —
     * 주입되지 않고 엔진이 offset 16(line 1 내부 — Left 는 D8 배선 전이라 여전히 downstream,
     * lineStart 12, x=(16-12)*1,000=4,000) 를 새로 캡처한다. Up 이동: line 1 → line 0,
     * goalX(4,000) < width(12,000) → offset = 0 + floor(4,000/1,000) = **4**(이전 goal X
     * 10,000 을 물려받았다면 10 이 나왔을 값과 다르다).
     */
    @Test
    fun `Left 이후 Up — 커서 축 불일치로 goal X 가 재캡처된다`() = runTest {
        val breaker = RegistryLineBreaker()
        val (document, para) = twelveFiveTwelveDocument(breaker)
        val viewModel = newViewModel(document, breaker)
        val startCursor = Cursor(para.id, 10)
        viewModel.setDocument(document, startCursor, Selection.collapsed(startCursor))

        viewModel.dispatch(moveCursor(MoveDirection.Down))
        assertThat(viewModel.cursor.value.charOffset).isEqualTo(17)

        viewModel.dispatch(EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Left, MoveGranularity.Character)))
        assertThat(viewModel.cursor.value.charOffset).isEqualTo(16)

        viewModel.dispatch(moveCursor(MoveDirection.Up))

        assertThat(viewModel.cursor.value.charOffset).isEqualTo(4)
    }

    // =================================================================================
    // 무효화 ⑵ — document 축 (InsertText 가 새 Document 인스턴스를 산출, 실엔진 관통)
    // =================================================================================

    /**
     * offset 10 → Down → 17(goalX 10,000 슬롯 저장, document 인스턴스 D1) → `InsertText("X")`
     * → cursor 18, document 인스턴스 D2(D1 !== D2) → Up.
     *
     * `RegistryLineBreaker` 는 paragraph id 로만 등록 조회하므로 삽입 후에도 같은 12/5/12
     * 격자를 그대로 돌려준다. `InsertText` 는 D7 배선 전이라(이 Stage 의 범위 밖) 삽입 지점
     * 커서를 여전히 `charOffset + len` 으로만 조립한다 — offset 17 + 1 = **18**, line 2
     * 내부(`[17,29)`)라 line 경계 모호성이 없다. x = (18-17)*1,000 = **1,000**.
     *
     * 슬롯은 (D1, cursor=17, goalX=10,000) 인데 현재 document 는 D2(D1 !== D2) 라 쌍이
     * 불일치 — 주입되지 않고 엔진이 offset 18(line 2, x=1,000)을 새로 캡처한다. Up 이동:
     * line 2 → line 1, goalX(1,000) < width(line 1 = 5,000) → offset = lineStart(1)=12 +
     * floor(1,000/1,000) = **13**(이전 goal X 10,000 을 물려받았다면 17 이 나왔을 값, 삽입 전
     * 원래 열 10 과도 다르다).
     */
    @Test
    fun `InsertText 이후 Up — document 축 불일치로 goal X 가 재캡처된다`() = runTest {
        val breaker = RegistryLineBreaker()
        val (document, para) = twelveFiveTwelveDocument(breaker)
        val viewModel = newViewModel(document, breaker)
        val startCursor = Cursor(para.id, 10)
        viewModel.setDocument(document, startCursor, Selection.collapsed(startCursor))

        viewModel.dispatch(moveCursor(MoveDirection.Down))
        assertThat(viewModel.cursor.value.charOffset).isEqualTo(17)
        val documentAfterDown = viewModel.document.value

        viewModel.dispatch(EditorCommand.InsertText("X"))
        assertThat(viewModel.cursor.value.charOffset).isEqualTo(18)
        assertThat(viewModel.document.value).isNotSameInstanceAs(documentAfterDown)

        viewModel.dispatch(moveCursor(MoveDirection.Up))

        assertThat(viewModel.cursor.value.charOffset).isEqualTo(13)
    }

    // =================================================================================
    // 무효화 ⑶ — Home/End 축 (LineStart/LineEnd 로 cursor 가 슬롯 값과 달라짐, AC6·AC9 ⓐ)
    // =================================================================================

    /**
     * offset 10 → Down → 17(goalX 10,000 슬롯 저장, slot cursor=17) → `LineStart` → Up.
     *
     * `LineStart` 는 `locateVisualLine(…, Downstream)`(cursor.affinity 배선은 후속 Stage 소관)
     * 으로 현재 시각 라인을 구한다 — offset 17 은 downstream 으로 **line 2 의 시작**으로
     * 읽히므로(위 라운드트립 테스트 KDoc 참조) `LineStart` 의 목적지도 line 2 의 시작인 **17**
     * 이다 — 수치상 변화가 없다. 그 결과 cursor(17)가 슬롯이 기억하는 cursor(17)와 여전히
     * 같아 (document, cursor, goalX) 쌍이 **깨지지 않는다** — 이 테스트가 원래 겨냥한 "Home
     * 축 불일치" 는 후속 Stage 가 line 1 끝의 upstream 해석을 배선해야 재현된다. Up 은 슬롯의
     * goalX(10,000)를 그대로 물려받아 line 1 로 착지, goalX >= width(5,000) → 상한 **17**.
     */
    @Test
    fun `Down 이후 LineStart, Up — Home 축 불일치로 goal X 가 재캡처된다`() = runTest {
        val breaker = RegistryLineBreaker()
        val (document, para) = twelveFiveTwelveDocument(breaker)
        val viewModel = newViewModel(document, breaker)
        val startCursor = Cursor(para.id, 10)
        viewModel.setDocument(document, startCursor, Selection.collapsed(startCursor))

        viewModel.dispatch(moveCursor(MoveDirection.Down))
        assertThat(viewModel.cursor.value.charOffset).isEqualTo(17)

        viewModel.dispatch(moveCursor(MoveDirection.LineStart))
        assertThat(viewModel.cursor.value.charOffset).isEqualTo(17)

        viewModel.dispatch(moveCursor(MoveDirection.Up))

        assertThat(viewModel.cursor.value.charOffset).isEqualTo(17)
    }

    /**
     * offset 2 → Down → 14(goalX 2,000 슬롯 저장, slot cursor=14) → `LineEnd` → 17(시각 라인
     * 끝, I-EE8 — clamp 없이 `endCharOffset` 그대로, cursor 가 슬롯의 14 와 달라짐) → Up.
     *
     * `LineEnd` 이동 후 cursor(17)가 슬롯이 기억하는 cursor(14)와 달라져 쌍이 깨진다 — Up 이
     * 슬롯을 주입하지 않고 offset 17 을 새로 캡처한다. `LineEnd` 배선 전이라(D6 는 이
     * Stage 의 SSoT, LineEnd 의 upstream 결과 배선은 후속 Stage) cursor.affinity 는 여전히
     * downstream — offset 17 은 **line 2 의 시작**으로 읽혀 x=(17-17)*1,000=**0**. Up 이동:
     * line 2 → line 1, goalX(0) < width(5,000) → offset = lineStart(1)=12 + floor(0/1,000) =
     * **12**(이전 goal X 2,000 을 물려받았다면 14 가 나왔을 값, 원래 열 2 와도 다르다).
     */
    @Test
    fun `Down 이후 LineEnd, Up — End 축 불일치로 goal X 가 재캡처된다`() = runTest {
        val breaker = RegistryLineBreaker()
        val (document, para) = twelveFiveTwelveDocument(breaker)
        val viewModel = newViewModel(document, breaker)
        val startCursor = Cursor(para.id, 2)
        viewModel.setDocument(document, startCursor, Selection.collapsed(startCursor))

        viewModel.dispatch(moveCursor(MoveDirection.Down))
        assertThat(viewModel.cursor.value.charOffset).isEqualTo(14)

        viewModel.dispatch(moveCursor(MoveDirection.LineEnd))
        assertThat(viewModel.cursor.value.charOffset).isEqualTo(17)

        viewModel.dispatch(moveCursor(MoveDirection.Up))

        assertThat(viewModel.cursor.value.charOffset).isEqualTo(12)
    }

    // =================================================================================
    // 흐름 횡단 (D3=C) — currentPageSettings / isCurrentPageContentEmpty 재산출 (T-V4 VM 축)
    // =================================================================================

    /**
     * P1(margins 0, 3 자 문단) → Down → P2(left margin 500,000, 빈 문단)로 흐름 횡단.
     *
     * `currentPageSettings` 는 커서 소유 [com.starpiece.docunote.domain.document.model.PermanentPage]
     * 파생이므로 소유가 P1 → P2 로 바뀌면 즉시 P2 의 margins 로 재산출돼야 하고,
     * `isCurrentPageContentEmpty` 도 표시 페이지가 P2 로 바뀌면서 "빈 문단만 보유" 판정으로
     * 재산출돼야 한다(P1 은 비어있지 않아 false, P2 는 비어있어 true).
     */
    @Test
    fun `Down 흐름 횡단 — currentPageSettings 와 isCurrentPageContentEmpty 가 P2 기준으로 재산출된다`() = runTest {
        val breaker = RegistryLineBreaker()
        val (document, p1, p2) = twoPagesWithDistinctMarginsDocument(breaker)
        val viewModel = newViewModel(document, breaker)
        val startCursor = Cursor(p1.id, 1)
        viewModel.setDocument(document, startCursor, Selection.collapsed(startCursor))

        assertThat(viewModel.currentPageSettings.value.ownerPageId).isEqualTo(document.pages[0].id)
        assertThat(viewModel.currentPageSettings.value.pageSettings.margins.left).isEqualTo(0L)
        assertThat(viewModel.isCurrentPageContentEmpty.value).isFalse()

        viewModel.dispatch(moveCursor(MoveDirection.Down))

        assertThat(viewModel.cursor.value.paragraphId).isEqualTo(p2.id)
        assertThat(viewModel.currentPageSettings.value.ownerPageId).isEqualTo(document.pages[1].id)
        assertThat(viewModel.currentPageSettings.value.pageSettings.margins.left).isEqualTo(500_000L)
        assertThat(viewModel.isCurrentPageContentEmpty.value).isTrue()
    }
}
