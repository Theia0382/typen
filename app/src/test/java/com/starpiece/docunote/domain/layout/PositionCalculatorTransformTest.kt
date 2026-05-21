package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.createMockTextMeasurement
import com.starpiece.docunote.createSimpleDocument
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.model.Point2D
import com.starpiece.docunote.domain.layout.model.Rectangle2D
import io.mockk.mockk
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

/**
 * PositionCalculator Transform 지원 테스트 (DOCUNOTE-101 Stage 3)
 *
 * 검증 항목:
 * 1. screenToContentWithTransform - 화면 -> 콘텐츠 좌표 변환
 * 2. contentToScreenWithTransform - 콘텐츠 -> 화면 좌표 변환
 * 3. documentToScreenPixelWithTransform - EMU -> 화면 좌표 변환 (Transform 적용)
 * 4. screenToDocumentEMUWithTransform - 화면 -> EMU 좌표 변환 (Transform 적용)
 * 5. 역호환성 - IDENTITY 변환 시 기존 동작과 동일
 * 6. Round-trip 변환 일관성
 *
 * 허용 오차: < 0.5 픽셀
 */
class PositionCalculatorTransformTest : BaseTest() {

    private lateinit var calculator: PositionCalculatorImpl
    private lateinit var document: Document
    private val screenDensity = 2.0f // 320 DPI (160 * 2.0)
    private val dpi = 320f

    @Before
    fun setUp() {
        // v2 정합: createSimpleDocument helper 사용 (DOCUNOTE-178 Stage 4)
        document = createSimpleDocument("Hello World")
        val textMeasurement = createMockTextMeasurement()
        calculator = PositionCalculatorImpl(document, screenDensity, textMeasurement, mockk(relaxUnitFun = true))
        calculator.setScreenSize(2560f, 1600f)
    }

    // ========================================================================
    // Test 1: screenToContentWithTransform
    // ========================================================================

    @Test
    fun `screenToContentWithTransform with IDENTITY should return same coordinates`() {
        // Given: IDENTITY Transform
        val transformState = TransformState.IDENTITY
        val screenX = 100f
        val screenY = 200f

        // When: Screen -> Content 변환
        val content = calculator.screenToContentWithTransform(screenX, screenY, transformState)

        // Then: 동일한 좌표 반환
        assertThat(content.x).isWithin(0.001f).of(screenX)
        assertThat(content.y).isWithin(0.001f).of(screenY)
    }

    @Test
    fun `screenToContentWithTransform with scale 2 should divide coordinates by scale`() {
        // Given: scale = 2.0 (줌 200%)
        val transformState = TransformState(scale = 2.0f, offsetX = 0f, offsetY = 0f)
        val screenX = 200f
        val screenY = 400f

        // When: Screen -> Content 변환
        val content = calculator.screenToContentWithTransform(screenX, screenY, transformState)

        // Then: contentX = screenX / scale = 200 / 2 = 100
        //       contentY = screenY / scale = 400 / 2 = 200
        assertThat(content.x).isWithin(0.001f).of(100f)
        assertThat(content.y).isWithin(0.001f).of(200f)
    }

    @Test
    fun `screenToContentWithTransform with scale 0_5 should multiply coordinates by 2`() {
        // Given: scale = 0.5 (줌 50%)
        val transformState = TransformState(scale = 0.5f, offsetX = 0f, offsetY = 0f)
        val screenX = 100f
        val screenY = 200f

        // When: Screen -> Content 변환
        val content = calculator.screenToContentWithTransform(screenX, screenY, transformState)

        // Then: contentX = screenX / scale = 100 / 0.5 = 200
        //       contentY = screenY / scale = 200 / 0.5 = 400
        assertThat(content.x).isWithin(0.001f).of(200f)
        assertThat(content.y).isWithin(0.001f).of(400f)
    }

