package com.starpiece.typen.presentation.shape.rendering

import android.graphics.Canvas
import android.graphics.Path
import android.util.LruCache
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.ShapeElement
import com.starpiece.typen.core.document.geometry.ElementTransform
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.presentation.image.rendering.ImageRendererImpl
import com.starpiece.typen.presentation.rendering.ColorSpaceHint
import com.starpiece.typen.presentation.rendering.RenderMediaContext
import com.starpiece.typen.presentation.rendering.RenderTarget
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.lang.ref.WeakReference
import com.starpiece.typen.core.document.testing.TestBodies

/**
 * 통합 회귀 + 매체 비회귀 oracle.
 *
 * pathCache 합성 key 격상이 리사이즈 stale 을 해소하는 동시에 **인접 동작·인접 매체를 회귀시키지 않음**을
 * 검증한다. 본 oracle 은 세 비회귀 축을 다룬다:
 *
 * - **T-IMAGE**: 이미지 렌더 경로는 [ShapeRendererImpl] 의 pathCache 를 경유하지 않으므로(Image 는
 *   [ImageRendererImpl] 의 별도 Bitmap 캐시를 referenceKey 로 키잉) Shape key 격상의 영향을 받지 않는다.
 *   ShapeRendererImpl 인스턴스가 ImageElement 와 무관하게 자기 pathCache 만 보유함을 구조적으로 확인한다.
 * - **T-MOVE / T-ROTATE**: 이동·회전은 geometry(vertices) 가 불변이고 [ElementTransform] 만 바뀐다.
 *   geometry 가 같으면 합성 key 가 같아 cache HIT → **Path 재생성 없음**(같은 합성 key → 도형당 단일
 *   엔트리, 매 프레임 Canvas matrix 만 적용). oracle 은 인스턴스 동일성을 단언하지 않고 key 불변 +
 *   단일 엔트리로 구조 관찰한다(referent GC 무관). 리사이즈만 geometry 를 바꾸므로 transform-only
 *   경로는 key 격상 후에도 무변경이다.
 * - **T-MEDIA**: PDF Export·Thumbnail 은 Editor 와 **별도 ShapeRendererImpl 인스턴스**(별도 pathCache)이고
 *   dpi 는 렌더 시점의 매체 문맥에서 온다. geometrySignature 입력이 **EMU 정수**(EMU→Pixel 변환 이전)라 서명은
 *   dpi 무관 → 같은 geometry 는 매체마다 같은 서명을 내고, 합성 key 는 id · 서명이 같고 **dpi 비트만** 다르다
 *   (경로가 dpi 로 환산된 결과라 dpi 가 key 에 든다). 본 oracle 이 측정하는 비회귀 불변식은 **EMU 정수 서명의
 *   dpi 무관 안정성**(한 매체 안에서 같은 geometry → 같은 key → 매 프레임 spurious cache miss·Path 재생성 강제
 *   없음) + **매체별 pathCache 도형당 1엔트리 격리**(cross-cache 오염 0)다.
 *   매체 간 실제 Path 픽셀 좌표는 `emuToPixel(dpi)` 로 매체마다 다르게 스케일되며(의도된 동작) 인스턴스마다
 *   자기 pathCache 를 보유하므로 Path 인스턴스 자체를 공유하지 않는다 — 픽셀 수준 매체 시각 동등성은 본 JVM
 *   oracle 의 측정 대상이 아니라 매체 파이프라인(render-output)의 결과다.
 *
 * **판별 방향 분업**: geometry 변화 → 서명 변화(다른 geometry = 다른 key)의 음의 판별력은
 * [ShapeRendererImplCacheKeyTest] 가 담당한다. 본 suite 는 그 위에서 transform-only·매체 간 key 안정(비회귀
 * 방향)만 검증하므로 자기-완결 판별기가 아니다 — 두 suite 가 상보적이다.
 *
 * private 멤버(cacheKey / geometrySignature / pathCache / currentKeyById)는 기존 회귀 suite
 * ([ShapeRendererImplCacheKeyTest] / [ShapeRendererImplPathBoundsRegressionTest])와 동일하게 reflection 으로
 * 관찰한다.
 */
@RunWith(RobolectricTestRunner::class)
class ShapeRendererImplMediaRegressionTest : BaseTest() {

    // 매체별 대표 DPI — Screen 320, PDF/Thumbnail 은 매체 SSoT 와 무관히 임의 다른 dpi 로 두어도
    // EMU 정수 서명이 같아야 한다(dpi 무관성 검증의 핵심).
    private val screenDpi = 320f
    private val pdfDpi = 72f
    private val thumbnailDpi = 96f

