package com.starpiece.docunote.domain.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.HitTestResult
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.ViewportState
import com.starpiece.docunote.domain.layout.model.DocumentCoordinate
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.domain.layout.model.Point2D
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.Rectangle2D
import com.starpiece.docunote.domain.layout.model.ScreenCoordinate
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * CursorManager 단위 테스트
 *
 * DOCUNOTE-146 Stage 3 — `getCursorRect` 단위 혼용 버그 fix 회귀 차단 검증.
 *
 * # 검증 항목
 *
 * 1. [CursorManager.getCursorRect] 가 [PositionCalculator.getDPI] 인터페이스를
 *    호출하여 EMU → pixel 변환의 dpi 인자로 정상 dpi 값을 사용함을 검증
 * 2. cursor height = `paragraphBounds.height × dpi / 914_400` 정확값 검증
 *    (이전 버그에서는 `screenDensity` (1.0~4.0) 값이 dpi 자리에 사용되어
 *    `requireValidDPI(MIN_DPI=72)` 검증 실패가 가능했음)
 * 3. 다양한 DPI (mdpi=160, xhdpi=320, xxhdpi=480) 에서 height 계산 정확성
 * 4. cursor 너비 = [CursorManager.CURSOR_WIDTH_PX] (companion const, 2f)
 * 5. screenCoord.{x,y} 가 `documentToScreenPixel` 결과와 정합
 * 6. 커서 위치 미설정 시 `null` 반환
 *
 * # 단위 명세
 *
 * - `paragraphBounds.{left, top, height}` — EMU
 * - `dpi` — DPI (72~800, dots per inch)
 * - `Rectangle2D.{left, top, right, bottom}`, `CURSOR_WIDTH_PX` — pixel
 *
 * # Stage 3 fix 회귀 차단
 *
 * Stage 3 이전 버그:
 * - `screenDensity` (1.0~4.0 dimensionless) 를 `emuToPixel` 의 `dpi` 인자로 직접 사용
 * - `else { 320f }` magic fallback (xhdpi 의 densityDpi 값으로 단위 일치는 우연)
 *
 * Stage 3 fix:
 * - `(positionCalculator as? PositionCalculatorImpl)?.screenDensity` cast 제거
 * - [PositionCalculator.getDPI] 인터페이스 직접 호출 (DIP 충실)
 * - 320f magic fallback 제거 (default impl 이 SSoT 기반 fallback 보장)
 *
 * 본 테스트는 fix 후 동작을 강제하여 단위 혼용 패턴 재발을 차단합니다.
 *
 * @see CursorManager.getCursorRect
 * @see PositionCalculator.getDPI
 * @see CoordinateSystem.emuToPixel
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CursorManagerTest : BaseTest() {

    private lateinit var cursorManager: CursorManager
    private lateinit var positionCalculator: PositionCalculator
    private lateinit var layoutEngine: LayoutEngine
    private lateinit var section: Section
    private lateinit var paragraph: Paragraph

    @Before
    fun setUp() {
        // CursorManager 의 startBlinking() / restartBlinking() 은 Dispatchers.Main 을
        // 사용 (CoroutineScope(Dispatchers.Main).launch). JVM unit test 환경에는
        // Main dispatcher 가 없으므로 TestDispatcher 로 교체 후 테스트 실행.
        Dispatchers.setMain(UnconfinedTestDispatcher())

        cursorManager = CursorManager()
        positionCalculator = mockk(relaxed = true)
        layoutEngine = mockk(relaxed = true)
        section = mockk(relaxed = true)
        paragraph = mockk(relaxed = true)
        every { paragraph.getTextLength() } returns 0
    }

    @After
    fun tearDownDispatcher() {
        // 깜빡임 Job 정리 (Test 간 leak 방지)
        cursorManager.release()
        Dispatchers.resetMain()
    }

    // ========================================================================
    // Test 1: 커서 위치 미설정 시 null 반환
    // ========================================================================

    @Test
    fun `getCursorRect should return null when cursorPosition is not set`() {
        // Given: cursorManager 에 위치 미설정

        // When
        val rect = cursorManager.getCursorRect(positionCalculator, layoutEngine)

        // Then
        assertThat(rect).isNull()
    }

    // ========================================================================
    // Test 2-4: getDPI() 인터페이스 호출 + EMU → pixel 변환 정확성 (Stage 3 fix 핵심)
    // ========================================================================

    @Test
    fun `getCursorRect should use getDPI() interface for emuToPixel conversion at mdpi (160)`() {
        // Given: mdpi (density=1.0, dpi=160)
        val dpi = 160f
        val paragraphHeightEMU = 285_750 // 100 px @ 320 dpi == 50 px @ 160 dpi
        setUpCursorAt(
            paragraphLeftEMU = 0,
            paragraphTopEMU = 0,
            paragraphHeightEMU = paragraphHeightEMU,
            screenCoord = ScreenCoordinate(0f, 0f),
            dpi = dpi
        )

        // When
        val rect = cursorManager.getCursorRect(positionCalculator, layoutEngine)

        // Then: cursorHeight = emuToPixel(285_750, 160f) = 285_750 * 160 / 914_400 = 50.0 px
        val expectedHeight = CoordinateSystem.emuToPixel(paragraphHeightEMU, dpi)
        assertThat(rect).isNotNull()
        assertThat(rect!!.bottom - rect.top).isWithin(0.001f).of(expectedHeight)
        assertThat(rect.bottom - rect.top).isEqualTo(50.0f)
    }

    @Test
    fun `getCursorRect should use getDPI() interface for emuToPixel conversion at xhdpi (320)`() {
        // Given: xhdpi (density=2.0, dpi=320)
        val dpi = 320f
        val paragraphHeightEMU = 285_750 // 100 px @ 320 dpi
        setUpCursorAt(
            paragraphLeftEMU = 0,
            paragraphTopEMU = 0,
            paragraphHeightEMU = paragraphHeightEMU,
            screenCoord = ScreenCoordinate(0f, 0f),
            dpi = dpi
        )

        // When
        val rect = cursorManager.getCursorRect(positionCalculator, layoutEngine)

        // Then: cursorHeight = emuToPixel(285_750, 320f) = 100.0 px
        val expectedHeight = CoordinateSystem.emuToPixel(paragraphHeightEMU, dpi)
        assertThat(rect).isNotNull()
        assertThat(rect!!.bottom - rect.top).isWithin(0.001f).of(expectedHeight)
        assertThat(rect.bottom - rect.top).isEqualTo(100.0f)
    }

    @Test
    fun `getCursorRect should use getDPI() interface for emuToPixel conversion at xxhdpi (480)`() {
        // Given: xxhdpi (density=3.0, dpi=480)
        val dpi = 480f
        val paragraphHeightEMU = 285_750
        setUpCursorAt(
            paragraphLeftEMU = 0,
            paragraphTopEMU = 0,
            paragraphHeightEMU = paragraphHeightEMU,
            screenCoord = ScreenCoordinate(0f, 0f),
            dpi = dpi
        )

        // When
        val rect = cursorManager.getCursorRect(positionCalculator, layoutEngine)

        // Then: cursorHeight = emuToPixel(285_750, 480f) = 150.0 px
        val expectedHeight = CoordinateSystem.emuToPixel(paragraphHeightEMU, dpi)
        assertThat(rect).isNotNull()
        assertThat(rect!!.bottom - rect.top).isWithin(0.001f).of(expectedHeight)
        assertThat(rect.bottom - rect.top).isEqualTo(150.0f)
    }

    // ========================================================================
    // Test 5: cursor 너비 = CURSOR_WIDTH_PX (companion const)
    // ========================================================================

    @Test
    fun `getCursorRect should use CURSOR_WIDTH_PX const for cursor width`() {
        // Given
        val screenX = 42.0f
        val screenY = 24.0f
        setUpCursorAt(
            paragraphLeftEMU = 100_000,
            paragraphTopEMU = 200_000,
            paragraphHeightEMU = 285_750,
            screenCoord = ScreenCoordinate(screenX, screenY),
            dpi = 160f
        )

        // When
        val rect = cursorManager.getCursorRect(positionCalculator, layoutEngine)

        // Then: cursor 너비 == CURSOR_WIDTH_PX (2f)
        assertThat(rect).isNotNull()
        assertThat(rect!!.right - rect.left).isEqualTo(CursorManager.CURSOR_WIDTH_PX)
        assertThat(CursorManager.CURSOR_WIDTH_PX).isEqualTo(2f) // SSoT 회귀 차단
    }

    // ========================================================================
    // Test 6: documentToScreenPixel 정합 — 좌표 패스스루
    // ========================================================================

    @Test
    fun `getCursorRect should use documentToScreenPixel result for left top`() {
        // Given: 임의 화면 좌표
        val screenX = 123.45f
        val screenY = 67.89f
        setUpCursorAt(
            paragraphLeftEMU = 100_000,
            paragraphTopEMU = 200_000,
            paragraphHeightEMU = 285_750,
            screenCoord = ScreenCoordinate(screenX, screenY),
            dpi = 160f
        )

        // When
        val rect = cursorManager.getCursorRect(positionCalculator, layoutEngine)

        // Then: rect.left/top == documentToScreenPixel 결과
        assertThat(rect).isNotNull()
        assertThat(rect!!.left).isEqualTo(screenX)
        assertThat(rect.top).isEqualTo(screenY)
        assertThat(rect.right).isEqualTo(screenX + CursorManager.CURSOR_WIDTH_PX)
    }

    // ========================================================================
    // Test 7: getDPI() default impl fallback (mock 이 override 안 한 경우)
    //
    // Stage 3 의 320f magic fallback 제거 검증:
    // PositionCalculator default impl (= CoordinateSystem.DEFAULT_DPI = 160f) 가
    // mock 의 fallback 으로 자동 동작함을 검증.
    // ========================================================================

    @Test
    fun `getCursorRect should fallback to PositionCalculator default impl getDPI when not overridden`() {
        // Given: PositionCalculator default impl 만 사용 (getDPI override X)
        // (relaxed mockk 는 Kotlin interface default impl 을 자동 호출하지 않으므로
        // 실제 default impl 동작 검증을 위해 fake class 로 PositionCalculator 구현)
        val defaultImplCalculator = DefaultDpiFakePositionCalculator()

        val paragraphHeightEMU = 285_750
        every { layoutEngine.getParagraphBounds(paragraph) } returns
            RectEMU(left = 0, top = 0, right = 100_000, bottom = paragraphHeightEMU)

        cursorManager.updatePosition(
            CursorPosition(section = section, paragraph = paragraph, offset = 0)
        )

        // When
        val rect = cursorManager.getCursorRect(defaultImplCalculator, layoutEngine)

        // Then: default impl 의 dpi (160f) 로 cursorHeight 계산
        val expectedHeight = CoordinateSystem.emuToPixel(paragraphHeightEMU, CoordinateSystem.DEFAULT_DPI)
        assertThat(rect).isNotNull()
        assertThat(rect!!.bottom - rect.top).isWithin(0.001f).of(expectedHeight)
        assertThat(CoordinateSystem.DEFAULT_DPI).isEqualTo(160f) // SSoT 회귀 차단
    }

    /**
     * PositionCalculator default impl `getDPI()` 검증용 fake.
     *
     * `getDPI()` 를 override 하지 않으므로 인터페이스의 default impl
     * (`= CoordinateSystem.DEFAULT_DPI`, 160f) 이 자동 사용됨을 검증.
     * 본 fake 는 [getCursorRect] 에서 사용하는 `documentToScreenPixel` 만 의미 있게 구현하며,
     * 나머지 abstract 메서드는 사용되지 않으므로 [UnsupportedOperationException] 으로 fail-fast.
     */
    private class DefaultDpiFakePositionCalculator : PositionCalculator {
        // documentToScreenPixel — getCursorRect 가 호출, EMU 를 그대로 픽셀로 매핑 (test simplicity)
        override fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate =
            ScreenCoordinate(emuX.toFloat(), emuY.toFloat())

        // 이하 abstract 메서드는 본 테스트에서 호출되지 않음 — fail-fast
        override fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate =
            throw UnsupportedOperationException("not used in this test")

        override fun hitTest(
            screenX: Float,
            screenY: Float,
            viewportState: ViewportState,
            isContentCoordinate: Boolean
        ): HitTestResult = throw UnsupportedOperationException("not used in this test")

        override fun getParagraphScreenPosition(
            paragraphBounds: RectEMU,
            viewportState: ViewportState
        ): Point2D = throw UnsupportedOperationException("not used in this test")

        override fun documentToScreenRect(rect: RectEMU): Rectangle2D =
            throw UnsupportedOperationException("not used in this test")

        override fun calculateRect(position: DocumentPosition): Rectangle2D =
            throw UnsupportedOperationException("not used in this test")

        override fun calculateCursorRect(position: DocumentPosition): Rectangle2D =
            throw UnsupportedOperationException("not used in this test")

        // getDPI() 는 default impl (= CoordinateSystem.DEFAULT_DPI = 160f) 사용
    }

    // ========================================================================
    // Test 8: dpi 가 invalid 한 경우 (단위 혼용 회귀 차단)
    //
    // 만약 미래에 누군가 다시 screenDensity (1.0~4.0) 를 dpi 자리에 사용하면
    // CoordinateSystem.emuToPixel 내부 requireValidDPI(MIN_DPI=72) 가 실패함을 검증.
    // 본 테스트는 직접적으로 단위 혼용 패턴 재발을 차단.
    // ========================================================================

    @Test(expected = IllegalArgumentException::class)
    fun `emuToPixel with screenDensity (10) value as dpi should fail requireValidDPI`() {
        // Given: 단위 혼용 (density 1.0 을 dpi 자리에 사용 — 이전 버그 패턴)
        // When + Then: requireValidDPI(MIN_DPI=72) 실패
        CoordinateSystem.emuToPixel(285_750, 1.0f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `emuToPixel with screenDensity (40) value as dpi should fail requireValidDPI`() {
        // Given: 단위 혼용 (density 4.0 을 dpi 자리에 사용 — 이전 버그 패턴)
        // When + Then: requireValidDPI(MIN_DPI=72) 실패
        CoordinateSystem.emuToPixel(285_750, 4.0f)
    }

    // ========================================================================
    // Test 9: Stage 3 변경 전/후 동등성 검증 — 동등 dpi 케이스
    //
    // Stage 3 이전: positionCalculator !is PositionCalculatorImpl 분기에서
    // `else { 320f }` 가 dpi 자리에 사용되어 우연히 정상 동작 (xhdpi 와 동일).
    // 이 동작을 fix 후 코드가 동등하게 재현하는지 검증.
    // ========================================================================

    @Test
    fun `getCursorRect at xhdpi should produce identical result before and after Stage 3 fix`() {
        // Given: dpi=320 (xhdpi). Stage 3 이전의 fallback `320f` 와 동일 값
        val dpi = 320f
        val paragraphHeightEMU = 571_500 // 임의 EMU
        setUpCursorAt(
            paragraphLeftEMU = 0,
            paragraphTopEMU = 0,
            paragraphHeightEMU = paragraphHeightEMU,
            screenCoord = ScreenCoordinate(0f, 0f),
            dpi = dpi
        )

        // When
        val rect = cursorManager.getCursorRect(positionCalculator, layoutEngine)

        // Then: 변경 전 (320f fallback) 식과 변경 후 (getDPI() == 320f) 식이 동일
        // height = 571_500 * 320 / 914_400 = 200.0 px
        assertThat(rect).isNotNull()
        assertThat(rect!!.bottom - rect.top).isEqualTo(200.0f)
    }

    // ========================================================================
    // Helper: cursor 위치를 mock 으로 설정
    // ========================================================================

    private fun setUpCursorAt(
        paragraphLeftEMU: Int,
        paragraphTopEMU: Int,
        paragraphHeightEMU: Int,
        screenCoord: ScreenCoordinate,
        dpi: Float
    ) {
        every { layoutEngine.getParagraphBounds(paragraph) } returns RectEMU(
            left = paragraphLeftEMU,
            top = paragraphTopEMU,
            right = paragraphLeftEMU + 100_000, // 임의 right
            bottom = paragraphTopEMU + paragraphHeightEMU
        )
        every {
            positionCalculator.documentToScreenPixel(paragraphLeftEMU, paragraphTopEMU)
        } returns screenCoord
        every { positionCalculator.getDPI() } returns dpi

        cursorManager.updatePosition(
            CursorPosition(section = section, paragraph = paragraph, offset = 0)
        )
    }
}
