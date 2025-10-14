package com.starpiece.docunote.presentation.ui.input

import android.util.Log
import android.view.MotionEvent
import android.view.VelocityTracker
import kotlin.math.sqrt

/**
 * 속도 기반 필압 시뮬레이터
 *
 * 터치 입력 시 이동 속도를 필압 값으로 변환합니다.
 *
 * 매핑 전략:
 * - 빠른 속도 (5000+ dp/s) → 높은 필압 (0.8 ~ 1.0) → 굵은 선
 * - 중간 속도 (1000 ~ 5000 dp/s) → 중간 필압 (0.3 ~ 0.8) → 보통 선
 * - 느린 속도 (100 ~ 1000 dp/s) → 낮은 필압 (0.1 ~ 0.3) → 가는 선
 *
 * 스무딩:
 * - 급격한 필압 변화 방지를 위해 이동 평균 적용
 * - smoothingFactor = 0.3 (30% 새 값, 70% 이전 값)
 *
 * MVP Phase 2:
 * - 기본 속도 → 필압 매핑
 * - 선형 보간
 * - 단순 스무딩
 *
 * Phase 3+:
 * - 사용자 설정 가능한 매핑 곡선
 * - 고급 필터링 (Kalman Filter)
 * - 펜 타입별 다른 매핑
 *
 * 사용 예:
 * ```kotlin
 * val simulator = VelocitySimulator()
 *
 * // DOWN 이벤트
 * simulator.reset()
 * simulator.addMovement(downEvent)
 *
 * // MOVE 이벤트
 * simulator.addMovement(moveEvent)
 * val pressure = simulator.simulatePressure(moveEvent)
 *
 * // UP 이벤트
 * simulator.recycle()
 * ```
 */
class VelocitySimulator {

    companion object {
        private const val TAG = "VelocitySimulator"

        // 속도 범위 (dp/s)
        private const val MIN_VELOCITY = 100f      // 최소 속도 (이하는 0.1 고정)
        private const val MAX_VELOCITY = 5000f     // 최대 속도 (이상은 1.0 고정)

        // 필압 범위
        private const val MIN_PRESSURE = 0.1f      // 최소 필압
        private const val MAX_PRESSURE = 1.0f      // 최대 필압

        // 스무딩 파라미터
        private const val SMOOTHING_FACTOR = 0.3f  // 새 값의 가중치 (0.0 ~ 1.0)

        // 초기 필압 (DOWN 이벤트 시)
        private const val INITIAL_PRESSURE = 0.5f
    }

    private val velocityTracker: VelocityTracker = VelocityTracker.obtain()
    private var lastPressure: Float = INITIAL_PRESSURE

    /**
     * MotionEvent 추가
     *
     * VelocityTracker에 이벤트를 추가하여 속도 계산 준비
     *
     * @param event MotionEvent
     */
    fun addMovement(event: MotionEvent) {
        velocityTracker.addMovement(event)
    }

    /**
     * 속도 기반 필압 시뮬레이션
     *
     * 현재 속도를 계산하고 필압으로 매핑합니다.
     * 스무딩을 적용하여 급격한 변화를 방지합니다.
     *
     * @param event MotionEvent (MOVE 또는 UP)
     * @return 시뮬레이션된 필압 (0.1 ~ 1.0)
     */
    fun simulatePressure(event: MotionEvent): Float {
        // 속도 계산 (pixels per second)
        velocityTracker.computeCurrentVelocity(1000)  // 1000ms = 1초
        val vx = velocityTracker.xVelocity
        val vy = velocityTracker.yVelocity

        // 벡터 크기 계산 (√(vx² + vy²))
        val velocity = sqrt((vx * vx + vy * vy).toDouble()).toFloat()

        // 속도 → 필압 매핑
        val rawPressure = velocityToPressure(velocity)

        // 스무딩 적용 (이동 평균)
        val smoothedPressure = lastPressure * (1f - SMOOTHING_FACTOR) +
                               rawPressure * SMOOTHING_FACTOR

        lastPressure = smoothedPressure

        Log.v(TAG, "simulatePressure: velocity=${velocity.toInt()} dp/s, rawPressure=${"%.2f".format(rawPressure)}, smoothedPressure=${"%.2f".format(smoothedPressure)}")

        return smoothedPressure.coerceIn(MIN_PRESSURE, MAX_PRESSURE)
    }

    /**
     * 속도를 필압으로 변환
     *
     * 선형 보간을 사용합니다.
     *
     * @param velocity 속도 (dp/s)
     * @return 필압 (0.1 ~ 1.0)
     */
    private fun velocityToPressure(velocity: Float): Float {
        if (velocity <= MIN_VELOCITY) {
            return MIN_PRESSURE
        }

        if (velocity >= MAX_VELOCITY) {
            return MAX_PRESSURE
        }

        // 선형 보간
        val normalizedVelocity = (velocity - MIN_VELOCITY) / (MAX_VELOCITY - MIN_VELOCITY)
        return MIN_PRESSURE + normalizedVelocity * (MAX_PRESSURE - MIN_PRESSURE)
    }

    /**
     * 스트로크 시작 시 리셋
     *
     * VelocityTracker를 초기화하고 이전 필압을 초기값으로 되돌립니다.
     */
    fun reset() {
        velocityTracker.clear()
        lastPressure = INITIAL_PRESSURE
        Log.d(TAG, "reset: VelocitySimulator reset")
    }

    /**
     * 리소스 해제
     *
     * VelocityTracker를 시스템 풀에 반환합니다.
     * 반드시 스트로크 종료 시 호출해야 합니다.
     */
    fun recycle() {
        velocityTracker.recycle()
        Log.d(TAG, "recycle: VelocitySimulator recycled")
    }
}
