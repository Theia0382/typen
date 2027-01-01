package com.starpiece.typen.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.FormulaTarget
import com.starpiece.typen.domain.editor.LayoutBasis
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.presentation.compose.screens.editor.PageNavigationGuardHarness
import com.starpiece.typen.presentation.compose.screens.input.TapSession
import com.starpiece.typen.presentation.compose.screens.input.TextInputHandler
import com.starpiece.typen.presentation.compose.screens.input.recordingEditor
import com.starpiece.typen.presentation.compose.screens.input.testMapping
import com.starpiece.typen.presentation.compose.screens.input.testTextInputCallbacks
import com.starpiece.typen.presentation.compose.screens.input.testTextInputHandler
import com.starpiece.typen.presentation.compose.screens.input.touchUpAt
import org.junit.Test

/**
 * G7 — 수식 tap 판정([TextInputHandler.tap])이 페이지 사각형 밖(페이지 사이 간격 · 교차축 회색) tap 에서 수식을 내지 않는지
 * 가드한다. 사각형 밖 지점의 역변환 점은 page 변으로 clamp 되므로, 변에 닿은 수식이 있으면 사각형 밖 tap 이 그 수식을 짚을
 * 수 있다 — 그 tap 은 수식 편집을 열지 않고 텍스트 tap 의 사각형 밖 처분으로 가야 한다.
 *
 * fixture — [PageNavigationGuardHarness.buildStaticDocument] 2 페이지(각 400 × 900 px, dpi 160, 1 px = 5,715 EMU, 폭
 * 2,286,000 · 높이 5,143,500 EMU). 간격 1.5 mm = 54,000 EMU = 9.4488 px 라 1 쪽 아래 간격은 y [900, 909.4488), 1 쪽 띠 쪽
 * 절반은 y < 904.7244(수기 독립 리터럴). `TransformState.IDENTITY` + pivot (0, 0) — content px = screen px.
 *
 * 수식 질의([formulaAt])는 "1 쪽의 아래 변 또는 오른 변에서 2 px(11,430 EMU) 안" 에 수식이 있는 것으로 고정한다 — 여백 0
 * 페이지에서 가장자리에 닿은 수식을 흉내 낸다.
 */
class FormulaTapPageRectGateTest : BaseTest() {

    private val dpi = 160f
    private val document: Document = PageNavigationGuardHarness.buildStaticDocument(2)
    private val resolver = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    private val edgeFormula = FormulaTarget(ParagraphId.generate(), charOffset = 0)

    private val formulaAt: (PageId, PointEMU, LayoutBasis?) -> FormulaTarget? = { pageId, point, _ ->
        val onFirstPage = pageId == document.pages[0].id
        val nearBottom = point.y >= Emu(5_143_500L - 11_430L)
        val nearRight = point.x >= Emu(2_286_000L - 11_430L)
        if (onFirstPage && (nearBottom || nearRight)) edgeFormula else null
    }

    /** 이 지점의 tap 이 연 수식. 수식을 열지 않았으면 null. */
    private fun formulaAtScreen(x: Float, y: Float): FormulaTarget? {
        var opened: FormulaTarget? = null
        testTextInputHandler(
            mapping = testMapping({ document }, resolver, dpi),
            editing = recordingEditor(ExecutionOutcome.Success),
            callbacks = testTextInputCallbacks(formulaAt = formulaAt, onFormulaTapped = { opened = it })
        ).tap(PointPx(Px(x), Px(y)), touchUpAt(PointPx(Px(x), Px(y))), TapSession())
        return opened
    }

    @Test
    fun `G7 tap in the gap below an edge formula does not open the formula`() {
        // y 902 — 1 쪽 띠의 간격 안, 역변환 점은 1 쪽 아래 변(5,143,500)으로 clamp 되어 질의상 수식 자리다
        assertThat(formulaAtScreen(200f, 902f)).isNull()
    }

    @Test
    fun `G7 tap in the cross-axis gray beside an edge formula does not open the formula`() {
        // x 405 — 1 쪽 오른 변(400) 밖 교차축 회색, 역변환 점은 오른 변(2,286,000)으로 clamp 되어 질의상 수식 자리다
        assertThat(formulaAtScreen(405f, 500f)).isNull()
    }

    @Test
    fun `G7 contrast - tap on the edge formula inside the page opens it`() {
        assertThat(formulaAtScreen(200f, 899f)).isEqualTo(edgeFormula)
        assertThat(formulaAtScreen(399f, 500f)).isEqualTo(edgeFormula)
    }
}