    private fun mediaContextFor(target: RenderTarget, dpi: Float) = RenderMediaContext(
        target = target,
        dpi = dpi,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
    )

    private fun rectShape(
        id: ElementId,
        left: Long,
        top: Long,
        right: Long,
        bottom: Long,
        transform: ElementTransform = ElementTransform.IDENTITY
    ): ShapeElement = ShapeRendererImplTestSupport.rectShape(id, left, top, right, bottom, transform)

    // ========== reflection accessor (공통 support 위임) ==========

    private fun cacheKey(renderer: ShapeRendererImpl, element: ShapeElement, dpi: Float = screenDpi): String =
        ShapeRendererImplTestSupport.cacheKey(renderer, element, dpi)

    private fun geometrySignature(renderer: ShapeRendererImpl, element: ShapeElement): String =
        ShapeRendererImplTestSupport.geometrySignature(renderer, element)

    private fun pathCache(renderer: ShapeRendererImpl): LruCache<String, WeakReference<Path>> =
        ShapeRendererImplTestSupport.pathCache(renderer)

    private fun currentKeyById(renderer: ShapeRendererImpl): HashMap<String, String> =
        ShapeRendererImplTestSupport.currentKeyById(renderer)

    // ========== T-IMAGE — Image 렌더는 ShapeRendererImpl pathCache 미경유 ==========

    /**
     * [ImageRendererImpl] 은 pathCache / currentKeyById 필드를 갖지 않는다. 이미지 렌더는
     * Shape 의 Path 캐시 경로와 구조적으로 분리되어 있으므로 Shape key 격상이 이미지에 영향을 줄 수 없다.
     */
    @Test
    fun `ImageRendererImpl 은 ShapeRendererImpl 의 pathCache currentKeyById 필드를 보유하지 않는다`() {
        val imageFields = ImageRendererImpl::class.java.declaredFields.map { it.name }.toSet()

        // Image 렌더 경로에는 Shape Path 캐시 식별자가 존재하지 않는다(pathCache 미경유 비회귀).
        assertThat(imageFields).doesNotContain("pathCache")
        assertThat(imageFields).doesNotContain("currentKeyById")
    }

    /**
     * Shape 도형을 리사이즈하며 연속 render 해도, 같은 ShapeRendererImpl 인스턴스의 pathCache 는 Shape
     * 엔트리만 보유하고 도형당 1엔트리를 유지한다(이미지가 같은 인스턴스 캐시에 끼어드는 일 없음).
     * Image 면역은 Shape 캐시와 Image 캐시가 별개 인스턴스·별개 키 공간이라는 구조에서 비롯된다 —
     * [ShapeRendererImpl] 에는 image 키 필드/경로가 0(별도 [ImageRendererImpl] 의 ImageBitmapCache 가
     * referenceKey 로 키잉)이므로 본 테스트는 ImageRendererImpl 을 동시 render 하지 않는 비-상호작용 증명이며,
     * Shape 측에서 관측 가능한 단정은 도형당 1엔트리 유지다.
     */
    @Test
    fun `Shape 리사이즈가 Shape pathCache 도형당 1엔트리를 유지한다`() {
        val renderer = ShapeRendererImpl()
        val canvas = Canvas()
        val id = ElementId.generate()

        // 리사이즈 다단계 — 매 단계 geometry 변화로 합성 key 가 달라지지만 도형당 1엔트리.
        renderer.render(canvas, rectShape(id, 0, 0, 914_400, 914_400), mediaContextFor(RenderTarget.Screen, screenDpi))
        renderer.render(canvas, rectShape(id, 0, 0, 1_828_800, 1_828_800), mediaContextFor(RenderTarget.Screen, screenDpi))

        // Shape pathCache 는 Shape 합성 key 만 보유(이미지 referenceKey 류 키가 끼어들 여지 없음).
        assertThat(pathCache(renderer).size()).isEqualTo(1)
        val latest = rectShape(id, 0, 0, 1_828_800, 1_828_800)
        assertThat(currentKeyById(renderer)[id.raw]).isEqualTo(cacheKey(renderer, latest))
    }

    // ========== T-MOVE / T-ROTATE — transform-only 경로 무변경 ==========

