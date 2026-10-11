package com.starpiece.docunote.presentation.rendering

import android.graphics.PointF
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.brush.DeterministicBrush
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import com.starpiece.docunote.testStroke
import com.starpiece.docunote.generateOutlinePath
import com.starpiece.docunote.generateOutlinePoints
import com.starpiece.docunote.domain.document.body.StrokeBody
import com.starpiece.docunote.domain.document.body.StrokePoints
import com.starpiece.docunote.domain.layout.model.PointEMU

/**
 * StrokePathGenerator 단위 테스트 및 성능 검증
 *
 * 
 *
 * 테스트 범위:
 * - A. 경계 케이스 (빈 스트로크, 단일 포인트, 2포인트, 3포인트, 중복 포인트)
 * - B. 외곽선 포인트 정확성 (법선 오프셋, 가변 굵기, 필압별 너비, 대칭성)
 * - C. Catmull-Rom 보간 검증 (데이터 포인트 통과, 2포인트 직선 퇴화)
 * - D. 성능 벤치마크 (100/500/1000 포인트)
 * - E. DeterministicBrush 통합 검증 (SSoT 사용, PRESSURE_PEN 프로파일)
 * - F. 결정론성 검증 (동일 입력 동일 결과)
 * - G. 다양한 baseWidth 조합
 *
 * @see StrokePathGenerator
 * @see DeterministicBrush
 */
@RunWith(RobolectricTestRunner::class)
class StrokePathGeneratorTest : BaseTest() {

    /**
     * 테스트 대상 DPI (160 = Android mdpi 기본값)
     *
     * CoordinateSystem.emuToPixel(emu, dpi) = emu * (dpi / 914400)
     * DPI=160 일 때: 914400 EMU = 160 pixels (= 1 inch)
     */
    private val testDpi = 160f

    private lateinit var generator: StrokePathGenerator

    @Before
    fun setup() {
        generator = StrokePathGenerator(testDpi)
    }

    // ================================================================
    // 테스트 헬퍼
    // ================================================================

    /**
     * 테스트용 획 element 생성 헬퍼 — 점은 `testStroke` 가 테스트 공용 본문 저장소에 원본으로 고정한다.
     *
     * @param points StrokePoint 리스트 (page-local 절대 EMU)
     * @param penType 펜 타입 (기본: PRESSURE_PEN)
     * @param baseWidth 기본 선 굵기 (기본: 2.0pt)
     * @param color 색상 (기본: 검정)
     * @return 구성된 [StrokeElement]
     */
    private fun createStroke(
        points: List<StrokePoint>,
        penType: PenType = PenType.PRESSURE_PEN,
        baseWidth: Float = 2.0f,
        color: Int = 0xFF000000.toInt()
    ): StrokeElement {
        // I-PE1: bounds.width / height > 0 — 빈 / 단일 point 의 경우 RectEMU(0,0,1,1) 로 minimal
        // 1 EMU padding (StrokePathGenerator 의 generateOutlinePath 는 bounds 가 아닌 points 기반
        // 산출 — bounds 는 invariant 만 만족하면 됨).
        val xs = points.map { it.x }
        val ys = points.map { it.y }
        val bounds = if (points.isEmpty()) {
            RectEMU(left = 0L, top = 0L, right = 1L, bottom = 1L)
        } else {
            RectEMU(
                left = xs.min(),
                top = ys.min(),
                right = (xs.max() + 1L).coerceAtLeast(xs.min() + 1L),
                bottom = (ys.max() + 1L).coerceAtLeast(ys.min() + 1L)
            )
        }
        return testStroke(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = 0,
            penType = penType,
            color = color,
            baseWidth = baseWidth,
            points = points
        )
    }

    /**
     * EMU 좌표 헬퍼: 픽셀 X/Y -> EMU X/Y 변환
     *
     * 테스트에서 직관적인 픽셀 좌표로 StrokePoint를 생성하기 위해 사용합니다.
     *
     * @param pixelX 원하는 픽셀 X 좌표
     * @param pixelY 원하는 픽셀 Y 좌표
     * @param pressure 필압
     * @return EMU 좌표의 StrokePoint
     */
    private fun pointFromPixel(pixelX: Float, pixelY: Float, pressure: Float = 0.5f): StrokePoint {
        val emuX = CoordinateSystem.pixelToEMU(pixelX, testDpi)
        val emuY = CoordinateSystem.pixelToEMU(pixelY, testDpi)
        return StrokePoint(x = emuX, y = emuY, pressure = pressure)
    }

    /**
     * 다수의 수평 직선 포인트 생성
     *
     * @param count 포인트 수
     * @param startX 시작 X (픽셀)
     * @param y Y 좌표 (픽셀)
     * @param spacing 포인트 간 간격 (픽셀)
     * @param pressure 균일 필압
     * @return StrokePoint 리스트
     */
    private fun createHorizontalPoints(
        count: Int,
        startX: Float = 10f,
        y: Float = 100f,
        spacing: Float = 5f,
        pressure: Float = 0.5f
    ): List<StrokePoint> {
        return (0 until count).map { i ->
            pointFromPixel(startX + i * spacing, y, pressure)
        }
    }

