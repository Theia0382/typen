package com.starpiece.docunote.data.serializer.dnote

import com.starpiece.docunote.domain.document.version.DnoteFormatVersion
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.FormulaPiece
import com.starpiece.docunote.domain.document.exception.invariantIdOrNull
import com.starpiece.docunote.domain.formula.FormulaDisplay
import com.starpiece.docunote.presentation.util.loadFailureReasonText
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.exception.DeserializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import com.starpiece.docunote.deserializeDocument
import com.starpiece.docunote.deserializeForRecoveryDocument
import com.starpiece.docunote.serialize
import com.starpiece.docunote.TestImageLodEncoder

/**
 * [DnoteDocumentSerializer] forward compatibility 테스트
 *
 *
 * # 검증 정책
 *
 * .dnote spec §8.4 의 세 갈래 정책을 봉인합니다:
 *
 * 1. **ignoreUnknownKeys 흡수** (필드 추가 — backward / forward compat 양방향):
 * `document.json` / `manifest.json` 에 미정의 최상위 필드 (예: 향후 도입될
 * `schemaVersion`, `featureFlag` 등) 가 추가되어도 reader 가 무시하고 정상 로드.
 * [DnoteDocumentSerializer.createDefaultJson] 의 `ignoreUnknownKeys = true` 정책
 * 과 결합.
 *
 * 2. **sealed unknown 자식 strict-fail** (UDQ-5 권장 채택):
 * sealed [com.starpiece.docunote.domain.document.model.Page] (`@SerialName("permanent" / "ephemeral")`)
 * 또는 sealed [com.starpiece.docunote.domain.document.model.PageElement]
 * (`@SerialName("stroke" / "shape" / "image")`) 에 등록되지 않은 discriminator
 * 값 (예: `"chart"`, `"math"`) 만나면 [kotlinx.serialization.SerializationException]
 * strict-fail. [DnoteDocumentSerializer.parseDocument] 의 catch 블록이 이를
 * [DeserializationException] 으로 wrap (P11). 명시 fallback class 는 도입하지 않음
 * — silent drop 위험 차단.
 *
 * 3. **구세대 wire 키 정규화** (.dnote Spec §6.7 — `pageSettings.orientation` 전치+clamp):
 * 타입 단위 serializer 가 컨테이너 경로에서도 동일 정규화하며, writer 는 이 키를
 * 기록하지 않는다.
 *
 * # 검증 매트릭스 (Acceptance Criteria 매핑)
 *
 * | Test | 변형 위치 | Expected |
 * |------|----------|----------|
 * | document.json 미정의 필드 | top-level field 추가 | 정상 로드 (ignoreUnknownKeys) |
 * | document.json schemaVersion 추가 | top-level field 추가 | 정상 로드 (informational) |
 * | manifest.json 미정의 필드 | top-level field 추가 | 정상 로드 (ignoreUnknownKeys) |
 * | unknown Page discriminator | `pages[]` 에 `"chart"` Page | [DeserializationException] |
 * | unknown PageElement discriminator | `overlays[]` 에 `"chart"` element | [DeserializationException] |
 * | 수식 Run (형식 4.1) | 첫 Run 을 U+FFFC + `formula` 키로 | 수식 Run 으로 로드 |
 * | 수식 Run I-R3 위반 | 첫 Run 을 다른 텍스트 + `formula` 키로 | 원인 사슬 I-R3 · "문서 구조 검증" 문면 |
 * | 레거시 Landscape 부모/자식 컨테이너 (deserialize) | `pageSettings.orientation` 키 주입 | 전치+clamp 정규화 로드 |
 * | 레거시 Landscape 컨테이너 (deserializeForRecovery) | 상동 (복구 경로) | 상동 |
 * | 정사각 page 왕복 (AC6-c) | 컨테이너 직렬화 → 역직렬화 | pageSize 원값 그대로 보존 |
 *
 * # 테스트 정책
 *
 * 정상 .dnote 를 직렬화한 뒤 manifest 또는 document.json entry 의 raw bytes 를
 * 변형 (JsonObject 트리 patch + SHA-256 재계산) 한 ZIP 으로 deserialize 시도.
 * SHA-256 재계산이 필요한 경우 (document.json 변형) 는 manifest.parts 의 checksum 도
 * 함께 갱신하여 verifyChecksums 의 통과를 보장 (본 테스트의 관심사는 ZIP 외 영역).
 *
 * @see DnoteDocumentSerializer
 * @see com.starpiece.docunote.domain.document.model.Page
 * @see com.starpiece.docunote.domain.document.model.PageElement
 */
