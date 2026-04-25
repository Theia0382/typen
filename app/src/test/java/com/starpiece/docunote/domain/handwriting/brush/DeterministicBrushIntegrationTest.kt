package com.starpiece.docunote.domain.handwriting.brush

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * DeterministicBrush 통합 테스트
 *
 * DeterministicBrush가 실제 Domain 모델(Stroke, StrokePoint, PenType)과
 * 올바르게 통합되는지 검증합니다.
 *
 * 테스트 범위:
 * - PenType x Pressure 조합 테스트 (20+ 조합)
 * - Stroke 통합 테스트 (getBounds, calculateStrokeWidth 일관성)
 * - 다양한 baseWidth 조합 (6 baseWidth x 4 PenType = 24 조합)
 * - 결정론성 강화 테스트 (반복 호출, 다른 인스턴스)
 * - 기존 수식 호환성 테스트 (리그레션 방지)
 * - 성능 테스트 (10,000회 호출)
 */
@RunWith(RobolectricTestRunner::class)
class DeterministicBrushIntegrationTest : BaseTest() {

    // ========================================
    // A. PenType x Pressure 조합 테스트
    // ========================================

    @Test
    fun `PEN calculateWidth returns same value for all pressure values`() {
        val profile = DeterministicBrush.getProfile(PenType.PEN)
        val baseWidth = 2.0f
        val pressures = floatArrayOf(0.0f, 0.25f, 0.5f, 0.75f, 1.0f)

        val results = pressures.map { DeterministicBrush.calculateWidth(profile, baseWidth, it) }

        // PEN은 usePressure=false이므로 모든 pressure에서 동일한 결과
        results.forEach { result ->
            assertThat(result).isWithin(0.001f).of(baseWidth)
        }
    }

    @Test
    fun `PRESSURE_PEN calculateWidth increases monotonically with pressure`() {
        val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
        val baseWidth = 2.0f
        val pressures = floatArrayOf(0.0f, 0.25f, 0.5f, 0.75f, 1.0f)

        val results = pressures.map { DeterministicBrush.calculateWidth(profile, baseWidth, it) }

        // PRESSURE_PEN은 필압에 따라 단조 증가
        for (i in 0 until results.size - 1) {
            assertThat(results[i + 1]).isGreaterThan(results[i])
        }
    }

    @Test
    fun `PRESSURE_PEN width range is bounded by minWidthFactor and maxWidthFactor`() {
        val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
        val baseWidth = 4.0f

        val minWidth = DeterministicBrush.calculateWidth(profile, baseWidth, 0.0f)
        val maxWidth = DeterministicBrush.calculateWidth(profile, baseWidth, 1.0f)

        // min = baseWidth * minWidthFactor * widthMultiplier = 4.0 * 0.5 * 1.0 = 2.0
        assertThat(minWidth).isWithin(0.001f).of(baseWidth * profile.minWidthFactor * profile.widthMultiplier)
        // max = baseWidth * maxWidthFactor * widthMultiplier = 4.0 * 1.5 * 1.0 = 6.0
        assertThat(maxWidth).isWithin(0.001f).of(baseWidth * profile.maxWidthFactor * profile.widthMultiplier)
    }

    @Test
    fun `HIGHLIGHTER calculateWidth returns same value for all pressure values`() {
        val profile = DeterministicBrush.getProfile(PenType.HIGHLIGHTER)
        val baseWidth = 10.0f
        val pressures = floatArrayOf(0.0f, 0.25f, 0.5f, 0.75f, 1.0f)

        val results = pressures.map { DeterministicBrush.calculateWidth(profile, baseWidth, it) }

        // HIGHLIGHTER는 usePressure=false이므로 모든 pressure에서 동일한 결과
        results.forEach { result ->
            assertThat(result).isWithin(0.001f).of(30.0f) // 10.0 * 1.0 * 3.0
        }
    }