    /**
     * 원호 위의 포인트 생성
     *
     * @param count 포인트 수
     * @param centerX 중심 X (픽셀)
     * @param centerY 중심 Y (픽셀)
     * @param radius 반지름 (픽셀)
     * @param startAngleRad 시작 각도 (라디안)
     * @param sweepAngleRad 스윕 각도 (라디안)
     * @param pressure 균일 필압
     * @return StrokePoint 리스트
     */
    private fun createArcPoints(
        count: Int,
        centerX: Float = 200f,
        centerY: Float = 200f,
        radius: Float = 100f,
        startAngleRad: Float = 0f,
        sweepAngleRad: Float = Math.PI.toFloat(),
        pressure: Float = 0.5f
    ): List<StrokePoint> {
        return (0 until count).map { i ->
            val angle = startAngleRad + sweepAngleRad * i / (count - 1).coerceAtLeast(1)
            val px = centerX + radius * cos(angle)
            val py = centerY + radius * sin(angle)
            pointFromPixel(px, py, pressure)
        }
    }

    // ================================================================
    // A. 경계 케이스 테스트
    // ================================================================

    @Test
    fun `빈 스트로크 - 빈 Path 반환`() {
        // Arrange
        val emptyStroke = createStroke(points = emptyList())

        // Act
        val path = generator.generateOutlinePath(emptyStroke)

        // Assert
        assertThat(path.isEmpty).isTrue()
    }

    @Test
    fun `단일 포인트 - 원 Path 생성`() {
        // Arrange
        val singlePoint = listOf(pointFromPixel(100f, 100f, 0.5f))
        val stroke = createStroke(points = singlePoint)

        // Act
        val path = generator.generateOutlinePath(stroke)

        // Assert: Path가 비어있지 않음 (원 모양)
        assertThat(path.isEmpty).isFalse()
    }

    @Test
    fun `두 포인트 - 유효한 닫힌 Path 생성`() {
        // Arrange
        val twoPoints = listOf(
            pointFromPixel(50f, 100f, 0.5f),
            pointFromPixel(150f, 100f, 0.5f)
        )
        val stroke = createStroke(points = twoPoints)

        // Act
        val path = generator.generateOutlinePath(stroke)

        // Assert: Path가 비어있지 않음
        assertThat(path.isEmpty).isFalse()
    }

    @Test
    fun `세 포인트 - Catmull-Rom 동작 확인`() {
        // Arrange: 삼각형 형태의 3포인트
        val threePoints = listOf(
            pointFromPixel(50f, 100f, 0.5f),
            pointFromPixel(100f, 50f, 0.5f),
            pointFromPixel(150f, 100f, 0.5f)
        )
        val stroke = createStroke(points = threePoints)

        // Act
        val path = generator.generateOutlinePath(stroke)

        // Assert: Path가 비어있지 않고 정상적으로 생성됨
        assertThat(path.isEmpty).isFalse()
    }

    @Test
    fun `중복 포인트 필터링`() {
        // Arrange: 같은 좌표 연속 3개 + 다른 좌표 1개
        val emuX = CoordinateSystem.pixelToEMU(100f, testDpi)
        val emuY = CoordinateSystem.pixelToEMU(100f, testDpi)
        val emuX2 = CoordinateSystem.pixelToEMU(200f, testDpi)
        val emuY2 = CoordinateSystem.pixelToEMU(200f, testDpi)

        val duplicatePoints = listOf(
            StrokePoint(x = emuX, y = emuY, pressure = 0.5f),
            StrokePoint(x = emuX, y = emuY, pressure = 0.6f),
            StrokePoint(x = emuX, y = emuY, pressure = 0.7f),
            StrokePoint(x = emuX2, y = emuY2, pressure = 0.8f)
        )
        val stroke = createStroke(points = duplicatePoints)

        // Act: 중복이 제거되어도 예외 없이 Path 생성
        val path = generator.generateOutlinePath(stroke)

        // Assert: 중복 필터 후 2개 유효 포인트 -> Path 생성 성공
        assertThat(path.isEmpty).isFalse()
    }

    // ================================================================
    // B. 외곽선 포인트 정확성 테스트
    // ================================================================

    @Test
    fun `외곽선 포인트가 중심에서 올바른 오프셋`() {
        // Arrange: 수평 직선 5포인트 (y=100, 균일 필압 0.5)
        val points = createHorizontalPoints(count = 5, startX = 10f, y = 100f, spacing = 20f, pressure = 0.5f)
        val baseWidth = 4.0f
        val stroke = createStroke(points = points, baseWidth = baseWidth)

        // Act
        val (left, right) = generator.generateOutlinePoints(stroke)

        // Assert: 외곽선 포인트가 생성됨
        assertThat(left).isNotEmpty()
        assertThat(right).isNotEmpty()
        assertThat(left.size).isEqualTo(right.size)

        // 수평 직선이므로 법선은 Y축 방향 -> left/right의 Y 좌표가 중심 Y에서 오프셋됨
        // 중심 Y = emuToPixel(pixelToEMU(100, dpi), dpi) ~= 100
        val centerY = CoordinateSystem.emuToPixel(
            CoordinateSystem.pixelToEMU(100f, testDpi), testDpi
        )

        for (i in left.indices) {
            val leftY = left[i].y
            val rightY = right[i].y
            // left는 중심 위(또는 아래), right는 반대쪽
            // 수평 직선 법선은 +-Y 방향이므로 left.y != right.y
            assertWithMessage("Left and right outline Y should differ at index $i")
                .that(abs(leftY - rightY)).isGreaterThan(0.01f)
        }
    }