class ForwardCompatTest {

 private val serializer = DnoteDocumentSerializer(TestImageLodEncoder)

 /** rewrite 용 Json (정렬 무관, encodeDefaults 보존). */
 private val rebuildJson = Json {
 prettyPrint = false
 encodeDefaults = true
 }

 // ============================================================
 // 헬퍼: ZIP entry 추출 / 재구성 / manifest patch / document.json 교체 + 체크섬 갱신
 // ============================================================

 private data class EntryRaw(
 val name: String,
 val method: Int,
 val content: ByteArray,
 )

 private fun buildSampleDnote(): ByteArray {
 val out = ByteArrayOutputStream()
 serializer.serialize(Document.createEmpty(), out)
 return out.toByteArray()
 }

 private fun readAllRawEntries(zipBytes: ByteArray): List<EntryRaw> {
 val out = mutableListOf<EntryRaw>()
 ZipInputStream(ByteArrayInputStream(zipBytes)).use { zin ->
 var e = zin.nextEntry
 while (e != null) {
 out += EntryRaw(e.name, e.method, zin.readBytes())
 zin.closeEntry()
 e = zin.nextEntry
 }
 }
 return out
 }

 private fun rebuildZip(entries: List<EntryRaw>): ByteArray {
 val baos = ByteArrayOutputStream()
 ZipOutputStream(baos).use { zout ->
 entries.forEach { raw ->
 val entry = ZipEntry(raw.name).apply {
 method = raw.method
 if (raw.method == ZipEntry.STORED) {
 size = raw.content.size.toLong()
 compressedSize = raw.content.size.toLong()
 crc = CRC32().apply { update(raw.content) }.value
 }
 }
 zout.putNextEntry(entry)
 zout.write(raw.content)
 zout.closeEntry()
 }
 zout.finish()
 }
 return baos.toByteArray()
 }

 private fun ByteArray.sha256Hex(): String =
 MessageDigest.getInstance("SHA-256").digest(this)
 .joinToString("") { "%02x".format(it) }

 /** manifest.json 만 [transform] 으로 변형 (다른 entry 는 그대로). */
 private fun rewriteManifest(
 originalZipBytes: ByteArray,
 transform: (JsonObject) -> JsonObject,
 ): ByteArray {
 val entries = readAllRawEntries(originalZipBytes).map { raw ->
 if (raw.name == DnoteFormat.MANIFEST_ENTRY_NAME) {
 val original = rebuildJson.parseToJsonElement(
 raw.content.toString(Charsets.UTF_8),
 ).jsonObject
 val transformed = transform(original)
 raw.copy(
 content = rebuildJson.encodeToString(JsonObject.serializer(), transformed)
 .toByteArray(Charsets.UTF_8),
 )
 } else {
 raw
 }
 }
 return rebuildZip(entries)
 }

 /**
 * `document.json` 을 [newDocumentBytes] 로 교체하고 manifest.parts 의 document.json
 * checksum 을 재계산합니다 (verifyChecksums 통과를 위해).
 */
 private fun replaceDocumentEntryAndRefreshChecksum(
 originalZipBytes: ByteArray,
 newDocumentBytes: ByteArray,
 ): ByteArray {
 // 1) document.json 교체
 val replaced = readAllRawEntries(originalZipBytes).map { raw ->
 if (raw.name == DnoteFormat.DOCUMENT_ENTRY_NAME) {
 raw.copy(content = newDocumentBytes)
 } else {
 raw
 }
 }
 val replacedZip = rebuildZip(replaced)

 // 2) manifest.parts 의 document.json checksum 갱신
 val newChecksum =
 "${DnoteFormat.CHECKSUM_ALGORITHM_PREFIX}${newDocumentBytes.sha256Hex()}"
 return rewriteManifest(replacedZip) { manifest ->
 val updatedParts = buildJsonArray {
 manifest["parts"]?.jsonArray?.forEach { partElement ->
 val part = partElement.jsonObject
 if (part["name"]?.toString()?.trim('"') == DnoteFormat.DOCUMENT_ENTRY_NAME) {
 add(
 buildJsonObject {
 part.entries.forEach { (k, v) ->
 if (k == "checksum") put("checksum", JsonPrimitive(newChecksum))
 else put(k, v)
 }
 },
 )
 } else {
 add(part)
 }
 }
 }
 buildJsonObject {
 manifest.entries.forEach { (k, v) ->
 if (k == "parts") put("parts", updatedParts)
 else put(k, v)
 }
 }
 }
 }

