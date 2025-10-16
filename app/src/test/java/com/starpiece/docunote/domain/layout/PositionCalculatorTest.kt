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

        // When: 첫 번째 Paragraph 영역 터치 (상단)
        val position1 = calculator.hitTest(100f, 50f)

        // Then: 첫 번째 Paragraph 식별
        assertThat(position1.paragraph).isEqualTo(document.sections[0].paragraphs[0])

        // When: 두 번째 Paragraph 영역 터치 (중간)
        val position2 = calculator.hitTest(100f, 200f)

        // Then: 두 번째 Paragraph 식별 (또는 첫 번째 - 레이아웃에 따라)
        assertThat(position2.paragraph).isNotNull()
        assertThat(document.sections[0].paragraphs).contains(position2.paragraph)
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
    // Test 7: Viewport Transform (Phase 2)
    // ========================================================================

    @Test
    fun `screenToDocumentEMU should apply viewport transform with header offset`() {
        // Given: Viewport 상태 설정 (헤더 96px, 스크롤 0px)
        val headerHeight = 96f
        val scrollY = 0f
        calculator.setViewportState(headerHeight, scrollY)

        // When: 화면 (100, 200) 터치
        val screenX = 100f
        val screenY = 200f
        val coord = calculator.screenToDocumentEMU(screenX, screenY)

        // Then: Content Space는 (100, 104)여야 함 (200 - 96 = 104)
        val expectedContentY = screenY + scrollY - headerHeight // 200 + 0 - 96 = 104
        val expectedEmuY = CoordinateSystem.pixelToEMU(expectedContentY, dpi)

        assertThat(coord.y_EMU).isEqualTo(expectedEmuY)
    }

    @Test
    fun `screenToDocumentEMU should apply viewport transform with scroll offset`() {
        // Given: Viewport 상태 설정 (헤더 96px, 스크롤 100px)
        val headerHeight = 96f
        val scrollY = 100f
        calculator.setViewportState(headerHeight, scrollY)

        // When: 화면 (100, 200) 터치
        val screenX = 100f
        val screenY = 200f
        val coord = calculator.screenToDocumentEMU(screenX, screenY)

        // Then: Content Space는 (100, 204)여야 함 (200 + 100 - 96 = 204)
        val expectedContentY = screenY + scrollY - headerHeight // 200 + 100 - 96 = 204
        val expectedEmuY = CoordinateSystem.pixelToEMU(expectedContentY, dpi)

        assertThat(coord.y_EMU).isEqualTo(expectedEmuY)
    }

    @Test
    fun `screenToDocumentEMU should handle zero viewport offsets`() {
        // Given: Viewport 상태 설정 (헤더 0px, 스크롤 0px)
        calculator.setViewportState(0f, 0f)

        // When: 화면 (100, 200) 터치
        val screenX = 100f
        val screenY = 200f
        val coord = calculator.screenToDocumentEMU(screenX, screenY)

        // Then: Screen Space = Content Space
        val expectedEmuY = CoordinateSystem.pixelToEMU(screenY, dpi)

        assertThat(coord.y_EMU).isEqualTo(expectedEmuY)
    }

    @Test
    fun `hitTest should apply viewport transform correctly`() {
        // Given: Viewport 상태 설정 (헤더 96px, 스크롤 0px)
        calculator.setViewportState(96f, 0f)

        // When: 화면 상단 (100, 100) 터치
        val position = calculator.hitTest(100f, 100f)

        // Then: 유효한 위치 반환 (crash 없음)
        assertThat(position.paragraph).isNotNull()
        assertThat(position.section).isNotNull()
    }

    @Test
    fun `viewport transform should be consistent across multiple calls`() {
        // Given: Viewport 상태 설정
        val headerHeight = 96f
        val scrollY = 50f
        calculator.setViewportState(headerHeight, scrollY)

        // When: 동일한 좌표로 여러 번 변환
        val coord1 = calculator.screenToDocumentEMU(100f, 200f)
        val coord2 = calculator.screenToDocumentEMU(100f, 200f)

        // Then: 항상 동일한 결과
        assertThat(coord1.x_EMU).isEqualTo(coord2.x_EMU)
        assertThat(coord1.y_EMU).isEqualTo(coord2.y_EMU)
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
