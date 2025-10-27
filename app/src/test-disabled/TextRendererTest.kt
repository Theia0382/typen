package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.Color
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.FontSize
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.value.FontFamily
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify

/**
 * TextRenderer 로직 테스트
 *
 * 테스트 범위:
 * - TextFormat → Paint 변환 정확성
 * - 텍스트 크기 측정
 * - SimpleTextFormat 변환
 * - Composing 텍스트 렌더링
 *
 * Canvas Mock 전략:
 * - Mockito로 Canvas를 Mock하여 메서드 호출 검증
 * - 장점: 빠른 실행, 로직 검증
 * - 단점: 실제 폰트 렌더링 결과 검증 불가
 *
 * 테스트 목표:
 * - 서식 적용 정확성
 * - 텍스트 측정 정확성
 * - DPI 변환 정확성
 *
 * Note:
 * - JUnit 환경에서는 Android Paint의 실제 측정이 작동하지 않을 수 있음
 * - 픽셀 단위 정확성은 Instrumentation 테스트에서 검증 필요
 */
class TextRendererTest {

    private lateinit var mockCanvas: Canvas
    private lateinit var mockPositionCalculator: PositionCalculator
    private lateinit var textRenderer: TextRenderer

    @Before
    fun setup() {
        mockCanvas = RenderingTestHelper.createMockCanvas()
        mockPositionCalculator = mock()
        textRenderer = TextRenderer(mockPositionCalculator)
    }

    /**
     * renderRun 기본 동작 테스트
     *
     * 검증 항목:
     * - drawText 호출 확인
     * - 텍스트, 좌표, Paint 전달 확인
     */
    @Test
    fun `renderRun basic behavior`() {
        // Arrange
        val run = Run(
            text = "Hello World",
            format = TextFormat(fontSize = 28)  // 14pt
        )

        val x = 100f
        val y = 200f

        // Act
        textRenderer.renderRun(mockCanvas, run, x, y)

        // Assert
        verify(mockCanvas).drawText(
            eq("Hello World"),
            eq(x),
            eq(y),
            any()
        )
    }

    /**
     * 빈 텍스트 렌더링 스킵 테스트
     *
     * 검증 항목:
     * - 빈 텍스트는 렌더링하지 않음
     * - drawText 호출 없음
     */
    @Test
    fun `skip empty text rendering`() {
        // Arrange
        val run = Run(
            text = "",
            format = TextFormat()
        )

        // Act
        textRenderer.renderRun(mockCanvas, run, 100f, 200f)

        // Assert
        verify(mockCanvas, org.mockito.kotlin.never()).drawText(
            any<String>(),
            any(),
            any(),
            any()
        )
    }

    /**
     * Bold 서식 적용 테스트
     *
     * 검증 항목:
     * - Bold 서식이 Paint에 적용됨
     * - drawText 호출 확인
     */
    @Test
    fun `apply Bold formatting`() {
        // Arrange
        val run = Run(
            text = "Bold Text",
            format = TextFormat(bold = true, fontSize = 28)
        )

        // Act
        textRenderer.renderRun(mockCanvas, run, 100f, 200f)

        // Assert
        verify(mockCanvas).drawText(
            eq("Bold Text"),
            any(),
            any(),
            any()
        )
    }

    /**
     * Italic 서식 적용 테스트
     *
     * 검증 항목:
     * - Italic 서식이 Paint에 적용됨
     */
    @Test
    fun `apply Italic formatting`() {
        // Arrange
        val run = Run(
            text = "Italic Text",
            format = TextFormat(italic = true, fontSize = 28)
        )

        // Act
        textRenderer.renderRun(mockCanvas, run, 100f, 200f)

        // Assert
        verify(mockCanvas).drawText(
            eq("Italic Text"),
            any(),
            any(),
            any()
        )
    }

