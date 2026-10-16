package com.starpiece.docunote.presentation.image.cache

import android.graphics.Bitmap
import android.util.LruCache
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.body.ImageLod
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.image.ImageDownscale
import com.starpiece.docunote.domain.image.model.MediaBytes
import com.starpiece.docunote.presentation.logging.AndroidLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/**
 * 이미지 원본 · 이미지 LOD → Bitmap 디코딩 + LRU 캐시.
 *
 * # 책임
 *
 * 이미지 element 의 원본 키([MediaBodyKey])로 원본 비트맵과 LOD 비트맵([getLod])을 캐시합니다. 동일 이미지의 반복 디코딩을
 * 방지합니다. 원본 비트맵은 두 길로 얻습니다.
 *
 * - [get] — 그 자리에서 디코드한다(동기). 원본으로만 그리는 PDF · 썸네일이 매체 스레드에서 부른다.
 * - [screenOriginal] — 기다리지 않는다. 편집 화면의 그리기가 부른다 — 비트맵이 없으면 디코드를 작업자에 요청하고
 *   [ScreenOriginal.Pending] 을 돌려주며(그리기는 LOD 를 그린다), 디코드가 끝나면 [readyEpoch] 가 오른다.
 *
 * # 도메인 모델
 *
 * - 원본 바이트는 문서 값 밖 본문 저장소가 원본 키로 쥔다 — 렌더러가 저장소에서 찾은 원본을 키와 함께 넘긴다.
 * - 캐시 키: 종류(원본 / LOD) + 원본 키의 `raw`(`media/img-{uuid}.{ext}` 명명 규칙 — `.dnote` 형식 Spec §6.6.4).
 * - hit 판정: 캐시 키 일치 **그리고** 항목을 디코딩할 때의 원본 키와 지금 조회한 원본 키가 같은 인스턴스. `raw` 는
 *   문서 사이에서 유일하지 않을 수 있다 — 같은 항목 이름에 다른 바이트를 실은 외부 파일을 열면 `raw` 만으로는 다른
 *   문서의 비트맵을 보여 준다. 원본 키 인스턴스는 한 열기 안에서 언제나 같은 원본을 가리키고 다른 열기와는 다른
 *   인스턴스라, 이 판정이 열기(세션)를 가른다. 원본 키는 약한 참조로만 기억하므로 캐시가 키 — 그리고 본문 저장소의
 *   원본 — 를 붙들지 않는다(캐시가 강하게 쥐는 것은 비트맵과, 디코드를 기다리는 요청의 원본뿐).
 *
 * # 캐시 정책
 *
 * - 보존 범위([retain])의 원본 비트맵은 상한 없이 따로 쥔다 — 화면에 그리는 이미지의 비트맵을 LRU 가 밀어내면 디코드 →
 *   다시 그리기 → 다른 이미지가 밀려 다시 디코드가 끝없이 돈다. 그 밖(LOD 포함)은 최대 [MAX_CACHE_SIZE_BYTES]
 *   (50MB, Bitmap 바이트 크기 기준) LRU 다.
 * - 디코드 크기: 원본은 긴 변 상한 [ImageDownscale.MAX_DIMENSION], LOD 는 [ImageLod.MAX_DIMENSION] 안으로
 *   [DownscaleDecoder] 가 줄인다 — 삽입 배치 크기와 같은 산식이다.
 * - 항목은 바이트 상한을 넘을 때 LRU 로 밀려나거나 같은 캐시 키를 다른 원본 키로 다시 디코딩할 때 교체된다. 편집 스택의
 *   캐시는 편집 세션이 시작될 때 [begin] 으로 지금 세션을 알고, 해제될 때 [release] 로 비운다 — 지금 세션의 해제면 모두
 *   비우고, 다음 세션이 이미 시작한 뒤 온 앞 세션의 해제면 그 세션의 요청과 LRU 만 놓는다(지금 세션의 보존 범위 · 보존
 *   비트맵 · 진행 중 요청 · 실패 기억은 둔다). 원본 키는 열기마다 새 인스턴스라 세션이 끝난 뒤 그 비트맵은 다시 hit 할
 *   수 없다(원본 키는 약한 참조라 붙들지 않는다).
 *
 * # 화면 원본 디코드 작업자
 *
 * - 작업자는 [decodeDispatcher] 위에서 요청을 하나씩 차례로 디코드한다 — 여러 장을 함께 디코드하면 디코드 순간의 메모리
 *   (원본 화소 전부 + 결과)가 곱해진다. 같은 원본 키의 요청은 진행 중인 것에 합친다.
 * - 요청 뒤 보존 범위가 바뀌어 그 키가 밖이 되면 디코드하지 않고 버린다 — 진행 중인 요청에 합친 요청도 요청이라 그
 *   뒤의 변화로 판정한다. 요청은 그것을 낸 화면의 세션을 싣고, 해제한 세션이 낸 요청의 결과는 넣지 않는다([release]).
 * - 손상 · 미지원 형식은 같은 원본 키 인스턴스로 기억해 다시 디코드하지 않는다([ScreenOriginal.Undecodable]). 메모리
 *   부족은 기억하지 않는다 — 다음 조회가 다시 요청한다.
 *
 * # 스레드
 *
 * 저장 · 진행 중 요청 · 실패 기억 · 보존 범위 · 지금 세션 표지 · 통계는 잠금 하나로 지킨다 — 조회는 메인(화면) 또는 매체 스레드(PDF ·
 * 썸네일)에서, 화면 결과 넣기는 작업자에서 한다. 디코드 · 대기자 완료 · 준비 신호 갱신은 잠금 밖이다. 비트맵은 재활용하지
 * 않는다 — 그리던 쪽이 끝까지 쓴다.
 *
 * @param decodeDispatcher 화면 원본 디코드 작업자 — 한 번에 하나만 돌려야 한다. 테스트는 시점을 정하는 디스패처나 요청
 *   자리에서 끝나는 디스패처를 넣는다.
 * @see com.starpiece.docunote.domain.document.model.ImageElement
 * @see com.starpiece.docunote.presentation.image.rendering.ImageRendererImpl
 */
