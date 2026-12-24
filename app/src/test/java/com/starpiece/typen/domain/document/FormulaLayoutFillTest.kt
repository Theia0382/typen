package com.starpiece.typen.domain.document

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.FormulaLayoutFill
import com.starpiece.typen.core.document.formula.FormulaDiagnostic
import com.starpiece.typen.core.document.formula.FormulaDigests
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.formula.FormulaFailureKind
import com.starpiece.typen.core.document.formula.FormulaFontIdentity
import com.starpiece.typen.core.document.formula.FormulaLayout
import com.starpiece.typen.core.document.formula.FormulaLayoutKey
import com.starpiece.typen.core.document.formula.FormulaRequest
import com.starpiece.typen.core.document.formula.FormulaTypesetResult
import com.starpiece.typen.core.document.formula.FormulaTypesetter
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.FormulaPiece
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import org.junit.Test

/** [FormulaLayoutFill] — 결과가 없거나 무효인 수식만 채우고, 바뀌지 않은 것은 같은 인스턴스로 둔다. */
class FormulaLayoutFillTest {

    private val format = TextFormat(fontSize = 22)

    private class CountingFonts(private val digest: String) : FormulaFontIdentity {
        var reads = 0
        override val fontDigest: String get() = digest.also { reads++ }
    }

    private class RecordingTypesetter(private val fail: Boolean = false) : FormulaTypesetter {
        val requests = mutableListOf<FormulaRequest>()
        override fun typeset(request: FormulaRequest): FormulaTypesetResult {
            requests += request
            return if (fail) {
                FormulaTypesetResult.Failure(FormulaFailureKind.SOURCE_ERROR, listOf(FormulaDiagnostic("e", null)))
            } else {
                FormulaTypesetResult.Success(layout(request.source, request.fontSizeHalfPoints, "font-now"))
            }
        }
    }

    private fun formulaRun(source: String, stored: FormulaLayout?) = Run(
        id = RunId.generate(),
        text = Run.FORMULA_CHAR.toString(),
        format = format,
        formula = FormulaPiece(source, FormulaDisplay.INLINE, stored)
    )

    private val shape = EditorEngineFixtures.newShapeOverlay()

    private fun documentOf(vararg runs: Run): Document = Document(
        id = DocumentId.generate(),
        pages = listOf(
            PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings(),
                overlays = listOf(shape),
                flow = TextFlow(listOf(Paragraph(ParagraphId.generate(), ParagraphFormat(), runs.toList()))),
                ephemeralPageIds = emptyList()
            )
        ),
        metadata = null
    )

    private fun Document.runs(): List<Run> = (pages.single() as PermanentPage).flow.paragraphs.single().runs

    @Test
    fun `수식이 없는 문서는 같은 인스턴스이고 폰트 digest 를 읽지 않는다`() {
        val fonts = CountingFonts("font-now")
        val document = documentOf(Run(RunId.generate(), "abc", format, null))

        val filled = FormulaLayoutFill.fillInvalid(document, RecordingTypesetter(), fonts)

        assertThat(filled).isSameInstanceAs(document)
        assertThat(fonts.reads).isEqualTo(0)
        assertThat(FormulaLayoutFill.containsFormula(document)).isFalse()
    }

    @Test
    fun `유효한 결과만 든 문서는 엔진을 부르지 않고 같은 인스턴스다`() {
        val typesetter = RecordingTypesetter()
        val document = documentOf(formulaRun("x", layout("x", 22, "font-now")))

        val filled = FormulaLayoutFill.fillInvalid(document, typesetter, CountingFonts("font-now"))

        assertThat(filled).isSameInstanceAs(document)
        assertThat(typesetter.requests).isEmpty()
    }

    @Test
    fun `결과가 없거나 폰트 digest 가 어긋난 수식만 다시 조판하고 overlay 인스턴스는 그대로다`() {
        val typesetter = RecordingTypesetter()
        var beforeEachCalls = 0
        val valid = formulaRun("a", layout("a", 22, "font-now"))
        val document = documentOf(valid, formulaRun("b", null), formulaRun("c", layout("c", 22, "font-old")))

        val filled = FormulaLayoutFill.fillInvalid(document, typesetter, CountingFonts("font-now")) { beforeEachCalls++ }

        assertThat(typesetter.requests.map { it.source }).containsExactly("b", "c").inOrder()
        assertThat(beforeEachCalls).isEqualTo(2)
        assertThat(filled.runs()[0]).isSameInstanceAs(valid)
        assertThat(filled.runs()[1].formula!!.layout!!.key.fontDigest).isEqualTo("font-now")
        assertThat(filled.runs()[2].formula!!.layout!!.key.fontDigest).isEqualTo("font-now")
        assertThat(filled.pages.single().overlays.single()).isSameInstanceAs(shape)
    }

    @Test
    fun `다시 조판에 실패한 수식은 결과 없음이 된다`() {
        val document = documentOf(formulaRun("c", layout("c", 22, "font-old")))

        val filled = FormulaLayoutFill.fillInvalid(document, RecordingTypesetter(fail = true), CountingFonts("font-now"))

        assertThat(filled.runs().single().formula!!.layout).isNull()
    }

    private companion object {
        fun layout(source: String, size: Int, fontDigest: String) = FormulaLayout(
            advance = 1_000,
            ascent = 500,
            descent = 100,
            items = emptyList(),
            key = FormulaLayoutKey(FormulaDigests.sourceDigest(source), FormulaDisplay.INLINE, size, fontDigest, "typst 0.15.1"),
        )
    }
}
