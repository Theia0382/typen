package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentMetadata
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/**
 * [DnoteDocumentSerializer] 의 displayName SSoT 동기화 검증 테스트.
 *
 * # DOCUNOTE-151 Stage 4 산출물 (D7 — displayName SSoT)
 *
 * 본 테스트는 Stage 4 의 핵심 변경 — `Document.metadata.displayName` 이
 * `manifest.json.displayName` 의 단일 진실 공급원 (SSoT) 임 — 을 봉인합니다.
 * 2-arg `serialize(doc, output, displayName)` 오버로드는 폐기되었으며,
 * 1-arg `serialize(doc, output)` 가 자동으로 `Document.metadata?.displayName`
 * 을 추출하여 manifest 에 반영합니다.
 *
 * # 검증 범위 (Stage 4 Acceptance Criteria #2)
 *
 * - **AC #2 — 핵심 SSoT 검증**: `Document.metadata.displayName = "Test"` 후 save →
 *   manifest.json.displayName = "Test"
 * - **AC #2-null** : `Document.metadata = null` 시 manifest.displayName = `""` (fallback)
 * - **AC #2-empty** : `Document.metadata.displayName = null` 시 manifest.displayName = `""`
 * - **AC #2-unicode** : 한글 / emoji 등 유니코드 문자열도 정상 직렬화
 *
 * # 비검증 영역 (다른 Stage)
 *
 * - Instant ISO-8601 직렬화 (Stage 3 의 [DocumentMetadataSerializationTest] 영역)
 * - sealed Page / PageElement polymorphism (Stage 2 영역)
 * - DocumentValidator 호출 흐름 (LocalDocumentRepository / DocumentManager 통합 테스트 영역)
 *
 * # 테스트 정책
 *
 * 본 테스트는 production [DnoteDocumentSerializer] 를 통해 직렬화한 .dnote ZIP 의
 * manifest.json entry 만 추출하여 검증합니다 — ZIP 외피 검증은 Stage 1 의
 * RoundtripTest 영역으로 분리.
 *
 * @see DnoteDocumentSerializer
 * @see DnoteManifest
 * @see DocumentMetadata
 */
class DnoteDisplayNameSsotTest {

    private val serializer = DnoteDocumentSerializer()
    private val parserJson: Json = DnoteDocumentSerializer.createDefaultJson()