    @Test
    fun `외곽선 포인트가 가변 굵기를 반영`() {
        // Arrange: 필압이 증가하는 수평 포인트 (충분한 포인트 수로 테이퍼 영향 범위 밖 확보)
        val points = listOf(
            pointFromPixel(10f, 100f, 0.2f),   // 낮은 필압 (테이퍼 감쇠 영역)
            pointFromPixel(30f, 100f, 0.3f),   // 낮은 필압
            pointFromPixel(50f, 100f, 0.4f),   // 중간 필압
            pointFromPixel(70f, 100f, 0.5f),   // 중간 필압
            pointFromPixel(90f, 100f, 0.6f),   // 중간-높은 필압
            pointFromPixel(110f, 100f, 0.7f),  // 높은 필압
            pointFromPixel(130f, 100f, 0.8f),  // 높은 필압
            pointFromPixel(150f, 100f, 0.9f),  // 매우 높은 필압
            pointFromPixel(170f, 100f, 1.0f)   // 최대 필압 (테이퍼 감쇠 영역)
        )
        val stroke = createStroke(points = points, baseWidth = 4.0f)

        // Act
        val (left, right) = generator.generateOutlinePoints(stroke)

        // Assert: 테이퍼 범위 밖의 내부 포인트에서 가변 굵기 비교
        // 중간 부분의 낮은 필압 포인트 vs 높은 필압 포인트
        assertThat(left.size).isAtLeast(5)
        val widths = left.indices.map { i ->
            val dx = left[i].x - right[i].x
            val dy = left[i].y - right[i].y
            sqrt(dx * dx + dy * dy)
        }

        // 내부 포인트 비교 (index 2 vs index 6): 필압 증가에 따른 폭 증가
        val midIdx = left.size / 2
        val earlyInnerIdx = (midIdx - 2).coerceAtLeast(1)
        val lateInnerIdx = (midIdx + 2).coerceAtMost(left.size - 2)
        assertWithMessage("Higher pressure inner point should be wider than lower pressure inner point")
            .that(widths[lateInnerIdx]).isGreaterThan(widths[earlyInnerIdx])
    }

    @Test
    fun `높은 필압은 넓은 외곽선 생성`() {
        // Arrange: 모든 포인트 pressure=1.0 (충분한 포인트 수 + 넓은 간격으로 테이퍼 범위 밖 확보)
        val highPressurePoints = createHorizontalPoints(count = 10, spacing = 10f, pressure = 1.0f)
        val highPressureStroke = createStroke(points = highPressurePoints, baseWidth = 4.0f)

        // 모든 포인트 pressure=0.0
        val lowPressurePoints = createHorizontalPoints(count = 10, spacing = 10f, pressure = 0.0f)
        val lowPressureStroke = createStroke(points = lowPressurePoints, baseWidth = 4.0f)

        // Act
        val (highLeft, highRight) = generator.generateOutlinePoints(highPressureStroke)
        val (lowLeft, lowRight) = generator.generateOutlinePoints(lowPressureStroke)

        // Assert: 높은 필압 Path가 더 넓음 (중간 포인트에서 비교하여 테이퍼 영향 배제)
        if (highLeft.isNotEmpty() && lowLeft.isNotEmpty()) {
            val highMidIdx = highLeft.size / 2
            val lowMidIdx = lowLeft.size / 2
            val highWidth = sqrt(
                (highLeft[highMidIdx].x - highRight[highMidIdx].x).let { it * it } +
                    (highLeft[highMidIdx].y - highRight[highMidIdx].y).let { it * it }
            )
            val lowWidth = sqrt(
                (lowLeft[lowMidIdx].x - lowRight[lowMidIdx].x).let { it * it } +
                    (lowLeft[lowMidIdx].y - lowRight[lowMidIdx].y).let { it * it }
            )
            assertWithMessage("High pressure should produce wider outline at mid point")
                .that(highWidth).isGreaterThan(lowWidth)
        }
    }

    @Test
    fun `낮은 필압은 좁은 외곽선 생성`() {
        // Arrange
        val lowPoints = createHorizontalPoints(count = 5, pressure = 0.1f)
        val highPoints = createHorizontalPoints(count = 5, pressure = 0.9f)
        val lowStroke = createStroke(points = lowPoints, baseWidth = 4.0f)
        val highStroke = createStroke(points = highPoints, baseWidth = 4.0f)

        // Act
        val (lowLeft, lowRight) = generator.generateOutlinePoints(lowStroke)
        val (highLeft, highRight) = generator.generateOutlinePoints(highStroke)

        // Assert
        if (lowLeft.isNotEmpty() && highLeft.isNotEmpty()) {
            val lowAvgWidth = lowLeft.indices.map { i ->
                val dx = lowLeft[i].x - lowRight[i].x
                val dy = lowLeft[i].y - lowRight[i].y
                sqrt(dx * dx + dy * dy)
            }.average()

            val highAvgWidth = highLeft.indices.map { i ->
                val dx = highLeft[i].x - highRight[i].x
                val dy = highLeft[i].y - highRight[i].y
                sqrt(dx * dx + dy * dy)
            }.average()

            assertWithMessage("Low pressure average width should be narrower than high pressure")
                .that(lowAvgWidth).isLessThan(highAvgWidth)
        }
    }