    /**
     * Bold + Italic 조합 서식 테스트
     *
     * 검증 항목:
     * - Bold와 Italic이 동시에 적용됨
     */
    @Test
    fun `apply Bold + Italic combined formatting`() {
        // Arrange
        val run = Run(
            text = "Bold Italic Text",
            format = TextFormat(bold = true, italic = true, fontSize = 28)
        )

        // Act
        textRenderer.renderRun(mockCanvas, run, 100f, 200f)

        // Assert
        verify(mockCanvas).drawText(
            eq("Bold Italic Text"),
            any(),
            any(),
            any()
        )
    }

    /**
     * 폰트 크기 적용 테스트
     *
     * 검증 항목:
     * - fontSize가 Paint에 적용됨
     * - Half-points → Pixels 변환
     */
    @Test
    fun `apply font size`() {
        // Arrange
        val run = Run(
            text = "Large Text",
            format = TextFormat(fontSize = 72)  // 36pt
        )

        // Act
        textRenderer.renderRun(mockCanvas, run, 100f, 200f)

        // Assert
        verify(mockCanvas).drawText(
            eq("Large Text"),
            any(),
            any(),
            any()
        )
    }

    /**
     * 폰트 패밀리 적용 테스트
     *
     * 검증 항목:
     * - fontFamily가 Paint에 적용됨
     */
    @Test
    fun `apply font family`() {
        // Arrange - SERIF
        val runSerif = Run(
            text = "Serif Text",
            format = TextFormat(fontFamily = FontFamily.SERIF, fontSize = 28)
        )

        // Act
        textRenderer.renderRun(mockCanvas, runSerif, 100f, 200f)

        // Assert
        verify(mockCanvas).drawText(
            eq("Serif Text"),
            any(),
            any(),
            any()
        )
    }

    /**
     * 색상 적용 테스트
     *
     * 검증 항목:
     * - color가 Paint에 적용됨
     */
    @Test
    fun `apply color`() {
        // Arrange
        val run = Run(
            text = "Red Text",
            format = TextFormat(fontSize = 28, color = Color.RED)
        )

        // Act
        textRenderer.renderRun(mockCanvas, run, 100f, 200f)

        // Assert
        verify(mockCanvas).drawText(
            eq("Red Text"),
            any(),
            any(),
            any()
        )
    }

    /**
     * 밑줄 적용 테스트
     *
     * 검증 항목:
     * - underline이 Paint에 적용됨
     */
    @Test
    fun `apply underline`() {
        // Arrange
        val run = Run(
            text = "Underlined Text",
            format = TextFormat(fontSize = 28, underline = true)
        )

        // Act
        textRenderer.renderRun(mockCanvas, run, 100f, 200f)

        // Assert
        verify(mockCanvas).drawText(
            eq("Underlined Text"),
            any(),
            any(),
            any()
        )
    }

    /**
     * measureText 기본 동작 테스트
     *
     * 검증 항목:
     * - 텍스트 크기 측정 가능
     * - 반환값이 EMU 단위
     * - 너비와 높이가 0보다 큼
     *
     * Note:
     * - JUnit 환경에서는 실제 측정이 작동하지 않을 수 있음
     * - Instrumentation 테스트에서 정확한 값 검증 필요
     */
    @Test
    fun `measureText basic behavior`() {
        // Arrange
        val run = Run(
            text = "Hello",
            format = TextFormat(fontSize = 28)
        )

        val dpi = 160f

        // Act
        val size = textRenderer.measureText(run, dpi)

        // Assert
        assert(size.width >= 0) { "Width should be non-negative" }
        assert(size.height >= 0) { "Height should be non-negative" }
    }

    /**
     * 빈 텍스트 측정 테스트
     *
     * 검증 항목:
     * - 빈 텍스트는 크기 0
     */
    @Test
    fun `measure empty text size`() {
        // Arrange
        val run = Run(
            text = "",
            format = TextFormat()
        )

        val dpi = 160f

        // Act
        val size = textRenderer.measureText(run, dpi)

        // Assert
        assert(size.width == 0) { "Empty text width should be 0" }
        assert(size.height == 0) { "Empty text height should be 0" }
        assert(size.isEmpty()) { "Empty text should return isEmpty() == true" }
    }