    @Test
    fun `ERASER calculateWidth returns same value for all pressure values`() {
        val profile = DeterministicBrush.getProfile(PenType.ERASER)
        val baseWidth = 15.0f
        val pressures = floatArrayOf(0.0f, 0.25f, 0.5f, 0.75f, 1.0f)

        val results = pressures.map { DeterministicBrush.calculateWidth(profile, baseWidth, it) }

        // ERASER는 usePressure=false이므로 모든 pressure에서 동일한 결과
        results.forEach { result ->
            assertThat(result).isWithin(0.001f).of(15.0f)
        }
    }

    @Test
    fun `all PenTypes with pressure 0_5 produce correct results`() {
        val baseWidth = 5.0f
        val pressure = 0.5f

        // PEN: 5.0 * 1.0 * 1.0 = 5.0
        val penResult = DeterministicBrush.calculateWidth(
            DeterministicBrush.getProfile(PenType.PEN), baseWidth, pressure
        )
        assertThat(penResult).isWithin(0.001f).of(5.0f)

        // PRESSURE_PEN: 5.0 * (0.5 + (1.5 - 0.5) * 0.5) * 1.0 = 5.0 * 1.0 = 5.0
        val pressurePenResult = DeterministicBrush.calculateWidth(
            DeterministicBrush.getProfile(PenType.PRESSURE_PEN), baseWidth, pressure
        )
        assertThat(pressurePenResult).isWithin(0.001f).of(5.0f)

        // HIGHLIGHTER: 5.0 * 1.0 * 3.0 = 15.0
        val highlighterResult = DeterministicBrush.calculateWidth(
            DeterministicBrush.getProfile(PenType.HIGHLIGHTER), baseWidth, pressure
        )
        assertThat(highlighterResult).isWithin(0.001f).of(15.0f)

        // ERASER: 5.0 * 1.0 * 1.0 = 5.0
        val eraserResult = DeterministicBrush.calculateWidth(
            DeterministicBrush.getProfile(PenType.ERASER), baseWidth, pressure
        )
        assertThat(eraserResult).isWithin(0.001f).of(5.0f)
    }

    // ========================================
    // B. Stroke 통합 테스트
    // ========================================

    @Test
    fun `calculateStrokeWidth with real Stroke average pressure matches manual calculation`() {
        // Arrange: 실제 Stroke 생성
        val stroke = Stroke(
            penType = PenType.PRESSURE_PEN,
            baseWidth = 3.0f
        )
        stroke.addPoint(StrokePoint(100000, 200000, 0.4f))
        stroke.addPoint(StrokePoint(150000, 250000, 0.6f))
        stroke.addPoint(StrokePoint(200000, 300000, 0.8f))

        val avgPressure = stroke.getAveragePressure()

        // Act
        val profile = DeterministicBrush.getProfile(stroke.penType)
        val strokeWidth = DeterministicBrush.calculateStrokeWidth(
            profile, stroke.baseWidth, avgPressure
        )

        // Assert
        val expectedAvg = (0.4f + 0.6f + 0.8f) / 3f
        val expectedFactor = 0.5f + (1.5f - 0.5f) * expectedAvg
        val expectedWidth = 3.0f * expectedFactor * 1.0f
        assertThat(strokeWidth).isWithin(0.01f).of(expectedWidth)
    }

    @Test
    fun `Stroke getBounds uses DeterministicBrush calculateMaxWidth correctly for PEN`() {
        // Arrange
        val baseWidth = 2.0f
        val stroke = Stroke(penType = PenType.PEN, baseWidth = baseWidth)
        stroke.addPoint(StrokePoint(100000, 200000, 0.5f))
        stroke.addPoint(StrokePoint(300000, 400000, 0.7f))

        // Act
        val bounds = stroke.getBounds()

        // Assert
        val profile = DeterministicBrush.getProfile(PenType.PEN)
        val maxWidth = DeterministicBrush.calculateMaxWidth(profile, baseWidth)
        assertThat(maxWidth).isWithin(0.001f).of(2.0f)

        val marginEMU = CoordinateSystem.pointToEMU(maxWidth / 2f)
        assertThat(bounds.left).isEqualTo(100000 - marginEMU)
        assertThat(bounds.top).isEqualTo(200000 - marginEMU)
        assertThat(bounds.right).isEqualTo(300000 + marginEMU)
        assertThat(bounds.bottom).isEqualTo(400000 + marginEMU)
    }

