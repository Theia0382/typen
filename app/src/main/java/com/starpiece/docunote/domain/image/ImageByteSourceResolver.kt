package com.starpiece.docunote.domain.image

/**
 * Image byte source resolver — Page-First Domain Model v2 정합 (DOCUNOTE-158 Iteration 13 Stage 5).
 *
 * # 책임 (UDQ_ITER13-8 = C — DIP 정합)
 *
 * v2 [com.starpiece.docunote.domain.document.model.ImageElement] 의
 * `referenceKey: String` (`.dnote` v2.1 §6.6.4 의 `media/img-{uuid}.{ext}` 명명 규칙) 에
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
 * Domain Layer 의 platform-agnostic 정책 (DOCUNOTE-149 §1) 을 준수한다 — 본 interface 는
 * `ByteArray` (kotlin/JVM 표준) 만 사용한다.
 *
 * # 호출 시점 (RC-IMAGE-7 결선)
 *
 * 1. **렌더링 시점**: [com.starpiece.docunote.presentation.image.cache.ImageBitmapCache.get]
 *    의 `byteSource` lambda 안에서 `resolveBytes(referenceKey)` 호출 — Bitmap 디코딩 byte
 *    공급. 캐시 hit 시 호출 0, miss 시 1회 호출 (Stage 5 §4.6.4).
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
     *   (`.dnote` v2.1 §6.6.4 의 `media/img-{uuid}.{ext}` 명명 규칙).
     * @return raw byte payload (PNG / JPEG / WebP 인코딩) 또는 store 에 없으면 `null`.
     */
    fun resolveBytes(referenceKey: String): ByteArray?

    companion object {
        /**
         * Empty resolver — 항상 `null` 을 반환하는 no-op 구현.
         *
         * # 사용처 (Stage 5 default)
         *
         * - 단위 테스트 — `MediaBytesStore` 인스턴스 주입 비용 회피.
         * - DI 미정의 fallback — Image 영역 wire 가 누락된 호출자가 본 default 로 안전하게
         *   동작 (placeholder 렌더 + media/ entry skip).
         * - [com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer] 의 무인자
         *   constructor — Stage 4 시점의 호출자 (테스트 / 단순 경로) 를 보존.
         */
        val EMPTY: ImageByteSourceResolver = object : ImageByteSourceResolver {
            override fun resolveBytes(referenceKey: String): ByteArray? = null
        }
    }
}

/**
 * Image media byte sink — DOCUNOTE-158 Iteration 13 Stage 5 (RC-IMAGE-5 deserialize 결선).
 *
 * # 책임 (UDQ_ITER13-8 = C — DIP 정합)
 *
 * `referenceKey: String` (`.dnote` v2.1 §6.6.4 의 `media/img-{uuid}.{ext}` 명명 규칙) → raw
 * byte payload (PNG / JPEG / WebP encoding) write 를 추상화한다. `.dnote` deserialize 시점
 * 안 [com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer.deserialize] 가
 * ZIP `media/` entry 의 byte 를 본 sink 로 위임 등록한다.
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
     * @param referenceKey `.dnote` v2.1 §6.6.4 의 `media/img-{uuid}.{ext}` 명명 규칙.
     * @param bytes raw byte payload (PNG / JPEG / WebP encoding).
     */
    fun storeBytes(referenceKey: String, bytes: ByteArray)

    companion object {
        /**
         * No-op sink — store 호출을 silent discard 하는 default 구현.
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
        }
    }
}
