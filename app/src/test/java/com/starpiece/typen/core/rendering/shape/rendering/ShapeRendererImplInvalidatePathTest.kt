package com.starpiece.typen.core.rendering.shape.rendering

import android.graphics.Canvas
import android.graphics.Path
import android.util.LruCache
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.RectEMU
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

    private val renderer = ShapeRendererImpl()

    private val mediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 320f,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
    )

    private fun shape(
        id: ElementId,
        bounds: RectEMU = RectEMU(left = Emu(0), top = Emu(0), right = Emu(1000), bottom = Emu(1000))
    ): ShapeElement = ShapeRendererImplTestSupport.rectShape(
        id, bounds.left.value, bounds.top.value, bounds.right.value, bounds.bottom.value
    )

    private fun pathCache(): LruCache<String, WeakReference<Path>> =
        ShapeRendererImplTestSupport.pathCache(renderer)

    private fun currentKeyById(): HashMap<String, String> =
        ShapeRendererImplTestSupport.currentKeyById(renderer)

    private fun cachedPathForId(id: ElementId): Path? =
        ShapeRendererImplTestSupport.cachedPathForId(renderer, id)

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
        renderer.render(canvas, shape(evict, RectEMU(left = Emu(0), top = Emu(0), right = Emu(2000), bottom = Emu(2000))), mediaContext)

        renderer.invalidatePath(evict)

        assertThat(cachedPathForId(evict)).isNull()
        // keep 매핑·엔트리는 보존(GC-robust): 보조 맵 매핑 present + 엔트리 wrapper 존재 — referent GC 무관.
        val keepKey = requireNotNull(currentKeyById()[keep.raw]) { "evict 후에도 keep 매핑은 보존되어야 한다" }
        assertThat(pathCache().get(keepKey)).isNotNull()
    }
}