    @Test
    fun `Stroke getBounds uses DeterministicBrush calculateMaxWidth correctly for PRESSURE_PEN`() {
        // Arrange
        val baseWidth = 4.0f
        val stroke = Stroke(penType = PenType.PRESSURE_PEN, baseWidth = baseWidth)
        stroke.addPoint(StrokePoint(100000, 200000, 0.3f))
        stroke.addPoint(StrokePoint(400000, 500000, 0.9f))

        // Act
        val bounds = stroke.getBounds()

        // Assert
        val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
        val maxWidth = DeterministicBrush.calculateMaxWidth(profile, baseWidth)
        assertThat(maxWidth).isWithin(0.001f).of(6.0f)

        val marginEMU = CoordinateSystem.pointToEMU(maxWidth / 2f)
        assertThat(bounds.left).isEqualTo(100000 - marginEMU)
        assertThat(bounds.top).isEqualTo(200000 - marginEMU)
        assertThat(bounds.right).isEqualTo(400000 + marginEMU)
        assertThat(bounds.bottom).isEqualTo(500000 + marginEMU)
    }

    @Test
    fun `Stroke getBounds uses DeterministicBrush calculateMaxWidth correctly for HIGHLIGHTER`() {
        // Arrange
        val baseWidth = 10.0f
        val stroke = Stroke(penType = PenType.HIGHLIGHTER, baseWidth = baseWidth)
        stroke.addPoint(StrokePoint(100000, 200000, 0.5f))
        stroke.addPoint(StrokePoint(500000, 600000, 0.5f))

        // Act
        val bounds = stroke.getBounds()

        // Assert
        val profile = DeterministicBrush.getProfile(PenType.HIGHLIGHTER)
        val maxWidth = DeterministicBrush.calculateMaxWidth(profile, baseWidth)
        assertThat(maxWidth).isWithin(0.001f).of(30.0f)

        val marginEMU = CoordinateSystem.pointToEMU(maxWidth / 2f)
        assertThat(bounds.left).isEqualTo(100000 - marginEMU)
        assertThat(bounds.top).isEqualTo(200000 - marginEMU)
        assertThat(bounds.right).isEqualTo(500000 + marginEMU)
        assertThat(bounds.bottom).isEqualTo(600000 + marginEMU)
    }

    @Test
    fun `Stroke getBounds uses DeterministicBrush calculateMaxWidth correctly for ERASER`() {
        // Arrange
        val baseWidth = 15.0f
        val stroke = Stroke(penType = PenType.ERASER, baseWidth = baseWidth)
        stroke.addPoint(StrokePoint(100000, 200000, 0.5f))
        stroke.addPoint(StrokePoint(300000, 400000, 0.5f))

        // Act
        val bounds = stroke.getBounds()

        // Assert
        val profile = DeterministicBrush.getProfile(PenType.ERASER)
        val maxWidth = DeterministicBrush.calculateMaxWidth(profile, baseWidth)
        assertThat(maxWidth).isWithin(0.001f).of(15.0f)

        val marginEMU = CoordinateSystem.pointToEMU(maxWidth / 2f)
        assertThat(bounds.left).isEqualTo(100000 - marginEMU)
        assertThat(bounds.top).isEqualTo(200000 - marginEMU)
        assertThat(bounds.right).isEqualTo(300000 + marginEMU)
        assertThat(bounds.bottom).isEqualTo(400000 + marginEMU)
    }

