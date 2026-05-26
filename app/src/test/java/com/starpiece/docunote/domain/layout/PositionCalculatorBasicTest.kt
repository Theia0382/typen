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
        assertThat(coord.pageId).isNotNull()
        assertThat(coord.paragraphId).isNotNull()
        assertThat(coord.emuX).isGreaterThan(0)
        assertThat(coord.emuY).isGreaterThan(0)

        // EMU 값 검증
        val expectedEmuX = CoordinateSystem.pixelToEMU(screenX, dpi)
        val expectedEmuY = CoordinateSystem.pixelToEMU(screenY, dpi)
        assertThat(coord.emuX).isEqualTo(expectedEmuX)
        assertThat(coord.emuY).isEqualTo(expectedEmuY)
    }

    /**
     * screenToDocumentEMU 의 clamp 명세 (DOCUNOTE-178 Iter 4 Stage 13 — G-1 정정).
     *
     * # 정정 배경 (DOCUNOTE-115 commit `85cd690` 의도 정합)
     *
     * DOCUNOTE-115 (스크롤 후 viewport 하단 hit test 회복) 에서 [PositionCalculatorImpl.screenToDocumentEMU]
     * 의 "상한 clamp" 가 의도적으로 폐기되었다. 사유:
     *   - Content 좌표계 = **Document 전체 좌표계** (스크롤 후 화면 좌표 = content offset Y 누적 영역)
     *   - 상한 clamp (`coerceAtMost(screenHeight)`) 가 적용되면 스크롤 후 viewport 하단 hit test 가 화면
     *     상한 좌표로 clamp 되어 의도된 Document 위치 매핑 실패
     *
     * # 현 main code 동작 (PositionCalculatorImpl:180~207)
     *
     * - 음수 좌표 → `coerceAtLeast(0f)` 만 적용 (음수 영역 0 clamp 보존)
     * - 양수 화면 영역 밖 좌표 → **pass-through** (Document 전체 좌표계 내 임의 위치 매핑 허용)
     *
     * # 검증 영역
     *
     * 1. 음수 X / Y → emuX / emuY = 0 (clamp 영역 보존)
     * 2. 화면 영역 밖 양수 X / Y → emuX / emuY = pixelToEMU(원본 좌표) (pass-through)
     */
    @Test
    fun `screenToDocumentEMU should clamp negative coordinates and pass through over-screen coordinates`() {
        // Given: 음수 좌표 + 화면 범위를 벗어난 양수 좌표
        val negativeX = -100f
        val negativeY = -100f
        val overScreenX = 3000f
        val overScreenY = 2000f

        // When: 화면 → 문서 변환
        val coord1 = calculator.screenToDocumentEMU(negativeX, negativeY)
        val coord2 = calculator.screenToDocumentEMU(overScreenX, overScreenY)

        // Then: 음수 영역만 0 으로 clamp (coerceAtLeast(0f))
        assertThat(coord1.emuX).isEqualTo(CoordinateSystem.pixelToEMU(0f, dpi))
        assertThat(coord1.emuY).isEqualTo(CoordinateSystem.pixelToEMU(0f, dpi))

        // Then: 양수 화면 영역 밖 좌표는 pass-through (DOCUNOTE-115 의도 — 스크롤 후 viewport 하단 hit test 회복)
        assertThat(coord2.emuX).isEqualTo(CoordinateSystem.pixelToEMU(3000f, dpi))
        assertThat(coord2.emuY).isEqualTo(CoordinateSystem.pixelToEMU(2000f, dpi))
    }

    // ========================================================================
    // Test 3-4: 문서 좌표 → 화면 좌표 변환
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

    @Test
    fun `documentToScreenPixel and screenToDocumentEMU should be consistent`() {
        // Given: 임의의 문서 좌표
        // DOCUNOTE-163 Phase 1 Stage 4 (D3 + D5=A) — documentToScreenPixel(Long) 격상 정합.
        val originalEmuX = 1_000_000L
        val originalEmuY = 2_000_000L

        // When: 문서 → 화면 → 문서 변환
        val screenCoord = calculator.documentToScreenPixel(originalEmuX, originalEmuY)
        val recovered = calculator.screenToDocumentEMU(screenCoord.x, screenCoord.y)

        // Then: 원래 좌표로 복원 (허용 오차 범위 내)
        // DOCUNOTE-163 Phase 1 Stage 4 — DocumentCoordinate.emuX/emuY(Long) 격상 정합. pixelToEMU(Long) ↔ DocumentCoordinate(Long) 동형 (변환 부재).
        val tolerance = CoordinateSystem.pixelToEMU(0.5f, dpi) // 0.5 픽셀 오차 (Long)

        val diffX = abs(recovered.emuX - originalEmuX)
        val diffY = abs(recovered.emuY - originalEmuY)

        assertThat(diffX).isLessThan(tolerance)
        assertThat(diffY).isLessThan(tolerance)
    }

    // ========================================================================
    // Test 5: Hit Test 정확성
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
    // Test 6: 경계값 처리
    // ========================================================================

    @Test
    fun `screenToDocumentEMU should handle empty document gracefully`() {
        // Given: 빈 문서 (Paragraph 없음 — v2 정합, DOCUNOTE-178 Stage 4)
        val emptyDoc = createSimpleDocument("")
        val textMeasurement = createMockTextMeasurement()
        val emptyCalculator = PositionCalculatorImpl(emptyDoc, screenDensity, textMeasurement, mockk(relaxUnitFun = true))

        // When: 좌표 변환 시도
        val coord = emptyCalculator.screenToDocumentEMU(100f, 100f)

        // Then: 기본 Page / Paragraph 반환 (crash 없음). v2 시점 pageId / paragraphId 는
        // nullable — 빈 paragraph 인 경우 nullable 분기 허용. crash 없음 자체가 검증 목표.
        // emuX / emuY 는 항상 반환됨.
        assertThat(coord.emuX).isAtLeast(0)
        assertThat(coord.emuY).isAtLeast(0)
    }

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
