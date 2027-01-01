package com.starpiece.typen.presentation.compose.toolbar

import androidx.compose.runtime.saveable.SaverScope
import com.starpiece.typen.document.model.domain.stroke.HighlighterColors
import com.starpiece.typen.document.PenType
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.handwriting.model.PenConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.starpiece.typen.document.Pt

/**
 * [PenToolMemory] + [resolvePenConfigChange] 단위 테스트 — 도구별 마지막 색 · 두께 기억.
 *
 * 색 기억(기억/복원/ERASER 무색/기본값/Saver 왕복 + `resolvePenConfigChange` 4명제)과 두께 기억(4도구 전환 복원 ·
 * 필압 스위치 유지 · 기본 두께 · 옛 3항목 Bundle 복원)을 검증한다.
 */
class PenToolMemoryTest : BaseTest() {

    // ========================================
    // default()
    // ========================================

    /**
     * "초기 기억색이 무엇인가" 는 독립 리터럴로 봉인한다 — 기대값을 production 표현식
     * (`PenConfig.default().color` 등)으로 재유도하면 양쪽이 함께 움직여 판별력이 0 이다.
     * 손전사 리터럴이라 factory 기본값이 바뀌면 이 테스트가 그 사실을 알린다.
     */
    @Test
    fun `default memory matches factory defaults`() {
        val memory = PenToolMemory.default()

        assertEquals("PEN 초기 기억색은 검정이다", 0xFF000000.toInt(), memory.penColor)
        assertEquals("PRESSURE_PEN 초기 기억색은 검정이다", 0xFF000000.toInt(), memory.pressurePenColor)
        assertEquals("HIGHLIGHTER 초기 기억색은 반투명 노랑이다", 0x80FFFF00.toInt(), memory.highlighterColor)
    }

    /** 위 리터럴이 각 factory 기본값과 실제로 같은 값임을 SSoT 드리프트 축으로 함께 pin 한다. */
    @Test
    fun `default memory fields are derived from the pen factories`() {
        val memory = PenToolMemory.default()

        assertEquals(PenConfig.default().color, memory.penColor)
        assertEquals(PenConfig.pressurePen().color, memory.pressurePenColor)
        assertEquals(PenConfig.highlighter().color, memory.highlighterColor)
        assertEquals(
            "highlighter factory 기본 인자는 HighlighterColors.YELLOW 다",
            HighlighterColors.YELLOW,
            PenConfig.highlighter().color
        )
    }

    // ========================================
    // 기억 / 복원 (colorFor / remembering)
    // ========================================

    @Test
    fun `remembering PEN color updates penColor only`() {
        val memory = PenToolMemory.default()
        val red = 0xFFFF0000.toInt()

        val updated = memory.remembering(PenConfig.default().withColor(red))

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
        val memory = PenToolMemory.default()
        val blue = 0xFF0000FF.toInt()

        val updated = memory.remembering(PenConfig.pressurePen(blue))

        assertEquals(blue, updated.colorFor(PenType.PRESSURE_PEN))
        assertEquals(memory.penColor, updated.colorFor(PenType.PEN))
    }

    @Test
    fun `remembering HIGHLIGHTER color updates highlighterColor only`() {
        val memory = PenToolMemory.default()
        val green = HighlighterColors.GREEN

        val updated = memory.remembering(PenConfig.highlighter(green))

        assertEquals(green, updated.colorFor(PenType.HIGHLIGHTER))
        assertEquals(memory.penColor, updated.colorFor(PenType.PEN))
    }

    // ========================================
    // ERASER 무시
    // ========================================

    @Test
    fun `colorFor ERASER is null`() {
        val memory = PenToolMemory.default()

        assertNull("ERASER has no held color", memory.colorFor(PenType.ERASER))
    }

    @Test
    fun `remembering ERASER never records a color`() {
        val memory = PenToolMemory.default()

        // 지우개 기본 크기(기억된 크기와 같음)에 색만 다른 설정 — 기록할 것이 없다.
        val updated = memory.remembering(PenConfig.eraser().withColor(0xFF123456.toInt()))

        assertEquals("ERASER remembering must not mutate memory", memory, updated)
    }

    // ========================================
    // Saver 왕복
    // ========================================