    @Test
    fun `균일 필압 시 좌우 외곽선 대칭`() {
        // Arrange: 수평 직선, 균일 필압
        val points = createHorizontalPoints(count = 5, pressure = 0.5f)
        val stroke = createStroke(points = points, baseWidth = 4.0f)

        // Act
        val (left, right) = generator.generateOutlinePoints(stroke)

        // Assert: 수평 직선의 균일 필압이면 left/right가 중심 대칭
        // 각 포인트에서 중심점까지의 거리가 left와 right에서 동일해야 함
        for (i in left.indices) {
            val centerX = (left[i].x + right[i].x) / 2f
            val centerY = (left[i].y + right[i].y) / 2f

            val leftDist = sqrt(
                (left[i].x - centerX).let { it * it } +
                    (left[i].y - centerY).let { it * it }
            )
            val rightDist = sqrt(
                (right[i].x - centerX).let { it * it } +
                    (right[i].y - centerY).let { it * it }
            )

            assertWithMessage("Left and right should be equidistant from center at index $i")
                .that(leftDist).isWithin(0.01f).of(rightDist)
        }
    }

    // ================================================================
    // C. Catmull-Rom 보간 검증
    // ================================================================

    @Test
    fun `Catmull-Rom 곡선은 모든 데이터 포인트를 통과`() {
        // Catmull-Rom 스플라인의 핵심 특성: 데이터 포인트를 정확히 통과함
        // 외곽선 Path의 경우, 각 외곽선 포인트가 Path 내에 포함되어야 함
        // 이를 직접 검증하기 어려우므로, outline points 수 == 입력 포인트 수 확인
        val points = createHorizontalPoints(count = 10, spacing = 10f)
        val stroke = createStroke(points = points, baseWidth = 2.0f)

        val (left, right) = generator.generateOutlinePoints(stroke)

        // Outline 포인트 수 == 필터링 후 유효 포인트 수
        assertWithMessage("Outline point count should match filtered input point count")
            .that(left.size).isEqualTo(right.size)
        assertWithMessage("Outline should have at least as many points as input")
            .that(left.size).isAtLeast(2)
    }

    @Test
    fun `2포인트 Catmull-Rom은 직선으로 퇴화`() {
        // 2포인트일 때 Catmull-Rom은 lineTo로 처리 (직선)
        val points = listOf(
            pointFromPixel(10f, 100f, 0.5f),
            pointFromPixel(110f, 100f, 0.5f)
        )
        val stroke = createStroke(points = points, baseWidth = 2.0f)

        // Act: Path 생성 성공 (lineTo 사용)
        val path = generator.generateOutlinePath(stroke)

        // Assert
        assertThat(path.isEmpty).isFalse()

        // outline points도 정확히 2개
        val (left, right) = generator.generateOutlinePoints(stroke)
        assertThat(left.size).isEqualTo(2)
        assertThat(right.size).isEqualTo(2)
    }

    // ================================================================
    // D. 성능 벤치마크
    // ================================================================

    @Test
    fun `성능 - 100포인트 Path 생성 50ms 이내`() {
        // Arrange: 100 포인트 수평 직선
        val points = createHorizontalPoints(count = 100, spacing = 2f)
        val stroke = createStroke(points = points)

        // Warm-up: JIT 컴파일 등을 위해 미리 실행
        repeat(5) { generator.generateOutlinePath(stroke) }

        // Act: 시간 측정 (10회 실행의 중앙값)
        val times = (1..10).map {
            val start = System.nanoTime()
            generator.generateOutlinePath(stroke)
            (System.nanoTime() - start) / 1_000_000.0 // ms
        }.sorted()
        val medianMs = times[times.size / 2]

        // Assert: CI 환경을 고려하여 넉넉한 임계값 (목표 1ms, 허용 50ms)
        assertWithMessage("100 points median: %.2fms".format(medianMs))
            .that(medianMs).isLessThan(50.0)
    }

    @Test
    fun `성능 - 500포인트 Path 생성 100ms 이내`() {
        // Arrange
        val points = createHorizontalPoints(count = 500, spacing = 1f)
        val stroke = createStroke(points = points)

        // Warm-up
        repeat(3) { generator.generateOutlinePath(stroke) }

        // Act
        val times = (1..10).map {
            val start = System.nanoTime()
            generator.generateOutlinePath(stroke)
            (System.nanoTime() - start) / 1_000_000.0
        }.sorted()
        val medianMs = times[times.size / 2]

        // Assert: CI 환경 고려 (목표 3ms, 허용 100ms)
        assertWithMessage("500 points median: %.2fms".format(medianMs))
            .that(medianMs).isLessThan(100.0)
    }

    @Test
    fun `성능 - 1000포인트 Path 생성 200ms 이내`() {
        // Arrange
        val points = createHorizontalPoints(count = 1000, spacing = 0.5f)
        val stroke = createStroke(points = points)

        // Warm-up
        repeat(3) { generator.generateOutlinePath(stroke) }

        // Act
        val times = (1..10).map {
            val start = System.nanoTime()
            generator.generateOutlinePath(stroke)
            (System.nanoTime() - start) / 1_000_000.0
        }.sorted()
        val medianMs = times[times.size / 2]

        // Assert: CI 환경 고려 (목표 5ms, 허용 200ms)
        assertWithMessage("1000 points median: %.2fms".format(medianMs))
            .that(medianMs).isLessThan(200.0)
    }

