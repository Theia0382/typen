package com.starpiece.docunote.data.serializer.dnote

import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.internal.ImageData
import com.starpiece.docunote.data.serializer.dnote.io.NoCloseInputStream
import com.starpiece.docunote.data.serializer.dnote.io.NoCloseOutputStream
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.normalizedStacking
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.document.version.DnoteFormatVersion
import com.starpiece.docunote.domain.exception.CorruptedContainerException
import com.starpiece.docunote.domain.exception.DeserializationException
import com.starpiece.docunote.domain.exception.InvalidDnoteFormatException
import com.starpiece.docunote.domain.exception.SerializationException
import com.starpiece.docunote.domain.exception.UnsupportedFormatVersionException
import com.starpiece.docunote.domain.image.ImageByteSink
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
import com.starpiece.docunote.domain.image.model.ImageMedia
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.ClassDiscriminatorMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.contextual
import kotlinx.serialization.modules.plus
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.time.Instant
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * .dnote 파일 형식 (ZIP 컨테이너) Document 직렬화기 — **v2.x**.
 *
 * 형식 구조 (v2.7):
 * ```
 * .dnote (ZIP)
 * ├── mimetype (entry 0, STORED, 고정 내용)
 * ├── media/ (선택, STORED)
 * │ └── img-{uuid}.{ext}
 * ├── document.json (DEFLATED level 6)
 * └── manifest.json (DEFLATED, 마지막 entry)
 * ```
 *
 * 책임:
 * - Document → .dnote ZIP 직렬화 (1-pass + DigestOutputStream tee)
 * - .dnote ZIP → Document 역직렬화
 * - SHA-256 무결성 검증 (document.json, media entries)
 * - 형식 버전 호환성 (Loose, Major 일치) 검증 — 현재 Major 2
 * - sealed `Page` / `PageElement` polymorphic 직렬화
 * - **manifest.displayName ← Document.metadata.displayName SSoT 동기화 **
 *
 * 자원 관리: serialize/deserialize 모두 전달받은 Stream 을 close 하지 않습니다.
 *
 * # 산출물 (displayName SSoT)
 *
 * **SSoT 결정 (.dnote 형식 Spec §5.6):**
 *
 * Document.metadata.displayName 이 displayName 의 단일 진실 공급원 (SSoT) 이며,
 * `manifest.json.displayName` 은 그 *직렬화 사본* 입니다 (라이브러리 인덱스 자가 복구
 * 및 외부 사용자/리더 도구가 ZIP 컨테이너를 풀지 않고도 표시 이름을 얻을 수 있도록
 * 보조 공급).
 *
 * **manifest.displayName 산출 계약:**
 *
 * [serialize] (`DocumentSerializer` 인터페이스 구현, 1-arg `(Document, OutputStream)`) 은
 * `document.metadata?.displayName` 을 자동 추출하여 manifest 에 반영한다. metadata 미설정
 * 또는 `displayName == null` 이면 빈 문자열 (`""`) 으로 fallback 한다 (Library 자가 복구가
 * 파일 이름 등으로 fallback 처리 — `DnoteManifest.displayName` 의 기본값 정책 동일).
 * displayName 을 별도 인자로 받는 오버로드는 없다 — 호출처 (예: `LocalLibraryRepository.createDocument`
 * / `rename`) 는 사전에 `Document.metadata.displayName` 을 갱신한 뒤 1-arg `serialize` 를 호출한다.
 *
 * **manifest.displayName 자동 동기화 흐름:**
 *
 * ```text
 * 호출처가 Document.metadata.displayName = "회의록"으로 갱신
 * ↓
 * serialize(document, output)
 * ↓
 * 내부에서 document.metadata?.displayName ?: "" 추출
 * ↓
 * DnoteManifest(displayName = "회의록", ...) 생성
 * ↓
 * manifest.json 에 "회의록" 으로 영속화
 * ```
 *
 * # 직렬화 구조
 *
 * - Document 자식 컬렉션: `pages: List<Page>` (sealed PermanentPage / EphemeralPage).
 * - 텍스트 흐름 owner: PermanentPage 가 자기 `TextFlow` owner, EphemeralPage 가 viewport.
 * - overlay element: `PageElement` (StrokeElement / ShapeElement / ImageElement 3 종 sealed).
 * - 부모 참조: 단방향 트리 (reflection 기반 부모 참조 복원기 없음).
 * - 이미지 바이너리: `ImageElement.media` — `document.json` 에는 참조 키 문자열(`media/...`)만 쓰고
 *   바이너리는 별도 ZIP entry ([ImageMediaSerializer]).
 * - id 타입: typed `value class` (5 종 — DocumentId / PageId / ElementId / ParagraphId / RunId).
 * - manifest.displayName: Document.metadata.displayName SSoT.
 *
 * @see DocumentSerializer
 * @see DnoteFormat
 * @see DnoteManifest
 * @see DnotePartEntry
 * @see DnoteFormatVersion
 * @see com.starpiece.docunote.domain.document.model.DocumentMetadata
 */
