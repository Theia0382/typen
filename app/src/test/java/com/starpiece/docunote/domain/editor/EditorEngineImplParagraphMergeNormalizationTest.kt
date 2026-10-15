package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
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
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import com.starpiece.docunote.domain.editor.fixtures.caretOf

/**
 * `ParagraphRunEdits.mergeContent` 의 인접 동일 서식 Run 병합(editor Spec §20.4 문단 병합의 정규화) — 접합 코어
 * 재편(`FlowCharSpan` / `normalizeBandForDeletion` 분리) 뒤에도 두 호출자(Backspace /
 * DeletePage 범위 삭제 코어 접합)가 같은 정규화를 공유하는지를 단위로 확인한다.
 *
 * concat 직후 인접한 두 Run 의 format 이 정확히 동일하면 병합된 1개 Run 으로 접히고, id 는
 * 병합 생존자(head 쪽)의 것을 보존한다 — 병합을 적용하지 않으면 같은 서식의 Run 이 편집
 * 반복마다 단조 증가한다.
 *
 * 오라클은 모두 독립 리터럴(텍스트·id·format)이며, 산출 코드와 같은 산식으로 값을 재유도하지
 * 않는다.
 *
 * @see EditorEngineImpl
 */
class EditorEngineImplParagraphMergeNormalizationTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    companion object {
        private val SAME_FORMAT = TextFormat(bold = true, fontSize = 72, color = 0xFF112233.toInt())
    }

    private fun caretAt(pageId: PageId): CaretPosition =
        CaretPosition(
            pageId = pageId,
            rect = RectEMU(left = 0, top = 0, right = 0, bottom = 0),
            baselineOffsetEmu = 0L
        )

    // =================================================================================
    // T3(a) — Backspace 문단 병합, 동일 format 인접 Run 접힘.
    // =================================================================================

    @Test
    fun `Backspace 는 동일 format 의 인접 문단을 병합해 단일 Run 으로 접는다`() {
        val headId = ParagraphId.generate()
        val tailId = ParagraphId.generate()
        val headRunId = RunId.generate()
        val head = Paragraph(id = headId, format = ParagraphFormat(), runs = listOf(Run(headRunId, "Hello", SAME_FORMAT)))
        val tail = Paragraph(id = tailId, format = ParagraphFormat(), runs = listOf(Run(RunId.generate(), "World", SAME_FORMAT)))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(head, tail)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val cursor = Cursor(paragraphId = tailId, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeleteBackward
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(headId)!!
        val merged = owner.first.flow.paragraphs.single()
        assertEquals(1, merged.runs.size)
        assertEquals("HelloWorld", merged.runs.single().text)
        assertEquals(SAME_FORMAT, merged.runs.single().format)
        assertEquals(headRunId, merged.runs.single().id)
    }

    // =================================================================================
    // T3(b) — DeletePage 밴드(flow 끝이 아닌 삭제) 접합, 동일 format 인접 Run 접힘.
    // =================================================================================

    @Test
    fun `DeletePage 중간 밴드 삭제는 head-tail 잔여가 동일 format 이면 단일 Run 으로 접는다`() {
        // owner = ["Hello"(무관 서식, 삭제 범위 밖 — 무변동), "World"(runB1="Wo"+runB2="rld",
        // SAME_FORMAT), "Bye"(SAME_FORMAT)]. 대상 EphemeralPage flowRange 는
        // EditorEngineImplDeletePageEphemeralTest 의 검증된 형상(startParaIndex=1,
        // endParaIndex=2=originalSize-1, "World"+"Bye" 2 문단이 1 개로 수렴)을 그대로
        // 따르되, startCharInPara 만 0 대신 2 로 옮겨 "World" 의 head("Wo")를 잔존시킨다 —
        // 이 head 잔여가 tail("Bye" 전체)과 병합되어야 editor Spec §20.4 의 인접 동일 format Run 병합
        // (4단계)을 노출한다.
        val helloId = ParagraphId.generate()
        val hello = Paragraph(id = helloId, format = ParagraphFormat(), runs = listOf(Run(RunId.generate(), "Hello", TextFormat())))
        val worldId = ParagraphId.generate()
        val runB1Id = RunId.generate()
        val world = Paragraph(
            id = worldId,
            format = ParagraphFormat(),
            runs = listOf(
                Run(runB1Id, "Wo", SAME_FORMAT),
                Run(RunId.generate(), "rld", SAME_FORMAT)
            )
        )
        val byeId = ParagraphId.generate()
        val bye = Paragraph(id = byeId, format = ParagraphFormat(), runs = listOf(Run(RunId.generate(), "Bye", SAME_FORMAT)))
        val ownerId = PageId.generate()
        val ephemeralPageId = PageId.generate()
        val owner = PermanentPage(
            id = ownerId,
            pageSettings = PageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(hello, world, bye)),
            ephemeralPageIds = listOf(ephemeralPageId)
        )
        // flowRange (1,2,2,0) — "World" 의 "rld"(offset 2~5) 와 "Bye" 전체를 삭제 대상으로
        // 지정한다. endParaIndex(2) < paragraphs.size(3) 라 flow 끝이 아닌 밴드다
        // (normalizeBandForDeletion 의 선행 break 소비 정규화가 발화하지 않는다).
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
            pageSettings = PageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 1, startCharInPara = 2, endParaIndex = 2, endCharInPara = 0)
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(owner, ephemeralPage), metadata = null)
        stubLayoutEngine.stubCaretPosition = caretAt(ephemeralPageId)
        val cursor = Cursor(paragraphId = worldId, charOffset = 2)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeletePage(stubLayoutEngine.caretOf(document, cursor)!!.pageId)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val resultOwner = result.document.pages.first { it.id == ownerId } as PermanentPage
        assertEquals(2, resultOwner.flow.paragraphs.size)
        assertEquals(helloId, resultOwner.flow.paragraphs[0].id)
        val merged = resultOwner.flow.paragraphs[1]
        assertEquals(1, merged.runs.size)
        assertEquals("WoBye", merged.runs.single().text)
        assertEquals(SAME_FORMAT, merged.runs.single().format)
        assertEquals(runB1Id, merged.runs.single().id)
        assertEquals(worldId, result.cursor.paragraphId)
        assertEquals(2, result.cursor.charOffset)
    }

    // =================================================================================
    // DeleteForward 문단 병합, 동일 format 인접 Run 접힘 (위생 보강 — Backspace 대칭 경로).
    // =================================================================================

    @Test
    fun `DeleteForward 는 동일 format 의 인접 문단을 병합해 단일 Run 으로 접는다`() {
        val headId = ParagraphId.generate()
        val tailId = ParagraphId.generate()
        val headRunId = RunId.generate()
        val head = Paragraph(id = headId, format = ParagraphFormat(), runs = listOf(Run(headRunId, "Hello", SAME_FORMAT)))
        val tail = Paragraph(id = tailId, format = ParagraphFormat(), runs = listOf(Run(RunId.generate(), "World", SAME_FORMAT)))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(head, tail)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        val cursor = Cursor(paragraphId = headId, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeleteForward
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(headId)!!
        val merged = owner.first.flow.paragraphs.single()
        assertEquals(1, merged.runs.size)
        assertEquals("HelloWorld", merged.runs.single().text)
        assertEquals(SAME_FORMAT, merged.runs.single().format)
        assertEquals(headRunId, merged.runs.single().id)
    }
}
