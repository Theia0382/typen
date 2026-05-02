package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.version.DnoteFormatVersion
import kotlinx.serialization.json.Json
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * [DnoteFormatVersionSerializer] 단위 테스트.
 *
 * Custom Serializer가 Primitive STRING 형식("Major.Minor")으로 정확히
 * 직렬화/역직렬화하는지 검증합니다.
 *
 * 테스트 범위:
 * - serialize(): JSON String "1.0" 생성
 * - deserialize(): "2.5" → DnoteFormatVersion(2, 5)
 * - roundtrip: encode → decode 항등성
 * - 잘못된 입력 → 예외 발생 (kotlinx.serialization wrap)
 *
 * @see DnoteFormatVersionSerializer
 */
class DnoteFormatVersionSerializerTest {

    private val json = Json

    @Test
    fun `serialize should produce String Major dot Minor`() {
        // Given
        val version = DnoteFormatVersion(1, 0)

        // When
        val encoded = json.encodeToString(DnoteFormatVersionSerializer, version)

        // Then
        assertThat(encoded).isEqualTo("\"1.0\"")
    }

    @Test
    fun `deserialize should parse String to DnoteFormatVersion`() {
        // Given
        val raw = "\"2.5\""

        // When
        val decoded = json.decodeFromString(DnoteFormatVersionSerializer, raw)

        // Then
        assertThat(decoded).isEqualTo(DnoteFormatVersion(2, 5))
    }

    @Test
    fun `roundtrip should preserve value`() {
        // Given
        val original = DnoteFormatVersion(10, 42)

        // When
        val encoded = json.encodeToString(DnoteFormatVersionSerializer, original)
        val decoded = json.decodeFromString(DnoteFormatVersionSerializer, encoded)

        // Then
        assertThat(decoded).isEqualTo(original)
    }

    @Test
    fun `deserialize should throw on invalid string`() {
        // Given
        val raw = "\"not.a.version\""

        // When + Then
        // kotlinx.serialization은 IllegalArgumentException을 SerializationException으로 wrap할 수 있음.
        // 두 케이스 모두 Exception 상속이므로 Exception으로 검증.
        assertThrows(Exception::class.java) {
            json.decodeFromString(DnoteFormatVersionSerializer, raw)
        }
    }
}