    @Test
    fun `multi-point Stroke average pressure produces correct representative width`() {
        // Arrange: 10개 포인트로 Stroke 생성
        val stroke = Stroke(penType = PenType.PRESSURE_PEN, baseWidth = 2.0f)
        val pressures = listOf(0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.7f, 0.6f, 0.5f, 0.4f)
        pressures.forEachIndexed { i, p ->
            stroke.addPoint(StrokePoint(100000 + i * 10000, 200000, p))
        }

        val avgPressure = stroke.getAveragePressure()
        val expectedAvg = pressures.average().toFloat()
        assertThat(avgPressure).isWithin(0.001f).of(expectedAvg)

        // Act
        val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
        val width = DeterministicBrush.calculateStrokeWidth(profile, stroke.baseWidth, avgPressure)

        // Assert
        val expectedFactor = 0.5f + (1.5f - 0.5f) * expectedAvg
        val expectedWidth = 2.0f * expectedFactor
        assertThat(width).isWithin(0.01f).of(expectedWidth)
    }

    // ========================================
    // C. 다양한 baseWidth 조합
    // ========================================

    @Test
    fun `PEN with various baseWidth values produces exact baseWidth`() {
        val profile = DeterministicBrush.getProfile(PenType.PEN)
        val baseWidths = floatArrayOf(0.5f, 1.0f, 2.0f, 5.0f, 10.0f, 15.0f)

        for (bw in baseWidths) {
            val result = DeterministicBrush.calculateWidth(profile, bw, 0.5f)
            // PEN: effectiveWidth = baseWidth * 1.0 * 1.0 = baseWidth
            assertWithMessage("PEN baseWidth=$bw")
                .that(result).isWithin(0.001f).of(bw)
        }
    }

    @Test
    fun `PRESSURE_PEN with various baseWidth values scales correctly`() {
        val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
        val baseWidths = floatArrayOf(0.5f, 1.0f, 2.0f, 5.0f, 10.0f, 15.0f)

        for (bw in baseWidths) {
            // pressure=0.0 -> widthFactor=0.5
            val minResult = DeterministicBrush.calculateWidth(profile, bw, 0.0f)
            assertWithMessage("PRESSURE_PEN min baseWidth=$bw")
                .that(minResult).isWithin(0.001f).of(bw * 0.5f)

            // pressure=1.0 -> widthFactor=1.5
            val maxResult = DeterministicBrush.calculateWidth(profile, bw, 1.0f)
            assertWithMessage("PRESSURE_PEN max baseWidth=$bw")
                .that(maxResult).isWithin(0.001f).of(bw * 1.5f)
        }
    }

    @Test
    fun `HIGHLIGHTER 3x multiplier applies correctly for all baseWidth values`() {
        val profile = DeterministicBrush.getProfile(PenType.HIGHLIGHTER)
        val baseWidths = floatArrayOf(0.5f, 1.0f, 2.0f, 5.0f, 10.0f, 15.0f)

        for (bw in baseWidths) {
            val result = DeterministicBrush.calculateWidth(profile, bw, 0.5f)
            // HIGHLIGHTER: effectiveWidth = baseWidth * 1.0 * 3.0 = baseWidth * 3.0
            assertWithMessage("HIGHLIGHTER baseWidth=$bw")
                .that(result).isWithin(0.001f).of(bw * 3.0f)
        }
    }

    @Test
    fun `ERASER with various baseWidth values produces exact baseWidth`() {
        val profile = DeterministicBrush.getProfile(PenType.ERASER)
        val baseWidths = floatArrayOf(0.5f, 1.0f, 2.0f, 5.0f, 10.0f, 15.0f)

        for (bw in baseWidths) {
            val result = DeterministicBrush.calculateWidth(profile, bw, 0.5f)
            // ERASER: effectiveWidth = baseWidth * 1.0 * 1.0 = baseWidth
            assertWithMessage("ERASER baseWidth=$bw")
                .that(result).isWithin(0.001f).of(bw)
        }
    }

