package com.starpiece.docunote.domain.editor.integration

import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorPolicy
import com.starpiece.docunote.domain.editor.DefaultUndoStack
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.TextFormatPatch
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Collapsed-selection 서식 토글의 end-to-end 통합 테스트.
 *
 * # 책임
 *
 * 본 통합 테스트는 EditorEngineImpl 레벨에서 overrideFormat 을 활용한 collapsed-selection
 * 서식 토글의 전체 흐름을 검증합니다.
 *
 * ViewModel 의 pendingFormat 관리는 `EditorViewModelTest` (T-V1 ~ T-V10) 가 cover 하므로,
 * 본 테스트는 EditorEngine 의 pure domain logic 에 집중합니다:
 *
 * 1. collapsed ApplyTextFormat → NoOp (EditorEngine 은 collapsed format 을 처리하지 않음)
 * 2. InsertText(overrideFormat=...) → 삽입된 텍스트가 overrideFormat 서식 적용
 * 3. MoveCursor 후 InsertText → overrideFormat 없이 기존 format 사용 (ViewModel pending 해제 시뮬레이션)
 * 4. 빈 paragraph 에서의 동작
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` import 0 — Application Layer (ViewModel) 통합은 별도의
 * `EditorViewModelTest` 가 cover 합니다.
 *
 * @see EditorEngineImpl
 * @see TextFormatPatch
 * @see EditorCommand.InsertText.overrideFormat
 */
class CollapsedFormatPendingIntegrationTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var undoStack: DefaultUndoStack
    private lateinit var editorEngine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        undoStack = DefaultUndoStack()
        editorEngine = EditorEngineImpl(
            layoutEngine = stubLayoutEngine,
            undoStack = undoStack,
            cursorPolicy = CursorPolicy.default()
        )
    }

    // =================================================================================
    // T-E2E-1: 기본 흐름 — collapsed cursor 에서 Bold overrideFormat → 텍스트 입력
    // =================================================================================

    /**
     * T-E2E-1: collapsed cursor 에서 InsertText(overrideFormat=Bold) → 입력된 텍스트가 Bold.
     *
     * # 시나리오
     *
     * 1. "Hello" paragraph + cursor at offset 5.
     * 2. ApplyTextFormat(bold=true) dispatch → NoOp (collapsed selection).
     * 3. InsertText("X", overrideFormat=TextFormat(bold=true)) dispatch.
     * 4. 결과 paragraph 에서 "X" 가 bold=true 인 Run 으로 삽입되었는지 검증.
     *
     * # 검증
     *
     * - outcome == Success
     * - 삽입된 Run 의 format.bold == true
     * - 기존 "Hello" Run 의 format.bold == false (변경 없음)
     */
    @Test
    fun `T-E2E-1 — collapsed cursor + overrideFormat Bold — 입력 텍스트 Bold 적용`() {
        // Arrange
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        // Step 1: collapsed ApplyTextFormat → EditorEngine 은 NoOp 반환
        val formatResult = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )
        assertTrue(
            "Collapsed ApplyTextFormat must be NoOp",
            formatResult.outcome is ExecutionOutcome.NoOp
        )
        assertSame(
            "Document must be unchanged on collapsed ApplyTextFormat",
            builder.document,
            formatResult.document
        )

        // Step 2: InsertText with overrideFormat (ViewModel 이 consumePendingFormat 으로 생성)
        val overrideFormat = TextFormat(bold = true)
        val insertResult = editorEngine.execute(
            document = formatResult.document,
            cursor = formatResult.cursor,
            selection = formatResult.selection,
            command = EditorCommand.InsertText("X", overrideFormat = overrideFormat)
        )

        // Assert — outcome Success
        assertEquals(ExecutionOutcome.Success, insertResult.outcome)

        // Assert — 삽입된 텍스트가 Bold 서식으로 새 Run 에 존재
        val updatedParagraph = insertResult.document
            .findOwningPermanentPage(builder.paragraphIds[0])
            ?.first?.flow?.paragraphs?.first { it.id == builder.paragraphIds[0] }!!

        // "Hello" + "X" 가 다른 format 이므로 최소 2 Run 이어야 함
        assertTrue(
            "Must have at least 2 runs (original + overrideFormat insert)",
            updatedParagraph.runs.size >= 2
        )

        // "Hello" 부분은 bold=false 유지
        val helloText = updatedParagraph.runs.first().text
        assertEquals("Hello", helloText)
        assertFalse("Original 'Hello' run must remain non-bold", updatedParagraph.runs.first().format.bold)

        // "X" 부분은 bold=true
        val xRun = updatedParagraph.runs.find { it.text == "X" }
        assertNotNull("A run containing 'X' must exist", xRun)
        assertTrue("Inserted 'X' run must be bold", xRun!!.format.bold)

        // cursor 가 1 만큼 전진
        assertEquals(6, insertResult.cursor.charOffset)
    }

    // =================================================================================
    // T-E2E-2: 연속 서식 — Bold + Italic overrideFormat → 텍스트 입력
    // =================================================================================

    /**
     * T-E2E-2: collapsed 에서 Bold+Italic overrideFormat → 텍스트 입력 → Bold+Italic 적용.
     *
     * ViewModel 의 mergePendingFormat 이 Bold + Italic 을 누적한 뒤 consumePendingFormat 으로
     * TextFormat(bold=true, italic=true) 를 생성하는 시나리오의 EditorEngine 동작 검증.
     */
    @Test
    fun `T-E2E-2 — collapsed cursor + overrideFormat Bold+Italic — 입력 텍스트 Bold+Italic 적용`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)

        // overrideFormat: Bold + Italic (ViewModel mergePendingFormat 결과물)
        val overrideFormat = TextFormat(bold = true, italic = true)

        val result = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.InsertText("AB", overrideFormat = overrideFormat)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)

        val updatedParagraph = result.document
            .findOwningPermanentPage(builder.paragraphIds[0])
            ?.first?.flow?.paragraphs?.first { it.id == builder.paragraphIds[0] }!!

        // "AB" Run 은 bold=true + italic=true
        val abRun = updatedParagraph.runs.find { it.text == "AB" }
        assertNotNull("A run containing 'AB' must exist", abRun)
        assertTrue("'AB' run must be bold", abRun!!.format.bold)
        assertTrue("'AB' run must be italic", abRun.format.italic)

        // cursor 전진 확인
        assertEquals(7, result.cursor.charOffset)
    }

    // =================================================================================
    // T-E2E-3: 서식 해제 — Bold Run 안에서 non-bold overrideFormat → Regular 텍스트
    // =================================================================================

    /**
     * T-E2E-3: Bold Run 안 collapsed cursor 에서 Bold 해제 (overrideFormat: bold=false)
     * → 텍스트 입력 → Regular.
     *
     * # 시나리오
     *
     * 1. "Hello" (bold=true) paragraph.
     * 2. cursor at offset 3 (Run 중간).
     * 3. InsertText("Y", overrideFormat=TextFormat(bold=false)) dispatch.
     * 4. 결과: "Hel" (bold) + "Y" (regular) + "lo" (bold) 3 Run 구조.
     */
    @Test
    fun `T-E2E-3 — Bold Run 안에서 non-bold overrideFormat — Regular 텍스트 삽입`() {
        val boldFormat = TextFormat(bold = true)
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(
            runs = listOf("Hello" to boldFormat)
        )
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 3)

        // overrideFormat: bold=false (Regular)
        val overrideFormat = TextFormat(bold = false)

        val result = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.InsertText("Y", overrideFormat = overrideFormat)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)

        val updatedParagraph = result.document
            .findOwningPermanentPage(builder.paragraphIds[0])
            ?.first?.flow?.paragraphs?.first { it.id == builder.paragraphIds[0] }!!

        // 3 Run: "Hel" (bold) + "Y" (regular) + "lo" (bold)
        assertEquals(
            "Must have 3 runs after override format insertion into bold run",
            3,
            updatedParagraph.runs.size
        )

        // 첫 Run: "Hel" bold
        assertEquals("Hel", updatedParagraph.runs[0].text)
        assertTrue("First run 'Hel' must be bold", updatedParagraph.runs[0].format.bold)

        // 두 번째 Run: "Y" regular (bold=false)
        assertEquals("Y", updatedParagraph.runs[1].text)
        assertFalse("Inserted 'Y' run must NOT be bold", updatedParagraph.runs[1].format.bold)

        // 세 번째 Run: "lo" bold
        assertEquals("lo", updatedParagraph.runs[2].text)
        assertTrue("Third run 'lo' must be bold", updatedParagraph.runs[2].format.bold)

        // cursor 전진
        assertEquals(4, result.cursor.charOffset)
    }

    // =================================================================================
    // T-E2E-4: 토글 후 커서 이동 → pending 해제 시뮬레이션 → Regular 입력
    // =================================================================================

    /**
     * T-E2E-4: collapsed Bold 토글 → 커서 이동 → pending 해제 → 텍스트 입력 → Regular.
     *
     * ViewModel 에서 커서 이동 시 pendingFormat null 해제 후 다음 InsertText 에
     * overrideFormat 없이 dispatch 하는 시나리오의 EditorEngine 동작 검증.
     *
     * # 시나리오 (EditorEngine 레벨)
     *
     * 1. "Hello" paragraph + cursor at offset 5.
     * 2. MoveCursor (Right) → cursor at offset 5 (stub — 본 시나리오에서는 resolveCaretPosition
     *    stub 이 필요하므로 singleParagraph 시나리오에서 cursor 이동은 EditorEngine 결과로 수행).
     * 3. InsertText("Z", overrideFormat=null) dispatch → 기존 format 사용.
     * 4. 결과: "HelloZ" 가 동일 Run 에 속함 (기존 format 보존).
     */
    @Test
    fun `T-E2E-4 — cursor 이동 후 overrideFormat 없이 InsertText — 기존 format 사용`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)

        // overrideFormat 없이 InsertText → 기존 Run format (default TextFormat) 사용
        val result = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.InsertText("Z")
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)

        val updatedParagraph = result.document
            .findOwningPermanentPage(builder.paragraphIds[0])
            ?.first?.flow?.paragraphs?.first { it.id == builder.paragraphIds[0] }!!

        // "HelloZ" 가 단일 Run — format 동일 시 merge
        assertEquals(1, updatedParagraph.runs.size)
        assertEquals("HelloZ", updatedParagraph.runs[0].text)
        assertFalse("Run must remain non-bold (default format)", updatedParagraph.runs[0].format.bold)

        assertEquals(6, result.cursor.charOffset)
    }

    // =================================================================================
    // T-E2E-5: overrideFormat InsertText 결과가 정상 직렬화/역직렬화 가능
    // =================================================================================

    /**
     * T-E2E-5: InsertText(overrideFormat) 로 삽입된 Run 이 정상적인 Document 구조.
     *
     * 직렬화/역직렬화는 별도 모듈 테스트 영역이므로, 본 테스트는 overrideFormat 삽입 후
     * Document 구조의 정합성 (Run.text / Run.format 이 기대와 일치) 만 검증합니다.
     *
     * # 검증
     *
     * - 삽입 후 모든 Run 의 text 연결 == 전체 paragraph text
     * - 각 Run 의 format 이 명시적으로 설정됨 (default 아님)
     * - Document 의 page / paragraph / run 구조가 유효
     */
    @Test
    fun `T-E2E-5 — overrideFormat InsertText 후 Document 구조 정합성`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)

        val overrideFormat = TextFormat(bold = true, underline = true)
        val result = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.InsertText("World", overrideFormat = overrideFormat)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)

        // Document 구조 검증
        val pages = result.document.pages.filterIsInstance<PermanentPage>()
        assertEquals(1, pages.size)
        assertEquals(1, pages[0].flow.paragraphs.size)

        val paragraph = pages[0].flow.paragraphs[0]

        // 모든 Run 의 text 연결 == "HelloWorld"
        val fullText = paragraph.runs.joinToString("") { it.text }
        assertEquals("HelloWorld", fullText)

        // "World" Run 은 bold=true, underline=true
        val worldRun = paragraph.runs.find { it.text == "World" }
        assertNotNull("Run containing 'World' must exist", worldRun)
        assertTrue("'World' must be bold", worldRun!!.format.bold)
        assertTrue("'World' must be underlined", worldRun.format.underline)

        // "Hello" Run 은 default format (bold=false, underline=false)
        val helloRun = paragraph.runs.find { it.text == "Hello" }
        assertNotNull("Run containing 'Hello' must exist", helloRun)
        assertFalse("'Hello' must NOT be bold", helloRun!!.format.bold)
        assertFalse("'Hello' must NOT be underlined", helloRun.format.underline)
    }

    // =================================================================================
    // T-E2E-6: 빈 paragraph 에서 서식 토글 + 입력
    // =================================================================================

    /**
     * T-E2E-6: 빈 paragraph 에서 overrideFormat InsertText.
     *
     * # 시나리오
     *
     * 1. 빈 paragraph (runs 비어 있음) + cursor at offset 0.
     * 2. InsertText("A", overrideFormat=TextFormat(italic=true)) dispatch.
     * 3. 결과: 단일 Run "A" (italic=true).
     */
    @Test
    fun `T-E2E-6 — 빈 paragraph + overrideFormat — 새 Run 생성`() {
        val builder = EditorEngineFixtures.emptyParagraphDocument()
        val cursor = Cursor(
            paragraphId = builder.paragraphIds.first(),
            charOffset = 0
        )

        val overrideFormat = TextFormat(italic = true)
        val result = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.InsertText("A", overrideFormat = overrideFormat)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)

        val paragraph = result.document
            .findOwningPermanentPage(builder.paragraphIds[0])
            ?.first?.flow?.paragraphs?.first { it.id == builder.paragraphIds[0] }!!

        assertEquals(1, paragraph.runs.size)
        assertEquals("A", paragraph.runs[0].text)
        assertTrue("Inserted 'A' must be italic", paragraph.runs[0].format.italic)

        assertEquals(1, result.cursor.charOffset)
    }

    /**
     * T-E2E-6 보강: 빈 paragraph 에서 collapsed ApplyTextFormat → NoOp 확인.
     *
     * 빈 paragraph 에서도 collapsed ApplyTextFormat 은 NoOp 이어야 합니다
     * (EditorEngine 은 selection range 가 없으면 format 적용 불가).
     */
    @Test
    fun `T-E2E-6 보강 — 빈 paragraph collapsed ApplyTextFormat — NoOp`() {
        val builder = EditorEngineFixtures.emptyParagraphDocument()
        val cursor = Cursor(
            paragraphId = builder.paragraphIds.first(),
            charOffset = 0
        )

        val result = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )

        assertTrue(
            "Collapsed ApplyTextFormat on empty paragraph must be NoOp",
            result.outcome is ExecutionOutcome.NoOp
        )
        assertSame(builder.document, result.document)
    }

    // =================================================================================
    // 보강: overrideFormat merge 동작 — 인접 Run format 동일 시 병합
    // =================================================================================

    /**
     * overrideFormat 이 기존 Run.format 과 동일하면 Run 이 merge 되어야 합니다.
     *
     * # 시나리오
     *
     * 1. "Hello" (bold=true) paragraph.
     * 2. cursor at offset 5 (Run 끝).
     * 3. InsertText("X", overrideFormat=TextFormat(bold=true)) dispatch.
     * 4. 결과: "HelloX" (bold=true) 단일 Run (인접 same-format merge).
     */
    @Test
    fun `overrideFormat 이 기존 Run format 과 동일 — 인접 Run 병합`() {
        val boldFormat = TextFormat(bold = true)
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(
            runs = listOf("Hello" to boldFormat)
        )
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)

        val result = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.InsertText("X", overrideFormat = boldFormat)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)

        val paragraph = result.document
            .findOwningPermanentPage(builder.paragraphIds[0])
            ?.first?.flow?.paragraphs?.first { it.id == builder.paragraphIds[0] }!!

        // same format → merge → 단일 Run
        assertEquals(
            "Same-format override insertion must merge into single run",
            1,
            paragraph.runs.size
        )
        assertEquals("HelloX", paragraph.runs[0].text)
        assertTrue(paragraph.runs[0].format.bold)
    }

    // =================================================================================
    // 보강: overrideFormat + line break 포함 텍스트 (분리 지점 carrier 승계)
    // =================================================================================

    /**
     * overrideFormat + line break 포함 텍스트 — override 는 삽입 시작점에만 적용되고, break 이후
     * segment 의 서식은 분리 지점의 문자 서식 carrier 승계가 결정한다.
     *
     * # 시나리오
     *
     * 1. "Hello" paragraph + cursor at offset 5.
     * 2. InsertText("AB\nCD", overrideFormat=TextFormat(bold=true)) dispatch.
     * 3. "AB" 는 override 로 bold. break 의 분리 지점(직전 Run = "AB")이 bold 이므로 carrier 도
     *    bold 로 시드되어 "CD" 가 그 carrier 에 착지 — "CD" 도 bold.
     * 4. paragraph 분할 발생: paragraph 1 = "HelloAB", paragraph 2 = "CD".
     *
     * @see com.starpiece.docunote.domain.document.model.Run
     * @see <a href="/Docs/Decisions/ADR-0041-빈문단문자서식carrier불변식">ADR-0041</a>
     */
    @Test
    fun `overrideFormat + line break — override 는 첫 segment 에 적용되고 break 는 그 서식을 carrier 로 승계한다`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)

        // resolveCaretPosition stub 설정 (paragraph break 후 cursor relocation 용)
        stubLayoutEngine.stubCaretPosition = CaretPosition(
            pageId = builder.permanentPageIds.first(),
            rect = RectEMU(left = 0, top = 0, right = 100, bottom = 200),
            baselineOffsetEmu = 100
        )

        val overrideFormat = TextFormat(bold = true)
        val result = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.InsertText("AB\nCD", overrideFormat = overrideFormat)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)

        // paragraph 분할 확인 — 2 개 paragraph
        val ownerPage = result.document.pages
            .filterIsInstance<PermanentPage>()
            .first()
        assertEquals(
            "Line break must split into 2 paragraphs",
            2,
            ownerPage.flow.paragraphs.size
        )

        // paragraph 1: "Hello" (default) + "AB" (bold)
        val para1 = ownerPage.flow.paragraphs[0]
        val para1Text = para1.runs.joinToString("") { it.text }
        assertEquals("HelloAB", para1Text)

        // "AB" Run 은 bold
        val abRun = para1.runs.find { it.text.contains("AB") }
        assertNotNull("Run containing 'AB' must exist in paragraph 1", abRun)
        assertTrue("'AB' must be bold (overrideFormat applied to first segment)", abRun!!.format.bold)

        // paragraph 2: "CD" — carrier 승계로 bold (분리 지점의 직전 Run "AB" 가 bold).
        val para2 = ownerPage.flow.paragraphs[1]
        val para2Text = para2.runs.joinToString("") { it.text }
        assertEquals("CD", para2Text)
        assertTrue(
            "'CD' must be bold (break carrier inherits the split point's active format)",
            para2.runs.first().format.bold
        )
    }

    // =================================================================================
    // 보강: Run 경계에서의 overrideFormat 삽입
    // =================================================================================

    /**
     * 다중 Run paragraph 에서 Run 경계 (offset=5) 에 overrideFormat 삽입.
     *
     * # 시나리오
     *
     * 1. Run1: "Hello" (default), Run2: "World" (italic=true).
     * 2. cursor at offset 5 (Run1 끝 = Run2 시작 경계).
     * 3. InsertText("X", overrideFormat=TextFormat(bold=true)) dispatch.
     * 4. 결과: "Hello" (default) + "X" (bold) + "World" (italic).
     */
    @Test
    fun `다중 Run 경계에서 overrideFormat 삽입`() {
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(
            runs = listOf(
                "Hello" to TextFormat(),
                "World" to TextFormat(italic = true)
            )
        )
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)

        val overrideFormat = TextFormat(bold = true)
        val result = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.InsertText("X", overrideFormat = overrideFormat)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)

        val paragraph = result.document
            .findOwningPermanentPage(builder.paragraphIds[0])
            ?.first?.flow?.paragraphs?.first { it.id == builder.paragraphIds[0] }!!

        // 3 Run: "Hello" (default) + "X" (bold) + "World" (italic)
        assertEquals(3, paragraph.runs.size)

        val run0 = paragraph.runs[0]
        val run1 = paragraph.runs[1]
        val run2 = paragraph.runs[2]

        assertEquals("Hello", run0.text)
        assertFalse(run0.format.bold)
        assertFalse(run0.format.italic)

        assertEquals("X", run1.text)
        assertTrue(run1.format.bold)

        assertEquals("World", run2.text)
        assertTrue(run2.format.italic)
        assertFalse(run2.format.bold)
    }
}
