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
 * [ShapeRendererImpl.currentKeyById] 자립 수명(self-bound) 단위 검증.
 *
 * 합성 key 가 [android.util.LruCache] 로 LRU-evict 되거나 명시 제거될 때 `entryRemoved` 훅이
 * 축출된 key 의 id prefix 를 파싱해 보조 맵 `currentKeyById` 를 self-prune 한다. 이로써 `currentKeyById`
 * 의 크기는 `pathCache` 의 live-id 집합에 묶여 `PATH_CACHE_SIZE`(100)를 상한으로 한다.
 *
 * 검증 대상:
 * - 수명 한계 — distinct-id 수가 상한을 넘으면 `currentKeyById` 도 상한(100)에 묶인다(무제한 누적 부재).
 * - 축출 정합 — 축출된 id 는 `currentKeyById` 에서 사라지고, 잔존 id 만 남는다.
 * - guard 보존 — 같은 id 의 geometry 변화로 옛 key 를 remove 해도 방금 갱신한 매핑은 지워지지 않는다.
 * - invalidatePath — 명시 무효화 시 두 맵에서 함께 제거된다(entryRemoved 재진입 무해).
 *
 * `pathCache` / `currentKeyById` 는 private 필드이므로 reflection 으로 관찰한다(공통 helper 추출은 이후
 * Stage 의 범위이며, 본 suite 는 자기 완결적으로 accessor 를 보유한다).
 */
@RunWith(RobolectricTestRunner::class)
class ShapeRendererImplCurrentKeyLifetimeTest : BaseTest() {

    private val renderer = ShapeRendererImpl(dpi = 320f)

    private val mediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 320f,
        dirtyRect = null,
        clipBounds = null,
        reservedColor = ColorSpaceHint.SRGB
    )

    /** [ShapeRendererImpl] 의 companion `PATH_CACHE_SIZE` 상수(=100) 를 reflection 으로 읽는다. */
    private val pathCacheSize: Int = run {
        val f = ShapeRendererImpl::class.java.getDeclaredField("PATH_CACHE_SIZE")
        f.isAccessible = true
        f.getInt(null)
    }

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

    // ========== 수명 한계 (self-bound) ==========

    @Test
    fun `distinct id 수가 상한을 넘으면 currentKeyById 도 상한에 묶인다`() {
        val canvas = Canvas()
        val overflow = pathCacheSize + 30
        val ids = (0 until overflow).map { ElementId.generate() }

        // 서로 다른 id 의 도형을 상한 초과로 연속 render → LRU 축출 발생.
        ids.forEachIndexed { i, id ->
            renderer.render(canvas, rectShape(id, 0, 0, 1000 + i.toLong(), 1000 + i.toLong()), mediaContext)
        }

        // pathCache 는 LRU 상한(100)에 묶인다.
        assertThat(pathCache().size()).isEqualTo(pathCacheSize)
        // entryRemoved self-prune 로 currentKeyById 도 상한에 묶인다(수정 전에는 overflow(130)까지 누적).
        assertThat(currentKeyById().size).isEqualTo(pathCacheSize)
    }

    @Test
    fun `축출된 id 는 currentKeyById 에서 사라지고 최근 id 만 남는다`() {
        val canvas = Canvas()
        val overflow = pathCacheSize + 30
        val ids = (0 until overflow).map { ElementId.generate() }

        ids.forEachIndexed { i, id ->
            renderer.render(canvas, rectShape(id, 0, 0, 1000 + i.toLong(), 1000 + i.toLong()), mediaContext)
        }

        // 재접근이 없으므로 가장 먼저 삽입된 30개가 LRU 축출된다.
        val evicted = ids.take(30)
        val live = ids.drop(30)
        evicted.forEach { id ->
            assertThat(currentKeyById()).doesNotContainKey(id.raw)
        }
        live.forEach { id ->
            assertThat(currentKeyById()).containsKey(id.raw)
        }
    }

    // ========== guard 보존 (geometry 변화 시 매핑 비손실) ==========

    @Test
    fun `같은 id 의 geometry 가 바뀌어도 방금 갱신한 매핑은 유지된다`() {
        val id = ElementId.generate()
        val canvas = Canvas()

        // 같은 id 의 geometry 를 연속 변화시키며 render → 옛 key 가 put 직후 remove 되며 entryRemoved 재진입.
        renderer.render(canvas, rectShape(id, 0, 0, 1000, 1000), mediaContext)
        renderer.render(canvas, rectShape(id, 0, 0, 1500, 1500), mediaContext)
        renderer.render(canvas, rectShape(id, 0, 0, 2000, 2000), mediaContext)

        // 옛 key 제거의 entryRemoved 가 신 key 매핑을 지우지 않아야 한다(guard: 보조 맵이 옛 key ≠ 신 key).
        assertThat(currentKeyById()).hasSize(1)
        val latest = rectShape(id, 0, 0, 2000, 2000)
        assertThat(currentKeyById()[id.raw]).isEqualTo(cacheKey(latest))
        assertThat(pathCache().size()).isEqualTo(1)
    }

    // ========== invalidatePath 동기 제거 ==========

    @Test
    fun `invalidatePath 는 두 맵에서 함께 제거하며 entryRemoved 재진입이 무해하다`() {
        val id = ElementId.generate()
        val canvas = Canvas()

        renderer.render(canvas, rectShape(id, 0, 0, 1000, 1000), mediaContext)
        assertThat(currentKeyById()).hasSize(1)

        renderer.invalidatePath(id)

        // invalidatePath 가 보조 맵을 먼저 지운 뒤 pathCache.remove → entryRemoved guard 는 이미 없는 id 라 no-op.
        assertThat(currentKeyById()).isEmpty()
        assertThat(pathCache().size()).isEqualTo(0)
    }
}
