package com.starpiece.docunote.presentation.ui.input

import android.os.SystemClock
import android.view.MotionEvent
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * VelocitySimulator 단위 테스트
 *
 * P0 Critical 테스트:
 * - 속도 → 필압 변환 알고리즘 정확성
 * - 경계값 테스트 (최소/최대 속도)
 * - 스무딩 효과 검증
 *
 * 알고리즘 검증:
 * - MIN_VELOCITY (100 dp/s) → MIN_PRESSURE (0.1)
 * - MAX_VELOCITY (5000 dp/s) → MAX_PRESSURE (1.0)
 * - 선형 보간: pressure = MIN + (velocity - MIN_V) / (MAX_V - MIN_V) * (MAX - MIN)
 * - 스무딩: smoothed = lastPressure * 0.7 + rawPressure * 0.3
 */
@RunWith(RobolectricTestRunner::class)
class VelocitySimulatorTest {

    private lateinit var simulator: VelocitySimulator
    private val createdEvents = mutableListOf<MotionEvent>()

    // 알고리즘 상수 (VelocitySimulator와 동일)
    private val MIN_VELOCITY = 100f
    private val MAX_VELOCITY = 5000f
    private val MIN_PRESSURE = 0.1f
    private val MAX_PRESSURE = 1.0f
    private val INITIAL_PRESSURE = 0.5f

    @Before
    fun setup() {
        simulator = VelocitySimulator()
    }

    @After
    fun cleanup() {
        simulator.recycle()
        createdEvents.forEach { it.recycle() }
        createdEvents.clear()
    }

    /**
     * 테스트용 MotionEvent 생성 헬퍼 함수
     *
     * @param action ACTION_DOWN, ACTION_MOVE, ACTION_UP
     * @param x 좌표 X
     * @param y 좌표 Y
     * @param eventTime 이벤트 시간 (ms)
     */
    private fun createTestEvent(
        action: Int,
        x: Float,
        y: Float,
        eventTime: Long = SystemClock.uptimeMillis()
    ): MotionEvent {
        val downTime = if (createdEvents.isEmpty()) eventTime else createdEvents.first().downTime

        val event = MotionEvent.obtain(
            /* downTime */ downTime,
            /* eventTime */ eventTime,
            /* action */ action,
            /* x */ x,
            /* y */ y,
            /* pressure */ 0.5f,
            /* size */ 1f,
            /* metaState */ 0,
            /* xPrecision */ 1f,
            /* yPrecision */ 1f,
            /* deviceId */ 0,
            /* edgeFlags */ 0
        )

        createdEvents.add(event)
        return event
    }

    /**
     * 일련의 MOVE 이벤트 생성 (속도 시뮬레이션)
     *
     * @param startX 시작 X
     * @param startY 시작 Y
     * @param deltaX X 이동량
     * @param deltaY Y 이동량
     * @param intervalMs 이벤트 간격 (ms)
     * @param count 이벤트 개수
     * @return MOVE 이벤트 리스트
     */
    private fun createMoveSequence(
        startX: Float,
        startY: Float,
        deltaX: Float,
        deltaY: Float,
        intervalMs: Long,
        count: Int
    ): List<MotionEvent> {
        val baseTime = SystemClock.uptimeMillis()
        val events = mutableListOf<MotionEvent>()

        for (i in 0 until count) {
            val x = startX + deltaX * i
            val y = startY + deltaY * i
            val eventTime = baseTime + intervalMs * i

            events.add(createTestEvent(MotionEvent.ACTION_MOVE, x, y, eventTime))
        }

        return events
    }

    // ========================================
    // 경계값 테스트 (3개)
    // ========================================

