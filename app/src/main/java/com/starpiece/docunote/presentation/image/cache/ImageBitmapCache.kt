package com.starpiece.docunote.presentation.image.cache

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.domain.image.model.ImageMedia
import com.starpiece.docunote.domain.image.model.MediaBytes
import java.lang.ref.WeakReference

/**
 * referenceKey → Bitmap 디코딩 + LRU 캐시 — Page-First Domain Model

 *
 * # 책임
 *
 * [com.starpiece.docunote.domain.document.model.ImageElement] 의 [referenceKey]
 * (`.dnote` media/ 파트 entry key) 를 키로 Bitmap 인스턴스를 LRU 캐시합니다. 동일 이미지의
 * 반복 디코딩을 방지합니다.
 *
 * # 도메인 모델
 *
 * - [get] (이미지 element 의 [ImageMedia]) 로 Bitmap 을 조회한다. 캐시 미스 때 그 미디어의 원본
 *   바이트를 디코딩한다 — 바이트는 렌더하는 문서 값의 이미지 element 가 가진다.
 * - 캐시 키: `String` referenceKey (`media/img-{uuid}.{ext}` 명명 규칙 — `.dnote` 형식 Spec
 *   §6.6.4).
 * - hit 판정: 참조 키 일치 **그리고** 항목을 디코딩한 원본 바이트가 지금 조회한 미디어의 바이트와 같은
 *   인스턴스. 참조 키는 문서 사이에서 유일하지 않을 수 있다 — 같은 키에 다른 바이트를 실은 외부 파일을 열면
 *   키만으로는 다른 문서의 비트맵을 보여 준다. 원본은 약한 참조로만 기억하므로 캐시가 바이트를 붙들지 않는다
 *   (캐시가 강하게 쥐는 것은 비트맵뿐 — 상한 [MAX_CACHE_SIZE_BYTES]).
 *
 * # 캐시 정책
 *
 * - 최대 크기: [MAX_CACHE_SIZE_BYTES] (50MB, Bitmap 바이트 크기 기준).
 * - 최대 렌더링 해상도: [ImageViewModel.MAX_RENDER_DIMENSION] (2048x2048).
 * - 다운샘플링: [BitmapFactory.Options.inSampleSize] 사용.
 * - LRU 정책으로 오래된 Bitmap 자동 제거.
 *
 * # 성능 최적화
 *
 * - [sizeOf] override 로 Bitmap 실제 바이트 크기 기반 캐시 관리.
 * - 다운샘플링으로 대용량 이미지의 메모리 사용량 제한.
 * - Bitmap.Config.ARGB_8888 (4 바이트/픽셀) 사용.
 *
 * @see com.starpiece.docunote.domain.document.model.ImageElement
 * @see com.starpiece.docunote.presentation.image.rendering.ImageRendererImpl
 */
class ImageBitmapCache {

    companion object {
        private const val TAG = "ImageBitmapCache"

        /**
         * LRU 캐시 최대 크기 (바이트). 50MB = 약 12 장의 2048×2048 ARGB_8888 Bitmap
         * (2048 × 2048 × 4 = ~16.7MB / 장).
         */
        private const val MAX_CACHE_SIZE_BYTES = 50 * 1024 * 1024
    }

    /**
     * 캐시 항목 — 디코딩된 비트맵과 그 비트맵을 디코딩한 원본 바이트의 약한 참조.
     *
     * @property bitmap 디코딩된 Bitmap.
     * @property source 디코딩한 원본 바이트 — hit 판정의 정체성 확인용. 약한 참조라 캐시가 바이트를 붙들지 않는다.
     */
    private class Entry(val bitmap: Bitmap, val source: WeakReference<MediaBytes>)

    /**
     * Bitmap LRU 캐시 — Key: referenceKey (`.dnote` media/ 파트 entry key) / Value: [Entry].
     */
    private val cache = object : LruCache<String, Entry>(MAX_CACHE_SIZE_BYTES) {
        override fun sizeOf(key: String, value: Entry): Int {
            return value.bitmap.allocationByteCount
        }

        override fun entryRemoved(
            evicted: Boolean,
            key: String,
            oldValue: Entry,
            newValue: Entry?
        ) {
            if (evicted && BuildConfig.DEBUG) {
                Log.d(TAG, "entryRemoved: evicted bitmap for referenceKey=$key, " +
                    "size=${oldValue.bitmap.allocationByteCount / 1024}KB")
            }
        }
    }

    private var cacheHits = 0
    private var cacheMisses = 0