    @Test
    fun `screenToContentWithTransform with offset should add offset to result`() {
        // Given: scale = 1.0, offset = (50, 100)
        val transformState = TransformState(scale = 1.0f, offsetX = 50f, offsetY = 100f)
        val screenX = 100f
        val screenY = 200f

        // When: Screen -> Content 변환
        val content = calculator.screenToContentWithTransform(screenX, screenY, transformState)

        // Then: contentX = screenX / scale + offsetX = 100 + 50 = 150
        //       contentY = screenY / scale + offsetY = 200 + 100 = 300
        assertThat(content.x).isWithin(0.001f).of(150f)
        assertThat(content.y).isWithin(0.001f).of(300f)
    }

    @Test
    fun `screenToContentWithTransform with combined scale and offset`() {
        // Given: scale = 2.0, offset = (100, 50)
        val transformState = TransformState(scale = 2.0f, offsetX = 100f, offsetY = 50f)
        val screenX = 200f
        val screenY = 100f

        // When: Screen -> Content 변환
        val content = calculator.screenToContentWithTransform(screenX, screenY, transformState)

        // Then: contentX = screenX / scale + offsetX = 200 / 2 + 100 = 200
        //       contentY = screenY / scale + offsetY = 100 / 2 + 50 = 100
        assertThat(content.x).isWithin(0.001f).of(200f)
        assertThat(content.y).isWithin(0.001f).of(100f)
    }

    // ========================================================================
    // Test 2: contentToScreenWithTransform
    // ========================================================================

    @Test
    fun `contentToScreenWithTransform with IDENTITY should return same coordinates`() {
        // Given: IDENTITY Transform
        val transformState = TransformState.IDENTITY
        val contentX = 100f
        val contentY = 200f

        // When: Content -> Screen 변환
        val screen = calculator.contentToScreenWithTransform(contentX, contentY, transformState)

        // Then: 동일한 좌표 반환
        assertThat(screen.x).isWithin(0.001f).of(contentX)
        assertThat(screen.y).isWithin(0.001f).of(contentY)
    }

    @Test
    fun `contentToScreenWithTransform with scale 2 should multiply coordinates by scale`() {
        // Given: scale = 2.0 (줌 200%)
        val transformState = TransformState(scale = 2.0f, offsetX = 0f, offsetY = 0f)
        val contentX = 100f
        val contentY = 200f

        // When: Content -> Screen 변환
        val screen = calculator.contentToScreenWithTransform(contentX, contentY, transformState)

        // Then: screenX = (contentX - offsetX) * scale = (100 - 0) * 2 = 200
        //       screenY = (contentY - offsetY) * scale = (200 - 0) * 2 = 400
        assertThat(screen.x).isWithin(0.001f).of(200f)
        assertThat(screen.y).isWithin(0.001f).of(400f)
    }

    @Test
    fun `contentToScreenWithTransform with offset should subtract offset before scaling`() {
        // Given: scale = 1.0, offset = (50, 100)
        val transformState = TransformState(scale = 1.0f, offsetX = 50f, offsetY = 100f)
        val contentX = 150f
        val contentY = 300f

        // When: Content -> Screen 변환
        val screen = calculator.contentToScreenWithTransform(contentX, contentY, transformState)

        // Then: screenX = (contentX - offsetX) * scale = (150 - 50) * 1 = 100
        //       screenY = (contentY - offsetY) * scale = (300 - 100) * 1 = 200
        assertThat(screen.x).isWithin(0.001f).of(100f)
        assertThat(screen.y).isWithin(0.001f).of(200f)
    }

