package com.starpiece.docunote.application.formula

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.FormulaPiece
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
import com.starpiece.docunote.domain.formula.FormulaDiagnostic
import com.starpiece.docunote.domain.formula.FormulaDisplay
import com.starpiece.docunote.domain.formula.FormulaFailureKind
import com.starpiece.docunote.domain.formula.FormulaFontIdentity
import com.starpiece.docunote.domain.formula.FormulaRequest
import com.starpiece.docunote.domain.formula.FormulaTypesetResult
import com.starpiece.docunote.domain.formula.FormulaTypesetter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertThrows
import org.junit.Test

/** [FormulaOpenFill] — 열기 채움(결과 없음 · 무효만, 취소 확인)과 엔진 선적재(수식이 든 문서만). */
class FormulaOpenFillTest {

    private class RecordingTypesetter : FormulaTypesetter {
        val requests = mutableListOf<FormulaRequest>()
        override fun typeset(request: FormulaRequest): FormulaTypesetResult {
            requests += request
            return FormulaTypesetResult.Failure(FormulaFailureKind.SOURCE_ERROR, listOf(FormulaDiagnostic("e", null)))
        }
    }

    private class CountingFonts : FormulaFontIdentity {
        var reads = 0
        override val fontDigest: String get() = "font".also { reads++ }
    }

    private val format = TextFormat(fontSize = 22)

    private fun documentOf(vararg runs: Run) = Document(
        DocumentId.generate(),
        listOf(
            PermanentPage(
                PageId.generate(), PageSettings(), emptyList(),
                TextFlow(listOf(Paragraph(ParagraphId.generate(), ParagraphFormat(), runs.toList()))), emptyList()
            )
        ),
        null
    )

    private fun formula(source: String) =
        Run(RunId.generate(), Run.FORMULA_CHAR.toString(), format, FormulaPiece(source, FormulaDisplay.INLINE, null))

    @Test
    fun `수식이 없는 문서는 같은 인스턴스이고 엔진 · 폰트 digest 를 건드리지 않는다`() = runBlocking {
        val typesetter = RecordingTypesetter()
        val fonts = CountingFonts()
        val fill = FormulaOpenFill(typesetter, fonts)
        val document = documentOf(Run(RunId.generate(), "abc", format, null))

        assertThat(fill.fill(document)).isSameInstanceAs(document)
        fill.warmUp(document)

        assertThat(typesetter.requests).isEmpty()
        assertThat(fonts.reads).isEqualTo(0)
    }

    @Test
    fun `결과 없는 수식은 조판을 요청하고 다시 실패하면 문서 인스턴스를 바꾸지 않는다`() = runBlocking {
        val typesetter = RecordingTypesetter()
        val document = documentOf(formula("a"), formula("b"))

        val filled = FormulaOpenFill(typesetter, CountingFonts()).fill(document)

        assertThat(typesetter.requests.map { it.source }).containsExactly("a", "b").inOrder()
        assertThat(filled).isSameInstanceAs(document)
    }

    @Test
    fun `취소된 코루틴에서는 첫 수식을 조판하기 전에 멈춘다`() {
        val typesetter = RecordingTypesetter()
        val fill = FormulaOpenFill(typesetter, CountingFonts())
        val cancelled = Job().apply { cancel() }

        assertThrows(CancellationException::class.java) {
            runBlocking { withContext(cancelled) { fill.fill(documentOf(formula("a"))) } }
        }
        assertThat(typesetter.requests).isEmpty()
    }

    @Test
    fun `수식이 든 문서의 선적재는 작은 조판 요청 하나다`() {
        val typesetter = RecordingTypesetter()

        FormulaOpenFill(typesetter, CountingFonts()).warmUp(documentOf(formula("a")))

        assertThat(typesetter.requests).containsExactly(FormulaRequest("x", FormulaDisplay.INLINE, 22))
    }
}
