package com.starpiece.typen.presentation.compose.screens.input

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.core.rendering.PageLocalHit
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.presentation.compose.screens.editor.PageNavigationGuardHarness
import com.starpiece.typen.presentation.gesture.FingerPenTouch
import io.mockk.every
import io.mockk.mockk
import org.junit.Test

/**
 * 획의 필압과 점 — 처리기만 부른다. 획의 시작 · 확정 · 거둠은 실 입력 레이어 테스트(`FingerPenGestureRoutingTest` 등)가 잰다.
 *
 * 문서는 400 × 900 px 한 쪽(dpi 160)이라 1 px = 5,715 EMU 다. 화면 (200, 300) 은 (1,143,000, 1,714,500) EMU 다.
 */
class PenInputHandlerTest : BaseTest() {

    private val document: Document = PageNavigationGuardHarness.buildStaticDocument(1)
    private val mapping = testMapping({ document }, ViewportManagerImpl(PageFlowAxis.VERTICAL), dpi = 160f)
    private val points = mutableListOf<StrokePoint>()
    private val handwriting = mockk<HandwritingViewModel>(relaxed = true) {
        every { startLiveStroke(any(), any()) } answers { points += arg<StrokePoint>(1) }
        every { continueLiveStroke(any()) } answers { points += firstArg<StrokePoint>() }
    }
    private val pen = PenInputHandler(mapping, handwriting, PenConfig())

    @Test
    fun `점이면 손 뗀 자리를 직전 필압으로 더한다`() {
        start(pressure = 0.5f)
        // 손 뗌 프레임의 필압은 0 이다.
        pen.release(drawingSample(200f, 300f, pressure = 0f), FingerPenTouch.Verdict.DOT)

        assertThat(points).hasSize(2)
        assertThat(points.last().x).isEqualTo(Emu(1_143_000L))
        assertThat(points.last().y).isEqualTo(Emu(1_714_500L))
        assertThat(points.last().pressure).isEqualTo(0.5f)
    }

    @Test
    fun `점이 아니면 손 뗌이 점을 더하지 않는다`() {
        start(pressure = 0.5f)
        pen.release(drawingSample(200f, 300f, pressure = 0f), FingerPenTouch.Verdict.INK)

        assertThat(points).hasSize(1)
    }

    @Test
    fun `필압은 0 과 1 사이로 자른다`() {
        start(pressure = 1.4f)
        pen.move(drawingSample(200f, 300f, pressure = -0.2f))

        assertThat(points.map { it.pressure }).containsExactly(1f, 0f).inOrder()
    }

    private fun start(pressure: Float) {
        val hit = PageLocalHit(document.pages.first().id, PointEMU(Emu(1_143_000L), Emu(571_500L)))
        pen.start(hit, drawingSample(200f, 100f, pressure), undecided = true)
    }
}
