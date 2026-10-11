package com.starpiece.docunote.presentation.image.cache

import android.graphics.Bitmap
import android.util.Log
import android.util.LruCache
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.body.ImageLod
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.image.ImageDownscale
import com.starpiece.docunote.domain.image.model.MediaBytes
import java.lang.ref.WeakReference

/**
 * 이미지 원본 · 이미지 LOD → Bitmap 디코딩 + LRU 캐시.
 *
 * # 책임
 *
 * 이미지 element 의 원본 키([MediaBodyKey])로 원본 비트맵([get])과 LOD 비트맵([getLod])을 LRU 캐시합니다. 동일
 * 이미지의 반복 디코딩을 방지합니다.
 *
 * # 도메인 모델
 *
 * - 원본 바이트는 문서 값 밖 본문 저장소가 원본 키로 쥔다 — 렌더러가 저장소에서 찾은 원본을 키와 함께 넘긴다.
 * - 캐시 키: 종류(원본 / LOD) + 원본 키의 `raw`(`media/img-{uuid}.{ext}` 명명 규칙 — `.dnote` 형식 Spec §6.6.4).
 * - hit 판정: 캐시 키 일치 **그리고** 항목을 디코딩할 때의 원본 키와 지금 조회한 원본 키가 같은 인스턴스. `raw` 는
 *   문서 사이에서 유일하지 않을 수 있다 — 같은 항목 이름에 다른 바이트를 실은 외부 파일을 열면 `raw` 만으로는 다른
 *   문서의 비트맵을 보여 준다. 원본 키 인스턴스는 한 열기 안에서 언제나 같은 원본을 가리키고 다른 열기와는 다른
 *   인스턴스라, 이 판정이 열기(세션)를 가른다. 원본 키는 약한 참조로만 기억하므로 캐시가 키 — 그리고 본문 저장소의
 *   원본 — 를 붙들지 않는다(캐시가 강하게 쥐는 것은 비트맵뿐 — 상한 [MAX_CACHE_SIZE_BYTES]).
 *
 * # 캐시 정책
 *
 * - 최대 크기: [MAX_CACHE_SIZE_BYTES] (50MB, Bitmap 바이트 크기 기준).
 * - 디코드 크기: 원본은 긴 변 상한 [ImageDownscale.MAX_DIMENSION], LOD 는 [ImageLod.MAX_DIMENSION] 안으로
 *   [DownscaleDecoder] 가 줄인다 — 삽입 배치 크기와 같은 산식이다.
 * - LRU 정책으로 오래된 Bitmap 자동 제거. 항목은 바이트 상한을 넘을 때 LRU 로 밀려나거나 같은 캐시 키를
 *   다른 원본 키로 다시 디코딩할 때 교체되고, [clear] 가 모두 비운다 — 편집 스택의 캐시는 편집 세션(ViewModel)이
 *   해제될 때 비운다. 원본 키는 열기마다 새 인스턴스라 세션이 끝난 뒤 그 비트맵은 다시 hit 할 수 없다(원본 키는
 *   약한 참조라 붙들지 않는다).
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

        /** 캐시 키의 종류 접두 — 원본 비트맵. */
        private const val ORIGINAL_PREFIX = "original:"

        /** 캐시 키의 종류 접두 — LOD 비트맵. */
        private const val LOD_PREFIX = "lod:"
    }

    /**
     * 캐시 항목 — 디코딩된 비트맵과 그 비트맵을 디코딩할 때의 원본 키의 약한 참조.
     *
     * @property bitmap 디코딩된 Bitmap.
     * @property key 디코딩할 때의 원본 키 — hit 판정의 정체성 확인용. 약한 참조라 캐시가 키를 붙들지 않는다.
     */
    private class Entry(val bitmap: Bitmap, val key: WeakReference<MediaBodyKey>)

    /**
     * Bitmap LRU 캐시 — Key: 종류 접두 + 원본 키 `raw` / Value: [Entry].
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
                Log.d(TAG, "entryRemoved: evicted bitmap for $key, " +
                    "size=${oldValue.bitmap.allocationByteCount / 1024}KB")
            }
        }
    }

    private var cacheHits = 0
    private var cacheMisses = 0

    /**
     * 캐시의 비트맵을 모두 놓는다. 편집 세션이 끝나면 부른다 — 다음 세션은 새 원본 키라 남은 비트맵을 다시 쓰지 못한다.
     * 통계(hit · miss)는 그대로 둔다.
     */
    fun clear() {
        cache.evictAll()
    }

    /**
     * 원본 [body] 의 Bitmap 을 조회하거나 디코딩하여 반환합니다 — 긴 변 [ImageDownscale.MAX_DIMENSION] 이하.
     *
     * 캐시 키가 같고 그 항목을 디코딩할 때의 원본 키가 [key] 와 같은 인스턴스일 때만 hit 다. 디코드 · 축소가 실패하면
     * `null` 을 돌려준다(렌더러가 대체 표시를 그린다). 실패는 캐시에 넣지 않으므로 다음 조회가 다시 디코딩한다.
     *
     * @param key 렌더하는 이미지 element 의 원본 키.
     * @param body [key] 의 원본 — 본문 저장소에서 찾은 것.
     * @return 디코딩된 Bitmap, 디코딩 실패 시 null.
     * @throws ImageDecodeOutOfMemoryException 디코드 · 축소 중 메모리가 모자란 경우 — 처분(대체 표시 / 출력 실패)은 렌더러가
     *   매체에 따라 정한다.
     */
    fun get(key: MediaBodyKey, body: MediaBody): Bitmap? =
        lookupOrDecode(ORIGINAL_PREFIX, key, body.bytes, ImageDownscale.MAX_DIMENSION)

    /**
     * 이미지 LOD [lod] 의 Bitmap 을 조회하거나 디코딩하여 반환합니다 — 원본이 메모리에 없을 때 화면이 대신 그린다.
     *
     * hit 판정은 [get] 과 같고 캐시 키의 종류만 다르다(같은 원본 키의 원본 비트맵과 겹치지 않는다).
     *
     * @param key 렌더하는 이미지 element 의 원본 키.
     * @param lod 그 element 의 LOD.
     * @return 디코딩된 Bitmap, 디코딩 실패 시 null.
     * @throws ImageDecodeOutOfMemoryException 디코드 · 축소 중 메모리가 모자란 경우.
     */
    fun getLod(key: MediaBodyKey, lod: ImageLod.Encoded): Bitmap? =
        lookupOrDecode(LOD_PREFIX, key, lod.bytes, ImageLod.MAX_DIMENSION)

    private fun lookupOrDecode(prefix: String, key: MediaBodyKey, bytes: MediaBytes, maxDimension: Int): Bitmap? {
        val cacheKey = prefix + key.raw
        val cached = cache.get(cacheKey)
        if (cached != null && cached.key.get() === key) {
            cacheHits++
            return cached.bitmap
        }

        cacheMisses++

        val decoded = DownscaleDecoder.decode(bytes, maxDimension, cacheKey) ?: return null
        val bitmap = decoded.bitmap
        cache.put(cacheKey, Entry(bitmap, WeakReference(key)))

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "get: decoded and cached bitmap for $cacheKey, " +
                "source=${decoded.source?.width}x${decoded.source?.height}, " +
                "target=${decoded.target?.width}x${decoded.target?.height}, " +
                "sampleSize=${decoded.sampleSize}, " +
                "size=${bitmap.width}x${bitmap.height}, " +
                "bytes=${bitmap.allocationByteCount / 1024}KB")
        }

        return bitmap
    }

    /**
     * 캐시 통계 — `size`(쥔 비트맵의 바이트 합 — 항목 크기가 `allocationByteCount` 라 항목 수가 아니다) ·
     * `maxSize`(바이트 상한) · `hits` · `misses` · `hitRate`(hits / (hits + misses), 조회가 없으면 0).
     *
     * hit 판정(캐시 키 + 원본 키 정체성)을 관측하는 진단 · 테스트 seam 이다.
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
}
