package com.starpiece.docunote.data.serializer.dnote.v2

import com.starpiece.docunote.data.document.session.SessionBodyStore
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer.Companion.toLowerHex
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.data.serializer.dnote.DnoteManifest
import com.starpiece.docunote.data.serializer.dnote.io.NoCloseInputStream
import com.starpiece.docunote.domain.document.body.BodyKeys
import com.starpiece.docunote.domain.document.body.BodyPinning
import com.starpiece.docunote.domain.document.body.ImageLodEncoder
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.normalizedStacking
import com.starpiece.docunote.domain.document.repository.OpenedDocument
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.exception.CorruptedContainerException
import com.starpiece.docunote.domain.exception.DeserializationException
import com.starpiece.docunote.domain.exception.InvalidDnoteFormatException
import com.starpiece.docunote.domain.exception.UnsupportedFormatVersionException
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/**
 * `.dnote` wire 2.x reader — 전체 읽기 경로.
 *
 * 2.x 는 모든 획 점을 `document.json` 하나에 담아 한 페이지의 원본만 읽을 수 없으므로, 모든 항목을 순차로 읽어 체크섬을 검사하고
 * 모든 원본을 컨테이너 없는 저장소([SessionBodyStore.inMemory])에 고정한다. 그 문서는 다음 저장에서 3.0 으로 쓰인다.
 *
 * 단계:
 * 1. 모든 ZIP 항목 메모리 맵 보관 + 첫 항목 `mimetype` 검증(이름 + 내용)
 * 2. manifest.json 파싱
 * 3. Major 2 확인 — 이 reader 는 2.x 만 읽는다(Loose: minor 는 무관). 판 분기는 파사드([DnoteDocumentSerializer.open])의 몫이고,
 *    여기서 Major 가 3 이면 파사드가 중앙 디렉터리를 읽지 못해 이 경로로 떨어진 손상 3.0 파일이다
 * 4. manifest.parts 체크섬 검증(필수 part 존재 + SHA-256 일치)
 * 5. document.json 역직렬화 — overlay 는 2.x 직렬화기([DnoteDocumentSerializer.documentReadJson])가 획 · 이미지 원본을 저장소에
 *    고정하고 LOD 를 만든다(이미지 참조 키의 media 항목이 없으면 [CorruptedContainerException])
 * 5′. 겹침 층 관용 정규화([normalizedStacking])
 * 6. [validate] 면 도메인 관계 불변식 검증([DocumentValidator.validate]) — 복구 읽기는 생략한다
 *
 * 자원 관리: [input] 스트림은 close 하지 않는다.
 */
internal class DnoteV2Reader(private val json: Json, private val imageLodEncoder: ImageLodEncoder) {

    /**
     * @throws InvalidDnoteFormatException mimetype 검증 실패
     * @throws CorruptedContainerException 컨테이너 무결성 손상
     * @throws UnsupportedFormatVersionException Major 가 2 · 3 밖인 경우
     * @throws DeserializationException 도메인 역직렬화 실패(모르는 갈래 포함)
     * @throws com.starpiece.docunote.domain.document.exception.DomainInvariantViolation [validate] 면 관계 불변식 위반
     */
    fun read(input: InputStream, validate: Boolean): OpenedDocument {
        val entries = readAllEntries(input)
        val manifestBytes = entries[DnoteFormat.MANIFEST_ENTRY_NAME]
            ?: throw CorruptedContainerException("manifest.json 항목이 누락되었습니다 (.dnote 컨테이너 손상)")
        val manifest = parseManifest(json, manifestBytes)
        verifyMajor(manifest)
        verifyChecksums(manifest, entries)
        val documentBytes = entries[DnoteFormat.DOCUMENT_ENTRY_NAME]
            ?: throw CorruptedContainerException("document.json 항목이 누락되었습니다 (.dnote 컨테이너 손상)")
        val bodies = SessionBodyStore.inMemory()
        val document = try {
            parseDocument(documentBytes, entries, bodies).normalizedStacking()
        } catch (e: Throwable) {
            bodies.close()
            throw e
        }
        if (validate) {
            try {
                DocumentValidator.validate(document)
            } catch (e: Throwable) {
                bodies.close()
                throw e
            }
        }
        return OpenedDocument(document, bodies)
    }

    private fun verifyMajor(manifest: DnoteManifest) {
        when (manifest.formatVersion.major) {
            V2_MAJOR -> Unit
            V3_MAJOR -> throw CorruptedContainerException(
                ".dnote 3.0 컨테이너의 중앙 디렉터리를 읽지 못했습니다 (.dnote 컨테이너 손상)"
            )
            else -> throw UnsupportedFormatVersionException(
                requiredMajor = DnoteFormat.CURRENT_FORMAT_VERSION.major,
                actualVersion = manifest.formatVersion,
            )
        }
    }

