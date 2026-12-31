package com.starpiece.typen.document

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.RunId
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * domain model 식별자 5 종 단위 테스트.
 *
 * spec §3.12 의 5 종 typed value class 에 대한 round-trip 검증:
 * - [DocumentId] / [PageId] / [ElementId] / [ParagraphId] / [RunId]
 *
 * 검증 항목:
 * - [kotlinx.serialization.json.Json] round-trip (encode → decode) 동등성
 * - `generate()` UUID v4 발급 → 비공통 ID 보장
 * - `equals` / `hashCode` (value class 자동 derive)
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class IdentifiersTest {

    private val json = Json

    // ============================================================
    // round-trip
    // ============================================================

    @Test
    fun `DocumentId round-trip preserves equality`() {
        val original = DocumentId.generate()
        val encoded = json.encodeToString(DocumentId.serializer(), original)
        val decoded = json.decodeFromString(DocumentId.serializer(), encoded)
        assertThat(decoded).isEqualTo(original)
    }

    @Test
    fun `PageId round-trip preserves equality`() {
        val original = PageId.generate()
        val encoded = json.encodeToString(PageId.serializer(), original)
        val decoded = json.decodeFromString(PageId.serializer(), encoded)
        assertThat(decoded).isEqualTo(original)
    }

    @Test
    fun `ElementId round-trip preserves equality`() {
        val original = ElementId.generate()
        val encoded = json.encodeToString(ElementId.serializer(), original)
        val decoded = json.decodeFromString(ElementId.serializer(), encoded)
        assertThat(decoded).isEqualTo(original)
    }

    @Test
    fun `ParagraphId round-trip preserves equality`() {
        val original = ParagraphId.generate()
        val encoded = json.encodeToString(ParagraphId.serializer(), original)
        val decoded = json.decodeFromString(ParagraphId.serializer(), encoded)
        assertThat(decoded).isEqualTo(original)
    }

    @Test
    fun `RunId round-trip preserves equality`() {
        val original = RunId.generate()
        val encoded = json.encodeToString(RunId.serializer(), original)
        val decoded = json.decodeFromString(RunId.serializer(), encoded)
        assertThat(decoded).isEqualTo(original)
    }

    // ============================================================
    // generate() — UUID v4 비공통성
    // ============================================================

    @Test
    fun `DocumentId generate produces distinct values`() {
        val a = DocumentId.generate()
        val b = DocumentId.generate()
        assertThat(a).isNotEqualTo(b)
        assertThat(a.raw).isNotEqualTo(b.raw)
    }

    @Test
    fun `PageId generate produces distinct values`() {
        val a = PageId.generate()
        val b = PageId.generate()
        assertThat(a).isNotEqualTo(b)
    }

    // ============================================================
    // equals / hashCode (value class 자동 derive)
    // ============================================================

    @Test
    fun `DocumentId equals based on raw value`() {
        val raw = "some-uuid-value"
        val a = DocumentId(raw)
        val b = DocumentId(raw)
        assertThat(a).isEqualTo(b)
        assertThat(a.hashCode()).isEqualTo(b.hashCode())
    }

    @Test
    fun `PageId equals across constructor and generate`() {
        val generated = PageId.generate()
        val rebuilt = PageId(generated.raw)
        assertThat(rebuilt).isEqualTo(generated)
    }
}
