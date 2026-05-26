package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.layout.model.Rectangle2D
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.createMockTextMeasurement
import com.starpiece.docunote.createSimpleDocument
import com.starpiece.docunote.domain.document.model.Document
import io.mockk.every
import io.mockk.mockk
import org.junit.Before
import org.junit.Test

/**
 * PositionCalculator 단위 테스트
 *
 * Stage 1 (P0): NaN/Infinite 검증
 * Stage 2 (P1): 범위 검증
 */
class PositionCalculatorTest : BaseTest() {

    private lateinit var document: Document
    private lateinit var calculator: PositionCalculatorImpl
    private lateinit var viewportState: ViewportState

    @Before
    fun setup() {
        // Given: 기본 문서 및 Calculator 생성 (v2 정합 — createSimpleDocument helper, DOCUNOTE-178 Stage 4)
        document = createSimpleDocument("")
        val textMeasurement = createMockTextMeasurement()
        // DOCUNOTE-178 Iter 4 Stage 13 (G-2 #3 정정) — layoutEngine 명시 + hitTestText null stub.
        //
        // PositionCalculatorImpl ctor 5번째 인자 `layoutEngine: LayoutEngine? = null` 가 default
        // null 인 경우, hitTest Step 6 에서 OutOfBounds 반환 → NoParagraphFound 검증 실패.
        //
        // MockK relaxed nullable 동작 주의: `mockk<LayoutEngine>(relaxed = true)` 만으로는 nullable
        // 반환 (TextHitResult?) 에 대해 빈 인스턴스 (paragraphId.raw="") 가 생성되어 NoRunFound 분기
        // 진입. 본 정정은 `every { ... } returns null` 을 명시하여 의도된 NoParagraphFound 분기 보장.
        //
        // 외 PASS testcase 영역 (NaN/Infinite/EMU 검증) 은 `require()` exception 영역 — LayoutEngine
        // 호출 영역 외 → 회귀 위험 0 (R-iter4-2 완화 path 정합).
        val stubEngine = mockk<LayoutEngine>(relaxed = true)
        every { stubEngine.hitTestText(any(), any(), any()) } returns null

        calculator = PositionCalculatorImpl(
            document = document,
            screenDensity = 2.0f,
            textMeasurement = textMeasurement,
            logger = mockk(relaxed = true),
            layoutEngine = stubEngine
        )
        calculator.setScreenSize(1920f, 1200f)

        // Given: 기본 Viewport 상태
        viewportState = ViewportState(
            viewport = Rectangle2D(0f, 0f, 1920f, 1200f),
            dpi = 320f
        )
    }

    // ========================================================================
    // Stage 1 (P0): hitTest() NaN/Infinite 검증 테스트
    // ========================================================================

