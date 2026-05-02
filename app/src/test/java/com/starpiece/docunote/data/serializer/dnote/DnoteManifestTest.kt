package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.version.DnoteFormatVersion
import kotlinx.serialization.json.Json
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * [DnoteManifest] 단위 테스트.
 *
 * manifest.json 전체 스키마의 기본값, format 식별자 검증, 직렬화
 * 라운드트립, formatVersion의 String 표현, Loose 정책(빈 parts) 등을
 * 검증합니다.
 *
 * 테스트 범위:
 * - 기본값 생성 (format/formatVersion/parts)
 * - parts 리스트 생성
 * - 잘못된 format identifier 거부
 * - JSON 라운드트립 (모든 필드 보존)
 * - Json { ignoreUnknownKeys = true } 동작
 * - formatVersion이 JSON에서 String으로 표현됨
 * - 빈 parts 리스트 허용 (Loose)
 *
 * @see DnoteManifest
 */
class DnoteManifestTest {

    /** 테스트용 유효한 SHA-256 hex (64자, 모두 0). */
    private val validHex = "0".repeat(64)
    private val validChecksum = "sha256:$validHex"

    private val json = Json
    private val lenientJson = Json { ignoreUnknownKeys = true }

    @Test
    fun `should create with default values`() {
        // When
        val manifest = DnoteManifest()

        // Then
        assertThat(manifest.format).isEqualTo("dnote")
        assertThat(manifest.formatVersion).isEqualTo(DnoteFormatVersion.CURRENT)
        assertThat(manifest.parts).isEmpty()
        assertThat(manifest.appVersion).isEmpty()
        assertThat(manifest.displayName).isEmpty()  // DOCUNOTE-134 신규 필드, 기본값 ""
        assertThat(manifest.createdAt).isEmpty()
        assertThat(manifest.modifiedAt).isEmpty()
    }

    /**
     * displayName 필드 (DOCUNOTE-134, formatVersion 1.1 도입).
     */
    @Test
    fun `should accept displayName parameter (DOCUNOTE-134)`() {
        // Given
        val name = "회의록 2026-04-28"

        // When
        val manifest = DnoteManifest(displayName = name)

        // Then
        assertThat(manifest.displayName).isEqualTo(name)
    }

    /**
     * displayName 라운드트립 (encoded JSON 에 포함되는지).
     */
    @Test
    fun `displayName should roundtrip through JSON`() {
        // Given
        val original = DnoteManifest(displayName = "테스트 문서")
        val configJson = Json { encodeDefaults = true }

        // When
        val encoded = configJson.encodeToString(DnoteManifest.serializer(), original)
        val decoded = configJson.decodeFromString(DnoteManifest.serializer(), encoded)

        // Then
        assertThat(encoded).contains("\"displayName\":\"테스트 문서\"")
        assertThat(decoded.displayName).isEqualTo("테스트 문서")
    }

    /**
     * 1.0 파일 (displayName 필드 부재) → 1.1 reader 로드 시 default `""` 사용 (Loose / forward compat).
     */
    @Test
    fun `should default displayName to empty when field missing (1_0 backward compat)`() {
        // Given (1.0 파일 시뮬레이션 — displayName 필드 없음)
        val rawJson = """
            {
              "format": "dnote",
              "formatVersion": "1.0",
              "appVersion": "0.1.0",
              "createdAt": "2026-04-28T10:00:00Z",
              "modifiedAt": "2026-04-28T10:00:00Z",
              "parts": []
            }
        """.trimIndent()

        // When
        val decoded = lenientJson.decodeFromString(DnoteManifest.serializer(), rawJson)

        // Then
        assertThat(decoded.displayName).isEmpty()
        assertThat(decoded.formatVersion).isEqualTo(DnoteFormatVersion(1, 0))
    }

    @Test
    fun `should create with parts list`() {
        // Given
        val part = DnotePartEntry(
            name = "document.json",
            type = "application/json",
            required = true,
            checksum = validChecksum
        )

        // When
        val manifest = DnoteManifest(parts = listOf(part))

        // Then
        assertThat(manifest.parts).hasSize(1)
        assertThat(manifest.parts[0]).isEqualTo(part)
    }

    @Test
    fun `should reject mismatched format identifier`() {
        // When + Then
        assertThrows(IllegalArgumentException::class.java) {
            DnoteManifest(format = "epub")
        }
    }

    @Test
    fun `roundtrip JSON should preserve all fields`() {
        // Given
        val part = DnotePartEntry(
            name = "document.json",
            type = "application/json",
            required = true,
            checksum = validChecksum
        )
        val original = DnoteManifest(
            format = "dnote",
            formatVersion = DnoteFormatVersion(1, 0),
            appVersion = "0.1.0",
            createdAt = "2026-04-26T12:34:56Z",
            modifiedAt = "2026-04-26T12:35:42Z",
            parts = listOf(part)
        )

        // When
        val encoded = json.encodeToString(DnoteManifest.serializer(), original)
        val decoded = json.decodeFromString(DnoteManifest.serializer(), encoded)

        // Then
        assertThat(decoded).isEqualTo(original)
    }

    @Test
    fun `should ignore unknown keys when configured`() {
        // Given (manifest에 정의되지 않은 "foo" 필드 포함)
        val rawJson = """
            {
              "format": "dnote",
              "formatVersion": "1.0",
              "appVersion": "0.1.0",
              "createdAt": "",
              "modifiedAt": "",
              "parts": [],
              "foo": "unexpected_field"
            }
        """.trimIndent()

        // When
        val decoded = lenientJson.decodeFromString(DnoteManifest.serializer(), rawJson)

        // Then
        assertThat(decoded.format).isEqualTo("dnote")
        assertThat(decoded.appVersion).isEqualTo("0.1.0")
    }

    @Test
    fun `formatVersion should serialize as String`() {
        // Given (default와 다른 값을 사용해야 kotlinx.serialization이 필드를 출력함:
        // 기본 Json은 encodeDefaults=false이므로 default와 같은 값은 생략됨)
        val manifest = DnoteManifest(formatVersion = DnoteFormatVersion(2, 5))

        // When
        val encoded = json.encodeToString(DnoteManifest.serializer(), manifest)

        // Then
        // String 형식이어야 함 (객체 형태가 아니라 "formatVersion":"2.5")
        assertThat(encoded).contains("\"formatVersion\":\"2.5\"")
    }

    @Test
    fun `should accept empty parts list as Loose policy`() {
        // When
        val manifest = DnoteManifest(parts = emptyList())

        // Then
        assertThat(manifest.parts).isEmpty()
    }
}