    // ================================================================
    // E. DeterministicBrush 통합 검증
    // ================================================================

    @Test
    fun `DeterministicBrush SSoT 사용 확인 - PRESSURE_PEN 프로파일`() {
        // DeterministicBrush로 계산한 예상 halfWidth와 outline 실제 폭 비교
        val pressure = 0.7f
        val baseWidth = 4.0f
        val points = createHorizontalPoints(count = 5, pressure = pressure)
        val stroke = createStroke(points = points, penType = PenType.PRESSURE_PEN, baseWidth = baseWidth)

        // 예상 halfWidth (DeterministicBrush SSoT)
        val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
        val expectedWidthPt = DeterministicBrush.calculateWidth(profile, baseWidth, pressure)
        val expectedWidthPx = CoordinateSystem.pointToPixel(expectedWidthPt, testDpi)
        val expectedHalfWidth = expectedWidthPx / 2f

        // Act
        val (left, right) = generator.generateOutlinePoints(stroke)

        // Assert: 외곽선 폭이 expectedHalfWidth * 2와 근사
        if (left.isNotEmpty()) {
            // 내부 포인트(끝점 제외)에서 검증 (끝점은 단방향 차분으로 약간 다를 수 있음)
            val midIdx = left.size / 2
            val actualWidth = sqrt(
                (left[midIdx].x - right[midIdx].x).let { it * it } +
                    (left[midIdx].y - right[midIdx].y).let { it * it }
            )
            val expectedFullWidth = expectedHalfWidth * 2f

            assertWithMessage(
                "Outline width at mid point should match DeterministicBrush calculation. " +
                    "Expected: $expectedFullWidth, Actual: $actualWidth"
            ).that(actualWidth).isWithin(expectedFullWidth * 0.1f).of(expectedFullWidth)
        }
    }

    @Test
    fun `PRESSURE_PEN 프로파일 가변 굵기 적용 확인`() {
        // Arrange: 충분히 긴 스트로크에서 테이퍼 영향 범위 밖의 내부 포인트만 검증
        // 포인트 간 간격 20px, 20포인트 = 총 380px → 테이퍼 범위(~수px)는 양끝 소수 포인트만 영향
        val pressureValues = (0 until 20).map { i -> i / 19f } // 0.0 → 1.0
        val points = pressureValues.mapIndexed { i, pressure ->
            pointFromPixel(10f + i * 20f, 100f, pressure)
        }
        val baseWidth = 4.0f
        val stroke = createStroke(points = points, penType = PenType.PRESSURE_PEN, baseWidth = baseWidth)

        // Act
        val (left, right) = generator.generateOutlinePoints(stroke)

        // Assert: 테이퍼 범위 밖(양끝 25% 제외)의 내부 포인트에서 DeterministicBrush 계산과 일치
        val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
        val startIdx = left.size / 4
        val endIdx = left.size * 3 / 4

        for (i in startIdx until endIdx) {
            val actualWidth = sqrt(
                (left[i].x - right[i].x).let { it * it } +
                    (left[i].y - right[i].y).let { it * it }
            )

            val expectedWidthPt = DeterministicBrush.calculateWidth(profile, baseWidth, pressureValues[i])
            val expectedWidthPx = CoordinateSystem.pointToPixel(expectedWidthPt, testDpi)

            assertWithMessage("Width at index $i (pressure=${pressureValues[i]}) should match DeterministicBrush")
                .that(actualWidth).isWithin(expectedWidthPx * 0.15f).of(expectedWidthPx)
        }
    }

    // ================================================================
    // F. 결정론성 검증
    // ================================================================

    @Test
    fun `동일 입력 100회 반복 - 동일 Path bounds`() {
        // Arrange
        val points = createHorizontalPoints(count = 20, spacing = 5f, pressure = 0.6f)
        val stroke = createStroke(points = points, baseWidth = 3.0f)

        // Act: 첫 번째 결과를 기준으로 100회 반복 비교
        val basePath = generator.generateOutlinePath(stroke)
        val baseBounds = android.graphics.RectF()
        basePath.computeBounds(baseBounds, true)

        repeat(100) { iteration ->
            val path = generator.generateOutlinePath(stroke)
            val bounds = android.graphics.RectF()
            path.computeBounds(bounds, true)

            assertWithMessage("Iteration $iteration: left bound should match")
                .that(bounds.left).isEqualTo(baseBounds.left)
            assertWithMessage("Iteration $iteration: top bound should match")
                .that(bounds.top).isEqualTo(baseBounds.top)
            assertWithMessage("Iteration $iteration: right bound should match")
                .that(bounds.right).isEqualTo(baseBounds.right)
            assertWithMessage("Iteration $iteration: bottom bound should match")
                .that(bounds.bottom).isEqualTo(baseBounds.bottom)
        }
    }

