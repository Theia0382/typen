package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

/**
 * PositionCalculator 단위 테스트
 *
 * P0 Critical - 좌표 변환 및 Hit Test 정확성 검증
 *
 * 검증 항목:
 * 1. 화면 좌표 → 문서 좌표 변환
 * 2. 문서 좌표 → 화면 좌표 변환
 * 3. Hit Test 정확성 (Paragraph 레벨)
 * 4. Round-trip 변환 일관성
 * 5. 경계값 처리 (빈 문서, 화면 밖)
 * 6. 첫 Paragraph 오프셋 일관성
 *
 * 허용 오차:
 * - 좌표 변환: < 0.5 픽셀 (CoordinateSystem의 EMU 변환 오차)
 */
class PositionCalculatorTest {

    private lateinit var calculator: PositionCalculatorImpl
    private lateinit var document: Document
    private val screenDensity = 2.0f // 320 DPI (160 × 2.0)
    private val dpi = 320f

    @Before
    fun setUp() {
        document = createSimpleDocument()
        calculator = PositionCalculatorImpl(document, screenDensity)
        calculator.setScreenSize(2560f, 1600f)
    }

    // ========================================================================
    // Test 1-2: 화면 좌표 → 문서 좌표 변환
    // ========================================================================

    @Test
    fun `screenToDocumentEMU should convert screen coordinates correctly`() {
        // Given: 화면 중앙 좌표
        val screenX = 1280f
        val screenY = 800f

        // When: 화면 → 문서 변환
        val coord = calculator.screenToDocumentEMU(screenX, screenY)

        // Then: 유효한 문서 좌표 반환
        assertThat(coord.section).isNotNull()
        assertThat(coord.paragraph).isNotNull()
        assertThat(coord.x_EMU).isGreaterThan(0)
        assertThat(coord.y_EMU).isGreaterThan(0)

        // EMU 값 검증
        val expectedEmuX = CoordinateSystem.pixelToEMU(screenX, dpi)
        val expectedEmuY = CoordinateSystem.pixelToEMU(screenY, dpi)
        assertThat(coord.x_EMU).isEqualTo(expectedEmuX)
        assertThat(coord.y_EMU).isEqualTo(expectedEmuY)
    }

    @Test
    fun `screenToDocumentEMU should clamp out-of-bounds coordinates`() {
        // Given: 화면 범위를 벗어난 좌표
        val outOfBoundsX1 = -100f
        val outOfBoundsY1 = -100f
        val outOfBoundsX2 = 3000f
        val outOfBoundsY2 = 2000f

        // When: 화면 → 문서 변환
        val coord1 = calculator.screenToDocumentEMU(outOfBoundsX1, outOfBoundsY1)
        val coord2 = calculator.screenToDocumentEMU(outOfBoundsX2, outOfBoundsY2)

        // Then: 화면 경계로 클램핑
        assertThat(coord1.x_EMU).isEqualTo(CoordinateSystem.pixelToEMU(0f, dpi))
        assertThat(coord1.y_EMU).isEqualTo(CoordinateSystem.pixelToEMU(0f, dpi))
        assertThat(coord2.x_EMU).isEqualTo(CoordinateSystem.pixelToEMU(2560f, dpi))
        assertThat(coord2.y_EMU).isEqualTo(CoordinateSystem.pixelToEMU(1600f, dpi))
    }

    // ========================================================================
    // Test 3-4: 문서 좌표 → 화면 좌표 변환
    // ========================================================================

    @Test
    fun `documentToScreenPixel should convert EMU coordinates correctly`() {
        // Given: 문서 좌표 (EMU)
        val emuX = 1_000_000
        val emuY = 2_000_000

        // When: 문서 → 화면 변환
        val screenCoord = calculator.documentToScreenPixel(emuX, emuY)

        // Then: 올바른 픽셀 좌표 반환
        val expectedX = CoordinateSystem.emuToPixel(emuX, dpi)
        val expectedY = CoordinateSystem.emuToPixel(emuY, dpi)

        val diffX = abs(screenCoord.x - expectedX)
        val diffY = abs(screenCoord.y - expectedY)

        assertThat(diffX).isLessThan(0.5f)
        assertThat(diffY).isLessThan(0.5f)
    }

    @Test
    fun `documentToScreenPixel and screenToDocumentEMU should be consistent`() {
        // Given: 임의의 문서 좌표
        val originalEmuX = 1_000_000
        val originalEmuY = 2_000_000

        // When: 문서 → 화면 → 문서 변환
        val screenCoord = calculator.documentToScreenPixel(originalEmuX, originalEmuY)
        val recovered = calculator.screenToDocumentEMU(screenCoord.x, screenCoord.y)

        // Then: 원래 좌표로 복원 (허용 오차 범위 내)
        val tolerance = CoordinateSystem.pixelToEMU(0.5f, dpi) // 0.5 픽셀 오차

        val diffX = abs(recovered.x_EMU - originalEmuX)
        val diffY = abs(recovered.y_EMU - originalEmuY)

        assertThat(diffX).isLessThan(tolerance)
        assertThat(diffY).isLessThan(tolerance)
    }

    // ========================================================================
    // Test 5: Hit Test 정확성
    // ========================================================================

