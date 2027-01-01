package com.starpiece.typen.presentation.compose.screens.input

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.element.LassoOutcome
import com.starpiece.typen.application.viewmodel.element.LassoSelectionController
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.core.rendering.PageLocalHit
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.presentation.compose.screens.editor.PageNavigationGuardHarness
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test

/**
 * 올가미 경로의 상태 — 처리기만 부른다. 고르기 · 해제 · 메뉴의 갈림은 실 입력 레이어 테스트(`LassoRoutingTest`)가 잰다.
 *
 * 문서는 400 × 900 px 한 쪽(dpi 160)이라 1 px = 5,715 EMU 다.
 */
class LassoInputHandlerTest : BaseTest() {

    private val document: Document = PageNavigationGuardHarness.buildStaticDocument(1)
    private val pageId = document.pages.first().id
    private val mapping = testMapping({ document }, ViewportManagerImpl(PageFlowAxis.VERTICAL), dpi = 160f)
    private val selected = mutableListOf<List<PointEMU>>()
    private val lasso = mockk<LassoSelectionController>(relaxed = true) {
        every { selectByLasso(any(), any(), any()) } answers {
            selected += secondArg<List<PointEMU>>().toList()
            LassoOutcome.None
        }
    }
    private val handler = testLassoHandler(mapping, lasso, touchSlop = 18f)

    @Test
    fun `두 번째 올가미의 점에 앞 올가미의 점이 섞이지 않는다`() {
        drawDown(fromY = 100f, toY = 200f)
        drawDown(fromY = 300f, toY = 400f)

        // y 300 · 400 px × 5,715.
        assertThat(selected.last().map { it.y.value }).containsExactly(1_714_500L, 2_286_000L).inOrder()
    }

    @Test
    fun `앞 올가미의 길이가 넘어오지 않아 짧은 올가미는 고르지 않는다`() {
        drawDown(fromY = 100f, toY = 200f)
        drawDown(fromY = 300f, toY = 310f)

        assertThat(selected).hasSize(1)
        verify(exactly = 1) { lasso.selectNothing() }
    }

    private fun drawDown(fromY: Float, toY: Float) {
        handler.start(PageLocalHit(pageId, PointEMU(Emu(1_143_000L), Emu((fromY * 5_715f).toLong()))), drawingSample(200f, fromY), undecided = false)
        handler.move(drawingSample(200f, toY))
        handler.release(drawingSample(200f, toY), verdict = null)
    }
}