 /** 정상 .dnote 의 document.json 을 [transform] 으로 변형 + checksum 갱신. */
 private fun rewriteDocumentJson(
 originalZipBytes: ByteArray,
 transform: (JsonObject) -> JsonObject,
 ): ByteArray {
 val originalEntries = readAllRawEntries(originalZipBytes)
 val originalDocBytes = originalEntries
 .first { it.name == DnoteFormat.DOCUMENT_ENTRY_NAME }
 .content
 val originalDocJson = rebuildJson.parseToJsonElement(
 originalDocBytes.toString(Charsets.UTF_8),
 ).jsonObject
 val transformedDocJson = transform(originalDocJson)
 val transformedDocBytes = rebuildJson
 .encodeToString(JsonObject.serializer(), transformedDocJson)
 .toByteArray(Charsets.UTF_8)
 return replaceDocumentEntryAndRefreshChecksum(originalZipBytes, transformedDocBytes)
 }

 // ============================================================
 // ignoreUnknownKeys — document.json 에 미정의 최상위 필드
 // ============================================================

 @Test
 fun `document_json 에 미정의 최상위 필드를 추가해도 ignoreUnknownKeys 로 정상 로드`() {
 // Given: 정상 .dnote 의 document.json 에 미정의 필드 2 종 추가
 val original = buildSampleDnote()
 val tampered = rewriteDocumentJson(original) { doc ->
 buildJsonObject {
 doc.entries.forEach { (k, v) -> put(k, v) }
 put("futureField", JsonPrimitive("future-value"))
 put("anotherUnknown", JsonPrimitive(42))
 }
 }

 // When
 val restored = serializer.deserializeDocument(ByteArrayInputStream(tampered))

 // Then: 알 수 없는 필드 무시, 정상 로드
 assertThat(restored.pages).hasSize(1)
 }

 @Test
 fun `document_json 에 schemaVersion 필드를 추가해도 ignoreUnknownKeys 로 정상 로드 (informational)`() {
 // Given: spec §8.3 — schemaVersion 은 informational, 검증은 manifest.formatVersion 만.
 // 값 "2.1" 은 임의 (informational 무시 정책 검증 — 다른 minor 값이라도 동일).
 val original = buildSampleDnote()
 val tampered = rewriteDocumentJson(original) { doc ->
 buildJsonObject {
 doc.entries.forEach { (k, v) -> put(k, v) }
 put("schemaVersion", JsonPrimitive("2.1"))
 }
 }

 // When
 val restored = serializer.deserializeDocument(ByteArrayInputStream(tampered))

 // Then: schemaVersion 자체는 검증 대상 아님 — 정상 로드
 assertThat(restored.pages).hasSize(1)
 }

 @Test
 fun `manifest_json 에 미정의 최상위 필드를 추가해도 ignoreUnknownKeys 로 정상 로드`() {
 // Given: manifest 에 미정의 필드 추가
 val original = buildSampleDnote()
 val tampered = rewriteManifest(original) { manifest ->
 buildJsonObject {
 manifest.entries.forEach { (k, v) -> put(k, v) }
 put("featureFlag", JsonPrimitive("experimental"))
 put("future_int", JsonPrimitive(2026))
 }
 }

 // When
 val restored = serializer.deserializeDocument(ByteArrayInputStream(tampered))

 // Then: 정상 로드
 assertThat(restored.pages).hasSize(1)
 }

 // ============================================================
 // sealed unknown 자식 — strict-fail (UDQ-5)
 // ============================================================

