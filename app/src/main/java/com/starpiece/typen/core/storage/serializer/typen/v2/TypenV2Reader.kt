package com.starpiece.typen.core.storage.serializer.typen.v2

import com.starpiece.typen.core.document.body.BodyPinning
import com.starpiece.typen.core.document.body.ImageLodEncoder
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.repository.OpenedDocument
import com.starpiece.typen.core.document.validation.DocumentValidator
import com.starpiece.typen.core.document.exception.CorruptedContainerException
import com.starpiece.typen.core.document.exception.DeserializationException
import com.starpiece.typen.core.document.exception.InvalidTypenFormatException
import com.starpiece.typen.core.document.exception.UnsupportedFormatVersionException
import com.starpiece.typen.core.storage.serializer.typen.FormatDetector
import com.starpiece.typen.core.storage.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.core.storage.serializer.typen.TypenFormat
import com.starpiece.typen.core.storage.serializer.typen.TypenManifest
import com.starpiece.typen.core.storage.serializer.typen.io.NoCloseInputStream
import com.starpiece.typen.core.storage.serializer.typen.v3.TypenV3Reader
import com.starpiece.typen.core.storage.session.SessionBodyStore
import com.starpiece.typen.platform.logging.api.Logger
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import com.starpiece.typen.core.document.body.BodyKeyInterner
import com.starpiece.typen.core.document.body.StrokeLodFactory
import com.starpiece.typen.core.storage.serializer.typen.ContainerCodecs

/**
 * `.typen` wire 2.x reader — 전체 읽기 경로.
 *
 * 2.x 는 모든 획 점을 `document.json` 하나에 담아 한 페이지의 원본만 읽을 수 없으므로, 모든 항목을 순차로 읽어 체크섬을 검사하고
 * 모든 원본을 컨테이너 없는 저장소([SessionBodyStore.inMemory])에 고정한다. 그 문서는 다음 저장에서 현행 형식으로 쓰인다.
 *
 * 단계:
 * 1. 모든 ZIP 항목 메모리 맵 보관 + 첫 항목 `mimetype` 검증(이름 + 내용)
 * 2. manifest.json 파싱
 * 3. Major 2 확인 — 이 reader 는 2.x 만 읽는다(Loose: minor 는 무관). 판 분기는 파사드([TypenDocumentSerializer.open])가
 *    중앙 디렉터리의 manifest 로 하고, 이 확인은 중앙 디렉터리를 읽지 못해 이 경로로 넘어온 파일의 판을 순차로 읽은
 *    manifest 로 다시 본다 — Major 가 [TypenV3Reader.MAJORS](3 · 4) 면 중앙 디렉터리가 손상된 3.x 판 파일이다
 * 4. manifest.parts 체크섬 검증(필수 part 존재 + SHA-256 일치)
 * 5. document.json 역직렬화 — overlay 는 2.x 직렬화기([TypenDocumentSerializer.documentReadJson])가 획 · 이미지 원본을 저장소에
 *    고정하고 LOD 를 만든다(이미지 참조 키의 media 항목이 없으면 [CorruptedContainerException])
 * 5′. 겹침 층 관용 정규화([Document.normalizedStacking])
 * 6. [validate] 면 도메인 관계 불변식 검증([validator]) — 복구 읽기는 생략한다
 *
 * 자원 관리: [input] 스트림은 close 하지 않는다.
 */
