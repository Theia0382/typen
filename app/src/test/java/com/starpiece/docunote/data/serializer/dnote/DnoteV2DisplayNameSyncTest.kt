package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentMetadata
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.zip.ZipInputStream

/**
 * v2 displayName SSoT 동기화 — *동기화 흐름* 통합 검증
 * (DOCUNOTE-151 Stage 8 — Acceptance Criteria #2).
 *
 * # Stage 4 의 [DnoteDisplayNameSsotTest] 와 다른 측면
 *
 * Stage 4 의 [DnoteDisplayNameSsotTest] 는 *단순 단방향* SSoT 단위 검증:
 * - `Document.metadata.displayName = "Test"` save → manifest = "Test"
 * - metadata = null / displayName = null → manifest = "" fallback
 * - 한글 / emoji / 빈 문자열
 *
 * 본 Stage 8 테스트는 *동기화 흐름 통합* 검증 — 라이브러리 / Editor 의 실 사용 패턴:
 *
 * | 시나리오 | Stage 4 단순 단위 | Stage 8 통합 흐름 |
 * |---------|-------------------|-------------------|
 * | 단방향 save | ✅ | (중복 회피 — Stage 4 영역) |
 * | 양방향 round-trip | ❌ | ✅ (save → load → metadata.displayName 일치) |
 * | rename 흐름 | ❌ | ✅ (initial save + metadata.copy + 재 save → manifest 갱신) |
 * | 다중 save cycle | ❌ | ✅ (반복 save 후 SSoT 일관) |
 * | manifest fallback 후 load | ❌ | ✅ (manifest = "" 일 때 load 시 metadata 처리) |
 *
 * 본 테스트의 SSoT 동기화 흐름은 Library / Editor 의 사용자 시나리오 (예: "회의록"
 * 으로 rename → save → 다시 load → 이름 일치) 를 단위 수준에서 봉인합니다.
 *
 * # Stage 5 의 LocalLibraryRepository 통합 영역과의 분리
 *
 * Stage 5 는 LocalLibraryRepository.createDocument / rename / saveToLibrary 호출
 * 시 metadata.displayName 사전 갱신 → 1-arg serialize 흐름을 *Repository Layer*
 * 에서 봉인합니다. 본 Stage 8 테스트는 Repository 를 거치지 않고 *Serializer 단독*
 * 의 round-trip SSoT 만 검증하여 두 영역의 책임 분리를 유지합니다.
 *
 * @see DnoteDocumentSerializer
 * @see DnoteDisplayNameSsotTest
 * @see DocumentMetadata
 */
class DnoteV2DisplayNameSyncTest {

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

    /**
     * Document → ZIP byte → Document 라운드트립.
     */
    private fun roundtrip(document: Document): Document {
        val out = ByteArrayOutputStream()
        serializer.serialize(document, out)
        return serializer.deserialize(ByteArrayInputStream(out.toByteArray()))
    }

    // ============================================================
    // 양방향 round-trip — manifest.displayName 과 Document.metadata.displayName 일치
    // ============================================================

    @Test
    fun `displayName 양방향 round-trip - save 후 load 시 metadata_displayName 동일하게 보존`() {
        // Given: Document.metadata.displayName 명시
        val baseDoc = Document.createEmpty()
        val original = Document(
            id = baseDoc.id,
            pages = baseDoc.pages,
            metadata = DocumentMetadata(displayName = "회의록 v1")
        )

        // When: serialize → deserialize 양방향
        val restored = roundtrip(original)

        // Then: Document.metadata.displayName 보존 + manifest.displayName 도 동일 ("회의록 v1")
        assertThat(restored.metadata).isNotNull()
        assertThat(restored.metadata!!.displayName).isEqualTo("회의록 v1")

        // manifest.json 의 직렬화 사본 검증
        val out = ByteArrayOutputStream()
        serializer.serialize(original, out)
        val manifest = extractManifest(out.toByteArray())
        assertThat(manifest.displayName).isEqualTo("회의록 v1")
    }

    @Test
    fun `metadata createdAt modifiedAt 도 round-trip 보존된다`() {
        // Given: displayName + 두 Instant 모두 명시
        val createdAt = Instant.parse("2026-05-01T09:00:00Z")
        val modifiedAt = Instant.parse("2026-05-03T15:30:00Z")
        val baseDoc = Document.createEmpty()
        val original = Document(
            id = baseDoc.id,
            pages = baseDoc.pages,
            metadata = DocumentMetadata(
                displayName = "Multi-field Doc",
                createdAt = createdAt,
                modifiedAt = modifiedAt
            )
        )

        // When
        val restored = roundtrip(original)

        // Then: 3 필드 모두 보존
        assertThat(restored.metadata).isNotNull()
        assertThat(restored.metadata!!.displayName).isEqualTo("Multi-field Doc")
        assertThat(restored.metadata!!.createdAt).isEqualTo(createdAt)
        assertThat(restored.metadata!!.modifiedAt).isEqualTo(modifiedAt)
    }