    /**
     * [media] 의 Bitmap 을 조회하거나 디코딩하여 반환합니다.
     *
     * 1. 캐시에서 조회 — 참조 키가 같고 그 항목의 원본 바이트가 [media] 의 바이트와 같은 인스턴스일 때만 hit.
     * 2. 캐시 미스(원본이 다른 항목 포함) 시 [media] 의 원본 바이트를 스트림으로 디코딩.
     * 3. 다운샘플링 적용 ([ImageViewModel.MAX_RENDER_DIMENSION] 초과 시).
     * 4. 캐시에 저장.
     *
     * 원본 바이트는 [MediaBytes] 가 배열을 내보내지 않으므로 [MediaBytes.openStream] 으로 읽는다.
     *
     * @param media 렌더하는 [com.starpiece.docunote.domain.document.model.ImageElement.media]
     *              (참조 키 = 캐시 키).
     * @return 디코딩된 Bitmap, 디코딩 실패 시 null.
     */
    fun get(media: ImageMedia): Bitmap? {
        val referenceKey = media.referenceKey
        val cached = cache.get(referenceKey)
        if (cached != null && cached.source.get() === media.bytes) {
            cacheHits++
            return cached.bitmap
        }

        cacheMisses++

        val bytes = media.bytes
        if (bytes.size == 0) {
            if (BuildConfig.DEBUG) {
                Log.w(TAG, "get: media bytes empty for referenceKey=$referenceKey")
            }
            return null
        }

        val sampleSize = calculateInSampleSize(bytes)

        val bitmap = try {
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            bytes.openStream().use { stream -> BitmapFactory.decodeStream(stream, null, options) }
        } catch (e: Exception) {
            Log.e(TAG, "get: Failed to decode bitmap for referenceKey=$referenceKey", e)
            return null
        }

        if (bitmap == null) {
            Log.w(TAG, "get: BitmapFactory returned null for referenceKey=$referenceKey")
            return null
        }

        cache.put(referenceKey, Entry(bitmap, WeakReference(bytes)))

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "get: decoded and cached bitmap for referenceKey=$referenceKey, " +
                "size=${bitmap.width}x${bitmap.height}, " +
                "sampleSize=$sampleSize, " +
                "bytes=${bitmap.allocationByteCount / 1024}KB")
        }

        return bitmap
    }

    /**
     * 특정 referenceKey 의 캐시 무효화 — 이미지 변경 / 삭제 시 호출.
     */
    fun invalidate(referenceKey: String) {
        cache.remove(referenceKey)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "invalidate: removed bitmap for referenceKey=$referenceKey")
        }
    }

    fun clear() {
        cache.evictAll()
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "clear: all cache cleared")
        }
    }

    fun onLowMemory() {
        val size = cache.size()
        cache.evictAll()
        Log.w(TAG, "onLowMemory: cleared $size cached bitmaps")
    }

    fun cleanup() {
        clear()
        cacheHits = 0
        cacheMisses = 0
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "cleanup: resources released")
        }
    }

    fun getCacheStatistics(): Map<String, Any> {
        val total = cacheHits + cacheMisses
        val hitRate = if (total > 0) cacheHits.toFloat() / total else 0f
        return mapOf(
            "size" to cache.size(),
            "maxSize" to cache.maxSize(),
            "hits" to cacheHits,
            "misses" to cacheMisses,
            "hitRate" to hitRate
        )
    }

    // ========== Private 헬퍼 ==========

    /**
     * 다운샘플링 비율 계산 — 이미지의 원본 크기가 [ImageViewModel.MAX_RENDER_DIMENSION] 을 초과하는 경우
     * 적절한 inSampleSize 를 계산합니다 (2 의 거듭제곱).
     */
    private fun calculateInSampleSize(bytes: MediaBytes): Int {
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        bytes.openStream().use { stream -> BitmapFactory.decodeStream(stream, null, boundsOptions) }

        val width = boundsOptions.outWidth
        val height = boundsOptions.outHeight

        if (width <= 0 || height <= 0) {
            return 1
        }

        val maxDim = ImageViewModel.MAX_RENDER_DIMENSION
        var inSampleSize = 1

        if (width > maxDim || height > maxDim) {
            val halfWidth = width / 2
            val halfHeight = height / 2

            while ((halfWidth / inSampleSize) >= maxDim ||
                   (halfHeight / inSampleSize) >= maxDim) {
                inSampleSize *= 2
            }
        }

        return inSampleSize
    }
}
