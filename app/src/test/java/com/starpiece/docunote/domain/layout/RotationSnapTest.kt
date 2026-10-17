package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [RotationSnap] — 90° 배수 목표 · 허용각 8°(경계 포함) 자석형 스냅과 [0, 360) 정규화.
 *
 * 기대값은 모두 수기 리터럴이다(목표 간격 90 · 허용각 8 을 손으로 적용한 값). 목표 0° 에 붙은 결과는 `−0.0` 일 수
 * 있어 허용 오차 비교로 단언한다 — `isEqualTo(0.0)` 는 `Double.equals` 라 `−0.0` 을 다르게 본다.
 */
class RotationSnapTest {

    // ==================== snappedRotation — 고유 축 0 (사각형 · 타원 · 이미지) ====================

    @Test
    fun `near target snaps to the target`() {
        assertThat(RotationSnap.snappedRotation(88.0, 0.0)).isEqualTo(90.0)
    }

    @Test
    fun `tolerance boundary is inclusive on both sides`() {
        assertThat(RotationSnap.snappedRotation(82.0, 0.0)).isEqualTo(90.0)
        assertThat(RotationSnap.snappedRotation(98.0, 0.0)).isEqualTo(90.0)
    }

    @Test
    fun `just outside the tolerance follows the input unchanged`() {
        assertThat(RotationSnap.snappedRotation(81.99, 0.0)).isEqualTo(81.99)
        assertThat(RotationSnap.snappedRotation(98.01, 0.0)).isEqualTo(98.01)
    }

    @Test
    fun `between targets follows the input unchanged`() {
        assertThat(RotationSnap.snappedRotation(44.0, 0.0)).isEqualTo(44.0)
    }

    @Test
    fun `negative angle near zero snaps to zero`() {
        assertThat(RotationSnap.snappedRotation(-3.0, 0.0)).isWithin(1e-9).of(0.0)
    }

    @Test
    fun `angle near a full turn snaps to 360 without folding`() {
        assertThat(RotationSnap.snappedRotation(357.0, 0.0)).isEqualTo(360.0)
    }

    @Test
    fun `angle beyond a full turn is snapped but not folded`() {
        assertThat(RotationSnap.snappedRotation(450.0, 0.0)).isEqualTo(450.0)
        assertThat(RotationSnap.snappedRotation(453.0, 0.0)).isEqualTo(450.0)
    }

    // ==================== snappedRotation — 고유 축 30 (30° 로 그린 선) ====================

    /** 화면상 2° → 0° 에 붙는다 — 저장 회전은 0 − 30. 합성 뒤 고유 축을 빼지 않으면 0.0 이 나온다. */
    @Test
    fun `base axis is added for the visual angle and subtracted from the snapped target`() {
        assertThat(RotationSnap.snappedRotation(-28.0, 30.0)).isEqualTo(-30.0)
        assertThat(RotationSnap.snappedRotation(62.0, 30.0)).isEqualTo(60.0)
    }

    /** 화면상 10° — 구간 밖이라 저장 회전을 그대로 돌려준다. */
    @Test
    fun `base axis outside the tolerance returns the input rotation`() {
        assertThat(RotationSnap.snappedRotation(-20.0, 30.0)).isEqualTo(-20.0)
    }

    /**
     * 화면상 50.3° — 구간 밖. 입력을 비트 그대로 돌려준다: 합성한 각도에서 고유 축을 다시 빼면
     * (20.3 + 30.0) − 30.0 = 20.299999999999997 이 되어 이 단언이 실패한다.
     */
    @Test
    fun `outside the tolerance returns the input bit for bit without recomposing`() {
        assertThat(RotationSnap.snappedRotation(20.3, 30.0)).isEqualTo(20.3)
    }

    // ==================== normalize ====================

    @Test
    fun `normalize folds into the zero to 360 range`() {
        assertThat(RotationSnap.normalize(450.0)).isEqualTo(90f)
        assertThat(RotationSnap.normalize(-30.0)).isEqualTo(330f)
        assertThat(RotationSnap.normalize(360.0)).isEqualTo(0f)
        assertThat(RotationSnap.normalize(720.0)).isEqualTo(0f)
        assertThat(RotationSnap.normalize(87.5)).isEqualTo(87.5f)
    }

    @Test
    fun `normalize turns negative zero into positive zero`() {
        val result = RotationSnap.normalize(-0.0)
        assertThat(result).isEqualTo(0f)
        assertThat(1f / result).isGreaterThan(0f)
    }

    /** −1e−12 + 360 은 Float 로 360 이 된다 — 0 으로 접는다. */
    @Test
    fun `normalize folds a value that rounds up to 360 into zero`() {
        val result = RotationSnap.normalize(-1e-12)
        assertThat(result).isEqualTo(0f)
        assertThat(1f / result).isGreaterThan(0f)
    }
}