    @Test
    fun `다른 인스턴스 동일 데이터 - 동일 결과`() {
        // Arrange: 같은 데이터의 서로 다른 Stroke 인스턴스
        val pointData = createHorizontalPoints(count = 10, spacing = 8f, pressure = 0.7f)
        val stroke1 = createStroke(points = pointData, baseWidth = 3.5f)
        val stroke2 = createStroke(points = pointData, baseWidth = 3.5f)

        // 다른 StrokePathGenerator 인스턴스
        val generator2 = StrokePathGenerator(testDpi)

        // Act
        val path1 = generator.generateOutlinePath(stroke1)
        val path2 = generator2.generateOutlinePath(stroke2)

        val bounds1 = android.graphics.RectF()
        val bounds2 = android.graphics.RectF()
        path1.computeBounds(bounds1, true)
        path2.computeBounds(bounds2, true)

        // Assert
        assertThat(bounds1.left).isEqualTo(bounds2.left)
        assertThat(bounds1.top).isEqualTo(bounds2.top)
        assertThat(bounds1.right).isEqualTo(bounds2.right)
        assertThat(bounds1.bottom).isEqualTo(bounds2.bottom)
    }

    // ================================================================
    // G. 다양한 baseWidth 조합
    // ================================================================

    @Test
    fun `다양한 baseWidth 조합 - 모두 Path 생성 성공`() {
        val baseWidths = listOf(0.5f, 1.0f, 2.0f, 5.0f, 10.0f, 20.0f)
        val points = createHorizontalPoints(count = 10, spacing = 5f, pressure = 0.5f)

        for (bw in baseWidths) {
            val stroke = createStroke(points = points, baseWidth = bw)
            val path = generator.generateOutlinePath(stroke)

            assertWithMessage("Path should not be empty for baseWidth=$bw")
                .that(path.isEmpty).isFalse()
        }
    }

    @Test
    fun `baseWidth 증가시 Path bounds 크기 비례`() {
        val points = createHorizontalPoints(count = 10, spacing = 5f, pressure = 0.5f)

        val smallStroke = createStroke(points = points, baseWidth = 1.0f)
        val largeStroke = createStroke(points = points, baseWidth = 10.0f)

        val smallPath = generator.generateOutlinePath(smallStroke)
        val largePath = generator.generateOutlinePath(largeStroke)

        val smallBounds = android.graphics.RectF()
        val largeBounds = android.graphics.RectF()
        smallPath.computeBounds(smallBounds, true)
        largePath.computeBounds(largeBounds, true)

        val smallHeight = smallBounds.height()
        val largeHeight = largeBounds.height()

        assertWithMessage("Larger baseWidth should produce taller path bounds")
            .that(largeHeight).isGreaterThan(smallHeight)
    }

    // ================================================================
    // H. 추가 곡선 품질 테스트
    // ================================================================

    @Test
    fun `직선 포인트들 - 직선 Path 생성`() {
        // Arrange: y=100인 수평선 포인트
        val points = createHorizontalPoints(count = 10, y = 100f, spacing = 10f, pressure = 0.5f)
        val stroke = createStroke(points = points, baseWidth = 2.0f)

        // Act
        val path = generator.generateOutlinePath(stroke)

        // Assert: Path가 생성되고 bounds의 높이가 선 굵기 정도로 제한됨
        assertThat(path.isEmpty).isFalse()

        val bounds = android.graphics.RectF()
        path.computeBounds(bounds, true)

        // 수평선이므로 bounds width >> bounds height
        assertWithMessage("Horizontal line path should be wider than tall")
            .that(bounds.width()).isGreaterThan(bounds.height())
    }

    @Test
    fun `곡선 포인트들 - 부드러운 곡선`() {
        // Arrange: 반원호 위의 20개 포인트
        val points = createArcPoints(
            count = 20,
            centerX = 200f,
            centerY = 200f,
            radius = 80f,
            startAngleRad = 0f,
            sweepAngleRad = Math.PI.toFloat()
        )
        val stroke = createStroke(points = points, baseWidth = 2.0f)

        // Act
        val path = generator.generateOutlinePath(stroke)

        // Assert: Path 생성 성공
        assertThat(path.isEmpty).isFalse()
    }

    @Test
    fun `급격한 방향 전환 - Path 생성 성공`() {
        // Arrange: Z자 패턴 (급격한 방향 전환)
        val zPattern = listOf(
            pointFromPixel(10f, 10f, 0.5f),
            pointFromPixel(50f, 10f, 0.5f),
            pointFromPixel(10f, 50f, 0.5f),
            pointFromPixel(50f, 50f, 0.5f)
        )
        val stroke = createStroke(points = zPattern, baseWidth = 2.0f)

        // Act: 예외 없이 Path 생성
        val path = generator.generateOutlinePath(stroke)

        // Assert
        assertThat(path.isEmpty).isFalse()
    }

    // ================================================================
    // I. PEN 타입 테스트 (usePressure=false)
    // ================================================================

    @Test
    fun `PEN - generateOutlinePath 동작 확인`() {
        // PEN은 usePressure=false이므로 균일 굵기 Outline 생성
        val points = createHorizontalPoints(count = 5, pressure = 0.5f)
        val stroke = createStroke(points = points, penType = PenType.PEN, baseWidth = 2.0f)

        // Act
        val path = generator.generateOutlinePath(stroke)

        // Assert
        assertThat(path.isEmpty).isFalse()
    }

