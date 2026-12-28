package com.starpiece.typen.core.storage.serializer.typen

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.exception.DomainInvariantViolation
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.EphemeralPage
import com.starpiece.typen.core.document.model.FlowRange
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.exception.CorruptedContainerException
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import com.starpiece.typen.core.storage.testing.deserializeDocument
import com.starpiece.typen.core.storage.testing.deserializeForRecoveryDocument
import com.starpiece.typen.core.storage.testing.serialize
import com.starpiece.typen.core.storage.testing.testTypenSerializer
import com.starpiece.typen.core.testing.BaseTest

/**
 * 복구 전용 읽기([TypenDocumentSerializer.openForRecovery]) 검증 테스트 (T-AC2-1).
 *
 * # 검증 대상
 *
 * [TypenDocumentSerializer.openForRecovery] 는 표준 읽기([TypenDocumentSerializer.open])와 같은 단계로 컨테이너를
 * 읽되, 관계 불변식 검증([com.starpiece.typen.core.document.validation.DocumentValidator.validate])만
 * 생략합니다 — 도메인 관계 invariant 를 위반한 컨테이너도 예외 없이 [Document] 로 복원됩니다. 테스트는 바이트를
 * 파일로 써서 여는 테스트 지원 어댑터(`deserializeForRecoveryDocument` · `deserializeDocument`)로 두 읽기를 부른다.
 *
 * 같은 컨테이너에 대한 표준 읽기의 throw 단언(아래 `대조 GREEN 기준선` 테스트)은 두 읽기의 차이가 검증 생략
 * 하나뿐임을 보이는 대조다.
 */
class DeserializeForRecoveryTest : BaseTest() {

    private val serializer = testTypenSerializer()

    /**
     * I-D2 위반 컨테이너 (Document 생성자는 단일 인스턴스 invariant 만 검증 — 관계
     * invariant 는 우회 가능. [DocumentValidatorAutoInvocationTest] 의 fixture 패턴 승계).
     */
    private fun serializeInvalidDocument(): ByteArray {
        val ephemeral = EphemeralPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 0, 0),
        )
        val invalidDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(ephemeral),
            metadata = null,
        )
        val out = ByteArrayOutputStream()
        serializer.serialize(invalidDocument, out)
        return out.toByteArray()
    }

    @Test
    fun `무효 문서 컨테이너에 대해 deserializeForRecovery 가 예외 없이 Document 를 반환한다`() {
        // Given: I-D2 위반(첫 page 가 EphemeralPage) 컨테이너 — 무검증 serialize 로 기록
        val bytes = serializeInvalidDocument()

        // When: deserializeForRecovery 는 validate(7단계) 를 생략하므로 예외가 없어야 한다
        val restored = serializer.deserializeForRecoveryDocument(ByteArrayInputStream(bytes))

        // Then: 위반 구조가 검증 없이 그대로 복원됨
        assertThat(restored.pages).hasSize(1)
        assertThat(restored.pages.first()).isInstanceOf(EphemeralPage::class.java)
    }

    @Test
    fun `대조 GREEN 기준선 — 동일 컨테이너의 표준 deserialize 는 DomainInvariantViolation 을 던진다`() {
        // 이 단언은 현행(prior HEAD) 동작 고정이며 T-AC2-1 의 RED 근거가 아니다 —
        // DocumentValidatorAutoInvocationTest 가 이미 봉인한 사실의 대조군일 뿐이다.
        val bytes = serializeInvalidDocument()

        val ex = runCatching {
            serializer.deserializeDocument(ByteArrayInputStream(bytes))
        }.exceptionOrNull()

        assertThat(ex).isInstanceOf(DomainInvariantViolation::class.java)
        assertThat((ex as DomainInvariantViolation).invariantId).isEqualTo("I-D2")
    }

    @Test
    fun `유효 문서 라운드트립 시 deserializeForRecovery 와 deserialize 결과가 동등하다`() {
        // 회귀 가드 — validate 생략이 정상 문서의 복원 결과를 바꾸지 않아야 한다.
        // viaRecovery 와 viaStandard 를 구조적으로 대조하여, 복구 경로가 본문(단락 /
        // run 텍스트 / 페이지 설정)을 통째로 잃는 회귀를 검출한다.
        val original = Document.createEmpty()
        val out = ByteArrayOutputStream()
        serializer.serialize(original, out)
        val bytes = out.toByteArray()

        val viaRecovery = serializer.deserializeForRecoveryDocument(ByteArrayInputStream(bytes))
        val viaStandard = serializer.deserializeDocument(ByteArrayInputStream(bytes))

        assertThat(viaRecovery.id).isEqualTo(original.id)
        assertThat(viaRecovery.pages).hasSize(1)
        assertThat(viaRecovery.pages.first()).isInstanceOf(PermanentPage::class.java)
        assertThat(viaRecovery.id).isEqualTo(viaStandard.id)

        val recoveryPage = viaRecovery.pages.first() as PermanentPage
        val standardPage = viaStandard.pages.first() as PermanentPage
        assertThat(recoveryPage.pageSettings).isEqualTo(standardPage.pageSettings)
        assertThat(recoveryPage.flow.paragraphs).hasSize(standardPage.flow.paragraphs.size)
        recoveryPage.flow.paragraphs.zip(standardPage.flow.paragraphs).forEach { (rp, sp) ->
            assertThat(rp.runs.map { it.text }).isEqualTo(sp.runs.map { it.text })
        }
    }

    // ============================================================
    // 컨테이너 게이트 보존 (1~6단계는 여전히 강제됨 — validate 만 생략)
    // ============================================================

    private data class EntryRaw(val name: String, val method: Int, val content: ByteArray)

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
     * 정상 .typen 의 document.json 내용만 변조하고 manifest.json 의 체크섬은 그대로
     * 유지 — 4단계(체크섬 검증)가 SHA-256 불일치로 실패하도록 유도한다.
     */
    private fun tamperDocumentJsonWithoutUpdatingChecksum(originalZipBytes: ByteArray): ByteArray {
        val entries = readAllRawEntries(originalZipBytes).map { raw ->
            if (raw.name == TypenFormat.DOCUMENT_ENTRY_NAME) {
                raw.copy(content = raw.content + "corrupt".toByteArray(Charsets.UTF_8))
            } else {
                raw
            }
        }
        return rebuildZip(entries)
    }

    @Test
    fun `손상된 컨테이너(체크섬 불일치)에 대해 deserializeForRecovery 도 CorruptedContainerException 을 던진다`() {
        // deserializeForRecovery 가 생략하는 것은 7단계(DocumentValidator.validate)
        // 뿐이며, 1~6단계 컨테이너 게이트(체크섬 정합 포함)는 deserialize 와 동일하게
        // 강제되어야 한다.
        val original = Document.createEmpty()
        val out = ByteArrayOutputStream()
        serializer.serialize(original, out)
        val tampered = tamperDocumentJsonWithoutUpdatingChecksum(out.toByteArray())

        val ex = runCatching {
            serializer.deserializeForRecoveryDocument(ByteArrayInputStream(tampered))
        }.exceptionOrNull()

        assertThat(ex).isInstanceOf(CorruptedContainerException::class.java)
    }
}
