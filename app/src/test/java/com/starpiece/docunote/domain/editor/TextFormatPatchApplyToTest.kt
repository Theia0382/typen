package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.TextFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [TextFormatPatch.applyTo] 단위 테스트.
 *
 * # 검증 매트릭스
 *
 * | 시나리오 | patch field | base field | 기대 결과 |
 * |---------|-----------|-----------|----------|
 * | single non-null | bold=true | bold=false | bold=true |
 * | null field 보존 | bold=null | bold=true | bold=true (보존) |
 * | 여러 field 동시 적용 | bold+italic | default | bold+italic |
 * | 전체 field non-null | 모든 field | default | 모든 field 교체 |
 * | 완전 null patch (no-op) | 모든 null | default | default (변경 없음) |
 * | fontFamily 변경 | SERIF | SANS_SERIF | SERIF |
 * | fontSize 변경 | 48 | 22 | 48 |
 * | color 변경 | RED | BLACK | RED |
 *
 * @see TextFormatPatch
 * @see TextFormat
 */
class TextFormatPatchApplyToTest {

    // =================================================================================
    // 단일 field 변경
    // =================================================================================

    @Test
    fun `bold=true patch — base bold 변경`() {
        val patch = TextFormatPatch(bold = true)
        val base = TextFormat() // bold=false

        val result = patch.applyTo(base)

        assertTrue("bold must be changed to true", result.bold)
        // 나머지 field 보존
        assertEquals(base.fontFamily, result.fontFamily)
        assertEquals(base.fontSize, result.fontSize)
        assertEquals(base.italic, result.italic)
        assertEquals(base.underline, result.underline)
        assertEquals(base.strikethrough, result.strikethrough)
        assertEquals(base.color, result.color)
    }

    @Test
    fun `italic=true patch — base italic 변경`() {
        val patch = TextFormatPatch(italic = true)
        val base = TextFormat()

        val result = patch.applyTo(base)

        assertTrue("italic must be changed to true", result.italic)
        assertFalse("bold must remain false", result.bold)
    }

    @Test
    fun `underline=true patch — base underline 변경`() {
        val patch = TextFormatPatch(underline = true)
        val base = TextFormat()

        val result = patch.applyTo(base)

        assertTrue(result.underline)
        assertFalse(result.bold)
        assertFalse(result.italic)
    }

    @Test
    fun `strikethrough=true patch — base strikethrough 변경`() {
        val patch = TextFormatPatch(strikethrough = true)
        val base = TextFormat()

        val result = patch.applyTo(base)

        assertTrue(result.strikethrough)
    }

    @Test
    fun `fontFamily=SERIF patch — base fontFamily 변경`() {
        val patch = TextFormatPatch(fontFamily = FontFamily.SERIF)
        val base = TextFormat() // SANS_SERIF

        val result = patch.applyTo(base)

        assertEquals(FontFamily.SERIF, result.fontFamily)
        assertEquals(base.fontSize, result.fontSize)
    }

    @Test
    fun `fontSize=48 patch — base fontSize 변경`() {
        val patch = TextFormatPatch(fontSize = 48) // 24pt
        val base = TextFormat() // fontSize=22 (11pt)

        val result = patch.applyTo(base)

        assertEquals(48, result.fontSize)
        assertEquals(base.fontFamily, result.fontFamily)
    }

    @Test
    fun `color 변경 patch — base color 변경`() {
        val red = 0xFFFF0000.toInt()
        val patch = TextFormatPatch(color = red)
        val base = TextFormat() // 0xFF000000 (검정)

        val result = patch.applyTo(base)

        assertEquals(red, result.color)
        assertEquals(base.fontSize, result.fontSize)
    }

    // =================================================================================
    // null field 보존
    // =================================================================================

    @Test
    fun `null field — base 값 보존`() {
        val patch = TextFormatPatch(bold = true) // 나머지 모두 null
        val base = TextFormat(
            fontFamily = FontFamily.MONOSPACE,
            fontSize = 44,
            bold = false,
            italic = true,
            underline = true,
            strikethrough = true,
            color = 0xFF00FF00.toInt()
        )

        val result = patch.applyTo(base)

        // bold 만 변경
        assertTrue(result.bold)
        // 나머지 보존
        assertEquals(FontFamily.MONOSPACE, result.fontFamily)
        assertEquals(44, result.fontSize)
        assertTrue(result.italic)
        assertTrue(result.underline)
        assertTrue(result.strikethrough)
        assertEquals(0xFF00FF00.toInt(), result.color)
    }

