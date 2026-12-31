package com.starpiece.typen.core.storage.serializer.typen

import com.starpiece.typen.core.document.body.BodyKeyInterner
import com.starpiece.typen.core.document.body.BodyOrigins
import com.starpiece.typen.core.document.body.BodyPinning
import com.starpiece.typen.core.document.body.ImageLodEncoder
import com.starpiece.typen.core.document.exception.CorruptedContainerException
import com.starpiece.typen.core.document.exception.DeserializationException
import com.starpiece.typen.core.document.exception.InvalidTypenFormatException
import com.starpiece.typen.core.document.exception.SerializationException
import com.starpiece.typen.core.document.exception.UnsupportedFormatVersionException
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.PageElement
import com.starpiece.typen.core.document.repository.OpenedDocument
import com.starpiece.typen.core.storage.serializer.DocumentSerializer
import com.starpiece.typen.core.storage.serializer.OpenMode
import com.starpiece.typen.core.storage.serializer.typen.v2.TypenV2Reader
import com.starpiece.typen.core.storage.serializer.typen.v3.TypenV3Reader
import com.starpiece.typen.core.storage.serializer.typen.v3.TypenV3Writer
import com.starpiece.typen.platform.logging.api.Logger
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.ClassDiscriminatorMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.contextual
import kotlinx.serialization.modules.plus
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.OutputStream
import java.util.zip.ZipFile
import com.starpiece.typen.core.document.body.StrokeLodFactory
import com.starpiece.typen.core.document.validation.DocumentValidator

/**
 * `.typen` 직렬화기 — 쓰기는 현행 형식([TypenFormat.CURRENT_FORMAT_VERSION]), 읽기는 manifest 의 Major 로 2.x · 3.x 판 reader 를 고르는 파사드.
 *
 * - 쓰기([serialize]): [TypenV3Writer] — 구조 `document.json` · 페이지별 획 본문 · LOD 항목 · 이미지 원본 · 이미지 LOD 항목.
 *   manifest 의 표시명은 `Document.metadata.displayName` 의 직렬화 사본이다(SSoT — 형식 Spec §5.6 — 호출처는 쓰기 전에
 *   metadata 를 갱신한다. metadata · 표시명이 없으면 빈 문자열)
 * - 읽기([open] · [openForRecovery]): 중앙 디렉터리로 manifest 를 읽어 Major 가 [TypenV3Reader.MAJORS](3 · 4) 이면 [TypenV3Reader](구조 · LOD 만 읽고 원본은
 *   세션이 지연 읽기), Major 2 면 [TypenV2Reader](전체 읽기 · 모든 원본 고정), 그 밖이면 [UnsupportedFormatVersionException].
 *   중앙 디렉터리 · manifest 를 읽을 수 없는 파일(비-ZIP · 잘린 파일 · manifest 누락)은 2.x 순차 reader 로 넘겨 그 reader 의
 *   분류(빈 파일 · mimetype 누락 · 컨테이너 손상)를 그대로 받는다 — 그 reader 는 순차로 읽은 manifest 의 Major 를 같은 규칙으로
 *   다시 본다(Major 가 [TypenV3Reader.MAJORS] 면 중앙 디렉터리가 손상된 3.x 판 = 손상)
 *
 * 관계 불변식 검증([com.starpiece.typen.core.document.validation.DocumentValidator])은 표준 읽기([open])가 reader 의 마지막
 * 단계로 하고, 복구 읽기([openForRecovery])는 생략한다 — 위반은 [com.starpiece.typen.core.document.exception.DomainInvariantViolation]
 * 그대로 나간다(재포장하지 않는다 — Editor 로드 실패 진단의 전제).
 *
 * forward compat: sealed `Page` · overlay 갈래의 모르는 discriminator 는 [DeserializationException] 으로 거부한다(조용히 버리지 않는다).
 *
 * 자원 관리: [serialize] 는 받은 스트림을 닫지 않는다. [open] 이 돌려준 문서는 3.x 판(Major 3 · 4)이면 파일 핸들을 쥔다 — 받은 쪽이 닫는다.
 *
 * @param appVersion manifest 에 적는, 이 파일을 쓴 앱의 판. 기본값을 두지 않는다 — 넘기는 것을 잊으면 컴파일되지 않는다
 * @param logger 원본 출처 집계 · 컨테이너 세션 닫힘 로그를 남기는 로깅 포트 — writer · reader 와 그들이 여는 세션에 넘긴다
 * @param strokeLods 획 LOD 를 만들고(2.x 읽기) 되살리는(3.x 읽기) 자리 — reader 에 넘긴다
 * @param validator 표준 읽기의 마지막 단계에서 관계 불변식을 검사하는 검사기 — reader 에 넘긴다
 * @see DocumentSerializer
 * @see TypenFormat
 * @see TypenManifest
 */
