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

    /**
     * "초기 기억색이 무엇인가" 는 독립 리터럴로 봉인한다 — 기대값을 production 표현식
     * (`PenConfig.default().color` 등)으로 재유도하면 양쪽이 함께 움직여 판별력이 0 이다.
     * 손전사 리터럴이라 factory 기본값이 바뀌면 이 테스트가 그 사실을 알린다.
     */
    @Test
    fun `default memory matches factory defaults`() {
        val memory = PenTypeColorMemory.default()

        assertEquals("PEN 초기 기억색은 검정이다", 0xFF000000.toInt(), memory.penColor)
        assertEquals("PRESSURE_PEN 초기 기억색은 검정이다", 0xFF000000.toInt(), memory.pressurePenColor)
        assertEquals("HIGHLIGHTER 초기 기억색은 반투명 노랑이다", 0x80FFFF00.toInt(), memory.highlighterColor)
    }

    /** 위 리터럴이 각 factory 기본값과 실제로 같은 값임을 SSoT 드리프트 축으로 함께 pin 한다. */
    @Test
    fun `default memory fields are derived from the pen factories`() {
        val memory = PenTypeColorMemory.default()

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

    /**
     * arity 가 3에서 늘어난 뒤 구버전 Bundle 이 복원되는 앱 업데이트 경계에서, 결손 인덱스는
     * 예외 대신 [PenTypeColorMemory.default] 값으로 폴백한다 (형제 `PenConfigSaver` 와 동일
     * 견고성 규약). D12(최근 사용 색)가 확장점을 예고한 상태라 실현 가능한 경로다.
     */
    @Test
    fun `Saver restore falls back to defaults on undersized list`() {
        val shortList = listOf(0xFF111111.toInt())

        val restored = PenTypeColorMemory.Saver.restore(shortList)

        val default = PenTypeColorMemory.default()
        assertEquals("저장된 인덱스 0 은 그대로 복원된다", 0xFF111111.toInt(), restored?.penColor)
        assertEquals("결손 인덱스는 기본값 폴백", default.pressurePenColor, restored?.pressurePenColor)
        assertEquals("결손 인덱스는 기본값 폴백", default.highlighterColor, restored?.highlighterColor)
    }

    /** 빈 리스트는 전 필드 기본값으로 수렴한다. */
    @Test
    fun `Saver restore falls back to full defaults on empty list`() {
        val restored = PenTypeColorMemory.Saver.restore(emptyList<Any>())

        assertEquals(PenTypeColorMemory.default(), restored)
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

    // ========================================
    // 도구별 두께 기억 (D2=C)
    // ========================================

    /**
     * **G4-1** — 도구를 바꿨다 돌아오면 그 도구에서 마지막으로 쓴 두께가 돌아온다(4도구 모두). 펜 8pt → 형광펜 →
     * 펜 = 8, 지우개 크기 5 → 펜(여전히 8) → 지우개 = 5. 기대값은 손으로 정한 리터럴이다.
     */
    @Test
    fun `G4-1 tool switch restores the last width of each tool`() {
        var config = PenConfig.default()
        var memory = PenTypeColorMemory.default()
        fun apply(incoming: PenConfig) {
            val (resolved, updated) = resolvePenConfigChange(config, incoming, memory)
            config = resolved
            memory = updated
        }

        apply(config.withWidth(8f))
        apply(config.withPenType(PenType.HIGHLIGHTER))
        apply(config.withPenType(PenType.PEN))
        assertEquals("형광펜에 다녀와도 펜은 마지막 두께 8pt", 8f, config.baseWidth)

        apply(config.withPenType(PenType.ERASER))
        apply(config.withWidth(5f))
        apply(config.withPenType(PenType.PEN))
        assertEquals("지우개에 다녀와도 펜은 8pt", 8f, config.baseWidth)
        apply(config.withPenType(PenType.ERASER))
        assertEquals("지우개는 마지막 크기 5", 5f, config.baseWidth)
    }

    /**
     * **G4-1b (대조)** — 지우개 필압 반영 스위치는 도구를 바꿔도 유지된다(도구 전환 규칙이 덮어쓰지 않음).
     */
    @Test
    fun `G4-1b eraser pressure switch survives tool switches`() {
        var config = PenConfig.default().withPenType(PenType.ERASER).copy(eraserPressureEnabled = true)
        var memory = PenTypeColorMemory.default()
        fun apply(incoming: PenConfig) {
            val (resolved, updated) = resolvePenConfigChange(config, incoming, memory)
            config = resolved
            memory = updated
        }

        apply(config.withPenType(PenType.PEN))
        apply(config.withPenType(PenType.ERASER))
        assertEquals(true, config.eraserPressureEnabled)
    }
}
