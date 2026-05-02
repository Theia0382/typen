package com.starpiece.docunote.data.serializer.dnote

import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.internal.ImageData
import com.starpiece.docunote.data.serializer.dnote.internal.ParentReferenceRestorer
import com.starpiece.docunote.data.serializer.dnote.io.NoCloseInputStream
import com.starpiece.docunote.data.serializer.dnote.io.NoCloseOutputStream
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Section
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
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * .dnote 파일 형식 (ZIP 컨테이너) Document 직렬화기.
 *
 * 형식 구조:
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
 * - .dnote ZIP → Document 역직렬화 (Stage 3 에서 구현)
 * - ImageElement.imageData (Base64) ↔ media entry 분리/복원
 * - SHA-256 무결성 검증 (document.json, media entries)
 * - 형식 버전 호환성 (Loose, Major 일치) 검증
 *
 * 자원 관리: serialize/deserialize 모두 전달받은 Stream 을 close 하지 않습니다.
 *
 * @see DocumentSerializer
 * @see DnoteFormat
 * @see DnoteManifest
 * @see DnotePartEntry
 */
class DnoteDocumentSerializer private constructor(
    private val json: Json,
    private val parentReferenceRestorer: ParentReferenceRestorer
) : DocumentSerializer {

    /**
     * 기본 생성자 (외부 호출자용).
     *
     * [createDefaultJson] 의 기본 [Json] 설정과 새 [ParentReferenceRestorer] 인스턴스로
     * 초기화합니다. [ParentReferenceRestorer] 는 internal 클래스이므로 외부에서
     * 주입할 수 없습니다 (테스트는 동일 패키지의 internal 생성자 사용).
     */
    constructor() : this(
        json = createDefaultJson(),
        parentReferenceRestorer = ParentReferenceRestorer()
    )

    /**
     * Json 만 주입하는 보조 생성자.
     */
    constructor(json: Json) : this(
        json = json,
        parentReferenceRestorer = ParentReferenceRestorer()
    )

    /**
     * Document 를 .dnote ZIP 형식으로 [output] 에 직렬화합니다.
     *
     * [DocumentSerializer] 인터페이스 계약 구현. `displayName = ""` 으로 처리합니다.
     * 라이브러리 표시 이름을 manifest 에 영속화하려면 [serialize] (displayName 매개변수)
     * 오버로드를 사용하세요 (DOCUNOTE-134).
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
     * Document 를 .dnote ZIP 형식으로 [output] 에 직렬화합니다 (displayName 포함, DOCUNOTE-134).
     *
     * 라이브러리 항목의 사용자 표시 이름을 manifest.displayName 에 영속화합니다.
     * 인덱스 손상 시 자가 복구 (.dnote 스캔 + manifest 부분 파싱)로 displayName 복원 가능.
     *
     * 단계:
     * 1. ImageElement 추출 + Document deep-copy (imageData → referenceKey)
     * 2. ZipOutputStream(NoCloseOutputStream(output)) 준비 (level 6)
     * 3. mimetype entry (STORED) 작성
     * 4. media entry (STORED) 작성, 각 SHA-256 누적
     * 5. document.json entry (DEFLATED) 작성, SHA-256 누적 (DigestOutputStream tee)
     * 6. manifest.json entry (DEFLATED) 작성 (parts 메타 + displayName 포함, 자체 체크섬 없음)
     * 7. ZipOutputStream.close() (underlying 보호)
     *
     * @param document 직렬화할 Document
     * @param output 직렬화 결과를 받을 OutputStream (호출자가 close 책임)
     * @param displayName manifest.displayName 값. 빈 문자열은 "displayName 미설정" 시그널 (기본값)
     * @throws SerializationException kotlinx.serialization 실패 또는 도메인 무결성 오류
     * @throws java.io.IOException 스트림 쓰기 실패
     */
    @OptIn(ExperimentalSerializationApi::class)
    fun serialize(document: Document, output: OutputStream, displayName: String) {
        try {
            // Stage 1: 미디어 추출 + Document deep-copy
            val (transformedDoc, images) = extractAndReplaceImages(document)

            // Stage 2: ZipOutputStream 준비 (NoCloseOutputStream 으로 underlying 보호)
            val noCloseOut = NoCloseOutputStream(output)
            val zip = ZipOutputStream(noCloseOut, Charsets.UTF_8).apply {
                setLevel(DEFLATE_LEVEL)
            }

            try {
                val parts = mutableListOf<DnotePartEntry>()

                // Stage 3: mimetype entry (STORED, 첫 entry, 자체 체크섬 없음)
                writeMimetypeEntry(zip)

                // Stage 4: media/* entries (STORED, SHA-256 누적)
                parts += writeMediaEntries(zip, images)

                // Stage 5: document.json entry (DEFLATED, SHA-256 누적)
                parts += writeDocumentEntry(zip, transformedDoc)

                // Stage 6: manifest.json entry (DEFLATED, 마지막)
                val now = Instant.now().toString()
                val manifest = DnoteManifest(
                    format = DnoteFormat.FORMAT_IDENTIFIER,
                    formatVersion = DnoteFormat.CURRENT_FORMAT_VERSION,
                    appVersion = BuildConfig.VERSION_NAME,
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
                "Failed to serialize document: ${document.id}",
                e
            )
        }
        // IOException 은 그대로 전파 (인터페이스 계약)
    }

    /**
     * .dnote ZIP 형식 [input] 으로부터 Document 를 역직렬화합니다.
     *
     * 단계 (Planning §4.2):
     * 1. 모든 ZIP entry 메모리 Map 보관 + mimetype entry 검증 (이름 + 내용)
     * 2. manifest.json 파싱 (DnoteManifest)
     * 3. formatVersion 호환성 검증 (Loose, Major 일치)
     * 4. manifest.parts 체크섬 검증 (필수 part 존재 + SHA-256 일치)
     * 5. document.json 역직렬화 (Document, 양방향 참조 미복원 상태)
     * 6. media entry 로부터 ImageElement.imageData (Base64) 복원 (Paragraph.replaceElement)
     * 7. ParentReferenceRestorer.restore(document) — 양방향 부모 참조 복원
     *
     * 자원 관리: [input] 스트림은 close 되지 않습니다 (인터페이스 계약).
     * 내부 ZipInputStream 은 NoCloseInputStream 으로 underlying 스트림을 보호합니다.
     *
     * @param input .dnote ZIP 데이터를 제공하는 InputStream
     * @return 복원된 Document (양방향 참조 복원 완료)
     * @throws InvalidDnoteFormatException mimetype 검증 실패 (이름/내용/누락)
     * @throws CorruptedContainerException 컨테이너 무결성 손상
     *   (ZIP 손상, 필수 part 누락, 체크섬 불일치, manifest/document JSON 파싱 실패, 미디어 누락)
     * @throws UnsupportedFormatVersionException Major 버전 불일치
     * @throws DeserializationException 도메인 역직렬화 실패
     *   (알 수 없는 ParagraphElement 타입, parent reference 복원 실패 등)
     * @throws java.io.IOException 스트림 읽기 실패
     */
    @OptIn(ExperimentalSerializationApi::class)
    override fun deserialize(input: InputStream): Document {
        // Stage 1: 모든 ZIP entry 읽기 + mimetype 검증
        val entries = readAllEntries(input)

        // Stage 2: manifest.json 파싱
        val manifestBytes = entries[DnoteFormat.MANIFEST_ENTRY_NAME]
            ?: throw CorruptedContainerException(
                "manifest.json 항목이 누락되었습니다 (.dnote 컨테이너 손상)"
            )
        val manifest = parseManifest(manifestBytes)

        // Stage 3: 버전 호환성 검증 (Major 일치)
        verifyVersion(manifest)

        // Stage 4: 체크섬 검증 (필수 part 존재 + SHA-256 일치)
        verifyChecksums(manifest, entries)

        // Stage 5: document.json 역직렬화 (양방향 참조 미복원 상태)
        val documentBytes = entries[DnoteFormat.DOCUMENT_ENTRY_NAME]
            ?: throw CorruptedContainerException(
                "document.json 항목이 누락되었습니다 (.dnote 컨테이너 손상)"
            )
        val document = parseDocument(documentBytes)

        // Stage 6: 미디어 복원 (ImageElement.imageData = referenceKey → Base64)
        restoreImages(document, entries)

        // Stage 7: 양방향 부모 참조 복원 (Section/Paragraph/Run/ShapeElement/ImageElement)
        parentReferenceRestorer.restore(document)

        return document
    }

    // ========== Private 헬퍼: 직렬화 ==========

    /**
     * Document 를 deep-copy 하면서 ImageElement.imageData (Base64) 를
     * referenceKey ("media/image-{uuid}.{ext}") 로 치환합니다.
     *
     * P3 결정 (Document deep-copy):
     * - 원본 Document 무변경 (안전성, 멀티 스레드 안전)
     * - 새 Section/Paragraph/ImageElement 인스턴스 생성, addSection/addParagraph/addElement 사용
     *   → 양방향 참조 자동 설정
     * - Run, ShapeElement, DrawingElement 등 비-이미지 요소는 그대로 참조 (immutable 구조)
     *
     * P2 결정 (referenceKey 형식 = ZIP entry name):
     * - referenceKey == ZIP media entry name (Single Source of Truth)
     * - mimeType 별 확장자 결정 (image/png → png, image/jpeg → jpg, image/webp → webp)
     *
     * @param document 원본 Document
     * @return Pair<변환된 Document, 추출된 ImageData 매핑>
     *         Map key 는 referenceKey, value 는 ImageData (mimeType, bytes)
     */
    private fun extractAndReplaceImages(
        document: Document
    ): Pair<Document, Map<String, ImageData>> {
        val images = mutableMapOf<String, ImageData>()

        // Document deep-copy (Section/Paragraph 사본 생성, ImageElement 만 교체)
        val newDocument = Document(id = document.id)

        document.sections.forEach { section ->
            val newSection = Section(
                id = section.id,
                pageSettings = section.pageSettings
            )

            section.paragraphs.forEach { paragraph ->
                val newParagraph = Paragraph(
                    id = paragraph.id,
                    format = paragraph.format
                )

                paragraph.elements.forEach { element ->
                    val newElement = if (element is ImageElement) {
                        val ext = mimeTypeToExtension(element.mimeType)
                        val referenceKey =
                            "${DnoteFormat.MEDIA_DIRECTORY_PREFIX}image-${element.id}.$ext"
                        val bytes = Base64.getDecoder().decode(element.imageData)

                        images[referenceKey] = ImageData(
                            referenceKey = referenceKey,
                            mimeType = element.mimeType,
                            bytes = bytes
                        )

                        // ImageElement.copy() 로 새 인스턴스 생성 (imageData 만 referenceKey 로)
                        element.copy(imageData = referenceKey)
                    } else {
                        // Run, DrawingElement, ShapeElement 등은 그대로 참조 (immutable)
                        element
                    }

                    newParagraph.addElement(newElement)
                }

                newSection.addParagraph(newParagraph)
            }

            newDocument.addSection(newSection)
        }

        return Pair(newDocument, images)
    }

    /**
     * mimetype entry 작성 (STORED, 첫 entry).
     *
     * EPUB 관례 차용 — 매직 바이트 역할 수행.
     * STORED 작성을 위해 size, compressedSize, crc 사전 설정 필수.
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
     * @param zip 작성 대상 ZipOutputStream
     * @param images referenceKey → ImageData 매핑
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
                required = false, // media 는 선택적 (Loose 정책, P9/P11)
                checksum = checksum
            )
        }

        return parts
    }

    /**
     * document.json entry (DEFLATED) 작성 + SHA-256 누적 + DnotePartEntry 반환.
     *
     * P5/P10 결정 (1-pass + DigestOutputStream tee):
     * - DigestOutputStream(NoCloseOutputStream(zip)) 으로 tee
     * - kotlinx.serialization 의 encodeToStream 이 byte 를 write 하면 동시에 SHA-256 누적
     * - NoCloseOutputStream 이 ZipOutputStream 의 close 호출 차단 (closeEntry 는 별도)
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
     * P9 결정: manifest 자체는 manifest.parts 에 포함되지 않음 (자기 참조 불가).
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
     * [NoCloseInputStream] 으로 underlying [input] 의 close 호출을 차단합니다.
     * ZIP 자체 손상([ZipException]) 은 [CorruptedContainerException] 으로 wrap 합니다.
     *
     * mimetype 검증 (Planning §4.2.1):
     * - 첫 entry 가 [DnoteFormat.MIMETYPE_ENTRY_NAME] 이 아니면 [InvalidDnoteFormatException.Reason.MISSING_MIMETYPE_ENTRY]
     * - mimetype 내용이 [DnoteFormat.MIME_TYPE] 과 다르면 [InvalidDnoteFormatException.Reason.MIMETYPE_CONTENT_MISMATCH]
     * - entry 가 0개인 경우 [InvalidDnoteFormatException.Reason.MISSING_MIMETYPE_ENTRY]
     *
     * @param input .dnote ZIP InputStream
     * @return entryName → bytes 매핑 (entry 순서 보존을 위해 LinkedHashMap)
     * @throws InvalidDnoteFormatException mimetype 검증 실패
     * @throws CorruptedContainerException ZIP 손상
     */
    private fun readAllEntries(input: InputStream): Map<String, ByteArray> {
        val entries = LinkedHashMap<String, ByteArray>()

        // 빈 파일/짧은 파일 사전 검사 (FormatDetector 와 동일한 정책: 4 bytes 미만은 EMPTY_FILE).
        // mark/reset 가능한 stream 으로 래핑하여 헤더 확인 후 ZipInputStream 에 전달합니다.
        // IOException 은 인터페이스 계약에 따라 그대로 전파됩니다 (별도 catch 없음).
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
     * Loose 정책 (P9, D11):
     * - required = true 인 part 가 entries 에 없으면 [CorruptedContainerException]
     * - required = false 인 part 가 entries 에 없으면 통과 (예: 미디어 누락 — restoreImages 에서 별도 검출)
     * - 존재하는 part 의 SHA-256 이 manifest 의 expected 와 다르면 [CorruptedContainerException]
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
     * document.json byte → [Document] 역직렬화 (parent reference 미복원 상태).
     *
     * kotlinx.serialization.SerializationException 은 알 수 없는 ParagraphElement type
     * 등 도메인 역직렬화 실패로 간주하여 [DeserializationException] 으로 wrap 합니다.
     *
     * @throws CorruptedContainerException JSON 파싱 자체가 불가능한 경우 (구문 오류 등)
     * @throws DeserializationException 도메인 모델 역직렬화 실패 (알 수 없는 type 등)
     */
    @OptIn(ExperimentalSerializationApi::class)
    private fun parseDocument(bytes: ByteArray): Document {
        return try {
            json.decodeFromStream<Document>(ByteArrayInputStream(bytes))
        } catch (e: kotlinx.serialization.SerializationException) {
            // Planning P11: 알 수 없는 type 등 polymorphic 실패는 도메인 역직렬화 실패로 분류.
            // JSON 자체 구문 오류와 도메인 mismatch 를 같은 예외 계층으로 묶지 않기 위해
            // DeserializationException 사용 (DocumentException 하위라 호출자는 동일 catch 가능).
            throw DeserializationException(
                "document.json 역직렬화에 실패했습니다 (.dnote 컨테이너 손상 또는 미지원 요소)",
                e
            )
        }
    }

    /**
     * Document 내 모든 [ImageElement] 의 imageData (referenceKey) 를
     * 해당 미디어 entry 의 Base64 인코딩으로 교체합니다.
     *
     * Planning §4.2.6 알고리즘:
     * - referenceKey 형식 (`media/...` prefix) 인 ImageElement 만 복원 대상
     * - referenceKey 가 entries 에 없으면 [CorruptedContainerException]
     * - 복원 시 [Paragraph.replaceElement] 사용 → 양방향 참조는 후속 단계
     *   ([ParentReferenceRestorer]) 에서 일괄 복원하므로 현재 단계는 _elements 슬롯 교체만 수행
     *
     * @throws CorruptedContainerException 참조한 미디어 entry 누락 시
     */
    private fun restoreImages(document: Document, entries: Map<String, ByteArray>) {
        document.sections.forEach { section ->
            section.paragraphs.forEach { paragraph ->
                paragraph.elements.forEachIndexed { index, element ->
                    if (element is ImageElement &&
                        element.imageData.startsWith(DnoteFormat.MEDIA_DIRECTORY_PREFIX)
                    ) {
                        val referenceKey = element.imageData
                        val mediaBytes = entries[referenceKey]
                            ?: throw CorruptedContainerException(
                                "참조하는 미디어 항목이 누락되었습니다: $referenceKey"
                            )
                        val base64 = Base64.getEncoder().encodeToString(mediaBytes)
                        val restored = element.copy(imageData = base64)
                        paragraph.replaceElement(index, restored)
                    }
                }
            }
        }
    }

    companion object {
        @Suppress("unused")
        private const val TAG = "DnoteDocumentSerializer"

        /** ZIP DEFLATED 압축 강도 (D6 결정 = 6, DEFAULT). */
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
         * - classDiscriminator = "type": ParagraphElement 다형적 직렬화의 discriminator 키 명시.
         *   kotlinx.serialization 기본값과 동일하나, 자기문서화 + 라이브러리 기본값
         *   변경에 대한 wire format 안정성 확보 목적으로 명시화 (DOCUNOTE-128).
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
         * Phase 1 지원 형식: PNG / JPEG / WebP.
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
         * [ParentReferenceRestorer] 는 internal 클래스이므로 외부에서는 주입할 수 없으며,
         * 동일 모듈 내 테스트가 직접 호출할 수 있도록 별도 팩토리를 제공합니다.
         */
        internal fun createForTest(
            json: Json = createDefaultJson(),
            parentReferenceRestorer: ParentReferenceRestorer = ParentReferenceRestorer()
        ): DnoteDocumentSerializer =
            DnoteDocumentSerializer(json, parentReferenceRestorer)
    }
}