 @Test
 fun `pages 에 등록되지 않은 Page discriminator (chart) 가 있으면 DeserializationException strict-fail`() {
 // Given: pages[] 에 미등록 sealed 자식 (`"type": "chart"`) 추가
 val original = buildSampleDnote()
 val tampered = rewriteDocumentJson(original) { doc ->
 val originalPages = doc["pages"]!!.jsonArray
 val unknownPage = buildJsonObject {
 put("type", JsonPrimitive("chart"))
 put("id", JsonPrimitive("00000000-0000-0000-0000-000000000099"))
 put("title", JsonPrimitive("Future chart page"))
 }
 val newPages = buildJsonArray {
 originalPages.forEach { add(it) }
 add(unknownPage)
 }
 buildJsonObject {
 doc.entries.forEach { (k, v) ->
 if (k == "pages") put("pages", newPages)
 else put(k, v)
 }
 }
 }

 // When
 val ex = runCatching {
 serializer.deserializeDocument(ByteArrayInputStream(tampered))
 }.exceptionOrNull()

 // Then: kotlinx.serialization 의 strict-fail (등록되지 않은 discriminator) →
 // parseDocument 가 DeserializationException 으로 wrap (P11)
 assertThat(ex).isInstanceOf(DeserializationException::class.java)
 }

 @Test
 fun `overlays 에 등록되지 않은 PageElement discriminator (chart) 가 있으면 DeserializationException strict-fail`() {
 // Given: 첫 PermanentPage 의 overlays[] 에 미등록 sealed 자식 (`"type": "chart"`) 추가
 val original = buildSampleDnote()
 val tampered = rewriteDocumentJson(original) { doc ->
 val originalPages = doc["pages"]!!.jsonArray
 // 첫 page (PermanentPage) 만 patch
 val firstPage = originalPages[0].jsonObject
 val originalOverlays = firstPage["overlays"]?.jsonArray
 val unknownElement = buildJsonObject {
 put("type", JsonPrimitive("chart"))
 put("id", JsonPrimitive("00000000-0000-0000-0000-0000000000aa"))
 put(
 "bounds",
 buildJsonObject {
 put("x", JsonPrimitive(0))
 put("y", JsonPrimitive(0))
 put("width", JsonPrimitive(100))
 put("height", JsonPrimitive(100))
 },
 )
 put("zOrder", JsonPrimitive(0))
 }
 val newOverlays = buildJsonArray {
 originalOverlays?.forEach { add(it) }
 add(unknownElement)
 }
 val newFirstPage = buildJsonObject {
 firstPage.entries.forEach { (k, v) ->
 if (k == "overlays") put("overlays", newOverlays)
 else put(k, v)
 }
 }
 val newPages = buildJsonArray {
 originalPages.forEachIndexed { idx, p ->
 if (idx == 0) add(newFirstPage) else add(p)
 }
 }
 buildJsonObject {
 doc.entries.forEach { (k, v) ->
 if (k == "pages") put("pages", newPages)
 else put(k, v)
 }
 }
 }

 // When
 val ex = runCatching {
 serializer.deserializeDocument(ByteArrayInputStream(tampered))
 }.exceptionOrNull()

 // Then: 미등록 PageElement discriminator → strict-fail
 assertThat(ex).isInstanceOf(DeserializationException::class.java)
 }

 // ============================================================
 // 수식 Run (형식 4.1 — Run 의 선택 키 formula) — 컨테이너 읽기와 I-R3
 // ============================================================

 /** 첫 PermanentPage 첫 문단의 첫 Run 에 [text] 와 결과 없는 수식 조각 `x` 를 단다. */
 private fun withFormulaOnFirstRun(original: ByteArray, text: String): ByteArray =
 rewriteDocumentJson(original) { doc ->
 val pages = doc["pages"]!!.jsonArray
 val page = pages[0].jsonObject
 val flow = page["flow"]!!.jsonObject
 val paragraphs = flow["paragraphs"]!!.jsonArray
 val paragraph = paragraphs[0].jsonObject
 val runs = paragraph["runs"]!!.jsonArray
 val formula = rebuildJson.parseToJsonElement("""{"source":"x","display":"INLINE","layout":null}""")
 val run = JsonObject(runs[0].jsonObject + mapOf("text" to JsonPrimitive(text), "formula" to formula))
 val newParagraph = JsonObject(paragraph + ("runs" to JsonArray(listOf(run) + runs.drop(1))))
 val newFlow = JsonObject(flow + ("paragraphs" to JsonArray(listOf(newParagraph) + paragraphs.drop(1))))
 val newPage = JsonObject(page + ("flow" to newFlow))
 JsonObject(doc + ("pages" to JsonArray(listOf(newPage) + pages.drop(1))))
 }