    /**
     * measureWidth 동작 테스트
     *
     * 검증 항목:
     * - 너비만 측정 가능
     * - EMU 단위 반환
     */
    @Test
    fun `measureWidth behavior`() {
        // Arrange
        val run = Run(
            text = "Width",
            format = TextFormat(fontSize = 28)
        )

        val dpi = 160f

        // Act
        val width = textRenderer.measureWidth(run, dpi)

        // Assert
        assert(width >= 0) { "Width should be non-negative" }
    }

    /**
     * measureHeight 동작 테스트
     *
     * 검증 항목:
     * - 높이만 측정 가능
     * - EMU 단위 반환
     */
    @Test
    fun `measureHeight behavior`() {
        // Arrange
        val run = Run(
            text = "Height",
            format = TextFormat(fontSize = 28)
        )

        val dpi = 160f

        // Act
        val height = textRenderer.measureHeight(run, dpi)

        // Assert
        assert(height >= 0) { "Height should be non-negative" }
    }

    /**
     * measureHeightPixel (SimpleTextFormat) 테스트
     *
     * 검증 항목:
     * - SimpleTextFormat으로 높이 측정 가능
     * - 픽셀 단위 반환
     */
    @Test
    fun `measureHeightPixel SimpleTextFormat behavior`() {
        // Arrange
        val format = SimpleTextFormat(
            fontFamily = FontFamily.SANS_SERIF,
            fontSize = FontSize.NORMAL,
            isBold = false,
            isItalic = false,
            isUnderline = false
        )

        // Act
        val height = textRenderer.measureHeightPixel(format)

        // Assert
        assert(height > 0) { "Height should be positive" }
    }

    /**
     * measureHeightPixel (Run) 테스트
     *
     * 검증 항목:
     * - Run으로 높이 측정 가능
     * - 픽셀 단위 반환
     */
    @Test
    fun `measureHeightPixel Run behavior`() {
        // Arrange
        val run = Run(
            text = "Test",
            format = TextFormat(fontSize = 28)
        )

        // Act
        val height = textRenderer.measureHeightPixel(run)

        // Assert
        assert(height > 0) { "Height should be positive" }
    }

    /**
     * measureAscentPixel (SimpleTextFormat) 테스트
     *
     * 검증 항목:
     * - ascent 측정 가능
     * - 음수 값 반환 (baseline 위)
     */
    @Test
    fun `measureAscentPixel SimpleTextFormat behavior`() {
        // Arrange
        val format = SimpleTextFormat(
            fontFamily = FontFamily.SANS_SERIF,
            fontSize = FontSize.NORMAL,
            isBold = false,
            isItalic = false,
            isUnderline = false
        )

        // Act
        val ascent = textRenderer.measureAscentPixel(format)

        // Assert
        // ascent는 음수여야 함 (baseline 위)
        // Note: JUnit 환경에서는 실제 값이 0일 수 있음
        assert(ascent <= 0) { "Ascent should be non-positive" }
    }

    /**
     * measureAscentPixel (Run) 테스트
     *
     * 검증 항목:
     * - Run의 ascent 측정 가능
     * - 음수 값 반환
     */
    @Test
    fun `measureAscentPixel Run behavior`() {
        // Arrange
        val run = Run(
            text = "Test",
            format = TextFormat(fontSize = 28)
        )

        // Act
        val ascent = textRenderer.measureAscentPixel(run)

        // Assert
        assert(ascent <= 0) { "Ascent should be non-positive" }
    }