internal class TypenV2Reader(
    private val json: Json,
    private val imageLodEncoder: ImageLodEncoder,
    private val logger: Logger,
    private val strokeLods: StrokeLodFactory,
    private val validator: DocumentValidator,
    private val codecs: ContainerCodecs,
    private val formatDetector: FormatDetector,
) {

    /**
     * @throws InvalidTypenFormatException mimetype 검증 실패
     * @throws CorruptedContainerException 컨테이너 무결성 손상
     * @throws UnsupportedFormatVersionException Major 가 2 · [TypenV3Reader.MAJORS] 밖인 경우
     * @throws DeserializationException 도메인 역직렬화 실패(모르는 갈래 포함)
     * @throws com.starpiece.typen.core.document.exception.DomainInvariantViolation [validate] 면 관계 불변식 위반
     */
    fun read(input: InputStream, validate: Boolean): OpenedDocument {
        val entries = readAllEntries(input)
        val manifestBytes = entries[TypenFormat.MANIFEST_ENTRY_NAME]
            ?: throw CorruptedContainerException("manifest.json 항목이 누락되었습니다 (.typen 컨테이너 손상)")
        val manifest = TypenManifest.parse(json, manifestBytes)
        verifyMajor(manifest)
        verifyChecksums(manifest, entries)
        val documentBytes = entries[TypenFormat.DOCUMENT_ENTRY_NAME]
            ?: throw CorruptedContainerException("document.json 항목이 누락되었습니다 (.typen 컨테이너 손상)")
        val bodies = SessionBodyStore.inMemory(codecs, logger)
        val document = try {
            parseDocument(documentBytes, entries, bodies).normalizedStacking()
        } catch (e: Throwable) {
            bodies.close()
            throw e
        }
        if (validate) {
            try {
                validator.validate(document)
            } catch (e: Throwable) {
                bodies.close()
                throw e
            }
        }
        return OpenedDocument(document, bodies)
    }

    private fun verifyMajor(manifest: TypenManifest) {
        when (manifest.formatVersion.major) {
            MAJOR -> Unit
            in TypenV3Reader.MAJORS -> throw CorruptedContainerException(
                ".typen ${manifest.formatVersion} 컨테이너의 중앙 디렉터리를 읽지 못했습니다 (.typen 컨테이너 손상)"
            )
            else -> throw UnsupportedFormatVersionException(
                requiredMajor = TypenFormat.CURRENT_FORMAT_VERSION.major,
                actualVersion = manifest.formatVersion,
            )
        }
    }

    /**
     * 모든 ZIP 항목을 메모리 맵으로 읽고, mimetype 항목 검증을 함께 한다.
     *
     * 첫 항목은 [FormatDetector.verifyFirstEntry] 로 판정한다 — 이름을 내용보다 먼저 보고, 내용은 판정에 필요한 만큼만 읽어
     * 크거나 이름이 틀린 첫 항목을 끝까지 읽기 전에 거부한다. 로컬 헤더 서명 값 검사는 [FormatDetector.verifyMagic] 만 한다.
     */
    private fun readAllEntries(input: InputStream): Map<String, ByteArray> {
        val entries = LinkedHashMap<String, ByteArray>()

        // 빈 파일/짧은 파일 사전 검사 (4 bytes 미만 EMPTY_FILE 임계는 FormatDetector 와 동일).
        val buffered: InputStream = if (input.markSupported()) input else BufferedInputStream(input, EMPTY_FILE_PROBE_BUFFER)
        buffered.mark(EMPTY_FILE_PROBE_BUFFER)
        val probe = ByteArray(ZIP_HEADER_SIZE)
        val readCount = buffered.read(probe)
        if (readCount < ZIP_HEADER_SIZE) {
            throw InvalidTypenFormatException(InvalidTypenFormatException.Reason.EMPTY_FILE)
        }
        buffered.reset()

        val zipIn = ZipInputStream(NoCloseInputStream(buffered))
        try {
            var firstEntry = true
            while (true) {
                val entry: ZipEntry = try {
                    zipIn.nextEntry ?: break
                } catch (e: ZipException) {
                    throw CorruptedContainerException(".typen 컨테이너의 ZIP 엔트리를 읽지 못했습니다", e)
                } catch (e: EOFException) {
                    throw CorruptedContainerException(".typen 컨테이너가 잘려 있습니다 (EOF)", e)
                }

                // 첫 entry 는 mimetype 이어야 하며, 내용도 정확히 일치해야 함 — 이름부터 보고 내용은 짧게만 읽는다
                val bytes = try {
                    if (firstEntry) formatDetector.verifyFirstEntry(entry, zipIn) else zipIn.readBytes()
                } catch (e: ZipException) {
                    throw CorruptedContainerException(".typen 엔트리 데이터(${entry.name}) 를 읽지 못했습니다", e)
                } catch (e: EOFException) {
                    throw CorruptedContainerException(".typen 엔트리(${entry.name}) 가 잘려 있습니다 (EOF)", e)
                }
                firstEntry = false

                entries[entry.name] = bytes
                zipIn.closeEntry()
            }

            // entry 가 0개인 경우 (빈 ZIP 또는 비-ZIP 입력)
            if (firstEntry) {
                throw InvalidTypenFormatException(InvalidTypenFormatException.Reason.MISSING_MIMETYPE_ENTRY)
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

    private fun verifyChecksums(manifest: TypenManifest, entries: Map<String, ByteArray>) {
        for (part in manifest.parts) {
            val bytes = entries[part.name]
            if (bytes == null) {
                if (part.required) {
                    throw CorruptedContainerException("필수 항목이 누락되었습니다: ${part.name} (.typen 컨테이너 손상)")
                }
                // 선택적 part 누락은 허용 (Loose). 이미지 참조의 media 항목 존재는 document.json 해석이 검사한다.
                continue
            }
            val actual = codecs.checksum.of(bytes)
            if (actual != part.checksum) {
                throw CorruptedContainerException("체크섬 불일치: ${part.name} (expected=${part.checksum}, actual=$actual)")
            }
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun parseDocument(bytes: ByteArray, entries: Map<String, ByteArray>, pinning: BodyPinning): Document {
        // 읽기 Json 은 이 컨테이너의 항목 맵을 쥐므로 호출의 지역 값으로만 둔다.
        val readJson = TypenDocumentSerializer.documentReadJson(json, entries, BodyKeyInterner.create(), pinning, imageLodEncoder, strokeLods)
        return try {
            readJson.decodeFromStream<Document>(ByteArrayInputStream(bytes))
        } catch (e: kotlinx.serialization.SerializationException) {
            throw DeserializationException("document.json 역직렬화에 실패했습니다 (.typen 컨테이너 손상 또는 미지원 요소)", e)
        }
    }

    companion object {
        /** 이 reader 가 읽는 형식 Major. */
        const val MAJOR = 2
        private const val ZIP_HEADER_SIZE = 4
        private const val EMPTY_FILE_PROBE_BUFFER = 8
    }
}
