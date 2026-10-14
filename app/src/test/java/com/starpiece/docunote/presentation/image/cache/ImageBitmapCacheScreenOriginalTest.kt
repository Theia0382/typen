package com.starpiece.docunote.presentation.image.cache

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.body.BodyKeys
import com.starpiece.docunote.domain.document.body.ImageLod
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.body.MemoryBodyStore
import com.starpiece.docunote.domain.image.model.MediaBytes
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * [ImageBitmapCache] 의 화면 원본 조회([ImageBitmapCache.screenOriginal])와 디코드 작업자 · 보존 범위 · 실패 기억 · 세션
 * 해제 경계.
 *
 * 작업자 디스패처를 [StandardTestDispatcher] 로 넣어 디코드 시점을 정한다 — `advanceUntilIdle` 전에는 작업자가 돌지 않는다.
 * 실 디코드(NATIVE 그래픽)와 실 크기로 본다. 4000 × 3000 원본은 긴 변 2048 로 줄어 2048 × 1536 ARGB_8888 =
 * 12,582,912 B 이고, 6 장(75,497,472 B)이면 LRU 상한 52,428,800 B 를 넘는다. 디코드 도중의 개입(세션 해제 · 같은 키
 * 재요청)은 [BitmapFactory.decodeStream] 을 static mock 으로 감싸 픽셀 디코드 직전에 넣고 실제 디코드는 원래대로 돈다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageBitmapCacheScreenOriginalTest : BaseTest() {

    private val dispatcher: TestDispatcher = StandardTestDispatcher()

    private fun runWorker() = dispatcher.scheduler.advanceUntilIdle()

    private fun key(name: String): MediaBodyKey = BodyKeys.interner().media("media/img-$name.png")

    private fun stats(cache: ImageBitmapCache, name: String): Any? = cache.getCacheStatistics()[name]

    @Test
    fun `전제 - 4000 x 3000 원본의 화면 비트맵은 12,582,912 바이트다`() {
        val cache = ImageBitmapCache(dispatcher)
        val bitmap = cache.get(key("premise"), LARGE)!!

        assertThat(bitmap.width).isEqualTo(2048)
        assertThat(bitmap.height).isEqualTo(1536)
        assertThat(bitmap.allocationByteCount).isEqualTo(12_582_912)
    }

    @Test
    fun `조회는 기다리지 않고 요청만 한다 - 작업자가 돌기 전에는 Pending 이고 돈 뒤에 Ready`() {
        val cache = ImageBitmapCache(dispatcher)
        val a = key("a")

        assertThat(cache.screenOriginal(a, SMALL, SESSION)).isEqualTo(ScreenOriginal.Pending)
        assertThat(stats(cache, "screenDecodes")).isEqualTo(0)

        runWorker()

        assertThat(cache.screenOriginal(a, SMALL, SESSION)).isInstanceOf(ScreenOriginal.Ready::class.java)
        assertThat(cache.readyEpoch.value).isEqualTo(1L)
    }

    @Test
    fun `같은 키의 요청은 진행 중인 것에 합친다`() {
        val cache = ImageBitmapCache(dispatcher)
        val a = key("a")

        cache.screenOriginal(a, SMALL, SESSION)
        cache.screenOriginal(a, SMALL, SESSION)
        runWorker()

        assertThat(stats(cache, "screenDecodes")).isEqualTo(1)
        assertWithMessage("새로 띄운 요청 수").that(stats(cache, "misses")).isEqualTo(1)
        assertThat(cache.screenOriginal(a, SMALL, SESSION)).isInstanceOf(ScreenOriginal.Ready::class.java)
    }

    @Test
    fun `디코드 중에 같은 키를 다시 요청하면 그 디코드에 합쳐 다시 디코드하지 않는다`() {
        val cache = ImageBitmapCache(dispatcher)
        val a = key("a")
        val duringDecode = mutableListOf<ScreenOriginal>()
        cache.screenOriginal(a, SMALL, SESSION)
        mockkStatic(BitmapFactory::class)
        try {
            // 첫 픽셀 디코드 직전에 같은 키를 다시 조회한다 — 작업자는 이미 시작 확인을 지났다
            every { BitmapFactory.decodeStream(any<InputStream>(), any(), any()) } answers {
                if (arg<BitmapFactory.Options?>(2)?.inJustDecodeBounds != true && duringDecode.isEmpty()) {
                    duringDecode += cache.screenOriginal(a, SMALL, SESSION)
                }
                callOriginal()
            }
            runWorker()
        } finally {
            unmockkStatic(BitmapFactory::class)
        }

        assertThat(duringDecode).containsExactly(ScreenOriginal.Pending)
        assertThat(stats(cache, "screenDecodes")).isEqualTo(1)
        assertThat(cache.screenOriginal(a, SMALL, SESSION)).isInstanceOf(ScreenOriginal.Ready::class.java)
    }

    @Test
    fun `대조 - 다른 키 두 개는 따로 디코드한다`() {
        val cache = ImageBitmapCache(dispatcher)

        cache.screenOriginal(key("a"), SMALL, SESSION)
        cache.screenOriginal(key("b"), SMALL, SESSION)
        runWorker()

        assertThat(stats(cache, "screenDecodes")).isEqualTo(2)
    }

    @Test
    fun `보존 범위의 원본 비트맵은 LRU 상한을 넘어도 밀려나지 않는다`() {
        val cache = ImageBitmapCache(dispatcher)
        val keys = (1..6).map { key("large-$it") }
        cache.retain(keys.toSet())

        keys.forEach { cache.screenOriginal(it, LARGE, SESSION) }
        runWorker()

        keys.forEach {
            assertWithMessage("보존 범위 원본 $it").that(cache.screenOriginal(it, LARGE, SESSION))
                .isInstanceOf(ScreenOriginal.Ready::class.java)
        }
        assertThat(stats(cache, "retainedSize")).isEqualTo(75_497_472)
        assertThat(stats(cache, "screenDecodes")).isEqualTo(6)
    }

    @Test
    fun `대조 - 보존 범위에서 빠진 비트맵은 LRU 로 돌아가 상한을 지킨다`() {
        val cache = ImageBitmapCache(dispatcher)
        val keys = (1..6).map { key("large-$it") }
        cache.retain(keys.toSet())
        keys.forEach { cache.screenOriginal(it, LARGE, SESSION) }
        runWorker()

        cache.retain(emptySet())

        assertThat(stats(cache, "retainedSize")).isEqualTo(0)
        assertThat(stats(cache, "size") as Int).isAtMost(52_428_800)
    }

    @Test
    fun `요청 뒤 보존 범위가 바뀌어 밖이 된 키는 디코드하지 않고 버린다`() {
        val cache = ImageBitmapCache(dispatcher)
        val a = key("a")
        val b = key("b")
        cache.retain(setOf(a, b))

        cache.screenOriginal(b, SMALL, SESSION)
        cache.retain(setOf(a))
        runWorker()

        assertThat(stats(cache, "screenDecodes")).isEqualTo(0)
        assertThat(cache.readyEpoch.value).isEqualTo(0L)
        assertThat(cache.screenOriginal(b, SMALL, SESSION)).isEqualTo(ScreenOriginal.Pending)
    }

    @Test
    fun `보존 범위가 바뀐 뒤 같은 키를 다시 요청하면 진행 중인 요청에 합쳐도 버리지 않는다`() {
        val cache = ImageBitmapCache(dispatcher)
        val a = key("a")
        val b = key("b")
        cache.retain(setOf(a, b))

        cache.screenOriginal(b, SMALL, SESSION)
        cache.retain(setOf(a))
        // 범위가 바뀐 뒤 B 를 다시 그린다 — 그 그리기 뒤의 범위 갱신은 아직 오지 않았다
        cache.screenOriginal(b, SMALL, SESSION)
        runWorker()

        assertThat(stats(cache, "screenDecodes")).isEqualTo(1)
        assertThat(cache.screenOriginal(b, SMALL, SESSION)).isInstanceOf(ScreenOriginal.Ready::class.java)
    }

    @Test
    fun `같은 보존 범위를 다시 받으면 범위가 바뀐 것이 아니라 범위 밖 요청도 버리지 않는다`() {
        val cache = ImageBitmapCache(dispatcher)
        val a = key("a")
        val b = key("b")
        cache.retain(setOf(a))

        cache.screenOriginal(b, SMALL, SESSION)
        cache.retain(setOf(a))
        runWorker()

        assertThat(stats(cache, "screenDecodes")).isEqualTo(1)
    }

    @Test
    fun `대조 - 보존 범위를 한 번도 받지 않은 캐시는 요청을 버리지 않는다`() {
        val cache = ImageBitmapCache(dispatcher)

        cache.screenOriginal(key("b"), SMALL, SESSION)
        runWorker()

        assertThat(stats(cache, "screenDecodes")).isEqualTo(1)
    }

    @Test
    fun `요청 뒤 보존 범위가 오지 않았으면 범위 밖 키도 디코드하고, 이어 범위에 들면 보존으로 옮긴다`() {
        val cache = ImageBitmapCache(dispatcher)
        val a = key("a")
        val b = key("large-b")
        cache.retain(setOf(a))

        cache.screenOriginal(b, LARGE, SESSION)
        runWorker()

        assertThat(stats(cache, "screenDecodes")).isEqualTo(1)
        assertThat(cache.screenOriginal(b, LARGE, SESSION)).isInstanceOf(ScreenOriginal.Ready::class.java)
        assertThat(stats(cache, "size")).isEqualTo(12_582_912)
        assertThat(stats(cache, "retainedSize")).isEqualTo(0)

        cache.retain(setOf(a, b))

        assertThat(stats(cache, "retainedSize")).isEqualTo(12_582_912)
        assertThat(stats(cache, "size")).isEqualTo(0)
    }

    @Test
    fun `손상 원본은 실패로 기억해 준비 신호를 한 번 올리고 다시 디코드하지 않는다`() {
        val cache = ImageBitmapCache(dispatcher)
        val broken = key("broken")

        cache.screenOriginal(broken, CORRUPT, SESSION)
        runWorker()

        assertThat(cache.readyEpoch.value).isEqualTo(1L)
        assertThat(cache.screenOriginal(broken, CORRUPT, SESSION)).isEqualTo(ScreenOriginal.Undecodable)
        runWorker()
        assertThat(stats(cache, "screenDecodes")).isEqualTo(1)
    }

    @Test
    fun `디코드 메모리 부족은 기억하지 않고 준비 신호도 올리지 않는다 - 다음 조회가 다시 요청한다`() {
        val cache = ImageBitmapCache(dispatcher)
        val a = key("a")
        mockkStatic(BitmapFactory::class)
        try {
            every { BitmapFactory.decodeStream(any<InputStream>(), any(), any()) } answers {
                val options = arg<BitmapFactory.Options?>(2)
                if (options?.inJustDecodeBounds == true) {
                    options.outWidth = 100
                    options.outHeight = 100
                    null
                } else {
                    throw OutOfMemoryError("simulated out-of-memory decode")
                }
            }
            cache.screenOriginal(a, SMALL, SESSION)
            runWorker()
        } finally {
            unmockkStatic(BitmapFactory::class)
        }

        assertThat(cache.readyEpoch.value).isEqualTo(0L)
        assertThat(cache.screenOriginal(a, SMALL, SESSION)).isEqualTo(ScreenOriginal.Pending)
        runWorker()
        assertThat(stats(cache, "screenDecodes")).isEqualTo(2)
        assertThat(cache.screenOriginal(a, SMALL, SESSION)).isInstanceOf(ScreenOriginal.Ready::class.java)
    }

    @Test
    fun `지금 세션의 해제 전에 낸 요청의 결과는 넣지 않는다`() {
        val cache = ImageBitmapCache(dispatcher)
        cache.begin(SESSION)
        val a = key("large-a")
        cache.retain(setOf(a))

        cache.screenOriginal(a, LARGE, SESSION)
        cache.release(SESSION)
        runWorker()

        assertWithMessage("해제 전 요청은 디코드하지 않는다").that(stats(cache, "screenDecodes")).isEqualTo(0)
        assertThat(stats(cache, "size")).isEqualTo(0)
        assertThat(stats(cache, "retainedSize")).isEqualTo(0)
        assertThat(cache.readyEpoch.value).isEqualTo(0L)
    }

    @Test
    fun `디코드 중에 지금 세션이 해제되면 그 결과는 넣지 않고 준비 신호도 올리지 않는다`() {
        val cache = ImageBitmapCache(dispatcher)
        cache.begin(SESSION)
        val a = key("large-a")
        cache.retain(setOf(a))
        cache.screenOriginal(a, LARGE, SESSION)
        mockkStatic(BitmapFactory::class)
        try {
            // 픽셀 디코드 직전에 해제한다 — 작업자는 이미 시작 확인을 지났다
            every { BitmapFactory.decodeStream(any<InputStream>(), any(), any()) } answers {
                if (arg<BitmapFactory.Options?>(2)?.inJustDecodeBounds != true) cache.release(SESSION)
                callOriginal()
            }
            runWorker()
        } finally {
            unmockkStatic(BitmapFactory::class)
        }

        assertWithMessage("디코드가 실제로 돌았다").that(stats(cache, "screenDecodes")).isEqualTo(1)
        assertThat(stats(cache, "size")).isEqualTo(0)
        assertThat(stats(cache, "retainedSize")).isEqualTo(0)
        assertThat(cache.readyEpoch.value).isEqualTo(0L)
    }

    @Test
    fun `대조 - 해제가 없으면 같은 요청이 준비된다`() {
        val cache = ImageBitmapCache(dispatcher)
        val a = key("large-a")
        cache.retain(setOf(a))

        cache.screenOriginal(a, LARGE, SESSION)
        runWorker()

        assertThat(cache.screenOriginal(a, LARGE, SESSION)).isInstanceOf(ScreenOriginal.Ready::class.java)
        assertThat(stats(cache, "retainedSize")).isEqualTo(12_582_912)
    }

    @Test
    fun `동기 조회는 실패를 기억하지 않는다 - 손상 원본을 두 번 디코드한다`() {
        val cache = ImageBitmapCache(dispatcher)
        val broken = key("broken")

        assertThat(cache.get(broken, CORRUPT)).isNull()
        assertThat(cache.get(broken, CORRUPT)).isNull()

        assertThat(stats(cache, "misses")).isEqualTo(2)
        assertThat(stats(cache, "screenDecodes")).isEqualTo(0)
    }

    @Test
    fun `준비 대기는 준비 · 손상 · 버림 어느 결말에도 끝난다`() = runTest {
        // 작업자는 테스트 스케줄러와 따로 돌린다 — 대기를 띄운(요청한) 뒤 작업자가 돌기 전에 보존 범위를 바꾼다
        val cache = ImageBitmapCache(dispatcher)
        val a = key("a")
        val b = key("broken")
        val c = key("c")
        cache.retain(setOf(a, b, c))

        val waiting = launch { cache.awaitDecoded(mapOf(a to SMALL, b to CORRUPT, c to SMALL), SESSION) }
        testScheduler.runCurrent()
        cache.retain(setOf(a, b))
        runWorker()
        testScheduler.advanceUntilIdle()

        assertThat(waiting.isCompleted).isTrue()
        assertThat(cache.screenOriginal(a, SMALL, SESSION)).isInstanceOf(ScreenOriginal.Ready::class.java)
        assertThat(cache.screenOriginal(b, CORRUPT, SESSION)).isEqualTo(ScreenOriginal.Undecodable)
        assertThat(cache.getCacheStatistics()["screenDecodes"]).isEqualTo(2)
    }

    // ── 편집 세션 표지 — 앞 세션의 해제가 다음 세션 시작 뒤에 오는 경우(외부 열기의 편집 화면 교체) ──────────────────

    @Test
    fun `앞 세션의 해제가 다음 세션 시작 뒤에 오면 다음 세션의 보존 범위와 진행 중 디코드를 둔다`() {
        val cache = ImageBitmapCache(dispatcher)
        val previous = MemoryBodyStore()
        val next = MemoryBodyStore()
        val shown = key("large-next")
        cache.begin(previous)
        cache.begin(next)
        cache.retain(setOf(shown))
        cache.screenOriginal(shown, LARGE, next)

        cache.release(previous)
        runWorker()

        assertThat(cache.screenOriginal(shown, LARGE, next)).isInstanceOf(ScreenOriginal.Ready::class.java)
        assertThat(stats(cache, "retainedSize")).isEqualTo(12_582_912)
        assertThat(cache.readyEpoch.value).isEqualTo(1L)
    }

    @Test
    fun `앞 세션의 해제는 그 세션이 낸 대기 요청을 디코드하지 않고 버린다`() {
        val cache = ImageBitmapCache(dispatcher)
        val previous = MemoryBodyStore()
        cache.begin(previous)
        cache.screenOriginal(key("large-previous"), LARGE, previous)
        cache.begin(NEXT_SESSION)

        cache.release(previous)
        runWorker()

        assertThat(stats(cache, "screenDecodes")).isEqualTo(0)
        assertThat(stats(cache, "size")).isEqualTo(0)
    }

    @Test
    fun `앞 세션의 해제가 그 세션 요청의 디코드 중에 오면 결과를 넣지 않고 준비 신호도 올리지 않는다`() {
        val cache = ImageBitmapCache(dispatcher)
        val previous = MemoryBodyStore()
        cache.begin(previous)
        cache.screenOriginal(key("large-previous"), LARGE, previous)
        cache.begin(NEXT_SESSION)
        mockkStatic(BitmapFactory::class)
        try {
            // 픽셀 디코드 직전에 앞 세션을 해제한다 — 작업자는 이미 시작 확인을 지났다
            every { BitmapFactory.decodeStream(any<InputStream>(), any(), any()) } answers {
                if (arg<BitmapFactory.Options?>(2)?.inJustDecodeBounds != true) cache.release(previous)
                callOriginal()
            }
            runWorker()
        } finally {
            unmockkStatic(BitmapFactory::class)
        }

        assertWithMessage("디코드가 실제로 돌았다").that(stats(cache, "screenDecodes")).isEqualTo(1)
        assertThat(stats(cache, "size")).isEqualTo(0)
        assertThat(cache.readyEpoch.value).isEqualTo(0L)
    }

    @Test
    fun `지금 세션의 해제는 보존 비트맵 · 보존 범위 · 실패 기억을 모두 놓는다`() {
        val cache = ImageBitmapCache(dispatcher)
        val session = MemoryBodyStore()
        val shown = key("large-shown")
        val broken = key("broken")
        cache.begin(session)
        cache.retain(setOf(shown))
        cache.screenOriginal(shown, LARGE, session)
        cache.screenOriginal(broken, CORRUPT, session)
        runWorker()
        assertThat(cache.screenOriginal(broken, CORRUPT, session)).isEqualTo(ScreenOriginal.Undecodable)

        cache.release(session)

        assertThat(stats(cache, "retainedSize")).isEqualTo(0)
        assertThat(cache.screenOriginal(shown, LARGE, session)).isEqualTo(ScreenOriginal.Pending)
        assertThat(cache.screenOriginal(broken, CORRUPT, session)).isNotEqualTo(ScreenOriginal.Undecodable)
    }

    @Test
    fun `앞 세션의 해제는 LRU 를 비우고 지금 보존 범위의 비트맵은 둔다`() {
        val cache = ImageBitmapCache(dispatcher)
        val previous = MemoryBodyStore()
        val next = MemoryBodyStore()
        val previousShown = key("large-previous")
        val nextShown = key("large-next")
        cache.begin(previous)
        cache.retain(setOf(previousShown))
        cache.screenOriginal(previousShown, LARGE, previous)
        runWorker()
        cache.begin(next)
        cache.retain(setOf(nextShown))
        cache.screenOriginal(nextShown, LARGE, next)
        runWorker()
        cache.getLod(key("lod"), LOD)
        assertWithMessage("전제 - 앞 세션 보존 비트맵과 LOD 가 LRU 에 있다").that(stats(cache, "size") as Int).isGreaterThan(0)

        cache.release(previous)

        assertThat(stats(cache, "size")).isEqualTo(0)
        assertThat(stats(cache, "retainedSize")).isEqualTo(12_582_912)
        assertThat(cache.screenOriginal(nextShown, LARGE, next)).isInstanceOf(ScreenOriginal.Ready::class.java)
    }

    @Test
    fun `대조 - 다음 세션이 보존 범위를 넘기기 전에 앞 세션이 해제되면 그 보존 비트맵은 아직 남는다`() {
        val cache = ImageBitmapCache(dispatcher)
        val previous = MemoryBodyStore()
        val previousShown = key("large-previous")
        cache.begin(previous)
        cache.retain(setOf(previousShown))
        cache.screenOriginal(previousShown, LARGE, previous)
        runWorker()
        cache.begin(NEXT_SESSION)

        cache.release(previous)

        assertThat(stats(cache, "retainedSize")).isEqualTo(12_582_912)
    }

    @Test
    fun `세션을 시작하지 않은 캐시의 해제는 모두 놓는다`() {
        val cache = ImageBitmapCache(dispatcher)
        val shown = key("large-shown")
        cache.retain(setOf(shown))
        cache.screenOriginal(shown, LARGE, SESSION)
        runWorker()

        cache.release(MemoryBodyStore())

        assertThat(stats(cache, "retainedSize")).isEqualTo(0)
        assertThat(stats(cache, "size")).isEqualTo(0)
    }

    private companion object {
        /** 세션 표지 하나만 쓰는 테스트의 표지 — 정체성만 쓰인다. */
        val SESSION = MemoryBodyStore()

        /**
         * 앞 세션 해제 테스트의 다음 세션 표지. 캐시는 지금 세션 표지를 약한 참조로 쥐어 수거된 표지를 "지금 세션 없음" 으로
         * 읽으므로(그 해제는 전부 비운다) 컴패니언이 붙든다 — 그 자리에서 만든 표지는 GC 가 앞 세션 해제를 전부 비우기로 바꿔
         * 단언이 그 해제 갈래를 보지 못한다.
         */
        val NEXT_SESSION = MemoryBodyStore()
        val SMALL = MediaBody(MediaBytes(png(4, 4)))
        val LARGE = MediaBody(MediaBytes(png(4000, 3000)))
        val CORRUPT = MediaBody(MediaBytes(byteArrayOf(1, 2, 3, 4)))
        val LOD = ImageLod.Encoded(MediaBytes(png(512, 384)), widthPx = 512, heightPx = 384)

        /** [width] × [height] 단색 PNG 바이트 (NATIVE 그래픽의 실 인코딩 — 디코딩 입력). */
        fun png(width: Int, height: Int): ByteArray {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.RED)
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            return out.toByteArray()
        }
    }
}