    @Test
    fun `calculateMaxWidth for all PenTypes with various baseWidths`() {
        val baseWidths = floatArrayOf(0.5f, 1.0f, 2.0f, 5.0f, 10.0f, 15.0f)

        for (bw in baseWidths) {
            // PEN: maxWidth = bw * 1.0 * 1.0 = bw
            val penMax = DeterministicBrush.calculateMaxWidth(
                DeterministicBrush.getProfile(PenType.PEN), bw
            )
            assertWithMessage("PEN maxWidth baseWidth=$bw")
                .that(penMax).isWithin(0.001f).of(bw)

            // PRESSURE_PEN: maxWidth = bw * 1.5 * 1.0 = bw * 1.5
            val pressureMax = DeterministicBrush.calculateMaxWidth(
                DeterministicBrush.getProfile(PenType.PRESSURE_PEN), bw
            )
            assertWithMessage("PRESSURE_PEN maxWidth baseWidth=$bw")
                .that(pressureMax).isWithin(0.001f).of(bw * 1.5f)

            // HIGHLIGHTER: maxWidth = bw * 1.0 * 3.0 = bw * 3.0
            val highlighterMax = DeterministicBrush.calculateMaxWidth(
                DeterministicBrush.getProfile(PenType.HIGHLIGHTER), bw
            )
            assertWithMessage("HIGHLIGHTER maxWidth baseWidth=$bw")
                .that(highlighterMax).isWithin(0.001f).of(bw * 3.0f)

            // ERASER: maxWidth = bw * 1.0 * 1.0 = bw
            val eraserMax = DeterministicBrush.calculateMaxWidth(
                DeterministicBrush.getProfile(PenType.ERASER), bw
            )
            assertWithMessage("ERASER maxWidth baseWidth=$bw")
                .that(eraserMax).isWithin(0.001f).of(bw)
        }
    }

    // ========================================
    // D. 결정론성 강화 테스트
    // ========================================

    @Test
    fun `different Stroke instances with same data produce same width`() {
        // Arrange: 동일한 데이터로 두 개의 Stroke 생성
        val stroke1 = Stroke(
            id = "stroke-a",
            penType = PenType.PRESSURE_PEN,
            baseWidth = 3.0f
        )
        stroke1.addPoint(StrokePoint(100000, 200000, 0.5f))
        stroke1.addPoint(StrokePoint(200000, 300000, 0.7f))

        val stroke2 = Stroke(
            id = "stroke-b",
            penType = PenType.PRESSURE_PEN,
            baseWidth = 3.0f
        )
        stroke2.addPoint(StrokePoint(100000, 200000, 0.5f))
        stroke2.addPoint(StrokePoint(200000, 300000, 0.7f))

        // Act
        val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
        val width1 = DeterministicBrush.calculateStrokeWidth(
            profile, stroke1.baseWidth, stroke1.getAveragePressure()
        )
        val width2 = DeterministicBrush.calculateStrokeWidth(
            profile, stroke2.baseWidth, stroke2.getAveragePressure()
        )

        // Assert
        assertThat(width1).isEqualTo(width2)
    }

    @Test
    fun `calculateWidth called 1000 times produces identical results`() {
        val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
        val baseWidth = 2.7f
        val pressure = 0.63f

        val expected = DeterministicBrush.calculateWidth(profile, baseWidth, pressure)

        repeat(1000) {
            val result = DeterministicBrush.calculateWidth(profile, baseWidth, pressure)
            assertThat(result).isEqualTo(expected)
        }
    }

    @Test
    fun `boundary value combination baseWidth 0 pressure 0 returns 0`() {
        val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
        val result = DeterministicBrush.calculateWidth(profile, 0f, 0f)
        assertThat(result).isEqualTo(0f)
    }

    @Test
    fun `boundary value combination baseWidth 0 pressure 1 returns 0`() {
        val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
        val result = DeterministicBrush.calculateWidth(profile, 0f, 1.0f)
        assertThat(result).isEqualTo(0f)
    }

    @Test
    fun `boundary value combination large baseWidth pressure 0 returns correct minimum`() {
        val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
        val largeBaseWidth = 100.0f
        val result = DeterministicBrush.calculateWidth(profile, largeBaseWidth, 0f)
        // 100.0 * 0.5 * 1.0 = 50.0
        assertThat(result).isWithin(0.001f).of(50.0f)
    }

