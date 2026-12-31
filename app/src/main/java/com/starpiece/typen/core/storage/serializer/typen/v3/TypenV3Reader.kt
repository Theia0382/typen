package com.starpiece.typen.core.storage.serializer.typen.v3

import com.starpiece.typen.core.document.body.StrokeLod
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.repository.OpenedDocument
import com.starpiece.typen.core.document.validation.DocumentValidator
import com.starpiece.typen.core.document.exception.CorruptedContainerException
import com.starpiece.typen.core.document.exception.DeserializationException
import com.starpiece.typen.core.storage.serializer.OpenMode
import com.starpiece.typen.core.storage.serializer.typen.FormatDetector
import com.starpiece.typen.core.storage.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.core.storage.serializer.typen.TypenFormat
import com.starpiece.typen.core.storage.serializer.typen.TypenManifest
import com.starpiece.typen.core.storage.session.ContainerIndex
import com.starpiece.typen.core.storage.session.ContainerSession
import com.starpiece.typen.core.storage.session.SessionBodyStore
import com.starpiece.typen.platform.logging.api.Logger
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipFile
import com.starpiece.typen.core.document.body.BodyKeyInterner
import com.starpiece.typen.core.document.body.StrokeLodFactory
import com.starpiece.typen.core.storage.serializer.typen.ContainerCodecs

/**
 * `.typen` 3.x 판 reader(Major 3 · 4 — 컨테이너 구조가 같다, [MAJORS]) — 중앙 디렉터리 임의 접근으로 구조 · LOD 만 읽고, 원본은 세션 본문 저장소가 필요할 때 항목 단위로 읽는다.
 *
 * 단계:
 * 1. 첫 항목 `mimetype` 검증([FormatDetector.verifyMagic] — 로컬 헤더)
 * 2. manifest 의 필수 part 가 중앙 디렉터리에 있는지
 * 3. 페이지 LOD 항목(`pages/…/lod`)을 모두 읽어(SHA-256 검증 — [ContainerSession.readVerified]) 획 원본 키 이름 → LOD 표 —
 *    같은 키가 둘이면 손상
 * 4. `document.json`(SHA-256 검증) 역직렬화 — 획은 파일의 원본 키 이름을 한 키로 모으고(두 획이 같은 이름이면 손상) 3 의 LOD 를,
 *    이미지는 media 항목 존재를 확인하고 이미지 LOD 항목(검증)을 붙인다
 * 4′. 겹침 층 관용 정규화
 * 5. [validate] 면 관계 불변식 검증 — 복구 읽기는 생략한다
 * 6. 구조에서 만든 색인으로 세션을 열고, 문서의 모든 원본 키를 컨테이너 출처로 등록한 저장소를 돌려준다 — 본문 항목은 읽지 않는다
 *
 * 실패하면 연 `ZipFile` 을 닫고 던진다.
 */
internal class TypenV3Reader(
    private val json: Json,
    private val logger: Logger,
    private val lodFactory: StrokeLodFactory,
    private val validator: DocumentValidator,
    private val codecs: ContainerCodecs,
    private val formatDetector: FormatDetector,
) {

    /**
     * @param zip [file] 을 연 핸들 — 성공하면 돌려준 저장소의 세션이 소유하고, 실패하면 이 함수가 닫는다.
     * @param manifest [zip] 에서 읽은 manifest.
     */
    fun read(file: File, zip: ZipFile, manifest: TypenManifest, mode: OpenMode, validate: Boolean): OpenedDocument {
        try {
            FileInputStream(file).use { formatDetector.verifyMagic(it) }
            for (part in manifest.parts) {
                if (part.required && zip.getEntry(part.name) == null) {
                    throw CorruptedContainerException("필수 항목이 누락되었습니다: ${part.name} (.typen 컨테이너 손상)")
                }
            }
            val checksums = manifest.parts.associate { it.name to it.checksum }
            val verified = { name: String -> ContainerSession.readVerified(zip, checksums, name, codecs.checksum) }

            val strokeLods = HashMap<String, StrokeLod>()
            for (part in manifest.parts) {
                if (!codecs.entries.isPageLod(part.name)) continue
                val bytes = verified(part.name)
                for (ref in codecs.records.decode(StrokeLodCodec.MAGIC, bytes, part.name)) {
                    val lod = codecs.strokeLods.decodePayload(bytes, ref.payloadOffset, ref.payloadLength, part.name, lodFactory)
                    if (strokeLods.put(ref.keyRaw, lod) != null) {
                        throw CorruptedContainerException("같은 획 키의 LOD 레코드가 둘입니다 (key=${ref.keyRaw})")
                    }
                }
            }

            val reader = OverlayWireV3Serializer.Reader(
                keys = BodyKeyInterner.create(),
                strokeLods = strokeLods,
                hasMedia = { zip.getEntry(it) != null },
                readImageLod = { verified(codecs.entries.imageLod(it)) },
            )
            val document = parseDocument(verified(TypenFormat.DOCUMENT_ENTRY_NAME), reader).normalizedStacking()
            if (validate) validator.validate(document)

            val index = ContainerIndex.of(document, checksums, codecs.entries) { ContainerSession.entrySizeIn(zip, it) }
            val session = ContainerSession(file, zip, index, codecs, logger)
            val bodies = SessionBodyStore.forContainer(session, document.bodyKeys(), retainLoaded = mode == OpenMode.EDIT, logger)
            return OpenedDocument(document, bodies)
        } catch (e: Throwable) {
            zip.close()
            throw e
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun parseDocument(bytes: ByteArray, reader: OverlayWireV3Serializer.Reader): Document {
        val readJson = TypenDocumentSerializer.composeDocumentJson(json, OverlayWireV3Serializer.forRead(reader))
        return try {
            readJson.decodeFromStream<Document>(ByteArrayInputStream(bytes))
        } catch (e: kotlinx.serialization.SerializationException) {
            throw DeserializationException("document.json 역직렬화에 실패했습니다 (.typen 컨테이너 손상 또는 미지원 요소)", e)
        }
    }

    companion object {
        /**
         * 이 reader 가 읽는 형식 Major 집합 — 3(페이지 단위 컨테이너) · 4(같은 컨테이너, `ImageCrop` 평행사변형). Major 로 판을
         * 고르는 곳(직렬화기의 판 선택 · 2.x reader 의 판 판정 · Import 검사)은 모두 이 집합을 본다 — 판마다 값을 따로 두면
         * 한 곳을 빠뜨린 분기가 새 Major 를 손상 · 미지원으로 오분류한다.
         */
        val MAJORS: Set<Int> = setOf(3, 4)
    }
}