 @Test
 fun `formula 키를 단 U+FFFC Run 은 컨테이너에서 수식 Run 으로 읽힌다 (대조)`() {
 val tampered = withFormulaOnFirstRun(buildSampleDnote(), "\uFFFC")

 val restored = serializer.deserializeDocument(ByteArrayInputStream(tampered))

 val run = (restored.pages.first() as PermanentPage).flow.paragraphs.first().runs.single()
 assertThat(run.formula).isEqualTo(FormulaPiece("x", FormulaDisplay.INLINE, null))
 }

 @Test
 fun `formula 키를 단 Run 의 텍스트가 U+FFFC 1 자가 아니면 I-R3 위반으로 문서 구조 검증 실패다`() {
 val tampered = withFormulaOnFirstRun(buildSampleDnote(), "ab")

 val ex = runCatching {
 serializer.deserializeDocument(ByteArrayInputStream(tampered))
 }.exceptionOrNull()

 // 문서 저장소는 역직렬화 실패를 DeserializationException 으로 감싸 내보낸다 — 사유 문면은 그 원인 사슬로 정해진다
 assertThat(ex).isNotNull()
 assertThat(ex!!.invariantIdOrNull).isEqualTo("I-R3")
 val surfaced = ex as? DeserializationException ?: DeserializationException("Failed to deserialize document", ex)
 assertThat(loadFailureReasonText(surfaced)).isEqualTo("문서 구조 검증에 실패했습니다")
 }

 // ============================================================
 // 회귀 가드 — 정상 .dnote 가 본 테스트 인프라로도 정상 로드 (sanity)
 // ============================================================

 @Test
 fun `정상 dnote 는 본 테스트 helper 변형 없이 정상 round-trip (sanity)`() {
 val original = buildSampleDnote()
 val restored = serializer.deserializeDocument(ByteArrayInputStream(original))
 assertThat(restored.pages).hasSize(1)
 assertThat(restored.pages.first()).isInstanceOf(PermanentPage::class.java)
 }

 // ============================================================
 // T11 — 컨테이너(부모 PermanentPage + 자식 EphemeralPage) 레거시 Landscape 3단 왕복
 // ============================================================
 //
 // wire 2.6 이하의 `orientation` 키는 [PageSettings] 타입 serializer(fromWire) 가 흡수한다.
 // T5~T8(PageSettingsSerializerTest)은 PageSettings 단위 문자열만 보므로, 부모/자식이
 // 같은 pageSettings 를 공유해야 하는 컨테이너 경로(I-EP2)에서 키가 새는 회귀는 잡지
 // 못한다 — 본 절이 그 경로를 ZIP 컨테이너 단위로 봉인한다.

 private val wideA4 = PageSize(widthEmu = 10_692_000L, heightEmu = 7_560_000L)

 /** 단순 Paragraph 생성 — RunId 1 + 명시 text. invariant I-PA2 자연 만족. */
 private fun paragraphOf(paraId: String, text: String): Paragraph =
 Paragraph(
 id = ParagraphId(paraId),
 format = ParagraphFormat(),
 runs = listOf(
 Run(
 id = RunId("run-$paraId"),
 text = text,
 format = TextFormat()
 )
 )
 )

 /**
 * 부모 PermanentPage 1 + 자식 EphemeralPage 1 문서 — 두 page 가 같은 [pageSettings] 를
 * 공유한다(I-EP2). 자식 flowRange 가 부모의 유일 paragraph 를 전부 cover(I-PP3).
 */
 private fun buildParentChildDocument(pageSettings: PageSettings): Document {
 val perm = PermanentPage(
 id = PageId("perm-t11"),
 pageSettings = pageSettings,
 overlays = emptyList(),
 flow = TextFlow(paragraphs = listOf(paragraphOf("para-t11", "Hello"))),
 ephemeralPageIds = listOf(PageId("eph-t11"))
 )
 val eph = EphemeralPage(
 id = PageId("eph-t11"),
 pageSettings = pageSettings,
 overlays = emptyList(),
 flowRange = FlowRange(
 startParaIndex = 0,
 startCharInPara = 0,
 endParaIndex = 1,
 endCharInPara = 0
 )
 )
 return Document(id = DocumentId("doc-t11"), pages = listOf(perm, eph), metadata = null)
 }

