package com.starpiece.docunote.data.serializer.dnote

import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.internal.ImageData
import com.starpiece.docunote.data.serializer.dnote.io.NoCloseInputStream
import com.starpiece.docunote.data.serializer.dnote.io.NoCloseOutputStream
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.document.version.DnoteFormatVersion
import com.starpiece.docunote.domain.exception.CorruptedContainerException
import com.starpiece.docunote.domain.exception.DeserializationException
import com.starpiece.docunote.domain.exception.InvalidDnoteFormatException
import com.starpiece.docunote.domain.exception.SerializationException
import com.starpiece.docunote.domain.exception.UnsupportedFormatVersionException
import com.starpiece.docunote.domain.image.ImageByteSink
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.ClassDiscriminatorMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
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
 * .dnote 파일 형식 (ZIP 컨테이너) Document 직렬화기 — **v2.x (Stage 4)**.
 *
 * 형식 구조 (v2.1):
 * ```
 * .dnote (ZIP)
 * ├── mimetype          (entry 0, STORED, 고정 내용)
 * ├── media/            (선택, STORED)
 * │   └── image-{uuid}.{ext}
 * ├── document.json     (DEFLATED level 6)
 * └── manifest.json     (DEFLATED, 마지막 entry)
 * ```
 *
 * 책임:
 * - Document → .dnote ZIP 직렬화 (1-pass + DigestOutputStream tee)
 * - .dnote ZIP → Document 역직렬화
 * - SHA-256 무결성 검증 (document.json, media entries)
 * - 형식 버전 호환성 (Loose, Major 일치) 검증 — 현재 Major 2 (DOCUNOTE-151)
 * - sealed `Page` / `PageElement` polymorphic 직렬화 (Stage 2 — D2 / D3)
 * - **manifest.displayName ← Document.metadata.displayName SSoT 동기화 (Stage 4 — D7)**
 *
 * 자원 관리: serialize/deserialize 모두 전달받은 Stream 을 close 하지 않습니다.
 *
 * # Stage 4 산출물 (D7 — displayName SSoT)
 *
 * **SSoT 결정 (D7, dnote spec v2.2 §5.6):**
 *
 * Document.metadata.displayName 이 displayName 의 단일 진실 공급원 (SSoT) 이며,
 * `manifest.json.displayName` 은 그 *직렬화 사본* 입니다 (라이브러리 인덱스 자가 복구
 * 및 외부 사용자/리더 도구가 ZIP 컨테이너를 풀지 않고도 표시 이름을 얻을 수 있도록
 * 보조 공급).
 *
 * **변경 사항:**
 *
 * - [serialize] (`DocumentSerializer` 인터페이스 구현, 1-arg `(Document, OutputStream)`):
 *   `document.metadata?.displayName` 을 자동 추출하여 manifest 에 반영. metadata 미설정
 *   또는 `displayName == null` 이면 빈 문자열 (`""`) 으로 fallback (Library 자가 복구가
 *   파일 이름 등으로 fallback 처리 — `DnoteManifest.displayName` 의 기본값 정책 동일).
 * - **2-arg `serialize(doc, output, displayName: String)` 오버로드 폐기**:
 *   displayName 을 외부에서 별도 인자로 전달하는 패턴은 SSoT 에 위배되므로 코드 차원
 *   봉인. 호출처 (예: `LocalLibraryRepository.createDocument` / `rename`,
 *   `DocumentManager.saveToLibrary`) 는 사전에 `Document.metadata.displayName` 을 갱신한
 *   뒤 1-arg `serialize` 를 호출하도록 변경 (Stage 4 + Stage 5 영역).
 *
 * **manifest.displayName 자동 동기화 흐름:**
 *
 * ```text
 * 호출처가 Document.metadata.displayName = "회의록"으로 갱신
 *   ↓
 * serialize(document, output)
 *   ↓
 * 내부에서 document.metadata?.displayName ?: "" 추출
 *   ↓
 * DnoteManifest(displayName = "회의록", ...) 생성
 *   ↓
 * manifest.json 에 "회의록" 으로 영속화
 * ```
 *
 * # v1 → v2 변경 요약 (정합)
 *
 * | 영역 | v1 | v2 |
 * |------|----|----|
 * | Document 자식 컬렉션 | `_sections: MutableList<Section>` | `pages: List<Page>` (sealed PermanentPage / EphemeralPage) |
 * | 텍스트 흐름 owner | Section (각자 paragraphs 직접 보유) | PermanentPage 가 자기 `TextFlow` owner, EphemeralPage 가 viewport |
 * | overlay element | `ParagraphElement` (Run / DrawingElement / ShapeElement / ImageElement 다형) | `PageElement` (StrokeElement / ShapeElement / ImageElement 3 종 sealed) |
 * | 양방향 부모 참조 | `@Transient parentSection / parentParagraph` 등 | **폐기** (단방향 트리, reflection 기반 부모 참조 복원기 자체 폐기) |
 * | 이미지 바이너리 | `ImageElement.imageData: String` (Base64 inline) | `ImageElement.referenceKey: String` (`media/...`), 바이너리는 별도 |
 * | id 타입 | `String` | typed `value class` (5 종 — DocumentId / PageId / ElementId / ParagraphId / RunId) |
 * | manifest.displayName | 외부 인자 (`serialize(doc, out, displayName)`) | **Document.metadata.displayName SSoT** (Stage 4) |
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
     * Image byte 조회기 — DOCUNOTE-158 Iteration 13 Stage 5 (RC-IMAGE-5).
     *
     * `serialize` 시점에 [com.starpiece.docunote.domain.document.model.ImageElement] 의
     * `referenceKey` 를 본 resolver 로 lookup 하여 raw byte 를 ZIP `media/` entry 로 영속화한다.
     * default 는 [ImageByteSourceResolver.EMPTY] — image byte 영역이 wire 되지 않은 호출자
     * (단위 테스트 / Stage 4 시점 본문) 에서는 `null` 반환으로 media/ entry write 가 skip
     * (호환 fallback).
     *
     * UDQ_ITER13-7 = A (ContentResolver.openInputStream + ByteArray) 정합 — SAF Content URI
     * 안 byte 추출은 호출자 ([com.starpiece.docunote.application.viewmodel.ImageViewModel.insertImage])
     * 가 수행하여 [com.starpiece.docunote.data.image.MediaBytesStore] (ImageByteSourceResolver
     * + ImageByteSink 구현) 에 등록한다. 본 serializer 는 store 의 read interface 만 의존.
     */
    private val imageByteSourceResolver: ImageByteSourceResolver = ImageByteSourceResolver.EMPTY,
    /**
     * Image byte 등록기 — DOCUNOTE-158 Iteration 13 Stage 5 (RC-IMAGE-5).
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
    // 모두 호환). v1 의 reflection 기반 부모 참조 복원기 의존이 폐기되어 본 클래스는 [Json]
    // + Image byte resolver / sink 만 주입받습니다 (R4 회복 + Stage 5 — RC-IMAGE-5).

    /**
     * Document 를 .dnote ZIP 형식으로 [output] 에 직렬화합니다.
     *
     * [DocumentSerializer] 인터페이스 계약 구현 — Stage 4 시점의 단일 직렬화 진입점.
     *
     * # Stage 4 (D7 — displayName SSoT)
     *
     * 본 메서드는 [com.starpiece.docunote.domain.document.model.Document.metadata]?.[com.starpiece.docunote.domain.document.model.DocumentMetadata.displayName]
     * 을 자동 추출하여 [DnoteManifest.displayName] 에 영속화합니다 (직렬화 사본).
     * displayName 의 단일 진실 공급원 (SSoT) 은 `Document.metadata.displayName` 입니다 —
     * 호출처는 직렬화 *전에* metadata 를 갱신한 뒤 본 메서드를 호출해야 합니다.
     *
     * - `document.metadata == null` → manifest.displayName = `""` (빈 문자열 fallback,
     *   Library 자가 복구가 파일 이름 등으로 fallback 처리)
     * - `document.metadata.displayName == null` → manifest.displayName = `""` (동일)
     * - `document.metadata.displayName == "회의록"` → manifest.displayName = `"회의록"`
     *
     * 2-arg `serialize(doc, output, displayName: String)` 오버로드는 Stage 4 에서
     * 폐기되었습니다 — displayName 을 외부 인자로 전달하는 패턴은 SSoT 정책에 위배됩니다.
     *
     * # 동작
     *
     * 본 메서드는 ZIP 외피 (mimetype + manifest + document.json + media) 의 형식 정합을
     * 보장하며, 보장 범위는 다음과 같습니다:
     *
     * - 이미지 없는 Document → 정상 .dnote 직렬화 (sealed `Page` / `PageElement` polymorphic
     *   직렬화 + value class Identifiers inline 자동 흡수).
     * - 이미지 포함 Document → 본 메서드는 v2 page 트리를 traversal 하여
     *   [com.starpiece.docunote.domain.document.model.ImageElement] 의 `referenceKey` 를
     *   [imageByteSourceResolver] 로 lookup, byte 가 등록된 element 의 raw byte 를 ZIP
     *   `media/` entry 로 영속화합니다 (Stage 5 — RC-IMAGE-5). [imageByteSourceResolver] 가
     *   default ([com.starpiece.docunote.domain.image.ImageByteSourceResolver.EMPTY]) 인 호출
     *   경로에서는 byte 가 모두 누락되어 .dnote 가 corrupted-but-loadable 상태로 영속화됩니다 —
     *   생성된 .dnote 를 본 클래스의 [deserialize] 로 다시 읽으면 [restoreImages] 가
     *   `referenceKey` 누락을 감지하여 [CorruptedContainerException] 을 발생시킵니다 (호환
     *   fallback 영역).
     *
     * @param document 직렬화할 Document. `metadata.displayName` 이 manifest 로 자동 동기화됨.
     * @param output 직렬화 결과를 받을 OutputStream (호출자가 close 책임)
     * @throws SerializationException kotlinx.serialization 실패 또는 도메인 무결성 오류
     * @throws java.io.IOException 스트림 쓰기 실패
     */
    @OptIn(ExperimentalSerializationApi::class)
    override fun serialize(document: Document, output: OutputStream) {
        try {
            // Stage 4 (D7) — displayName SSoT 동기화: Document.metadata.displayName 추출.
            // 호출처는 본 메서드 호출 전에 metadata 를 갱신해야 함 (외부 인자 폐기).
            val displayName = document.metadata?.displayName ?: ""

            // Stage 2 — extractAndReplaceImages 가 v2 Page 트리를 traversal 하여 ImageElement
            // 를 식별합니다. v2 ImageElement 는 referenceKey 만 보유하므로 Document mutation
            // 은 발생하지 않습니다.
            // Stage 5 (RC-IMAGE-5) — imageByteSourceResolver 가 referenceKey → bytes resolve
            // 하여 ImageData Map 산출, writeMediaEntries 로 ZIP `media/` entry 영속화.
            val (transformedDoc, images) = extractAndReplaceImages(document)

            // ZipOutputStream 준비 (NoCloseOutputStream 으로 underlying 보호)
            val noCloseOut = NoCloseOutputStream(output)
            val zip = ZipOutputStream(noCloseOut, Charsets.UTF_8).apply {
                setLevel(DEFLATE_LEVEL)
            }

            try {
                val parts = mutableListOf<DnotePartEntry>()

                // mimetype entry (STORED, 첫 entry, 자체 체크섬 없음) — v1 v2 공통
                writeMimetypeEntry(zip)

                // media/* entries (STORED, SHA-256 누적) — Stage 5 (RC-IMAGE-5) 에서 byte 주입
                // path 활성화. images Map 의 entry 별로 ZIP STORED + DnotePartEntry 추가.
                parts += writeMediaEntries(zip, images)

                // document.json entry (DEFLATED, SHA-256 누적) — v2 entity 직렬화는 kotlinx.serialization 자동 (sealed Page / PageElement polymorphism Stage 2 검증)
                parts += writeDocumentEntry(zip, transformedDoc)

                // manifest.json entry (DEFLATED, 마지막)
                val now = Instant.now().toString()
                val manifest = DnoteManifest(
                    format = DnoteFormat.FORMAT_IDENTIFIER,
                    formatVersion = DnoteFormat.CURRENT_FORMAT_VERSION,
                    appVersion = BuildConfig.VERSION_NAME,
                    // Stage 4 (D7) — displayName SSoT: Document.metadata.displayName 의 직렬화 사본.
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
     * 6. media entry → ImageElement referenceKey resolution (Stage 2)
     * 7. **Domain invariant 검증** ([DocumentValidator.validate]) — Stage 6 (D10 / R-NEW1)
     *
     * v2 에서는 양방향 부모 참조가 폐기되었으므로 reflection 기반 부모 참조 복원기
     * 단계가 더 이상 존재하지 않습니다 (R4 회복).
     *
     * # Stage 6 (DOCUNOTE-151) — schemaVersion loose 검증 + DocumentValidator 자동 호출
     *
     * **schemaVersion / formatVersion loose 검증 (D10):** 본 메서드의 step 3
     * ([verifyVersion]) 은 [DnoteFormatVersion.isCompatibleWith] 의 *Major 일치* 정책
     * 만으로 호환성을 판정합니다 (Loose). 즉:
     *
     * - reader v2.3 + file v1.x (major = 1) → [UnsupportedFormatVersionException]
     * - reader v2.3 + file v2.99 (major = 2, minor = 99) → 정상 로드 (loose)
     * - reader v2.3 + file v3.0 (major = 3) → [UnsupportedFormatVersionException]
     *
     * `document.json` 의 `schemaVersion` 필드 (만약 향후 추가된다면) 는 별도 검증을
     * 수행하지 않으며 [Json.ignoreUnknownKeys] = `true` 로 자동 흡수됩니다 (forward
     * compat). 검증의 단일 진실 공급원은 `manifest.formatVersion` 입니다 (.dnote spec
     * v2.3 §8.3).
     *
     * **DocumentValidator 자동 호출 (Stage 6 — Q3 / R-NEW1):** step 5 의
     * [parseDocument] 가 [Document] 인스턴스를 생성한 직후 (step 6 의 media 정합
     * 검증을 통과한 뒤) [DocumentValidator.validate] 를 자동 호출하여 도메인 관계
     * invariant (I-D2 / I-D3 / I-D4 / I-D5 / I-D6 / I-PP2 / I-PP3 / I-PP4 /
     * I-EP2 / I-EP4 / I-TF1) 위반 여부를 검증합니다.
     *
     * 호출 위치는 본 메서드 내부 *단일 지점* — [parseDocument] 또는 [restoreImages]
     * 에서 추가 호출하지 않으며, 다른 외부 호출 site (예:
     * [com.starpiece.docunote.data.repository.LocalDocumentRepository]) 의 호출은
     * Stage 4 의 별개 정책으로 보존됩니다 (방어적 다중 호출 무해 — 같은 결과 도달).
     *
     * 위반 시 [DomainInvariantViolation] 이 *그대로* 호출자에게 전파됩니다 — 본
     * 메서드는 wrap 하지 않습니다. 호출자 (예:
     * [com.starpiece.docunote.data.repository.LocalDocumentRepository.loadDocument])
     * 가 `InvalidDocumentException` 등 application-level 예외로 wrap 할 책임을
     * 갖습니다 (Stage 4 정책 일치).
     *
     * **forward compat — sealed unknown 자식 strict-fail (UDQ-5):** sealed
     * [com.starpiece.docunote.domain.document.model.Page] / sealed
     * [com.starpiece.docunote.domain.document.model.PageElement] 의 polymorphic
     * decode 는 kotlinx.serialization 기본 동작에 따라 미등록 discriminator (예:
     * `"chart"`) 만나면 [kotlinx.serialization.SerializationException] 을 throw 하며,
     * [parseDocument] 의 catch 블록이 이를 [DeserializationException] 으로 wrap 합니다
     * (P11). 명시 fallback class 는 도입하지 않으며 (UDQ-5 권장 채택), 본 정책으로
     * 미래 도입될 sealed 자식 type 이 v2.x reader 에 의해 *조용히 누락 (silent drop)*
     * 되는 위험을 차단합니다.
     *
     * 자원 관리: [input] 스트림은 close 되지 않습니다 (인터페이스 계약).
     *
     * @param input .dnote ZIP 데이터를 제공하는 InputStream
     * @return 복원된 [Document] (도메인 관계 invariant 검증 통과)
     * @throws InvalidDnoteFormatException mimetype 검증 실패
     * @throws CorruptedContainerException 컨테이너 무결성 손상
     * @throws UnsupportedFormatVersionException Major 버전 불일치 (D10 loose)
     * @throws DeserializationException 도메인 역직렬화 실패 (sealed unknown discriminator 포함)
     * @throws DomainInvariantViolation 도메인 관계 invariant 위반 (Stage 6 — wrap 하지 않음)
     * @throws java.io.IOException 스트림 읽기 실패
     */
    @OptIn(ExperimentalSerializationApi::class)
    override fun deserialize(input: InputStream): Document {
        // 1. 모든 ZIP entry 읽기 + mimetype 검증
        val entries = readAllEntries(input)

        // 2. manifest.json 파싱
        val manifestBytes = entries[DnoteFormat.MANIFEST_ENTRY_NAME]
            ?: throw CorruptedContainerException(
                "manifest.json 항목이 누락되었습니다 (.dnote 컨테이너 손상)"
            )
        val manifest = parseManifest(manifestBytes)

        // 3. 버전 호환성 검증 (D10 — Loose, Major 일치)
        verifyVersion(manifest)

        // 4. 체크섬 검증 (필수 part 존재 + SHA-256 일치)
        verifyChecksums(manifest, entries)

        // 5. document.json 역직렬화 (sealed unknown discriminator 는 strict-fail —
        //    parseDocument 가 SerializationException → DeserializationException wrap, P11)
        val documentBytes = entries[DnoteFormat.DOCUMENT_ENTRY_NAME]
            ?: throw CorruptedContainerException(
                "document.json 항목이 누락되었습니다 (.dnote 컨테이너 손상)"
            )
        val document = parseDocument(documentBytes)

        // 6. 미디어 정합 검증 + byte sink 등록 — ImageElement.referenceKey 가 가리키는 media
        //    entry 가 ZIP entries 에 존재하는지 strict 검증 (누락 시 CorruptedContainerException).
        //    Stage 5 (RC-IMAGE-5 deserialize 결선) — 검증 통과 후 imageByteSink.storeBytes
        //    호출하여 후속 렌더링 흐름의 ImageBitmapCache.byteSource lookup path 결선
        //    (UDQ_ITER13-8 = C — DIP 정합).
        restoreImages(document, entries)

        // 7. Stage 6 — Domain 관계 invariant 검증 (DocumentValidator 자동 호출, Q3 / R-NEW1).
        //    위반 시 DomainInvariantViolation 이 그대로 호출자에게 전파됨 (wrap 하지 않음 —
        //    DocumentValidator 동작 그대로). 본 호출은 deserialize 내부 *단일 지점* 이며,
        //    parseDocument / restoreImages 에서 추가 호출하지 않음.
        DocumentValidator.validate(document)

        return document
    }

    // ========== Private 헬퍼: 직렬화 ==========

    /**
     * Document 의 [com.starpiece.docunote.domain.document.model.ImageElement] 들을 추출하여
     * `referenceKey → ImageData` 매핑을 산출합니다.
     *
     * # DOCUNOTE-158 Iteration 13 Stage 5 — RC-IMAGE-5 (UDQ_ITER13-7 = A)
     *
     * 본 Stage 에서 byte 주입 path 가 활성화되었습니다. v2 traversal 의 동작 (Document mutation
     * 0 + ImageElement 필터링) 은 Stage 2 그대로 보존되며, 다음 단계가 추가됩니다:
     *
     * 1. [Document.pages] 순회 (sealed [com.starpiece.docunote.domain.document.model.Page]
     *    분기는 [com.starpiece.docunote.domain.document.model.Page.overlays] 공통 접근으로 흡수).
     * 2. 각 Page 의 `overlays` 에서 [com.starpiece.docunote.domain.document.model.ImageElement]
     *    필터링.
     * 3. 각 [com.starpiece.docunote.domain.document.model.ImageElement.referenceKey] 에 대해
     *    [imageByteSourceResolver].`resolveBytes(referenceKey)` 호출 — byte 가 등록된 element
     *    만 [ImageData] 매핑에 포함됩니다.
     * 4. byte 가 등록되지 않은 referenceKey 는 silent skip — `.dnote` 가 corrupted-but-loadable
     *    상태로 영속화됩니다 (후속 deserialize 시 [restoreImages] 의 strict 검증으로
     *    [com.starpiece.docunote.domain.exception.CorruptedContainerException] 발생 가능).
     *    이는 default fallback 에서의 호환 동작 보존을 위함이며, 정상 wire 시점 (DI singleton
     *    [com.starpiece.docunote.data.image.MediaBytesStore]) 에서는 모든 element 의 byte 가
     *    등록되어 있어야 합니다.
     * 5. [Document] 는 mutation 없이 그대로 반환됩니다 (v2 entity immutable val).
     *
     * # Domain immutability 보존 (D5 — UDQ-4)
     *
     * v2 entity 는 모두 immutable (val) 이므로 본 메서드는 Document 를 변경하지 않고 그대로
     * 반환합니다 — Stage 2 의 정책 보존.
     *
     * @param document 원본 Document (반환값에 그대로 전달).
     * @return Pair<Document, Map<referenceKey, ImageData>> — Stage 5 부터 [imageByteSourceResolver]
     *   에 등록된 byte 를 가진 ImageElement 의 매핑이 채워집니다.
     */
    private fun extractAndReplaceImages(
        document: Document
    ): Pair<Document, Map<String, ImageData>> {
        // Stage 5 (RC-IMAGE-5) — byte 주입 path 활성화. v2 Page-First traversal 정책 보존:
        //   Document 는 mutation 없이 그대로 반환, ImageData Map 만 산출.
        val imageDataMap = mutableMapOf<String, ImageData>()

        for (page in document.pages) {
            for (element in page.overlays) {
                if (element is ImageElement) {
                    // referenceKey 중복 시 마지막 등록 우선 (Document 안 동일 referenceKey 의 다중
                    // ImageElement 는 정상 시나리오 — 같은 image 의 다중 placement). put 의
                    // 마지막 wins 정책으로 단일 byte payload 가 ZIP entry 로 영속화됨.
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
     * 본 메서드는 v1 / v2 공통 — Domain Model 에 의존하지 않습니다.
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
     * 본 메서드는 [extractAndReplaceImages] 가 채워진 후 의미가 살아납니다. Stage 5
     * (RC-IMAGE-5) 부터 [imageByteSourceResolver] 가 byte 를 공급하면 본 메서드가 ZIP `media/`
     * entry 로 영속화하며 [DnotePartEntry] 를 manifest.parts 에 추가합니다.
     *
     * @param zip 작성 대상 ZipOutputStream
     * @param images referenceKey → ImageData 매핑 (Stage 2 부터 비어있지 않음)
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
     * v2 에서는 [Document] 가 `pages: List<Page>` 를 보유하며, sealed `Page` (PermanentPage /
     * EphemeralPage) + sealed `PageElement` (StrokeElement / ShapeElement / ImageElement) 의
     * polymorphic 직렬화는 kotlinx.serialization 의 [classDiscriminator] = "type" + 각 자식의
     * `@SerialName` 으로 자동 처리됩니다 (Stage 2 검증).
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

        json.encodeToStream(document, tee)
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
     * 본 메서드는 v1 / v2 공통 — Domain Model 에 의존하지 않습니다.
     */
    private fun readAllEntries(input: InputStream): Map<String, ByteArray> {
        val entries = LinkedHashMap<String, ByteArray>()

        // 빈 파일/짧은 파일 사전 검사 (FormatDetector 와 동일 정책: 4 bytes 미만은 EMPTY_FILE).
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
     * 본 메서드는 v1 / v2 공통 — Domain Model 에 의존하지 않습니다.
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
     * 본 메서드는 v1 / v2 공통 — Domain Model 에 의존하지 않습니다.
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
     * v2 에서는 sealed `Page` (PermanentPage / EphemeralPage) + sealed `PageElement`
     * (StrokeElement / ShapeElement / ImageElement) 의 polymorphic decode 가
     * kotlinx.serialization 의 [classDiscriminator] = "type" + 각 자식의 `@SerialName`
     * 으로 자동 처리됩니다 (Stage 2 검증).
     *
     * 양방향 부모 참조 (parent reference) 가 v2 에서 폐기되었으므로 reflection 기반
     * 부모 참조 복원기 후처리 단계가 더 이상 존재하지 않습니다 (R4 회복).
     *
     * @throws DeserializationException 도메인 모델 역직렬화 실패 (알 수 없는 type 등)
     */
    @OptIn(ExperimentalSerializationApi::class)
    private fun parseDocument(bytes: ByteArray): Document {
        return try {
            json.decodeFromStream<Document>(ByteArrayInputStream(bytes))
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
     * # DOCUNOTE-158 Iteration 13 Stage 5 — RC-IMAGE-5 deserialize 결선
     *
     * Stage 2 의 strict 존재성 검증 정책을 보존하면서, byte 를 [imageByteSink] 로 등록하여
     * 후속 렌더링 흐름이 [com.starpiece.docunote.presentation.image.cache.ImageBitmapCache]
     * 의 `byteSource` lambda 안에서 lookup 가능하도록 wire 합니다 (UDQ_ITER13-8 = C — DIP
     * 정합).
     *
     * # v2 traversal 정책 (Stage 2 보존)
     *
     * v2 [com.starpiece.docunote.domain.document.model.ImageElement] 는 `referenceKey: String`
     * 만 보유하며 바이너리는 *모델 외부* 에서 관리됩니다 (.dnote v2.2 §6.6.4). 본 메서드의
     * 동작은:
     *
     * 1. [Document.pages] 순회 (sealed [com.starpiece.docunote.domain.document.model.Page]
     *    분기는 [com.starpiece.docunote.domain.document.model.Page.overlays] 공통 접근으로 흡수).
     * 2. 각 Page 의 `overlays` 에서 [com.starpiece.docunote.domain.document.model.ImageElement]
     *    필터링 → `referenceKey` 수집.
     * 3. 각 `referenceKey` 가 [entries] 에 존재하는지 strict 검증.
     *    누락 시 [CorruptedContainerException] (.dnote 컨테이너 손상 — manifest.parts 와 모델 불일치).
     * 4. **Stage 5 신규**: 검증 통과 후 [imageByteSink].`storeBytes(referenceKey, bytes)` 호출 —
     *    렌더링 시점의 [com.starpiece.docunote.domain.image.ImageByteSourceResolver.resolveBytes]
     *    lookup path 결선.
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
     */
    private fun restoreImages(document: Document, entries: Map<String, ByteArray>) {
        // v2 Page-First traversal — 모든 Page (PermanentPage / EphemeralPage) 의 overlays
        // 에서 ImageElement 만 필터링하여 referenceKey 존재성 검증.
        // sealed Page 분기는 추상 property `overlays` 로 자연 흡수됨.
        // 동일 referenceKey 의 다중 ImageElement (같은 image 의 다중 placement) 시 sink 중복
        // 등록 회피 — set 누적.
        val sinkRegistered = mutableSetOf<String>()
        for (page in document.pages) {
            for (element in page.overlays) {
                if (element is ImageElement) {
                    val bytes = entries[element.referenceKey]
                        ?: throw CorruptedContainerException(
                            "ImageElement.referenceKey 가 가리키는 media entry 가 누락되었습니다 " +
                                "(elementId=${element.id.raw}, referenceKey=${element.referenceKey})"
                        )

                    // Stage 5 (RC-IMAGE-5) — byte sink 등록 (UDQ_ITER13-8 = C 정합).
                    // 동일 referenceKey 의 중복 등록 회피 (functional 영향 0, 단순 부작용 최소화).
                    if (sinkRegistered.add(element.referenceKey)) {
                        imageByteSink.storeBytes(element.referenceKey, bytes)
                    }
                }
            }
        }
    }

    companion object {
        @Suppress("unused")
        private const val TAG = "DnoteDocumentSerializer"

        /** ZIP DEFLATED 압축 강도 (DEFAULT 6). */
        private const val DEFLATE_LEVEL = 6

        /** SHA-256 알고리즘 식별자. */
        private const val SHA_256_ALGORITHM = "SHA-256"

        /** ZIP local header 크기 (PK\x03\x04 = 4 bytes). FormatDetector 와 동일 정책. */
        private const val ZIP_HEADER_SIZE = 4

        /** EMPTY_FILE probe 시 [BufferedInputStream] mark/reset 버퍼 크기 */
        private const val EMPTY_FILE_PROBE_BUFFER = 8

        /**
         * 기본 Json 설정.
         *
         * - `prettyPrint = false`: 파일 크기 최적화 (디버깅보다 효율 우선)
         * - `ignoreUnknownKeys = true`: forward compat (필드 추가 시 reader 안전 — Stage 6 §8.2).
         *   `document.json` 의 `schemaVersion` (향후 추가 필드) 도 본 옵션으로 자동 흡수됨.
         * - `encodeDefaults = true`: 기본값 명시적 인코딩 (호환성 보장)
         * - `classDiscriminator = "type"`: sealed [com.starpiece.docunote.domain.document.model.Page]
         *   / [com.starpiece.docunote.domain.document.model.PageElement] polymorphic 직렬화
         *   discriminator 키 명시 (D3 — wire format 안정성). kotlinx.serialization 기본값과
         *   동일하나, 자기문서화 + 라이브러리 기본값 변경 대비 명시화 (DOCUNOTE-128 / 151).
         * - `classDiscriminatorMode = ClassDiscriminatorMode.POLYMORPHIC`: sealed type 만
         *   discriminator 추가 (Stage 6 — UDQ-5 wire format 안정성 anchoring). 미등록
         *   discriminator (예: `"chart"`) 만나면 [kotlinx.serialization.SerializationException]
         *   strict-fail (silent drop 차단). kotlinx.serialization 1.7.x 기본값과 동일하나,
         *   DOCUNOTE-151 spec v2.2 §8.4 에 따라 명시화하여 향후 라이브러리 버전 변경 시
         *   `ALL_JSON_OBJECTS` 등의 변경 위험을 차단.
         */
        fun createDefaultJson(): Json = Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
            classDiscriminator = "type"
            classDiscriminatorMode = ClassDiscriminatorMode.POLYMORPHIC
        }

        /**
         * mimeType → 파일 확장자 매핑.
         *
         * 지원 형식: PNG / JPEG / WebP. (Stage 2 부터 활성화)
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
         * v2 에서는 reflection 기반 부모 참조 복원기 의존이 폐기되어 [Json] 만 주입합니다.
         *
         * # DOCUNOTE-158 Iteration 13 Stage 5 (RC-IMAGE-5)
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