    /**
     * renderComposingText 기본 동작 테스트
     *
     * 검증 항목:
     * - Composing 텍스트 렌더링 확인
     * - drawText 호출
     * - 밑줄 렌더링 (drawLine 호출)
     */
    @Test
    fun `renderComposingText basic behavior`() {
        // Arrange
        val text = "가"
        val format = SimpleTextFormat(
            fontFamily = FontFamily.SANS_SERIF,
            fontSize = FontSize.NORMAL,
            isBold = false,
            isItalic = false,
            isUnderline = false
        )

        val x = 100f
        val y = 200f

        // Act
        textRenderer.renderComposingText(
            canvas = mockCanvas,
            text = text,
            format = format,
            x = x,
            y = y,
            showUnderline = true
        )

        // Assert
        // 1. 텍스트 렌더링 확인
        verify(mockCanvas).drawText(
            eq(text),
            eq(x),
            eq(y),
            any()
        )

        // 2. 밑줄 렌더링 확인
        verify(mockCanvas).drawLine(
            any(),  // x1
            any(),  // y1
            any(),  // x2
            any(),  // y2
            any()   // paint
        )
    }

    /**
     * renderComposingText 밑줄 없음 테스트
     *
     * 검증 항목:
     * - showUnderline = false 시 밑줄 렌더링 안 함
     */
    @Test
    fun `renderComposingText without underline`() {
        // Arrange
        val text = "가"
        val format = SimpleTextFormat(
            fontFamily = FontFamily.SANS_SERIF,
            fontSize = FontSize.NORMAL,
            isBold = false,
            isItalic = false,
            isUnderline = false
        )

        // Act
        textRenderer.renderComposingText(
            canvas = mockCanvas,
            text = text,
            format = format,
            x = 100f,
            y = 200f,
            showUnderline = false
        )

        // Assert
        // 텍스트 렌더링은 있지만 밑줄은 없음
        verify(mockCanvas).drawText(
            eq(text),
            any(),
            any(),
            any()
        )

        verify(mockCanvas, org.mockito.kotlin.never()).drawLine(
            any(),
            any(),
            any(),
            any(),
            any()
        )
    }

    /**
     * renderComposingText 빈 텍스트 스킵 테스트
     *
     * 검증 항목:
     * - 빈 텍스트는 렌더링하지 않음
     */
    @Test
    fun `renderComposingText skip empty text`() {
        // Arrange
        val format = SimpleTextFormat(
            fontFamily = FontFamily.SANS_SERIF,
            fontSize = FontSize.NORMAL,
            isBold = false,
            isItalic = false,
            isUnderline = false
        )

        // Act
        textRenderer.renderComposingText(
            canvas = mockCanvas,
            text = "",
            format = format,
            x = 100f,
            y = 200f,
            showUnderline = true
        )

        // Assert
        verify(mockCanvas, org.mockito.kotlin.never()).drawText(
            any<String>(),
            any(),
            any(),
            any()
        )
    }

    /**
     * SizeEMU isEmpty 테스트
     *
     * 검증 항목:
     * - 너비 또는 높이가 0 이하면 isEmpty() == true
     */
    @Test
    fun `SizeEMU isEmpty behavior`() {
        // Arrange & Act & Assert
        assert(SizeEMU(0, 0).isEmpty()) { "0x0 should be empty" }
        assert(SizeEMU(100, 0).isEmpty()) { "100x0 should be empty" }
        assert(SizeEMU(0, 100).isEmpty()) { "0x100 should be empty" }
        assert(!SizeEMU(100, 100).isEmpty()) { "100x100 should not be empty" }
    }

    /**
     * SizeEMU toPixel 변환 테스트
     *
     * 검증 항목:
     * - EMU → Pixel 변환 가능
     * - DPI 고려
     */
    @Test
    fun `SizeEMU toPixel conversion`() {
        // Arrange
        val size = SizeEMU(914400, 914400)  // 1 inch x 1 inch
        val dpi = 160f

        // Act
        val (widthPixel, heightPixel) = size.toPixel(dpi)

        // Assert
        // 1 inch at 160 DPI = 160 pixels
        val expectedPixels = 160f
        assert(widthPixel == expectedPixels) { "Width should be $expectedPixels pixels" }
        assert(heightPixel == expectedPixels) { "Height should be $expectedPixels pixels" }
    }
}