class DnoteDocumentSerializer(
 private val json: Json = createDefaultJson(),
 /**
 * Image byte 조회기.
 *
 * `serialize` 시점에 [com.starpiece.docunote.domain.document.model.ImageElement] 의
 * `referenceKey` 를 본 resolver 로 lookup 하여 raw byte 를 ZIP `media/` entry 로 영속화한다.
 * default 는 [ImageByteSourceResolver.EMPTY] — image byte 영역이 wire 되지 않은 호출자
 * (단위 테스트 / 시점 본문) 에서는 `null` 반환으로 media/ entry write 가 skip
 * (호환 fallback).
 *
 * (ContentResolver.openInputStream + ByteArray) 정합 — SAF Content URI
 * 안 byte 추출은 호출자 ([com.starpiece.docunote.application.viewmodel.ImageViewModel.prepareImagePlacement])
 * 가 수행하여 [com.starpiece.docunote.data.image.MediaBytesStore] (ImageByteSourceResolver
 * + ImageByteSink 구현) 에 등록한다. 본 serializer 는 store 의 read interface 만 의존.
 */
 private val imageByteSourceResolver: ImageByteSourceResolver = ImageByteSourceResolver.EMPTY,
 /**
 * Image byte 등록기.
 *
 * `deserialize` 시점에 ZIP `media/` entry 의 byte 를 본 sink 에 등록하여 후속 렌더링
 * 흐름이 [com.starpiece.docunote.presentation.image.cache.ImageBitmapCache] 의 `byteSource`
 * lambda 안에서 lookup 가능하도록 한다. default 는 [ImageByteSink.NOOP] — 호환 fallback.
 */
 private val imageByteSink: ImageByteSink = ImageByteSink.NOOP
) : DocumentSerializer {

 // 기본 생성자 (외부 호출자용) — primary constructor 의 `json: Json = createDefaultJson()`,
 // `imageByteSourceResolver: ImageByteSourceResolver = ImageByteSourceResolver.EMPTY`,
 // `imageByteSink: ImageByteSink = ImageByteSink.NOOP` default 가 자동 적용됩니다 (Java/Kotlin
 // 모두 호환). 본 클래스는 [Json] + Image byte resolver / sink 만 주입받습니다.

 /**
 * `document.json` 쓰기용 Json — [json] 에 [ImageMedia] 쓰기 serializer 를 결선한 것.
 * 이미지 element 의 미디어를 참조 키 문자열로 쓴다([documentWriteJson]).
 */
 private val writeJson: Json = documentWriteJson(json)

 /**
 * Document 를 .dnote ZIP 형식으로 [output] 에 직렬화합니다.
 *
 * [DocumentSerializer] 인터페이스 계약 구현 — 단일 직렬화 진입점.
 *
 * # displayName SSoT
 *
 * 본 메서드는 [com.starpiece.docunote.domain.document.model.Document.metadata]?.[com.starpiece.docunote.domain.document.model.DocumentMetadata.displayName]
 * 을 자동 추출하여 [DnoteManifest.displayName] 에 영속화합니다 (직렬화 사본).
 * displayName 의 단일 진실 공급원 (SSoT) 은 `Document.metadata.displayName` 입니다 —
 * 호출처는 직렬화 *전에* metadata 를 갱신한 뒤 본 메서드를 호출해야 합니다.
 *
 * - `document.metadata == null` → manifest.displayName = `""` (빈 문자열 fallback,
 * Library 자가 복구가 파일 이름 등으로 fallback 처리)
 * - `document.metadata.displayName == null` → manifest.displayName = `""` (동일)
 * - `document.metadata.displayName == "회의록"` → manifest.displayName = `"회의록"`
 *
 * displayName 은 항상 Document.metadata.displayName SSoT 에서 읽습니다 — 외부 인자로
 * 전달하는 패턴은 SSoT 정책에 위배되므로 사용하지 않습니다.
 *
 * # 동작
 *
 * 본 메서드는 ZIP 외피 (mimetype + manifest + document.json + media) 의 형식 정합을
 * 보장하며, 보장 범위는 다음과 같습니다:
 *
 * - 이미지 없는 Document → 정상 .dnote 직렬화 (sealed `Page` / `PageElement` polymorphic
 * 직렬화 + value class Identifiers inline 자동 흡수).
 * - 이미지 포함 Document → 본 메서드는 page 트리를 traversal 하여
 * [com.starpiece.docunote.domain.document.model.ImageElement] 의 `referenceKey` 를
 * [imageByteSourceResolver] 로 lookup, byte 가 등록된 element 의 raw byte 를 ZIP
 * `media/` entry 로 영속화합니다 . [imageByteSourceResolver] 가
 * default ([com.starpiece.docunote.domain.image.ImageByteSourceResolver.EMPTY]) 인 호출
 * 경로에서는 byte 가 모두 누락되어 .dnote 가 corrupted-but-loadable 상태로 영속화됩니다 —
 * 생성된 .dnote 를 본 클래스의 [deserialize] 로 다시 읽으면 [restoreImages] 가
 * `referenceKey` 누락을 감지하여 [CorruptedContainerException] 을 발생시킵니다 (호환
 * fallback 영역).
 *
 * @param document 직렬화할 Document. `metadata.displayName` 이 manifest 로 자동 동기화됨.
 * @param output 직렬화 결과를 받을 OutputStream (호출자가 close 책임)
 * @throws SerializationException kotlinx.serialization 실패 또는 도메인 무결성 오류
 * @throws java.io.IOException 스트림 쓰기 실패
 */
 @OptIn(ExperimentalSerializationApi::class)
 override fun serialize(document: Document, output: OutputStream) {
 try {
 // displayName SSoT 동기화: Document.metadata.displayName 추출.
 // 호출처는 본 메서드 호출 전에 metadata 를 갱신해야 함 (displayName 을 인자로 받지 않는다).
 val displayName = document.metadata?.displayName ?: ""

 // — extractAndReplaceImages 가 Page 트리를 traversal 하여 ImageElement
 // 를 식별합니다. ImageElement 는 referenceKey 만 보유하므로 Document mutation
 // 은 발생하지 않습니다.
 // imageByteSourceResolver 가 referenceKey → bytes resolve
 // 하여 ImageData Map 산출, writeMediaEntries 로 ZIP `media/` entry 영속화.
 val (transformedDoc, images) = extractAndReplaceImages(document)

 // ZipOutputStream 준비 (NoCloseOutputStream 으로 underlying 보호)
 val noCloseOut = NoCloseOutputStream(output)
 val zip = ZipOutputStream(noCloseOut, Charsets.UTF_8).apply {
 setLevel(DEFLATE_LEVEL)
 }

 try {
 val parts = mutableListOf<DnotePartEntry>()

 // mimetype entry (STORED, 첫 entry, 자체 체크섬 없음)
 writeMimetypeEntry(zip)

 // media/* entries (STORED, SHA-256 누적) — byte 주입
 // path 활성화. images Map 의 entry 별로 ZIP STORED + DnotePartEntry 추가.
 parts += writeMediaEntries(zip, images)

 // document.json entry (DEFLATED, SHA-256 누적) — entity 직렬화는 kotlinx.serialization 자동 (sealed Page / PageElement polymorphism 검증)
 parts += writeDocumentEntry(zip, transformedDoc)

 // manifest.json entry (DEFLATED, 마지막)
 val now = Instant.now().toString()
 val manifest = DnoteManifest(
 format = DnoteFormat.FORMAT_IDENTIFIER,
 formatVersion = DnoteFormat.CURRENT_FORMAT_VERSION,
 appVersion = BuildConfig.VERSION_NAME,
 // displayName SSoT: Document.metadata.displayName 의 직렬화 사본.
 displayName = displayName,
 createdAt = now,
 modifiedAt = now,
 parts = parts
 )
 writeManifestEntry(zip, manifest)

 zip.finish() // central directory 작성
 } finally {
 // ZipOutputStream.close() 가 Deflater 자원 해제까지 수행.
 // NoCloseOutputStream 이 underlying 보호.
 zip.close()
 }
 } catch (e: kotlinx.serialization.SerializationException) {
 throw SerializationException(
 "Failed to serialize document: ${document.id.raw}",
 e
 )
 }
 // IOException 은 그대로 전파 (인터페이스 계약)
 }

 /**
 * .dnote ZIP 형식 [input] 으로부터 Document 를 역직렬화합니다.
 *
 * 단계:
 * 1. 모든 ZIP entry 메모리 Map 보관 + mimetype entry 검증 (이름 + 내용)
 * 2. manifest.json 파싱 (DnoteManifest)
 * 3. formatVersion 호환성 검증 (Loose, Major 일치) — 현재 Major 2
 * 4. manifest.parts 체크섬 검증 (필수 part 존재 + SHA-256 일치)
 * 5. document.json 역직렬화 (Document, sealed Page / PageElement polymorphic decode)
 * 6. media entry → ImageElement referenceKey resolution
 * 7. **Domain invariant 검증** ([DocumentValidator.validate])
 *
 * 양방향 부모 참조를 보유하지 않으므로 reflection 기반 부모 참조 복원기
 * 단계는 존재하지 않습니다.
 *
 * # schemaVersion loose 검증 + DocumentValidator 자동 호출
 *
 * **schemaVersion / formatVersion loose 검증:** 본 메서드의 step 3
 * ([verifyVersion]) 은 [DnoteFormatVersion.isCompatibleWith] 의 *Major 일치* 정책
 * 만으로 호환성을 판정합니다 (Loose). 즉:
 *
 * - reader v2.3 + file v1.x (major = 1) → [UnsupportedFormatVersionException]
 * - reader v2.3 + file v2.99 (major = 2, minor = 99) → 정상 로드 (loose)
 * - reader v2.3 + file v3.0 (major = 3) → [UnsupportedFormatVersionException]
 *
 * `document.json` 의 `schemaVersion` 필드 (만약 향후 추가된다면) 는 별도 검증을
 * 수행하지 않으며 [Json.ignoreUnknownKeys] = `true` 로 자동 흡수됩니다 (forward
 * compat). 검증의 단일 진실 공급원은 `manifest.formatVersion` 입니다 (.dnote 형식 Spec
 * §8.3).
 *
 * **DocumentValidator 자동 호출 :** step 5 의
 * [parseDocument] 가 [Document] 인스턴스를 생성한 직후 (step 6 의 media 정합
 * 검증을 통과한 뒤) [DocumentValidator.validate] 를 자동 호출하여 도메인 관계
 * invariant (I-D2 / I-D3 / I-D4 / I-D5 / I-D6 / I-PP2 / I-PP3 / I-PP4 /
 * I-EP2 / I-EP4 / I-TF1) 위반 여부를 검증합니다.
 *
 * 호출 위치는 본 메서드 내부 *단일 지점* — [parseDocument] 또는 [restoreImages]
 * 에서 추가 호출하지 않으며, 다른 외부 호출 site (예:
 * [com.starpiece.docunote.data.repository.LocalDocumentRepository]) 의 호출은
 * 별개 정책으로 보존됩니다 (방어적 다중 호출 무해 — 같은 결과 도달).
 *
 * 위반 시 [DomainInvariantViolation] 이 *그대로* 호출자에게 전파됩니다 — 본
 * 메서드는 wrap 하지 않습니다. 호출자 (예:
 * [com.starpiece.docunote.data.repository.LocalDocumentRepository.loadDocument])
 * 가 application-level 예외로 wrap 할 책임을 갖습니다 (정책 일치).
 *
 * 이 "wrap 하지 않음" 계약은 Editor 로드 실패 진단성의 전제다 —
 * [com.starpiece.docunote.data.repository.LocalDocumentRepository.loadDocument] 가
 * 이 예외를 cause 로 보존한 채 `DeserializationException` 으로 재포장하고, Editor
 * 화면이 그 cause chain 에서 `invariantId` 를 복원해 표출한다. 여기서 위반을 cause
 * 없이 재포장하면 화면 진단성이 조용히 후퇴한다.
 *
 * **forward compat — sealed unknown 자식 strict-fail:** sealed
 * [com.starpiece.docunote.domain.document.model.Page] / sealed
 * [com.starpiece.docunote.domain.document.model.PageElement] 의 polymorphic
 * decode 는 kotlinx.serialization 기본 동작에 따라 미등록 discriminator (예:
 * `"chart"`) 만나면 [kotlinx.serialization.SerializationException] 을 throw 하며,
 * [parseDocument] 의 catch 블록이 이를 [DeserializationException] 으로 wrap 합니다.
 * 명시 fallback class 는 도입하지 않으며, 본 정책으로
 * 미래 도입될 sealed 자식 type 이 v2.x reader 에 의해 *조용히 누락 (silent drop)*
 * 되는 위험을 차단합니다.
 *
 * 자원 관리: [input] 스트림은 close 되지 않습니다 (인터페이스 계약).
 *
 * @param input .dnote ZIP 데이터를 제공하는 InputStream
 * @return 복원된 [Document] (도메인 관계 invariant 검증 통과)
 * @throws InvalidDnoteFormatException mimetype 검증 실패
 * @throws CorruptedContainerException 컨테이너 무결성 손상
 * @throws UnsupportedFormatVersionException Major 버전 불일치 (loose)
 * @throws DeserializationException 도메인 역직렬화 실패 (sealed unknown discriminator 포함)
 * @throws DomainInvariantViolation 도메인 관계 invariant 위반
 * @throws java.io.IOException 스트림 읽기 실패
 * @see deserializeForRecovery (복구 전용 — validate 생략, 소비자는 사이드카 저장소 1곳으로 격리)
 */
 override fun deserialize(input: InputStream): Document {
 // 1~6 단계는 deserializeCommon 이 공통 수행 (DRY — deserializeForRecovery 와 공유).
 val document = deserializeCommon(input)

 // 7. Domain 관계 invariant 검증 (DocumentValidator 자동 호출).
 // 위반 시 DomainInvariantViolation 이 그대로 호출자에게 전파됨 (wrap 하지 않음 —
 // DocumentValidator 동작 그대로). 본 호출은 deserialize 내부 *단일 지점* 이며,
 // parseDocument / restoreImages 에서 추가 호출하지 않음.
 DocumentValidator.validate(document)

 return document
 }

 /**
 * 복구 전용 역직렬화 — [deserialize] 의 1~6 단계와 동일하되 7단계
 * ([DocumentValidator.validate]) 만 생략합니다.
 *
 * # 사용 제약
 *
 * 소비자는 [com.starpiece.docunote.data.library.SidecarRecoverySnapshotStore] 1곳으로
 * 격리됩니다. 표준 로드 경로(예: [com.starpiece.docunote.data.repository.LocalDocumentRepository])
 * 에서 본 함수를 호출하는 것은 도메인 검증 게이트 우회이므로 금지됩니다 — 본 함수가
 * 반환하는 [Document] 는 도메인 관계 invariant 를 만족한다는 보장이 없습니다.
 *
 * # 근거
 *
 * 저장 실패 시점의 편집 스냅샷은 저장 게이트를 통과하지 못했을 수 있는 상태(예:
 * 진행 중인 편집이 만드는 일시적 invariant 위반)를 포함할 수 있으므로, 격리 보존된
 * 스냅샷을 다시 읽어들이는 경로는 그 상태를 도메인 관계 invariant 검증
 * ([DocumentValidator]) 없이 복원할 수 있어야 합니다. 단일 인스턴스 invariant (모델
 * init 에서 강제되는 규칙)는 이 경로에서도 그대로 적용되며 우회 대상이 아닙니다.
 * 복원된 문서가 다시 표준 저장 경로로 들어가면 [DocumentValidator.validate] 가
 * 통상적으로 재적용되어 최종 방어선이 유지됩니다.
 *
 * 자원 관리: [input] 스트림은 close 되지 않습니다 (인터페이스 계약 — [deserialize] 와 동일).
 *
 * @param input .dnote ZIP 데이터를 제공하는 InputStream
 * @return 복원된 [Document] (도메인 관계 invariant 미검증 — validate 생략)
 * @throws InvalidDnoteFormatException mimetype 검증 실패
 * @throws CorruptedContainerException 컨테이너 무결성 손상
 * @throws UnsupportedFormatVersionException Major 버전 불일치 (loose)
 * @throws DeserializationException 도메인 역직렬화 실패 (sealed unknown discriminator 포함)
 * @throws DomainInvariantViolation 단일 인스턴스 invariant (모델 init) 위반 — 생략되는
 * 것은 [DocumentValidator] 의 관계 invariant 검증뿐이며, 이 예외는 계속 던져질 수 있음
 * @throws java.io.IOException 스트림 읽기 실패
 * @see deserialize
 */
 fun deserializeForRecovery(input: InputStream): Document = deserializeCommon(input)

 /**
 * [deserialize] / [deserializeForRecovery] 공통 1~6 단계 — ZIP entry 읽기부터
 * media 정합 검증 + byte sink 등록까지 수행하고, [DocumentValidator.validate]
 * (7단계) 는 호출하지 않습니다.
 *
 * 단계:
 * 1. 모든 ZIP entry 메모리 Map 보관 + mimetype entry 검증 (이름 + 내용)
 * 2. manifest.json 파싱 (DnoteManifest)
 * 3. formatVersion 호환성 검증 (Loose, Major 일치) — 현재 Major 2
 * 4. manifest.parts 체크섬 검증 (필수 part 존재 + SHA-256 일치)
 * 5. document.json 역직렬화 (Document, sealed Page / PageElement polymorphic decode)
 * 5′. 겹침 층 관용 정규화 ([com.starpiece.docunote.domain.document.normalizedStacking]) —
 *     writer 가 겹침 층([com.starpiece.docunote.domain.document.model.StackingTier])
 *     값을 지키지 않은 구·외래 문서의 `zOrder` 를 구 실효 순서를 보존한 채 다시 맞춘다.
 *     reader 는 결과를 파일에 다시 쓰지 않는다(reader 관용 — 정규형은 그 문서를 다시
 *     저장하는 쓰기(편집 뒤 자동 저장·이름 변경의 로드 → 저장·복구본 저장)에만 실린다).
 * 6. media entry → ImageElement referenceKey resolution + byte sink 등록
 *
 * @throws InvalidDnoteFormatException mimetype 검증 실패
 * @throws CorruptedContainerException 컨테이너 무결성 손상
 * @throws UnsupportedFormatVersionException Major 버전 불일치 (loose)
 * @throws DeserializationException 도메인 역직렬화 실패 (sealed unknown discriminator 포함)
 * @throws java.io.IOException 스트림 읽기 실패
 */
 @OptIn(ExperimentalSerializationApi::class)
 private fun deserializeCommon(input: InputStream): Document {
 // 1. 모든 ZIP entry 읽기 + mimetype 검증
 val entries = readAllEntries(input)

 // 2. manifest.json 파싱
 val manifestBytes = entries[DnoteFormat.MANIFEST_ENTRY_NAME]
 ?: throw CorruptedContainerException(
 "manifest.json 항목이 누락되었습니다 (.dnote 컨테이너 손상)"
 )
 val manifest = parseManifest(manifestBytes)

 // 3. 버전 호환성 검증 (Loose, Major 일치)
 verifyVersion(manifest)

 // 4. 체크섬 검증 (필수 part 존재 + SHA-256 일치)
 verifyChecksums(manifest, entries)

 // 5. document.json 역직렬화 (sealed unknown discriminator 는 strict-fail —
 // parseDocument 가 SerializationException → DeserializationException wrap)
 val documentBytes = entries[DnoteFormat.DOCUMENT_ENTRY_NAME]
 ?: throw CorruptedContainerException(
 "document.json 항목이 누락되었습니다 (.dnote 컨테이너 손상)"
 )
 // 5 의 해석이 이미지 element 마다 참조 키의 media 항목 바이트를 붙인다 — 항목이 없으면
 // CorruptedContainerException (ImageMediaSerializer, 참조 검사).
 // 5′. 겹침 층 관용 정규화 (normalizedStacking — 정규형 입력은 같은 인스턴스)
 val document = parseDocument(documentBytes, entries).normalizedStacking()

 // 6. byte sink 등록 — 참조 키별 media 항목 바이트를 imageByteSink.storeBytes 로 등록하여
 // 후속 렌더링 흐름의 ImageBitmapCache.byteSource lookup path 를 결선한다 (DIP 정합).
 // 참조 누락은 5 가 먼저 거부하므로 이 단계에 도달하지 않는다.
 restoreImages(document, entries)

 return document
 }

 // ========== Private 헬퍼: 직렬화 ==========

 /**
 * Document 의 [com.starpiece.docunote.domain.document.model.ImageElement] 들을 추출하여
 * `referenceKey → ImageData` 매핑을 산출합니다.
 *
 * # byte 주입 path
 *
 * byte 주입 path 가 활성화되어 있습니다. traversal 은 Document mutation
 * 0 + 종류 분기로 ImageElement 만 처리하며, 다음 단계로 구성됩니다:
 *
 * 1. [Document.pages] 순회 (sealed [com.starpiece.docunote.domain.document.model.Page]
 * 분기는 [com.starpiece.docunote.domain.document.model.Page.overlays] 공통 접근으로 흡수).
 * 2. 각 Page 의 `overlays` 를 종류 전체 `when` 으로 분기 — 미디어 바이트를 참조하는
 * [com.starpiece.docunote.domain.document.model.ImageElement] 만 처리하고 나머지 종류는
 * 빈 갈래. 새 [com.starpiece.docunote.domain.document.model.PageElement] 종류는 이
 * 분기에서 미디어 참조 여부를 정해야 컴파일된다.
 * 3. 각 [com.starpiece.docunote.domain.document.model.ImageElement.referenceKey] 에 대해
 * [imageByteSourceResolver].`resolveBytes(referenceKey)` 호출 — byte 가 등록된 element
 * 만 [ImageData] 매핑에 포함됩니다.
 * 4. byte 가 등록되지 않은 referenceKey 는 silent skip — `.dnote` 가 corrupted-but-loadable
 * 상태로 영속화됩니다 (후속 deserialize 시 [restoreImages] 의 strict 검증으로
 * [com.starpiece.docunote.domain.exception.CorruptedContainerException] 발생 가능).
 * 이는 default fallback 에서의 호환 동작 보존을 위함이며, 정상 wire 시점 (DI singleton
 * [com.starpiece.docunote.data.image.MediaBytesStore]) 에서는 모든 element 의 byte 가
 * 등록되어 있어야 합니다.
 * 5. [Document] 는 mutation 없이 그대로 반환됩니다 (entity immutable val).
 *
 * # Domain immutability 보존
 *
 * entity 는 모두 immutable (val) 이므로 본 메서드는 Document 를 변경하지 않고 그대로
 * 반환합니다 — 정책 보존.
 *
 * @param document 원본 Document (반환값에 그대로 전달).
 * @return Pair<Document, Map<referenceKey, ImageData>> — 부터 [imageByteSourceResolver]
 * 에 등록된 byte 를 가진 ImageElement 의 매핑이 채워집니다.
 * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
 */
 private fun extractAndReplaceImages(
 document: Document
 ): Pair<Document, Map<String, ImageData>> {
 // byte 주입 path 활성화. Page-First traversal 정책 보존:
 // Document 는 mutation 없이 그대로 반환, ImageData Map 만 산출.
 val imageDataMap = mutableMapOf<String, ImageData>()

 for (page in document.pages) {
 for (element in page.overlays) {
 when (element) {
 is ImageElement -> {
 // referenceKey 중복 시 첫 등록 우선 (Document 안 동일 referenceKey 의 다중
 // ImageElement 는 정상 시나리오 — 같은 image 의 다중 placement). containsKey 로
 // 이미 등록된 키는 건너뛰어, 단일 byte payload 가 ZIP entry 로 영속화됨.
 if (imageDataMap.containsKey(element.referenceKey)) continue

 val bytes = imageByteSourceResolver.resolveBytes(element.referenceKey)
 if (bytes != null) {
 imageDataMap[element.referenceKey] = ImageData(
 referenceKey = element.referenceKey,
 mimeType = element.mimeType,
 bytes = bytes
 )
 }
 // bytes == null → silent skip (호환 fallback — default EMPTY resolver 시).
 }
 // 미디어 바이트를 참조하지 않는 종류.
 is StrokeElement, is ShapeElement -> Unit
 }
 }
 }

 return Pair(document, imageDataMap)
 }

 /**
 * mimetype entry 작성 (STORED, 첫 entry).
 *
 * EPUB 관례 차용 — 매직 바이트 역할 수행.
 * STORED 작성을 위해 size, compressedSize, crc 사전 설정 필수.
 *
 * 본 메서드는 공통 — Domain Model 에 의존하지 않습니다.
 */
 private fun writeMimetypeEntry(zip: ZipOutputStream) {
 val bytes = DnoteFormat.MIME_TYPE.toByteArray(Charsets.UTF_8)
 val crc = CRC32().apply { update(bytes) }.value

 val entry = ZipEntry(DnoteFormat.MIMETYPE_ENTRY_NAME).apply {
 method = ZipEntry.STORED
 size = bytes.size.toLong()
 compressedSize = bytes.size.toLong()
 this.crc = crc
 }

 zip.putNextEntry(entry)
 zip.write(bytes)
 zip.closeEntry()
 }

 /**
 * 각 ImageData 를 media entry (STORED) 로 작성하고 [DnotePartEntry] 목록을 반환합니다.
 *
 * 이미지 (PNG/JPG/WebP) 는 이미 압축되어 있으므로 STORED 사용.
 * SHA-256 은 원본 byte 에 대해 계산 (압축 무관).
 *
 * 본 메서드는 [extractAndReplaceImages] 가 채워진 후 의미가 살아납니다.
 * [imageByteSourceResolver] 가 byte 를 공급하면 본 메서드가 ZIP `media/`
 * entry 로 영속화하며 [DnotePartEntry] 를 manifest.parts 에 추가합니다.
 *
 * @param zip 작성 대상 ZipOutputStream
 * @param images referenceKey → ImageData 매핑 (부터 비어있지 않음)
 * @return 각 미디어의 DnotePartEntry 목록 (manifest.parts 에 포함)
 */
 private fun writeMediaEntries(
 zip: ZipOutputStream,
 images: Map<String, ImageData>
 ): List<DnotePartEntry> {
 val parts = mutableListOf<DnotePartEntry>()

 images.values.forEach { image ->
 val crc = CRC32().apply { update(image.bytes) }.value

 val entry = ZipEntry(image.referenceKey).apply {
 method = ZipEntry.STORED
 size = image.bytes.size.toLong()
 compressedSize = image.bytes.size.toLong()
 this.crc = crc
 }

 zip.putNextEntry(entry)
 zip.write(image.bytes)
 zip.closeEntry()

 // SHA-256 (원본 byte, 압축 무관)
 val digest = MessageDigest.getInstance(SHA_256_ALGORITHM)
 digest.update(image.bytes)
 val checksum = "${DnoteFormat.CHECKSUM_ALGORITHM_PREFIX}${digest.digest().toLowerHex()}"

 parts += DnotePartEntry(
 name = image.referenceKey,
 type = image.mimeType,
 required = false, // media 는 선택적
 checksum = checksum
 )
 }

 return parts
 }

 /**
 * document.json entry (DEFLATED) 작성 + SHA-256 누적 + DnotePartEntry 반환.
 *
 * 1-pass + DigestOutputStream tee — kotlinx.serialization 의 encodeToStream 이 byte 를
 * write 하면 동시에 SHA-256 누적.
 *
 * 현재는 [Document] 가 `pages: List<Page>` 를 보유하며, sealed `Page` (PermanentPage /
 * EphemeralPage) + sealed `PageElement` (StrokeElement / ShapeElement / ImageElement) 의
 * polymorphic 직렬화는 kotlinx.serialization 의 [classDiscriminator] = "type" + 각 자식의
 * `@SerialName` 으로 자동 처리됩니다 (검증).
 *
 * @return document.json 의 DnotePartEntry (required=true)
 */
 @OptIn(ExperimentalSerializationApi::class)
 private fun writeDocumentEntry(
 zip: ZipOutputStream,
 document: Document
 ): DnotePartEntry {
 val entry = ZipEntry(DnoteFormat.DOCUMENT_ENTRY_NAME).apply {
 method = ZipEntry.DEFLATED
 }
 zip.putNextEntry(entry)

 val digest = MessageDigest.getInstance(SHA_256_ALGORITHM)
 val noCloseZip = NoCloseOutputStream(zip)
 val tee = DigestOutputStream(noCloseZip, digest)

 writeJson.encodeToStream(document, tee)
 tee.flush()
 zip.closeEntry()

 val checksum = "${DnoteFormat.CHECKSUM_ALGORITHM_PREFIX}${digest.digest().toLowerHex()}"

 return DnotePartEntry(
 name = DnoteFormat.DOCUMENT_ENTRY_NAME,
 type = "application/json",
 required = true,
 checksum = checksum
 )
 }

 /**
 * manifest.json entry (DEFLATED, 마지막 entry) 작성.
 *
 * manifest 자체는 manifest.parts 에 포함되지 않음 (자기 참조 불가).
 * 따라서 별도 SHA-256 계산 없음. ZIP CRC32 + JSON 파싱 무결성으로 충분.
 */
 @OptIn(ExperimentalSerializationApi::class)
 private fun writeManifestEntry(
 zip: ZipOutputStream,
 manifest: DnoteManifest
 ) {
 val entry = ZipEntry(DnoteFormat.MANIFEST_ENTRY_NAME).apply {
 method = ZipEntry.DEFLATED
 }
 zip.putNextEntry(entry)

 val noCloseZip = NoCloseOutputStream(zip)
 json.encodeToStream(manifest, noCloseZip)
 noCloseZip.flush()

 zip.closeEntry()
 }

 // ========== Private 헬퍼: 역직렬화 ==========

 /**
 * 모든 ZIP entry 를 메모리 Map 으로 읽고, mimetype entry 검증을 동시 수행합니다.
 *
 * 본 메서드는 공통 — Domain Model 에 의존하지 않습니다.
 *
 * `deserialize` 는 본 메서드로 mimetype 을 검증하고, import 게이트는
 * [com.starpiece.docunote.data.serializer.dnote.FormatDetector.detectByMagic] 로 별도
 * 검증한다 — 두 산식은 ZIP 로컬 헤더 값 일치 검사 유무에서 다르다 (detectByMagic 만 수행).
 */
 private fun readAllEntries(input: InputStream): Map<String, ByteArray> {
 val entries = LinkedHashMap<String, ByteArray>()

 // 빈 파일/짧은 파일 사전 검사 (4 bytes 미만 EMPTY_FILE 임계는 FormatDetector 와 동일.
 // ZIP 헤더 값 일치 검사는 detectByMagic 에만 있다).
 val buffered: InputStream = if (input.markSupported()) input
 else BufferedInputStream(input, EMPTY_FILE_PROBE_BUFFER)
 buffered.mark(EMPTY_FILE_PROBE_BUFFER)
 val probe = ByteArray(ZIP_HEADER_SIZE)
 val readCount = buffered.read(probe)
 if (readCount < ZIP_HEADER_SIZE) {
 throw InvalidDnoteFormatException(
 InvalidDnoteFormatException.Reason.EMPTY_FILE
 )
 }
 buffered.reset()

 val zipIn = ZipInputStream(NoCloseInputStream(buffered))

 try {
 var firstEntry = true

 while (true) {
 val entry: ZipEntry = try {
 zipIn.nextEntry ?: break
 } catch (e: ZipException) {
 throw CorruptedContainerException(
 ".dnote 컨테이너의 ZIP 엔트리를 읽지 못했습니다",
 e
 )
 } catch (e: EOFException) {
 throw CorruptedContainerException(
 ".dnote 컨테이너가 잘려 있습니다 (EOF)",
 e
 )
 }

 val bytes = try {
 zipIn.readBytes()
 } catch (e: ZipException) {
 throw CorruptedContainerException(
 ".dnote 엔트리 데이터(${entry.name}) 를 읽지 못했습니다",
 e
 )
 } catch (e: EOFException) {
 throw CorruptedContainerException(
 ".dnote 엔트리(${entry.name}) 가 잘려 있습니다 (EOF)",
 e
 )
 }

 // 첫 entry 는 mimetype 이어야 하며, 내용도 정확히 일치해야 함
 if (firstEntry) {
 if (entry.name != DnoteFormat.MIMETYPE_ENTRY_NAME) {
 throw InvalidDnoteFormatException(
 InvalidDnoteFormatException.Reason.MISSING_MIMETYPE_ENTRY
 )
 }
 val content = bytes.toString(Charsets.UTF_8).trimEnd('\n', '\r')
 if (content != DnoteFormat.MIME_TYPE) {
 throw InvalidDnoteFormatException(
 InvalidDnoteFormatException.Reason.MIMETYPE_CONTENT_MISMATCH
 )
 }
 firstEntry = false
 }

 entries[entry.name] = bytes
 zipIn.closeEntry()
 }

 // entry 가 0개인 경우 (빈 ZIP 또는 비-ZIP 입력)
 if (firstEntry) {
 throw InvalidDnoteFormatException(
 InvalidDnoteFormatException.Reason.MISSING_MIMETYPE_ENTRY
 )
 }

 return entries
 } finally {
 // ZipInputStream 자체는 close (Inflater 자원 해제)
 // NoCloseInputStream 이 underlying input 보호
 try {
 zipIn.close()
 } catch (_: Throwable) {
 // 자원 해제 도중 예외는 본 단계 결과에 영향 없음
 }
 }
 }

 /**
 * manifest.json byte → [DnoteManifest] 파싱.
 *
 * kotlinx.serialization 또는 [DnoteManifest.init] / [DnoteFormatVersion.parse] 의
 * 검증 실패는 모두 [CorruptedContainerException] 으로 wrap 합니다.
 *
 * 본 메서드는 공통 — Domain Model 에 의존하지 않습니다.
 */
 @OptIn(ExperimentalSerializationApi::class)
 private fun parseManifest(bytes: ByteArray): DnoteManifest {
 return try {
 json.decodeFromStream<DnoteManifest>(ByteArrayInputStream(bytes))
 } catch (e: kotlinx.serialization.SerializationException) {
 throw CorruptedContainerException(
 "manifest.json 파싱에 실패했습니다 (.dnote 컨테이너 손상)",
 e
 )
 } catch (e: IllegalArgumentException) {
 // DnoteManifest.init require (format != "dnote") 또는
 // DnoteFormatVersion.parse 형식 오류
 throw CorruptedContainerException(
 "manifest.json 검증에 실패했습니다: ${e.message}",
 e
 )
 }
 }

 /**
 * formatVersion 호환성 검증 (Loose, Major 일치).
 *
 * v2.x reader 는 v2.x 파일만 로드 가능 (Major 2 일치). v1.x 파일은
 * [UnsupportedFormatVersionException] 으로 거부됩니다.
 *
 * @throws UnsupportedFormatVersionException Major 가 다를 때
 */
 private fun verifyVersion(manifest: DnoteManifest) {
 val current = DnoteFormat.CURRENT_FORMAT_VERSION
 if (!current.isCompatibleWith(manifest.formatVersion)) {
 throw UnsupportedFormatVersionException(
 requiredMajor = current.major,
 actualVersion = manifest.formatVersion
 )
 }
 }

 /**
 * manifest.parts 의 모든 part 에 대해 존재성 + SHA-256 검증을 수행합니다.
 *
 * 본 메서드는 공통 — Domain Model 에 의존하지 않습니다.
 *
 * @throws CorruptedContainerException 무결성 검증 실패
 */
 private fun verifyChecksums(manifest: DnoteManifest, entries: Map<String, ByteArray>) {
 for (part in manifest.parts) {
 val bytes = entries[part.name]
 if (bytes == null) {
 if (part.required) {
 throw CorruptedContainerException(
 "필수 항목이 누락되었습니다: ${part.name} (.dnote 컨테이너 손상)"
 )
 }
 // 선택적 part 누락은 허용 (Loose). restoreImages 가 추가 검증 수행.
 continue
 }

 val digest = MessageDigest.getInstance(SHA_256_ALGORITHM)
 digest.update(bytes)
 val actual = "${DnoteFormat.CHECKSUM_ALGORITHM_PREFIX}${digest.digest().toLowerHex()}"

 if (actual != part.checksum) {
 throw CorruptedContainerException(
 "체크섬 불일치: ${part.name} " +
 "(expected=${part.checksum}, actual=$actual)"
 )
 }
 }
 }

 /**
 * document.json byte → [Document] 역직렬화.
 *
 * 현재는 sealed `Page` (PermanentPage / EphemeralPage) + sealed `PageElement`
 * (StrokeElement / ShapeElement / ImageElement) 의 polymorphic decode 가
 * kotlinx.serialization 의 [classDiscriminator] = "type" + 각 자식의 `@SerialName`
 * 으로 자동 처리됩니다 (검증).
 *
 * 단방향 트리 구조이므로 reflection 기반 부모 참조 복원기 후처리 단계가 존재하지 않습니다.
 *
 * @throws DeserializationException 도메인 모델 역직렬화 실패 (알 수 없는 type 등)
 */
 @OptIn(ExperimentalSerializationApi::class)
 private fun parseDocument(bytes: ByteArray, entries: Map<String, ByteArray>): Document {
 // 읽기 Json 은 이 컨테이너의 항목 맵을 쥐므로 호출의 지역 값으로만 둔다(ImageMediaSerializer KDoc).
 val readJson = documentReadJson(json, entries)
 return try {
 readJson.decodeFromStream<Document>(ByteArrayInputStream(bytes))
 } catch (e: kotlinx.serialization.SerializationException) {
 // 알 수 없는 type 등 polymorphic 실패는 도메인 역직렬화 실패로 분류.
 throw DeserializationException(
 "document.json 역직렬화에 실패했습니다 (.dnote 컨테이너 손상 또는 미지원 요소)",
 e
 )
 }
 }

 /**
 * Document 내 모든 [com.starpiece.docunote.domain.document.model.ImageElement] 의
 * `referenceKey` 가 가리키는 media entry 의 바이너리 resolution 검증 + byte sink 등록을
 * 수행합니다.
 *
 * # deserialize 결선
 *
 * strict 존재성 검증 정책을 보존하면서, byte 를 [imageByteSink] 로 등록하여
 * 후속 렌더링 흐름이 [com.starpiece.docunote.presentation.image.cache.ImageBitmapCache]
 * 의 `byteSource` lambda 안에서 lookup 가능하도록 wire 합니다 (DIP
 * 정합).
 *
 * # traversal 정책 (보존)
 *
 * [com.starpiece.docunote.domain.document.model.ImageElement] 는 `referenceKey: String`
 * 만 보유하며 바이너리는 *모델 외부* 에서 관리됩니다 (.dnote 형식 Spec §6.6.4). 본 메서드의
 * 동작은:
 *
 * 1. [Document.pages] 순회 (sealed [com.starpiece.docunote.domain.document.model.Page]
 * 분기는 [com.starpiece.docunote.domain.document.model.Page.overlays] 공통 접근으로 흡수).
 * 2. 각 Page 의 `overlays` 를 종류 전체 `when` 으로 분기 — 미디어 바이트를 참조하는
 * [com.starpiece.docunote.domain.document.model.ImageElement] 만 처리해 `referenceKey`
 * 를 수집하고 나머지 종류는 빈 갈래. 새 [com.starpiece.docunote.domain.document.model.PageElement]
 * 종류는 이 분기에서 미디어 참조 여부를 정해야 컴파일된다.
 * 3. 각 `referenceKey` 가 [entries] 에 존재하는지 strict 검증.
 * 누락 시 [CorruptedContainerException] (.dnote 컨테이너 손상 — manifest.parts 와 모델 불일치).
 * 4. **신규**: 검증 통과 후 [imageByteSink].`storeBytes(referenceKey, bytes)` 호출 —
 * 렌더링 시점의 [com.starpiece.docunote.domain.image.ImageByteSourceResolver.resolveBytes]
 * lookup path 결선.
 *
 * # 검증 정책 (strict)
 *
 * 모델이 `referenceKey` 를 참조하는데 ZIP entry 가 없는 경우, 본 .dnote 는 손상
 * 상태입니다 (manifest 의 SHA-256 검증을 통과한 후라도, 모델-바이너리 정합성이 깨진 상태).
 * 호출자는 [CorruptedContainerException] 으로 사용자에게 안내하고, 부분 복구 (이미지
 * 누락 페이지 표시) 는 Application Layer / Library Layer 영역 정책으로 처리합니다.
 *
 * @param document 역직렬화된 Document
 * @param entries ZIP 안 모든 entry 의 byte map (mimetype + manifest + document.json + media/...)
 * @throws CorruptedContainerException ImageElement 가 참조한 referenceKey 가 [entries] 에 누락 시
 * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
 */
 private fun restoreImages(document: Document, entries: Map<String, ByteArray>) {
 // Page-First traversal — 모든 Page (PermanentPage / EphemeralPage) 의 overlays
 // 에서 ImageElement 만 처리하여 referenceKey 존재성 검증.
 // sealed Page 분기는 추상 property `overlays` 로 자연 흡수됨.
 // 동일 referenceKey 의 다중 ImageElement (같은 image 의 다중 placement) 시 sink 중복
 // 등록 회피 — set 누적.
 val sinkRegistered = mutableSetOf<String>()
 for (page in document.pages) {
 for (element in page.overlays) {
 when (element) {
 is ImageElement -> {
 val bytes = entries[element.referenceKey]
 ?: throw CorruptedContainerException(
 "ImageElement.referenceKey 가 가리키는 media entry 가 누락되었습니다 " +
 "(elementId=${element.id.raw}, referenceKey=${element.referenceKey})"
 )

 // byte sink 등록.
 // 동일 referenceKey 의 중복 등록 회피 (functional 영향 0, 단순 부작용 최소화).
 if (sinkRegistered.add(element.referenceKey)) {
 imageByteSink.storeBytes(element.referenceKey, bytes)
 }
 }
 // 미디어 바이트를 참조하지 않는 종류.
 is StrokeElement, is ShapeElement -> Unit
 }
 }
 }
 }

 companion object {
 /** ZIP DEFLATED 압축 강도 (DEFAULT 6). */
 private const val DEFLATE_LEVEL = 6

 /** SHA-256 알고리즘 식별자. */
 private const val SHA_256_ALGORITHM = "SHA-256"

 /** ZIP local header 크기 (PK\x03\x04 = 4 bytes). 크기 상수만 FormatDetector 와 공통. */
 private const val ZIP_HEADER_SIZE = 4

 /** EMPTY_FILE probe 시 [BufferedInputStream] mark/reset 버퍼 크기 */
 private const val EMPTY_FILE_PROBE_BUFFER = 8

 /**
 * 기본 Json 설정.
 *
 * - `prettyPrint = false`: 파일 크기 최적화 (디버깅보다 효율 우선)
 * - `ignoreUnknownKeys = true`: forward compat (필드 추가 시 reader 안전 — §8.2).
 * `document.json` 의 `schemaVersion` (향후 추가 필드) 도 본 옵션으로 자동 흡수됨.
 * - `encodeDefaults = true`: 기본값 명시적 인코딩 (호환성 보장)
 * - `classDiscriminator = "type"`: sealed [com.starpiece.docunote.domain.document.model.Page]
 * / [com.starpiece.docunote.domain.document.model.PageElement] polymorphic 직렬화
 * discriminator 키 명시 (wire format 안정성). kotlinx.serialization 기본값과
 * 동일하나, 자기문서화 + 라이브러리 기본값 변경 대비 명시화
 * - `classDiscriminatorMode = ClassDiscriminatorMode.POLYMORPHIC`: sealed type 만
 * discriminator 추가. 미등록
 * discriminator (예: `"chart"`) 만나면 [kotlinx.serialization.SerializationException]
 * strict-fail (silent drop 차단). kotlinx.serialization 1.7.x 기본값과 동일하나,
 * dnote Spec §8.2 에 따라 명시화하여 향후 라이브러리 버전 변경 시
 * `ALL_JSON_OBJECTS` 등의 변경 위험을 차단.
 */
 @OptIn(ExperimentalSerializationApi::class)
 fun createDefaultJson(): Json = Json {
 prettyPrint = false
 ignoreUnknownKeys = true
 encodeDefaults = true
 classDiscriminator = "type"
 classDiscriminatorMode = ClassDiscriminatorMode.POLYMORPHIC
 }

 /**
 * [base] 에 [ImageMedia] 의 contextual serializer [media] 를 결선한 Json — 합성 지점 하나.
 *
 * [com.starpiece.docunote.domain.document.model.ImageElement.media] 는 contextual 값이라, 이 결선이 없는
 * Json 은 이미지 element 를 encode · decode 하지 못한다. [base] 의 설정은 그대로 둔다.
 */
 private fun composeDocumentJson(base: Json, media: ImageMediaSerializer): Json = Json(from = base) {
 serializersModule = base.serializersModule + SerializersModule { contextual(ImageMedia::class, media) }
 }

 /**
 * `document.json` 쓰기용 Json — 이미지 미디어를 참조 키 문자열로 쓴다.
 *
 * @param base 기반 설정 (기본 [createDefaultJson]).
 */
 internal fun documentWriteJson(base: Json = createDefaultJson()): Json =
 composeDocumentJson(base, ImageMediaSerializer.forWrite())

 /**
 * 한 컨테이너의 `document.json` 읽기용 Json — 참조 키로 [entries] 의 media 항목 바이트를 붙이고, 항목이
 * 없으면 [CorruptedContainerException] 을 던진다.
 *
 * 반환된 Json 은 [entries] 를 쥐므로 읽기 호출의 지역 값으로만 쓴다.
 *
 * @param base 기반 설정 (기본 [createDefaultJson]).
 * @param entries 그 컨테이너의 ZIP 항목 이름 → 바이트.
 */
 internal fun documentReadJson(base: Json = createDefaultJson(), entries: Map<String, ByteArray>): Json =
 composeDocumentJson(base, ImageMediaSerializer.forContainer(entries))

 /**
 * mimeType → 파일 확장자 매핑.
 *
 * 지원 형식: PNG / JPEG / WebP.
 *
 * @throws IllegalArgumentException 지원하지 않는 mimeType
 */
 internal fun mimeTypeToExtension(mimeType: String): String = when (mimeType) {
 "image/png" -> "png"
 "image/jpeg" -> "jpg"
 "image/webp" -> "webp"
 else -> throw IllegalArgumentException("Unsupported image mimeType: $mimeType")
 }

 /** ByteArray → 소문자 hex 문자열 (체크섬 표현용). */
 internal fun ByteArray.toLowerHex(): String =
 joinToString("") { "%02x".format(it) }

 /**
 * 모든 의존성을 주입하는 internal 팩토리 (테스트 전용).
 *
 * [Json] 만 주입합니다 (reflection 기반 부모 참조 복원기 의존 없음).
 *
 * # Image byte default
 *
 * Image byte 영역 (resolver / sink) 도 default ([ImageByteSourceResolver.EMPTY] /
 * [ImageByteSink.NOOP]) 로 위임 — 단위 테스트는 본 default 로 image 가 없는 Document
 * 의 round-trip 을 검증한다. Image byte 가 필요한 테스트는 본 factory 대신 직접
 * constructor 호출.
 */
 internal fun createForTest(
 json: Json = createDefaultJson(),
 imageByteSourceResolver: ImageByteSourceResolver = ImageByteSourceResolver.EMPTY,
 imageByteSink: ImageByteSink = ImageByteSink.NOOP
 ): DnoteDocumentSerializer =
 DnoteDocumentSerializer(json, imageByteSourceResolver, imageByteSink)
 }
}
