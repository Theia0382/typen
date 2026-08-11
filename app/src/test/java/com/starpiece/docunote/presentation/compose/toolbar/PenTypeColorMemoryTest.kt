package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.runtime.saveable.SaverScope
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.HighlighterColors
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [PenTypeColorMemory] + [resolvePenConfigChange] 단위 테스트 (D13=C).
 *
 * 기억/복원/ERASER 무시/기본값/Saver 왕복 + `resolvePenConfigChange` 4명제를 검증한다.
 */
class PenTypeColorMemoryTest : BaseTest() {

    // ========================================
    // default()
    // ========================================

    @Test
    fun `default memory matches factory defaults`() {
        val memory = PenTypeColorMemory.default()

        assertEquals("penColor should match PenConfig#default color", PenConfig.default().color, memory.penColor)
        assertEquals(
            "pressurePenColor should match PenConfig#pressurePen default color",
            PenConfig.pressurePen().color,
            memory.pressurePenColor
        )
        assertEquals("highlighterColor should match HighlighterColors.YELLOW", HighlighterColors.YELLOW, memory.highlighterColor)
    }

    // ========================================
    // 기억 / 복원 (colorFor / remembering)
    // ========================================

    @Test
    fun `remembering PEN color updates penColor only`() {
        val memory = PenTypeColorMemory.default()
        val red = 0xFFFF0000.toInt()

        val updated = memory.remembering(PenType.PEN, red)

        assertEquals("penColor should be remembered", red, updated.colorFor(PenType.PEN))
        assertEquals(
            "pressurePenColor should remain unchanged",
            memory.pressurePenColor,
            updated.colorFor(PenType.PRESSURE_PEN)
        )
        assertEquals(
            "highlighterColor should remain unchanged",
            memory.highlighterColor,
            updated.colorFor(PenType.HIGHLIGHTER)
        )
    }

    @Test
    fun `remembering PRESSURE_PEN color updates pressurePenColor only`() {
        val memory = PenTypeColorMemory.default()
        val blue = 0xFF0000FF.toInt()

        val updated = memory.remembering(PenType.PRESSURE_PEN, blue)

        assertEquals(blue, updated.colorFor(PenType.PRESSURE_PEN))
        assertEquals(memory.penColor, updated.colorFor(PenType.PEN))
    }

    @Test
    fun `remembering HIGHLIGHTER color updates highlighterColor only`() {
        val memory = PenTypeColorMemory.default()
        val green = HighlighterColors.GREEN

        val updated = memory.remembering(PenType.HIGHLIGHTER, green)

        assertEquals(green, updated.colorFor(PenType.HIGHLIGHTER))
        assertEquals(memory.penColor, updated.colorFor(PenType.PEN))
    }

    // ========================================
    // ERASER 무시
    // ========================================

    @Test
    fun `colorFor ERASER is null`() {
        val memory = PenTypeColorMemory.default()

        assertNull("ERASER has no held color", memory.colorFor(PenType.ERASER))
    }

    @Test
    fun `remembering ERASER color is a no-op`() {
        val memory = PenTypeColorMemory.default()

        val updated = memory.remembering(PenType.ERASER, 0xFF123456.toInt())

        assertEquals("ERASER remembering must not mutate memory", memory, updated)
    }

    // ========================================
    // Saver 왕복
    // ========================================

    @Test
    fun `Saver round-trips memory state`() {
        val memory = PenTypeColorMemory(
            penColor = 0xFF111111.toInt(),
            pressurePenColor = 0xFF222222.toInt(),
            highlighterColor = 0xFF333333.toInt()
        )

        val scope = SaverScope { true }
        val saved = PenTypeColorMemory.Saver.run { with(scope) { save(memory) } }
        val restored = PenTypeColorMemory.Saver.restore(saved!!)

        assertEquals("Saver round-trip should preserve state", memory, restored)
    }

    // ========================================
    // resolvePenConfigChange — 4명제
    // ========================================

    @Test
    fun `resolvePenConfigChange same type color change updates memory and keeps config`() {
        val old = PenConfig.default()
        val newColor = 0xFFAA00AA.toInt()
        val incoming = old.withColor(newColor)
        val memory = PenTypeColorMemory.default()

        val (resultConfig, resultMemory) = resolvePenConfigChange(old, incoming, memory)

        assertEquals("Config should pass through unchanged for same-type color edit", incoming, resultConfig)
        assertEquals("Memory should record the new color for PEN", newColor, resultMemory.colorFor(PenType.PEN))
    }

    @Test
    fun `resolvePenConfigChange type switch restores remembered color`() {
        val old = PenConfig.default()
        val rememberedHighlighterColor = HighlighterColors.PINK
        val memory = PenTypeColorMemory.default().remembering(PenType.HIGHLIGHTER, rememberedHighlighterColor)
        val incoming = old.withPenType(PenType.HIGHLIGHTER)

        val (resultConfig, resultMemory) = resolvePenConfigChange(old, incoming, memory)

        assertEquals(
            "Type switch should restore the remembered color for the new type",
            rememberedHighlighterColor,
            resultConfig.color
        )
        assertEquals("Memory should be unchanged by a type switch", memory, resultMemory)
    }

    @Test
    fun `resolvePenConfigChange ERASER round trip neither records nor restores`() {
        val old = PenConfig.default()
        val customPenColor = 0xFF654321.toInt()
        val memory = PenTypeColorMemory.default().remembering(PenType.PEN, customPenColor)

        // PEN -> ERASER: no color to apply, memory untouched.
        val toEraser = old.withPenType(PenType.ERASER)
        val (eraserConfig, memoryAfterEraser) = resolvePenConfigChange(old, toEraser, memory)
        assertEquals("ERASER switch should not alter memory", memory, memoryAfterEraser)

        // ERASER -> PEN: remembered PEN color should still be restored (untouched by the eraser visit).
        val backToPen = eraserConfig.withPenType(PenType.PEN)
        val (penConfig, memoryAfterReturn) = resolvePenConfigChange(eraserConfig, backToPen, memoryAfterEraser)
        assertEquals(
            "Returning from ERASER should restore the color remembered before the ERASER visit",
            customPenColor,
            penConfig.color
        )
        assertEquals("Memory should still be unchanged after the round trip", memory, memoryAfterReturn)
    }

    @Test
    fun `resolvePenConfigChange first switch to a type uses default() color`() {
        val old = PenConfig.default()
        val memory = PenTypeColorMemory.default()
        val incoming = old.withPenType(PenType.HIGHLIGHTER)

        val (resultConfig, _) = resolvePenConfigChange(old, incoming, memory)

        assertEquals(
            "First switch to HIGHLIGHTER should use the default() memory color",
            memory.colorFor(PenType.HIGHLIGHTER),
            resultConfig.color
        )
    }
}
