package com.starpiece.docunote.data.serializer.dnote

import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.internal.ImageData
import com.starpiece.docunote.data.serializer.dnote.internal.ParentReferenceRestorer
import com.starpiece.docunote.data.serializer.dnote.io.NoCloseOutputStream
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.exception.SerializationException
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToStream
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.time.Instant
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.ZipEntry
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
    @Suppress("UnusedPrivateProperty") // Stage 3 deserialize 에서 사용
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
     * 단계:
     * 1. ImageElement 추출 + Document deep-copy (imageData → referenceKey)
     * 2. ZipOutputStream(NoCloseOutputStream(output)) 준비 (level 6)
     * 3. mimetype entry (STORED) 작성
     * 4. media entry (STORED) 작성, 각 SHA-256 누적
     * 5. document.json entry (DEFLATED) 작성, SHA-256 누적 (DigestOutputStream tee)
     * 6. manifest.json entry (DEFLATED) 작성 (parts 메타 포함, 자체 체크섬 없음)
     * 7. ZipOutputStream.close() (underlying 보호)
     *
     * @param document 직렬화할 Document
     * @param output 직렬화 결과를 받을 OutputStream (호출자가 close 책임)
     * @throws SerializationException kotlinx.serialization 실패 또는 도메인 무결성 오류
     * @throws java.io.IOException 스트림 쓰기 실패
     */
    @OptIn(ExperimentalSerializationApi::class)
    override fun serialize(document: Document, output: OutputStream) {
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
     * Stage 3 에서 구현 예정.
     */
    override fun deserialize(input: InputStream): Document {
        throw NotImplementedError(
            "DnoteDocumentSerializer.deserialize() is implemented in Stage 3 of DOCUNOTE-123. " +
                "See Planning Worklog: " +
                "/Worklogs/202604/26/235808-DOCUNOTE-123-design-architect-DnoteDocumentSerializer설계"
        )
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

    companion object {
        @Suppress("unused")
        private const val TAG = "DnoteDocumentSerializer"

        /** ZIP DEFLATED 압축 강도 (D6 결정 = 6, DEFAULT). */
        private const val DEFLATE_LEVEL = 6

        /** SHA-256 알고리즘 식별자. */
        private const val SHA_256_ALGORITHM = "SHA-256"

        /**
         * 기본 Json 설정.
         *
         * - prettyPrint = false: 파일 크기 최적화 (디버깅보다 효율 우선)
         * - ignoreUnknownKeys = true: forward compat (필드 추가 시 reader 안전)
         * - encodeDefaults = true: 기본값 명시적 인코딩 (호환성 보장)
         */
        fun createDefaultJson(): Json = Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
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