class ImageBitmapCache(
    decodeDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1)
) : ScreenOriginalBitmaps {

    companion object {
        private const val TAG = "ImageBitmapCache"

        /**
         * LRU 캐시 최대 크기 (바이트). 50 MiB — 긴 변 상한([ImageDownscale.MAX_DIMENSION])의 정사각 ARGB_8888
         * Bitmap(16 MiB / 장)이면 3 장 남짓. 보존 범위의 원본 비트맵은 이 상한에 들지 않는다.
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
     * 진행 중인 화면 원본 디코드 요청.
     *
     * @property key 요청한 원본 키 — 합치기 판정의 정체성 확인용.
     * @property session 요청을 낸 그리기의 세션 표지 — 그 세션의 해제가 이 요청을 버린다. 약한 참조라 표지(편집 ViewModel
     *   의 원본 조회)를 붙들지 않는다.
     * @property generation 요청 때의 세대 — 지금 세션의 해제 뒤 결과를 버린다.
     * @property retainVersion 마지막 요청(합친 요청 포함) 때의 보존 범위 판 — 그 뒤 범위가 바뀌었을 때만 버림을 판정한다.
     * @property done 결말(준비 · 손상 · 메모리 부족 · 버림 · 해제)에 완료된다 — [awaitDecoded] 가 기다린다.
     */
    private class InFlight(
        val key: WeakReference<MediaBodyKey>,
        val session: WeakReference<BodyLookup>,
        val generation: Int,
        var retainVersion: Long,
        val done: CompletableDeferred<Unit> = CompletableDeferred(),
    )

    /** 아래 상태 전부를 지키는 잠금. */
    private val lock = Any()

    /**
     * Bitmap LRU 캐시 — Key: 종류 접두 + 원본 키 `raw` / Value: [Entry]. 보존 범위 밖의 원본과 LOD.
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
                AndroidLogger.debug(TAG, "entryRemoved: evicted bitmap for $key, " +
                    "size=${oldValue.bitmap.allocationByteCount / 1024}KB")
            }
        }
    }

    /** 보존 범위의 원본 비트맵 — Key: 원본 캐시 키. 상한 없음. */
    private val retained = HashMap<String, Entry>()

    /** 보존 범위 — Key: 원본 캐시 키, Value: 원본 키의 약한 참조(소속은 인스턴스 정체성으로 판정). */
    private var retainedKeys = HashMap<String, WeakReference<MediaBodyKey>>()

    /** 보존 범위 판 — 범위가 실제로 바뀔 때만 오른다. */
    private var retainVersion = 0L

    /** 손상 · 미지원으로 확정된 화면 원본 — Key: 원본 캐시 키. */
    private val failed = HashMap<String, WeakReference<MediaBodyKey>>()

    /** 진행 중인 화면 원본 디코드 요청 — Key: 원본 캐시 키. */
    private val inFlight = HashMap<String, InFlight>()

    /** 세대 — 지금 세션의 해제([release])마다 오른다. */
    private var generation = 0

    /** 지금 편집 세션 표지 — [begin] 이 정하고 지금 세션의 [release] 가 비운다. 약한 참조라 표지를 붙들지 않는다. */
    private var currentSession: WeakReference<BodyLookup>? = null

    private var cacheHits = 0
    private var cacheMisses = 0
    private var screenDecodes = 0

    private val scope = CoroutineScope(SupervisorJob() + decodeDispatcher)

    private val _readyEpoch = MutableStateFlow(0L)
    override val readyEpoch: StateFlow<Long> = _readyEpoch.asStateFlow()

    /**
     * 편집 세션 [session] 이 시작됐다 — 지금 세션을 [session] 으로 바꾼다. 아무것도 비우지 않는다(앞 세션 화면이 아직 그릴
     * 수 있다 — 앞 세션의 몫은 그 세션의 [release] 와 LRU 가 정리한다).
     *
     * 세션 표지는 편집 ViewModel 의 원본 조회 인스턴스다 — 그 인스턴스가 ViewModel 수명 동안 하나이고 화면 매체 문맥의
     * `bodies` 와 같은 인스턴스라는 계약(`EditorViewModel.bodies`)에 기댄다. 캐시는 정체성만 비교하고 조회하지 않는다.
     */
    fun begin(session: BodyLookup) {
        synchronized(lock) { currentSession = WeakReference(session) }
    }

    /**
     * 편집 세션 [session] 이 끝났다. 편집 세션 해제의 유일한 자리다.
     *
     * - [session] 이 지금 세션이면(또는 지금 세션이 없으면) 비트맵 · 실패 기억 · 보존 범위 · 진행 중 요청을 모두 놓고, 그 전에
     *   낸 요청의 결과는 넣지 않는다 — 다음 세션은 새 원본 키라 남은 비트맵을 다시 쓰지 못한다.
     * - 다음 세션이 이미 시작했으면(외부 열기의 편집 화면 교체에서 앞 세션 해제가 늦게 온다) [session] 이 낸 진행 중 요청만
     *   버리고(결과도 넣지 않는다) LRU 를 비운다. 지금 세션의 보존 범위 · 보존 비트맵 · 진행 중 요청 · 실패 기억은 둔다 —
     *   보존 비트맵은 언제나 지금 보존 범위 안 항목이라 앞 세션의 보존 항목은 다음 세션의 [retain] 이 LRU 로 옮겼거나 곧
     *   옮긴다.
     *
     * 버린 요청을 기다리는 쪽은 바로 깨운다. 준비 신호는 올리지 않는다. 예외를 던지지 않는다(해제 콜백 안). 통계(hit ·
     * miss · 디코드 수)는 그대로 둔다.
     */
    fun release(session: BodyLookup) {
        var current = false
        val waiting = synchronized(lock) {
            val now = currentSession?.get()
            current = now == null || now === session
            if (current) {
                currentSession = null
                clearAll()
            } else {
                val dropped = inFlight.entries.filter { it.value.session.get() === session }
                dropped.forEach { inFlight.remove(it.key) }
                cache.evictAll()
                dropped.map { it.value }
            }
        }
        if (BuildConfig.DEBUG) AndroidLogger.debug(TAG, "release: current=$current droppedRequests=${waiting.size}")
        waiting.forEach { it.done.complete(Unit) }
    }

    /** 잠금 안에서 — 비트맵 · 실패 기억 · 보존 범위 · 진행 중 요청을 모두 놓고 세대를 올린다. 놓은 진행 중 요청을 돌려준다. */
    private fun clearAll(): List<InFlight> {
        generation++
        cache.evictAll()
        retained.clear()
        retainedKeys = HashMap()
        failed.clear()
        val pending = inFlight.values.toList()
        inFlight.clear()
        return pending
    }

    /**
     * 원본 [body] 의 Bitmap 을 조회하거나 그 자리에서 디코딩하여 반환합니다 — 긴 변 [ImageDownscale.MAX_DIMENSION] 이하.
     * 원본으로만 그리는 매체(PDF · 썸네일)가 쓴다. 편집 화면은 [screenOriginal] 을 쓴다.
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
     * 이미지 LOD [lod] 의 Bitmap 을 조회하거나 디코딩하여 반환합니다 — 원본이 메모리에 없거나 원본 비트맵이 준비되기 전에
     * 화면이 대신 그린다. 그 자리에서 디코딩한다(긴 변 [ImageLod.MAX_DIMENSION] 이라 짧다).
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

    /**
     * 화면의 원본 [body] 비트맵 — 기다리지 않는다. 캐시에 있으면 [ScreenOriginal.Ready], 같은 원본 키 인스턴스가 손상으로
     * 확정됐으면 [ScreenOriginal.Undecodable], 그 밖은 작업자에 디코드를 요청하고(진행 중이면 합친다)
     * [ScreenOriginal.Pending] 이다. 요청 자리에서 디코드가 끝나는 디스패처면 끝난 결과를 돌려준다.
     *
     * @param key 렌더하는 이미지 element 의 원본 키.
     * @param body [key] 의 원본 — 본문 저장소에서 찾은 것.
     * @param session 요청을 내는 화면의 세션 표지 — 화면 매체 문맥의 원본 조회([begin] 의 표지와 같은 인스턴스).
     */
    fun screenOriginal(key: MediaBodyKey, body: MediaBody, session: BodyLookup): ScreenOriginal {
        val cacheKey = ORIGINAL_PREFIX + key.raw
        synchronized(lock) {
            lookup(cacheKey, key)?.let {
                cacheHits++
                return ScreenOriginal.Ready(it.bitmap)
            }
            if (isFailed(cacheKey, key)) return ScreenOriginal.Undecodable
        }
        request(cacheKey, key, body, session)
        return synchronized(lock) {
            lookup(cacheKey, key)?.let { ScreenOriginal.Ready(it.bitmap) }
                ?: if (isFailed(cacheKey, key)) ScreenOriginal.Undecodable else ScreenOriginal.Pending
        }
    }

    override fun retain(keys: Set<MediaBodyKey>) {
        synchronized(lock) {
            val next = HashMap<String, WeakReference<MediaBodyKey>>(keys.size * 2)
            for (key in keys) next[ORIGINAL_PREFIX + key.raw] = WeakReference(key)
            if (sameRetention(next)) return
            retainedKeys = next
            retainVersion++
            // 범위 밖이 된 보존 비트맵은 LRU 로 — LRU 가 상한을 맞춘다
            val leaving = retained.entries.filter { (cacheKey, entry) -> !isRetained(cacheKey, entry.key.get()) }
            for ((cacheKey, entry) in leaving) {
                retained.remove(cacheKey)
                cache.put(cacheKey, entry)
            }
            // 범위 안이 된 LRU 비트맵은 보존으로
            for ((cacheKey, ref) in next) {
                val entry = cache.get(cacheKey) ?: continue
                if (entry.key.get() === ref.get()) {
                    cache.remove(cacheKey)
                    retained[cacheKey] = entry
                }
            }
        }
    }

    override suspend fun awaitDecoded(bodies: Map<MediaBodyKey, MediaBody>, session: BodyLookup) {
        val waits = bodies.mapNotNull { (key, body) ->
            val cacheKey = ORIGINAL_PREFIX + key.raw
            synchronized(lock) {
                if (lookup(cacheKey, key) != null || isFailed(cacheKey, key)) return@mapNotNull null
            }
            request(cacheKey, key, body, session)
        }
        waits.forEach { it.done.await() }
    }

    /**
     * [key] 의 디코드를 요청한다 — 진행 중인 같은 키 요청이 있으면 그것을 돌려주고, 없으면 [session] 이 낸 새 요청을 작업자에
     * 띄운다. 원본 키 인스턴스는 열기마다 새 것이라 합치기는 세션을 넘지 않는다. 띄우기는 잠금 밖에서 한다(요청 자리에서 도는
     * 디스패처면 작업자 본문이 여기서 돈다).
     */
    private fun request(cacheKey: String, key: MediaBodyKey, body: MediaBody, session: BodyLookup): InFlight {
        val created = synchronized(lock) {
            inFlight[cacheKey]?.let { existing ->
                if (existing.generation == generation && existing.key.get() === key) {
                    // 합친 요청도 지금 그리는 요청이다 — 버림 판정은 이 요청 뒤의 범위 변화로 한다
                    existing.retainVersion = retainVersion
                    return existing
                }
            }
            cacheMisses++
            InFlight(WeakReference(key), WeakReference(session), generation, retainVersion).also { inFlight[cacheKey] = it }
        }
        scope.launch { decodeScreenOriginal(cacheKey, key, body, created) }
        return created
    }

    /** 작업자 본문 — 버림 판정 · 디코드 · 넣기 · 준비 신호. 어떤 결말에도 대기자를 완료한다. */
    private fun decodeScreenOriginal(cacheKey: String, key: MediaBodyKey, body: MediaBody, request: InFlight) {
        var signal = false
        try {
            val proceed = synchronized(lock) {
                val current = inFlight[cacheKey] === request && request.generation == generation
                // 요청 뒤 보존 범위가 바뀌었고 그 키가 밖이면 더는 그리지 않는 이미지 — 버린다
                val dropped = request.retainVersion != retainVersion && !isRetained(cacheKey, key)
                (current && !dropped).also { if (it) screenDecodes++ }
            }
            if (!proceed) return
            val decoded = try {
                DownscaleDecoder.decode(body.bytes, ImageDownscale.MAX_DIMENSION, cacheKey)
            } catch (e: ImageDecodeOutOfMemoryException) {
                // 메모리 부족은 기억하지 않는다 — 화면은 LOD 를 계속 그리고, 다음 그리기의 조회가 다시 요청한다
                return
            }
            val bitmap = decoded?.bitmap?.also { it.prepareToDraw() }
            signal = synchronized(lock) {
                when {
                    // 해제된 세션의 요청(진행 중 표에서 빠졌다) · 지금 세션 해제 전의 요청은 결과를 넣지 않는다
                    inFlight[cacheKey] !== request || request.generation != generation -> false
                    bitmap == null -> {
                        failed[cacheKey] = WeakReference(key)
                        true
                    }
                    else -> {
                        val entry = Entry(bitmap, WeakReference(key))
                        if (isRetained(cacheKey, key)) retained[cacheKey] = entry else cache.put(cacheKey, entry)
                        true
                    }
                }
            }
            if (BuildConfig.DEBUG && bitmap != null) {
                AndroidLogger.debug(TAG, "screenOriginal: decoded on ${Thread.currentThread().name} for $cacheKey, " +
                    "source=${decoded?.source?.width}x${decoded?.source?.height}, " +
                    "size=${bitmap.width}x${bitmap.height}, kept=$signal")
            }
        } finally {
            synchronized(lock) { if (inFlight[cacheKey] === request) inFlight.remove(cacheKey) }
            if (signal) _readyEpoch.update { it + 1 }
            request.done.complete(Unit)
        }
    }

    private fun lookupOrDecode(prefix: String, key: MediaBodyKey, bytes: MediaBytes, maxDimension: Int): Bitmap? {
        val cacheKey = prefix + key.raw
        synchronized(lock) {
            lookup(cacheKey, key)?.let {
                cacheHits++
                return it.bitmap
            }
            cacheMisses++
        }

        val decoded = DownscaleDecoder.decode(bytes, maxDimension, cacheKey) ?: return null
        val bitmap = decoded.bitmap
        synchronized(lock) {
            val entry = Entry(bitmap, WeakReference(key))
            if (isRetained(cacheKey, key)) retained[cacheKey] = entry else cache.put(cacheKey, entry)
        }

        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(TAG, "get: decoded and cached bitmap for $cacheKey, " +
                "source=${decoded.source?.width}x${decoded.source?.height}, " +
                "target=${decoded.target?.width}x${decoded.target?.height}, " +
                "sampleSize=${decoded.sampleSize}, " +
                "size=${bitmap.width}x${bitmap.height}, " +
                "bytes=${bitmap.allocationByteCount / 1024}KB")
        }

        return bitmap
    }

    /** 잠금 안에서 — [cacheKey] 의 항목 중 [key] 인스턴스로 디코딩한 것. */
    private fun lookup(cacheKey: String, key: MediaBodyKey): Entry? {
        retained[cacheKey]?.let { if (it.key.get() === key) return it }
        return cache.get(cacheKey)?.takeIf { it.key.get() === key }
    }

    /** 잠금 안에서 — [cacheKey] 가 [key] 인스턴스로 보존 범위에 있는가. */
    private fun isRetained(cacheKey: String, key: MediaBodyKey?): Boolean =
        key != null && retainedKeys[cacheKey]?.get() === key

    /** 잠금 안에서 — [cacheKey] 가 [key] 인스턴스로 손상 확정됐는가. */
    private fun isFailed(cacheKey: String, key: MediaBodyKey): Boolean = failed[cacheKey]?.get() === key

    /** 잠금 안에서 — [next] 가 지금 보존 범위와 같은 키 인스턴스 집합인가. */
    private fun sameRetention(next: Map<String, WeakReference<MediaBodyKey>>): Boolean =
        next.size == retainedKeys.size &&
            next.all { (cacheKey, ref) -> retainedKeys[cacheKey]?.get().let { it != null && it === ref.get() } }

    /**
     * 캐시 통계 — `size`(LRU 가 쥔 비트맵의 바이트 합 — 항목 크기가 `allocationByteCount` 라 항목 수가 아니다) ·
     * `maxSize`(LRU 바이트 상한) · `retainedSize`(보존 범위가 쥔 비트맵의 바이트 합 — 상한 밖) · `hits` · `misses` ·
     * `hitRate`(hits / (hits + misses), 조회가 없으면 0) · `screenDecodes`(작업자가 실제로 디코드한 화면 원본 수 — 합친
     * 요청 · 버린 요청은 세지 않는다).
     *
     * hit 판정(캐시 키 + 원본 키 정체성)과 작업자의 합치기 · 버림 · 보존을 관측하는 진단 · 테스트 seam 이다.
     */
    fun getCacheStatistics(): Map<String, Any> = synchronized(lock) {
        val total = cacheHits + cacheMisses
        val hitRate = if (total > 0) cacheHits.toFloat() / total else 0f
        mapOf(
            "size" to cache.size(),
            "maxSize" to cache.maxSize(),
            "retainedSize" to retained.values.sumOf { it.bitmap.allocationByteCount },
            "hits" to cacheHits,
            "misses" to cacheMisses,
            "hitRate" to hitRate,
            "screenDecodes" to screenDecodes
        )
    }
}
