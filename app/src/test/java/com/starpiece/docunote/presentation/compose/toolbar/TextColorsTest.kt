package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.ui.graphics.toArgb
import org.junit.Test
import org.junit.Assert.*

/**
 * TextColors 팔레트 테스트
 *
 * DOCUNOTE-36 Stage 3: TextColor UI Layer 테스트
 *
 * 테스트 범위:
 * - 팔레트 크기 검증 (12개)
 * - 그리드 구조 검증 (3x4)
 * - 기본 색상 검증
 * - toFormatColor() 변환
 */
class TextColorsTest {

    @Test
    fun `팔레트는 12개 색상을 포함한다`() {
        assertEquals(12, TextColors.all.size)
    }

    @Test
    fun `팔레트는 3x4 그리드 구조이다`() {
        assertEquals(3, TextColors.palette.size)
        TextColors.palette.forEach { row ->
            assertEquals(4, row.size)
        }
    }

    @Test
    fun `기본 색상은 검정색이다`() {
        assertEquals(TextColors.Black, TextColors.Default)
    }

    @Test
    fun `toFormatColor는 Int 값을 반환한다`() {
        val intColor = TextColors.Red.toFormatColor()
        assertEquals(TextColors.Red.toArgb(), intColor)
    }

    @Test
    fun `모든 색상이 유효한 ARGB 값을 가진다`() {
        TextColors.all.forEach { color ->
            val argb = color.toArgb()
            // Alpha 채널이 0xFF (불투명)인지 확인
            val alpha = (argb shr 24) and 0xFF
            assertEquals("Color should be fully opaque", 0xFF, alpha)
        }
    }

    @Test
    fun `Grayscale 행은 첫 번째 행이다`() {
        val grayscaleRow = TextColors.palette[0]
        assertEquals(TextColors.Black, grayscaleRow[0])
        assertEquals(TextColors.DarkGray, grayscaleRow[1])
        assertEquals(TextColors.Gray, grayscaleRow[2])
        assertEquals(TextColors.LightGray, grayscaleRow[3])
    }

    @Test
    fun `Warm colors 행은 두 번째 행이다`() {
        val warmRow = TextColors.palette[1]
        assertEquals(TextColors.Red, warmRow[0])
        assertEquals(TextColors.Orange, warmRow[1])
        assertEquals(TextColors.Yellow, warmRow[2])
        assertEquals(TextColors.Brown, warmRow[3])
    }

    @Test
    fun `Cool colors 행은 세 번째 행이다`() {
        val coolRow = TextColors.palette[2]
        assertEquals(TextColors.Blue, coolRow[0])
        assertEquals(TextColors.Cyan, coolRow[1])
        assertEquals(TextColors.Green, coolRow[2])
        assertEquals(TextColors.Purple, coolRow[3])
    }

    @Test
    fun `all과 palette flatten 결과가 동일하다`() {
        val flattened = TextColors.palette.flatten()
        assertEquals(flattened.size, TextColors.all.size)
        flattened.forEachIndexed { index, color ->
            assertEquals(color, TextColors.all[index])
        }
    }

    @Test
    fun `Default 색상은 SimpleTextFormat 기본값과 일치한다`() {
        // SimpleTextFormat의 기본 color: 0xFF000000
        val defaultFormatColor = 0xFF000000.toInt()
        assertEquals(defaultFormatColor, TextColors.Default.toFormatColor())
    }
}
