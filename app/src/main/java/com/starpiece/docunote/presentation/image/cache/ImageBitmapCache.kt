package com.starpiece.docunote.presentation.image.cache

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.image.ImageDownscale
import com.starpiece.docunote.domain.image.PixelSize
import com.starpiece.docunote.domain.image.model.ImageMedia
import com.starpiece.docunote.domain.image.model.MediaBytes
import java.lang.ref.WeakReference

/**
 * 이미지 미디어 → Bitmap 디코딩 + LRU 캐시.
 *
 * # 책임
 *
 * [com.starpiece.docunote.domain.document.model.ImageElement.referenceKey]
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
 * - 디코드 크기: 원본의 긴 변이 상한([ImageDownscale.MAX_DIMENSION])을 넘으면 [ImageDownscale.targetSize] 의 목표 크기
 *   — 삽입 배치 크기와 같은 산식이다. [BitmapFactory.Options.inSampleSize] 표본([ImageDownscale.sampleSize])으로 먼저
 *   읽은 뒤 목표 크기로 정확히 줄인다.
 * - LRU 정책으로 오래된 Bitmap 자동 제거. 캐시를 비우는 공개 API 는 없다 — 항목은 바이트 상한을 넘을 때
 *   LRU 로 밀려나거나 같은 참조 키를 다른 원본 바이트로 다시 디코딩할 때 교체될 뿐이고, 그 밖에는 캐시가 쥔
 *   비트맵이 인스턴스 수명 동안 남는다(원본 바이트는 약한 참조라 붙들지 않는다).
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
         * LRU 캐시 최대 크기 (바이트). 50 MiB — 긴 변 상한([ImageDownscale.MAX_DIMENSION])의 정사각 ARGB_8888
         * Bitmap(16 MiB / 장)이면 3 장 남짓.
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
     * 2. 캐시 미스(원본이 다른 항목 포함) 시 원본 크기를 읽고 목표 크기 · 표본 배율을 정한다([ImageDownscale]).
     *    원본 크기를 읽지 못하면 표본 1 · 축소 없이 디코딩한다.
     * 3. 표본 배율로 디코딩한 뒤 목표 크기와 다르면 목표 크기로 정확히 줄인다.
     * 4. 캐시에 저장.
     *
     * 원본 바이트는 [MediaBytes] 가 배열을 내보내지 않으므로 [MediaBytes.openStream] 으로 읽는다. 디코드 · 축소가 메모리
     * 부족([OutOfMemoryError])으로 끝나도 디코딩 실패와 같이 `null` 을 돌려준다(렌더러가 대체 표시를 그린다).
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

        val source = readSourceSize(bytes)
        val target = source?.let { ImageDownscale.targetSize(it) }
        val sampleSize = if (source != null && target != null) ImageDownscale.sampleSize(source, target) else 1

        var decoded: Bitmap? = null
        val bitmap = try {
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            decoded = bytes.openStream().use { stream -> BitmapFactory.decodeStream(stream, null, options) }
            if (decoded == null) {
                Log.w(TAG, "get: BitmapFactory returned null for referenceKey=$referenceKey")
                return null
            }
            scaleToTarget(decoded, target)
        } catch (e: OutOfMemoryError) {
            // 축소 단계에서 났으면 이미 디코딩한 표본 비트맵을 놓는다.
            decoded?.recycle()
            Log.e(TAG, "get: Out of memory decoding bitmap for referenceKey=$referenceKey", e)
            return null
        } catch (e: Exception) {
            decoded?.recycle()
            Log.e(TAG, "get: Failed to decode bitmap for referenceKey=$referenceKey", e)
            return null
        }

        cache.put(referenceKey, Entry(bitmap, WeakReference(bytes)))

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "get: decoded and cached bitmap for referenceKey=$referenceKey, " +
                "source=${source?.width}x${source?.height}, " +
                "target=${target?.width}x${target?.height}, " +
                "sampleSize=$sampleSize, " +
                "size=${bitmap.width}x${bitmap.height}, " +
                "bytes=${bitmap.allocationByteCount / 1024}KB")
        }

        return bitmap
    }

    /**
     * 캐시 통계 — `size`(쥔 비트맵의 바이트 합 — 항목 크기가 `allocationByteCount` 라 항목 수가 아니다) ·
     * `maxSize`(바이트 상한) · `hits` · `misses` · `hitRate`(hits / (hits + misses), 조회가 없으면 0).
     *
     * hit 판정(참조 키 + 원본 바이트 정체성)을 관측하는 진단 · 테스트 seam 이다.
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

    /** 원본 픽셀 크기 — bounds 만 디코딩한다. 크기를 읽지 못하면 `null`. */
    private fun readSourceSize(bytes: MediaBytes): PixelSize? {
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        bytes.openStream().use { stream -> BitmapFactory.decodeStream(stream, null, boundsOptions) }

        val width = boundsOptions.outWidth
        val height = boundsOptions.outHeight
        return if (width > 0 && height > 0) PixelSize(width, height) else null
    }

    /**
     * [decoded] 를 [target] 크기로 정확히 줄인다. [target] 이 없거나 이미 같은 크기면 [decoded] 그대로.
     *
     * [Bitmap.createScaledBitmap] 은 요청 크기가 원본과 같으면 원본 인스턴스를 돌려주므로, 다른 인스턴스가 나왔을 때만
     * 표본 비트맵을 놓는다 — 같은 인스턴스를 놓으면 캐시에 넣을 비트맵을 해제하게 된다.
     */
    private fun scaleToTarget(decoded: Bitmap, target: PixelSize?): Bitmap {
        if (target == null || (decoded.width == target.width && decoded.height == target.height)) {
            return decoded
        }
        val scaled = Bitmap.createScaledBitmap(decoded, target.width, target.height, true)
        if (scaled !== decoded) {
            decoded.recycle()
        }
        return scaled
    }
}