    @Test
    fun `Saver round-trips memory state`() {
        val memory = PenToolMemory(
            penColor = 0xFF111111.toInt(),
            pressurePenColor = 0xFF222222.toInt(),
            highlighterColor = 0xFF333333.toInt(),
            penWidth = Pt(3f),
            pressurePenWidth = Pt(4f),
            highlighterWidth = Pt(5f),
            eraserWidth = Pt(6f)
        )

        val scope = SaverScope { true }
        val saved = PenToolMemory.Saver.run { with(scope) { save(memory) } }
        val restored = PenToolMemory.Saver.restore(saved!!)

        assertEquals("Saver round-trip should preserve state", memory, restored)
    }

    /**
     * 저장 항목 수가 늘어난 뒤 구버전 Bundle 이 복원되는 앱 업데이트 경계에서, 결손 인덱스는
     * 예외 대신 [PenToolMemory.default] 값으로 폴백한다 (형제 `PenConfigSaver` 와 동일
     * 견고성 규약).
     */
    @Test
    fun `Saver restore falls back to defaults on undersized list`() {
        val shortList = listOf(0xFF111111.toInt())

        val restored = PenToolMemory.Saver.restore(shortList)

        val default = PenToolMemory.default()
        assertEquals("저장된 인덱스 0 은 그대로 복원된다", 0xFF111111.toInt(), restored?.penColor)
        assertEquals("결손 인덱스는 기본값 폴백", default.pressurePenColor, restored?.pressurePenColor)
        assertEquals("결손 인덱스는 기본값 폴백", default.highlighterColor, restored?.highlighterColor)
    }

    /** 빈 리스트는 전 필드 기본값으로 수렴한다. */
    @Test
    fun `Saver restore falls back to full defaults on empty list`() {
        val restored = PenToolMemory.Saver.restore(emptyList<Any>())

        assertEquals(PenToolMemory.default(), restored)
    }

    // ========================================
    // resolvePenConfigChange — 4명제
    // ========================================

    @Test
    fun `resolvePenConfigChange same type color change updates memory and keeps config`() {
        val old = PenConfig.default()
        val newColor = 0xFFAA00AA.toInt()
        val incoming = old.withColor(newColor)
        val memory = PenToolMemory.default()

        val (resultConfig, resultMemory) = resolvePenConfigChange(old, incoming, memory)

        assertEquals("Config should pass through unchanged for same-type color edit", incoming, resultConfig)
        assertEquals("Memory should record the new color for PEN", newColor, resultMemory.colorFor(PenType.PEN))
    }