    @Test
    fun `simulatePressure returns MIN_PRESSURE for velocity below MIN_VELOCITY`() {
        // Arrange: 매우 느린 속도 (50 dp/s < MIN_VELOCITY)
        simulator.reset()
        val downEvent = createTestEvent(MotionEvent.ACTION_DOWN, 100f, 100f)
        simulator.addMovement(downEvent)

        // 50 dp/s 속도로 이동 (1000ms에 50픽셀)
        val moveEvents = createMoveSequence(
            startX = 100f,
            startY = 100f,
            deltaX = 10f,
            deltaY = 0f,
            intervalMs = 200,  // 200ms 간격
            count = 5
        )

        // Act: 여러 번 호출하여 스무딩이 MIN_PRESSURE에 수렴하도록 함
        moveEvents.forEach { simulator.addMovement(it) }

        // 첫 번째 호출: 스무딩 시작 (lastPressure=0.5, rawPressure=0.1)
        // smoothedPressure = 0.5 * 0.7 + 0.1 * 0.3 = 0.38
        var pressure = simulator.simulatePressure(moveEvents.last())

        // 추가 호출로 MIN_PRESSURE에 수렴시킴
        // 2회: 0.38 * 0.7 + 0.1 * 0.3 = 0.266 + 0.03 = 0.296
        // 3회: 0.296 * 0.7 + 0.1 * 0.3 = 0.2072 + 0.03 = 0.237
        // ...
        // 수렴: MIN_PRESSURE / (1 - 0.7) = 0.1 / 0.3 ≈ 0.333... 이 아니라
        // 실제 수렴값: 0.1 (rawPressure가 계속 0.1이므로)
        repeat(10) {
            pressure = simulator.simulatePressure(moveEvents.last())
        }

        // Assert: 스무딩 수렴 후 MIN_PRESSURE에 근접
        // 이론적으로는 0.1에 수렴하지만, 실제로는 약간의 오차 허용
        assertTrue(
            "Very slow velocity should converge to MIN_PRESSURE (0.1) after multiple calls, got $pressure",
            pressure <= MIN_PRESSURE + 0.02f  // 허용 오차 축소 (0.05 → 0.02)
        )
    }

    @Test
    fun `simulatePressure returns MAX_PRESSURE for velocity above MAX_VELOCITY`() {
        // Arrange: 매우 빠른 속도 (10000 dp/s > MAX_VELOCITY)
        simulator.reset()
        val downEvent = createTestEvent(MotionEvent.ACTION_DOWN, 100f, 100f)
        simulator.addMovement(downEvent)

        // 10000 dp/s 속도로 이동 (100ms에 1000픽셀)
        val moveEvents = createMoveSequence(
            startX = 100f,
            startY = 100f,
            deltaX = 200f,
            deltaY = 0f,
            intervalMs = 20,  // 20ms 간격
            count = 5
        )

        // Act: 여러 번 호출하여 스무딩이 MAX_PRESSURE에 수렴하도록 함
        moveEvents.forEach { simulator.addMovement(it) }

        // 첫 번째 호출: 스무딩 시작 (lastPressure=0.5, rawPressure=1.0)
        // smoothedPressure = 0.5 * 0.7 + 1.0 * 0.3 = 0.65
        var pressure = simulator.simulatePressure(moveEvents.last())

        // 추가 호출로 MAX_PRESSURE에 수렴시킴
        // 2회: 0.65 * 0.7 + 1.0 * 0.3 = 0.455 + 0.3 = 0.755
        // 3회: 0.755 * 0.7 + 1.0 * 0.3 = 0.5285 + 0.3 = 0.8285
        // 4회: 0.8285 * 0.7 + 1.0 * 0.3 = 0.58 + 0.3 = 0.88
        // ...
        // 수렴: 1.0 (rawPressure가 계속 1.0이므로)
        repeat(10) {
            pressure = simulator.simulatePressure(moveEvents.last())
        }

        // Assert: 스무딩 수렴 후 MAX_PRESSURE에 근접
        // 이론적으로는 1.0에 수렴하지만, 실제로는 약간의 오차 허용
        assertTrue(
            "Very fast velocity should converge to MAX_PRESSURE (1.0) after multiple calls, got $pressure",
            pressure >= MAX_PRESSURE - 0.02f  // 허용 오차 축소 (0.1 → 0.02)
        )
    }

    @Test
    fun `simulatePressure applies linear interpolation for mid-range velocity`() {
        // Arrange: 중간 속도 (2550 dp/s)
        // 예상 필압: MIN + (2550 - 100) / (5000 - 100) * (1.0 - 0.1)
        //          = 0.1 + 2450 / 4900 * 0.9
        //          = 0.1 + 0.5 * 0.9
        //          = 0.1 + 0.45 = 0.55
        simulator.reset()
        val downEvent = createTestEvent(MotionEvent.ACTION_DOWN, 100f, 100f)
        simulator.addMovement(downEvent)

        // 2550 dp/s 속도로 이동 (100ms에 255픽셀)
        val moveEvents = createMoveSequence(
            startX = 100f,
            startY = 100f,
            deltaX = 51f,
            deltaY = 0f,
            intervalMs = 20,  // 20ms 간격
            count = 5
        )

        // Act
        moveEvents.forEach { simulator.addMovement(it) }
        val pressure = simulator.simulatePressure(moveEvents.last())

        // Assert
        val expectedRawPressure = 0.55f
        // 스무딩 고려: smoothed = 0.5 * 0.7 + 0.55 * 0.3 = 0.35 + 0.165 = 0.515
        val expectedSmoothedPressure = INITIAL_PRESSURE * 0.7f + expectedRawPressure * 0.3f

        assertTrue(
            "Mid-range velocity should produce interpolated pressure around $expectedSmoothedPressure, got $pressure",
            pressure in (expectedSmoothedPressure - 0.1f)..(expectedSmoothedPressure + 0.1f)
        )
    }