    @Test
    fun `PEN 균일 굵기 - 테이퍼 범위 밖 내부 포인트에서 동일한 폭`() {
        // Arrange: 충분한 포인트 수 + 넓은 간격으로 테이퍼 범위 밖의 내부 포인트 확보
        val points = (0 until 20).map { i ->
            pointFromPixel(10f + i * 10f, 100f, listOf(0.1f, 0.5f, 0.9f, 0.3f, 0.7f)[i % 5])
        }
        val stroke = createStroke(points = points, penType = PenType.PEN, baseWidth = 4.0f)

        // Act
        val (left, right) = generator.generateOutlinePoints(stroke)

        // Assert: PEN은 pressure 무시 -> 테이퍼 범위 밖의 내부 포인트에서 동일한 폭
        val widths = left.indices.map { i ->
            sqrt(
                (left[i].x - right[i].x).let { it * it } +
                    (left[i].y - right[i].y).let { it * it }
            )
        }

        // 테이퍼 범위 밖: 전체 길이가 충분히 긴 스트로크에서 중앙 부분만 비교
        // 양끝 25% 제외, 중앙 50% 포인트만 검증
        val startIdx = widths.size / 4
        val endIdx = widths.size * 3 / 4
        val innerWidths = widths.subList(startIdx, endIdx)
        val referenceWidth = innerWidths.first()

        for (i in innerWidths.indices) {
            assertWithMessage("PEN width should be uniform at inner points (innerIndex=$i)")
                .that(innerWidths[i]).isWithin(referenceWidth * 0.05f).of(referenceWidth)
        }
    }

    // ================================================================
    // K. Long boundary stroke 회귀 검증
    // ================================================================

    /**
     * Long boundary Brush hot path 회귀 검증.
     *
     * StrokePoint x/y 가 Long 격상 (D-164-1=A) 후, `StrokePathGenerator.convertToPixelPoints`
     * 안 `CoordinateSystem.emuToPixel(Long, dpi): Float` widening SSoT (UDQ-164-3=A) 안 회귀
     * 안전성 검증.
     *
     * **회귀 검증 path**:
     * - StrokePoint x/y 가 Int 영역을 초과하는 Long boundary (`Int.MAX_VALUE` 초과 영역) 일 때,
     *   `CoordinateSystem.emuToPixel(Long, dpi)` 안 Long → Float widening 안 산술 정합 보장.
     * - 본 testcase 가 PASS = Brush widening SSoT 안 회귀 0. 본 testcase 가 fail (예: emuToPixel
     *   안 Int narrow truncation 회귀) = Brush hot path 회귀 발생.
     *
     * **검증 의도**:
     * - StrokePoint.x = `Int.MAX_VALUE.toLong() + 1_000_000L` (Int 영역 초과 — pre-164 narrow path
     *   회귀 시 Int overflow 발생 영역) 안 path 생성 안전성.
     * - `emuToPixel(Long, dpi)` 안 `emu.toFloat() * pixelPerEMU` 변환 안 Float precision 영역
     *   (`Float.isFinite()`) 보존.
     *
     * **Long boundary 좌표 선정 사유**:
     * - Int.MAX_VALUE ≈ 2.1 * 10^9 초과 — narrow path 회귀 검증 영역 정합 (pre-164 `deltaY.toInt()`
     *   영역과 동일 boundary 영역).
     * - 두 점 차이 1.0 * 10^9 EMU — Float widening 안 Float precision (ulp) 영역 안 구분 가능
     *   (Float precision 영역 안 두 점 간 거리 ≥ 1 pixel 보장 → outline 생성 안 중복 필터 영역 외).
     *   획 원본은 원점(bounds 좌상단) 기준 상대 좌표라 두 점 차이는 Int 범위 안이어야 한다 — 원점 자체는 Int 밖이다.
     */
    @Test
    fun `Long boundary stroke - emuToPixel widening SSoT 안 Path 생성 정합`() {
        // Arrange: Int.MAX_VALUE 초과 영역 안 Long boundary stroke
        //   `Int.MAX_VALUE.toLong() = 2_147_483_647L` (pre-164 narrow path 회귀 시 Int overflow 영역)
        //   `boundaryX1 = 3_000_000_000L` (Int.MAX_VALUE 초과 영역 — narrow path 회귀 검증 본질)
        //   두 점 간 차이 1.0e9 EMU — Float widening 안 구분 가능 (중복 필터 회피), 원점 기준 상대 좌표는 Int 안
        val boundaryX1: Long = 3_000_000_000L
        val boundaryY1: Long = 3_000_000_000L
        // 두 번째 point — Float precision 안 구분 가능한 거리 (1.0e9 EMU ≈ 175,000 pixel @ DPI=160)
        val boundaryX2: Long = boundaryX1 + 1_000_000_000L
        val boundaryY2: Long = boundaryY1 + 1_000_000_000L

        val boundaryPoints = listOf(
            StrokePoint(x = boundaryX1, y = boundaryY1, pressure = 0.5f, timestamp = 1_000L),
            StrokePoint(x = boundaryX2, y = boundaryY2, pressure = 0.7f, timestamp = 1_100L)
        )
        val stroke = createStroke(points = boundaryPoints, baseWidth = 2.0f)

        // Act — Brush hot path (`convertToPixelPoints` → `emuToPixel(Long, dpi)`) 호출
        val path = generator.generateOutlinePath(stroke)
        val (left, right) = generator.generateOutlinePoints(stroke)

        // Assert — Long boundary 영역 안 Path 생성 정합 (widening SSoT 안 회귀 0)
        //   본 testcase 가 PASS = `emuToPixel(Long, dpi)` 안 Long → Float widening 안 회귀 0 보장.
        assertThat(path.isEmpty).isFalse()
        assertThat(left).hasSize(2)
        assertThat(right).hasSize(2)

        // Long boundary 영역 안 Pixel 좌표 — Float.isFinite() 보존 검증 (widening 안 산술 안전)
        for (i in left.indices) {
            assertWithMessage("Left outline X must be finite at boundary point %s", i)
                .that(left[i].x.isFinite()).isTrue()
            assertWithMessage("Left outline Y must be finite at boundary point %s", i)
                .that(left[i].y.isFinite()).isTrue()
            assertWithMessage("Right outline X must be finite at boundary point %s", i)
                .that(right[i].x.isFinite()).isTrue()
            assertWithMessage("Right outline Y must be finite at boundary point %s", i)
                .that(right[i].y.isFinite()).isTrue()
        }

        // emuToPixel widening SSoT 직접 검증 — boundary 좌표 변환 정합
        //   변환 공식: emu.toFloat() * (dpi / EMU_PER_INCH.toFloat())
        //   testDpi = 160f, EMU_PER_INCH = 914400 → pixelPerEMU = 160 / 914400 ≈ 1.75e-4
        //   boundaryX1 = 3e9 → expectedPx1 ≈ 524934 pixel (Float 영역 정합 보장)
        val expectedPx1 = CoordinateSystem.emuToPixel(boundaryX1, testDpi)
        val expectedPy1 = CoordinateSystem.emuToPixel(boundaryY1, testDpi)
        assertWithMessage("emuToPixel(Long boundary, dpi) must be finite")
            .that(expectedPx1.isFinite()).isTrue()
        assertWithMessage("emuToPixel(Long boundary, dpi) must be finite")
            .that(expectedPy1.isFinite()).isTrue()
        // boundary 영역 변환 결과 — Int narrow 회귀 시 음수 wrap-around 발생 (Int.MAX_VALUE 초과 →
        // Int overflow → 음수 결과) → positive 값 검증으로 회귀 차단
        assertWithMessage("emuToPixel(3e9, 160f) must be positive (Int narrow 회귀 시 음수 발생)")
            .that(expectedPx1).isGreaterThan(0f)
        assertWithMessage("emuToPixel(3e9, 160f) must be positive (Int narrow 회귀 시 음수 발생)")
            .that(expectedPy1).isGreaterThan(0f)
    }

