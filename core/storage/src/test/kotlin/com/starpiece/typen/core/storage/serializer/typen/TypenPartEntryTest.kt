package com.starpiece.typen.core.storage.serializer.typen

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * [TypenPartEntry] 단위 테스트.
 *
 * manifest.json `parts` 배열 항목의 검증 규칙을 확인하고, JSON
 * 직렬화 라운드트립으로 모든 필드가 보존되는지 검증합니다.
 *
 * 테스트 범위:
 * - 정상 생성 + 기본값 (required = false)
 * - 비어 있는 name 거부
 * - 비어 있는 type 거부
 * - 잘못된 checksum prefix 거부
 * - 잘못된 checksum 길이 거부
 * - 대문자 hex 거부
 * - JSON 라운드트립 (required=true 보존)
 *
 * @see TypenPartEntry
 */
class TypenPartEntryTest {

    /** 테스트용 유효한 SHA-256 hex (64자, 모두 0). */
    private val validHex = "0".repeat(64)
    private val validChecksum = "sha256:$validHex"

    private val json = Json

    @Test
    fun `should create with valid fields and required default false`() {
        // Given
        val name = "document.json"
        val type = "application/json"

        // When
        val entry = TypenPartEntry(name = name, type = type, checksum = validChecksum)

        // Then
        assertThat(entry.name).isEqualTo(name)
        assertThat(entry.type).isEqualTo(type)
        assertThat(entry.checksum).isEqualTo(validChecksum)
        assertThat(entry.required).isFalse()
    }

    @Test
    fun `should reject blank name`() {
        // When + Then
        assertThrows(IllegalArgumentException::class.java) {
            TypenPartEntry(name = "", type = "application/json", checksum = validChecksum)
        }
    }

    @Test
    fun `should reject blank type`() {
        // When + Then
        assertThrows(IllegalArgumentException::class.java) {
            TypenPartEntry(name = "document.json", type = "", checksum = validChecksum)
        }
    }

    @Test
    fun `should reject wrong checksum prefix`() {
        // Given
        val invalidChecksum = "md5:$validHex"

        // When + Then
        assertThrows(IllegalArgumentException::class.java) {
            TypenPartEntry(
                name = "document.json",
                type = "application/json",
                checksum = invalidChecksum
            )
        }
    }

    @Test
    fun `should reject wrong checksum length`() {
        // Given (5자 hex만 있음)
        val invalidChecksum = "sha256:abcde"

        // When + Then
        assertThrows(IllegalArgumentException::class.java) {
            TypenPartEntry(
                name = "document.json",
                type = "application/json",
                checksum = invalidChecksum
            )
        }
    }

    @Test
    fun `should reject uppercase hex in checksum`() {
        // Given (64자이지만 일부 대문자)
        val upperHex = "ABC" + "0".repeat(61)
        val invalidChecksum = "sha256:$upperHex"

        // When + Then
        assertThrows(IllegalArgumentException::class.java) {
            TypenPartEntry(
                name = "document.json",
                type = "application/json",
                checksum = invalidChecksum
            )
        }
    }

    @Test
    fun `roundtrip JSON should preserve all fields including required`() {
        // Given
        val original = TypenPartEntry(
            name = "document.json",
            type = "application/json",
            required = true,
            checksum = validChecksum
        )

        // When
        val encoded = json.encodeToString(TypenPartEntry.serializer(), original)
        val decoded = json.decodeFromString(TypenPartEntry.serializer(), encoded)

        // Then
        assertThat(decoded).isEqualTo(original)
        assertThat(decoded.required).isTrue()
    }
}
