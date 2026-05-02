package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.version.DnoteFormatVersion
import org.junit.Test

/**
 * [DnoteFormat] 단위 테스트.
 *
 * .dnote 파일 형식의 모든 식별 상수가 명세대로 정의되어 있는지 검증합니다.
 * 본 테스트는 SSoT 변경 감지 안전망 역할을 합니다 — 상수 변경 시 명시적
 * 의도가 있어야 통과합니다.
 *
 * 테스트 범위:
 * - 파일 확장자 (EXTENSION, EXTENSION_WITH_DOT)
 * - MIME 타입 (RFC 6838 vendor tree)
 * - ZIP entry 명명 (mimetype, manifest.json, document.json, media/)
 * - manifest 식별자 (FORMAT_IDENTIFIER)
 * - 체크섬 (CHECKSUM_ALGORITHM_PREFIX, CHECKSUM_HEX_LENGTH)
 * - 형식 버전 SSoT 일관성 (CURRENT_FORMAT_VERSION ↔ DnoteFormatVersion.CURRENT)
 *
 * @see DnoteFormat
 */
class DnoteFormatTest {

    @Test
    fun `EXTENSION should be dnote`() {
        // When
        val extension = DnoteFormat.EXTENSION

        // Then
        assertThat(extension).isEqualTo("dnote")
    }

    @Test
    fun `EXTENSION_WITH_DOT should be dot dnote`() {
        // When
        val extensionWithDot = DnoteFormat.EXTENSION_WITH_DOT

        // Then
        assertThat(extensionWithDot).isEqualTo(".dnote")
    }

    @Test
    fun `MIME_TYPE should match RFC 6838 vendor tree`() {
        // When
        val mimeType = DnoteFormat.MIME_TYPE

        // Then
        assertThat(mimeType).isEqualTo("application/vnd.docunote.document+zip")
    }

    @Test
    fun `MIMETYPE_ENTRY_NAME should be lowercase mimetype`() {
        // When
        val name = DnoteFormat.MIMETYPE_ENTRY_NAME

        // Then
        assertThat(name).isEqualTo("mimetype")
    }

    @Test
    fun `MANIFEST_ENTRY_NAME should be manifest dot json`() {
        // When
        val name = DnoteFormat.MANIFEST_ENTRY_NAME

        // Then
        assertThat(name).isEqualTo("manifest.json")
    }

    @Test
    fun `DOCUMENT_ENTRY_NAME should be document dot json`() {
        // When
        val name = DnoteFormat.DOCUMENT_ENTRY_NAME

        // Then
        assertThat(name).isEqualTo("document.json")
    }

    @Test
    fun `MEDIA_DIRECTORY_PREFIX should end with slash`() {
        // When
        val prefix = DnoteFormat.MEDIA_DIRECTORY_PREFIX

        // Then
        assertThat(prefix).isEqualTo("media/")
        assertThat(prefix.endsWith("/")).isTrue()
    }

    @Test
    fun `FORMAT_IDENTIFIER should be dnote`() {
        // When
        val identifier = DnoteFormat.FORMAT_IDENTIFIER

        // Then
        assertThat(identifier).isEqualTo("dnote")
    }

    @Test
    fun `CHECKSUM_ALGORITHM_PREFIX should be sha256 colon and HEX_LENGTH should be 64`() {
        // When
        val prefix = DnoteFormat.CHECKSUM_ALGORITHM_PREFIX
        val hexLength = DnoteFormat.CHECKSUM_HEX_LENGTH

        // Then
        assertThat(prefix).isEqualTo("sha256:")
        assertThat(hexLength).isEqualTo(64)
    }

    @Test
    fun `CURRENT_FORMAT_VERSION should equal DnoteFormatVersion CURRENT`() {
        // When
        val current = DnoteFormat.CURRENT_FORMAT_VERSION

        // Then
        assertThat(current).isEqualTo(DnoteFormatVersion.CURRENT)
    }
}