    /**
     * 모든 ZIP 항목을 메모리 맵으로 읽고, mimetype 항목 검증을 함께 한다.
     *
     * import 게이트는 [com.starpiece.docunote.data.serializer.dnote.FormatDetector.detectByMagic] 로 따로 검증한다 — 두 산식은
     * ZIP 로컬 헤더 값 일치 검사 유무에서 다르다(detectByMagic 만 수행).
     */
    private fun readAllEntries(input: InputStream): Map<String, ByteArray> {
        val entries = LinkedHashMap<String, ByteArray>()

        // 빈 파일/짧은 파일 사전 검사 (4 bytes 미만 EMPTY_FILE 임계는 FormatDetector 와 동일).
        val buffered: InputStream = if (input.markSupported()) input else BufferedInputStream(input, EMPTY_FILE_PROBE_BUFFER)
        buffered.mark(EMPTY_FILE_PROBE_BUFFER)
        val probe = ByteArray(ZIP_HEADER_SIZE)
        val readCount = buffered.read(probe)
        if (readCount < ZIP_HEADER_SIZE) {
            throw InvalidDnoteFormatException(InvalidDnoteFormatException.Reason.EMPTY_FILE)
        }
        buffered.reset()

        val zipIn = ZipInputStream(NoCloseInputStream(buffered))
        try {
            var firstEntry = true
            while (true) {
                val entry: ZipEntry = try {
                    zipIn.nextEntry ?: break
                } catch (e: ZipException) {
                    throw CorruptedContainerException(".dnote 컨테이너의 ZIP 엔트리를 읽지 못했습니다", e)
                } catch (e: EOFException) {
                    throw CorruptedContainerException(".dnote 컨테이너가 잘려 있습니다 (EOF)", e)
                }

                val bytes = try {
                    zipIn.readBytes()
                } catch (e: ZipException) {
                    throw CorruptedContainerException(".dnote 엔트리 데이터(${entry.name}) 를 읽지 못했습니다", e)
                } catch (e: EOFException) {
                    throw CorruptedContainerException(".dnote 엔트리(${entry.name}) 가 잘려 있습니다 (EOF)", e)
                }

                // 첫 entry 는 mimetype 이어야 하며, 내용도 정확히 일치해야 함
                if (firstEntry) {
                    if (entry.name != DnoteFormat.MIMETYPE_ENTRY_NAME) {
                        throw InvalidDnoteFormatException(InvalidDnoteFormatException.Reason.MISSING_MIMETYPE_ENTRY)
                    }
                    val content = bytes.toString(Charsets.UTF_8).trimEnd('\n', '\r')
                    if (content != DnoteFormat.MIME_TYPE) {
                        throw InvalidDnoteFormatException(InvalidDnoteFormatException.Reason.MIMETYPE_CONTENT_MISMATCH)
                    }
                    firstEntry = false
                }

                entries[entry.name] = bytes
                zipIn.closeEntry()
            }

            // entry 가 0개인 경우 (빈 ZIP 또는 비-ZIP 입력)
            if (firstEntry) {
                throw InvalidDnoteFormatException(InvalidDnoteFormatException.Reason.MISSING_MIMETYPE_ENTRY)
            }
            return entries
        } finally {
            try {
                zipIn.close()
            } catch (_: Throwable) {
                // 자원 해제 도중 예외는 본 단계 결과에 영향 없음
            }
        }
    }

    private fun verifyChecksums(manifest: DnoteManifest, entries: Map<String, ByteArray>) {
        for (part in manifest.parts) {
            val bytes = entries[part.name]
            if (bytes == null) {
                if (part.required) {
                    throw CorruptedContainerException("필수 항목이 누락되었습니다: ${part.name} (.dnote 컨테이너 손상)")
                }
                // 선택적 part 누락은 허용 (Loose). 이미지 참조의 media 항목 존재는 document.json 해석이 검사한다.
                continue
            }
            val digest = MessageDigest.getInstance(SHA_256_ALGORITHM)
            digest.update(bytes)
            val actual = "${DnoteFormat.CHECKSUM_ALGORITHM_PREFIX}${digest.digest().toLowerHex()}"
            if (actual != part.checksum) {
                throw CorruptedContainerException("체크섬 불일치: ${part.name} (expected=${part.checksum}, actual=$actual)")
            }
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun parseDocument(bytes: ByteArray, entries: Map<String, ByteArray>, pinning: BodyPinning): Document {
        // 읽기 Json 은 이 컨테이너의 항목 맵을 쥐므로 호출의 지역 값으로만 둔다.
        val readJson = DnoteDocumentSerializer.documentReadJson(json, entries, BodyKeys.interner(), pinning, imageLodEncoder)
        return try {
            readJson.decodeFromStream<Document>(ByteArrayInputStream(bytes))
        } catch (e: kotlinx.serialization.SerializationException) {
            throw DeserializationException("document.json 역직렬화에 실패했습니다 (.dnote 컨테이너 손상 또는 미지원 요소)", e)
        }
    }

    companion object {
        private const val V2_MAJOR = 2
        private const val V3_MAJOR = 3
        private const val SHA_256_ALGORITHM = "SHA-256"
        private const val ZIP_HEADER_SIZE = 4
        private const val EMPTY_FILE_PROBE_BUFFER = 8

        /**
         * manifest.json 바이트 → [DnoteManifest]. 해석 · 검증 실패는 모두 [CorruptedContainerException].
         */
        @OptIn(ExperimentalSerializationApi::class)
        fun parseManifest(json: Json, bytes: ByteArray): DnoteManifest = try {
            json.decodeFromStream<DnoteManifest>(ByteArrayInputStream(bytes))
        } catch (e: kotlinx.serialization.SerializationException) {
            throw CorruptedContainerException("manifest.json 파싱에 실패했습니다 (.dnote 컨테이너 손상)", e)
        } catch (e: IllegalArgumentException) {
            // DnoteManifest.init require (format != "dnote") 또는 DnoteFormatVersion.parse 형식 오류
            throw CorruptedContainerException("manifest.json 검증에 실패했습니다: ${e.message}", e)
        }
    }
}