class TypenDocumentSerializer(
 private val imageLodEncoder: ImageLodEncoder,
 appVersion: String,
 private val json: Json = createDefaultJson(),
 logger: Logger,
 strokeLods: StrokeLodFactory = StrokeLodFactory.create(),
 validator: DocumentValidator = DocumentValidator.create(),
) : DocumentSerializer {

 private val codecs = ContainerCodecs()
 private val formatDetector: FormatDetector = DefaultFormatDetector()
 private val writer = TypenV3Writer(json, appVersion, codecs, logger)
 private val v2Reader = TypenV2Reader(json, imageLodEncoder, logger, strokeLods, validator, codecs, formatDetector)
 private val v3Reader = TypenV3Reader(json, logger, strokeLods, validator, codecs, formatDetector)

 /**
 * [document] 를 `.typen` 현행 형식으로 [output] 에 쓴다.
 *
 * @throws SerializationException kotlinx 직렬화 실패 · 같은 원본 키의 획 둘 · 같은 이미지 이름에 다른 원본 · LOD
 * @throws com.starpiece.typen.core.document.body.BodyUnavailableException 원본을 얻을 수 없는 획 · 이미지
 * @throws IOException 스트림 쓰기 실패
 */
 override fun serialize(document: Document, origins: BodyOrigins, output: OutputStream) {
 writer.write(document, origins, output)
 }

 /**
 * [file] 을 표준 읽기로 연다 — 관계 불변식 검증 포함.
 *
 * @throws InvalidTypenFormatException mimetype 검증 실패 · 빈 파일
 * @throws CorruptedContainerException 컨테이너 무결성 손상
 * @throws UnsupportedFormatVersionException Major 가 2 · [TypenV3Reader.MAJORS] 밖
 * @throws DeserializationException 도메인 역직렬화 실패(모르는 갈래 포함)
 * @throws com.starpiece.typen.core.document.exception.DomainInvariantViolation 관계 불변식 위반
 * @throws IOException 파일 읽기 실패
 */
 override fun open(file: File, mode: OpenMode): OpenedDocument = openCommon(file, mode, validate = true)

 /**
 * 복구 전용 읽기 — [open] 과 같되 관계 불변식 검증만 생략한다(체크섬 · 형식 검증은 같다). 복구본은 Editor 에 설치되므로
 * 편집 세션 모드로 연다.
 *
 * 소비자는 `SidecarRecoverySnapshotStore` 1곳으로 격리된다 — 표준 로드 경로에서 부르면
 * 도메인 검증 게이트 우회다(ADR-0044 · storage Spec INV-ST4). 저장 실패 시점의 편집 스냅샷은 진행 중 편집이 만든 일시적 관계
 * 위반을 담을 수 있어, 그 상태를 검증 없이 되살려야 한다. 단일 인스턴스 불변식(모델 init)은 그대로 적용되고, 되살린 문서가
 * 표준 저장 경로로 들어가면 검증이 다시 적용된다.
 */
 fun openForRecovery(file: File, mode: OpenMode = OpenMode.EDIT): OpenedDocument = openCommon(file, mode, validate = false)

 private fun openCommon(file: File, mode: OpenMode, validate: Boolean): OpenedDocument {
 val probe = probeManifest(file)
 if (probe == null) return FileInputStream(file).use { v2Reader.read(it, validate) }
 val (zip, manifest) = probe
 return when (manifest.formatVersion.major) {
 in TypenV3Reader.MAJORS -> v3Reader.read(file, zip, manifest, mode, validate)
 TypenV2Reader.MAJOR -> {
 zip.close()
 FileInputStream(file).use { v2Reader.read(it, validate) }
 }
 else -> {
 zip.close()
 throw UnsupportedFormatVersionException(
 requiredMajor = TypenFormat.CURRENT_FORMAT_VERSION.major,
 actualVersion = manifest.formatVersion,
 )
 }
 }
 }

 /**
 * 중앙 디렉터리로 manifest 를 읽는다 — 파일을 ZIP 으로 열 수 없거나 manifest 가 없거나 해석되지 않으면 `null`(2.x 순차 reader
 * 가 그 파일을 분류한다). 성공하면 열린 [ZipFile] 을 함께 돌려준다 — 받은 쪽이 닫는다.
 */
 private fun probeManifest(file: File): Pair<ZipFile, TypenManifest>? {
 val zip = try {
 ZipFile(file)
 } catch (e: IOException) {
 return null
 }
 try {
 val entry = zip.getEntry(TypenFormat.MANIFEST_ENTRY_NAME)
 ?: return null.also { zip.close() }
 val bytes = zip.getInputStream(entry).use { it.readBytes() }
 return zip to TypenManifest.parse(json, bytes)
 } catch (e: CorruptedContainerException) {
 zip.close()
 return null
 } catch (e: IOException) {
 zip.close()
 return null
 }
 }

 companion object {

 /**
 * 기본 Json 설정.
 *
 * - `prettyPrint = false`: 파일 크기 최적화 (디버깅보다 효율 우선)
 * - `ignoreUnknownKeys = true`: forward compat (필드 추가 시 reader 안전 — §8.2).
 * `document.json` 의 `schemaVersion` (향후 추가 필드) 도 본 옵션으로 자동 흡수됨.
 * - `encodeDefaults = true`: 기본값 명시적 인코딩 (호환성 보장)
 * - `classDiscriminator = "type"`: sealed [com.starpiece.typen.core.document.model.Page]
 * polymorphic 직렬화와 overlay [com.starpiece.typen.core.document.model.PageElement] 갈래([OverlayWireSerializer]
 * — 이 설정 값을 읽는다)의 discriminator 키 명시 (wire format 안정성). kotlinx.serialization 기본값과
 * 동일하나, 자기문서화 + 라이브러리 기본값 변경 대비 명시화
 * - `classDiscriminatorMode = ClassDiscriminatorMode.POLYMORPHIC`: sealed type 만
 * discriminator 추가. 미등록
 * discriminator (예: `"chart"`) 만나면 [kotlinx.serialization.SerializationException]
 * strict-fail (silent drop 차단 — overlay 갈래는 [OverlayWireSerializer] 가 같은 규칙으로 실패한다). kotlinx.serialization 1.7.x 기본값과 동일하나,
 * typen Spec §8.2 에 따라 명시화하여 향후 라이브러리 버전 변경 시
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
 * [base] 에 Page overlay([PageElement])의 contextual serializer [overlay] 를 결선한 Json — 합성 지점 하나.
 *
 * Page 의 `overlays` 는 contextual 값이라, 이 결선이 없는 Json 은 Page 를 encode · decode 하지 못한다. [base] 의
 * 설정은 그대로 둔다 — overlay 직렬화기는 갈래 객체를 이 Json 의 설정(기본값 쓰기 · 모르는 키 무시)으로 쓰고 읽는다.
 */
 internal fun composeDocumentJson(base: Json, overlay: KSerializer<PageElement>): Json = Json(from = base) {
 serializersModule = base.serializersModule + SerializersModule { contextual(PageElement::class, overlay) }
 }

 /**
 * 2.x 컨테이너 하나의 `document.json` 읽기용 Json — 획 · 이미지 원본을 [pinning] 에 고정하고 LOD 를 만든다. 이미지
 * 참조 키의 media 항목이 [entries] 에 없으면 [CorruptedContainerException] 을 던진다.
 *
 * 반환된 Json 은 [entries] 를 쥐므로 읽기 호출의 지역 값으로만 쓴다.
 *
 * @param base 기반 설정.
 * @param entries 그 컨테이너의 ZIP 항목 이름 → 바이트.
 * @param keys 이 읽기의 키 표.
 * @param pinning 읽은 원본을 고정할 저장소.
 * @param imageLodEncoder 이미지 LOD 인코더.
 * @param strokeLods 획 원본의 LOD 를 만드는 자리.
 */
 internal fun documentReadJson(
 base: Json,
 entries: Map<String, ByteArray>,
 keys: BodyKeyInterner,
 pinning: BodyPinning,
 imageLodEncoder: ImageLodEncoder,
 strokeLods: StrokeLodFactory,
 ): Json = composeDocumentJson(base, OverlayWireSerializer.forRead(entries, keys, pinning, imageLodEncoder, strokeLods))

 /** ByteArray → 소문자 hex 문자열 (체크섬 표현용). */
 internal fun ByteArray.toLowerHex(): String =
 joinToString("") { "%02x".format(it) }
 }
}
