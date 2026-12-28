package com.starpiece.typen.core.storage.serializer.typen

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.version.TypenFormatVersion
import kotlinx.serialization.json.Json
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * [TypenManifest] 단위 테스트.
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
 * @see TypenManifest
 */
class TypenManifestTest {

 /** 테스트용 유효한 SHA-256 hex (64자, 모두 0). */
 private val validHex = "0".repeat(64)
 private val validChecksum = "sha256:$validHex"

 private val json = Json
 private val lenientJson = Json { ignoreUnknownKeys = true }

 @Test
 fun `should create with default values`() {
 // When
 val manifest = TypenManifest()

 // Then
 assertThat(manifest.format).isEqualTo("typen")
 assertThat(manifest.formatVersion).isEqualTo(TypenFormatVersion.CURRENT)
 assertThat(manifest.parts).isEmpty()
 assertThat(manifest.appVersion).isEmpty()
 assertThat(manifest.displayName).isEmpty() // 기본값 ""
 assertThat(manifest.createdAt).isEmpty()
 assertThat(manifest.modifiedAt).isEmpty()
 }

 /**
 * displayName 필드
 */
 @Test
 fun `should accept displayName parameter`() {
 // Given
 val name = "회의록 2026-04-28"

 // When
 val manifest = TypenManifest(displayName = name)

 // Then
 assertThat(manifest.displayName).isEqualTo(name)
 }

 /**
 * displayName 라운드트립 (encoded JSON 에 포함되는지).
 */
 @Test
 fun `displayName should roundtrip through JSON`() {
 // Given
 val original = TypenManifest(displayName = "테스트 문서")
 val configJson = Json { encodeDefaults = true }

 // When
 val encoded = configJson.encodeToString(TypenManifest.serializer(), original)
 val decoded = configJson.decodeFromString(TypenManifest.serializer(), encoded)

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
 "format": "typen",
 "formatVersion": "1.0",
 "appVersion": "0.1.0",
 "createdAt": "2026-04-28T10:00:00Z",
 "modifiedAt": "2026-04-28T10:00:00Z",
 "parts": []
 }
 """.trimIndent()

 // When
 val decoded = lenientJson.decodeFromString(TypenManifest.serializer(), rawJson)

 // Then
 assertThat(decoded.displayName).isEmpty()
 assertThat(decoded.formatVersion).isEqualTo(TypenFormatVersion(1, 0))
 }

 @Test
 fun `should create with parts list`() {
 // Given
 val part = TypenPartEntry(
 name = "document.json",
 type = "application/json",
 required = true,
 checksum = validChecksum
 )

 // When
 val manifest = TypenManifest(parts = listOf(part))

 // Then
 assertThat(manifest.parts).hasSize(1)
 assertThat(manifest.parts[0]).isEqualTo(part)
 }

 @Test
 fun `should reject mismatched format identifier`() {
 // When + Then
 assertThrows(IllegalArgumentException::class.java) {
 TypenManifest(format = "epub")
 }
 }

 @Test
 fun `roundtrip JSON should preserve all fields`() {
 // Given
 val part = TypenPartEntry(
 name = "document.json",
 type = "application/json",
 required = true,
 checksum = validChecksum
 )
 val original = TypenManifest(
 format = "typen",
 formatVersion = TypenFormatVersion(1, 0),
 appVersion = "0.1.0",
 createdAt = "2026-04-26T12:34:56Z",
 modifiedAt = "2026-04-26T12:35:42Z",
 parts = listOf(part)
 )

 // When
 val encoded = json.encodeToString(TypenManifest.serializer(), original)
 val decoded = json.decodeFromString(TypenManifest.serializer(), encoded)

 // Then
 assertThat(decoded).isEqualTo(original)
 }

 @Test
 fun `should ignore unknown keys when configured`() {
 // Given (manifest에 정의되지 않은 "foo" 필드 포함)
 val rawJson = """
 {
 "format": "typen",
 "formatVersion": "1.0",
 "appVersion": "0.1.0",
 "createdAt": "",
 "modifiedAt": "",
 "parts": [],
 "foo": "unexpected_field"
 }
 """.trimIndent()

 // When
 val decoded = lenientJson.decodeFromString(TypenManifest.serializer(), rawJson)

 // Then
 assertThat(decoded.format).isEqualTo("typen")
 assertThat(decoded.appVersion).isEqualTo("0.1.0")
 }

 @Test
 fun `formatVersion should serialize as String`() {
 // Given (default(CURRENT)와 다른 값을 사용해야 kotlinx.serialization이 필드를 출력함:
 // 기본 Json은 encodeDefaults=false이므로 default와 같은 값은 생략됨.
 // CURRENT 가 도달할 수 없는 값으로 고정하여 minor bump 와 무관하게 유지)
 val manifest = TypenManifest(formatVersion = TypenFormatVersion(9, 9))

 // When
 val encoded = json.encodeToString(TypenManifest.serializer(), manifest)

 // Then
 // String 형식이어야 함 (객체 형태가 아니라 "formatVersion":"9.9")
 assertThat(encoded).contains("\"formatVersion\":\"9.9\"")
 }

 @Test
 fun `should accept empty parts list as Loose policy`() {
 // When
 val manifest = TypenManifest(parts = emptyList())

 // Then
 assertThat(manifest.parts).isEmpty()
 }
}