    @Test
    fun `boundary value combination large baseWidth pressure 1 returns correct maximum`() {
        val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
        val largeBaseWidth = 100.0f
        val result = DeterministicBrush.calculateWidth(profile, largeBaseWidth, 1.0f)
        // 100.0 * 1.5 * 1.0 = 150.0
        assertThat(result).isWithin(0.001f).of(150.0f)
    }

    @Test
    fun `all PenType profiles are cached and return same instance`() {
        for (penType in PenType.values()) {
            val profile1 = DeterministicBrush.getProfile(penType)
            val profile2 = DeterministicBrush.getProfile(penType)
            // data class이므로 equals 비교, 캐시된 동일 인스턴스 반환
            assertThat(profile1).isSameInstanceAs(profile2)
        }
    }

    @Test
    fun `calculateMaxWidth always equals calculateWidth at pressure 1_0 for all PenTypes`() {
        val baseWidths = floatArrayOf(1.0f, 2.0f, 5.0f, 10.0f)

        for (penType in PenType.values()) {
            val profile = DeterministicBrush.getProfile(penType)
            for (bw in baseWidths) {
                val maxWidth = DeterministicBrush.calculateMaxWidth(profile, bw)
                val widthAtFullPressure = DeterministicBrush.calculateWidth(profile, bw, 1.0f)
                assertWithMessage("$penType baseWidth=$bw")
                    .that(maxWidth).isWithin(0.001f).of(widthAtFullPressure)
            }
        }
    }

    // ========================================
    // E. 기존 수식 호환성 테스트 (리그레션 방지)
    // ========================================

    @Test
    fun `PRESSURE_PEN legacy formula compatibility - baseWidth times 0_5 plus pressure`() {
        // 기존 HandwritingRenderer의 PRESSURE_PEN 수식:
        // adjustedWidth = baseWidth * (MIN_PRESSURE_MULTIPLIER + (MAX - MIN) * avgPressure)
        // = baseWidth * (0.5 + 1.0 * avgPressure)
        val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
        val baseWidths = floatArrayOf(1.0f, 2.0f, 3.0f, 5.0f, 10.0f)
        val pressures = floatArrayOf(0.0f, 0.1f, 0.25f, 0.5f, 0.75f, 0.9f, 1.0f)

        for (bw in baseWidths) {
            for (p in pressures) {
                val legacyWidth = bw * (0.5f + (1.5f - 0.5f) * p)
                val newWidth = DeterministicBrush.calculateStrokeWidth(profile, bw, p)
                assertWithMessage("PRESSURE_PEN bw=$bw p=$p")
                    .that(newWidth).isWithin(0.0001f).of(legacyWidth)
            }
        }
    }

    @Test
    fun `HIGHLIGHTER legacy formula compatibility - baseWidth times 3`() {
        // 기존 HandwritingRenderer의 HIGHLIGHTER 수식:
        // highlighterWidth = stroke.baseWidth * 3.0f
        val profile = DeterministicBrush.getProfile(PenType.HIGHLIGHTER)
        val baseWidths = floatArrayOf(1.0f, 2.0f, 5.0f, 10.0f, 15.0f)

        for (bw in baseWidths) {
            val legacyWidth = bw * 3.0f
            val newWidth = DeterministicBrush.calculateWidth(profile, bw, 1.0f)
            assertWithMessage("HIGHLIGHTER bw=$bw")
                .that(newWidth).isWithin(0.001f).of(legacyWidth)
        }
    }

    @Test
    fun `PEN legacy formula compatibility - baseWidth unchanged`() {
        // 기존 HandwritingRenderer의 PEN 수식:
        // strokeWidthPixel = CoordinateSystem.pointToPixel(stroke.baseWidth, dpi)
        // -> effectiveWidth = baseWidth (변환 없음)
        val profile = DeterministicBrush.getProfile(PenType.PEN)
        val baseWidths = floatArrayOf(1.0f, 2.0f, 5.0f, 10.0f)

        for (bw in baseWidths) {
            val newWidth = DeterministicBrush.calculateWidth(profile, bw, 1.0f)
            assertWithMessage("PEN bw=$bw")
                .that(newWidth).isWithin(0.001f).of(bw)
        }
    }