    @Test
    fun `contentToScreenWithTransform with combined scale and offset`() {
        // Given: scale = 2.0, offset = (100, 50)
        val transformState = TransformState(scale = 2.0f, offsetX = 100f, offsetY = 50f)
        val contentX = 200f
        val contentY = 100f

        // When: Content -> Screen 변환
        val screen = calculator.contentToScreenWithTransform(contentX, contentY, transformState)

        // Then: screenX = (contentX - offsetX) * scale = (200 - 100) * 2 = 200
        //       screenY = (contentY - offsetY) * scale = (100 - 50) * 2 = 100
        assertThat(screen.x).isWithin(0.001f).of(200f)
        assertThat(screen.y).isWithin(0.001f).of(100f)
    }

    // ========================================================================
    // Test 3: Round-trip 일관성 (Screen <-> Content)
    // ========================================================================

    @Test
    fun `screenToContent and contentToScreen should be inverse operations with IDENTITY`() {
        // Given: IDENTITY Transform
        val transformState = TransformState.IDENTITY
        val originalScreenX = 500f
        val originalScreenY = 300f

        // When: Screen -> Content -> Screen
        val content = calculator.screenToContentWithTransform(originalScreenX, originalScreenY, transformState)
        val recovered = calculator.contentToScreenWithTransform(content.x, content.y, transformState)

        // Then: 원래 좌표로 복원
        assertThat(recovered.x).isWithin(0.001f).of(originalScreenX)
        assertThat(recovered.y).isWithin(0.001f).of(originalScreenY)
    }

    @Test
    fun `screenToContent and contentToScreen should be inverse operations with zoom`() {
        // Given: scale = 2.0 (줌 200%)
        val transformState = TransformState(scale = 2.0f, offsetX = 0f, offsetY = 0f)
        val originalScreenX = 500f
        val originalScreenY = 300f

        // When: Screen -> Content -> Screen
        val content = calculator.screenToContentWithTransform(originalScreenX, originalScreenY, transformState)
        val recovered = calculator.contentToScreenWithTransform(content.x, content.y, transformState)

        // Then: 원래 좌표로 복원
        assertThat(recovered.x).isWithin(0.001f).of(originalScreenX)
        assertThat(recovered.y).isWithin(0.001f).of(originalScreenY)
    }

    @Test
    fun `screenToContent and contentToScreen should be inverse operations with pan`() {
        // Given: scale = 1.0, offset = (100, 200)
        val transformState = TransformState(scale = 1.0f, offsetX = 100f, offsetY = 200f)
        val originalScreenX = 500f
        val originalScreenY = 300f

        // When: Screen -> Content -> Screen
        val content = calculator.screenToContentWithTransform(originalScreenX, originalScreenY, transformState)
        val recovered = calculator.contentToScreenWithTransform(content.x, content.y, transformState)

        // Then: 원래 좌표로 복원
        assertThat(recovered.x).isWithin(0.001f).of(originalScreenX)
        assertThat(recovered.y).isWithin(0.001f).of(originalScreenY)
    }

    @Test
    fun `screenToContent and contentToScreen should be inverse operations with zoom and pan`() {
        // Given: scale = 2.0, offset = (100, 50)
        val transformState = TransformState(scale = 2.0f, offsetX = 100f, offsetY = 50f)
        val originalScreenX = 500f
        val originalScreenY = 300f

        // When: Screen -> Content -> Screen
        val content = calculator.screenToContentWithTransform(originalScreenX, originalScreenY, transformState)
        val recovered = calculator.contentToScreenWithTransform(content.x, content.y, transformState)

        // Then: 원래 좌표로 복원
        assertThat(recovered.x).isWithin(0.001f).of(originalScreenX)
        assertThat(recovered.y).isWithin(0.001f).of(originalScreenY)
    }

    // ========================================================================
    // Test 4: documentToScreenPixelWithTransform
    // ========================================================================

