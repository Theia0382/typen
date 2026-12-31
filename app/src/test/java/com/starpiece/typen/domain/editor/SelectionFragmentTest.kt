package com.starpiece.typen.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.fragment.FlowFragment
import com.starpiece.typen.core.document.fragment.FragmentParagraph
import com.starpiece.typen.core.document.fragment.FragmentPiece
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
import com.starpiece.typen.core.document.model.TextAlignment
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.typen.core.layout.DefaultElementPageTranslation

/**
 * 선택 조각 추출(editor Spec §24.2)과 흐름 조각의 평문 · 불변식.
 *
 * 수식이 섞인 선택에서 텍스트 · 인라인 수식 · 블록 수식 문단이 조각으로 나뉘는지, 평문이 typst 표기(`$소스$` · `$ 소스 $`)를
 * 쓰는지를 손으로 적은 리터럴로 단언한다. 수식이 없는 문서의 평문은 [EditorEngineImplExtractSelectedFragmentTest] 가 지킨다.
 */
class SelectionFragmentTest {

    private val plain = TextFormat(fontSize = 22)
    private val bold = TextFormat(fontSize = 22, bold = true)
    private val big = TextFormat(fontSize = 40)
    private val blockFormat = ParagraphFormat(alignment = TextAlignment.CENTER, firstLineIndent = 0L)

    private val inlinePiece = FormulaPiece("x^2", FormulaDisplay.INLINE, null)
    private val blockPiece = FormulaPiece("sum_(i=1)^n i", FormulaDisplay.BLOCK, null)

    private fun text(value: String, format: TextFormat = plain) = Run(RunId.generate(), value, format, null)
    private fun formula(piece: FormulaPiece, format: TextFormat) = Run(RunId.generate(), FC, format, piece)
    private fun paragraph(vararg runs: Run) = Paragraph(ParagraphId.generate(), ParagraphFormat(), runs.toList())
    private fun blockParagraph() = Paragraph(ParagraphId.generate(), blockFormat, listOf(formula(blockPiece, big)))

    private fun documentOf(vararg paragraphs: Paragraph): Document = Document(
        id = DocumentId.generate(),
        pages = listOf(
            PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings(),
                overlays = emptyList(),
                flow = TextFlow(paragraphs = paragraphs.toList()),
                ephemeralPageIds = emptyList()
            )
        ),
        metadata = null
    )

    private fun extract(document: Document, anchor: Cursor, focus: Cursor): FlowFragment? =
        EditorEngineImpl(layoutEngine = StubLayoutEngine(), pageTranslation = DefaultElementPageTranslation()).extractSelectedFragment(document, Selection(anchor, focus))

    // ── 추출 ────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `인라인 수식이 섞인 문단은 텍스트와 수식 조각으로 나뉘고 평문은 달러 표기다`() {
        val p = paragraph(text("가"), formula(inlinePiece, big), text("나"))

        val fragment = extract(documentOf(p), Cursor(p.id, 0), Cursor(p.id, 3))

        assertThat(fragment).isEqualTo(
            FlowFragment(
                listOf(
                    FragmentParagraph.Inline(
                        listOf(FragmentPiece.Text("가"), FragmentPiece.Formula(inlinePiece, big), FragmentPiece.Text("나"))
                    )
                )
            )
        )
        assertThat(fragment!!.plainText()).isEqualTo("가\$x^2\$나")
        assertThat(fragment.containsFormula).isTrue()
    }

    @Test
    fun `블록 수식 문단을 덮으면 블록 조각이고 평문은 그 줄의 공백 달러 표기다`() {
        val first = paragraph(text("ab"))
        val block = blockParagraph()
        val last = paragraph(text("cd"))

        val fragment = extract(documentOf(first, block, last), Cursor(first.id, 0), Cursor(last.id, 2))

        assertThat(fragment!!.paragraphs).containsExactly(
            FragmentParagraph.Inline(listOf(FragmentPiece.Text("ab"))),
            FragmentParagraph.BlockFormula(blockPiece, big),
            FragmentParagraph.Inline(listOf(FragmentPiece.Text("cd"))),
        ).inOrder()
        assertThat(fragment.plainText()).isEqualTo("ab\n\$ sum_(i=1)^n i \$\ncd")
    }

    @Test
    fun `블록 수식 문단의 수식 뒤에서 시작한 선택은 그 문단을 빈 줄로 낸다`() {
        val block = blockParagraph()
        val last = paragraph(text("cd"))

        val fragment = extract(documentOf(block, last), Cursor(block.id, 1), Cursor(last.id, 2))

        assertThat(fragment!!.paragraphs).containsExactly(
            FragmentParagraph.Inline(emptyList()),
            FragmentParagraph.Inline(listOf(FragmentPiece.Text("cd"))),
        ).inOrder()
        assertThat(fragment.plainText()).isEqualTo("\ncd")
        assertThat(fragment.containsFormula).isFalse()
    }

    @Test
    fun `블록 수식 문단의 수식 앞에서 끝난 선택도 그 문단을 빈 줄로 낸다`() {
        val first = paragraph(text("ab"))
        val block = blockParagraph()

        val fragment = extract(documentOf(first, block), Cursor(first.id, 1), Cursor(block.id, 0))

        assertThat(fragment!!.paragraphs).containsExactly(
            FragmentParagraph.Inline(listOf(FragmentPiece.Text("b"))),
            FragmentParagraph.Inline(emptyList()),
        ).inOrder()
        assertThat(fragment.plainText()).isEqualTo("b\n")
    }

    @Test
    fun `서식이 다른 이웃 텍스트 Run 은 텍스트 조각 하나로 잇고 서식을 싣지 않는다`() {
        val p = paragraph(text("ab", bold), text("cd", plain))

        val fragment = extract(documentOf(p), Cursor(p.id, 1), Cursor(p.id, 3))

        assertThat(fragment!!.paragraphs).containsExactly(FragmentParagraph.Inline(listOf(FragmentPiece.Text("bc"))))
    }

    @Test
    fun `텍스트 Run 안의 줄바꿈 글자에서 조각 문단을 나눠 평문을 그대로 둔다`() {
        val p = paragraph(text("a\nb"))

        val fragment = extract(documentOf(p), Cursor(p.id, 0), Cursor(p.id, 3))

        assertThat(fragment!!.paragraphs).containsExactly(
            FragmentParagraph.Inline(listOf(FragmentPiece.Text("a"))),
            FragmentParagraph.Inline(listOf(FragmentPiece.Text("b"))),
        ).inOrder()
        assertThat(fragment.plainText()).isEqualTo("a\nb")
    }

    // ── 조각 불변식 ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun `조각 불변식 — 빈 문단 목록 · 빈 텍스트 · 줄바꿈 텍스트 · 표시 형식이 어긋난 수식은 만들 수 없다`() {
        assertThrows(IllegalArgumentException::class.java) { FlowFragment(emptyList()) }
        assertThrows(IllegalArgumentException::class.java) { FragmentPiece.Text("") }
        assertThrows(IllegalArgumentException::class.java) { FragmentPiece.Text("a\nb") }
        assertThrows(IllegalArgumentException::class.java) { FragmentPiece.Formula(blockPiece, plain) }
        assertThrows(IllegalArgumentException::class.java) { FragmentParagraph.BlockFormula(inlinePiece, plain) }
    }

    companion object {
        val FC: String = Run.FORMULA_CHAR.toString()
    }
}
