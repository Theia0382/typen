package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.TypenFormatVersion
import org.junit.Test

/**
 * [TypenFormat] 단위 테스트.
 *
 * .typen 파일 형식의 모든 식별 상수가 명세대로 정의되어 있는지 검증합니다.
 * 본 테스트는 SSoT 변경 감지 안전망 역할을 합니다 — 상수 변경 시 명시적
 * 의도가 있어야 통과합니다.
 *
 * 테스트 범위:
 * - 파일 확장자 (EXTENSION, EXTENSION_WITH_DOT)
 * - MIME 타입 (RFC 6838 vendor tree)
 * - ZIP entry 명명 (mimetype, manifest.json, document.json, media/)
 * - manifest 식별자 (FORMAT_IDENTIFIER)
 * - 체크섬 (CHECKSUM_ALGORITHM_PREFIX, CHECKSUM_HEX_LENGTH)
 * - 형식 버전 SSoT 일관성 (CURRENT_FORMAT_VERSION ↔ TypenFormatVersion.CURRENT)
 *
 * @see TypenFormat
 */
class TypenFormatTest {

    @Test
    fun `EXTENSION should be typen`() {
        // When
        val extension = TypenFormat.EXTENSION

        // Then
        assertThat(extension).isEqualTo("typen")
    }

    @Test
    fun `EXTENSION_WITH_DOT should be dot typen`() {
        // When
        val extensionWithDot = TypenFormat.EXTENSION_WITH_DOT

        // Then
        assertThat(extensionWithDot).isEqualTo(".typen")
    }

    @Test
    fun `MIME_TYPE should match RFC 6838 vendor tree`() {
        // When
        val mimeType = TypenFormat.MIME_TYPE

        // Then
        assertThat(mimeType).isEqualTo("application/vnd.typen.document+zip")
    }

    @Test
    fun `MIMETYPE_ENTRY_NAME should be lowercase mimetype`() {
        // When
        val name = TypenFormat.MIMETYPE_ENTRY_NAME

        // Then
        assertThat(name).isEqualTo("mimetype")
    }

    @Test
    fun `MANIFEST_ENTRY_NAME should be manifest dot json`() {
        // When
        val name = TypenFormat.MANIFEST_ENTRY_NAME

        // Then
        assertThat(name).isEqualTo("manifest.json")
    }

    @Test
    fun `DOCUMENT_ENTRY_NAME should be document dot json`() {
        // When
        val name = TypenFormat.DOCUMENT_ENTRY_NAME

        // Then
        assertThat(name).isEqualTo("document.json")
    }

    @Test
    fun `MEDIA_DIRECTORY_PREFIX should end with slash`() {
        // When
        val prefix = TypenFormat.MEDIA_DIRECTORY_PREFIX

        // Then
        assertThat(prefix).isEqualTo("media/")
        assertThat(prefix.endsWith("/")).isTrue()
    }

    @Test
    fun `FORMAT_IDENTIFIER should be typen`() {
        // When
        val identifier = TypenFormat.FORMAT_IDENTIFIER

        // Then
        assertThat(identifier).isEqualTo("typen")
    }

    @Test
    fun `CHECKSUM_ALGORITHM_PREFIX should be sha256 colon and HEX_LENGTH should be 64`() {
        // When
        val prefix = TypenFormat.CHECKSUM_ALGORITHM_PREFIX
        val hexLength = TypenFormat.CHECKSUM_HEX_LENGTH

        // Then
        assertThat(prefix).isEqualTo("sha256:")
        assertThat(hexLength).isEqualTo(64)
    }

    @Test
    fun `CURRENT_FORMAT_VERSION should equal TypenFormatVersion CURRENT`() {
        // When
        val current = TypenFormat.CURRENT_FORMAT_VERSION

        // Then
        assertThat(current).isEqualTo(TypenFormatVersion.CURRENT)
    }
}