 /** document.json 의 모든 page 의 pageSettings 에 레거시 `"orientation":"Landscape"` 키를 삽입. */
 private fun insertLegacyLandscapeOrientation(zipBytes: ByteArray): ByteArray =
 rewriteDocumentJson(zipBytes) { doc ->
 val originalPages = doc["pages"]!!.jsonArray
 val newPages = buildJsonArray {
 originalPages.forEach { pageElement ->
 val page = pageElement.jsonObject
 val pageSettings = page["pageSettings"]!!.jsonObject
 val newPageSettings = buildJsonObject {
 pageSettings.entries.forEach { (k, v) -> put(k, v) }
 put("orientation", JsonPrimitive("Landscape"))
 }
 add(
 buildJsonObject {
 page.entries.forEach { (k, v) ->
 if (k == "pageSettings") put("pageSettings", newPageSettings) else put(k, v)
 }
 },
 )
 }
 }
 buildJsonObject {
 doc.entries.forEach { (k, v) ->
 if (k == "pages") put("pages", newPages) else put(k, v)
 }
 }
 }

 /** manifest.formatVersion 을 [version] 문자열로 강제 재기록 (다른 필드는 그대로). */
 private fun forceManifestFormatVersion(zipBytes: ByteArray, version: String): ByteArray =
 rewriteManifest(zipBytes) { manifest ->
 buildJsonObject {
 manifest.entries.forEach { (k, v) ->
 if (k == "formatVersion") put("formatVersion", JsonPrimitive(version)) else put(k, v)
 }
 }
 }

 private fun documentJsonText(zipBytes: ByteArray): String =
 readAllRawEntries(zipBytes)
 .first { it.name == DnoteFormat.DOCUMENT_ENTRY_NAME }
 .content.toString(Charsets.UTF_8)

 private fun manifestFormatVersion(zipBytes: ByteArray): String {
 val manifestText = readAllRawEntries(zipBytes)
 .first { it.name == DnoteFormat.MANIFEST_ENTRY_NAME }
 .content.toString(Charsets.UTF_8)
 return rebuildJson.parseToJsonElement(manifestText)
 .jsonObject["formatVersion"]!!
 .toString()
 .trim('"')
 }

 @Test
 fun `부모_자식 컨테이너가 레거시 Landscape 를 정규화하고 재직렬화 시 orientation 키가 소멸한다 (deserialize)`() {
 // ⑴ legacy 2.6 컨테이너 구성 — 두 page 의 pageSettings 에 orientation Landscape 삽입
 val baseline = buildParentChildDocument(PageSettings.DEFAULT)
 val baselineZip = ByteArrayOutputStream().also { serializer.serialize(baseline, it) }.toByteArray()
 val legacyZip = forceManifestFormatVersion(
 insertLegacyLandscapeOrientation(baselineZip),
 version = "2.6",
 )
 assertThat(manifestFormatVersion(legacyZip)).isEqualTo("2.6")

 // ⑵ deserialize — 두 page 모두 전치된 실효 치수로 정규화 + DocumentValidator(I-EP2 포함) 통과
 val firstLoad = serializer.deserializeDocument(ByteArrayInputStream(legacyZip))
 val firstPerm = firstLoad.pages[0] as PermanentPage
 val firstEph = firstLoad.pages[1] as EphemeralPage
 assertThat(firstPerm.pageSettings.pageSize).isEqualTo(wideA4)
 assertThat(firstEph.pageSettings.pageSize).isEqualTo(wideA4)
 assertThat(firstPerm.pageSettings).isEqualTo(firstEph.pageSettings) // I-EP2
 assertThat(firstPerm.pageSettings.margins).isEqualTo(PageMargins.DEFAULT_40MM)

 // ⑶ 재직렬화 — orientation 키 소멸 + pageSize 는 wide 로 영속 + manifest 는 현재 버전(CURRENT)
 val resavedZip = ByteArrayOutputStream().also { serializer.serialize(firstLoad, it) }.toByteArray()
 assertThat(documentJsonText(resavedZip)).doesNotContain("orientation")
 assertThat(manifestFormatVersion(resavedZip)).isEqualTo(DnoteFormatVersion.CURRENT.toString())

 val secondLoad = serializer.deserializeDocument(ByteArrayInputStream(resavedZip))
 val secondPerm = secondLoad.pages[0] as PermanentPage
 val secondEph = secondLoad.pages[1] as EphemeralPage
 assertThat(secondPerm.pageSettings.pageSize).isEqualTo(wideA4)
 assertThat(secondEph.pageSettings.pageSize).isEqualTo(wideA4)
 assertThat(secondPerm.pageSettings.margins).isEqualTo(PageMargins.DEFAULT_40MM)
 }

