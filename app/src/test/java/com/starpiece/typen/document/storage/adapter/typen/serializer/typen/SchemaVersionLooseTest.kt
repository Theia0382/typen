package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.TypenFormatVersion
import com.starpiece.typen.document.UnsupportedFormatVersionException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import com.starpiece.typen.document.storage.adapter.typen.testing.deserializeDocument
import com.starpiece.typen.document.storage.adapter.typen.testing.serialize
import com.starpiece.typen.document.storage.adapter.typen.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest

/**
 * [TypenDocumentSerializer] schemaVersion / formatVersion **loose 검증** 테스트
 *
 *
 * # 검증 정책 (Loose — Major 로 reader 선택)
 *
 * typen Spec §8.2 · 참고: §8.3 의 호환성 정책을 봉인합니다. 앱(CURRENT 4.1)은 manifest 의 Major 로 reader 를 고른다:
 *
 * - file v1.x (major = 1) → [UnsupportedFormatVersionException]
 * - file v2.x (major = 2, minor 무관) → 2.x reader 로 정상 로드
 * - file v3.x · v4.x (major = 3 · 4, minor 무관) → 3.x 판 reader 로 정상 로드 (컨테이너 구조가 같다)
 * - file v5.x (major = 5) → [UnsupportedFormatVersionException]
 *
 * 검증의 단일 진실 공급원은 `manifest.formatVersion` 입니다. `document.json` 의
 * `schemaVersion` 필드 (informational) 는 별도 검증을 수행하지 않으며
 * `ignoreUnknownKeys = true` 로 자동 흡수됩니다 — 본 정책은 별도 [ForwardCompatTest]
 * 에서 봉인.
 *
 * # 검증 매트릭스 (Acceptance Criteria 매핑)
 *
 * | Test | file (formatVersion) | Expected |
 * |------|----------------------|----------|
 * | major=1 거부 | "1.0" | [UnsupportedFormatVersionException] |
 * | major=1 minor 차이 거부 | "1.99" | [UnsupportedFormatVersionException] |
 * | major=2 loose | "2.0" | 정상 로드 (2.x reader) |
 * | major=2 minor=99 loose | "2.99" | 정상 로드 (2.x reader) |
 * | major=3 loose | "3.0" | 정상 로드 (3.x 판 reader) |
 * | major=3 minor=7 loose | "3.7" | 정상 로드 (3.x 판 reader) |
 * | major=4 loose | "4.0" | 정상 로드 (3.x 판 reader) |
 * | major=5 거부 | "5.0" | [UnsupportedFormatVersionException] |
 *
 * # 테스트 정책
 *
 * production [TypenDocumentSerializer] 가 valid .typen(현행 4.1 — 획 · 이미지 없는 빈 문서라 구조가 2.x 와 같다)를 직렬화한 뒤,
 * manifest.json 의 `formatVersion` 필드만 rewrite 한 ZIP 을 deserialize 시도하여
 * 정책을 검증합니다 (다른 entry 와 체크섬은 변경하지 않음).
 *
 * @see TypenDocumentSerializer
 * @see TypenFormatVersion
 * @see UnsupportedFormatVersionException
 */
class SchemaVersionLooseTest : BaseTest() {

 private val serializer = testTypenSerializer()

 /** manifest.json rewrite 용 Json (정렬 무관, encodeDefaults 보존). */
 private val rebuildJson = Json {
 prettyPrint = false
 encodeDefaults = true
 }

 // ============================================================
 // 헬퍼: ZIP entry 추출 / 재구성 / formatVersion rewrite
 // ============================================================

 private data class EntryRaw(
 val name: String,
 val method: Int,
 val content: ByteArray,
 )