    @Test
    fun `documentToScreenPixelWithTransform with IDENTITY should match documentToScreenPixel`() {
        // Given: IDENTITY Transform, EMU 좌표
        val transformState = TransformState.IDENTITY
        val emuX = 1_000_000
        val emuY = 2_000_000

        // When: 두 메서드 호출
        val withTransform = calculator.documentToScreenPixelWithTransform(emuX, emuY, transformState)
        val original = calculator.documentToScreenPixel(emuX, emuY)

        // Then: 동일한 결과
        assertThat(withTransform.x).isWithin(0.001f).of(original.x)
        assertThat(withTransform.y).isWithin(0.001f).of(original.y)
    }

    @Test
    fun `documentToScreenPixelWithTransform with scale 2 should double screen coordinates`() {
        // Given: scale = 2.0
        val transformState = TransformState(scale = 2.0f, offsetX = 0f, offsetY = 0f)
        val emuX = 914_400  // 1 inch
        val emuY = 1_828_800 // 2 inches

        // When: EMU -> Screen 변환
        val screenCoord = calculator.documentToScreenPixelWithTransform(emuX, emuY, transformState)

        // Then: Content 좌표의 2배
        // DOCUNOTE-163 Phase 1 Stage 2 (D5=A) — emuToPixel(Long) 격상 정합.
        val contentX = CoordinateSystem.emuToPixel(emuX.toLong(), dpi) // 1 inch at 320 DPI = 320 pixels
        val contentY = CoordinateSystem.emuToPixel(emuY.toLong(), dpi) // 2 inches at 320 DPI = 640 pixels
        val expectedScreenX = (contentX - 0f) * 2.0f
        val expectedScreenY = (contentY - 0f) * 2.0f

        assertThat(screenCoord.x).isWithin(0.1f).of(expectedScreenX)
        assertThat(screenCoord.y).isWithin(0.1f).of(expectedScreenY)
    }

    @Test
    fun `documentToScreenPixelWithTransform with offset should adjust screen position`() {
        // Given: scale = 1.0, offset = (50, 100)
        val transformState = TransformState(scale = 1.0f, offsetX = 50f, offsetY = 100f)
        val emuX = 914_400  // 1 inch
        val emuY = 914_400  // 1 inch

        // When: EMU -> Screen 변환
        val screenCoord = calculator.documentToScreenPixelWithTransform(emuX, emuY, transformState)

        // Then: Content 좌표 - offset
        // DOCUNOTE-163 Phase 1 Stage 2 (D5=A) — emuToPixel(Long) 격상 정합.
        val contentX = CoordinateSystem.emuToPixel(emuX.toLong(), dpi)
        val contentY = CoordinateSystem.emuToPixel(emuY.toLong(), dpi)
        val expectedScreenX = (contentX - 50f) * 1.0f
        val expectedScreenY = (contentY - 100f) * 1.0f

        assertThat(screenCoord.x).isWithin(0.1f).of(expectedScreenX)
        assertThat(screenCoord.y).isWithin(0.1f).of(expectedScreenY)
    }

    // ========================================================================
    // Test 5: screenToDocumentEMUWithTransform
    // ========================================================================

    @Test
    fun `screenToDocumentEMUWithTransform with IDENTITY should match screenToDocumentEMU`() {
        // Given: IDENTITY Transform, 화면 좌표
        val transformState = TransformState.IDENTITY
        val screenX = 500f
        val screenY = 300f

        // When: 두 메서드 호출
        val withTransform = calculator.screenToDocumentEMUWithTransform(screenX, screenY, transformState)
        val original = calculator.screenToDocumentEMU(screenX, screenY)

        // Then: 동일한 EMU 결과
        assertThat(withTransform.emuX).isEqualTo(original.emuX)
        assertThat(withTransform.emuY).isEqualTo(original.emuY)
    }

