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
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.presentation.compose.screens.editor.PageNavigationGuardHarness
import com.starpiece.typen.presentation.gesture.FingerPenTouch
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import com.starpiece.typen.document.Pt

/**
 * 지우개 그리기의 상태 — 처리기만 부른다. 미루기 · 재생 · 버림의 기본 동작은 실 입력 레이어 테스트
 * (`DrawPathTwoFingerYieldTest` · `FingerPenGestureRoutingTest`)가 잰다.
 *
 * 문서는 400 × 900 px 한 쪽(dpi 160)이라 1 px = 5,715 EMU 다.
 */
class EraserInputHandlerTest : BaseTest() {

    private val document: Document = PageNavigationGuardHarness.buildStaticDocument(1)
    private val pageId = document.pages.first().id
    private val mapping = testMapping({ document }, ViewportManagerImpl(PageFlowAxis.VERTICAL), dpi = 160f)
    private val erasedY = mutableListOf<Long>()
    private val handwriting = mockk<HandwritingViewModel>(relaxed = true) {
        every { eraseStrokeElementsAt(any(), any(), any(), any()) } answers { erasedY += thirdArg<Long>() }
    }
    private val eraser = EraserInputHandler(mapping, handwriting)
        .configured(PenConfig(penType = PenType.ERASER, baseWidth = Pt(10f)))

    @Test
    fun `앞 그리기가 끝나지 않은 채 다시 시작해도 미룬 지우기가 넘어오지 않는다`() {
        start(y = 100f, undecided = true)
        eraser.move(drawingSample(200f, 110f))

        start(y = 300f, undecided = true)
        eraser.release(drawingSample(200f, 300f), FingerPenTouch.Verdict.DOT)

        // 300 px × 5,715 — 앞의 100 px · 110 px 지점(571,500 · 628,650)은 없다.
        assertThat(erasedY).containsExactly(1_714_500L)
    }

    @Test
    fun `판정을 기다리던 그리기 뒤에 바로 지우는 그리기를 시작하면 미루지 않는다`() {
        start(y = 100f, undecided = true)
        eraser.cancel()

        start(y = 300f, undecided = false)

        assertThat(erasedY).containsExactly(1_714_500L)
    }

    private fun start(y: Float, undecided: Boolean) {
        val hit = PageLocalHit(pageId, PointEMU(Emu(1_143_000L), Emu((y * 5_715f).toLong())))
        eraser.start(hit, drawingSample(200f, y), undecided)
    }
}
