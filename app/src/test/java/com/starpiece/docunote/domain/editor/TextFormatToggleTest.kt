package com.starpiece.docunote.domain.editor

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 단위 테스트 — [TextFormatToggle.patch] (ADR-0187, ui-assembly Spec §12.2).
 *
 * 토글 하나가 패치의 필드 하나만 채우고 나머지는 `null`(보존)으로 두는지 — 기대 패치는 사람이
 * 적은 리터럴이다.
 */
class TextFormatToggleTest {

    @Test
    fun `bold toggle fills only the bold field`() {
        assertEquals(TextFormatPatch(bold = true), TextFormatToggle.BOLD.patch(true))
        assertEquals(TextFormatPatch(bold = false), TextFormatToggle.BOLD.patch(false))
    }

    @Test
    fun `italic toggle fills only the italic field`() {
        assertEquals(TextFormatPatch(italic = true), TextFormatToggle.ITALIC.patch(true))
        assertEquals(TextFormatPatch(italic = false), TextFormatToggle.ITALIC.patch(false))
    }

    @Test
    fun `underline toggle fills only the underline field`() {
        assertEquals(TextFormatPatch(underline = true), TextFormatToggle.UNDERLINE.patch(true))
        assertEquals(TextFormatPatch(underline = false), TextFormatToggle.UNDERLINE.patch(false))
    }

    @Test
    fun `strikethrough toggle fills only the strikethrough field`() {
        assertEquals(TextFormatPatch(strikethrough = true), TextFormatToggle.STRIKETHROUGH.patch(true))
        assertEquals(TextFormatPatch(strikethrough = false), TextFormatToggle.STRIKETHROUGH.patch(false))
    }

    @Test
    fun `every toggle patch leaves font family size and color unset`() {
        for (toggle in TextFormatToggle.entries) {
            val patch = toggle.patch(true)
            assertEquals("$toggle fontFamily", null, patch.fontFamily)
            assertEquals("$toggle fontSize", null, patch.fontSize)
            assertEquals("$toggle color", null, patch.color)
        }
    }
}