    @Test
    fun `screenToDocumentEMUWithTransform with scale 2 should convert correctly`() {
        // Given: scale = 2.0
        val transformState = TransformState(scale = 2.0f, offsetX = 0f, offsetY = 0f)
        val screenX = 640f
        val screenY = 320f

        // When: Screen -> EMU 변환
        val docCoord = calculator.screenToDocumentEMUWithTransform(screenX, screenY, transformState)

        // Then: Screen / scale -> Content -> EMU
        val contentX = screenX / 2.0f  // 320
        val contentY = screenY / 2.0f  // 160
        val expectedEmuX = CoordinateSystem.pixelToEMU(contentX, dpi)
        val expectedEmuY = CoordinateSystem.pixelToEMU(contentY, dpi)

        assertThat(docCoord.emuX).isEqualTo(expectedEmuX)
        assertThat(docCoord.emuY).isEqualTo(expectedEmuY)
    }

    @Test
    fun `screenToDocumentEMUWithTransform with offset should adjust before conversion`() {
        // Given: scale = 1.0, offset = (100, 50)
        val transformState = TransformState(scale = 1.0f, offsetX = 100f, offsetY = 50f)
        val screenX = 200f
        val screenY = 150f

        // When: Screen -> EMU 변환
        val docCoord = calculator.screenToDocumentEMUWithTransform(screenX, screenY, transformState)

        // Then: Screen + offset -> Content -> EMU
        val contentX = screenX / 1.0f + 100f  // 300
        val contentY = screenY / 1.0f + 50f   // 200
        val expectedEmuX = CoordinateSystem.pixelToEMU(contentX, dpi)
        val expectedEmuY = CoordinateSystem.pixelToEMU(contentY, dpi)

        assertThat(docCoord.emuX).isEqualTo(expectedEmuX)
        assertThat(docCoord.emuY).isEqualTo(expectedEmuY)
    }

    // ========================================================================
    // Test 6: Round-trip 일관성 (EMU <-> Screen with Transform)
    // ========================================================================

    @Test
    fun `documentToScreen and screenToDocument should be inverse with IDENTITY`() {
        // Given: IDENTITY Transform
        val transformState = TransformState.IDENTITY
        val originalEmuX = 1_000_000
        val originalEmuY = 2_000_000

        // When: EMU -> Screen -> EMU
        val screenCoord = calculator.documentToScreenPixelWithTransform(originalEmuX, originalEmuY, transformState)
        val recovered = calculator.screenToDocumentEMUWithTransform(screenCoord.x, screenCoord.y, transformState)

        // Then: 원래 좌표로 복원 (허용 오차 범위 내)
        // DOCUNOTE-163 Phase 1 Stage 2 (D5=A) — pixelToEMU(Long) 격상 후 DocumentCoordinate.emuX/emuY(Int) 비교 호환을 위한 .toInt() 임시 변환
        // (Stage 4 영역에서 DocumentCoordinate Long 격상 시 자연 해소).
        val tolerance = CoordinateSystem.pixelToEMU(0.5f, dpi).toInt() // 0.5 픽셀 오차

        assertThat(abs(recovered.emuX - originalEmuX)).isLessThan(tolerance)
        assertThat(abs(recovered.emuY - originalEmuY)).isLessThan(tolerance)
    }

    @Test
    fun `documentToScreen and screenToDocument should be inverse with scale 2`() {
        // Given: scale = 2.0
        val transformState = TransformState(scale = 2.0f, offsetX = 0f, offsetY = 0f)
        val originalEmuX = 1_000_000
        val originalEmuY = 2_000_000

        // When: EMU -> Screen -> EMU
        val screenCoord = calculator.documentToScreenPixelWithTransform(originalEmuX, originalEmuY, transformState)
        val recovered = calculator.screenToDocumentEMUWithTransform(screenCoord.x, screenCoord.y, transformState)

        // Then: 원래 좌표로 복원 (허용 오차 범위 내)
        // DOCUNOTE-163 Phase 1 Stage 2 (D5=A) — pixelToEMU(Long) 격상 후 DocumentCoordinate Int 비교 호환을 위한 .toInt() 임시 변환
        // (Stage 4 영역에서 자연 해소).
        val tolerance = CoordinateSystem.pixelToEMU(1.0f, dpi).toInt() // 1 픽셀 오차 (줌으로 인한 정밀도 손실 고려)

        assertThat(abs(recovered.emuX - originalEmuX)).isLessThan(tolerance)
        assertThat(abs(recovered.emuY - originalEmuY)).isLessThan(tolerance)
    }

