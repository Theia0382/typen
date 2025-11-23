package com.starpiece.docunote.domain.editor.model

import com.starpiece.docunote.domain.document.model.TextFormat
import org.junit.Test
import org.junit.Assert.*

/**
 * SimpleTextFormat의 color 필드 테스트
 *
 * DOCUNOTE-36 Stage 3: TextColor 단위 테스트
 *
 * 테스트 범위:
 * - 기본 color 값 검증
 * - color 값 변경 검증
 * - toTextFormat() color 매핑
 * - fromTextFormat() color 매핑
 * - copy() 시 color 유지
 */
class SimpleTextFormatColorTest {

    @Test
    fun `기본 color 값은 검정색이다`() {
        val format = SimpleTextFormat()
        assertEquals(0xFF000000.toInt(), format.color)
    }

    @Test
    fun `color 값을 변경할 수 있다`() {
        val redColor = 0xFFFF0000.toInt()
        val format = SimpleTextFormat(color = redColor)
        assertEquals(redColor, format.color)
    }

    @Test
    fun `toTextFormat시 color가 올바르게 매핑된다`() {
        val blueColor = 0xFF0000FF.toInt()
        val simpleFormat = SimpleTextFormat(color = blueColor)
        val textFormat = simpleFormat.toTextFormat()
        assertEquals(blueColor, textFormat.color)
    }

    @Test
    fun `fromTextFormat시 color가 올바르게 매핑된다`() {
        val greenColor = 0xFF00FF00.toInt()
        val textFormat = TextFormat(color = greenColor)
        val simpleFormat = SimpleTextFormat.fromTextFormat(textFormat)
        assertEquals(greenColor, simpleFormat.color)
    }

    @Test
    fun `copy시 color가 유지된다`() {
        val originalColor = 0xFFFF00FF.toInt()
        val format = SimpleTextFormat(color = originalColor)
        val copied = format.copy(isBold = true)
        assertEquals(originalColor, copied.color)
    }

    @Test
    fun `다양한 ARGB 색상값을 지원한다`() {
        // 반투명 빨강
        val semiTransparentRed = 0x80FF0000.toInt()
        val format1 = SimpleTextFormat(color = semiTransparentRed)
        assertEquals(semiTransparentRed, format1.color)

        // Material Design 색상 (Orange 700)
        val materialOrange = 0xFFF57C00.toInt()
        val format2 = SimpleTextFormat(color = materialOrange)
        assertEquals(materialOrange, format2.color)
    }

    @Test
    fun `toTextFormat과 fromTextFormat은 역변환이 성립한다`() {
        val originalColor = 0xFFD32F2F.toInt() // Material Red 700
        val original = SimpleTextFormat(
            isBold = true,
            isItalic = false,
            color = originalColor
        )

        val textFormat = original.toTextFormat()
        val restored = SimpleTextFormat.fromTextFormat(textFormat)

        assertEquals(originalColor, restored.color)
        assertEquals(original.isBold, restored.isBold)
        assertEquals(original.isItalic, restored.isItalic)
    }
}