 @Test
 fun `부모_자식 컨테이너가 레거시 Landscape 를 정규화하고 재직렬화 시 orientation 키가 소멸한다 (deserializeForRecovery)`() {
 val baseline = buildParentChildDocument(PageSettings.DEFAULT)
 val baselineZip = ByteArrayOutputStream().also { serializer.serialize(baseline, it) }.toByteArray()
 val legacyZip = forceManifestFormatVersion(
 insertLegacyLandscapeOrientation(baselineZip),
 version = "2.6",
 )
 assertThat(manifestFormatVersion(legacyZip)).isEqualTo("2.6")

 // ⑵ deserializeForRecovery — DocumentValidator 자동 호출은 생략되나, PageSettings
 // 정규화(fromWire) 는 두 경로가 같은 판 분기 · reader 를 지나므로 동일하게 적용된다.
 val firstLoad = serializer.deserializeForRecoveryDocument(ByteArrayInputStream(legacyZip))
 val firstPerm = firstLoad.pages[0] as PermanentPage
 val firstEph = firstLoad.pages[1] as EphemeralPage
 assertThat(firstPerm.pageSettings.pageSize).isEqualTo(wideA4)
 assertThat(firstEph.pageSettings.pageSize).isEqualTo(wideA4)
 assertThat(firstPerm.pageSettings.margins).isEqualTo(PageMargins.DEFAULT_40MM)
 DocumentValidator.validate(firstLoad) // 값 자체는 관계 invariant 를 만족함을 확인 (예외 없음)

 // ⑶ 재직렬화 → 재역직렬화(같은 경로) — orientation 키 소멸 + 값 동일
 val resavedZip = ByteArrayOutputStream().also { serializer.serialize(firstLoad, it) }.toByteArray()
 assertThat(documentJsonText(resavedZip)).doesNotContain("orientation")
 assertThat(manifestFormatVersion(resavedZip)).isEqualTo(DnoteFormatVersion.CURRENT.toString())

 val secondLoad = serializer.deserializeForRecoveryDocument(ByteArrayInputStream(resavedZip))
 val secondPerm = secondLoad.pages[0] as PermanentPage
 val secondEph = secondLoad.pages[1] as EphemeralPage
 assertThat(secondPerm.pageSettings.margins).isEqualTo(PageMargins.DEFAULT_40MM)
 assertThat(secondPerm.pageSettings.pageSize).isEqualTo(wideA4)
 assertThat(secondEph.pageSettings.pageSize).isEqualTo(wideA4)
 }

 // ============================================================
 // T38 — 정사각(CUSTOM) page 컨테이너 왕복
 // ============================================================

 @Test
 fun `정사각 page 문서는 serialize deserialize 후 동일하고 orientation 키가 없다`() {
 val squarePageSize = PageSize(widthEmu = 7_200_000L, heightEmu = 7_200_000L)
 val squareSettings = PageSettings(pageSize = squarePageSize, margins = PageMargins.DEFAULT_40MM)
 val perm = PermanentPage(
 id = PageId("perm-t38"),
 pageSettings = squareSettings,
 overlays = emptyList(),
 flow = TextFlow(paragraphs = listOf(paragraphOf("para-t38", "Square"))),
 ephemeralPageIds = emptyList()
 )
 val original = Document(id = DocumentId("doc-t38"), pages = listOf(perm), metadata = null)

 val zipBytes = ByteArrayOutputStream().also { serializer.serialize(original, it) }.toByteArray()
 assertThat(documentJsonText(zipBytes)).doesNotContain("orientation")

 // deserialize 가 예외 없이 반환 == DocumentValidator 통과 (단일 page 라 I-EP2 등 관계
 // invariant 는 자명하지만, 관계 invariant 검증 게이트 자체를 정상 통과함을 확인한다).
 val restored = serializer.deserializeDocument(ByteArrayInputStream(zipBytes))
 val restoredPerm = restored.pages.single() as PermanentPage
 assertThat(restoredPerm.pageSettings.pageSize).isEqualTo(squarePageSize)
 assertThat(restoredPerm.pageSettings.margins).isEqualTo(PageMargins.DEFAULT_40MM)
 assertThat(restoredPerm.pageSettings.pageSize.isWide).isFalse()
 }