    /**
     * 이동(translate) — geometry 불변, [ElementTransform.offsetX]/offsetY 만 변경. 같은 geometry → 같은
     * 합성 key → cache HIT → Path 재생성 없음(매 프레임 Canvas matrix 만 적용). 리사이즈와 달리
     * transform-only 경로는 key 격상 후에도 Path 를 재생성하지 않는다.
     *
     * "재생성 없음" 은 GC-robust 하게 구조적으로 관찰한다: 두 render 사이 보조 맵 key 불변 + 도형당
     * 1엔트리(WeakReference wrapper 개수라 referent GC 와 무관) → "동일 key → 단일 엔트리 → 재생성 없음".
     */
    @Test
    fun `이동 transform 만 바뀌면 geometry 불변이라 같은 key 로 단일 엔트리를 유지한다`() {
        val renderer = ShapeRendererImpl()
        val canvas = Canvas()
        val id = ElementId.generate()

        val base = rectShape(id, 0, 0, 914_400, 914_400, transform = ElementTransform.IDENTITY)
        val moved = rectShape(
            id, 0, 0, 914_400, 914_400,
            transform = ElementTransform(offsetX = 500_000L, offsetY = 300_000L)
        )

        // geometry 가 동일하므로 transform 이 달라도 합성 key 는 같다(transform 은 key 에 포함되지 않음).
        assertThat(cacheKey(renderer, base)).isEqualTo(cacheKey(renderer, moved))

        renderer.render(canvas, base, mediaContextFor(RenderTarget.Screen, screenDpi))
        val keyAfterBase = currentKeyById(renderer)[id.raw]
        renderer.render(canvas, moved, mediaContextFor(RenderTarget.Screen, screenDpi))
        val keyAfterMove = currentKeyById(renderer)[id.raw]

        // 같은 key → cache HIT → 재생성 없음(GC-robust): 두 render 사이 보조 맵 key 불변.
        assertThat(keyAfterBase).isNotNull()
        assertThat(keyAfterMove).isEqualTo(keyAfterBase)
        // 도형당 1엔트리 유지(중복 put 없음).
        assertThat(pathCache(renderer).size()).isEqualTo(1)
    }

    /**
     * 회전(rotate) — geometry 불변, [ElementTransform.rotation] 만 변경. 이동과 동일하게 같은 geometry →
     * 같은 합성 key → cache HIT → Path 재생성 없음. 회전은 base Path 위 Canvas matrix 로만 적용된다.
     *
     * "재생성 없음" 은 GC-robust 하게 구조적으로 관찰한다: 두 render 사이 보조 맵 key 불변 + 도형당 1엔트리
     * (referent GC 무관).
     */
    @Test
    fun `회전 transform 만 바뀌면 geometry 불변이라 같은 key 로 단일 엔트리를 유지한다`() {
        val renderer = ShapeRendererImpl()
        val canvas = Canvas()
        val id = ElementId.generate()

        val base = rectShape(id, 0, 0, 914_400, 914_400, transform = ElementTransform.IDENTITY)
        val rotated = rectShape(
            id, 0, 0, 914_400, 914_400,
            transform = ElementTransform(rotation = 45f)
        )

        assertThat(cacheKey(renderer, base)).isEqualTo(cacheKey(renderer, rotated))

        renderer.render(canvas, base, mediaContextFor(RenderTarget.Screen, screenDpi))
        val keyAfterBase = currentKeyById(renderer)[id.raw]
        renderer.render(canvas, rotated, mediaContextFor(RenderTarget.Screen, screenDpi))
        val keyAfterRotate = currentKeyById(renderer)[id.raw]

        // 회전은 geometry 를 바꾸지 않으므로 cache HIT → 재생성 없음(GC-robust): key 불변.
        assertThat(keyAfterBase).isNotNull()
        assertThat(keyAfterRotate).isEqualTo(keyAfterBase)
        assertThat(pathCache(renderer).size()).isEqualTo(1)
    }

    // ========== T-MEDIA — 매체 간 같은 geometry = 같은 서명, key 는 dpi 비트만 다르다 ==========

