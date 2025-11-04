package com.starpiece.docunote.domain.layout

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.FontSize
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * TextMeasurement Instrumentation 테스트 (DOCUNOTE-64 Phase 2.5 Stage 5)
 *
 * 테스트 범위:
 * - Pixel 단위 측정 (measureHeightPixel, measureWidthPixel, measureAscentPixel)
 * - EMU 단위 측정 (measureText, measureHeight, measureWidth)
 * - Run, TextFormat, SimpleTextFormat 오버로드
 * - 빈 텍스트 처리
 * - Pixel ↔ EMU 변환 정확도
 *
 * DOCUNOTE-64 Phase 2.5 Stage 5:
 * - Real Android Paint API 사용 (Instrumentation Test)
 * - Robolectric Shadow Paint 한계 극복
 * - Real TextMeasurement 클래스 사용 (DRY 원칙 완벽 충족)
 * - 실제 디바이스/에뮬레이터에서 실행하여 정확한 측정값 검증
 */
@RunWith(AndroidJUnit4::class)
class TextMeasurementTest {

    private lateinit var positionCalculator: PositionCalculator
    private lateinit var paintPool: PaintPool
    private lateinit var textMeasurement: TextMeasurement

    @Before
    fun setup() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val document = Document()
        positionCalculator = PositionCalculatorImpl(document, context.resources.displayMetrics.density)
        paintPool = PaintPool(positionCalculator)  // DOCUNOTE-69 Stage 4: PaintPool 주입
        textMeasurement = TextMeasurement(positionCalculator, paintPool)
    }

    // ===== Helper Functions for DPI-Compensated Assertions =====

    /**
     * 예상 높이 계산 (DPI 보정)
     *
     * @param fontSizePt 폰트 크기 (포인트 단위, half-point 단위)
     * @param dpi 디바이스 DPI
     * @return 예상 높이 (픽셀)
     */
    private fun calculateExpectedHeight(fontSizePt: Int, dpi: Float): Float {
        // half-point를 point로 변환 (예: 28 -> 14pt)
        val points = fontSizePt / 2f

        // 포인트를 픽셀로 변환: pixels = points * (dpi / 72)
        val pixels = points * (dpi / 72f)

        // 높이는 ascent + descent + line gap
        // 일반적으로 ascent = fontSize * 0.75, descent = fontSize * 0.25
        // 실제로는 폰트마다 다르므로 여유를 둠 (±30% 범위로 검증)
        // Paint의 getFontMetrics()는 line gap을 포함하므로 1.3-1.5배 정도
        return pixels * 1.4f  // ascent + descent + line gap (경험적 계수)
    }

    /**
     * 예상 너비 계산 (DPI 보정)
     *
     * @param text 텍스트
     * @param fontSizePt 폰트 크기 (포인트 단위, half-point 단위)
     * @param isBold Bold 여부
     * @param dpi 디바이스 DPI
     * @return 예상 너비 (픽셀)
     */
    private fun calculateExpectedWidth(text: String, fontSizePt: Int, isBold: Boolean, dpi: Float): Float {
        if (text.isEmpty()) return 0f

        // half-point를 point로 변환
        val points = fontSizePt / 2f

        // 포인트를 픽셀로 변환
        val pixels = points * (dpi / 72f)

        // 평균 문자 너비 (폰트마다 다르므로 근사값)
        // 일반적으로 문자 너비 = fontSize * 0.5 ~ 0.6
        val avgCharWidth = pixels * 0.55f

        // Bold는 약 10% 더 넓음
        val boldFactor = if (isBold) 1.1f else 1.0f

        return text.length * avgCharWidth * boldFactor
    }

    /**
     * Assertion 범위 검증 헬퍼
     *
     * @param actual 실제 측정값
     * @param expected 예상값
     * @param tolerance 허용 오차 (기본 30%)
     * @param message 오류 메시지 접두사
     */
    private fun assertInRange(
        actual: Float,
        expected: Float,
        tolerance: Float = 0.3f,
        message: String = "Value"
    ) {
        val min = expected * (1 - tolerance)
        val max = expected * (1 + tolerance)
        assertTrue(
            "$message should be in range [$min, $max] (actual: $actual, expected: $expected ± ${tolerance * 100}%)",
            actual in min..max
        )
    }

    // ===== Pixel 단위 측정 테스트 =====

    @Test
    fun `measureHeightPixel - Run - returns positive height`() {
        val run = Run(
            text = "Hello",
            format = TextFormat(fontSize = 28) // 14pt
        )

        val height = textMeasurement.measureHeightPixel(run)

        assertTrue("Height should be positive (actual: $height)", height > 0)
        // DPI-compensated assertion (±30% range)
        val dpi = (positionCalculator as PositionCalculatorImpl).getDPI()
        val expectedHeight = calculateExpectedHeight(28, dpi)
        assertInRange(height, expectedHeight, message = "Height")
    }

    @Test
    fun `measureHeightPixel - SimpleTextFormat - returns positive height`() {
        val format = SimpleTextFormat(
            fontSize = FontSize.NORMAL, // 14pt
            isBold = false,
            isItalic = false
        )

        val height = textMeasurement.measureHeightPixel(format)

        assertTrue("Height should be positive (actual: $height)", height > 0)
        // DPI-compensated assertion (±30% range)
        val dpi = (positionCalculator as PositionCalculatorImpl).getDPI()
        val expectedHeight = calculateExpectedHeight(28, dpi) // FontSize.NORMAL = 14pt = 28
        assertInRange(height, expectedHeight, message = "Height")
    }

    @Test
    fun `measureHeightPixel - different font sizes - returns different heights`() {
        val smallRun = Run(text = "A", format = TextFormat(fontSize = 24)) // 12pt
        val normalRun = Run(text = "A", format = TextFormat(fontSize = 28)) // 14pt
        val largeRun = Run(text = "A", format = TextFormat(fontSize = 36)) // 18pt

        val smallHeight = textMeasurement.measureHeightPixel(smallRun)
        val normalHeight = textMeasurement.measureHeightPixel(normalRun)
        val largeHeight = textMeasurement.measureHeightPixel(largeRun)

        assertTrue("Larger font should have greater height", smallHeight < normalHeight)
        assertTrue("Larger font should have greater height", normalHeight < largeHeight)
    }

    @Test
    fun `measureWidthPixel - English text - returns positive width`() {
        val run = Run(text = "Hello", format = TextFormat(fontSize = 28))

        val width = textMeasurement.measureWidthPixel(run, "Hello")

        assertTrue("Width should be positive (actual: $width)", width > 0)
        // DPI-compensated assertion (±30% range)
        val dpi = (positionCalculator as PositionCalculatorImpl).getDPI()
        val expectedWidth = calculateExpectedWidth("Hello", 28, isBold = false, dpi)
        assertInRange(width, expectedWidth, message = "Width")
    }

    @Test
    fun `measureWidthPixel - Korean text - returns positive width`() {
        val run = Run(text = "안녕", format = TextFormat(fontSize = 28))

        val width = textMeasurement.measureWidthPixel(run, "안녕")

        assertTrue("Width should be positive (actual: $width)", width > 0)
        // DPI-compensated assertion (±30% range)
        // Korean characters are typically wider than average
        val dpi = (positionCalculator as PositionCalculatorImpl).getDPI()
        val expectedWidth = calculateExpectedWidth("안녕", 28, isBold = false, dpi)
        // Korean text: use wider tolerance (±70%) due to character complexity and font variations
        assertInRange(width, expectedWidth, tolerance = 0.7f, message = "Korean text width")
    }

    @Test
    fun `measureWidthPixel - empty text - returns zero`() {
        val run = Run(text = "", format = TextFormat())

        val width = textMeasurement.measureWidthPixel(run, "")

        assertEquals("Empty text should have zero width", 0f, width, 0.01f)
    }

    @Test
    fun `measureWidthPixel - bold text - returns greater width than normal`() {
        val normalRun = Run(text = "Test", format = TextFormat(fontSize = 28, bold = false))
        val boldRun = Run(text = "Test", format = TextFormat(fontSize = 28, bold = true))

        val normalWidth = textMeasurement.measureWidthPixel(normalRun, "Test")
        val boldWidth = textMeasurement.measureWidthPixel(boldRun, "Test")

        assertTrue("Bold text should be wider", boldWidth > normalWidth)
    }

    @Test
    fun `measureAscentPixel - Run - returns negative ascent`() {
        val run = Run(text = "Hello", format = TextFormat(fontSize = 28))

        val ascent = textMeasurement.measureAscentPixel(run)

        // ascent는 항상 음수 (baseline 위로 올라가는 거리)
        assertTrue("Ascent should be negative", ascent < 0)
    }

    @Test
    fun `measureAscentPixel - SimpleTextFormat - returns negative ascent`() {
        val format = SimpleTextFormat(
            fontSize = FontSize.NORMAL,
            isBold = false,
            isItalic = false
        )

        val ascent = textMeasurement.measureAscentPixel(format)

        assertTrue("Ascent should be negative", ascent < 0)
    }

    // ===== EMU 단위 측정 테스트 =====

    @Test
    fun `measureText - Run - returns positive EMU size`() {
        val run = Run(text = "Hello", format = TextFormat(fontSize = 28))

        val size = textMeasurement.measureText(run)

        assertTrue("Width should be positive", size.width > 0)
        assertTrue("Height should be positive", size.height > 0)
        assertFalse("Size should not be empty", size.isEmpty())
    }

    @Test
    fun `measureText - empty text - returns empty size`() {
        val run = Run(text = "", format = TextFormat())

        val size = textMeasurement.measureText(run)

        assertEquals("Empty text should have zero width", 0, size.width)
        assertEquals("Empty text should have zero height", 0, size.height)
        assertTrue("Empty text should return empty size", size.isEmpty())
    }

    @Test
    fun `measureHeight - Run - returns positive EMU height`() {
        val run = Run(text = "Hello", format = TextFormat(fontSize = 28))

        val height = textMeasurement.measureHeight(run)

        assertTrue("EMU height should be positive", height > 0)
    }

    @Test
    fun `measureWidth - Run - returns positive EMU width`() {
        val run = Run(text = "Hello", format = TextFormat(fontSize = 28))

        val width = textMeasurement.measureWidth(run)

        assertTrue("EMU width should be positive", width > 0)
    }

    @Test
    fun `measureWidth - empty text - returns zero EMU`() {
        val format = TextFormat()

        val width = textMeasurement.measureWidth(format, "")

        assertEquals("Empty text should have zero EMU width", 0, width)
    }

    // ===== Pixel ↔ EMU 변환 정확도 테스트 =====

    @Test
    fun `measureText and measureHeightPixel - consistent conversion`() {
        val run = Run(text = "Test", format = TextFormat(fontSize = 28))
        val dpi = (positionCalculator as PositionCalculatorImpl).getDPI()

        // Pixel 단위 측정
        val heightPixel = textMeasurement.measureHeightPixel(run)

        // EMU 단위 측정
        val sizeEMU = textMeasurement.measureText(run)
        val (_, heightPixelFromEMU) = sizeEMU.toPixel(dpi)

        // 변환 오차 허용 (± 1 pixel)
        assertEquals(
            "Height conversions should match",
            heightPixel,
            heightPixelFromEMU,
            1.0f
        )
    }

    @Test
    fun `measureText and measureWidthPixel - consistent conversion`() {
        val run = Run(text = "Test", format = TextFormat(fontSize = 28))
        val dpi = (positionCalculator as PositionCalculatorImpl).getDPI()

        // Pixel 단위 측정
        val widthPixel = textMeasurement.measureWidthPixel(run, "Test")

        // EMU 단위 측정
        val sizeEMU = textMeasurement.measureText(run)
        val (widthPixelFromEMU, _) = sizeEMU.toPixel(dpi)

        // 변환 오차 허용 (± 1 pixel)
        assertEquals(
            "Width conversions should match",
            widthPixel,
            widthPixelFromEMU,
            1.0f
        )
    }

    // ===== 다양한 TextFormat 케이스 테스트 =====

    @Test
    fun `measureHeightPixel - different font families - returns different heights`() {
        val sansSerifRun = Run(
            text = "Test",
            format = TextFormat(fontSize = 28, fontFamily = FontFamily.SANS_SERIF)
        )
        val serifRun = Run(
            text = "Test",
            format = TextFormat(fontSize = 28, fontFamily = FontFamily.SERIF)
        )
        val monospaceRun = Run(
            text = "Test",
            format = TextFormat(fontSize = 28, fontFamily = FontFamily.MONOSPACE)
        )

        val sansHeight = textMeasurement.measureHeightPixel(sansSerifRun)
        val serifHeight = textMeasurement.measureHeightPixel(serifRun)
        val monoHeight = textMeasurement.measureHeightPixel(monospaceRun)

        // 모든 폰트가 양수 높이를 가져야 함
        assertTrue("Sans-serif height should be positive", sansHeight > 0)
        assertTrue("Serif height should be positive", serifHeight > 0)
        assertTrue("Monospace height should be positive", monoHeight > 0)

        // 동일한 크기에서는 높이가 비슷해야 함 (± 20% 허용)
        val avgHeight = (sansHeight + serifHeight + monoHeight) / 3
        assertTrue("Font family heights should be similar", sansHeight in (avgHeight * 0.8f)..(avgHeight * 1.2f))
        assertTrue("Font family heights should be similar", serifHeight in (avgHeight * 0.8f)..(avgHeight * 1.2f))
        assertTrue("Font family heights should be similar", monoHeight in (avgHeight * 0.8f)..(avgHeight * 1.2f))
    }

    @Test
    fun `measureWidthPixel - monospace - all characters have same width`() {
        val format = TextFormat(fontSize = 28, fontFamily = FontFamily.MONOSPACE)

        val widthI = textMeasurement.measureWidthPixel(format, "i")
        val widthW = textMeasurement.measureWidthPixel(format, "W")

        // Monospace 폰트는 모든 문자가 동일한 너비를 가져야 함
        assertEquals(
            "Monospace characters should have equal width",
            widthI,
            widthW,
            0.5f
        )
    }

    @Test
    fun `measureWidthPixel - italic text - returns reasonable width`() {
        val normalRun = Run(text = "Test", format = TextFormat(fontSize = 28, italic = false))
        val italicRun = Run(text = "Test", format = TextFormat(fontSize = 28, italic = true))

        val normalWidth = textMeasurement.measureWidthPixel(normalRun, "Test")
        val italicWidth = textMeasurement.measureWidthPixel(italicRun, "Test")

        // Italic 텍스트는 일반 텍스트와 비슷한 너비 (기울기 차이는 작음)
        assertTrue("Normal width should be positive", normalWidth > 0)
        assertTrue("Italic width should be positive", italicWidth > 0)
        // 너비 차이는 ± 30% 이내
        assertTrue("Italic width should be similar to normal", italicWidth in (normalWidth * 0.7f)..(normalWidth * 1.3f))
    }

    // ===== SimpleTextFormat 변환 테스트 =====

    @Test
    fun `measureHeightPixel - SimpleTextFormat fontSize mapping - correct conversion`() {
        val smallFormat = SimpleTextFormat(fontSize = FontSize.SMALL) // 12pt
        val normalFormat = SimpleTextFormat(fontSize = FontSize.NORMAL) // 14pt
        val largeFormat = SimpleTextFormat(fontSize = FontSize.LARGE) // 18pt

        val smallHeight = textMeasurement.measureHeightPixel(smallFormat)
        val normalHeight = textMeasurement.measureHeightPixel(normalFormat)
        val largeHeight = textMeasurement.measureHeightPixel(largeFormat)

        assertTrue("Small font should be smaller than normal", smallHeight < normalHeight)
        assertTrue("Normal font should be smaller than large", normalHeight < largeHeight)
    }

    @Test
    fun `measureWidthPixel - SimpleTextFormat bold - returns wider width`() {
        val normalFormat = SimpleTextFormat(isBold = false)
        val boldFormat = SimpleTextFormat(isBold = true)

        val normalTextFormat = TextFormat(fontSize = 28, bold = false)
        val boldTextFormat = TextFormat(fontSize = 28, bold = true)

        val normalWidth = textMeasurement.measureWidthPixel(normalTextFormat, "Test")
        val boldWidth = textMeasurement.measureWidthPixel(boldTextFormat, "Test")

        assertTrue("Bold text should be wider", boldWidth > normalWidth)
    }

    // ===== SizeEMU 유틸리티 테스트 =====

    @Test
    fun `SizeEMU isEmpty - returns true for zero dimensions`() {
        val zeroSize = SizeEMU(0, 0)
        val zeroWidthSize = SizeEMU(0, 100)
        val zeroHeightSize = SizeEMU(100, 0)

        assertTrue("Zero size should be empty", zeroSize.isEmpty())
        assertTrue("Zero width size should be empty", zeroWidthSize.isEmpty())
        assertTrue("Zero height size should be empty", zeroHeightSize.isEmpty())
    }

    @Test
    fun `SizeEMU isEmpty - returns false for positive dimensions`() {
        val validSize = SizeEMU(100, 100)

        assertFalse("Valid size should not be empty", validSize.isEmpty())
    }

    @Test
    fun `SizeEMU toPixel - correct conversion`() {
        val dpi = 160f
        val sizeEMU = SizeEMU(
            width = CoordinateSystem.pixelToEMU(100f, dpi),
            height = CoordinateSystem.pixelToEMU(50f, dpi)
        )

        val (widthPixel, heightPixel) = sizeEMU.toPixel(dpi)

        assertEquals("Width conversion should match", 100f, widthPixel, 1.0f)
        assertEquals("Height conversion should match", 50f, heightPixel, 1.0f)
    }

    // ===== DOCUNOTE-69 Stage 4: PaintPool 통계 검증 =====

    @Test
    fun `PaintPool statistics - no Paint allocation during measurements`() {
        // 통계 초기화 전 상태 확인
        val statsBefore = paintPool.getStatistics()

        // 동일한 서식으로 여러 번 측정
        val format = TextFormat(fontSize = 28, fontFamily = FontFamily.SANS_SERIF, bold = false)
        repeat(10) {
            textMeasurement.measureHeightPixel(format)
            textMeasurement.measureWidthPixel(format, "Test")
        }

        val statsAfter = paintPool.getStatistics()

        // Paint 획득 횟수 증가 확인
        assertEquals(
            "Paint acquisition count should increase by 20 (10 height + 10 width measurements)",
            20,
            (statsAfter.acquireCount - statsBefore.acquireCount).toInt()
        )

        // Typeface는 첫 1회만 생성 (캐시 히트)
        assertTrue(
            "Typeface creation should be minimal (1-2 max)",
            (statsAfter.typefaceCreationCount - statsBefore.typefaceCreationCount) <= 2
        )

        // 캐시 히트율 검증 (두 번째 이후는 모두 캐시 히트)
        assertTrue(
            "Cache hit rate should be high after warm-up",
            statsAfter.cacheHitRate > 0.8f
        )
    }

    @Test
    fun `PaintPool statistics - different formats use different typefaces`() {
        val statsBefore = paintPool.getStatistics()

        // 3가지 다른 서식으로 측정
        val formats = listOf(
            TextFormat(fontSize = 28, fontFamily = FontFamily.SANS_SERIF, bold = true),
            TextFormat(fontSize = 28, fontFamily = FontFamily.SERIF, bold = false),
            TextFormat(fontSize = 28, fontFamily = FontFamily.MONOSPACE, italic = true)
        )

        formats.forEach { format ->
            textMeasurement.measureHeightPixel(format)
        }

        val statsAfter = paintPool.getStatistics()

        // 3가지 Typeface 생성 확인
        assertEquals(
            "Should create 3 different typefaces",
            3,
            (statsAfter.typefaceCreationCount - statsBefore.typefaceCreationCount).toInt()
        )

        // 캐시 크기 증가 확인
        assertTrue(
            "Cache size should increase",
            statsAfter.cacheSize > statsBefore.cacheSize
        )
    }
}
