package com.starpiece.docunote.presentation.image.rendering

import android.graphics.Canvas
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.rendering.ColorSpaceHint
import com.starpiece.docunote.presentation.rendering.ImageRenderer as ImageRendererInterface
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [ImageRendererImpl] 단위 테스트 (DOCUNOTE-157 Stage 5).
 *
 * # 검증 매트릭스 (IRI-1 ~ IRI-3)
 *
 * | ID | 시나리오 | 검증 |
 * |:-:|---|---|
 * | **IRI-1** | ImageRenderer interface 구현 검증 | type assignable |
 * | **IRI-2** | render() → module-internal renderImageElement() 위임 (UDQ-6 = C) | mockk verify |
 * | **IRI-3** | render() 매 호출마다 module-internal 위임 1 회 호출 | verify(exactly = 1) |
 *
 * # UDQ-6 = C 정합
 *
 * 본 테스트는 신규 interface method ([ImageRendererInterface.render]) 가 module-internal
 * `presentation.image.rendering.ImageRenderer.renderImageElement` 에 위임되는지 검증한다.
 * module-internal 알고리즘 (Bitmap 캐시 / placeholder fallback / transform 적용) 의 결정론은
 * 본 테스트 영역 외.
 *
 * @see ImageRendererImpl
 * @see ImageRendererInterface
 * @see com.starpiece.docunote.presentation.image.rendering.ImageRenderer
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class ImageRendererImplTest : BaseTest() {

    /**
     * IRI-1: [ImageRendererImpl] 가 신규 [ImageRendererInterface] interface 를 구현함.
     */
    @Test
    fun iri1_implementsImageRendererInterface() {
        val delegate = mockk<ImageRenderer>(relaxed = true)
        val renderer: ImageRendererInterface = ImageRendererImpl(delegate = delegate)
        assertThat(renderer).isInstanceOf(ImageRendererImpl::class.java)
    }

    /**
     * IRI-2: render() 호출 시 module-internal renderImageElement() 에 위임.
     */
    @Test
    fun iri2_render_delegatesToModuleInternalRenderer() {
        val delegate = mockk<ImageRenderer>(relaxed = true)
        val renderer: ImageRendererInterface = ImageRendererImpl(delegate = delegate)
        val canvas = mockk<Canvas>(relaxed = true)
        val element = makeImageElement()

        renderer.render(canvas, element, makeMediaContext())

        verify(exactly = 1) { delegate.renderImageElement(canvas, element) }
    }

    /**
     * IRI-3: 본 인스턴스의 render() 호출 횟수만큼 module-internal 위임 호출 수가 일치.
     */
    @Test
    fun iri3_render_calledMultipleTimes_delegatesPerCall() {
        val delegate = mockk<ImageRenderer>(relaxed = true)
        val renderer: ImageRendererInterface = ImageRendererImpl(delegate = delegate)
        val canvas = mockk<Canvas>(relaxed = true)
        val element = makeImageElement()
        val mediaContext = makeMediaContext()

        renderer.render(canvas, element, mediaContext)
        renderer.render(canvas, element, mediaContext)
        renderer.render(canvas, element, mediaContext)

        verify(exactly = 3) { delegate.renderImageElement(canvas, element) }
    }

    // ==================== Test fixtures ====================

    private fun makeMediaContext(): RenderMediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 320f,
        clipBounds = null,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB
    )

    private fun makeImageElement(): ImageElement = ImageElement(
        id = ElementId("image-1"),
        bounds = RectEMU(0, 0, 100_000, 100_000),
        zOrder = 0,
        referenceKey = "media/image-1.png",
        mimeType = "image/png"
    )
}