    /**
     * geometrySignature 는 EMU 정수 좌표로 산출되므로 dpi 무관이다. Screen/PDF/Thumbnail 인스턴스가 서로 다른
     * 매체 dpi 로 같은 geometry 를 다루면 서명은 같고, 합성 key 는 id · 서명 부분이 같고 dpi 비트만 다르다 — 매체
     * 사이에 경로를 섞어 쓰지 않는다. 매체별 Path 픽셀 좌표는 `emuToPixel(dpi)` 로 다르게 스케일되며 인스턴스마다
     * 별도 pathCache 라 Path 인스턴스는 공유하지 않는다.
     */
    @Test
    fun `geometrySignature 는 매체별 dpi 가 달라도 같고 cacheKey 는 dpi 비트만 다르다`() {
        val screenRenderer = ShapeRendererImpl()
        val pdfRenderer = ShapeRendererImpl()
        val thumbnailRenderer = ShapeRendererImpl()

        val id = ElementId.generate()
        val shape = rectShape(id, 0, 0, 1_828_800, 914_400)

        val screenSig = geometrySignature(screenRenderer, shape)
        val pdfSig = geometrySignature(pdfRenderer, shape)
        val thumbnailSig = geometrySignature(thumbnailRenderer, shape)

        // EMU 정수 입력 → dpi 무관 → 세 매체 서명 동일.
        assertThat(pdfSig).isEqualTo(screenSig)
        assertThat(thumbnailSig).isEqualTo(screenSig)

        // 합성 key — id · 서명 접두는 같고 dpi 비트만 다르다.
        val screenKey = cacheKey(screenRenderer, shape, screenDpi)
        val pdfKey = cacheKey(pdfRenderer, shape, pdfDpi)
        val thumbnailKey = cacheKey(thumbnailRenderer, shape, thumbnailDpi)
        assertThat(pdfKey.substringBeforeLast('#')).isEqualTo(screenKey.substringBeforeLast('#'))
        assertThat(thumbnailKey.substringBeforeLast('#')).isEqualTo(screenKey.substringBeforeLast('#'))
        assertThat(pdfKey).isNotEqualTo(screenKey)
        assertThat(thumbnailKey).isNotEqualTo(screenKey)
    }

    /**
     * 매체별 인스턴스가 같은 도형을 committed render(1회) 하면, 각 인스턴스 pathCache 의 현재 key 는 id · 서명
     * 접두가 같고 그 매체 문맥의 dpi 비트만 다르다 — PDF Export·Thumbnail 이 Editor 와 같은 key 구조로 캐싱한다
     * (**매체 간 서명 안정성 + 도형당 1엔트리 격리** — cross-cache 오염 0). 인스턴스마다 별도 pathCache 라 Path
     * 인스턴스 자체는 공유하지 않으며, 매체 픽셀 시각 동등성은 본 oracle 의 측정 대상이 아니다.
     */
    @Test
    fun `같은 도형을 매체별 인스턴스로 render 하면 각 pathCache 의 현재 key 가 dpi 비트만 다르다`() {
        val screenRenderer = ShapeRendererImpl()
        val pdfRenderer = ShapeRendererImpl()
        val thumbnailRenderer = ShapeRendererImpl()
        val canvas = Canvas()

        val id = ElementId.generate()
        val shape = rectShape(id, 0, 0, 1_828_800, 914_400)

        // 각 매체가 committed geometry 를 1회 render.
        screenRenderer.render(canvas, shape, mediaContextFor(RenderTarget.Screen, screenDpi))
        pdfRenderer.render(canvas, shape, mediaContextFor(RenderTarget.Pdf, pdfDpi))
        thumbnailRenderer.render(canvas, shape, mediaContextFor(RenderTarget.Thumbnail, thumbnailDpi))

        val screenKey = currentKeyById(screenRenderer)[id.raw]
        val pdfKey = currentKeyById(pdfRenderer)[id.raw]
        val thumbnailKey = currentKeyById(thumbnailRenderer)[id.raw]

        assertThat(screenKey).isNotNull()
        // 같은 geometry = 같은 id · 서명 접두, 매체 문맥 dpi 비트만 다르다.
        assertThat(pdfKey!!.substringBeforeLast('#')).isEqualTo(screenKey!!.substringBeforeLast('#'))
        assertThat(thumbnailKey!!.substringBeforeLast('#')).isEqualTo(screenKey.substringBeforeLast('#'))
        assertThat(screenKey).isEqualTo(cacheKey(screenRenderer, shape, screenDpi))
        assertThat(pdfKey).isEqualTo(cacheKey(pdfRenderer, shape, pdfDpi))
        assertThat(thumbnailKey).isEqualTo(cacheKey(thumbnailRenderer, shape, thumbnailDpi))

        // 각 인스턴스는 자기 pathCache 에 도형당 1엔트리만 보유(매체 간 cross-cache 오염 0).
        assertThat(pathCache(screenRenderer).size()).isEqualTo(1)
        assertThat(pathCache(pdfRenderer).size()).isEqualTo(1)
        assertThat(pathCache(thumbnailRenderer).size()).isEqualTo(1)
    }
}
