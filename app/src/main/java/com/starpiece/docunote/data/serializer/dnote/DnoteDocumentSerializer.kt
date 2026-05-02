package com.starpiece.docunote.data.serializer.dnote

import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.internal.ImageData
import com.starpiece.docunote.data.serializer.dnote.io.NoCloseInputStream
import com.starpiece.docunote.data.serializer.dnote.io.NoCloseOutputStream
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.version.DnoteFormatVersion
import com.starpiece.docunote.domain.exception.CorruptedContainerException
import com.starpiece.docunote.domain.exception.DeserializationException
import com.starpiece.docunote.domain.exception.InvalidDnoteFormatException
import com.starpiece.docunote.domain.exception.SerializationException
import com.starpiece.docunote.domain.exception.UnsupportedFormatVersionException
import kotlinx.serialization.ExperimentalSerializationApi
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
 * .dnote 파일 형식 (ZIP 컨테이너) Document 직렬화기 — **v2.x skeleton (Stage 1)**.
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
 * - manifest.displayName ↔ Document.metadata.displayName SSoT 동기화 (Stage 4)
 *
 * 자원 관리: serialize/deserialize 모두 전달받은 Stream 을 close 하지 않습니다.
 *
 * # Stage 1 skeleton 한계
 *
 * 본 파일은 DOCUNOTE-151 Planning §Stage 1 결과로, v1 → v2 컴파일 break 회복 + 후속
 * Stage (2~6) 가 채울 알고리즘 자리를 명시 TODO 로 표기한 skeleton 입니다.
 * 본 단계는 _컴파일 통과_ + _ZIP I/O 자체의 형식 정합_ + _이미지 없는 Document round-trip_
 * 만 보장하며, 다음 영역은 후속 Stage 영역입니다:
 *
 * - **Stage 2** — Polymorphic discriminator + sealed `@SerialName` + `classDiscriminator`
 *   + `value class` inline 직렬화 검증. [extractAndReplaceImages] / [restoreImages] 본문 작성.
 *   Stage 2 진입 전까지 이미지 포함 Document 는 media entry 비어있는 .dnote 로 직렬화됨.
 * - **Stage 3** — `DocumentMetadata` `Instant` ISO-8601 UTC round-trip 검증.
 * - **Stage 4** — `manifest.displayName` ↔ `Document.metadata.displayName` SSoT 동기화.
 *   `serialize(doc, output)` 가 자동으로 metadata 를 추출하여 manifest 에 반영하며,
 *   2-arg displayName 오버로드는 폐기 (또는 internal) 됩니다.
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
 *
 * @see DocumentSerializer
 * @see DnoteFormat
 * @see DnoteManifest
 * @see DnotePartEntry
 * @see DnoteFormatVersion
 */
