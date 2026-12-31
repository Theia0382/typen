package com.starpiece.typen.domain.editor

import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.core.layout.DefaultElementPageTranslation

/**
 * 단위 테스트 — EditorEngineImpl 의 §8.1 InsertNewPageAfter 본문 +
 * §4.1 변형 InsertParagraphBreak 본문.
 *
 * # 검증 영역
 *
 * - **§8.1 InsertNewPageAfter** — anchor 페이지 직후에 빈 PermanentPage 삽입.
 *   - anchor 가 PermanentPage 인 경우 자기 자식 EphemeralPage chain 직후 위치에 삽입 (자식 0 / 자식 N).
 *   - anchor 가 EphemeralPage 인 경우 부모 PermanentPage 의 자식 chain 직후 위치에 삽입.
 *   - 새 PermanentPage 의 PageSettings = anchor owner.pageSettings 사본.
 *   - 새 PermanentPage 의 flow.paragraphs = [빈 paragraph 1 개].
 *   - cursor 가 새 paragraph 의 charOffset 0 으로 이동.
 *   - I-D4 (Document.pages 안 자식 EphemeralPage chain sequence 일관성) 정합 검증.
 *   - anchorPageId 가 dangling(Document 에 없음) 이면 [ExecutionOutcome.NoOp] + document 무변동.
 *
 * - **§4.1 변형 InsertParagraphBreak** — Enter 키 시나리오. cursor 위치에서 paragraph 분할.
 *   - paragraph 중간 split (charOffset > 0 && charOffset < paragraphLength).
 *   - paragraph 시작 (charOffset == 0) — 빈 leftPart + 원본 rightPart.
 *   - paragraph 끝 (charOffset == paragraphLength) — 원본 leftPart + 빈 rightPart.
 *   - Run 경계 split — 새 RunId 발급 0 (Run.id 보존).
 *   - Run 중간 split — Run 1 → Run 2 분할 + 새 RunId 발급.
 *   - ParagraphFormat 보존 (양쪽 paragraph 모두 동일 format).
 *   - cursor 이동 (rightPart.id, charOffset = 0) — 표시 페이지 재해석 없이 직접 조립.
 *   - ParagraphId 유일성 (Document I-D7) — leftPart.id == 원본 paragraph.id, rightPart.id 신규.
 */
class EditorEngineImplPageBreakTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine, pageTranslation = DefaultElementPageTranslation())
    }

    // =================================================================================
    // §8.1 — InsertNewPageAfter
    // =================================================================================

    @Test
    fun `insertNewPageAfter PermanentPage with no ephemeral children should append directly after anchor`() {
        val scenario = EditorEngineFixtures.parentWithEphemeralChildrenScenario(ephemeralChildCount = 0)
        val cursor = Cursor(
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertNewPageAfter(anchorPageId = scenario.parentPermanentPageId)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        // Document.pages 의 길이가 1 → 2 로 증가 (parent + 새 PermanentPage).
        assertEquals(2, result.document.pages.size)
        // 새 PermanentPage 가 parent 직후 (index 1) 에 삽입됨.
        val newPermanentPage = result.document.pages[1]
        assertTrue("New page must be PermanentPage", newPermanentPage is PermanentPage)
        // 새 PermanentPage 의 PageId 가 parent 와 다름 (PageId.generate 신규).
        assertNotEquals(scenario.parentPermanentPageId, newPermanentPage.id)
    }

    @Test
    fun `insertNewPageAfter PermanentPage with N ephemeral children should append after last child`() {
        val scenario = EditorEngineFixtures.parentWithEphemeralChildrenScenario(ephemeralChildCount = 3)
        val cursor = Cursor(
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertNewPageAfter(anchorPageId = scenario.parentPermanentPageId)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        // Document.pages 의 길이가 4 → 5 로 증가 (parent + 자식 3 개 + 새 PermanentPage).
        assertEquals(5, result.document.pages.size)
        // I-D4 정합 — parent (index 0) + 자식 EphemeralPage 3 개 (index 1, 2, 3) + 새 PermanentPage (index 4).
        for (childIndex in 0 until 3) {
            assertEquals(
                "Child EphemeralPage at index ${childIndex + 1} must keep its order",
                scenario.ephemeralChildIds[childIndex],
                result.document.pages[childIndex + 1].id
            )
        }
        val newPermanentPage = result.document.pages[4]
        assertTrue("New page must be PermanentPage", newPermanentPage is PermanentPage)
    }

    @Test
    fun `insertNewPageAfter EphemeralPage child should still insert after parent's chain`() {
        val scenario = EditorEngineFixtures.parentWithEphemeralChildrenScenario(ephemeralChildCount = 2)
        // anchor 가 자식 EphemeralPage (첫 자식) 라도 parent 의 chain 직후 (index 3) 에 삽입.
        val firstEphemeralChildId = scenario.ephemeralChildIds[0]
        val cursor = Cursor(
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertNewPageAfter(anchorPageId = firstEphemeralChildId)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        // 새 PermanentPage 가 parent 의 자식 chain 직후 (index 3) 에 삽입됨 (EphemeralPage 자체
        // 직후가 아닌, 부모 PermanentPage 의 자식 chain 직후).
        assertEquals(4, result.document.pages.size)
        assertEquals(scenario.parentPermanentPageId, result.document.pages[0].id)
        assertEquals(scenario.ephemeralChildIds[0], result.document.pages[1].id)
        assertEquals(scenario.ephemeralChildIds[1], result.document.pages[2].id)
        val newPermanentPage = result.document.pages[3]
        assertTrue("New page must be PermanentPage", newPermanentPage is PermanentPage)
    }

    @Test
    fun `insertNewPageAfter should copy anchor owner's PageSettings to new PermanentPage`() {
        val scenario = EditorEngineFixtures.parentWithEphemeralChildrenScenario(ephemeralChildCount = 0)
        val anchorOwner = scenario.document.pages[0] as PermanentPage
        val cursor = Cursor(
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertNewPageAfter(anchorPageId = scenario.parentPermanentPageId)
        )

        val newPermanentPage = result.document.pages[1] as PermanentPage
        assertEquals(
            "New PermanentPage's PageSettings must equal anchor owner's PageSettings",
            anchorOwner.pageSettings,
            newPermanentPage.pageSettings
        )
    }

    @Test
    fun `insertNewPageAfter should seed new paragraph's carrier with cursor paragraph's format`() {
        // 승계 원천은 anchorPageId 가 아니라 cursor 문단의 F — 본 fixture 는 cursor
        // (paragraphIds[0], parent 자신의 첫 문단) 와 anchor(parentPermanentPageId) 가 같은
        // 페이지를 가리키므로, 기대 리터럴의 원천이 cursor 문단(run0 = TextFormat() plain)
        // 임을 여기서도 명시한다 (anchor 와 cursor owner 가 갈리는 형상은
        // `insertNewPageAfter EphemeralPage child should still insert after parent's chain`
        // 에서 확인 — 그 테스트는 이 서식 승계 문면을 단정하지 않는다).
        val scenario = EditorEngineFixtures.parentWithEphemeralChildrenScenario(ephemeralChildCount = 0)
        val cursor = Cursor(
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertNewPageAfter(anchorPageId = scenario.parentPermanentPageId)
        )

        val newPermanentPage = result.document.pages[1] as PermanentPage
        assertEquals(
            "New PermanentPage's flow must have exactly 1 paragraph",
            1,
            newPermanentPage.flow.paragraphs.size
        )
        val newFirstParagraph = newPermanentPage.flow.paragraphs.single()
        assertEquals(
            "New paragraph must hold a single zero-length carrier",
            1,
            newFirstParagraph.runs.size
        )
        assertEquals("", newFirstParagraph.runs.single().text)
        // 이 오라클은 폴백(TextFormat.DOCUMENT_DEFAULT) 구분만 담당한다 — 승계 원천이
        // anchor 가 아니라 cursor 문단임을 판별하는 오라클 강도는
        // EditorEngineImplFormatInheritanceTest 의 G12(CUSTOM_A/CUSTOM_B) 가 소유한다.
        assertEquals(
            "New paragraph's carrier format must equal the cursor paragraph's F literal",
            TextFormat(),
            newFirstParagraph.runs.single().format
        )
        assertTrue(
            "New PermanentPage's overlays must be empty",
            newPermanentPage.overlays.isEmpty()
        )
        assertTrue(
            "New PermanentPage's ephemeralPageIds must be empty",
            newPermanentPage.ephemeralPageIds.isEmpty()
        )
    }

    @Test
    fun `insertNewPageAfter should move cursor to new paragraph at charOffset 0`() {
        val scenario = EditorEngineFixtures.parentWithEphemeralChildrenScenario(ephemeralChildCount = 0)
        val cursor = Cursor(
            paragraphId = scenario.paragraphIds[0],
            charOffset = 3
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertNewPageAfter(anchorPageId = scenario.parentPermanentPageId)
        )

        val newPermanentPage = result.document.pages[1] as PermanentPage
        val newFirstParagraph = newPermanentPage.flow.paragraphs.single()
        assertEquals(newFirstParagraph.id, result.cursor.paragraphId)
        assertEquals(0, result.cursor.charOffset)
        // selection 도 cursor 위치로 collapse.
        assertTrue(result.selection.isCollapsed)
        assertEquals(result.cursor, result.selection.anchor)
        assertEquals(result.cursor, result.selection.focus)
    }

    @Test
    fun `insertNewPageAfter with dangling anchorPageId should NoOp without mutating document`() {
        val scenario = EditorEngineFixtures.parentWithEphemeralChildrenScenario(ephemeralChildCount = 0)
        val cursor = Cursor(
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)
        val danglingAnchorId = PageId.generate()

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertNewPageAfter(anchorPageId = danglingAnchorId)
        )

        assertTrue(result.outcome is ExecutionOutcome.NoOp)
        assertSame("document must be the same instance (no mutation)", scenario.document, result.document)
        assertSame(cursor, result.cursor)
        assertSame(selection, result.selection)
        assertEquals(0, stubLayoutEngine.applyTextFlowChangeCalls.size)
    }

    // =================================================================================
    // §4.1 변형 — InsertParagraphBreak (Enter 키)
    // =================================================================================

    @Test
    fun `insertParagraphBreak at paragraph middle should split into two paragraphs preserving format`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("HelloWorld")
        val originalParagraphId = builder.paragraphIds[0]
        // cursor = charOffset 5 (paragraph 중간 — Run 중간).
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertParagraphBreak
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(originalParagraphId)
        assertNotNull("Original paragraph (leftPart) must remain in Document", owner)
        val paragraphs = owner!!.first.flow.paragraphs
        assertEquals("Paragraph count should grow from 1 to 2", 2, paragraphs.size)

        // leftPart : 원본 paragraph.id 승계 + "Hello".
        val leftPart = paragraphs[0]
        assertEquals(originalParagraphId, leftPart.id)
        assertEquals("Hello", leftPart.runs.joinToString("") { it.text })

        // rightPart : 신규 ParagraphId + "World".
        val rightPart = paragraphs[1]
        assertNotEquals("rightPart.id must be newly generated", originalParagraphId, rightPart.id)
        assertEquals("World", rightPart.runs.joinToString("") { it.text })

        // ParagraphFormat 보존 — 양쪽 paragraph 모두 원본 format 과 동일.
        assertEquals(leftPart.format, rightPart.format)
    }

    @Test
    fun `insertParagraphBreak at paragraph start should seed a zero-length carrier on the empty leftPart`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val originalParagraphId = builder.paragraphIds[0]
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertParagraphBreak
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(originalParagraphId)!!
        val paragraphs = owner.first.flow.paragraphs
        assertEquals(2, paragraphs.size)

        val leftPart = paragraphs[0]
        assertEquals(originalParagraphId, leftPart.id)
        assertEquals(
            "leftPart.runs must hold a single zero-length carrier (charOffset == 0)",
            1,
            leftPart.runs.size
        )
        assertEquals("", leftPart.runs.single().text)
        assertEquals(
            "leftPart carrier format must equal the original first Run literal",
            TextFormat(),
            leftPart.runs.single().format
        )

        val rightPart = paragraphs[1]
        assertEquals("Hello", rightPart.runs.joinToString("") { it.text })
    }

    @Test
    fun `insertParagraphBreak at paragraph end should seed a zero-length carrier on the empty rightPart`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val originalParagraphId = builder.paragraphIds[0]
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertParagraphBreak
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(originalParagraphId)!!
        val paragraphs = owner.first.flow.paragraphs
        assertEquals(2, paragraphs.size)

        val leftPart = paragraphs[0]
        assertEquals("Hello", leftPart.runs.joinToString("") { it.text })

        val rightPart = paragraphs[1]
        assertEquals(
            "rightPart.runs must hold a single zero-length carrier (charOffset == paragraphLength)",
            1,
            rightPart.runs.size
        )
        assertEquals("", rightPart.runs.single().text)
        assertEquals(
            "rightPart carrier format must equal the original last Run literal",
            TextFormat(),
            rightPart.runs.single().format
        )
    }

    @Test
    fun `insertParagraphBreak at run boundary should preserve run ids and seed a leading carrier when formats differ`() {
        // Run 1 = "Hello"(plain), Run 2 = "World"(bold) — boundary 는 charOffset 5
        // (Run 1 끝 == Run 2 시작). 좌우 format 이 다른 Run 경계 중간 Enter (AC1 viii) — split
        // 자체는 Run.id 를 보존하지만, rightPart 선두 format(bold) 이 분리 지점의 승계 서식
        // (직전 Run "Hello" 의 plain) 과 달라 조건부 carrier 가 앞에 시드된다.
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(
            runs = listOf(
                "Hello" to TextFormat(),
                "World" to TextFormat(bold = true)
            )
        )
        val originalParagraphId = builder.paragraphIds[0]
        val originalRun0Id = builder.runIds[0]
        val originalRun1Id = builder.runIds[1]
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertParagraphBreak
        )

        val owner = result.document.findOwningPermanentPage(originalParagraphId)!!
        val paragraphs = owner.first.flow.paragraphs
        assertEquals(2, paragraphs.size)

        val leftPart = paragraphs[0]
        val rightPart = paragraphs[1]
        // leftPart — split 이 Run.id 보존, 새 RunId 발급 0.
        assertEquals(1, leftPart.runs.size)
        assertEquals(originalRun0Id, leftPart.runs.single().id)
        assertEquals("Hello", leftPart.runs.single().text)
        // rightPart — 선두에 조건부 carrier(직전 Run "Hello" 의 plain 서식) + 원본 "World" Run
        // (id 보존, bold 무변경).
        assertEquals(2, rightPart.runs.size)
        assertEquals("", rightPart.runs[0].text)
        assertEquals(TextFormat(), rightPart.runs[0].format)
        assertEquals(originalRun1Id, rightPart.runs[1].id)
        assertEquals("World", rightPart.runs[1].text)
        assertEquals(TextFormat(bold = true), rightPart.runs[1].format)
    }

    @Test
    fun `insertParagraphBreak inside a Run should split the Run with new RunIds preserving format`() {
        // Run = "HelloWorld" (단일 Run with bold format) — split charOffset 5 (Run 중간).
        val boldFormat = TextFormat(bold = true)
        val builder = EditorEngineFixtures.multiRunParagraphForSplit(
            runs = listOf("HelloWorld" to boldFormat)
        )
        val originalParagraphId = builder.paragraphIds[0]
        val originalRunId = builder.runIds[0]
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertParagraphBreak
        )

        val owner = result.document.findOwningPermanentPage(originalParagraphId)!!
        val paragraphs = owner.first.flow.paragraphs
        assertEquals(2, paragraphs.size)

        val leftPart = paragraphs[0]
        val rightPart = paragraphs[1]
        // Run 중간 split — leftRun / rightRun 모두 새 RunId 발급.
        assertEquals(1, leftPart.runs.size)
        assertNotEquals(
            "leftRun.id must be newly generated when splitting inside a Run",
            originalRunId,
            leftPart.runs.single().id
        )
        assertEquals("Hello", leftPart.runs.single().text)
        assertEquals(boldFormat, leftPart.runs.single().format)

        assertEquals(1, rightPart.runs.size)
        assertNotEquals(
            "rightRun.id must be newly generated when splitting inside a Run",
            originalRunId,
            rightPart.runs.single().id
        )
        assertNotEquals(leftPart.runs.single().id, rightPart.runs.single().id)
        assertEquals("World", rightPart.runs.single().text)
        assertEquals(boldFormat, rightPart.runs.single().format)
    }

    @Test
    fun `insertParagraphBreak should move cursor to rightPart's charOffset 0`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("HelloWorld")
        val originalParagraphId = builder.paragraphIds[0]
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertParagraphBreak
        )

        val owner = result.document.findOwningPermanentPage(originalParagraphId)!!
        val rightPart = owner.first.flow.paragraphs[1]
        assertEquals(rightPart.id, result.cursor.paragraphId)
        assertEquals(0, result.cursor.charOffset)
        assertTrue(result.selection.isCollapsed)
    }

    /**
     * `Cursor` 는 페이지 정체를 보유하지 않으므로(구 D2=C), InsertParagraphBreak 는 별도
     * 표시 페이지 재해석 없이 (rightPart.id, 0) 을 직접 조립한다 — `LayoutEngine.resolveCaretPosition`
     * 호출 0 회.
     */
    @Test
    fun `insertParagraphBreak should move cursor to right paragraph's newly generated id without resolveCaretPosition`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("HelloWorld")
        val originalParagraphId = builder.paragraphIds[0]
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertParagraphBreak
        )

        // cursor.paragraphId 는 rightPart 의 신규 발급 ParagraphId — 원본과 다르다.
        assertNotEquals(originalParagraphId, result.cursor.paragraphId)
        assertEquals(0, result.cursor.charOffset)
        val owner = result.document.findOwningPermanentPage(originalParagraphId)!!
        val rightPart = owner.first.flow.paragraphs[1]
        assertEquals(rightPart.id, result.cursor.paragraphId)
        // relocate 재해석을 경유하지 않는다 — resolveCaretPositionCalls 0 회.
        assertEquals(0, stubLayoutEngine.resolveCaretPositionCalls.size)
    }

    @Test
    fun `insertParagraphBreak should call applyTextFlowChange with both leftPart and rightPart ids`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("HelloWorld")
        val originalParagraphId = builder.paragraphIds[0]
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val ownerPageId = builder.permanentPageIds[0]

        engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertParagraphBreak
        )

        assertEquals(1, stubLayoutEngine.applyTextFlowChangeCalls.size)
        val applyCall = stubLayoutEngine.applyTextFlowChangeCalls.single()
        assertEquals(setOf(ownerPageId), applyCall.changedPermanentPageIds)
        // invalidatedParagraphIds 는 leftPart.id (원본) + rightPart.id (신규) 두 개.
        assertEquals(2, applyCall.invalidatedParagraphIds.size)
        assertTrue(
            "invalidatedParagraphIds must contain original paragraphId (leftPart.id)",
            originalParagraphId in applyCall.invalidatedParagraphIds
        )
    }

    @Test
    fun `insertNewPageAfter should call applyTextFlowChange only for new PermanentPage`() {
        val scenario = EditorEngineFixtures.parentWithEphemeralChildrenScenario(ephemeralChildCount = 0)
        val cursor = Cursor(
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertNewPageAfter(anchorPageId = scenario.parentPermanentPageId)
        )

        assertEquals(1, stubLayoutEngine.applyTextFlowChangeCalls.size)
        val applyCall = stubLayoutEngine.applyTextFlowChangeCalls.single()
        // changedPermanentPageIds 는 새 PermanentPage 만 포함 (parent 영향 0 — 새 빈 흐름).
        assertEquals(1, applyCall.changedPermanentPageIds.size)
        assertNotEquals(
            "changedPermanentPageIds must not include parent (only new PermanentPage)",
            scenario.parentPermanentPageId,
            applyCall.changedPermanentPageIds.single()
        )
    }
}
