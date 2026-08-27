package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.createMockTextMeasurement
import com.starpiece.docunote.createSimpleDocument
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import io.mockk.mockk

/**
 * PositionCalculator 복잡한 시나리오 테스트
 *
 * 검증 항목:
 * 1. documentToScreenRect (선택 영역 변환)
 */
class PositionCalculatorComplexTest : BaseTest() {

    private lateinit var calculator: PositionCalculatorImpl
    private lateinit var document: Document
    private val screenDensity = 2.0f // 320 DPI (160 × 2.0)
    private val dpi = 320f

    @Before
    fun setUp() {
        // 정합: createSimpleDocument helper 사용
        document = createSimpleDocument("Hello World")
        val textMeasurement = createMockTextMeasurement()
        calculator = PositionCalculatorImpl(document, screenDensity, textMeasurement, mockk(relaxUnitFun = true))
    }

    // ========================================================================
    // Test: documentToScreenRect
    // ========================================================================

    @Test
    fun `documentToScreenRect should convert single line selection bounds`() {
        // Given: 단일 라인 선택 영역 (EMU)
        val rect = RectEMU(
            left = 914400,    // 1인치 = 914400 EMU
            top = 914400,
            right = 4572000,  // 5인치
            bottom = 1142880  // 1.2498688인치 (1.25인치는 1143000 EMU — 근사 아님에 주의)
        )

        // When: 문서 좌표 → 화면 좌표 변환
        val screenRect = calculator.documentToScreenRect(rect)

        // Then: 4 모서리 모두 dpi=320f 기준 literal 로 못박는다 (inch × 320).
        //   1in→320 / 5in→1600 / 1.2498688in→399.958. 순서·부호 단언만으로는 변환 계수가
        //   바뀌어도 통과하므로(near-vacuous) 기대값 자체를 고정한다.
        assertThat(screenRect).isNotNull()
        assertEquals(320.0f, screenRect.left, 0.01f)
        assertEquals(320.0f, screenRect.top, 0.01f)
        assertEquals(1600.0f, screenRect.right, 0.01f)
        assertEquals(399.958f, screenRect.bottom, 0.01f)
    }

    @Test
    fun `documentToScreenRect should handle empty selection bounds`() {
        // Given: 빈 선택 영역 (너비/높이가 0인 RectEMU)
        val rect = RectEMU(
            left = 914400,
            top = 914400,
            right = 914400,  // left와 동일 (너비 0)
            bottom = 914400  // top과 동일 (높이 0)
        )

        // When: 문서 좌표 → 화면 좌표 변환
        val screenRect = calculator.documentToScreenRect(rect)

        // Then: 빈 rect 반환
        assertThat(screenRect).isNotNull()
        assertEquals(0f, screenRect.width, 0.1f)
        assertEquals(0f, screenRect.height, 0.1f)
    }

    @Test
    fun `documentToScreenRect should preserve aspect ratio`() {
        // Given: 정사각형 선택 영역 (1인치 x 1인치)
        // RectEMU(Long) cascade — Int → Long literal (   정합).
        val sideEMU = 914400L  // 1인치
        val rect = RectEMU(
            left = 0L,
            top = 0L,
            right = sideEMU,
            bottom = sideEMU
        )

        // When: 문서 좌표 → 화면 좌표 변환
        val screenRect = calculator.documentToScreenRect(rect)

        // Then: 화면 좌표에서도 정사각형 유지 — dpi=320f, 1인치(914400 EMU) 변환값을 literal 로 못박는다.
        assertThat(screenRect).isNotNull()
        assertEquals(320.0f, screenRect.width, 0.01f)
        assertEquals(320.0f, screenRect.height, 0.01f)
    }

    @Test
    fun `documentToScreenRect should handle large selection bounds`() {
        // Given: 큰 선택 영역 (원점 기준 13⅓in × 17⅓in)
        val rect = RectEMU(
            left = 0,
            top = 0,
            right = 12192000,    // 13⅓인치 (= 12192000 / 914400)
            bottom = 15849600    // 17⅓인치 (= 15849600 / 914400)
        )

        // When: 문서 좌표 → 화면 좌표 변환
        val screenRect = calculator.documentToScreenRect(rect)

        // Then: dpi=320f literal — 원점은 0, 원거리 모서리는 inch × 320 (12800/3, 16640/3).
        //   isAtLeast(0f) 단언만으로는 변환 계수가 바뀌어도 통과하므로(near-vacuous) 기대값
        //   자체를 고정한다.
        assertThat(screenRect).isNotNull()
        assertEquals(0.0f, screenRect.left, 0.01f)
        assertEquals(0.0f, screenRect.top, 0.01f)
        assertEquals(4266.6667f, screenRect.right, 0.01f)
        assertEquals(5546.6667f, screenRect.bottom, 0.01f)
    }

    // 정합: Section / Paragraph mutation API 폐기 — global createSimpleDocument helper
}