 private fun buildSampleTypen(): ByteArray {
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

 /**
 * 정상 .typen 의 manifest.formatVersion 만 [versionString] 으로 교체합니다.
 * 다른 필드 / parts / 체크섬 은 그대로 유지 (V*Test 패턴 일치).
 */
 private fun rewriteFormatVersion(
 originalZipBytes: ByteArray,
 versionString: String,
 ): ByteArray {
 val entries = readAllRawEntries(originalZipBytes).map { raw ->
 if (raw.name == TypenFormat.MANIFEST_ENTRY_NAME) {
 val original = rebuildJson.parseToJsonElement(
 raw.content.toString(Charsets.UTF_8),
 ).jsonObject
 val transformed: JsonObject = buildJsonObject {
 original.entries.forEach { (k, v) ->
 if (k == "formatVersion") put("formatVersion", JsonPrimitive(versionString))
 else put(k, v)
 }
 }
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

 // ============================================================
 // major = 1 거부
 // ============================================================

 @Test
 fun `v1_0 파일 (major=1) 로드 시 UnsupportedFormatVersionException`() {
 // Given: 정상 .typen 의 formatVersion 만 1.0 으로 rewrite
 val original = buildSampleTypen()
 val tampered = rewriteFormatVersion(original, "1.0")

 // When
 val ex = runCatching {
 serializer.deserializeDocument(ByteArrayInputStream(tampered))
 }.exceptionOrNull()

 // Then — Major 불일치 (reader = 2, file = 1) → 거부
 assertThat(ex).isInstanceOf(UnsupportedFormatVersionException::class.java)
 val versionEx = ex as UnsupportedFormatVersionException
 assertThat(versionEx.requiredMajor).isEqualTo(TypenFormatVersion.CURRENT.major)
 assertThat(versionEx.actualVersion).isEqualTo(TypenFormatVersion(1, 0))
 }

 @Test
 fun `v1_99 파일 (major=1, minor=99) 로드 시 UnsupportedFormatVersionException`() {
 // Given: file minor 가 매우 커도 major 가 다르면 거부 (Loose policy 의 strict 면)
 val original = buildSampleTypen()
 val tampered = rewriteFormatVersion(original, "1.99")

 // When
 val ex = runCatching {
 serializer.deserializeDocument(ByteArrayInputStream(tampered))
 }.exceptionOrNull()

 // Then
 assertThat(ex).isInstanceOf(UnsupportedFormatVersionException::class.java)
 val versionEx = ex as UnsupportedFormatVersionException
 assertThat(versionEx.actualVersion).isEqualTo(TypenFormatVersion(1, 99))
 }

 // ============================================================
 // 같은 major loose 통과 (v2.x 영역 안)
 // ============================================================

 @Test
 fun `v2_0 파일 (major=2, minor=0) 로드 시 정상 (loose)`() {
 // Given: 같은 major 안에서 minor 가 작아도 정상 로드
 val original = buildSampleTypen()
 val tampered = rewriteFormatVersion(original, "2.0")

 // When
 val restored = serializer.deserializeDocument(ByteArrayInputStream(tampered))

 // Then — loose: 같은 major → 정상 로드
 assertThat(restored.pages).hasSize(1)
 }

 @Test
 fun `v2_99 파일 (major=2, minor=99) 로드 시 정상 (loose)`() {
 // Given: 같은 major 안에서 minor 가 매우 커도 정상 로드 (forward compat)
 val original = buildSampleTypen()
 val tampered = rewriteFormatVersion(original, "2.99")

 // When
 val restored = serializer.deserializeDocument(ByteArrayInputStream(tampered))

 // Then — loose: 같은 major → 정상 로드 (Acceptance Criteria #2)
 assertThat(restored.pages).hasSize(1)
 }

 // ============================================================
 // major = 3 · 4 loose (3.x 판 reader) · major = 5 거부
 // ============================================================

 @Test
 fun `v3_0 파일 (major=3) 은 정상 로드`() {
 val tampered = rewriteFormatVersion(buildSampleTypen(), "3.0")

 val document = serializer.deserializeDocument(ByteArrayInputStream(tampered))

 assertThat(document.pages).isNotEmpty()
 }

 @Test
 fun `v3_7 파일 (major=3, minor=7) 은 정상 로드 (loose)`() {
 val tampered = rewriteFormatVersion(buildSampleTypen(), "3.7")

 val document = serializer.deserializeDocument(ByteArrayInputStream(tampered))

 assertThat(document.pages).isNotEmpty()
 }

 @Test
 fun `v4_0 파일 (major=4) 은 정상 로드`() {
 // 4.0 은 3.0 과 컨테이너 구조가 같아 같은 판 reader 가 읽는다(ImageCrop 평행사변형 — 형식 Spec §8.3 시맨틱 변경 major).
 val tampered = rewriteFormatVersion(buildSampleTypen(), "4.0")

 val document = serializer.deserializeDocument(ByteArrayInputStream(tampered))

 assertThat(document.pages).isNotEmpty()
 }

 @Test
 fun `v4_3 파일 (major=4, minor=3) 은 정상 로드 (loose)`() {
 val tampered = rewriteFormatVersion(buildSampleTypen(), "4.3")

 val document = serializer.deserializeDocument(ByteArrayInputStream(tampered))

 assertThat(document.pages).isNotEmpty()
 }

 @Test
 fun `v5_0 파일 (major=5) 로드 시 UnsupportedFormatVersionException`() {
 val tampered = rewriteFormatVersion(buildSampleTypen(), "5.0")

 val ex = runCatching {
 serializer.deserializeDocument(ByteArrayInputStream(tampered))
 }.exceptionOrNull()

 assertThat(ex).isInstanceOf(UnsupportedFormatVersionException::class.java)
 val versionEx = ex as UnsupportedFormatVersionException
 assertThat(versionEx.requiredMajor).isEqualTo(TypenFormatVersion.CURRENT.major)
 assertThat(versionEx.actualVersion).isEqualTo(TypenFormatVersion(5, 0))
 }

 // ============================================================
 // 현재 reader version 안정성 검증 (회귀 가드)
 // ============================================================

 @Test
 fun `TypenFormatVersion_CURRENT 가 v4_1 임을 확인 (회귀 가드)`() {
 // 매트릭스는 앱이 Major 2 · 3 · 4 를 읽는 것을 전제로 설계됨 — minor 변동은 매트릭스 영향 없음.
 assertThat(TypenFormatVersion.CURRENT).isEqualTo(TypenFormatVersion(4, 1))
 }
}
