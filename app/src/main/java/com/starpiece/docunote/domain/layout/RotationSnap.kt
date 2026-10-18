package com.starpiece.docunote.domain.layout

import kotlin.math.abs
import kotlin.math.round

/**
 * 도형·이미지 회전 스냅 산식 SSoT.
 *
 * 회전 조작 중 화면상 각도(element 고유 축 각도 + 저장 회전)가 가까운 목표(0 · 90 · 180 · 270°)와의 차가
 * 허용각 이하이면 화면상 각도가 정확히 그 목표가 되게 붙이고, 밖이면 포인터를 그대로 따른다(자석형). 목표 간격 ·
 * 허용각 · 붙이는 규칙 · 회전 결과의 [0, 360) 정규화가 모두 이 object 한 곳에 있다 — 회전 조작을 구동하는 쪽은
 * 각도를 합성하거나 접지 않고 이 함수들만 부른다. 각도는 모두 도 단위 · 시계 방향 양수(`ElementTransform.rotation`
 * 과 같은 규약)다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. 같은 입력은 기기와 무관하게 같은 결과다(결정론).
 */
object RotationSnap {

    /** 스냅 목표 간격(도) — 목표는 이 값의 배수(0 · 90 · 180 · 270). */
    const val STEP_DEGREES: Double = 90.0

    /** 목표와의 차가 이 값(도) 이하이면 목표에 붙는다(경계 포함). */
    const val TOLERANCE_DEGREES: Double = 5.0

    /**
     * 저장 회전 [rotationDegrees] 에 고유 축 [baseAxisDegrees] 를 더한 화면상 각도가 가까운 목표와 허용각 이하로
     * 떨어져 있으면 화면상 각도가 그 목표가 되는 저장 회전(목표 − 고유 축)을, 아니면 [rotationDegrees] 를 그대로
     * 돌려준다.
     *
     * 결과를 [0, 360) 으로 접지 않는다 — 접기는 [normalize] 의 일이다. 그래서 음수 · 360 이상 입력도 그대로 받고,
     * 목표 0° 에 붙은 결과는 `−0.0` 일 수 있다(부호는 [normalize] 가 흡수한다). 붙지 않은 경우 합성한 각도에서
     * 고유 축을 다시 빼지 않고 입력을 그대로 돌려줘, 스냅 없는 회전에 부동소수 반올림이 끼지 않는다.
     *
     * @param rotationDegrees 스냅 전 저장 회전(도).
     * @param baseAxisDegrees 회전을 얹기 전 element 고유 축의 화면상 각도(도) — 선 · 화살표는 그린 방향, 그 밖은 0.
     *   화면 축이 아닌 축(화면 각도 φ)의 90° 배수에 붙이려면 −φ 를 넘긴다 — 자르기 모드 회전은 이미지 축에 붙이려고 이미지
     *   위 변 화면 각도의 음수를 넘긴다.
     * @return 스냅을 적용한 저장 회전(도, 정규화 없음).
     */
    fun snappedRotation(rotationDegrees: Double, baseAxisDegrees: Double): Double {
        val visual = rotationDegrees + baseAxisDegrees
        val target = round(visual / STEP_DEGREES) * STEP_DEGREES
        return if (abs(visual - target) <= TOLERANCE_DEGREES) target - baseAxisDegrees else rotationDegrees
    }

    /**
     * [degrees] 를 [0, 360) 의 Float 로 접는다 — 회전 조작 결과의 저장 값.
     *
     * Float 로 내리며 360 에 닿는 반올림(예: `−1e−12`)은 0 으로 접고, `−0` 은 `+0` 으로 바꾼다. `ElementTransform`
     * 은 data class 라 `rotation` 의 −0f 와 0f 를 다르게 비교하므로, 같은 각도가 언제나 같은 Float 로 저장되게 한다.
     *
     * @param degrees 접을 각도(도) — 범위 제한 없음.
     * @return [0, 360) 의 각도(도). `−0f` 는 나오지 않는다.
     */
    fun normalize(degrees: Double): Float {
        var folded = degrees % 360.0
        if (folded < 0.0) folded += 360.0
        val single = folded.toFloat()
        return if (single >= 360f) 0f else single + 0f
    }
}
