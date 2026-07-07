package com.starpiece.docunote.presentation.shape.rendering

import android.graphics.Canvas
import android.graphics.Path
import android.util.LruCache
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.lang.ref.WeakReference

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

    private val renderer = ShapeRendererImpl(dpi = 320f)

    private val mediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 320f,
        dirtyRect = null,
        clipBounds = null,
        reservedColor = ColorSpaceHint.SRGB
    )

    private fun rectShape(
        id: ElementId,
        left: Long,
        top: Long,
        right: Long,
        bottom: Long
    ): ShapeElement = ShapeElement(
        id = id,
        bounds = RectEMU(left = left, top = top, right = right, bottom = bottom),
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(x = left, y = top),
                PointEMU(x = right, y = bottom)
            )
        ),
        style = ShapeStyle.DEFAULT
    )

    private fun polygonShape(id: ElementId, vertices: List<PointEMU>): ShapeElement = ShapeElement(
        id = id,
        bounds = ShapeGeometry(vertices).calculateBounds(),
        zOrder = 0,
        shapeType = ShapeType.POLYGON,
        geometry = ShapeGeometry(vertices),
        style = ShapeStyle.DEFAULT
    )

    private fun geometrySignature(element: ShapeElement): String {
        val m = ShapeRendererImpl::class.java
            .getDeclaredMethod("geometrySignature", ShapeElement::class.java)
        m.isAccessible = true
        return m.invoke(renderer, element) as String
    }

    private fun cacheKey(element: ShapeElement): String {
        val m = ShapeRendererImpl::class.java
            .getDeclaredMethod("cacheKey", ShapeElement::class.java)
        m.isAccessible = true
        return m.invoke(renderer, element) as String
    }

    @Suppress("UNCHECKED_CAST")
    private fun pathCache(): LruCache<String, WeakReference<Path>> {
        val field = ShapeRendererImpl::class.java.getDeclaredField("pathCache")
        field.isAccessible = true
        return field.get(renderer) as LruCache<String, WeakReference<Path>>
    }

    @Suppress("UNCHECKED_CAST")
    private fun currentKeyById(): HashMap<String, String> {
        val field = ShapeRendererImpl::class.java.getDeclaredField("currentKeyById")
        field.isAccessible = true
        return field.get(renderer) as HashMap<String, String>
    }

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
            listOf(PointEMU(0, 0), PointEMU(1000, 0), PointEMU(500, 1000))
        )
        val reordered = polygonShape(
            id,
            listOf(PointEMU(1000, 0), PointEMU(0, 0), PointEMU(500, 1000))
        )

        // 같은 점 집합이라도 순서가 다르면 서명이 달라야 한다(POLYGON 정점 순서 식별).
        assertThat(geometrySignature(forward)).isNotEqualTo(geometrySignature(reordered))
    }

    // ========== cacheKey ==========

    @Test
    fun `cacheKey 는 id 와 geometry 서명을 결합한다`() {
        val id = ElementId.generate()
        val element = rectShape(id, 0, 0, 1000, 1000)

        assertThat(cacheKey(element)).isEqualTo("${id.raw}#${geometrySignature(element)}")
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
