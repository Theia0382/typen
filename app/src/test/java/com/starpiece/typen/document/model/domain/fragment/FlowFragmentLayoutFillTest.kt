package com.starpiece.typen.document.model.domain.fragment

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.FormulaDiagnostic
import com.starpiece.typen.document.FormulaDisplay
import com.starpiece.typen.document.FormulaFailureKind
import com.starpiece.typen.document.FormulaFontIdentity
import com.starpiece.typen.document.FormulaLayout
import com.starpiece.typen.document.FormulaLayoutKey
import com.starpiece.typen.document.FormulaRequest
import com.starpiece.typen.document.FormulaTypesetResult
import com.starpiece.typen.document.FormulaTypesetter
import com.starpiece.typen.document.FormulaPiece
import com.starpiece.typen.document.TextFormat
import org.junit.Test
import com.starpiece.typen.document.model.FormulaLayoutFill
import com.starpiece.typen.document.FlowFragment
import com.starpiece.typen.document.FragmentParagraph
import com.starpiece.typen.document.FragmentPiece

/**
 * [FlowFragmentLayoutFill] — 붙여넣기 준비의 조각 결과 채움.
 *
 * 수식마다 조각에 실린 자기 서식의 글자 크기로 판정하고(ADR-0294), 결과가 없거나 무효인 것만 그 크기로 조판한다. 바뀐 수식이 없으면
 * 같은 인스턴스다.
 */
class FlowFragmentLayoutFillTest {

    private val small = TextFormat(fontSize = 22)
    private val big = TextFormat(fontSize = 40)

    private class Fonts(private val digest: String) : FormulaFontIdentity {
        override val fontDigest: String get() = digest
    }

    private class RecordingTypesetter(private val fail: Boolean = false) : FormulaTypesetter {
        val requests = mutableListOf<FormulaRequest>()
        override fun typeset(request: FormulaRequest): FormulaTypesetResult {
            requests += request
            return if (fail) {
                FormulaTypesetResult.Failure(FormulaFailureKind.SOURCE_ERROR, listOf(FormulaDiagnostic("e", null)))
            } else {
                FormulaTypesetResult.Success(layout(request.source, request.display, request.fontSizeHalfPoints, "font-now"))
            }
        }
    }

    private fun inlinePiece(source: String, layout: FormulaLayout?) = FormulaPiece(source, FormulaDisplay.INLINE, layout)
    private fun blockPiece(source: String, layout: FormulaLayout?) = FormulaPiece(source, FormulaDisplay.BLOCK, layout)

    @Test
    fun `결과가 자기 크기에서 유효한 조각은 조판하지 않고 같은 인스턴스다`() {
        val typesetter = RecordingTypesetter()
        val fragment = FlowFragment(
            listOf(
                FragmentParagraph.Inline(
                    listOf(
                        FragmentPiece.Text("a"),
                        FragmentPiece.Formula(inlinePiece("x", layout("x", FormulaDisplay.INLINE, 40, "font-now")), big)
                    )
                ),
                FragmentParagraph.BlockFormula(blockPiece("y", layout("y", FormulaDisplay.BLOCK, 22, "font-now")), small),
            )
        )

        val filled = FlowFragmentLayoutFill(FormulaLayoutFill.create(typesetter)).fillInvalid(fragment, Fonts("font-now"))

        assertThat(filled).isSameInstanceAs(fragment)
        assertThat(typesetter.requests).isEmpty()
    }

    @Test
    fun `결과가 없거나 무효인 수식만 자기 서식 크기로 조판해 채운다`() {
        val typesetter = RecordingTypesetter()
        val valid = inlinePiece("v", layout("v", FormulaDisplay.INLINE, 22, "font-now"))
        val fragment = FlowFragment(
            listOf(
                FragmentParagraph.Inline(
                    listOf(FragmentPiece.Formula(valid, small), FragmentPiece.Formula(inlinePiece("x", null), big))
                ),
                // 폰트가 바뀐 판에서 복사한 결과 — 키의 폰트 digest 가 지금과 다르다
                FragmentParagraph.BlockFormula(blockPiece("y", layout("y", FormulaDisplay.BLOCK, 22, "font-old")), small),
            )
        )

        val filled = FlowFragmentLayoutFill(FormulaLayoutFill.create(typesetter)).fillInvalid(fragment, Fonts("font-now"))

        assertThat(typesetter.requests).containsExactly(
            FormulaRequest("x", FormulaDisplay.INLINE, 40),
            FormulaRequest("y", FormulaDisplay.BLOCK, 22),
        ).inOrder()
        val inlinePieces = (filled.paragraphs[0] as FragmentParagraph.Inline).pieces
        assertThat((inlinePieces[0] as FragmentPiece.Formula).formula).isSameInstanceAs(valid)
        assertThat((inlinePieces[1] as FragmentPiece.Formula).formula.layout?.key?.fontSizeHalfPoints).isEqualTo(40)
        assertThat((inlinePieces[1] as FragmentPiece.Formula).format).isEqualTo(big)
        assertThat((filled.paragraphs[1] as FragmentParagraph.BlockFormula).formula.layout?.key?.fontDigest).isEqualTo("font-now")
    }

    @Test
    fun `조판에 실패하면 결과 없이 남고 결과 없던 수식은 같은 인스턴스다`() {
        val typesetter = RecordingTypesetter(fail = true)
        val fragment = FlowFragment(listOf(FragmentParagraph.Inline(listOf(FragmentPiece.Formula(inlinePiece("x", null), small)))))

        val filled = FlowFragmentLayoutFill(FormulaLayoutFill.create(typesetter)).fillInvalid(fragment, Fonts("font-now"))

        assertThat(typesetter.requests).hasSize(1)
        assertThat(filled).isSameInstanceAs(fragment)
    }

    private companion object {
        fun layout(source: String, display: FormulaDisplay, size: Int, fontDigest: String) = FormulaLayout(
            advance = Emu(1_000),
            ascent = Emu(500),
            descent = Emu(100),
            items = emptyList(),
            key = FormulaLayoutKey(FormulaPiece.sourceDigest(source), display, size, fontDigest, "typst 0.15.1"),
        )
    }
}
