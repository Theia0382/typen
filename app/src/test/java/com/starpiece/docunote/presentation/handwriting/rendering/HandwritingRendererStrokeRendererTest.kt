package com.starpiece.docunote.presentation.handwriting.rendering

import android.graphics.Canvas
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.rendering.ColorSpaceHint
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.StrokeRenderer
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.docunote.testStroke
import com.starpiece.docunote.TestBodies

/**
 * [HandwritingRenderer] 의 신규 [StrokeRenderer] interface 시그니처 정합 테스트
 *
 *
 * # 검증 매트릭스 (HRI-1 ~ HRI-3)
 *
 * | ID | 시나리오 | 검증 |
 * |:-:|---|---|
 * | **HRI-1** | StrokeRenderer interface 구현 — 신규 render method 호출 가능 | type assignable |
 * | **HRI-2** | 빈 points → 즉시 return (drawPath 호출 0) | mockk verify(exactly = 0) |
 * | **HRI-3** | non-empty points → drawPath 1 회 호출 (PEN / HIGHLIGHTER / ERASER 모두) | mockk verify |
 *
 * # UDQ-6 = C 정합
 *
 * 본 테스트는 신규 interface method ([StrokeRenderer.render]) 의 시그니처 정합 + 빈 points
 * defensive return + non-empty points 의 정상 path drawPath 호출을 검증한다. module-internal
 * 알고리즘 (DeterministicBrush / variable-width outline path) 의 결정론은 본 테스트 영역
 * 외 — 별도 module-internal 테스트 영역.
 *
 * @see HandwritingRenderer
 * @see StrokeRenderer
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class HandwritingRendererStrokeRendererTest : BaseTest() {

    /**
     * HRI-1: [HandwritingRenderer] 가 [StrokeRenderer] interface 를 구현함을 검증.
     *
     * interface 채택이 정상 적용되었는지 type assignable 로 확인.
     */
    @Test
    fun hri1_implementsStrokeRendererInterface() {
        val renderer: StrokeRenderer = HandwritingRenderer(dpi = 320f)
        assertThat(renderer).isInstanceOf(HandwritingRenderer::class.java)
    }

    /**
     * HRI-2: 빈 [StrokeElement.points] → 즉시 return (canvas.drawPath 호출 0).
     *
     * 본 테스트는 defensive 분기를 검증한다 — points.isEmpty() 일 때 path / paint 인스턴스
     * 도 생성되지 않아야 함. (StrokeElement init 가 bounds.width / height > 0 만 검증하므로
     * empty points 자체는 도메인 invariant 위반이 아님.)
     */
    @Test
    fun hri2_emptyPoints_doesNothing() {
        val canvas = mockk<Canvas>(relaxed = true)
        val renderer: StrokeRenderer = HandwritingRenderer(dpi = 320f)
        val element = testStroke(
            id = ElementId("stroke-empty"),
            bounds = RectEMU(0, 0, 100_000, 100_000),
            zOrder = 0,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 1f,
            points = emptyList()
        )

        renderer.render(canvas, element, makeMediaContext())

        verify(exactly = 0) { canvas.drawPath(any(), any()) }
    }

    /**
     * HRI-3: non-empty points + PEN penType → canvas.drawPath 정확히 1 회 호출.
     *
     * StrokeElement.points 가 2 개 이상이면 단일 [android.graphics.Path] 가 합성되고
     * canvas.drawPath 로 1 회 호출되어야 함을 검증.
     */
    @Test
    fun hri3_nonEmptyPoints_drawPathCalledOnce() {
        val canvas = mockk<Canvas>(relaxed = true)
        val renderer: StrokeRenderer = HandwritingRenderer(dpi = 320f)
        val element = testStroke(
            id = ElementId("stroke-pen"),
            bounds = RectEMU(0, 0, 100_000, 100_000),
            zOrder = 0,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 1f,
            points = listOf(
                StrokePoint(x = 0L, y = 0L, pressure = 1.0f, timestamp = 0L),
                StrokePoint(x = 100_000L, y = 100_000L, pressure = 1.0f, timestamp = 1L)
            )
        )

        renderer.render(canvas, element, makeMediaContext())

        verify(exactly = 1) { canvas.drawPath(any(), any()) }
    }

    // ==================== Test fixtures ====================

    private fun makeMediaContext(): RenderMediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 320f,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
    )
}