 // ============================================================
 // T20(a)(b) — 범위 밖 치수·본문 20mm 미만 page 의 컨테이너 왕복 무보정 로드
 // ============================================================

 /**
  * UI 입력 범위([100mm, 1,500mm])·본문 20mm 보장은 UI 발행 경계의 것일 뿐 로드 경로를
  * 강제하지 않는다 — 컨테이너(직렬화 → 역직렬화) 전 구간을 실제로 통과시켜 실치수·실여백
  * 그대로 열림을 봉인한다.
  *
  * (a) 30mm x 30mm(1,080,000 EMU 사방) + 사방 216,000 EMU — 본문 648,000(18mm) 은 본문
  * 하한(20mm) 에 못 미치지만 I-P2(strict less, 합 432,000 < 1,080,000) 는 만족해 예외 없이
  * 로드돼야 한다.
  *
  * (b) 150,000,000 EMU 사방 정사각 — UI 상한(54,000,000 EMU)을 크게 넘지만 로드는 무보정이다.
  */
 @Test
 fun `범위 밖 치수와 본문 20mm 미만 page 는 컨테이너 왕복에서 무보정으로 실치수 그대로 로드된다`() {
 val belowFloorSize = PageSize(widthEmu = 1_080_000L, heightEmu = 1_080_000L)
 val belowFloorMargins = PageMargins(left = 216_000L, top = 216_000L, right = 216_000L, bottom = 216_000L)
 val belowFloorPage = PermanentPage(
 id = PageId("perm-t20a"),
 pageSettings = PageSettings(pageSize = belowFloorSize, margins = belowFloorMargins),
 overlays = emptyList(),
 flow = TextFlow(paragraphs = listOf(paragraphOf("para-t20a", "BelowFloor"))),
 ephemeralPageIds = emptyList()
 )
 val belowFloorDoc = Document(id = DocumentId("doc-t20a"), pages = listOf(belowFloorPage), metadata = null)
 val belowFloorZip = ByteArrayOutputStream().also { serializer.serialize(belowFloorDoc, it) }.toByteArray()
 val belowFloorRestored =
 serializer.deserializeDocument(ByteArrayInputStream(belowFloorZip)).pages.single() as PermanentPage

 assertWithMessage(
 "본문 20mm 미만(18mm) page 의 pageSize 가 컨테이너 왕복에서 원값 그대로 보존되지 " +
 "않았다 — 실제=${belowFloorRestored.pageSettings.pageSize}"
 )
 .that(belowFloorRestored.pageSettings.pageSize)
 .isEqualTo(belowFloorSize)
 assertWithMessage(
 "본문 20mm 미만(18mm) page 의 margins 가 컨테이너 왕복에서 원값 그대로 보존되지 " +
 "않았다 — 실제=${belowFloorRestored.pageSettings.margins}"
 )
 .that(belowFloorRestored.pageSettings.margins)
 .isEqualTo(belowFloorMargins)

 val outOfRangeSize = PageSize(widthEmu = 150_000_000L, heightEmu = 150_000_000L)
 val outOfRangePage = PermanentPage(
 id = PageId("perm-t20b"),
 pageSettings = PageSettings(pageSize = outOfRangeSize, margins = PageMargins.DEFAULT_40MM),
 overlays = emptyList(),
 flow = TextFlow(paragraphs = listOf(paragraphOf("para-t20b", "OutOfRange"))),
 ephemeralPageIds = emptyList()
 )
 val outOfRangeDoc = Document(id = DocumentId("doc-t20b"), pages = listOf(outOfRangePage), metadata = null)
 val outOfRangeZip = ByteArrayOutputStream().also { serializer.serialize(outOfRangeDoc, it) }.toByteArray()
 val outOfRangeRestored =
 serializer.deserializeDocument(ByteArrayInputStream(outOfRangeZip)).pages.single() as PermanentPage

 assertWithMessage(
 "UI 상한(54,000,000)을 넘는 page 의 pageSize(150,000,000 사방)가 컨테이너 왕복에서 " +
 "원값 그대로 보존되지 않았다 — 실제=${outOfRangeRestored.pageSettings.pageSize}"
 )
 .that(outOfRangeRestored.pageSettings.pageSize)
 .isEqualTo(outOfRangeSize)
 assertThat(outOfRangeRestored.pageSettings.margins).isEqualTo(PageMargins.DEFAULT_40MM)
 }
}