    // ========================================
    // 스무딩 효과 테스트 (2개)
    // ========================================

    @Test
    fun `simulatePressure applies smoothing factor between calls`() {
        // Arrange
        simulator.reset()
        val downEvent = createTestEvent(MotionEvent.ACTION_DOWN, 100f, 100f)
        simulator.addMovement(downEvent)

        // 첫 번째 MOVE: 느린 속도 (낮은 필압)
        val slowMoveEvents = createMoveSequence(
            startX = 100f,
            startY = 100f,
            deltaX = 5f,
            deltaY = 0f,
            intervalMs = 100,
            count = 2
        )
        slowMoveEvents.forEach { simulator.addMovement(it) }
        val pressure1 = simulator.simulatePressure(slowMoveEvents.last())

        // 두 번째 MOVE: 빠른 속도 (높은 필압)
        val fastMoveEvents = createMoveSequence(
            startX = 200f,
            startY = 100f,
            deltaX = 100f,
            deltaY = 0f,
            intervalMs = 20,
            count = 2
        )
        fastMoveEvents.forEach { simulator.addMovement(it) }
        val pressure2 = simulator.simulatePressure(fastMoveEvents.last())

        // Assert: 스무딩으로 인해 급격한 변화가 완화되어야 함
        val pressureDiff = kotlin.math.abs(pressure2 - pressure1)
        assertTrue(
            "Smoothing should prevent abrupt pressure changes, diff: $pressureDiff",
            pressureDiff < 0.5f  // 스무딩 없이는 0.9 차이가 날 수 있지만, 스무딩으로 완화
        )
    }

    @Test
    fun `reset clears velocity tracker and resets lastPressure to initial value`() {
        // Arrange: 일련의 이벤트 추가 후 리셋
        val downEvent = createTestEvent(MotionEvent.ACTION_DOWN, 100f, 100f)
        simulator.addMovement(downEvent)

        val moveEvents = createMoveSequence(
            startX = 100f,
            startY = 100f,
            deltaX = 50f,
            deltaY = 0f,
            intervalMs = 20,
            count = 3
        )
        moveEvents.forEach { simulator.addMovement(it) }
        simulator.simulatePressure(moveEvents.last())

        // Act: 리셋
        simulator.reset()

        // 새 스트로크 시작
        val newDownEvent = createTestEvent(MotionEvent.ACTION_DOWN, 200f, 200f)
        simulator.addMovement(newDownEvent)

        val newMoveEvents = createMoveSequence(
            startX = 200f,
            startY = 200f,
            deltaX = 51f,
            deltaY = 0f,
            intervalMs = 20,
            count = 2
        )
        newMoveEvents.forEach { simulator.addMovement(it) }
        val pressure = simulator.simulatePressure(newMoveEvents.last())

        // Assert: 리셋 후 첫 필압은 INITIAL_PRESSURE(0.5)에서 시작
        // 스무딩: 0.5 * 0.7 + rawPressure * 0.3
        assertTrue(
            "After reset, pressure should be influenced by INITIAL_PRESSURE (0.5), got $pressure",
            pressure in 0.4f..0.7f  // INITIAL_PRESSURE 근처
        )
    }

    // ========================================
    // 초기 상태 테스트 (1개)
    // ========================================

    @Test
    fun `initial pressure is INITIAL_PRESSURE for first simulatePressure call`() {
        // Arrange
        simulator.reset()
        val downEvent = createTestEvent(MotionEvent.ACTION_DOWN, 100f, 100f)
        simulator.addMovement(downEvent)

        // 중간 속도로 첫 MOVE
        val moveEvent = createTestEvent(MotionEvent.ACTION_MOVE, 150f, 100f, SystemClock.uptimeMillis() + 20)
        simulator.addMovement(moveEvent)

        // Act
        val pressure = simulator.simulatePressure(moveEvent)

        // Assert: 첫 호출이므로 INITIAL_PRESSURE(0.5)의 영향이 크게 반영됨
        // 스무딩: lastPressure(0.5) * 0.7 + rawPressure * 0.3
        assertTrue(
            "First pressure should be influenced by INITIAL_PRESSURE (0.5), got $pressure",
            pressure in 0.3f..0.7f
        )
    }
}
