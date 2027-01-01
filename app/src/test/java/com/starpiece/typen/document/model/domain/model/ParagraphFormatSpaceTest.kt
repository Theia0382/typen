package com.starpiece.typen.document.model.domain.model

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.TextAlignment
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * [ParagraphFormat] 의 spaceBefore / spaceAfter 필드 단위 테스트 .
 *
 * 검증 항목:
 * - 기본값 0L 검증
 * - 직렬화 / 역직렬화 시 spaceBefore / spaceAfter 포함 확인
 * - spaceBefore / spaceAfter 없는 JSON 역직렬화 시 기본값 0L fallback 검증
 * - copy 시 spaceBefore / spaceAfter 보존 / 변경 검증
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class ParagraphFormatSpaceTest {

    private val json = Json {
        ignoreUnknownKeys = true
    }

    // ========================================================================
    // 기본값 검증
    // ========================================================================

    @Test
    fun `spaceBefore defaults to 0L`() {
        val format = ParagraphFormat()
        assertThat(format.spaceBefore.value).isEqualTo(0L)
    }

    @Test
    fun `spaceAfter defaults to 0L`() {
        val format = ParagraphFormat()
        assertThat(format.spaceAfter.value).isEqualTo(0L)
    }

    @Test
    fun `spaceBefore and spaceAfter can be set to custom values`() {
        val format = ParagraphFormat(spaceBefore = Emu(114_300L), spaceAfter = Emu(57_150L))
        assertThat(format.spaceBefore.value).isEqualTo(114_300L)
        assertThat(format.spaceAfter.value).isEqualTo(57_150L)
    }

    // ========================================================================
    // 직렬화 / 역직렬화
    // ========================================================================

    @Test
    fun `serialization includes spaceBefore and spaceAfter`() {
        val format = ParagraphFormat(spaceBefore = Emu(100_000L), spaceAfter = Emu(200_000L))
        val jsonStr = json.encodeToString(format)
        assertThat(jsonStr).contains("\"spaceBefore\"")
        assertThat(jsonStr).contains("\"spaceAfter\"")
        assertThat(jsonStr).contains("100000")
        assertThat(jsonStr).contains("200000")
    }

    @Test
    fun `roundtrip serialization preserves spaceBefore and spaceAfter`() {
        val original = ParagraphFormat(
            alignment = TextAlignment.CENTER,
            leftIndent = Emu(50_000L),
            spaceBefore = Emu(114_300L),
            spaceAfter = Emu(57_150L),
            lineSpacing = 1.5f
        )
        val jsonStr = json.encodeToString(original)
        val restored = json.decodeFromString<ParagraphFormat>(jsonStr)
        assertThat(restored).isEqualTo(original)
    }

    @Test
    fun `deserialization without spaceBefore and spaceAfter falls back to 0L`() {
        // 이전 버전 .typen JSON (spaceBefore / spaceAfter 필드 없음) 호환성 검증
        val legacyJson = """{"alignment":"LEFT","leftIndent":0,"rightIndent":0,"firstLineIndent":0,"lineSpacing":1.0}"""
        val format = json.decodeFromString<ParagraphFormat>(legacyJson)
        assertThat(format.spaceBefore.value).isEqualTo(0L)
        assertThat(format.spaceAfter.value).isEqualTo(0L)
    }

    @Test
    fun `deserialization with only spaceBefore falls back spaceAfter to 0L`() {
        val partialJson = """{"alignment":"LEFT","leftIndent":0,"rightIndent":0,"firstLineIndent":0,"lineSpacing":1.0,"spaceBefore":100000}"""
        val format = json.decodeFromString<ParagraphFormat>(partialJson)
        assertThat(format.spaceBefore.value).isEqualTo(100_000L)
        assertThat(format.spaceAfter.value).isEqualTo(0L)
    }

    // ========================================================================
    // copy 검증
    // ========================================================================

    @Test
    fun `copy preserves spaceBefore and spaceAfter when not overridden`() {
        val original = ParagraphFormat(spaceBefore = Emu(114_300L), spaceAfter = Emu(57_150L))
        val copied = original.copy(alignment = TextAlignment.RIGHT)
        assertThat(copied.spaceBefore.value).isEqualTo(114_300L)
        assertThat(copied.spaceAfter.value).isEqualTo(57_150L)
        assertThat(copied.alignment).isEqualTo(TextAlignment.RIGHT)
    }

    @Test
    fun `copy can override spaceBefore and spaceAfter`() {
        val original = ParagraphFormat(spaceBefore = Emu(114_300L), spaceAfter = Emu(57_150L))
        val copied = original.copy(spaceBefore = Emu(0L), spaceAfter = Emu(228_600L))
        assertThat(copied.spaceBefore.value).isEqualTo(0L)
        assertThat(copied.spaceAfter.value).isEqualTo(228_600L)
    }

    // ========================================================================
    // data class equals / hashCode
    // ========================================================================

    @Test
    fun `ParagraphFormat equality includes spaceBefore and spaceAfter`() {
        val a = ParagraphFormat(spaceBefore = Emu(100L), spaceAfter = Emu(200L))
        val b = ParagraphFormat(spaceBefore = Emu(100L), spaceAfter = Emu(200L))
        val c = ParagraphFormat(spaceBefore = Emu(100L), spaceAfter = Emu(300L))
        assertThat(a).isEqualTo(b)
        assertThat(a).isNotEqualTo(c)
    }
}