class DnoteDocumentSerializer(
    private val json: Json = createDefaultJson()
) : DocumentSerializer {

    // 기본 생성자 (외부 호출자용) — primary constructor 의 `json: Json = createDefaultJson()`
    // default 가 자동 적용됩니다 (Java/Kotlin 모두 호환). v1 의 reflection 기반 부모 참조
    // 복원기 의존이 폐기되어 본 클래스는 [Json] 만 주입받습니다 (R4 회복).

    /**
     * Document 를 .dnote ZIP 형식으로 [output] 에 직렬화합니다.
     *
     * [DocumentSerializer] 인터페이스 계약 구현.
     *
     * # Stage 1 skeleton
     *
     * 본 메서드는 ZIP 외피 (mimetype + manifest + document.json + media) 의 형식 정합을
     * 보장합니다. Stage 1 단계에서는:
     *
     * - 이미지 없는 Document → 정상 .dnote 직렬화 (kotlinx.serialization 자동 sealed
     *   polymorphism 으로 v2 entity 가 그대로 직렬화)
     * - 이미지 포함 Document → media entry 가 비어있는 .dnote 로 직렬화. 후속 deserialize
     *   시 [com.starpiece.docunote.domain.document.model.ImageElement.referenceKey] 를
     *   resolve 할 수 없는 경우 (Stage 2 활성화 후) [CorruptedContainerException].
     * - displayName 동기화는 Stage 4 책임 (현재는 인자 그대로 manifest 에 기록).
     *
     * @param document 직렬화할 Document
     * @param output 직렬화 결과를 받을 OutputStream (호출자가 close 책임)
     * @throws SerializationException kotlinx.serialization 실패 또는 도메인 무결성 오류
     * @throws java.io.IOException 스트림 쓰기 실패
     */
    override fun serialize(document: Document, output: OutputStream) {
        serialize(document, output, displayName = "")
    }

    /**
     * Document 를 .dnote ZIP 형식으로 [output] 에 직렬화합니다 (displayName 포함).
     *
     * # Stage 4 영역
     *
     * `displayName` 매개변수는 Stage 4 (D7 — `Document.metadata.displayName` SSoT 동기화)
     * 에서 폐기될 예정입니다. 폐기 후에는 [serialize] 가 `Document.metadata.displayName`
     * 을 자동 추출하여 manifest 에 반영합니다.
     *
     * @param document 직렬화할 Document
     * @param output 직렬화 결과를 받을 OutputStream (호출자가 close 책임)
     * @param displayName manifest.displayName 값. Stage 4 에서 폐기 예정.
     * @throws SerializationException kotlinx.serialization 실패 또는 도메인 무결성 오류
     * @throws java.io.IOException 스트림 쓰기 실패
     */
    @OptIn(ExperimentalSerializationApi::class)
    fun serialize(document: Document, output: OutputStream, displayName: String) {
        try {
            // TODO Stage 2: extractAndReplaceImages 본문 — v2 Page.overlays 순회 + ImageElement.referenceKey 매칭 + 바이너리 외부 주입 흐름.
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

                // media/* entries (STORED, SHA-256 누적) — Stage 2 에서 images 가 비어있지 않을 때 활성화
                parts += writeMediaEntries(zip, images)

                // document.json entry (DEFLATED, SHA-256 누적) — v2 entity 직렬화는 kotlinx.serialization 자동 (sealed Page / PageElement polymorphism Stage 2 검증)
                parts += writeDocumentEntry(zip, transformedDoc)

                // manifest.json entry (DEFLATED, 마지막)
                val now = Instant.now().toString()
                val manifest = DnoteManifest(
                    format = DnoteFormat.FORMAT_IDENTIFIER,
                    formatVersion = DnoteFormat.CURRENT_FORMAT_VERSION,
                    appVersion = BuildConfig.VERSION_NAME,
                    // TODO Stage 4: displayName SSoT 동기화 — document.metadata?.displayName 우선, 인자는 폐기.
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
     *
     * v2 에서는 양방향 부모 참조가 폐기되었으므로 reflection 기반 부모 참조 복원기
     * 단계가 더 이상 존재하지 않습니다 (R4 회복).
     *
     * 자원 관리: [input] 스트림은 close 되지 않습니다 (인터페이스 계약).
     *
     * @param input .dnote ZIP 데이터를 제공하는 InputStream
     * @return 복원된 Document
     * @throws InvalidDnoteFormatException mimetype 검증 실패
     * @throws CorruptedContainerException 컨테이너 무결성 손상
     * @throws UnsupportedFormatVersionException Major 버전 불일치
     * @throws DeserializationException 도메인 역직렬화 실패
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

        // 3. 버전 호환성 검증 (Major 일치)
        verifyVersion(manifest)

        // 4. 체크섬 검증 (필수 part 존재 + SHA-256 일치)
        verifyChecksums(manifest, entries)

        // 5. document.json 역직렬화
        val documentBytes = entries[DnoteFormat.DOCUMENT_ENTRY_NAME]
            ?: throw CorruptedContainerException(
                "document.json 항목이 누락되었습니다 (.dnote 컨테이너 손상)"
            )
        val document = parseDocument(documentBytes)

        // 6. 미디어 복원 (Stage 2 영역) — TODO Stage 2: ImageElement.referenceKey 가 가리키는 media entry 의 바이너리 resolution.
        restoreImages(document, entries)

        return document
    }

    // ========== Private 헬퍼: 직렬화 ==========

    /**
     * Document 의 [com.starpiece.docunote.domain.document.model.ImageElement] 들을 추출합니다.
     *
     * # Stage 2 영역 — 본 메서드는 skeleton (no-op, 빈 Map 반환)
     *
     * v2 ImageElement 는 `referenceKey: String` 만 보유하며 바이너리는 모델 외부에서
     * 주입됩니다 (.dnote v2.1 §6.6.4 — 모델 외부 media flow). 본 메서드의 Stage 2 본문은:
     *
     * 1. Document 의 모든 [com.starpiece.docunote.domain.document.model.PermanentPage] /
     *    [com.starpiece.docunote.domain.document.model.EphemeralPage] 의 `overlays` 순회
     * 2. [com.starpiece.docunote.domain.document.model.ImageElement] 식별 → `referenceKey` 추출
     * 3. 외부 media 저장소 (`LocalLibraryRepository` 등) 로부터 바이너리 fetch
     * 4. (Document, Map<referenceKey, ImageData>) 반환
     *
     * Stage 1 단계에서는 `(document, emptyMap())` 만 반환합니다 — 이미지 없는 Document 의
     * 직렬화는 정상 동작하며, 이미지 포함 Document 는 Stage 2 진입 전까지 직렬화 시
     * media entry 가 비어있어 이후 deserialize 시 referenceKey resolve 실패 (CorruptedContainerException) 가 발생합니다.
     *
     * @param document 원본 Document
     * @return Pair<Document, Map<referenceKey, ImageData>> — Stage 1 에서는 `Map` 항상 빈 리스트
     */
    private fun extractAndReplaceImages(
        document: Document
    ): Pair<Document, Map<String, ImageData>> {
        // TODO Stage 2: v2 Page.overlays 순회 + ImageElement.referenceKey 매칭 + 바이너리 외부 주입.
        // Stage 1 단계는 이미지 없는 Document 직렬화만 동작 — Page-First 모델 traversal 은 Stage 2 본문에서 작성.
        return Pair(document, emptyMap())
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
     * 본 메서드는 [extractAndReplaceImages] 가 채워진 후 (Stage 2 ~) 의미가 살아납니다.
     * Stage 1 단계에서는 항상 빈 [images] 가 전달되므로 빈 리스트를 반환합니다.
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
     * `referenceKey` 가 가리키는 media entry 의 바이너리 resolution 을 수행합니다.
     *
     * # Stage 2 영역 — 본 메서드는 skeleton (no-op)
     *
     * v2 ImageElement 는 `referenceKey: String` 만 보유하며 바이너리는 모델 외부에서
     * 관리됩니다 (.dnote v2.1 §6.6.4). 본 메서드의 Stage 2 본문은:
     *
     * 1. Document 의 모든 [com.starpiece.docunote.domain.document.model.PermanentPage] /
     *    [com.starpiece.docunote.domain.document.model.EphemeralPage] 의 `overlays` 순회
     * 2. [com.starpiece.docunote.domain.document.model.ImageElement] 식별 → `referenceKey`
     *    가 [entries] 안에 존재하는지 검증
     * 3. `referenceKey` 누락 시 [CorruptedContainerException]
     * 4. 바이너리 resolution 결과는 외부 media 캐시 (`LocalLibraryRepository` 등) 로 전달
     *
     * Stage 1 단계에서는 no-op — 이미지 없는 Document 의 deserialize 는 정상 동작합니다.
     *
     * @throws CorruptedContainerException 참조한 미디어 entry 누락 시 (Stage 2 활성화 후)
     */
    @Suppress("UNUSED_PARAMETER")
    private fun restoreImages(document: Document, entries: Map<String, ByteArray>) {
        // TODO Stage 2: v2 Page.overlays 순회 + ImageElement.referenceKey resolve.
        // Stage 1 단계는 no-op — Page-First 모델 traversal 은 Stage 2 본문에서 작성.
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
         * - prettyPrint = false: 파일 크기 최적화 (디버깅보다 효율 우선)
         * - ignoreUnknownKeys = true: forward compat (필드 추가 시 reader 안전)
         * - encodeDefaults = true: 기본값 명시적 인코딩 (호환성 보장)
         * - classDiscriminator = "type": sealed `Page` / `PageElement` polymorphic 직렬화
         *   discriminator 키 명시 (D3 — wire format 안정성). kotlinx.serialization 기본값
         *   과 동일하나, 자기문서화 + 라이브러리 기본값 변경 대비 명시화 (DOCUNOTE-128 / 151).
         */
        fun createDefaultJson(): Json = Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
            classDiscriminator = "type"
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
         */
        internal fun createForTest(
            json: Json = createDefaultJson()
        ): DnoteDocumentSerializer =
            DnoteDocumentSerializer(json)
    }
}