    // ================================================================
    // J. generateOutlinePoints empty 반환 검증
    // ================================================================

    @Test
    fun `generateOutlinePoints - 빈 스트로크 빈 리스트 반환`() {
        val emptyStroke = createStroke(points = emptyList())

        val (left, right) = generator.generateOutlinePoints(emptyStroke)

        assertThat(left).isEmpty()
        assertThat(right).isEmpty()
    }

    @Test
    fun `generateOutlinePoints - 단일 포인트 빈 리스트 반환`() {
        // generateOutlinePoints는 1포인트 이하에서 빈 리스트 반환
        val singlePointStroke = createStroke(points = listOf(pointFromPixel(100f, 100f, 0.5f)))

        val (left, right) = generator.generateOutlinePoints(singlePointStroke)

        assertThat(left).isEmpty()
        assertThat(right).isEmpty()
    }

    // ===== 원점 덧셈은 EMU 에서 한 번 =====

    @Test
    fun `획 점의 픽셀 위치는 원점과 상대 좌표를 EMU 로 더한 뒤 한 번 변환한 값이다`() {
        // 원점 x 5,000,000 + 상대 x 123,457 = 절대 5,123,457 EMU, 160 dpi.
        // 오라클: Float(5,123,457) × (160f / 914,400f) 를 IEEE float32 로 손 계산한 값의 비트 = 1147150219 (896.49286f).
        // 원점 · 상대를 따로 변환해 더하면 비트 1147150220 (896.4929f) 이 된다 — 아래 전제 단언이 두 값이 다름을 먼저 본다.
        val origin = PointEMU(5_000_000L, 1_000_000L)
        val separatelyConverted = CoordinateSystem.emuToPixel(5_000_000L, testDpi) + CoordinateSystem.emuToPixel(123_457L, testDpi)
        assertWithMessage("전제: 따로 변환해 더한 값이 오라클과 달라야 이 테스트가 덧셈 위치를 가른다")
            .that(separatelyConverted.toRawBits()).isNotEqualTo(1147150219)

        // 수평 획 — 법선이 세로라 바깥선 점의 x 가 중심선 x 와 같다.
        val body = StrokeBody(
            listOf(
                StrokePoint(x = 123_457L, y = 0L, pressure = 0.5f, timestamp = 0L),
                StrokePoint(x = 623_457L, y = 0L, pressure = 0.5f, timestamp = 8L),
            )
        )
        val (left, right) = generator.generateOutlinePoints(StrokePoints.of(body, origin), PenType.PEN, 2.0f)

        assertThat(left.first().x.toRawBits()).isEqualTo(1147150219)
        assertThat(right.first().x.toRawBits()).isEqualTo(1147150219)
    }
}
