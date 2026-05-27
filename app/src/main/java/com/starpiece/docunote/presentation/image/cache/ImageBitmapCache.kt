package com.starpiece.docunote.presentation.image.cache

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import com.starpiece.docunote.BuildConfig

/**
 * referenceKey → Bitmap 디코딩 + LRU 캐시 — Page-First Domain Model v2 정합 (DOCUNOTE-158
 * Stage 3).
 *
 * # 책임
 *
 * v2 [com.starpiece.docunote.domain.document.model.ImageElement] 의 [referenceKey]
 * (`.dnote` media/ 파트 entry key) 를 키로 Bitmap 인스턴스를 LRU 캐시합니다. 동일 이미지의
 * 반복 디코딩을 방지합니다.
 *
 * # v1 → v2 마이그레이션 (DOCUNOTE-158 Stage 3 — Tier B-2)
 *
 * - v1 `get(imageId, base64Data)` → v2 [get] (`referenceKey`, byte source provider) 정합.
 * - v1 `ImageElement.imageData: String` (Base64 inline) 의존 폐기 → v2 byte source 는
 *   호출자가 lambda 로 주입 (LibraryRepository 가 `.dnote` media/ 파트에서 byte 를 읽어
 *   주입 — 후속 이슈 영역).
 * - 캐시 키: `String` referenceKey 보존 (`media/img-{uuid}.{ext}` 명명 규칙 — `.dnote`
 *   v2.1 §6.6.4).
 *
 * # 캐시 정책
 *
 * - 최대 크기: [MAX_CACHE_SIZE_BYTES] (50MB, Bitmap 바이트 크기 기준).
 * - 최대 렌더링 해상도: [MAX_RENDER_DIMENSION] (2048x2048).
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

        /**
         * 다운샘플링 최대 dimension — v1 의 ImageElement.MAX_RENDER_DIMENSION 정합.
         */
        const val MAX_RENDER_DIMENSION = 2048
    }

    /**
     * Bitmap LRU 캐시 — Key: referenceKey (`.dnote` media/ 파트 entry key) / Value: 디코딩된
     * Bitmap.
     */
    private val cache = object : LruCache<String, Bitmap>(MAX_CACHE_SIZE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return value.allocationByteCount
        }

        override fun entryRemoved(
            evicted: Boolean,
            key: String,
            oldValue: Bitmap,
            newValue: Bitmap?
        ) {
            if (evicted && BuildConfig.DEBUG) {
                Log.d(TAG, "entryRemoved: evicted bitmap for referenceKey=$key, " +
                    "size=${oldValue.allocationByteCount / 1024}KB")
            }
        }
    }

    private var cacheHits = 0
    private var cacheMisses = 0

    /**
     * referenceKey 의 Bitmap 을 조회하거나 디코딩하여 반환합니다.
     *
     * 1. 캐시에서 조회 (referenceKey 기반).
     * 2. 캐시 미스 시 [byteSource] 호출 → byte[] → Bitmap 디코딩.
     * 3. 다운샘플링 적용 ([MAX_RENDER_DIMENSION] 초과 시).
     * 4. 캐시에 저장.
     *
     * # byte source 책임
     *
     * v2 정합으로 Bitmap byte 는 `.dnote` media/ 파트에서 읽어옵니다. 호출자
     * (LibraryRepository / ImageRenderer) 가 [byteSource] lambda 로 byte 공급 — 후속 이슈
     * 영역 (DnoteDocumentSerializer / LibraryRepository media/ 정합) 에서 결선됩니다.
     *
     * @param referenceKey [com.starpiece.docunote.domain.document.model.ImageElement.referenceKey]
     *                     (캐시 키).
     * @param byteSource Bitmap byte 공급 lambda (캐시 미스 시에만 호출). null 반환 시 디코딩
     *                   실패로 간주.
     * @return 디코딩된 Bitmap, 디코딩 실패 시 null.
     */
    fun get(referenceKey: String, byteSource: () -> ByteArray?): Bitmap? {
        val cached = cache.get(referenceKey)
        if (cached != null) {
            cacheHits++
            return cached
        }

        cacheMisses++

        val bytes = byteSource()
        if (bytes == null || bytes.isEmpty()) {
            if (BuildConfig.DEBUG) {
                Log.w(TAG, "get: byteSource returned null/empty for referenceKey=$referenceKey")
            }
            return null
        }

        val sampleSize = calculateInSampleSize(bytes)

        val bitmap = try {
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } catch (e: Exception) {
            Log.e(TAG, "get: Failed to decode bitmap for referenceKey=$referenceKey", e)
            return null
        }

        if (bitmap == null) {
            Log.w(TAG, "get: BitmapFactory returned null for referenceKey=$referenceKey")
            return null
        }

        cache.put(referenceKey, bitmap)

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
     * 다운샘플링 비율 계산 — 이미지의 원본 크기가 [MAX_RENDER_DIMENSION] 을 초과하는 경우
     * 적절한 inSampleSize 를 계산합니다 (2 의 거듭제곱).
     */
    private fun calculateInSampleSize(bytes: ByteArray): Int {
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOptions)

        val width = boundsOptions.outWidth
        val height = boundsOptions.outHeight

        if (width <= 0 || height <= 0) {
            return 1
        }

        val maxDim = MAX_RENDER_DIMENSION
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
