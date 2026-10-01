package com.starpiece.docunote.domain.image

/**
 * Image byte source resolver — Page-First Domain Model.
 *
 * # 책임 (DIP 정합)
 *
 * [com.starpiece.docunote.domain.document.model.ImageElement] 의
 * `referenceKey: String` (`.dnote` 형식 Spec §6.6.4 의 `media/img-{uuid}.{ext}` 명명 규칙) 에
 * 대응하는 raw byte payload (PNG / JPEG / WebP 인코딩된 binary) 의 read-only 조회를
 * 추상화한다. Domain Layer 안 *interface 만* 위치하며, 구현은 Data / Presentation Layer
 * 영역에서 wire 된다.
 *
 * # DIP (Dependency Inversion Principle) — Architecture 정합
 *
 * Domain Layer 가 Data / Presentation Layer 의 byte 소스 (memory store / disk cache /
 * SAF Content URI 등) 에 직접 의존하지 않도록, 본 interface 가 inversion boundary 를
 * 형성한다. 호출자 ([com.starpiece.docunote.presentation.image.rendering.ImageRendererImpl] /
 * [com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer]) 는 본 interface
 * 만 의존하며, Data Layer 안 [com.starpiece.docunote.data.image.MediaBytesStore] 가 read +
 * write 양쪽 책임을 묶어 구현한다.
 *
 * # `android.*` / `androidx.*` 의존 0
 *
 * Domain Layer 의 platform-agnostic 정책을 준수한다 — 본 interface 는
 * `ByteArray` (kotlin/JVM 표준) 만 사용한다.
 *
 * # 호출 시점 (RC-IMAGE-7 결선)
 *
 * 1. **렌더링 시점**: [com.starpiece.docunote.presentation.image.cache.ImageBitmapCache.get]
 *    의 `byteSource` lambda 안에서 `resolveBytes(referenceKey)` 호출 — Bitmap 디코딩 byte
 *    공급. 캐시 hit 시 호출 0, miss 시 1회 호출.
 * 2. **직렬화 시점**: [com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer.serialize]
 *    안 `extractAndReplaceImages` 가 [com.starpiece.docunote.domain.document.model.Document]
 *    의 [com.starpiece.docunote.domain.document.model.Page.overlays] 안
 *    [com.starpiece.docunote.domain.document.model.ImageElement] 를 traversal 하며
 *    `resolveBytes(referenceKey)` 호출 — `.dnote` ZIP `media/` entry write byte 공급.
 *
 * # nullable 반환 의미
 *
 * `referenceKey` 에 대응하는 byte 가 store 에 없으면 `null` 반환. 호출자는:
 *
 * - 렌더링 시점: placeholder 렌더 fallback
 * - 직렬화 시점: 해당 image 의 media/ entry write skip (`.dnote` corrupted-but-loadable
 *   상태 — 후속 deserialize 시 [com.starpiece.docunote.domain.exception.CorruptedContainerException]
 *   발생 가능)
 *
 * @see com.starpiece.docunote.domain.document.model.ImageElement
 * @see com.starpiece.docunote.presentation.image.cache.ImageBitmapCache
 */
interface ImageByteSourceResolver {

    /**
     * [referenceKey] 의 raw byte payload 를 조회한다.
     *
     * @param referenceKey [com.starpiece.docunote.domain.document.model.ImageElement.referenceKey]
     *   (`.dnote` 형식 Spec §6.6.4 의 `media/img-{uuid}.{ext}` 명명 규칙).
     * @return raw byte payload (PNG / JPEG / WebP 인코딩) 또는 store 에 없으면 `null`.
     */
    fun resolveBytes(referenceKey: String): ByteArray?

    companion object {
        /**
         * Empty resolver — 항상 `null` 을 반환하는 no-op 구현.
         *
         * # 사용처 (default)
         *
         * - 단위 테스트 — `MediaBytesStore` 인스턴스 주입 비용 회피.
         * - DI 미정의 fallback — Image 영역 wire 가 누락된 호출자가 본 default 로 안전하게
         *   동작 (placeholder 렌더 + media/ entry skip).
         * - [com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer] 의 무인자
         *   constructor — 기존 호출자 (테스트 / 단순 경로) 를 보존.
         */
        val EMPTY: ImageByteSourceResolver = object : ImageByteSourceResolver {
            override fun resolveBytes(referenceKey: String): ByteArray? = null
        }
    }
}

/**
 * Image media byte sink.
 *
 * # 책임 (DIP 정합)
 *
 * `referenceKey: String` (`.dnote` 형식 Spec §6.6.4 의 `media/img-{uuid}.{ext}` 명명 규칙) → raw
 * byte payload (PNG / JPEG / WebP encoding) write 를 추상화한다. `.dnote` deserialize 시점
 * 안 [com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer.deserialize] 가
 * ZIP `media/` entry 의 byte 를 본 sink 로 위임 등록한다. 등록한 쪽이 그 등록을 문서에 넣지 않고 끝낼 때
 * 거두는 철회([discardBytes])도 같은 쓰기 측 연산이라 이 포트가 맡는다.
 *
 * # DIP — Architecture 정합
 *
 * Data Layer 안 [com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer] 가
 * Presentation Layer 안 store 구현체 (`MediaBytesStore`) 에 직접 의존하지 않도록, 본 interface
 * 가 inversion boundary 를 형성한다.
 *
 * # `android.*` / `androidx.*` 의존 0
 *
 * Domain Layer 의 platform-agnostic 정책 준수.
 *
 * @see ImageByteSourceResolver
 * @see com.starpiece.docunote.data.image.MediaBytesStore
 */
interface ImageByteSink {

    /**
     * [referenceKey] → [bytes] 매핑을 sink 에 등록 (덮어쓰기 허용).
     *
     * @param referenceKey `.dnote` 형식 Spec §6.6.4 의 `media/img-{uuid}.{ext}` 명명 규칙.
     * @param bytes raw byte payload (PNG / JPEG / WebP encoding).
     */
    fun storeBytes(referenceKey: String, bytes: ByteArray)

    /**
     * [referenceKey] 의 등록을 철회한다 — 등록된 적이 없는 key 면 아무 일도 하지 않는다.
     *
     * # 호출 조건
     *
     * **문서에 한 번도 들어가지 않은** referenceKey 에만 부른다(예: 등록은 했지만 문서에 넣지 않고 끝난
     * 이미지). 문서에 들어간 적이 있는 이미지의 바이트에는 부르지 않는다 — 그 이미지는 삭제 뒤 Undo 로
     * 되살아날 수 있고, 편집 화면을 떠난 뒤에도 저장이 이어질 수 있어 바이트가 없으면 그 저장 파일에서
     * 이미지가 빠진다.
     *
     * @param referenceKey 철회할 등록의 key.
     */
    fun discardBytes(referenceKey: String)

    companion object {
        /**
         * No-op sink — store · discard 호출을 silent 무시하는 default 구현.
         *
         * # 사용처
         *
         * - 단위 테스트 — `MediaBytesStore` 인스턴스 주입 비용 회피.
         * - DI 미정의 fallback — wire 가 누락된 호출자에서 byte 등록이 silent 무시 (functional
         *   영역 영향 0, deserialize 후 렌더링 시 placeholder 만 표시).
         */
        val NOOP: ImageByteSink = object : ImageByteSink {
            override fun storeBytes(referenceKey: String, bytes: ByteArray) {
                // no-op
            }

            override fun discardBytes(referenceKey: String) {
                // no-op
            }
        }
    }
}
