package com.starpiece.docunote.data.image

import com.starpiece.docunote.domain.image.ImageByteSink
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
import java.util.concurrent.ConcurrentHashMap

/**
 * Image media byte 메모리 store — DOCUNOTE-158 Iteration 13 Stage 5 (RC-IMAGE-5 + RC-IMAGE-7).
 *
 * # 책임 (Stage 5 — UDQ_ITER13-7 = A + UDQ_ITER13-8 = C 정합)
 *
 * `referenceKey: String` (`.dnote` v2.1 §6.6.4 의 `media/img-{uuid}.{ext}` 명명 규칙) → raw
 * byte payload (PNG / JPEG / WebP encoding) 매핑을 process-level 단일 인스턴스로 보관한다.
 * 본 store 는 [ImageByteSourceResolver] 를 구현하여 read-only 조회를 노출하면서, 동시에
 * [storeBytes] 등 mutator 를 제공하여 다음 wire 을 흡수한다:
 *
 * 1. **Image 삽입 시점** ([com.starpiece.docunote.application.viewmodel.ImageViewModel.insertImage])
 *    — SAF Content URI 안 byte 를 read 하여 `referenceKey` 와 함께 store 에 등록.
 *    이후 .dnote 저장 시 [com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer.serialize]
 *    가 `resolveBytes(referenceKey)` 로 조회하여 `media/` ZIP entry 로 영속화.
 * 2. **`.dnote` deserialize 시점** ([com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer.deserialize])
 *    — ZIP `media/` entry 를 read 하여 store 에 등록. 이후 렌더링 시점에
 *    [com.starpiece.docunote.presentation.image.rendering.ImageRendererImpl] 가 본 store 의
 *    `resolveBytes(referenceKey)` 를 [com.starpiece.docunote.presentation.image.cache.ImageBitmapCache]
 *    의 `byteSource` lambda 로 wire 하여 Bitmap 디코딩.
 *
 * # 단일 인스턴스 (DI singleton)
 *
 * 본 클래스는 [com.starpiece.docunote.di.ViewModelModule] 안 `single` 로 등록되어 process
 * 전역 1 인스턴스로 공유된다 — Editor / Library / PdfExporter / ThumbnailGenerator 모든 wire
 * site 가 동일 인스턴스를 참조해야 referenceKey → byte 매핑이 일관 보존된다.
 *
 * # Thread safety
 *
 * `ConcurrentHashMap` 을 사용하여 다중 thread 안 read / write race 차단. ImageViewModel 의
 * `Dispatchers.IO` byte 추출 ↔ 렌더링 thread (Compose Canvas) 의 read 가 서로 다른 thread
 * 에서 동시 진입할 수 있다.
 *
 * # 메모리 정책 (Stage 5 영역)
 *
 * 본 Stage 의 store 는 단순 in-memory `ConcurrentHashMap` 으로 시작한다. Document close /
 * 사용자 다른 문서 진입 시 명시적 [clear] 또는 [removeBytes] 호출이 필요하다 (Editor scope
 * close 시점). 메모리 압박 정책 (LRU 제한 / disk cache fallback) 은 후속 영역.
 *
 * # `android.*` / `androidx.*` 의존 0
 *
 * 본 클래스는 Data Layer 안 platform-agnostic 구현 — `java.util.concurrent.ConcurrentHashMap`
 * 만 의존. Android-specific byte source (예: SAF ContentResolver) 는 Presentation Layer
 * (ImageViewModel) 에서 byte 변환 후 본 store 에 등록.
 *
 * @see ImageByteSourceResolver
 * @see com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
 * @see com.starpiece.docunote.presentation.image.rendering.ImageRendererImpl
 */
class MediaBytesStore : ImageByteSourceResolver, ImageByteSink {

    private val map: ConcurrentHashMap<String, ByteArray> = ConcurrentHashMap()

    /**
     * [referenceKey] 의 raw byte payload 조회 ([ImageByteSourceResolver] 구현).
     *
     * @return store 에 등록된 byte 또는 등록되지 않았으면 `null`.
     */
    override fun resolveBytes(referenceKey: String): ByteArray? = map[referenceKey]

    /**
     * [referenceKey] → [bytes] 매핑을 store 에 등록 (덮어쓰기 허용) ([ImageByteSink] 구현).
     *
     * # 호출 시점
     *
     * 1. [com.starpiece.docunote.application.viewmodel.ImageViewModel.insertImage] — SAF Content
     *    URI 의 byte 를 read 한 직후, `EditorCommand.AddOverlay` dispatch 전.
     * 2. [com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer.deserialize] — ZIP
     *    `media/` entry 를 read 한 직후, [com.starpiece.docunote.domain.document.validation.DocumentValidator.validate]
     *    호출 전.
     *
     * @param referenceKey `.dnote` v2.1 §6.6.4 의 `media/img-{uuid}.{ext}` 명명 규칙.
     * @param bytes raw byte payload (PNG / JPEG / WebP encoding).
     */
    override fun storeBytes(referenceKey: String, bytes: ByteArray) {
        map[referenceKey] = bytes
    }

    /**
     * [referenceKey] 매핑 제거 (image 삭제 등 mutation 후 호출).
     *
     * 호출자는 [com.starpiece.docunote.application.viewmodel.ImageViewModel.deleteSelectedImage]
     * 등 image 제거 흐름에서 본 메서드를 호출하여 store 누적 메모리 회수.
     */
    fun removeBytes(referenceKey: String) {
        map.remove(referenceKey)
    }

    /**
     * store 안 모든 매핑 제거 (Editor scope close / 다른 문서 진입 시).
     */
    fun clear() {
        map.clear()
    }

    /**
     * 현재 store 안 등록된 referenceKey 의 read-only snapshot — 직렬화 시점에 활용 (deterministic
     * traversal 영역).
     */
    fun keys(): Set<String> = map.keys.toSet()

    /**
     * store 안 매핑 개수 — 단위 테스트 / 메모리 모니터링 용.
     */
    fun size(): Int = map.size
}
