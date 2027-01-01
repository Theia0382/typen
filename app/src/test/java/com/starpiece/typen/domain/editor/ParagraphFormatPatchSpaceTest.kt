package com.starpiece.typen.domain.editor

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.TextAlignment
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test

/**
 * [ParagraphFormatPatch] 의 spaceBefore / spaceAfter 필드 단위 테스트 .
 *
 * 검증 항목:
 * - 기본값 null 검증
 * - spaceBefore / spaceAfter patch 적용 시 ParagraphFormat 변경 확인
 * - null patch (no-op) 시 기존 값 보존 확인
 * - 다른 필드와의 조합 적용 검증
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class ParagraphFormatPatchSpaceTest : BaseTest() {

    /**
     * ParagraphFormatPatch 적용 — Formatting.applyParagraphFormatPatch 와 동일 로직.
     * (private 메서드이므로 테스트용으로 재현)
     */
    private fun applyPatch(
        format: ParagraphFormat,
        patch: ParagraphFormatPatch
    ): ParagraphFormat = format.copy(
        alignment = patch.alignment ?: format.alignment,
        leftIndent = patch.leftIndent.let { if (it == null) format.leftIndent else Emu(it.value) },
        rightIndent = patch.rightIndent.let { if (it == null) format.rightIndent else Emu(it.value) },
        firstLineIndent = patch.firstLineIndent.let { if (it == null) format.firstLineIndent else Emu(it.value) },
        lineSpacing = patch.lineSpacing ?: format.lineSpacing,
        spaceBefore = patch.spaceBefore.let { if (it == null) format.spaceBefore else Emu(it.value) },
        spaceAfter = patch.spaceAfter.let { if (it == null) format.spaceAfter else Emu(it.value) }
    )

    // ========================================================================
    // 기본값 검증
    // ========================================================================

    @Test
    fun `spaceBefore defaults to null`() {
        val patch = ParagraphFormatPatch()
        assertThat(patch.spaceBefore).isNull()
    }

    @Test
    fun `spaceAfter defaults to null`() {
        val patch = ParagraphFormatPatch()
        assertThat(patch.spaceAfter).isNull()
    }

    // ========================================================================
    // patch 적용 검증
    // ========================================================================

    @Test
    fun `apply spaceBefore patch changes format spaceBefore`() {
        val format = ParagraphFormat(spaceBefore = Emu(0L))
        val patch = ParagraphFormatPatch(spaceBefore = Emu(114_300L))
        val result = applyPatch(format, patch)
        assertThat(result.spaceBefore.value).isEqualTo(114_300L)
        assertThat(result.spaceAfter.value).isEqualTo(0L) // 미변경
    }

    @Test
    fun `apply spaceAfter patch changes format spaceAfter`() {
        val format = ParagraphFormat(spaceAfter = Emu(0L))
        val patch = ParagraphFormatPatch(spaceAfter = Emu(57_150L))
        val result = applyPatch(format, patch)
        assertThat(result.spaceAfter.value).isEqualTo(57_150L)
        assertThat(result.spaceBefore.value).isEqualTo(0L) // 미변경
    }

    @Test
    fun `apply both spaceBefore and spaceAfter patch`() {
        val format = ParagraphFormat()
        val patch = ParagraphFormatPatch(spaceBefore = Emu(100_000L), spaceAfter = Emu(200_000L))
        val result = applyPatch(format, patch)
        assertThat(result.spaceBefore.value).isEqualTo(100_000L)
        assertThat(result.spaceAfter.value).isEqualTo(200_000L)
    }

    // ========================================================================
    // null patch (no-op) 검증
    // ========================================================================

    @Test
    fun `null spaceBefore patch preserves existing value`() {
        val format = ParagraphFormat(spaceBefore = Emu(114_300L))
        val patch = ParagraphFormatPatch(alignment = TextAlignment.CENTER)
        val result = applyPatch(format, patch)
        assertThat(result.spaceBefore.value).isEqualTo(114_300L)
        assertThat(result.alignment).isEqualTo(TextAlignment.CENTER)
    }

    @Test
    fun `null spaceAfter patch preserves existing value`() {
        val format = ParagraphFormat(spaceAfter = Emu(57_150L))
        val patch = ParagraphFormatPatch(lineSpacing = 2.0f)
        val result = applyPatch(format, patch)
        assertThat(result.spaceAfter.value).isEqualTo(57_150L)
        assertThat(result.lineSpacing).isEqualTo(2.0f)
    }

    @Test
    fun `completely empty patch preserves all values including spaceBefore and spaceAfter`() {
        val format = ParagraphFormat(
            alignment = TextAlignment.RIGHT,
            leftIndent = Emu(50_000L),
            spaceBefore = Emu(100_000L),
            spaceAfter = Emu(200_000L),
            lineSpacing = 1.5f
        )
        val patch = ParagraphFormatPatch()
        val result = applyPatch(format, patch)
        assertThat(result).isEqualTo(format)
    }

    // ========================================================================
    // 조합 적용 검증
    // ========================================================================

    @Test
    fun `patch with spaceBefore and alignment changes both`() {
        val format = ParagraphFormat()
        val patch = ParagraphFormatPatch(
            alignment = TextAlignment.JUSTIFY,
            spaceBefore = Emu(228_600L)
        )
        val result = applyPatch(format, patch)
        assertThat(result.alignment).isEqualTo(TextAlignment.JUSTIFY)
        assertThat(result.spaceBefore.value).isEqualTo(228_600L)
        assertThat(result.spaceAfter.value).isEqualTo(0L) // 기본값 보존
    }

    @Test
    fun `patch can set spaceBefore to 0L from non-zero`() {
        val format = ParagraphFormat(spaceBefore = Emu(114_300L))
        val patch = ParagraphFormatPatch(spaceBefore = Emu(0L))
        val result = applyPatch(format, patch)
        assertThat(result.spaceBefore.value).isEqualTo(0L)
    }
}
