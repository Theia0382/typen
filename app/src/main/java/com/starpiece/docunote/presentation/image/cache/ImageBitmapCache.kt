package com.starpiece.docunote.presentation.image.cache

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.ImageElement
import java.util.Base64

/**
 * Base64 인코딩 이미지 데이터 -> Bitmap 디코딩 + LRU 캐시
 *
 * ImageElement의 Base64 문자열을 Bitmap으로 디코딩하고,
 * LRU 캐시에 저장하여 동일 이미지의 반복 디코딩을 방지합니다.
 *
 * 캐시 정책:
 * - 최대 크기: [MAX_CACHE_SIZE_BYTES] (50MB, Bitmap 바이트 크기 기준)
 * - 최대 렌더링 해상도: [ImageElement.MAX_RENDER_DIMENSION] (2048x2048)
 * - 다운샘플링: [BitmapFactory.Options.inSampleSize] 사용
 * - LRU 정책으로 오래된 Bitmap 자동 제거
 *
 * 성능 최적화:
 * - [sizeOf] override로 Bitmap 실제 바이트 크기 기반 캐시 관리
 * - 다운샘플링으로 대용량 이미지의 메모리 사용량 제한
 * - Bitmap.Config.ARGB_8888 (4바이트/픽셀) 사용
 *
 * 패턴 참조: ShapeRenderer.pathCache (LRU + WeakReference 패턴)
 * 차이점: Bitmap은 WeakReference 사용 시 GC에 의해 예측 불가하게
 * 해제될 수 있어 바이트 크기 기반 LruCache를 직접 사용합니다.
 *
 * @see ImageElement
 * @see com.starpiece.docunote.presentation.image.rendering.ImageRenderer
 */
class ImageBitmapCache {

    companion object {
        private const val TAG = "ImageBitmapCache"

        /**
         * LRU 캐시 최대 크기 (바이트)
         *
         * 50MB = 약 12장의 2048x2048 ARGB_8888 Bitmap
         * (2048 * 2048 * 4 = ~16.7MB/장)
         */
        private const val MAX_CACHE_SIZE_BYTES = 50 * 1024 * 1024
    }

    /**
     * Bitmap LRU 캐시
     *
     * Key: ImageElement ID
     * Value: 디코딩된 Bitmap
     *
     * [sizeOf]를 override하여 Bitmap의 실제 바이트 크기로 캐시를 관리합니다.
     * LruCache의 maxSize는 바이트 단위입니다.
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
                Log.d(TAG, "entryRemoved: evicted bitmap for id=$key, " +
                    "size=${oldValue.allocationByteCount / 1024}KB")
            }
        }
    }

    /**
     * 캐시 통계 (디버깅 및 성능 분석용)
     */
    private var cacheHits = 0
    private var cacheMisses = 0

    /**
     * ImageElement의 Bitmap을 조회하거나 디코딩하여 반환
     *
     * 1. 캐시에서 조회 (ID 기반)
     * 2. 캐시 미스 시 Base64 -> byte[] -> Bitmap 디코딩
     * 3. 다운샘플링 적용 (MAX_RENDER_DIMENSION 초과 시)
     * 4. 캐시에 저장
     *
     * @param imageId ImageElement의 ID (캐시 키)
     * @param base64Data Base64 인코딩된 이미지 바이너리 데이터
     * @return 디코딩된 Bitmap, 디코딩 실패 시 null
     */
    fun get(imageId: String, base64Data: String): Bitmap? {
        // 1. 캐시 조회
        val cached = cache.get(imageId)
        if (cached != null) {
            cacheHits++
            return cached
        }

        cacheMisses++

        // 2. Base64 디코딩
        val bytes = try {
            Base64.getDecoder().decode(base64Data)
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "get: Invalid Base64 data for id=$imageId", e)
            return null
        }

        if (bytes.isEmpty()) {
            Log.w(TAG, "get: Empty byte array after Base64 decode for id=$imageId")
            return null
        }

        // 3. 다운샘플링 계산
        val sampleSize = calculateInSampleSize(bytes)

        // 4. Bitmap 디코딩
        val bitmap = try {
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } catch (e: Exception) {
            Log.e(TAG, "get: Failed to decode bitmap for id=$imageId", e)
            return null
        }

        if (bitmap == null) {
            Log.w(TAG, "get: BitmapFactory returned null for id=$imageId")
            return null
        }

        // 5. 캐시 저장
        cache.put(imageId, bitmap)

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "get: decoded and cached bitmap for id=$imageId, " +
                "size=${bitmap.width}x${bitmap.height}, " +
                "sampleSize=$sampleSize, " +
                "bytes=${bitmap.allocationByteCount / 1024}KB")
        }

        return bitmap
    }

    /**
     * 특정 이미지의 캐시 무효화
     *
     * 이미지 변경/삭제 시 호출하여 캐시를 제거합니다.
     *
     * @param imageId ImageElement의 ID
     */
    fun invalidate(imageId: String) {
        cache.remove(imageId)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "invalidate: removed bitmap for id=$imageId")
        }
    }

    /**
     * 전체 캐시 초기화
     *
     * Document 변경 또는 메모리 압박 시 호출합니다.
     */
    fun clear() {
        cache.evictAll()
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "clear: all cache cleared")
        }
    }

    /**
     * 메모리 부족 시 캐시 정리
     *
     * 캐시의 모든 항목을 제거합니다.
     * ComponentCallbacks2.onLowMemory() 또는 onTrimMemory()에서 호출합니다.
     */
    fun onLowMemory() {
        val size = cache.size()
        cache.evictAll()
        Log.w(TAG, "onLowMemory: cleared $size cached bitmaps")
    }

    /**
     * 리소스 정리
     *
     * Renderer 사용 종료 시 호출합니다.
     * 모든 캐시를 해제하고 통계를 초기화합니다.
     */
    fun cleanup() {
        clear()
        cacheHits = 0
        cacheMisses = 0
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "cleanup: resources released")
        }
    }

    /**
     * 캐시 통계 조회 (디버깅 및 성능 분석용)
     *
     * @return Map with cache statistics (size, maxSize, hits, misses, hitRate)
     */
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
     * 다운샘플링 비율 계산
     *
     * 이미지의 원본 크기가 [ImageElement.MAX_RENDER_DIMENSION]을 초과하는 경우
     * 적절한 inSampleSize를 계산합니다.
     *
     * inSampleSize는 2의 거듭제곱이어야 디코더가 가장 효율적으로 작동합니다.
     * (1, 2, 4, 8, ...)
     *
     * @param bytes 이미지 바이트 배열 (BitmapFactory.Options.inJustDecodeBounds용)
     * @return inSampleSize 값 (1 = 다운샘플링 없음)
     */
    private fun calculateInSampleSize(bytes: ByteArray): Int {
        // 먼저 원본 크기만 조회 (Bitmap 할당 없음)
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOptions)

        val width = boundsOptions.outWidth
        val height = boundsOptions.outHeight

        if (width <= 0 || height <= 0) {
            return 1
        }

        val maxDim = ImageElement.MAX_RENDER_DIMENSION
        var inSampleSize = 1

        if (width > maxDim || height > maxDim) {
            val halfWidth = width / 2
            val halfHeight = height / 2

            // 2의 거듭제곱으로 축소하되, 결과가 maxDim 이하가 되도록
            while ((halfWidth / inSampleSize) >= maxDim ||
                   (halfHeight / inSampleSize) >= maxDim) {
                inSampleSize *= 2
            }
        }

        return inSampleSize
    }
}