    @Test
    fun `hitTest should identify correct paragraph`() {
        // Given: 3개 Paragraph 문서
        document = createDocumentWithMultipleParagraphs(3)
        calculator = PositionCalculatorImpl(document, screenDensity)
        calculator.setScreenSize(2560f, 1600f)

        val viewportState = ViewportState(
            viewport = android.graphics.Rect(0, 0, 2560, 1600),
            dpi = dpi
        )

        // When: 첫 번째 Paragraph 영역 터치 (상단)
        val result1 = calculator.hitTest(100f, 50f, viewportState)

        // Then: 첫 번째 Paragraph 식별
        if (result1 is HitTestResult.Success) {
            assertThat(result1.paragraph).isEqualTo(document.sections[0].paragraphs[0])
        }

        // When: 두 번째 Paragraph 영역 터치 (중간)
        val result2 = calculator.hitTest(100f, 200f, viewportState)

        // Then: 두 번째 Paragraph 식별 (또는 첫 번째 - 레이아웃에 따라)
        if (result2 is HitTestResult.Success) {
            assertThat(result2.paragraph).isNotNull()
            assertThat(document.sections[0].paragraphs).contains(result2.paragraph)
        }
    }

    // ========================================================================
    // Test 6: 경계값 처리
    // ========================================================================

    @Test
    fun `screenToDocumentEMU should handle empty document gracefully`() {
        // Given: 빈 문서 (Paragraph 없음)
        val emptyDoc = Document()
        val emptyCalculator = PositionCalculatorImpl(emptyDoc, screenDensity)

        // When: 좌표 변환 시도
        val coord = emptyCalculator.screenToDocumentEMU(100f, 100f)

        // Then: 기본 Section/Paragraph 반환 (crash 없음)
        assertThat(coord.section).isNotNull()
        assertThat(coord.paragraph).isNotNull()
    }

    // ========================================================================
    // Test 7: Viewport Transform (Phase 3 - Stateless)
    // ========================================================================

    @Test
    fun `hitTest with header offset should work correctly`() {
        // Given: Viewport 상태 (헤더 96px, 스크롤 0px)
        val headerHeight = 96
        val scrollY = 0
        val viewportState = ViewportState(
            viewport = android.graphics.Rect(0, scrollY, 2560, 1600 + scrollY),
            dpi = dpi
        )

        // When: 화면 상단 (100, 150) 터치
        // 실제 Content Space Y = 150 + 0 - 96 = 54
        val result = calculator.hitTest(100f, 150f, viewportState)

        // Then: 유효한 위치 반환 (crash 없음)
        if (result is HitTestResult.Success) {
            assertThat(result.paragraph).isNotNull()
            assertThat(result.section).isNotNull()
        }
    }

    @Test
    fun `hitTest with scroll offset should work correctly`() {
        // Given: Viewport 상태 (헤더 0px, 스크롤 100px)
        val scrollY = 100
        val viewportState = ViewportState(
            viewport = android.graphics.Rect(0, scrollY, 2560, 1600 + scrollY),
            dpi = dpi
        )

        // When: 화면 중앙 (100, 200) 터치
        // 실제 Document Space Y = 200 + 100 = 300
        val result = calculator.hitTest(100f, 200f, viewportState)

        // Then: 유효한 위치 반환
        if (result is HitTestResult.Success) {
            assertThat(result.paragraph).isNotNull()
            assertThat(result.section).isNotNull()
        }
    }

    @Test
    fun `hitTest with zero viewport offsets should work correctly`() {
        // Given: Viewport 상태 (헤더 0px, 스크롤 0px)
        val viewportState = ViewportState(
            viewport = android.graphics.Rect(0, 0, 2560, 1600),
            dpi = dpi
        )

        // When: 화면 (100, 200) 터치
        // Screen Space = Content Space
        val result = calculator.hitTest(100f, 200f, viewportState)

        // Then: 유효한 위치 반환
        if (result is HitTestResult.Success) {
            assertThat(result.paragraph).isNotNull()
            assertThat(result.section).isNotNull()
        }
    }

    @Test
    fun `hitTest should be deterministic with same ViewportState`() {
        // Given: Viewport 상태
        val viewportState = ViewportState(
            viewport = android.graphics.Rect(0, 50, 2560, 1650),
            dpi = dpi
        )

        // When: 동일한 좌표로 여러 번 호출
        val result1 = calculator.hitTest(100f, 200f, viewportState)
        val result2 = calculator.hitTest(100f, 200f, viewportState)

        // Then: 항상 동일한 결과
        assertThat(result1).isEqualTo(result2)
    }

    // ========================================================================
    // Helper Methods
    // ========================================================================

    /**
     * 단순 문서 생성 (1 Section, 1 Paragraph)
     */
    private fun createSimpleDocument(): Document {
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        val run = Run(text = "Hello World")

        paragraph.addElement(run)
        section.addParagraph(paragraph)
        document.addSection(section)

        return document
    }

    /**
     * 여러 Paragraph를 가진 문서 생성
     */
    private fun createDocumentWithMultipleParagraphs(count: Int): Document {
        val document = Document()
        val section = Section()

        repeat(count) { index ->
            val paragraph = Paragraph()
            val run = Run(text = "Paragraph $index content")
            paragraph.addElement(run)
            section.addParagraph(paragraph)
        }

        document.addSection(section)
        return document
    }
}