    @Test
    fun `resolvePenConfigChange type switch restores remembered color`() {
        val old = PenConfig.default()
        val rememberedHighlighterColor = HighlighterColors.PINK
        val memory = PenToolMemory.default().remembering(PenConfig.highlighter(rememberedHighlighterColor))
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
    fun `resolvePenConfigChange ERASER round trip neither records nor restores a color`() {
        val old = PenConfig.default()
        val customPenColor = 0xFF654321.toInt()
        val memory = PenToolMemory.default().remembering(PenConfig.default().withColor(customPenColor))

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
        val memory = PenToolMemory.default()
        val incoming = old.withPenType(PenType.HIGHLIGHTER)

        val (resultConfig, _) = resolvePenConfigChange(old, incoming, memory)

        assertEquals(
            "First switch to HIGHLIGHTER should use the default() memory color",
            memory.colorFor(PenType.HIGHLIGHTER),
            resultConfig.color
        )
    }

    // ========================================
    // 도구별 두께 기억 — 4도구 모두 도구를 오가도 마지막 두께(지우개는 크기 값)가 돌아온다
    // ========================================

    /**
     * **G4-1** — 도구를 바꿨다 돌아오면 그 도구에서 마지막으로 쓴 두께가 돌아온다(4도구 모두). 펜 8pt → 형광펜 →
     * 펜 = 8, 지우개 크기 5 → 펜(여전히 8) → 지우개 = 5. 기대값은 손으로 정한 리터럴이다.
     */
    @Test
    fun `G4-1 tool switch restores the last width of each tool`() {
        var config = PenConfig.default()
        var memory = PenToolMemory.default()
        fun apply(incoming: PenConfig) {
            val (resolved, updated) = resolvePenConfigChange(config, incoming, memory)
            config = resolved
            memory = updated
        }

        apply(config.withWidth(Pt(8f)))
        apply(config.withPenType(PenType.HIGHLIGHTER))
        apply(config.withPenType(PenType.PEN))
        assertEquals("형광펜에 다녀와도 펜은 마지막 두께 8pt", Pt(8f), config.baseWidth)

        apply(config.withPenType(PenType.ERASER))
        apply(config.withWidth(Pt(5f)))
        apply(config.withPenType(PenType.PEN))
        assertEquals("지우개에 다녀와도 펜은 8pt", Pt(8f), config.baseWidth)
        apply(config.withPenType(PenType.ERASER))
        assertEquals("지우개는 마지막 크기 5", Pt(5f), config.baseWidth)
    }

    /**
     * **G4-1b (대조)** — 지우개 필압 반영 스위치는 도구를 바꿔도 유지된다(도구 전환 규칙이 덮어쓰지 않음).
     */
    @Test
    fun `G4-1b eraser pressure switch survives tool switches`() {
        var config = PenConfig.default().withPenType(PenType.ERASER).copy(eraserPressureEnabled = true)
        var memory = PenToolMemory.default()
        fun apply(incoming: PenConfig) {
            val (resolved, updated) = resolvePenConfigChange(config, incoming, memory)
            config = resolved
            memory = updated
        }

        apply(config.withPenType(PenType.PEN))
        apply(config.withPenType(PenType.ERASER))
        assertEquals(true, config.eraserPressureEnabled)
    }

    /**
     * **G4-3a** — 초기 기억 두께는 각 도구 기본값이다(펜 2 · 압력 펜 2 · 형광펜 10 · 지우개 15 — 손전사 리터럴).
     */
    @Test
    fun `G4-3a default memory widths are the tool default widths`() {
        val memory = PenToolMemory.default()

        assertEquals(Pt(2f), memory.widthFor(PenType.PEN))
        assertEquals(Pt(2f), memory.widthFor(PenType.PRESSURE_PEN))
        assertEquals(Pt(10f), memory.widthFor(PenType.HIGHLIGHTER))
        assertEquals(Pt(15f), memory.widthFor(PenType.ERASER))
    }

    /**
     * **G4-3b** — 두께 항목이 생기기 전의 3항목(색만) Bundle 은 색 3개를 그대로, 두께 4개를 기본값으로 복원한다.
     */
    @Test
    fun `G4-3b Saver restores a legacy three color list with default widths`() {
        val legacy = listOf(0xFF111111.toInt(), 0xFF222222.toInt(), 0xFF333333.toInt())

        val restored = PenToolMemory.Saver.restore(legacy)

        assertEquals(0xFF111111.toInt(), restored?.penColor)
        assertEquals(0xFF222222.toInt(), restored?.pressurePenColor)
        assertEquals(0xFF333333.toInt(), restored?.highlighterColor)
        assertEquals(Pt(2f), restored?.penWidth)
        assertEquals(Pt(2f), restored?.pressurePenWidth)
        assertEquals(Pt(10f), restored?.highlighterWidth)
        assertEquals(Pt(15f), restored?.eraserWidth)
    }

    // ── 지우개 끝 설정 ───────────────────────────────────────────────────────────

    @Test
    fun `지우개 끝 설정 - 지금 도구가 지우개면 그 설정 그대로`() {
        val current = PenConfig(penType = PenType.ERASER, baseWidth = Pt(12f), eraserPressureEnabled = true)

        assertEquals(current, eraserTipConfig(current, PenToolMemory.default().copy(eraserWidth = Pt(30f))))
    }

    @Test
    fun `지우개 끝 설정 - 펜을 고른 동안은 기억한 지우개 크기와 필압 반영 스위치를 쓴다`() {
        val current = PenConfig(penType = PenType.PEN, baseWidth = Pt(2f), eraserPressureEnabled = true)

        val tip = eraserTipConfig(current, PenToolMemory.default().copy(eraserWidth = Pt(10f)))

        assertEquals(PenType.ERASER, tip.penType)
        assertEquals(Pt(10f), tip.baseWidth)
        assertEquals(true, tip.eraserPressureEnabled)
    }

    @Test
    fun `지우개 끝 설정 - 지우개를 한 번도 조절하지 않았으면 지우개 기본 크기 15`() {
        val tip = eraserTipConfig(PenConfig(penType = PenType.HIGHLIGHTER, baseWidth = Pt(10f)), PenToolMemory.default())

        assertEquals(PenType.ERASER, tip.penType)
        assertEquals(Pt(15f), tip.baseWidth)
        assertEquals(false, tip.eraserPressureEnabled)
    }
}