    /**
     * DOCUNOTE-178 Iter 4 Stage 13 (G-2 #3 정정) — `relaxed = true` 전환으로 환원.
     *
     * 빈 Document (`createSimpleDocument("")` — paragraph 1 + Run 1(text="")) 에 대해
     * `hitTestText` 가 MockK relaxed default null 반환 → `PositionCalculatorImpl.hitTest`
     * Step 7 (line 292~294) 분기로 `HitTestResult.NoParagraphFound` 반환.
     */
    @Test
    fun `hitTest should accept valid screen coordinates`() {
        // Given: 정상 좌표
        val validCoords = listOf(
            0f to 0f,
            100f to 100f,
            1920f to 1200f,
            960f to 600f
        )

        // When & Then: 예외 없이 실행 (결과는 문서 내용에 따라 다름)
        validCoords.forEach { (x, y) ->
            val result = calculator.hitTest(x, y, viewportState)
            // 빈 문서이므로 NoParagraphFound 예상
            assertThat(result).isInstanceOf(HitTestResult.NoParagraphFound::class.java)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `hitTest should reject NaN screenX`() {
        // Given: NaN X 좌표
        val nanX = Float.NaN
        val validY = 100f

        // When: hitTest 호출
        calculator.hitTest(nanX, validY, viewportState)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `hitTest should reject NaN screenY`() {
        // Given: NaN Y 좌표
        val validX = 100f
        val nanY = Float.NaN

        // When: hitTest 호출
        calculator.hitTest(validX, nanY, viewportState)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `hitTest should reject infinite screenX`() {
        // Given: Infinite X 좌표
        val infiniteX = Float.POSITIVE_INFINITY
        val validY = 100f

        // When: hitTest 호출
        calculator.hitTest(infiniteX, validY, viewportState)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `hitTest should reject infinite screenY`() {
        // Given: Infinite Y 좌표
        val validX = 100f
        val infiniteY = Float.NEGATIVE_INFINITY

        // When: hitTest 호출
        calculator.hitTest(validX, infiniteY, viewportState)

        // Then: IllegalArgumentException 발생
    }

    @Test
    fun `hitTest exception message should include coordinate name and value`() {
        // Given: NaN X 좌표
        val nanX = Float.NaN
        val validY = 100f

        // When: hitTest 호출 및 예외 캡처
        try {
            calculator.hitTest(nanX, validY, viewportState)
            org.junit.Assert.fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            // Then: 예외 메시지에 "screenX", "NaN" 포함
            assertThat(e.message).contains("screenX")
            assertThat(e.message).contains("NaN")
        }
    }

    // ========================================================================
    // Stage 1 (P0): documentToScreenPixel() 음수 EMU 검증 테스트
    // ========================================================================

    @Test
    fun `documentToScreenPixel should accept valid non-negative EMU`() {
        // Given: 정상 EMU 좌표
        // DOCUNOTE-163 Phase 1 Stage 4 (D3 + D5=A) — documentToScreenPixel(Long) 격상 정합.
        val validEMUs = listOf(
            0L to 0L,
            100_000L to 100_000L,
            1_000_000L to 500_000L,
            10_000_000L to 10_000_000L
        )

        // When & Then: 예외 없이 변환 성공
        validEMUs.forEach { (emuX, emuY) ->
            val screen = calculator.documentToScreenPixel(emuX, emuY)
            assertThat(screen.x).isAtLeast(0f)
            assertThat(screen.y).isAtLeast(0f)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `documentToScreenPixel should reject negative emuX`() {
        // Given: 음수 EMU X 좌표
        // DOCUNOTE-163 Phase 1 Stage 4 — Long 격상.
        val negativeEmuX = -100_000L
        val validEmuY = 100_000L

        // When: 변환 시도
        calculator.documentToScreenPixel(negativeEmuX, validEmuY)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `documentToScreenPixel should reject negative emuY`() {
        // Given: 음수 EMU Y 좌표
        val validEmuX = 100_000L
        val negativeEmuY = -100_000L

        // When: 변환 시도
        calculator.documentToScreenPixel(validEmuX, negativeEmuY)

        // Then: IllegalArgumentException 발생
    }

    @Test
    fun `documentToScreenPixel exception message should include coordinate name and value`() {
        // Given: 음수 EMU X 좌표
        val negativeEmuX = -50_000L
        val validEmuY = 100_000L

        // When: 변환 시도 및 예외 캡처
        try {
            calculator.documentToScreenPixel(negativeEmuX, validEmuY)
            org.junit.Assert.fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            // Then: 예외 메시지에 "emuX", 값 포함
            assertThat(e.message).contains("emuX")
            assertThat(e.message).contains("-50000")
        }
    }

    // ========================================================================
    // Stage 2 (P1): documentToScreenPixel() 최대값 검증 테스트
    // ========================================================================

    @Test
    fun `documentToScreenPixel should accept EMU within valid range`() {
        // Given: 유효 범위 내 EMU 값
        // DOCUNOTE-163 Phase 1 Stage 4 (D3 + D5=A) — MAX_EMU_COORDINATE Long 격상 + documentToScreenPixel(Long) 정합.
        val validEMUs: List<Pair<Long, Long>> = listOf(
            0L to 0L,
            1_000_000L to 500_000L,
            10_000_000L to 10_000_000L,
            CoordinateValidator.MAX_EMU_COORDINATE to CoordinateValidator.MAX_EMU_COORDINATE
        )

        // When & Then: 예외 없이 변환 성공
        validEMUs.forEach { (emuX, emuY) ->
            val screen = calculator.documentToScreenPixel(emuX, emuY)
            assertThat(screen.x).isAtLeast(0f)
            assertThat(screen.y).isAtLeast(0f)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `documentToScreenPixel should reject emuX exceeding MAX_EMU_COORDINATE`() {
        // Given: 최대값 초과 EMU X 좌표
        // DOCUNOTE-163 Phase 1 Stage 4 — Long 격상.
        val tooLargeEmuX = CoordinateValidator.MAX_EMU_COORDINATE + 1L
        val validEmuY = 100_000L

        // When: 변환 시도
        calculator.documentToScreenPixel(tooLargeEmuX, validEmuY)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `documentToScreenPixel should reject emuY exceeding MAX_EMU_COORDINATE`() {
        // Given: 최대값 초과 EMU Y 좌표
        val validEmuX = 100_000L
        val tooLargeEmuY = CoordinateValidator.MAX_EMU_COORDINATE + 1L

        // When: 변환 시도
        calculator.documentToScreenPixel(validEmuX, tooLargeEmuY)

        // Then: IllegalArgumentException 발생
    }

    @Test
    fun `documentToScreenPixel should handle boundary value MAX_EMU_COORDINATE`() {
        // Given: 경계값 MAX_EMU_COORDINATE
        // DOCUNOTE-163 Phase 1 Stage 4 — MAX_EMU_COORDINATE(Long) ↔ documentToScreenPixel(Long) 동형 정합.
        val maxEmu = CoordinateValidator.MAX_EMU_COORDINATE

        // When: 변환 실행
        val screen = calculator.documentToScreenPixel(maxEmu, maxEmu)

        // Then: 정상 변환
        assertThat(screen.x).isGreaterThan(0f)
        assertThat(screen.y).isGreaterThan(0f)
    }

    @Test
    fun `documentToScreenPixel exception message should include MAX_EMU_COORDINATE`() {
        // Given: 최대값 초과 EMU X 좌표
        val tooLargeEmuX = CoordinateValidator.MAX_EMU_COORDINATE + 1000L
        val validEmuY = 100_000L

        // When: 변환 시도 및 예외 캡처
        try {
            calculator.documentToScreenPixel(tooLargeEmuX, validEmuY)
            org.junit.Assert.fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            // Then: 예외 메시지에 최대값 포함
            assertThat(e.message).contains("maximum")
            assertThat(e.message).contains("${CoordinateValidator.MAX_EMU_COORDINATE}")
        }
    }
}
