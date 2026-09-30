package com.starpiece.docunote.data.image

import com.starpiece.docunote.domain.image.ImageByteSink
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
import java.util.concurrent.ConcurrentHashMap

/**
 * Image media byte 메모리 store.
 *
 * # 책임
 *
 * `referenceKey: String` (`.dnote` 형식 Spec §6.6.4 의 `media/img-{uuid}.{ext}` 명명 규칙) → raw
 * byte payload (PNG / JPEG / WebP encoding) 매핑을 process-level 단일 인스턴스로 보관한다.
 * 본 store 는 [ImageByteSourceResolver] 를 구현하여 read-only 조회를 노출하면서, 동시에
 * [storeBytes] 등 mutator 를 제공하여 다음 wire 을 흡수한다:
 *
 * 1. **Image 배치 준비 시점** ([com.starpiece.docunote.application.viewmodel.ImageViewModel.prepareImagePlacement])
 * — SAF Content URI 안 byte 를 read 하여 `referenceKey` 와 함께 store 에 등록. 배치가 확정 없이
 * 끝나면 그 등록을 철회한다([discardBytes]).
 * 이후 .dnote 저장 시 [com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer.serialize]
 * 가 `resolveBytes(referenceKey)` 로 조회하여 `media/` ZIP entry 로 영속화.
 * 2. **`.dnote` deserialize 시점** ([com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer.deserialize])
 * — ZIP `media/` entry 를 read 하여 store 에 등록. 이후 렌더링 시점에
 * [com.starpiece.docunote.presentation.image.rendering.ImageRendererImpl] 가 본 store 의
 * `resolveBytes(referenceKey)` 를 [com.starpiece.docunote.presentation.image.cache.ImageBitmapCache]
 * 의 `byteSource` lambda 로 wire 하여 Bitmap 디코딩.
 *
 * # 단일 인스턴스 (DI singleton)
 *
 * 본 클래스는 [com.starpiece.docunote.di.dataModule] 안 `single` 로 등록되어 process
 * 전역 1 인스턴스로 공유된다 — Editor / Library / PdfExporter / ThumbnailGenerator 모든 wire
 * site 가 동일 인스턴스를 참조해야 referenceKey → byte 매핑이 일관 보존된다.
 *
 * # Thread safety
 *
 * `ConcurrentHashMap` 을 사용하여 다중 thread 안 read / write race 차단. ImageViewModel 의
 * `Dispatchers.IO` byte 추출 ↔ 렌더링 thread (Compose Canvas) 의 read 가 서로 다른 thread
 * 에서 동시 진입할 수 있다.
 *
 * # 메모리 정책 — 문서에 들어간 byte 는 회수하지 않는다 (현행 사실)
 *
 * 본 store 는 단순 in-memory `ConcurrentHashMap` 이며 상한이 없다. 문서에 한 번이라도 들어간 이미지의
 * byte 는 어느 production 경로에서도 제거하지 않는다 — 이미지를 삭제해도, Editor scope 가 close 돼도
 * 등록된 byte 는 그대로 남는다. production 코드가 제거 연산을 부르는 곳은 등록 철회 [discardBytes]
 * (문서에 한 번도 들어가지 않은 key 전용 — [ImageByteSink.discardBytes] 호출 조건)의 [removeBytes] 위임
 * 하나뿐이고, [clear] 는 호출되지 않는다. 단순히 삭제·scope close 시점에 회수를 붙이면 두 가지가 깨진다: 삭제를
 * Undo 로 되돌려도 byte 가 이미 없어 이미지가 복원되지 않고, scope close 뒤에도 ON_PAUSE
 * 즉시 저장 · "지금 저장" 이 이어질 수 있어 저장 시점에 참조하는 byte 가 없어진다 — 두 경우
 * 모두 media 가 누락된 채 기록되어 그 `.dnote` 파일이 다시 열리지 않는다. 회수 자체는 목표
 * 설계다(참고: Image Spec §3.1). 메모리 압박 정책 (LRU 제한 / disk cache fallback) 도 미적용.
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
 * 1. [com.starpiece.docunote.application.viewmodel.ImageViewModel.prepareImagePlacement] — SAF
 * Content URI 의 byte 를 read 한 직후, 배치 확정의 `EditorCommand.AddOverlay` dispatch 전.
 * 2. [com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer.deserialize] — ZIP
 * `media/` entry 를 read 한 직후, [com.starpiece.docunote.domain.document.validation.DocumentValidator.validate]
 * 호출 전.
 *
 * @param referenceKey `.dnote` 형식 Spec §6.6.4 의 `media/img-{uuid}.{ext}` 명명 규칙.
 * @param bytes raw byte payload (PNG / JPEG / WebP encoding).
 */
 override fun storeBytes(referenceKey: String, bytes: ByteArray) {
 map[referenceKey] = bytes
 }

 /**
 * [referenceKey] 의 등록을 철회한다 ([ImageByteSink] 구현) — [removeBytes] 와 같은 제거다.
 *
 * 문서에 한 번도 들어가지 않은 referenceKey 에만 부른다([ImageByteSink.discardBytes] 호출 조건).
 * 문서에 들어간 적이 있는 이미지의 바이트에는 클래스 KDoc "메모리 정책" 절의 두 이유가 그대로
 * 적용되므로 부르지 않는다.
 *
 * @param referenceKey 철회할 등록의 key. 등록되지 않은 key 면 아무 일도 하지 않는다.
 */
 override fun discardBytes(referenceKey: String) {
 removeBytes(referenceKey)
 }

 /**
 * [referenceKey] 매핑을 제거한다.
 *
 * production 코드의 호출자는 등록 철회 [discardBytes] 하나다 — 문서에 들어간 적이 있는 이미지의 byte 는
 * 제거하지 않는다(클래스 KDoc "메모리 정책" 절이 그 이유를 적는다).
 */
 fun removeBytes(referenceKey: String) {
 map.remove(referenceKey)
 }

 /**
 * store 안 모든 매핑을 제거한다. 현재 어떤 production 호출자도 없다 — 클래스 KDoc "메모리 정책" 절.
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