    // =================================================================================
    // 여러 field 동시 적용
    // =================================================================================

    @Test
    fun `bold + italic 동시 적용`() {
        val patch = TextFormatPatch(bold = true, italic = true)
        val base = TextFormat()

        val result = patch.applyTo(base)

        assertTrue(result.bold)
        assertTrue(result.italic)
        assertFalse(result.underline)
        assertFalse(result.strikethrough)
    }

    @Test
    fun `fontFamily + fontSize + color 동시 적용`() {
        val patch = TextFormatPatch(
            fontFamily = FontFamily.SERIF,
            fontSize = 36,
            color = 0xFF0000FF.toInt()
        )
        val base = TextFormat()

        val result = patch.applyTo(base)

        assertEquals(FontFamily.SERIF, result.fontFamily)
        assertEquals(36, result.fontSize)
        assertEquals(0xFF0000FF.toInt(), result.color)
        // 나머지 보존
        assertFalse(result.bold)
        assertFalse(result.italic)
    }

    // =================================================================================
    // 전체 field non-null — 완전 교체
    // =================================================================================

    @Test
    fun `전체 field non-null — base 완전 교체`() {
        val patch = TextFormatPatch(
            fontFamily = FontFamily.MONOSPACE,
            fontSize = 100,
            bold = true,
            italic = true,
            underline = true,
            strikethrough = true,
            color = 0xFFABCDEF.toInt()
        )
        val base = TextFormat() // default 값

        val result = patch.applyTo(base)

        assertEquals(FontFamily.MONOSPACE, result.fontFamily)
        assertEquals(100, result.fontSize)
        assertTrue(result.bold)
        assertTrue(result.italic)
        assertTrue(result.underline)
        assertTrue(result.strikethrough)
        assertEquals(0xFFABCDEF.toInt(), result.color)
    }

    // =================================================================================
    // 완전 null patch (no-op)
    // =================================================================================

    @Test
    fun `전체 null patch — base 변경 없음 (no-op)`() {
        val patch = TextFormatPatch() // 모든 field null
        val base = TextFormat(
            fontFamily = FontFamily.SERIF,
            fontSize = 44,
            bold = true,
            italic = true,
            underline = true,
            strikethrough = true,
            color = 0xFF123456.toInt()
        )

        val result = patch.applyTo(base)

        assertEquals(
            "No-op patch must return base unchanged",
            base,
            result
        )
    }

    // =================================================================================
    // 값 해제 (false 로 변경)
    // =================================================================================

    @Test
    fun `bold=false patch — 기존 bold=true 를 해제`() {
        val patch = TextFormatPatch(bold = false)
        val base = TextFormat(bold = true)

        val result = patch.applyTo(base)

        assertFalse("bold must be changed to false", result.bold)
    }

    @Test
    fun `italic=false patch — 기존 italic=true 를 해제`() {
        val patch = TextFormatPatch(italic = false)
        val base = TextFormat(italic = true)

        val result = patch.applyTo(base)

        assertFalse(result.italic)
    }

    // =================================================================================
    // 경계 케이스 — fontSize 최소/최대
    // =================================================================================

    @Test
    fun `fontSize=1 (최소값) patch 적용`() {
        val patch = TextFormatPatch(fontSize = 1) // 0.5pt
        val base = TextFormat(fontSize = 22) // 11pt

        val result = patch.applyTo(base)

        assertEquals(1, result.fontSize)
    }

    @Test
    fun `fontSize=큰값 patch 적용`() {
        val patch = TextFormatPatch(fontSize = 9999)
        val base = TextFormat()

        val result = patch.applyTo(base)

        assertEquals(9999, result.fontSize)
    }

    // =================================================================================
    // 멱등성 — 같은 patch 2회 적용
    // =================================================================================

    @Test
    fun `같은 patch 2회 적용 — 멱등성`() {
        val patch = TextFormatPatch(bold = true, italic = true)
        val base = TextFormat()

        val result1 = patch.applyTo(base)
        val result2 = patch.applyTo(result1)

        assertEquals(
            "Applying same patch twice must be idempotent",
            result1,
            result2
        )
    }
}