    @Test
    fun `ERASER legacy formula compatibility - baseWidth unchanged`() {
        // 기존 HandwritingRenderer의 ERASER 수식:
        // strokeWidthPixel = CoordinateSystem.pointToPixel(stroke.baseWidth, dpi)
        // -> effectiveWidth = baseWidth (변환 없음)
        val profile = DeterministicBrush.getProfile(PenType.ERASER)
        val baseWidths = floatArrayOf(1.0f, 5.0f, 10.0f, 15.0f)

        for (bw in baseWidths) {
            val newWidth = DeterministicBrush.calculateWidth(profile, bw, 1.0f)
            assertWithMessage("ERASER bw=$bw")
                .that(newWidth).isWithin(0.001f).of(bw)
        }
    }

    @Test
    fun `PRESSURE_PEN getBounds legacy compatibility - maxWidth equals baseWidth times 1_5`() {
        // 기존 Stroke.getBounds()의 PRESSURE_PEN 수식:
        // effectiveWidth = baseWidth * 1.5f (하드코딩)
        val baseWidths = floatArrayOf(1.0f, 2.0f, 5.0f, 10.0f)
        val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)

        for (bw in baseWidths) {
            val legacyMaxWidth = bw * 1.5f
            val newMaxWidth = DeterministicBrush.calculateMaxWidth(profile, bw)
            assertWithMessage("PRESSURE_PEN maxWidth bw=$bw")
                .that(newMaxWidth).isWithin(0.001f).of(legacyMaxWidth)
        }
    }

    @Test
    fun `BrushProfile alpha matches PenType getAlpha for all types`() {
        for (penType in PenType.values()) {
            val profile = DeterministicBrush.getProfile(penType)
            val legacyAlpha = penType.getAlpha()
            assertWithMessage("$penType alpha")
                .that(profile.alpha).isEqualTo(legacyAlpha)
        }
    }

    @Test
    fun `BrushProfile usePressure matches PenType supportsVariableWidth for all types`() {
        for (penType in PenType.values()) {
            val profile = DeterministicBrush.getProfile(penType)
            val legacySupportsVariable = penType.supportsVariableWidth()
            assertWithMessage("$penType usePressure")
                .that(profile.usePressure).isEqualTo(legacySupportsVariable)
        }
    }

    // ========================================
    // F. 성능 테스트
    // ========================================

    @Test
    fun `performance - calculateWidth 10000 calls completes within 10ms`() {
        val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
        val baseWidth = 2.0f
        val pressure = 0.7f

        // Warmup
        repeat(100) {
            DeterministicBrush.calculateWidth(profile, baseWidth, pressure)
        }

        // Measure
        val startTime = System.nanoTime()
        repeat(10_000) {
            DeterministicBrush.calculateWidth(profile, baseWidth, pressure)
        }
        val elapsedMs = (System.nanoTime() - startTime) / 1_000_000.0

        // Assert: 10ms 이내 (CI 환경 고려하여 여유 마진 포함)
        assertThat(elapsedMs).isLessThan(10.0)
    }

    @Test
    fun `performance - getProfile 10000 calls completes within 10ms`() {
        // Warmup
        repeat(100) {
            DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
        }

        // Measure
        val startTime = System.nanoTime()
        repeat(10_000) {
            DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
        }
        val elapsedMs = (System.nanoTime() - startTime) / 1_000_000.0

        // Assert: 10ms 이내 (캐시 히트 확인)
        assertThat(elapsedMs).isLessThan(10.0)
    }

    @Test
    fun `performance - calculateMaxWidth 10000 calls completes within 10ms`() {
        val profile = DeterministicBrush.getProfile(PenType.HIGHLIGHTER)
        val baseWidth = 10.0f

        // Warmup
        repeat(100) {
            DeterministicBrush.calculateMaxWidth(profile, baseWidth)
        }

        // Measure
        val startTime = System.nanoTime()
        repeat(10_000) {
            DeterministicBrush.calculateMaxWidth(profile, baseWidth)
        }
        val elapsedMs = (System.nanoTime() - startTime) / 1_000_000.0

        // Assert: 10ms 이내
        assertThat(elapsedMs).isLessThan(10.0)
    }

    // ========================================
    // G. End-to-End 시나리오
    // ========================================

    @Test
    fun `end-to-end - create Stroke, calculate width, get bounds for each PenType`() {
        data class TestCase(
            val penType: PenType,
            val baseWidth: Float,
            val expectedMaxWidth: Float
        )

        val testCases = listOf(
            TestCase(PenType.PEN, 2.0f, 2.0f),
            TestCase(PenType.PRESSURE_PEN, 2.0f, 3.0f),
            TestCase(PenType.HIGHLIGHTER, 10.0f, 30.0f),
            TestCase(PenType.ERASER, 15.0f, 15.0f)
        )

        for (tc in testCases) {
            // 1. Stroke 생성
            val stroke = Stroke(penType = tc.penType, baseWidth = tc.baseWidth)
            stroke.addPoint(StrokePoint(100000, 200000, 0.5f))
            stroke.addPoint(StrokePoint(300000, 400000, 0.7f))

            // 2. Profile 조회
            val profile = DeterministicBrush.getProfile(tc.penType)

            // 3. calculateMaxWidth 검증
            val maxWidth = DeterministicBrush.calculateMaxWidth(profile, tc.baseWidth)
            assertWithMessage("${tc.penType} maxWidth")
                .that(maxWidth).isWithin(0.001f).of(tc.expectedMaxWidth)

            // 4. getBounds 검증 - margin이 maxWidth/2 기반
            val bounds = stroke.getBounds()
            val marginEMU = CoordinateSystem.pointToEMU(tc.expectedMaxWidth / 2f)
            assertWithMessage("${tc.penType} bounds.left")
                .that(bounds.left).isEqualTo(100000 - marginEMU)
            assertWithMessage("${tc.penType} bounds.right")
                .that(bounds.right).isEqualTo(300000 + marginEMU)

            // 5. calculateStrokeWidth 검증
            val avgPressure = stroke.getAveragePressure()
            val strokeWidth = DeterministicBrush.calculateStrokeWidth(
                profile, tc.baseWidth, avgPressure
            )
            assertWithMessage("${tc.penType} strokeWidth")
                .that(strokeWidth).isGreaterThan(0f)
        }
    }

    @Test
    fun `end-to-end - PRESSURE_PEN width progression across pressure range`() {
        // Stroke에 점진적으로 증가하는 필압 포인트 추가
        val stroke = Stroke(penType = PenType.PRESSURE_PEN, baseWidth = 2.0f)
        val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)

        // 0.0부터 1.0까지 0.1 간격으로 포인트 추가
        val pressureSteps = (0..10).map { it * 0.1f }
        pressureSteps.forEachIndexed { i, p ->
            stroke.addPoint(StrokePoint(100000 + i * 10000, 200000, p))
        }

        // 각 pressure에 대한 width가 단조 증가하는지 확인
        var previousWidth = 0f
        for (pressure in pressureSteps) {
            val width = DeterministicBrush.calculateWidth(profile, 2.0f, pressure)
            assertThat(width).isAtLeast(previousWidth)
            previousWidth = width
        }

        // Stroke 전체의 대표 width 확인
        val avgPressure = stroke.getAveragePressure()
        val strokeWidth = DeterministicBrush.calculateStrokeWidth(profile, 2.0f, avgPressure)
        // 평균 필압 = 0.5, widthFactor = 0.5 + 1.0 * 0.5 = 1.0, width = 2.0 * 1.0 = 2.0
        assertThat(strokeWidth).isWithin(0.01f).of(2.0f)
    }

    @Test
    fun `end-to-end - empty Stroke getBounds returns empty rect`() {
        for (penType in PenType.values()) {
            val stroke = Stroke(penType = penType, baseWidth = 5.0f)
            val bounds = stroke.getBounds()
            assertWithMessage("${penType} empty stroke bounds")
                .that(bounds.isEmpty()).isTrue()
        }
    }
}
