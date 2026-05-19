package com.starpiece.docunote.presentation.shape.rendering

import android.graphics.Canvas
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.rendering.ColorSpaceHint
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.ShapeRenderer as ShapeRendererInterface
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [ShapeRendererImpl] 단위 테스트 (DOCUNOTE-157 Stage 5).
 *
 * # 검증 매트릭스 (SRI-1 ~ SRI-3)
 *
 * | ID | 시나리오 | 검증 |
 * |:-:|---|---|
 * | **SRI-1** | ShapeRenderer interface 구현 검증 | type assignable |
 * | **SRI-2** | render() → module-internal renderShapeElement() 위임 (UDQ-6 = C) | mockk verify |
 * | **SRI-3** | render() 매 호출마다 module-internal 위임 1 회 호출 | verify(exactly = 1) |
 *
 * # UDQ-6 = C 정합
 *
 * 본 테스트는 신규 interface method ([ShapeRendererInterface.render]) 가 module-internal
 * `presentation.shape.rendering.ShapeRenderer.renderShapeElement` 에 위임되는지 검증한다.
 * module-internal 알고리즘 (Path 캐시 / DashPathEffect / 화살표 합성) 의 결정론은 본 테스트
 * 영역 외 — 별도 module-internal 테스트 영역.
 *
 * @see ShapeRendererImpl
 * @see ShapeRendererInterface
 * @see com.starpiece.docunote.presentation.shape.rendering.ShapeRenderer
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class ShapeRendererImplTest : BaseTest() {

    /**
     * SRI-1: [ShapeRendererImpl] 가 신규 [ShapeRendererInterface] interface 를 구현함.
     */
    @Test
    fun sri1_implementsShapeRendererInterface() {
        val delegate = mockk<ShapeRenderer>(relaxed = true)
        val renderer: ShapeRendererInterface = ShapeRendererImpl(delegate = delegate)
        assertThat(renderer).isInstanceOf(ShapeRendererImpl::class.java)
    }

    /**
     * SRI-2: render() 호출 시 module-internal renderShapeElement() 에 위임.
     */
    @Test
    fun sri2_render_delegatesToModuleInternalRenderer() {
        val delegate = mockk<ShapeRenderer>(relaxed = true)
        val renderer: ShapeRendererInterface = ShapeRendererImpl(delegate = delegate)
        val canvas = mockk<Canvas>(relaxed = true)
        val element = makeShapeElement()

        renderer.render(canvas, element, makeMediaContext())

        verify(exactly = 1) { delegate.renderShapeElement(canvas, element) }
    }

    /**
     * SRI-3: 본 인스턴스의 render() 호출 횟수만큼 module-internal 위임 호출 수가 일치.
     */
    @Test
    fun sri3_render_calledMultipleTimes_delegatesPerCall() {
        val delegate = mockk<ShapeRenderer>(relaxed = true)
        val renderer: ShapeRendererInterface = ShapeRendererImpl(delegate = delegate)
        val canvas = mockk<Canvas>(relaxed = true)
        val element = makeShapeElement()
        val mediaContext = makeMediaContext()

        renderer.render(canvas, element, mediaContext)
        renderer.render(canvas, element, mediaContext)
        renderer.render(canvas, element, mediaContext)

        verify(exactly = 3) { delegate.renderShapeElement(canvas, element) }
    }

    // ==================== Test fixtures ====================

    private fun makeMediaContext(): RenderMediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 320f,
        clipBounds = null,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB
    )

    private fun makeShapeElement(): ShapeElement = ShapeElement(
        id = ElementId("shape-1"),
        bounds = RectEMU(0, 0, 100_000, 100_000),
        zOrder = 0,
        shapeType = ShapeType.LINE,
        geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(0, 0),
                PointEMU(100_000, 100_000)
            )
        ),
        style = ShapeStyle.DEFAULT
    )
}
