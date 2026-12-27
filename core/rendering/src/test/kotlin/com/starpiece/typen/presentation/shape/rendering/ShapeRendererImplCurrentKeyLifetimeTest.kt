package com.starpiece.typen.presentation.shape.rendering

import android.graphics.Canvas
import android.graphics.Path
import android.util.LruCache
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.ShapeElement
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.presentation.rendering.ColorSpaceHint
import com.starpiece.typen.presentation.rendering.RenderMediaContext
import com.starpiece.typen.presentation.rendering.RenderTarget
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.lang.ref.WeakReference
import com.starpiece.typen.core.document.testing.TestBodies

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
 * - guard 보존(remove 경로) — 같은 id 의 geometry 변화로 옛 key 를 remove 해도 방금 갱신한 매핑은 지워지지 않는다.
 * - guard 보존(replace 경로) — 같은 key 로 재 put(newValue != null) 시 보조 맵 매핑이 보존된다.
 * - invalidatePath — 명시 무효화 시 두 맵에서 함께 제거된다(entryRemoved 재진입 무해).
 *
 * `pathCache` / `currentKeyById` / `cacheKey` / `PATH_CACHE_SIZE` 는 private 이므로
 * [ShapeRendererImplTestSupport] 의 공통 reflection accessor 로 관찰한다.
 */
@RunWith(RobolectricTestRunner::class)
class ShapeRendererImplCurrentKeyLifetimeTest : BaseTest() {

    private val renderer = ShapeRendererImpl()

    private val mediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 320f,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
    )

    /** [ShapeRendererImpl] 의 companion `PATH_CACHE_SIZE` 상수(=100). */
    private val pathCacheSize: Int = ShapeRendererImplTestSupport.pathCacheSize()

    /** overflow 마진 = LRU 축출될 최고참 id 개수. overflow 계산과 take/drop 분할이 공유하는 단일 출처. */
    private val evictedCount = 30

    private fun rectShape(id: ElementId, left: Long, top: Long, right: Long, bottom: Long): ShapeElement =
        ShapeRendererImplTestSupport.rectShape(id, left, top, right, bottom)

    private fun cacheKey(element: ShapeElement): String =
        ShapeRendererImplTestSupport.cacheKey(renderer, element, 320f)

    private fun pathCache(): LruCache<String, WeakReference<Path>> =
        ShapeRendererImplTestSupport.pathCache(renderer)

    private fun currentKeyById(): HashMap<String, String> =
        ShapeRendererImplTestSupport.currentKeyById(renderer)

    // ========== 수명 한계 (self-bound) ==========

    @Test
    fun `distinct id 수가 상한을 넘으면 currentKeyById 도 상한에 묶인다`() {
        val canvas = Canvas()
        val overflow = pathCacheSize + evictedCount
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
        val overflow = pathCacheSize + evictedCount
        val ids = (0 until overflow).map { ElementId.generate() }

        ids.forEachIndexed { i, id ->
            renderer.render(canvas, rectShape(id, 0, 0, 1000 + i.toLong(), 1000 + i.toLong()), mediaContext)
        }

        // 재접근이 없으므로 가장 먼저 삽입된 evictedCount 개가 LRU 축출된다.
        val evicted = ids.take(evictedCount)
        val live = ids.drop(evictedCount)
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

    /**
     * 같은 key 로 재 put(replace, newValue != null) 시 보조 맵 매핑이 보존된다.
     *
     * `newValue == null` guard 가 방어하는 정확한 경로 — GC 로 referent 가 회수된 뒤 같은 key·같은 도형의
     * Path 를 재생성해 재적재하면 `entryRemoved(evicted=false, key, old, newValue != null)` 가 발화한다.
     * 이때 보조 맵을 지우면 LIVE 도형의 매핑이 유실되므로 guard 가 이 분기를 제외한다. LRU/명시 remove
     * 두 테스트는 모두 `newValue == null` 만 발화하므로 이 replace 경로가 미검증이었다 — guard 를
     * `if (true)` 로 변조하면 본 테스트가 RED 로 관측한다.
     */
    @Test
    fun `같은 key 로 재 put 시 newValue not null guard 가 매핑을 보존한다`() {
        val id = ElementId.generate()
        val canvas = Canvas()
        val shape = rectShape(id, 0, 0, 1000, 1000)

        renderer.render(canvas, shape, mediaContext)
        val key = cacheKey(shape)
        assertThat(currentKeyById()[id.raw]).isEqualTo(key)

        // 같은 key 로 재 put → entryRemoved(evicted=false, key, old, newValue != null) 발화(replace 경로).
        pathCache().put(key, WeakReference(Path()))

        // guard(newValue == null 제외) 로 LIVE 도형 매핑이 보존된다.
        assertThat(currentKeyById()[id.raw]).isEqualTo(key)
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
