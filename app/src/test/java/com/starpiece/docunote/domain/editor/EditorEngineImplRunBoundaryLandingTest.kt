package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.findRunAtOffset
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.document.plainText
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.RecordingLogger
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 단위 테스트 — Run 경계 착지 SSoT 수렴(editor Spec §20.2 F · editor Spec §20.6) 이후의
 * `InsertText`(overrideFormat 없는 Case 2B) 착지를 리터럴로 단정한다.
 *
 * # 검증 영역
 *
 * - **T38** — 2 Run 경계에서 override 없는 삽입은 직전(bold) Run 에 착지한다.
 * - **T39** — IME `Replace`(Backspace + 재입력) 연쇄에서도 착지 Run 이 유지된다.
 * - **T40** — [com.starpiece.docunote.domain.document.findRunIndexAtOffset] 과
 *   `ParagraphRunEdits.insert` 착지의 등가 — 도달 가능 fixture 7종. 경계 정책 자체의 판별력은
 *   T38·T39·T41 이 소유하며, 본 테스트는 두 지점이 같은 함수 위에 서 있는지의 수렴
 *   배선을 가드한다.
 * - **T62(계측 로그)** — 착지 서식 계측 로그 1행(삽입 텍스트 원문 미포함).
 * - **T64** — 도달 불가 형상(`[A, carrier, B]` — 편집으로 만들 수 없고 구버전/외부
 *   로드 문서만 가질 수 있는 형상)의 수용 거동 봉인.
 */
class EditorEngineImplRunBoundaryLandingTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    // =================================================================================
    // T38
    // =================================================================================

    @Test
    fun `T38 - override 없는 삽입은 2 Run 경계에서 직전 Run 에 착지한다`() {
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("ab" to TextFormat(bold = true), "cd" to TextFormat())
        )
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 2)

        val result = engine.execute(builder.document, cursor, Selection.collapsed(cursor), EditorCommand.InsertText("X"))

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val paragraph = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs.single()
        assertEquals("run count must stay 2 (append into the preceding run)", 2, paragraph.runs.size)
        val insertedRun = paragraph.runs.first { "X" in it.text }
        assertTrue("boundary insertion must land in the preceding (bold) run, not the following plain run", insertedRun.format.bold)
        assertEquals("abX", insertedRun.text)
    }

    // =================================================================================
    // T39
    // =================================================================================

    @Test
    fun `T39 - IME Backspace 재입력 연쇄(자모-음절 Replace 흉내)에서도 착지 Run 이 유지된다`() {
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("가" to TextFormat(bold = true), "나" to TextFormat())
        )
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 1)

        val afterFirst = engine.execute(builder.document, cursor, Selection.collapsed(cursor), EditorCommand.InsertText("ㄱ"))
        assertEquals(ExecutionOutcome.Success, afterFirst.outcome)
        val afterBackspace = engine.execute(afterFirst.document, afterFirst.cursor, afterFirst.selection, EditorCommand.DeleteBackward)
        assertEquals(ExecutionOutcome.Success, afterBackspace.outcome)
        val afterSecond = engine.execute(afterBackspace.document, afterBackspace.cursor, afterBackspace.selection, EditorCommand.InsertText("가"))
        assertEquals(ExecutionOutcome.Success, afterSecond.outcome)

        val paragraph = afterSecond.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs.single()
        assertEquals("가가나", paragraph.plainText())
        assertEquals("no carrier(zero-length Run) may remain", 0, paragraph.runs.count { it.text.isEmpty() })
        val landingRun = paragraph.findRunAtOffset(afterSecond.cursor.charOffset)!!
        assertTrue("re-typed syllable must land in the bold run, not the following plain run", landingRun.format.bold)
        assertEquals("가가", landingRun.text)
    }

    // =================================================================================
    // T40 — SSoT 등가 오라클(도달 가능 fixture 7종)
    // =================================================================================

    /**
     * `original.findRunAtOffset(offset)` (삽입 전) 과 `result.findRunAtOffset(offset+1)`
     * (삽입 후, 첫 삽입 문자 바로 다음 위치) 이 같은 Run(id 보존)을 가리키는지 + `plainText`
     * 삽입 정합을 단정한다.
     */
    private fun verifySsotLandingEquivalence(runs: List<Pair<String, TextFormat>>, offset: Int, label: String) {
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(runs)
        val originalParagraph = builder.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs.single()
        val expectedLandingId = originalParagraph.findRunAtOffset(offset)!!.id
        val originalPlainText = originalParagraph.plainText()
        val expectedPlainText = originalPlainText.substring(0, offset) + "X" + originalPlainText.substring(offset)
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, offset)

        val result = engine.execute(builder.document, cursor, Selection.collapsed(cursor), EditorCommand.InsertText("X"))

        assertEquals("$label — outcome", ExecutionOutcome.Success, result.outcome)
        val resultParagraph = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs.single()
        assertEquals("$label — plainText", expectedPlainText, resultParagraph.plainText())
        val landingId = resultParagraph.findRunAtOffset(offset + 1)!!.id
        assertEquals(
            "$label — landing Run id must equal findRunAtOffset(offset) on the pre-insert paragraph",
            expectedLandingId,
            landingId
        )
    }

    @Test
    fun `T40 - A,B 경계`() {
        verifySsotLandingEquivalence(
            listOf("ab" to TextFormat(), "cd" to TextFormat()),
            offset = 2,
            label = "[A,B] boundary"
        )
    }

    @Test
    fun `T40 - A,B,C 중간 경계`() {
        verifySsotLandingEquivalence(
            listOf("ab" to TextFormat(), "cd" to TextFormat(), "ef" to TextFormat()),
            offset = 4,
            label = "[A,B,C] middle boundary"
        )
    }

    @Test
    fun `T40 - carrier,A offset 0`() {
        verifySsotLandingEquivalence(
            listOf("" to TextFormat(), "cd" to TextFormat()),
            offset = 0,
            label = "[carrier,A] offset 0"
        )
    }

    @Test
    fun `T40 - carrier offset 0`() {
        verifySsotLandingEquivalence(
            listOf("" to TextFormat()),
            offset = 0,
            label = "[carrier] offset 0"
        )
    }

    @Test
    fun `T40 - A 끝`() {
        verifySsotLandingEquivalence(
            listOf("ab" to TextFormat()),
            offset = 2,
            label = "[A] end"
        )
    }

    @Test
    fun `T40 - A,B A 내부`() {
        verifySsotLandingEquivalence(
            listOf("abc" to TextFormat(), "def" to TextFormat()),
            offset = 1,
            label = "[A,B] interior of A"
        )
    }

    @Test
    fun `T40 - A,B offset 0`() {
        verifySsotLandingEquivalence(
            listOf("abc" to TextFormat(), "def" to TextFormat()),
            offset = 0,
            label = "[A,B] offset 0"
        )
    }

    // =================================================================================
    // T62 — 착지 서식 계측 로그
    // =================================================================================

    @Test
    fun `T62 - InsertText 는 착지 서식을 debug 로그 1행으로 계측하고 삽입 원문은 포함하지 않는다`() {
        val recordingLogger = RecordingLogger()
        val loggedEngine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), logger = recordingLogger)
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(listOf("ab" to TextFormat(bold = true)))
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 2)

        val result = loggedEngine.execute(builder.document, cursor, Selection.collapsed(cursor), EditorCommand.InsertText("SECRET"))

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals("insertText must log exactly once", 1, recordingLogger.debugs.size)
        val message = recordingLogger.debugs.single().message
        assertTrue("message must report the landing case (override/inherit)", "case=" in message)
        assertTrue("message must report the landing bold flag", "bold=" in message)
        assertTrue("message must not leak the inserted text content", "SECRET" !in message)
    }

    // =================================================================================
    // T64 — 도달 불가 형상의 수용 거동 봉인
    // =================================================================================

    /**
     * `[A(len>0), carrier, B]` 는 편집으로 만들 수 없다(editor Spec §20.6 위임 — zero-length
     * Run 은 단독·선두로만 생성된다) — 구버전·외부 생성 `.dnote` 로드 문서만 이 형상을 가질
     * 수 있다. 이 테스트가 RED 로 바뀌면 착지 정책 변경이 이 수용 거동을 건드렸다는
     * 신호이며, 결정을 다시 상신해야 한다.
     *
     * 후행 carrier 형상 `[A(len>0), carrier]` 도 같은 수용 계열(착지 = A)이며, 동일하게
     * 편집으로는 생성되지 않는다(로드 문서 한정).
     */
    @Test
    fun `T64 - 도달 불가 형상 A carrier B 에서 override 없는 삽입은 A 에 착지하고 carrier 는 정리된다`() {
        val fmtA = TextFormat(bold = true)
        val fmtCarrier = TextFormat(italic = true)
        val fmtB = TextFormat(underline = true)
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("ab" to fmtA, "" to fmtCarrier, "cd" to fmtB)
        )
        val originalParagraph = builder.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs.single()
        val runAId = originalParagraph.runs[0].id
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 2) // "ab" 의 길이 == carrier 의 시작

        val result = engine.execute(builder.document, cursor, Selection.collapsed(cursor), EditorCommand.InsertText("X"))

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val paragraph = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs.single()
        assertEquals("carrier must be cleaned up by the empty-run filter", 0, paragraph.runs.count { it.text.isEmpty() })
        assertEquals("abXcd", paragraph.plainText())
        val landing = paragraph.runs.first { it.id == runAId }
        assertEquals("abX", landing.text)
        assertEquals(fmtA, landing.format)
    }
}
