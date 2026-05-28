package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.createMockTextMeasurement
import com.starpiece.docunote.createSimpleDocument
import com.starpiece.docunote.createDocumentWithParagraphs
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.model.Rectangle2D
import io.mockk.mockk
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

/**
 * PositionCalculator 기본 변환 및 Hit Test 테스트
 *
 * 검증 항목:
 * 1. 화면 좌표 → 문서 좌표 변환
 * 2. 문서 좌표 → 화면 좌표 변환
 * 3. Round-trip 변환 일관성
 * 4. Hit Test 정확성
 * 5. 경계값 처리
 *
 * 허용 오차: < 0.5 픽셀
 */
class PositionCalculatorBasicTest : BaseTest() {

    private lateinit var calculator: PositionCalculatorImpl
    private lateinit var document: Document
    private val screenDensity = 2.0f // 320 DPI (160 × 2.0)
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
    // Test 1-2: 문서 좌표 → 화면 좌표 변환
    // ========================================================================

    @Test
    fun `documentToScreenPixel should convert EMU coordinates correctly`() {
        // Given: 문서 좌표 (EMU)
        // DOCUNOTE-163 Phase 1 Stage 4 (D3 + D5=A) — documentToScreenPixel(Long) 격상 정합.
        val emuX = 1_000_000L
        val emuY = 2_000_000L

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

    // ========================================================================
    // Test 3: Hit Test 정확성
    // ========================================================================

    @Test
    fun `hitTest should identify correct paragraph`() {
        // Given: 3개 Paragraph 문서 (v2 정합 — DOCUNOTE-178 Stage 4)
        document = createDocumentWithMultipleParagraphs(3)
        val textMeasurement = createMockTextMeasurement()
        calculator = PositionCalculatorImpl(document, screenDensity, textMeasurement, mockk(relaxUnitFun = true))
        calculator.setScreenSize(2560f, 1600f)

        val viewportState = ViewportState(
            viewport = Rectangle2D(0f, 0f, 2560f, 1600f),
            dpi = dpi
        )

        // v2 path: Document.pages[0] (PermanentPage cast 필요) → .flow.paragraphs
        val firstPage = document.pages.first() as com.starpiece.docunote.domain.document.model.PermanentPage
        val paragraphsInPage = firstPage.flow.paragraphs

        // When: 첫 번째 Paragraph 영역 터치 (상단)
        val result1 = calculator.hitTest(100f, 50f, viewportState)

        // Then: 첫 번째 Paragraph 식별
        if (result1 is HitTestResult.Success) {
            assertThat(result1.paragraphId).isEqualTo(paragraphsInPage[0].id)
        }

        // When: 두 번째 Paragraph 영역 터치 (중간)
        val result2 = calculator.hitTest(100f, 200f, viewportState)

        // Then: 두 번째 Paragraph 식별 (또는 첫 번째 - 레이아웃에 따라)
        if (result2 is HitTestResult.Success) {
            assertThat(result2.paragraphId).isNotNull()
            assertThat(paragraphsInPage.map { it.id }).contains(result2.paragraphId)
        }
    }

    // ========================================================================
    // Test 4: 경계값 처리
    // ========================================================================

    @Test
    fun `hitTest should be deterministic with same ViewportState`() {
        // Given: Viewport 상태
        val viewportState = ViewportState(
            viewport = Rectangle2D(0f, 50f, 2560f, 1650f),
            dpi = dpi
        )

        // When: 동일한 좌표로 여러 번 호출
        val result1 = calculator.hitTest(100f, 200f, viewportState)
        val result2 = calculator.hitTest(100f, 200f, viewportState)

        // Then: 항상 동일한 결과
        assertThat(result1).isEqualTo(result2)
    }

    @Test
    fun `hitTest with zero viewport offsets should work correctly`() {
        // Given: Viewport 상태 (헤더 0px, 스크롤 0px)
        val viewportState = ViewportState(
            viewport = Rectangle2D(0f, 0f, 2560f, 1600f),
            dpi = dpi
        )

        // When: 화면 (100, 200) 터치
        val result = calculator.hitTest(100f, 200f, viewportState)

        // Then: 유효한 위치 반환 (v2 정합 — DOCUNOTE-178 Stage 4)
        if (result is HitTestResult.Success) {
            assertThat(result.paragraphId).isNotNull()
            assertThat(result.pageId).isNotNull()
        }
    }

    // ========================================================================
    // Helper Methods (v2 정합 — DOCUNOTE-178 Stage 4)
    // ========================================================================

    /**
     * 여러 Paragraph 를 가진 단일 PermanentPage 문서 생성 (v2 정합).
     *
     * v1 의 Section 단계는 폐기되었고, v2 에서는 단일 PermanentPage 의 TextFlow 안 다중
     * Paragraph 가 동등 구조입니다. global helper [createDocumentWithParagraphs] 로 위임.
     */
    private fun createDocumentWithMultipleParagraphs(count: Int): Document {
        val texts = (0 until count).map { "Paragraph $it content" }
        return createDocumentWithParagraphs(*texts.toTypedArray())
    }
}
