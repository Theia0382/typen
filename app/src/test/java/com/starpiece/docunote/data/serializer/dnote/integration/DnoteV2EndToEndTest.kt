package com.starpiece.docunote.data.serializer.dnote.integration

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.DocumentMetadata
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * v2 .dnote end-to-end 통합 테스트
 * (DOCUNOTE-151 Stage 8 — Acceptance Criteria #1 / #5).
 *
 * # 본 테스트의 위치 (Stage 7 폐기 통합 테스트의 v2 등가물)
 *
 * Stage 7 에서 v1 통합 테스트 16 파일이 폐기되었습니다 (DnoteEndToEndTest /
 * DnoteLargeDocumentTest / DnoteAtomicWriteIntegrationTest 등). 본 Stage 8 은 그 중
 * v0.x 시점에 *필수* 인 통합 시나리오만 v2 등가로 신규 작성합니다 (YAGNI 적용 —
 * Performance / Large doc 은 후속 이슈 영역).
 *
 * # 검증 매트릭스
 *
 * | 시나리오 | 검증 | AC |
 * |---------|------|----|
 * | 정상 Document 생성 → save → load 모델 동등 | ZIP 외피 + DocumentValidator + 모델 보존 | #1 |
 * | manifest.json 무결성 (parts 정의) | parts 에 document.json 항목 존재 + required=true | #1 |
 * | SHA-256 누적 일치 (writer ↔ reader) | manifest.parts.checksum = 실 SHA-256 (atomic write integrity) | #5 |
 * | 동일 Document 여러 번 serialize 시 일관성 | document.json 의 SHA-256 일치 (deterministic encode) | #5 |
 *
 * # 비검증 영역 (다른 영역)
 *
 * - sealed Page / PageElement wire format — Stage 2 영역
 * - Identifier inline — Stage 2 영역
 * - DocumentMetadata Instant — Stage 3 영역
 * - displayName SSoT — Stage 4 + Stage 8 의 [com.starpiece.docunote.data.serializer.dnote.DnoteV2DisplayNameSyncTest] 영역
 * - schemaVersion Loose / forward compat / DocumentValidator 자동 호출 — Stage 6 영역
 * - 4 round-trip 시나리오 (createEmpty / Ephemeral / overlays / 다중 PermanentPage) — Stage 8 의 [com.starpiece.docunote.data.serializer.dnote.DnoteV2RoundtripTest] 영역
 * - Performance / Large doc / Atomic Write 외부 file system — 후속 이슈 (Stage 7 폐기 영역)
 *
 * # 정책
 *
 * 본 테스트는 ByteArrayOutputStream / ByteArrayInputStream 만 사용하며 실 파일 시스템에
 * 접근하지 않습니다 (atomic write 자체는 Repository Layer 의 책임 — 본 단위는 직렬화기
 * 의 SHA-256 누적 일관성만 봉인). 대용량 / 성능 / 외부 file system 시나리오는 후속
 * 이슈 영역.
 *
 * @see DnoteDocumentSerializer
 * @see DnoteFormat
 */
class DnoteV2EndToEndTest {

    private val serializer = DnoteDocumentSerializer()
    private val parserJson: Json = DnoteDocumentSerializer.createDefaultJson()

    // ============================================================
    // 헬퍼: ZIP entry 추출 / SHA-256 계산
    // ============================================================

    /**
     * ZIP byte 에서 모든 entry 의 (name → bytes) 를 추출합니다.
     */
    private fun readAllEntries(zipBytes: ByteArray): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zin ->
            var entry = zin.nextEntry
            while (entry != null) {
                out[entry.name] = zin.readBytes()
                zin.closeEntry()
                entry = zin.nextEntry
            }
        }
        return out
    }

    private fun ByteArray.sha256Hex(): String =
        MessageDigest.getInstance("SHA-256").digest(this)
            .joinToString("") { "%02x".format(it) }

    /**
     * 의미 있는 v2 Document 생성 — PermanentPage 1 + 2 paragraph + DocumentMetadata.
     */
    private fun createMeaningfulDocument(displayName: String = "EndToEnd Test"): Document {
        val perm = PermanentPage(
            id = PageId("page-e2e-1"),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(
                    Paragraph(
                        id = ParagraphId("para-e2e-1"),
                        format = ParagraphFormat(),
                        runs = listOf(
                            Run(
                                id = RunId("run-e2e-1"),
                                text = "Hello, Docunote v2",
                                format = TextFormat()
                            )
                        )
                    ),
                    Paragraph(
                        id = ParagraphId("para-e2e-2"),
                        format = ParagraphFormat(),
                        runs = listOf(
                            Run(
                                id = RunId("run-e2e-2"),
                                text = "Second paragraph",
                                format = TextFormat()
                            )
                        )
                    )
                )
            ),
            ephemeralPageIds = emptyList()
        )
        return Document(
            id = DocumentId("doc-e2e-1"),
            pages = listOf(perm),
            metadata = DocumentMetadata(displayName = displayName)
        )
    }

    // ============================================================
    // E2E #1 — 정상 Document 생성 → save → load 모델 동등
    // ============================================================

    @Test
    fun `정상 Document 가 save - load 후 모델 동등하다 (E2E)`() {
        // Given: PermanentPage 1 + 2 paragraph + DocumentMetadata
        val original = createMeaningfulDocument(displayName = "E2E Doc")

        // When: serialize → ZIP byte → deserialize
        val out = ByteArrayOutputStream()
        serializer.serialize(original, out)
        val zipBytes = out.toByteArray()
        val restored = serializer.deserialize(ByteArrayInputStream(zipBytes))

        // Then: pages / paragraphs / runs / id / metadata 모두 보존
        assertThat(restored.id).isEqualTo(original.id)
        assertThat(restored.pages).hasSize(1)
        val restoredPage = restored.pages.first() as PermanentPage
        val originalPage = original.pages.first() as PermanentPage
        assertThat(restoredPage.id).isEqualTo(originalPage.id)
        assertThat(restoredPage.flow.paragraphs).hasSize(2)
        assertThat(restoredPage.flow.paragraphs.map { it.runs.first().text })
            .containsExactly("Hello, Docunote v2", "Second paragraph").inOrder()
        assertThat(restored.metadata!!.displayName).isEqualTo("E2E Doc")
    }

    // ============================================================
    // E2E #2 — manifest.json 무결성
    // ============================================================

    @Test
    fun `manifest_json 의 parts 에 document_json 이 required=true 로 존재한다`() {
        // Given
        val original = createMeaningfulDocument()

        // When
        val out = ByteArrayOutputStream()
        serializer.serialize(original, out)
        val zipBytes = out.toByteArray()

        // Then: ZIP 안 manifest.json 추출 → parts 검증
        val entries = readAllEntries(zipBytes)
        val manifestBytes = entries[DnoteFormat.MANIFEST_ENTRY_NAME]!!
        val manifest = parserJson.decodeFromString(
            com.starpiece.docunote.data.serializer.dnote.DnoteManifest.serializer(),
            manifestBytes.toString(Charsets.UTF_8)
        )

        // manifest.parts 에 document.json 항목 존재 + required=true + checksum 시작 prefix 검증
        val docPart = manifest.parts.firstOrNull { it.name == DnoteFormat.DOCUMENT_ENTRY_NAME }
        assertThat(docPart).isNotNull()
        assertThat(docPart!!.required).isTrue()
        assertThat(docPart.type).isEqualTo("application/json")
        assertThat(docPart.checksum).startsWith(DnoteFormat.CHECKSUM_ALGORITHM_PREFIX)
        // SHA-256 hex = 64 자 + prefix "sha256:" 7 자 = 71 자
        assertThat(docPart.checksum.length).isEqualTo(
            DnoteFormat.CHECKSUM_HEX_LENGTH + DnoteFormat.CHECKSUM_ALGORITHM_PREFIX.length
        )
    }

    // ============================================================
    // E2E #3 — SHA-256 누적 일치 (writer ↔ reader, atomic write integrity)
    // ============================================================

    @Test
    fun `manifest_parts_checksum 이 실제 document_json 의 SHA-256 과 일치한다 (atomic write integrity)`() {
        // Given
        val original = createMeaningfulDocument()

        // When
        val out = ByteArrayOutputStream()
        serializer.serialize(original, out)
        val zipBytes = out.toByteArray()

        // Then: manifest 가 선언한 checksum 과 실 entry SHA-256 일치
        val entries = readAllEntries(zipBytes)
        val manifestBytes = entries[DnoteFormat.MANIFEST_ENTRY_NAME]!!
        val manifest = parserJson.decodeFromString(
            com.starpiece.docunote.data.serializer.dnote.DnoteManifest.serializer(),
            manifestBytes.toString(Charsets.UTF_8)
        )
        val docPart = manifest.parts.first { it.name == DnoteFormat.DOCUMENT_ENTRY_NAME }
        val actualDocBytes = entries[DnoteFormat.DOCUMENT_ENTRY_NAME]!!
        val actualChecksum =
            "${DnoteFormat.CHECKSUM_ALGORITHM_PREFIX}${actualDocBytes.sha256Hex()}"

        assertThat(actualChecksum).isEqualTo(docPart.checksum)
    }

    @Test
    fun `같은 Document 를 두 번 serialize 시 document_json 의 SHA-256 일치한다 (deterministic encode)`() {
        // Given: 동일 Document 인스턴스
        val doc = createMeaningfulDocument(displayName = "Deterministic")

        // When: 두 번 serialize
        val first = ByteArrayOutputStream().also { serializer.serialize(doc, it) }.toByteArray()
        val second = ByteArrayOutputStream().also { serializer.serialize(doc, it) }.toByteArray()

        // Then: ZIP 자체는 timestamp 등으로 다를 수 있으나, document.json entry 의 byte 는 동일
        // (Document 의 모든 필드가 deterministic 하면 kotlinx.serialization encodeToStream 도 deterministic)
        val firstDocBytes = readAllEntries(first)[DnoteFormat.DOCUMENT_ENTRY_NAME]!!
        val secondDocBytes = readAllEntries(second)[DnoteFormat.DOCUMENT_ENTRY_NAME]!!

        assertThat(firstDocBytes.sha256Hex()).isEqualTo(secondDocBytes.sha256Hex())
    }

    // ============================================================
    // E2E #4 — Document → ZIP → Document → ZIP (재 serialize 후에도 SHA-256 일치)
    // ============================================================

    @Test
    fun `serialize - deserialize - serialize 3-cycle 후 document_json SHA-256 동일 (round-trip 무손실)`() {
        // Given
        val original = createMeaningfulDocument(displayName = "Triple Cycle")

        // When: serialize → load → serialize → load → serialize
        val firstZip = ByteArrayOutputStream().also { serializer.serialize(original, it) }.toByteArray()
        val firstLoaded = serializer.deserialize(ByteArrayInputStream(firstZip))
        val secondZip = ByteArrayOutputStream().also { serializer.serialize(firstLoaded, it) }.toByteArray()
        val secondLoaded = serializer.deserialize(ByteArrayInputStream(secondZip))
        val thirdZip = ByteArrayOutputStream().also { serializer.serialize(secondLoaded, it) }.toByteArray()

        // Then: 3 cycle 후에도 document.json 의 SHA-256 일치 (데이터 손실 0)
        val firstDocSha = readAllEntries(firstZip)[DnoteFormat.DOCUMENT_ENTRY_NAME]!!.sha256Hex()
        val secondDocSha = readAllEntries(secondZip)[DnoteFormat.DOCUMENT_ENTRY_NAME]!!.sha256Hex()
        val thirdDocSha = readAllEntries(thirdZip)[DnoteFormat.DOCUMENT_ENTRY_NAME]!!.sha256Hex()

        assertThat(secondDocSha).isEqualTo(firstDocSha)
        assertThat(thirdDocSha).isEqualTo(firstDocSha)
    }

    // ============================================================
    // E2E #5 — mimetype entry 검증 (EPUB 관례 — 첫 entry, STORED, 고정 내용)
    // ============================================================

    @Test
    fun `ZIP 의 첫 entry 는 mimetype 이며 내용은 vendor MIME 과 일치한다`() {
        // Given
        val original = createMeaningfulDocument()

        // When
        val out = ByteArrayOutputStream()
        serializer.serialize(original, out)
        val zipBytes = out.toByteArray()

        // Then: ZIP 첫 entry 가 mimetype + 내용이 vendor MIME 과 일치
        val entries = readAllEntries(zipBytes)
        val firstEntryName = entries.keys.first()
        assertThat(firstEntryName).isEqualTo(DnoteFormat.MIMETYPE_ENTRY_NAME)

        val mimetypeContent = entries[DnoteFormat.MIMETYPE_ENTRY_NAME]!!
            .toString(Charsets.UTF_8)
            .trimEnd('\n', '\r')
        assertThat(mimetypeContent).isEqualTo(DnoteFormat.MIME_TYPE)
    }
}
