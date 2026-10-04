package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DOCUNOTE-301 수정 가드 — HOME 툴바의 선택 범위 서식 표시와 토글 (ADR-0187).
 *
 * 실 `EditorScreenHost` · 실 [EditorViewModel] · 실 편집 엔진을 [PageNavigationGuardHarness] 로
 * 조립하고, 선택은 dispatch(`MoveCursor` + `ExtendSelection` — Home · Shift+방향키와 같은 명령)로,
 * 조작은 HOME 탭 실노드 클릭으로 한다. 판정은 문서의 **문자 위치별 서식**과 툴바 실노드의 의미
 * 속성이며, 기대값은 사람이 적은 리터럴이다 — 표시값을 테스트가 주입하지 않는다.
 *
 * | 다리 | 확인하는 것 |
 * |---|---|
 * | G1 · C1 | 서식이 섞인 범위에서 굵게 → 굵게만 바뀌고 크기 · 색 · 기울임 보존 |
 * | G2 · C2 | 역방향으로 고른 균일 굵게 범위에서 굵게 → 해제 |
 * | G7 | 굵게가 섞인 범위에서 굵게 → 범위 전체 켬 |
 * | G3 · C3 | 역방향 선택의 글자 크기 표시 = 범위 값 |
 * | G4 | 크기가 섞인 범위 → 크기 칸 빈 칸 (C3 이 같은 조회의 판별력을 보증) |
 * | G5 · C5 | 색이 섞인 범위 → 인라인 색 선택 표시 없음 · 트리거 "여러 색" |
 * | G8 · C8 | 색이 섞인 범위 → 사용자 지정 편집이 범위 첫 글자 색에서 시작 |
 * | G6 · C6 | 커서만 둔 토글의 대기 서식이 다른 위치로 옮겨 가도 누른 필드만 실림 |
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class SelectionRangeFormattingGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val red = 0xFFD32F2F.toInt()
    private val black = 0xFF000000.toInt()

    // ---------------------------------------------------------------------------------------------
    // 조립 · 조작 helper
    // ---------------------------------------------------------------------------------------------

    private fun documentOf(vararg runs: Pair<String, TextFormat>): Document {
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = runs.map { (text, format) -> Run(id = RunId.generate(), text = text, format = format) }
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    private fun host(document: Document): EditorViewModel {
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        return PageNavigationGuardHarness.resolveEditorViewModel(store)
    }

    private fun EditorViewModel.move(direction: MoveDirection, resumesEditing: Boolean = false) =
        dispatch(EditorCommand.MoveCursor(CursorTarget.Direction(direction, MoveGranularity.Character), resumesEditing))

    private fun EditorViewModel.extend(direction: MoveDirection) =
        dispatch(EditorCommand.ExtendSelection(CursorTarget.Direction(direction, MoveGranularity.Character)))

    /** 정방향 선택 [from] → [to] (from < to) — 문단 처음에서 [from] 만큼 이동한 뒤 오른쪽으로 확장. */
    private fun EditorViewModel.selectForward(from: Int, to: Int) {
        move(MoveDirection.ParagraphStart)
        repeat(from) { move(MoveDirection.Right) }
        repeat(to - from) { extend(MoveDirection.Right) }
        assertSelection(anchor = from, focus = to)
    }

    /** 역방향 선택 문단 끝 [from] → [to] (from > to) — 문단 끝에서 왼쪽으로 확장. */
    private fun EditorViewModel.selectBackwardFromParagraphEnd(from: Int, to: Int) {
        move(MoveDirection.ParagraphEnd)
        repeat(from - to) { extend(MoveDirection.Left) }
        assertSelection(anchor = from, focus = to)
    }

    /** 커서만 [offset] 에 둔다 (선택 없음). */
    private fun EditorViewModel.placeCaret(offset: Int) {
        move(MoveDirection.ParagraphStart)
        repeat(offset) { move(MoveDirection.Right) }
        assertSelection(anchor = offset, focus = offset)
    }

    /** 사전조건 — 선택이 의도와 다르게 서서 가드가 결함과 무관한 이유로 실패하는 것을 막는다. */
    private fun EditorViewModel.assertSelection(anchor: Int, focus: Int) {
        composeTestRule.waitForIdle()
        val selection = selection.value
        assertWithMessage("사전조건 — selection anchor").that(selection.anchor.charOffset).isEqualTo(anchor)
        assertWithMessage("사전조건 — selection focus").that(selection.focus.charOffset).isEqualTo(focus)
    }

    private fun clickBold() {
        composeTestRule.onNodeWithContentDescription("굵게").performClick()
        composeTestRule.waitForIdle()
    }

    /** 문단의 문자 [index] 를 덮는(길이 > 0) Run 의 서식 — 병합 여부와 무관한 판정. */
    private fun EditorViewModel.formatAt(index: Int): TextFormat {
        val paragraph = (document.value.pages.first() as PermanentPage).flow.paragraphs.first()
        var start = 0
        for (run in paragraph.runs) {
            val end = start + run.text.length
            if (run.text.isNotEmpty() && index in start until end) return run.format
            start = end
        }
        error("문자 $index 를 덮는 Run 이 없다 — 문단 텍스트 '${paragraph.runs.joinToString("") { it.text }}'")
    }

    private fun EditorViewModel.paragraphText(): String =
        (document.value.pages.first() as PermanentPage).flow.paragraphs.first().runs.joinToString("") { it.text }

    private fun fontSizeTextNodeCount(): Int =
        composeTestRule.onAllNodes(hasText(" pt", substring = true)).fetchSemanticsNodes().size

    private fun selectedSwatchCount(tag: String): Int =
        composeTestRule.onAllNodes(hasTestTag(tag) and isSelected()).fetchSemanticsNodes().size

    private fun textColorTriggerStateDescription(): String? =
        composeTestRule.onNodeWithTag("paletteTrigger-textColor").fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.StateDescription)

    private fun openCustomColorEditorHex(): String? {
        composeTestRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-custom").performClick()
        composeTestRule.waitForIdle()
        return composeTestRule.onNodeWithTag("palettePicker-hex").fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text
    }

    private val mixedFormatRuns = arrayOf(
        "가나" to TextFormat(fontSize = 24, color = 0xFFD32F2F.toInt(), italic = true),
        "다라" to TextFormat(fontSize = 40, color = 0xFF000000.toInt())
    )

    // ---------------------------------------------------------------------------------------------
    // 토글 — 누른 필드 하나만 바꾸고 다른 서식은 보존 (ADR-0187 2항)
    // ---------------------------------------------------------------------------------------------

    @Test
    fun `G1 bold over a range with mixed formats keeps size color and italic`() {
        val vm = host(documentOf(*mixedFormatRuns))
        vm.selectForward(0, 4)

        clickBold()

        assertWithMessage("문자 0 — 굵게만 더해지고 12pt · 빨강 · 기울임 보존")
            .that(vm.formatAt(0)).isEqualTo(TextFormat(fontSize = 24, color = red, italic = true, bold = true))
        assertWithMessage("문자 1").that(vm.formatAt(1))
            .isEqualTo(TextFormat(fontSize = 24, color = red, italic = true, bold = true))
        assertWithMessage("문자 2 — 굵게만 더해지고 20pt · 검정 보존")
            .that(vm.formatAt(2)).isEqualTo(TextFormat(fontSize = 40, color = black, bold = true))
        assertWithMessage("문자 3").that(vm.formatAt(3)).isEqualTo(TextFormat(fontSize = 40, color = black, bold = true))
    }

    @Test
    fun `C1 bold over a single run range applies bold to that run only`() {
        val vm = host(documentOf(*mixedFormatRuns))
        vm.selectForward(2, 4)

        clickBold()

        assertWithMessage("문자 0 — 범위 밖 무변경").that(vm.formatAt(0))
            .isEqualTo(TextFormat(fontSize = 24, color = red, italic = true))
        assertWithMessage("문자 2").that(vm.formatAt(2)).isEqualTo(TextFormat(fontSize = 40, color = black, bold = true))
        assertWithMessage("문자 3").that(vm.formatAt(3)).isEqualTo(TextFormat(fontSize = 40, color = black, bold = true))
    }

    // ---------------------------------------------------------------------------------------------
    // 토글 — 선택 방향과 무관한 범위 표시, 누르면 표시의 반대 (ADR-0187 1 · 2항)
    // ---------------------------------------------------------------------------------------------

    private val plainThenBoldRuns = arrayOf(
        "평문" to TextFormat(fontSize = 24),
        "굵게" to TextFormat(fontSize = 24, bold = true)
    )

    @Test
    fun `G2 bold over a backward uniformly bold range turns bold off`() {
        val vm = host(documentOf(*plainThenBoldRuns))
        vm.selectBackwardFromParagraphEnd(4, 2)

        clickBold()

        assertWithMessage("문자 2 — 균일 굵게 범위는 켜짐으로 보이고 누르면 해제").that(vm.formatAt(2).bold).isFalse()
        assertWithMessage("문자 3").that(vm.formatAt(3).bold).isFalse()
        assertWithMessage("텍스트 불변").that(vm.paragraphText()).isEqualTo("평문굵게")
    }

    @Test
    fun `C2 bold over a forward uniformly bold range turns bold off`() {
        val vm = host(documentOf(*plainThenBoldRuns))
        vm.selectForward(2, 4)

        clickBold()

        assertWithMessage("문자 2").that(vm.formatAt(2).bold).isFalse()
        assertWithMessage("문자 3").that(vm.formatAt(3).bold).isFalse()
    }

    @Test
    fun `G7 bold over a range mixing bold and plain turns bold on for the whole range`() {
        val vm = host(documentOf(*plainThenBoldRuns))
        vm.selectForward(0, 4)

        clickBold()

        for (index in 0..3) {
            assertWithMessage("문자 $index — 섞인 범위는 꺼짐으로 보이고 누르면 전체 켬")
                .that(vm.formatAt(index)).isEqualTo(TextFormat(fontSize = 24, bold = true))
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 글자 크기 표시 — 범위 값, 섞이면 빈 칸 (ADR-0187 1 · 4항)
    // ---------------------------------------------------------------------------------------------

    private val smallThenLargeRuns = arrayOf(
        "평문" to TextFormat(fontSize = 24),
        "크게" to TextFormat(fontSize = 40)
    )

    @Test
    fun `G3 backward selection shows the size of the selected text`() {
        val vm = host(documentOf(*smallThenLargeRuns))
        vm.selectBackwardFromParagraphEnd(4, 2)

        assertWithMessage("역방향으로 고른 '크게'(20pt) — 선택 앞 '평문'(12pt)이 아니라 범위 값")
            .that(composeTestRule.onAllNodes(hasText("20 pt")).fetchSemanticsNodes()).hasSize(1)
    }

    @Test
    fun `C3 forward selection shows the size of the selected text`() {
        val vm = host(documentOf(*smallThenLargeRuns))
        vm.selectForward(2, 4)

        assertWithMessage("' pt' 를 담은 크기 칸 노드는 정확히 1개").that(fontSizeTextNodeCount()).isEqualTo(1)
        assertWithMessage("그 값은 20 pt")
            .that(composeTestRule.onAllNodes(hasText("20 pt")).fetchSemanticsNodes()).hasSize(1)
    }

    @Test
    fun `G4 a range with mixed sizes leaves the size field blank`() {
        val vm = host(documentOf(*smallThenLargeRuns))
        vm.selectForward(0, 4)

        assertWithMessage("12pt · 20pt 가 섞인 범위 — 크기 칸 빈 칸").that(fontSizeTextNodeCount()).isEqualTo(0)
    }

    // ---------------------------------------------------------------------------------------------
    // 글자 색 표시 — 섞이면 정해진 색 없음, 편집 시작값은 범위 첫 글자 색 (ADR-0187 5항)
    // ---------------------------------------------------------------------------------------------

    private val redThenBlackRuns = arrayOf(
        "빨강" to TextFormat(fontSize = 24, color = 0xFFD32F2F.toInt()),
        "검정" to TextFormat(fontSize = 24, color = 0xFF000000.toInt())
    )

    private val redOnlyRun = arrayOf("빨강" to TextFormat(fontSize = 24, color = 0xFFD32F2F.toInt()))

    @Test
    fun `G5 a range with mixed colors selects no inline color and marks the trigger as several colors`() {
        val vm = host(documentOf(*redThenBlackRuns))
        vm.selectForward(0, 4)

        assertWithMessage("빨강 프리셋 선택 표시 없음").that(selectedSwatchCount("colorButton-FFD32F2F")).isEqualTo(0)
        assertWithMessage("검정 프리셋 선택 표시 없음").that(selectedSwatchCount("colorButton-FF000000")).isEqualTo(0)
        assertWithMessage("트리거 상태 설명").that(textColorTriggerStateDescription()).isEqualTo("여러 색")
    }

    @Test
    fun `C5 a uniformly red range selects the red preset`() {
        val vm = host(documentOf(*redOnlyRun))
        vm.selectForward(0, 2)

        assertWithMessage("빨강 프리셋 선택 표시").that(selectedSwatchCount("colorButton-FFD32F2F")).isEqualTo(1)
        assertWithMessage("트리거 상태 설명 없음").that(textColorTriggerStateDescription()).isNull()
    }

    @Test
    fun `G8 a range with mixed colors starts the custom color editor from its first character's color`() {
        val vm = host(documentOf(*redThenBlackRuns))
        vm.selectForward(0, 4)

        assertWithMessage("사용자 지정 편집 시작 HEX — 범위 첫 글자 '빨' 의 색")
            .that(openCustomColorEditorHex()).isEqualTo("D32F2F")
    }

    @Test
    fun `C8 a uniformly red range starts the custom color editor from red`() {
        val vm = host(documentOf(*redOnlyRun))
        vm.selectForward(0, 2)

        assertWithMessage("사용자 지정 편집 시작 HEX").that(openCustomColorEditorHex()).isEqualTo("D32F2F")
    }

    // ---------------------------------------------------------------------------------------------
    // 커서만 둔 토글의 대기 서식 — 누른 필드만 실림 (ADR-0187 2항)
    // ---------------------------------------------------------------------------------------------

    @Test
    fun `G6 a caret toggle carried to another position applies only the toggled field`() {
        val vm = host(documentOf(*mixedFormatRuns))
        vm.placeCaret(1)

        clickBold()
        // 세션이 꺼진 동안의 문서 tap 과 같은 갈래 — 대기 서식을 보존한 채 커서만 옮긴다(ADR-0118).
        vm.move(MoveDirection.ParagraphEnd, resumesEditing = true)
        vm.dispatch(EditorCommand.InsertText("x"))
        composeTestRule.waitForIdle()

        assertWithMessage("사전조건 — 문단 끝에 x 삽입").that(vm.paragraphText()).isEqualTo("가나다라x")
        assertWithMessage("x = 새 위치의 서식(20pt · 검정) + 굵게만 — 이전 위치의 12pt · 빨강이 아님")
            .that(vm.formatAt(4)).isEqualTo(TextFormat(fontSize = 40, color = black, bold = true))
    }

    @Test
    fun `C6 a caret toggle consumed in place applies bold over the local format`() {
        val vm = host(documentOf(*mixedFormatRuns))
        vm.placeCaret(1)

        clickBold()
        vm.dispatch(EditorCommand.InsertText("x"))
        composeTestRule.waitForIdle()

        assertWithMessage("사전조건 — '가' 뒤에 x 삽입").that(vm.paragraphText()).isEqualTo("가x나다라")
        assertWithMessage("x = 그 자리 서식(12pt · 빨강 · 기울임) + 굵게")
            .that(vm.formatAt(1)).isEqualTo(TextFormat(fontSize = 24, color = red, italic = true, bold = true))
    }
}
