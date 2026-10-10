package com.starpiece.docunote.data.serializer.dnote.v3

import com.starpiece.docunote.data.document.session.ContainerIndex
import com.starpiece.docunote.data.document.session.ContainerSession
import com.starpiece.docunote.data.document.session.SessionBodyStore
import com.starpiece.docunote.data.serializer.OpenMode
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.data.serializer.dnote.DnoteManifest
import com.starpiece.docunote.data.serializer.dnote.FormatDetector
import com.starpiece.docunote.domain.document.body.BodyKeys
import com.starpiece.docunote.domain.document.body.StrokeLod
import com.starpiece.docunote.domain.document.body.bodyKeys
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.normalizedStacking
import com.starpiece.docunote.domain.document.repository.OpenedDocument
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.exception.CorruptedContainerException
import com.starpiece.docunote.domain.exception.DeserializationException
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipFile

/**
 * `.dnote` 3.0 reader — 중앙 디렉터리 임의 접근으로 구조 · LOD 만 읽고, 원본은 세션 본문 저장소가 필요할 때 항목 단위로 읽는다.
 *
 * 단계:
 * 1. 첫 항목 `mimetype` 검증([FormatDetector.detectByMagic] — 로컬 헤더)
 * 2. manifest 의 필수 part 가 중앙 디렉터리에 있는지
 * 3. 페이지 LOD 항목(`pages/…/lod`)을 모두 읽어(SHA-256 검증) 획 원본 키 이름 → LOD 표 — 같은 키가 둘이면 손상
 * 4. `document.json`(SHA-256 검증) 역직렬화 — 획은 파일의 원본 키 이름을 한 키로 모으고(두 획이 같은 이름이면 손상) 3 의 LOD 를,
 *    이미지는 media 항목 존재를 확인하고 이미지 LOD 항목(검증)을 붙인다
 * 4′. 겹침 층 관용 정규화
 * 5. [validate] 면 관계 불변식 검증 — 복구 읽기는 생략한다
 * 6. 구조에서 만든 색인으로 세션을 열고, 문서의 모든 원본 키를 컨테이너 출처로 등록한 저장소를 돌려준다 — 본문 항목은 읽지 않는다
 *
 * 실패하면 연 `ZipFile` 을 닫고 던진다.
 */
internal class DnoteV3Reader(private val json: Json) {

    /**
     * @param zip [file] 을 연 핸들 — 성공하면 돌려준 저장소의 세션이 소유하고, 실패하면 이 함수가 닫는다.
     * @param manifest [zip] 에서 읽은 manifest.
     */
    fun read(file: File, zip: ZipFile, manifest: DnoteManifest, mode: OpenMode, validate: Boolean): OpenedDocument {
        try {
            FileInputStream(file).use { FormatDetector.detectByMagic(it) }
            for (part in manifest.parts) {
                if (part.required && zip.getEntry(part.name) == null) {
                    throw CorruptedContainerException("필수 항목이 누락되었습니다: ${part.name} (.dnote 컨테이너 손상)")
                }
            }
            val checksums = manifest.parts.associate { it.name to it.checksum }
            val verified = VerifiedReader(zip, checksums)

            val strokeLods = HashMap<String, StrokeLod>()
            for (part in manifest.parts) {
                if (!DnoteV3Entries.isPageLod(part.name)) continue
                val bytes = verified.read(part.name)
                for (ref in RecordEntryCodec.decode(StrokeLodCodec.MAGIC, bytes, part.name)) {
                    val lod = StrokeLodCodec.decodePayload(bytes, ref.payloadOffset, ref.payloadLength, part.name)
                    if (strokeLods.put(ref.keyRaw, lod) != null) {
                        throw CorruptedContainerException("같은 획 키의 LOD 레코드가 둘입니다 (key=${ref.keyRaw})")
                    }
                }
            }

            val reader = OverlayWireV3Serializer.Reader(
                keys = BodyKeys.interner(),
                strokeLods = strokeLods,
                hasMedia = { zip.getEntry(it) != null },
                readImageLod = { verified.read(DnoteV3Entries.imageLod(it)) },
            )
            val document = parseDocument(verified.read(DnoteFormat.DOCUMENT_ENTRY_NAME), reader).normalizedStacking()
            if (validate) DocumentValidator.validate(document)

            val session = ContainerSession(file, zip, ContainerIndex.of(document, checksums))
            val bodies = SessionBodyStore.forContainer(session, document.bodyKeys(), retainLoaded = mode == OpenMode.EDIT)
            return OpenedDocument(document, bodies)
        } catch (e: Throwable) {
            zip.close()
            throw e
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun parseDocument(bytes: ByteArray, reader: OverlayWireV3Serializer.Reader): Document {
        val readJson = DnoteDocumentSerializer.composeDocumentJson(json, OverlayWireV3Serializer.forRead(reader))
        return try {
            readJson.decodeFromStream<Document>(ByteArrayInputStream(bytes))
        } catch (e: kotlinx.serialization.SerializationException) {
            throw DeserializationException("document.json 역직렬화에 실패했습니다 (.dnote 컨테이너 손상 또는 미지원 요소)", e)
        }
    }

    /** manifest 체크섬으로 검증하며 읽는 항목 읽기 — 세션을 열기 전 구조 · LOD 항목용. */
    private class VerifiedReader(private val zip: ZipFile, private val checksums: Map<String, String>) {
        fun read(name: String): ByteArray {
            val expected = checksums[name]
                ?: throw CorruptedContainerException("manifest 에 체크섬이 없는 항목입니다 (entry=$name)")
            val entry = zip.getEntry(name) ?: throw CorruptedContainerException("항목이 누락되었습니다 (entry=$name)")
            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            val actual = ContainerSession.sha256(bytes)
            if (actual != expected) {
                throw CorruptedContainerException("체크섬 불일치: $name (expected=$expected, actual=$actual)")
            }
            return bytes
        }
    }
}