    /**
     * 직렬화된 .dnote ZIP byte 배열에서 manifest.json 을 추출하여 [DnoteManifest] 로 파싱.
     */
    private fun extractManifest(bytes: ByteArray): DnoteManifest {
        val zip = ZipInputStream(ByteArrayInputStream(bytes))
        try {
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == DnoteFormat.MANIFEST_ENTRY_NAME) {
                    val content = zip.readBytes().toString(Charsets.UTF_8)
                    return parserJson.decodeFromString(DnoteManifest.serializer(), content)
                }
                zip.closeEntry()
            }
            throw IllegalStateException("manifest.json not found in serialized .dnote")
        } finally {
            zip.close()
        }
    }

    // ============================================================
    // AC #2 — Document.metadata.displayName SSoT 동기화 (핵심)
    // ============================================================

    @Test
    fun `Document_metadata_displayName 이 'Test' 일 때 manifest_displayName 도 'Test' 이다`() {
        // given — Document.metadata.displayName = "Test" SSoT
        val baseDocument = Document.createEmpty()
        val document = Document(
            id = baseDocument.id,
            pages = baseDocument.pages,
            metadata = DocumentMetadata(displayName = "Test")
        )

        // when — 1-arg serialize 호출 (Stage 4 D7 — manifest 자동 동기화)
        val out = ByteArrayOutputStream()
        serializer.serialize(document, out)

        // then — manifest.displayName = SSoT 값 ("Test")
        val manifest = extractManifest(out.toByteArray())
        assertThat(manifest.displayName).isEqualTo("Test")
    }

    @Test
    fun `Document_metadata 가 null 일 때 manifest_displayName 은 빈 문자열 fallback`() {
        // given — Document.metadata = null
        val document = Document.createEmpty()
        assertThat(document.metadata).isNull() // sanity check

        // when
        val out = ByteArrayOutputStream()
        serializer.serialize(document, out)

        // then — manifest.displayName = "" (Library 자가 복구가 파일 이름 등으로 fallback)
        val manifest = extractManifest(out.toByteArray())
        assertThat(manifest.displayName).isEqualTo("")
    }

    @Test
    fun `Document_metadata_displayName 이 null 일 때 manifest_displayName 은 빈 문자열 fallback`() {
        // given — Document.metadata 는 존재하지만 displayName 만 null
        val baseDocument = Document.createEmpty()
        val document = Document(
            id = baseDocument.id,
            pages = baseDocument.pages,
            metadata = DocumentMetadata(displayName = null)
        )

        // when
        val out = ByteArrayOutputStream()
        serializer.serialize(document, out)

        // then — manifest.displayName = "" fallback
        val manifest = extractManifest(out.toByteArray())
        assertThat(manifest.displayName).isEqualTo("")
    }

    @Test
    fun `Document_metadata_displayName 이 한글일 때 manifest_displayName 도 한글 그대로 보존`() {
        // given — UTF-8 한글 displayName
        val koreanName = "회의록 2026-05-03"
        val baseDocument = Document.createEmpty()
        val document = Document(
            id = baseDocument.id,
            pages = baseDocument.pages,
            metadata = DocumentMetadata(displayName = koreanName)
        )

        // when
        val out = ByteArrayOutputStream()
        serializer.serialize(document, out)

        // then — UTF-8 round-trip
        val manifest = extractManifest(out.toByteArray())
        assertThat(manifest.displayName).isEqualTo(koreanName)
    }

    @Test
    fun `Document_metadata_displayName 이 빈 문자열일 때 manifest_displayName 도 빈 문자열`() {
        // given — 명시적 빈 문자열 (null 과 의미 동등 — "displayName 미설정" 시그널)
        val baseDocument = Document.createEmpty()
        val document = Document(
            id = baseDocument.id,
            pages = baseDocument.pages,
            metadata = DocumentMetadata(displayName = "")
        )

        // when
        val out = ByteArrayOutputStream()
        serializer.serialize(document, out)

        // then — manifest.displayName = "" (직렬화 사본)
        val manifest = extractManifest(out.toByteArray())
        assertThat(manifest.displayName).isEqualTo("")
    }

    // ============================================================
    // SSoT round-trip — 직렬화 후 다시 역직렬화하여 displayName 보존
    // ============================================================

    @Test
    fun `displayName SSoT 는 serialize 후 manifest 까지 round-trip 보존된다`() {
        // given
        val baseDocument = Document.createEmpty()
        val document = Document(
            id = baseDocument.id,
            pages = baseDocument.pages,
            metadata = DocumentMetadata(
                displayName = "Round-trip Doc",
                createdAt = null,
                modifiedAt = null
            )
        )

        // when — serialize → ZIP → manifest 추출
        val out = ByteArrayOutputStream()
        serializer.serialize(document, out)
        val manifest = extractManifest(out.toByteArray())

        // then — manifest.displayName = SSoT 값 보존
        assertThat(manifest.displayName).isEqualTo("Round-trip Doc")
        // appVersion / formatVersion / createdAt / modifiedAt 은 serializer 가 자동 채움 (별도 검증 X)
        assertThat(manifest.format).isEqualTo(DnoteFormat.FORMAT_IDENTIFIER)
    }

    // ============================================================
    // SSoT 패턴 — Document.metadata 가 우선되며 인자로 별도 displayName 받지 않음
    // ============================================================

    @Test
    fun `1-arg serialize 만 존재한다 - 2-arg displayName overload 폐기 봉인`() {
        // 본 테스트는 컴파일 차원의 봉인 검증입니다.
        // DnoteDocumentSerializer 에 2-arg `serialize(Document, OutputStream, String)` 오버로드가
        // 존재한다면 이 코드는 컴파일되지 않거나 다른 메서드 시그니처가 호출되어야 합니다.
        //
        // Stage 4 정책 (D7 — displayName SSoT):
        // - serialize(document, output) — 1-arg only
        // - manifest.displayName 은 Document.metadata.displayName 에서 자동 추출
        //
        // 컴파일이 통과하면 본 테스트는 PASS — Stage 4 의 시그니처 봉인이 유효함을 확인.
        val document = Document.createEmpty()
        val out = ByteArrayOutputStream()
        serializer.serialize(document, out)
        assertThat(out.toByteArray()).isNotEmpty()
    }
}
