package com.starpiece.typen.core.rendering.shape.rendering

import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.util.LruCache
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.core.rendering.ColorSpaceHint
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.RenderTarget
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.lang.ref.WeakReference
import com.starpiece.typen.document.model.domain.testing.TestBodies

/**
 * [ShapeRendererImpl] pathCache 합성 key 격상 단위 검증.
 *
 * 검증 대상:
 * - geometrySignature 결정성 — 같은 geometry 는 매번 같은 서명.
 * - geometrySignature 순서 민감성 — 정점 순서가 다르면 다른 서명.
 * - cacheKey 격상 — 같은 id·같은 geometry 는 같은 합성 key, 같은 id·다른 geometry 는 다른 합성 key.
 * - 단일 엔트리 — 같은 id 의 geometry 가 바뀌어 연속 render 되어도 pathCache 안 그 id 엔트리는 1개.
 *
 * geometrySignature / cacheKey 는 private 이므로 reflection 으로 호출하고, pathCache / currentKeyById
 * 는 private 필드이므로 reflection 으로 관찰한다.
 */
@RunWith(RobolectricTestRunner::class)
class ShapeRendererImplCacheKeyTest : BaseTest() {

    private val renderer = ShapeRendererImpl()

    private val mediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 320f,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
    )

    private fun rectShape(id: ElementId, left: Long, top: Long, right: Long, bottom: Long): ShapeElement =
        ShapeRendererImplTestSupport.rectShape(id, left, top, right, bottom)

    private fun polygonShape(id: ElementId, vertices: List<PointEMU>): ShapeElement =
        ShapeRendererImplTestSupport.polygonShape(id, vertices)

    private fun geometrySignature(element: ShapeElement): String =
        ShapeRendererImplTestSupport.geometrySignature(renderer, element)

    private fun cacheKey(element: ShapeElement, dpi: Float = 320f): String =
        ShapeRendererImplTestSupport.cacheKey(renderer, element, dpi)

    private fun pathCache(): LruCache<String, WeakReference<Path>> =
        ShapeRendererImplTestSupport.pathCache(renderer)

    private fun currentKeyById(): HashMap<String, String> =
        ShapeRendererImplTestSupport.currentKeyById(renderer)

    // ========== geometrySignature ==========

    @Test
    fun `geometrySignature 는 같은 geometry 에 대해 결정적이다`() {
        val id = ElementId.generate()
        val a = rectShape(id, 0, 0, 1000, 1000)
        val b = rectShape(id, 0, 0, 1000, 1000)

        // 같은 vertices → 같은 서명 (반복 산출도 동일).
        assertThat(geometrySignature(a)).isEqualTo(geometrySignature(b))
        assertThat(geometrySignature(a)).isEqualTo(geometrySignature(a))
    }

    @Test
    fun `geometrySignature 는 geometry 가 다르면 다른 서명을 산출한다`() {
        val id = ElementId.generate()
        val small = rectShape(id, 0, 0, 1000, 1000)
        val large = rectShape(id, 0, 0, 2000, 2000)

        // 리사이즈로 vertices 가 바뀐 경우 서명이 달라야 한다(stale HIT 차단의 핵심).
        assertThat(geometrySignature(small)).isNotEqualTo(geometrySignature(large))
    }

    @Test
    fun `geometrySignature 는 정점 순서에 민감하다`() {
        val id = ElementId.generate()
        val forward = polygonShape(
            id,
            listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(1000), Emu(0)), PointEMU(Emu(500), Emu(1000)))
        )
        val reordered = polygonShape(
            id,
            listOf(PointEMU(Emu(1000), Emu(0)), PointEMU(Emu(0), Emu(0)), PointEMU(Emu(500), Emu(1000)))
        )

        // 같은 점 집합이라도 순서가 다르면 서명이 달라야 한다(POLYGON 정점 순서 식별).
        assertThat(geometrySignature(forward)).isNotEqualTo(geometrySignature(reordered))
    }

    // ========== cacheKey ==========

    @Test
    fun `cacheKey 는 id 와 geometry 서명과 dpi 비트를 결합한다`() {
        val id = ElementId.generate()
        val element = rectShape(id, 0, 0, 1000, 1000)

        // 320f 의 IEEE 754 비트 = 0x43A00000 = 1134559232 (손계산 리터럴).
        assertThat(cacheKey(element, dpi = 320f)).isEqualTo("${id.raw}#${geometrySignature(element)}#1134559232")
    }

    /**
     * 같은 도형 · 같은 인스턴스라도 dpi 가 다르면 key 가 다르고, 경로는 그 dpi 로 환산된다 — 매체 문맥의 dpi 가
     * 바뀌면 이전 dpi 로 만든 경로를 내지 않는다. 사각형 (0,0)-(914,400, 914,400) EMU = 1 inch 정사각:
     * dpi 160 에서 우하단 (160, 160) px, 320 에서 (320, 320) px(손계산).
     */
    @Test
    fun `같은 도형을 dpi 160 320 160 으로 차례로 렌더하면 경로가 매번 그 dpi 로 환산된다`() {
        val id = ElementId.generate()
        val element = rectShape(id, 0, 0, 914_400, 914_400)

        assertThat(cacheKey(element, dpi = 160f)).isNotEqualTo(cacheKey(element, dpi = 320f))
        val bounds = listOf(160f, 320f, 160f).map { dpi ->
            RectF().also { ShapeRendererImplTestSupport.getOrCreatePath(renderer, element, dpi).computeBounds(it, true) }
        }
        assertThat(bounds[0].right).isEqualTo(160f)
        assertThat(bounds[0].bottom).isEqualTo(160f)
        assertThat(bounds[1].right).isEqualTo(320f)
        assertThat(bounds[1].bottom).isEqualTo(320f)
        assertThat(bounds[2].right).isEqualTo(160f)
        assertThat(bounds[2].bottom).isEqualTo(160f)
    }

    @Test
    fun `cacheKey 는 같은 id 같은 geometry 에 대해 같다`() {
        val id = ElementId.generate()
        val a = rectShape(id, 0, 0, 1000, 1000)
        val b = rectShape(id, 0, 0, 1000, 1000)

        assertThat(cacheKey(a)).isEqualTo(cacheKey(b))
    }

    @Test
    fun `cacheKey 는 같은 id 다른 geometry 에 대해 다르다`() {
        val id = ElementId.generate()
        val small = rectShape(id, 0, 0, 1000, 1000)
        val large = rectShape(id, 0, 0, 2000, 2000)

        // 같은 id 라도 geometry 변화 시 다른 key → 구조적 cache miss.
        assertThat(cacheKey(small)).isNotEqualTo(cacheKey(large))
    }

    // ========== 단일 엔트리 (도형당 1엔트리 가드) ==========

    @Test
    fun `같은 id 의 geometry 가 바뀌어 연속 render 되어도 pathCache 엔트리는 1개다`() {
        val id = ElementId.generate()
        val canvas = Canvas()

        renderer.render(canvas, rectShape(id, 0, 0, 1000, 1000), mediaContext)
        renderer.render(canvas, rectShape(id, 0, 0, 1500, 1500), mediaContext)
        renderer.render(canvas, rectShape(id, 0, 0, 2000, 2000), mediaContext)

        // 옛 합성 key 가 put 직전 명시 remove 되어 도형당 1엔트리만 남는다(LRU 오염 차단).
        assertThat(pathCache().size()).isEqualTo(1)
        // 보조 맵의 현재 key 가 최신 geometry 의 합성 key 와 정합한다.
        val latest = rectShape(id, 0, 0, 2000, 2000)
        assertThat(currentKeyById()[id.raw]).isEqualTo(cacheKey(latest))
        // 최신 key 아래 엔트리(WeakReference wrapper)가 존재한다 — wrapper 는 LruCache 가 강참조로
        // 보유하므로 referent GC 와 무관(GC-robust). 단일 엔트리 불변식 + key 정합과 함께
        // "동일 key → 단일 엔트리 → 재생성 없음" 을 구조적으로 인코딩한다(WeakReference.get() referent 미의존).
        assertThat(pathCache().get(cacheKey(latest))).isNotNull()
    }
}