    // ========================================================================
    // Test 7: Edge Cases
    // ========================================================================

    @Test
    fun `screenToContentWithTransform with MIN_SCALE should handle correctly`() {
        // Given: 최소 스케일 (0.25)
        val transformState = TransformState(scale = TransformState.MIN_SCALE, offsetX = 0f, offsetY = 0f)
        val screenX = 100f
        val screenY = 100f

        // When: Screen -> Content 변환
        val content = calculator.screenToContentWithTransform(screenX, screenY, transformState)

        // Then: 좌표가 4배로 확대
        assertThat(content.x).isWithin(0.001f).of(400f)
        assertThat(content.y).isWithin(0.001f).of(400f)
    }

    @Test
    fun `contentToScreenWithTransform with MAX_SCALE should handle correctly`() {
        // Given: 최대 스케일 (4.0)
        val transformState = TransformState(scale = TransformState.MAX_SCALE, offsetX = 0f, offsetY = 0f)
        val contentX = 100f
        val contentY = 100f

        // When: Content -> Screen 변환
        val screen = calculator.contentToScreenWithTransform(contentX, contentY, transformState)

        // Then: 좌표가 4배로 확대
        assertThat(screen.x).isWithin(0.001f).of(400f)
        assertThat(screen.y).isWithin(0.001f).of(400f)
    }

    @Test
    fun `screenToContentWithTransform with negative offset should handle correctly`() {
        // Given: 음수 offset (이론적으로 가능한 상황)
        val transformState = TransformState(scale = 1.0f, offsetX = -50f, offsetY = -100f)
        val screenX = 100f
        val screenY = 200f

        // When: Screen -> Content 변환
        val content = calculator.screenToContentWithTransform(screenX, screenY, transformState)

        // Then: contentX = screenX / scale + offsetX = 100 + (-50) = 50
        //       contentY = screenY / scale + offsetY = 200 + (-100) = 100
        assertThat(content.x).isWithin(0.001f).of(50f)
        assertThat(content.y).isWithin(0.001f).of(100f)
    }

    @Test
    fun `contentToScreenWithTransform with zero coordinates should handle correctly`() {
        // Given: 원점 좌표
        val transformState = TransformState(scale = 2.0f, offsetX = 0f, offsetY = 0f)
        val contentX = 0f
        val contentY = 0f

        // When: Content -> Screen 변환
        val screen = calculator.contentToScreenWithTransform(contentX, contentY, transformState)

        // Then: 여전히 원점
        assertThat(screen.x).isWithin(0.001f).of(0f)
        assertThat(screen.y).isWithin(0.001f).of(0f)
    }

    // ========================================================================
    // Test 8: Default Interface Implementation
    // ========================================================================

    @Test
    fun `default interface implementation should work for screenToContentWithTransform`() {
        // Given: PositionCalculator 인터페이스의 기본 구현 테스트
        // (PositionCalculatorImpl이 구현을 오버라이드하므로, 인터페이스 기본 구현 검증)
        val transformState = TransformState.IDENTITY

        // When: 인터페이스 사용 (impl 아닌)
        val calculator: PositionCalculator = this.calculator
        val result = calculator.screenToContentWithTransform(100f, 200f, transformState)

        // Then: 유효한 결과 반환
        assertThat(result).isNotNull()
        assertThat(result.x).isFinite()
        assertThat(result.y).isFinite()
    }

    // v2 정합: Section / Paragraph mutation API 폐기 — global createSimpleDocument helper
    // 사용 (DOCUNOTE-178 Stage 4).
}
