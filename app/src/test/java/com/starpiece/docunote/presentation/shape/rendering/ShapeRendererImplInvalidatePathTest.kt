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
 * [ShapeRendererImpl.invalidatePath] pathCache evict 계약 검증 (F1#3 / D3-c).
 *
 * 검증 범위:
 * - render 호출이 element id 기준으로 Path 를 pathCache 에 적재한다.
 * - invalidatePath(id) 가 해당 id 캐시 항목을 결정적으로 제거한다 (WeakReference GC 무관).
 * - evict 후 재 render 가 신 Path 인스턴스를 재생성한다 (stale 0).
 * - invalidatePath 는 멱등이다 — 항목 부재 / 반복 호출 모두 no-op safe (R5).
 *
 * pathCache 는 private 이므로 reflection 으로 evict 결과를 직접 관찰한다.
 */
@RunWith(RobolectricTestRunner::class)
class ShapeRendererImplInvalidatePathTest : BaseTest() {

    private val renderer = ShapeRendererImpl(dpi = 320f)

    private val mediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 320f,
        dirtyRect = null,
        clipBounds = null,
        reservedColor = ColorSpaceHint.SRGB
    )

    private fun shape(
        id: ElementId,
        bounds: RectEMU = RectEMU(left = 0, top = 0, right = 1000, bottom = 1000)
    ): ShapeElement = ShapeElement(
        id = id,
        bounds = bounds,
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(x = bounds.left, y = bounds.top),
                PointEMU(x = bounds.right, y = bounds.bottom)
            )
        ),
        style = ShapeStyle.DEFAULT
    )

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

    /**
     * 합성 key 정합 — pathCache key 가 "${id.raw}#${geometrySignature}" 이므로 id 단독으로는 조회 불가.
     * 보조 맵 currentKeyById 에서 해당 id 의 현재 합성 key 를 얻어 pathCache 를 조회한다.
     * id 가 보조 맵에 없으면(미적재 / evict 됨) null 을 반환한다.
     */
    private fun cachedPathForId(id: ElementId): Path? {
        val key = currentKeyById()[id.raw] ?: return null
        return pathCache().get(key)?.get()
    }

    @Test
    fun `render 후 invalidatePath 가 해당 id 캐시 항목을 제거한다`() {
        val id = ElementId.generate()
        val canvas = Canvas()

        renderer.render(canvas, shape(id), mediaContext)
        // render 가 getOrCreatePath 로 캐시 적재 (합성 key). GC-robust: 보조 맵 매핑 + LruCache 엔트리
        // (WeakReference wrapper) 존재로 적재를 관찰 — referent GC 와 무관.
        val key = requireNotNull(currentKeyById()[id.raw]) { "render 후 보조 맵에 id 매핑이 있어야 한다" }
        assertThat(pathCache().get(key)).isNotNull()

        renderer.invalidatePath(id)

        // evict 후 항목 부재 (WeakReference GC 와 무관한 결정적 제거, 보조 맵도 동기 제거).
        assertThat(cachedPathForId(id)).isNull()
    }

    @Test
    fun `evict 후 재 render 가 신 Path 인스턴스를 재생성한다 (stale 0)`() {
        val id = ElementId.generate()
        val canvas = Canvas()

        renderer.render(canvas, shape(id), mediaContext)
        val first = cachedPathForId(id)
        // 첫 render 로 캐시 적재됨(GC-robust): 보조 맵 매핑 present — referent GC 미의존.
        assertThat(currentKeyById()[id.raw]).isNotNull()

        renderer.invalidatePath(id)
        renderer.render(canvas, shape(id), mediaContext)
        val second = cachedPathForId(id)

        // 재 render 로 캐시 재적재됨(GC-robust): 보조 맵 매핑 present.
        assertThat(currentKeyById()[id.raw]).isNotNull()
        // 동일 id 라도 evict 후엔 옛 인스턴스 재사용이 아니라 신규 생성.
        assertThat(second).isNotSameInstanceAs(first)
    }

    @Test
    fun `invalidatePath 는 캐시에 없는 id 에 대해 no-op 이다 (멱등성 R5)`() {
        val absent = ElementId.generate()

        // 적재 이력 없는 id evict — 예외 없이 안전.
        renderer.invalidatePath(absent)
        assertThat(cachedPathForId(absent)).isNull()
    }

    @Test
    fun `invalidatePath 반복 호출은 멱등이다 (R5)`() {
        val id = ElementId.generate()
        val canvas = Canvas()

        renderer.render(canvas, shape(id), mediaContext)
        renderer.invalidatePath(id)
        // 이미 제거된 id 재 evict — 예외 없이 항목 부재 유지.
        renderer.invalidatePath(id)
        renderer.invalidatePath(id)

        assertThat(cachedPathForId(id)).isNull()
    }

    @Test
    fun `다른 id evict 는 무관 id 캐시를 보존한다`() {
        val keep = ElementId.generate()
        val evict = ElementId.generate()
        val canvas = Canvas()

        renderer.render(canvas, shape(keep), mediaContext)
        renderer.render(canvas, shape(evict, RectEMU(left = 0, top = 0, right = 2000, bottom = 2000)), mediaContext)

        renderer.invalidatePath(evict)

        assertThat(cachedPathForId(evict)).isNull()
        // keep 매핑·엔트리는 보존(GC-robust): 보조 맵 매핑 present + 엔트리 wrapper 존재 — referent GC 무관.
        val keepKey = requireNotNull(currentKeyById()[keep.raw]) { "evict 후에도 keep 매핑은 보존되어야 한다" }
        assertThat(pathCache().get(keepKey)).isNotNull()
    }
}