    // ============================================================
    // rename 흐름 — initial save → metadata.copy(displayName=...) → 재 save → manifest 갱신
    // ============================================================

    @Test
    fun `rename 흐름 - initial save 후 displayName 변경 + 재 save 시 manifest 갱신된다`() {
        // Given: 초기 displayName "초안" 으로 save
        val baseDoc = Document.createEmpty()
        val initial = Document(
            id = baseDoc.id,
            pages = baseDoc.pages,
            metadata = DocumentMetadata(displayName = "초안")
        )

        val initialOut = ByteArrayOutputStream()
        serializer.serialize(initial, initialOut)
        val initialManifest = extractManifest(initialOut.toByteArray())
        assertThat(initialManifest.displayName).isEqualTo("초안")

        // When: rename — metadata.copy 로 displayName 만 갱신 + 재 serialize
        // (실 사용 패턴: LibraryRepository.rename → Document.metadata = metadata.copy(displayName = newName))
        val loaded = serializer.deserialize(ByteArrayInputStream(initialOut.toByteArray()))
        val renamed = Document(
            id = loaded.id,
            pages = loaded.pages,
            metadata = loaded.metadata?.copy(displayName = "최종본")
        )
        val renamedOut = ByteArrayOutputStream()
        serializer.serialize(renamed, renamedOut)

        // Then: 재 save 의 manifest.displayName 갱신 + Document round-trip 후 metadata 일치
        val renamedManifest = extractManifest(renamedOut.toByteArray())
        assertThat(renamedManifest.displayName).isEqualTo("최종본")

        val finalLoaded = serializer.deserialize(ByteArrayInputStream(renamedOut.toByteArray()))
        assertThat(finalLoaded.metadata!!.displayName).isEqualTo("최종본")
    }

    // ============================================================
    // 다중 save cycle — 반복 save 후 SSoT 일관 (drift 없음)
    // ============================================================

    @Test
    fun `다중 save cycle - 같은 Document 를 3 번 연속 save 해도 SSoT drift 없다`() {
        // Given: displayName "stable-name" + Instant 명시
        val createdAt = Instant.parse("2026-05-01T00:00:00Z")
        val modifiedAt = Instant.parse("2026-05-03T18:00:00Z")
        val baseDoc = Document.createEmpty()
        val original = Document(
            id = baseDoc.id,
            pages = baseDoc.pages,
            metadata = DocumentMetadata(
                displayName = "stable-name",
                createdAt = createdAt,
                modifiedAt = modifiedAt
            )
        )

        // When: serialize → load → serialize → load → serialize 3 회 반복
        var current = original
        repeat(3) {
            val out = ByteArrayOutputStream()
            serializer.serialize(current, out)
            current = serializer.deserialize(ByteArrayInputStream(out.toByteArray()))
        }

        // Then: 3 cycle 후에도 SSoT 일관
        assertThat(current.metadata).isNotNull()
        assertThat(current.metadata!!.displayName).isEqualTo("stable-name")
        assertThat(current.metadata!!.createdAt).isEqualTo(createdAt)
        assertThat(current.metadata!!.modifiedAt).isEqualTo(modifiedAt)
    }

    // ============================================================
    // manifest fallback — metadata = null 일 때 manifest = "" 후 load
    // ============================================================

    @Test
    fun `metadata null 인 Document 의 save - load 후 manifest fallback 일관 (load 가 throw 하지 않음)`() {
        // Given: createEmpty 는 metadata = null
        val original = Document.createEmpty()
        assertThat(original.metadata).isNull()

        // When: save → manifest.displayName = "" fallback
        val out = ByteArrayOutputStream()
        serializer.serialize(original, out)

        // manifest.displayName 은 fallback 빈 문자열
        val manifest = extractManifest(out.toByteArray())
        assertThat(manifest.displayName).isEqualTo("")

        // Then: load 가 정상 통과 (DocumentValidator 도 통과 — createEmpty 는 valid)
        val restored = serializer.deserialize(ByteArrayInputStream(out.toByteArray()))
        assertThat(restored.pages).hasSize(1)
        // load 후 Document.metadata 는 null 또는 모든 필드 null 인 객체 — Stage 4 정책상 비검증
    }

    // ============================================================
    // 동시성 sanity — 같은 displayName 으로 여러 번 serialize 해도 manifest 동일
    // ============================================================

    @Test
    fun `같은 displayName 으로 반복 serialize 해도 manifest_displayName 일관 유지`() {
        // Given
        val baseDoc = Document.createEmpty()
        val doc = Document(
            id = baseDoc.id,
            pages = baseDoc.pages,
            metadata = DocumentMetadata(displayName = "same")
        )

        // When: 5 회 serialize
        val manifests = (1..5).map {
            val out = ByteArrayOutputStream()
            serializer.serialize(doc, out)
            extractManifest(out.toByteArray())
        }

        // Then: 5 회 모두 manifest.displayName == "same" — drift 없음
        manifests.forEach { manifest ->
            assertThat(manifest.displayName).isEqualTo("same")
        }
    }
}
