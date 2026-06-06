package com.starpiece.docunote.presentation.layout

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import org.junit.Test

/**
 * [ViewportPivot] 항등 단위 테스트.
 *
 * viewport 중앙 screen-px pivot SSoT 가 `Offset(width / 2f, height / 2f)` 와 byte 동일한지
 * 봉인한다 — inline `/2f` 복제 수렴(SSoT 화) 후 산출 값 회귀를 직접 가드한다.
 */
class ViewportPivotTest : BaseTest() {

    @Test
    fun `center 는 viewport 의 절반 screen-px 를 반환한다`() {
        val viewportSize = IntSize(width = 2000, height = 1400)

        val pivot = ViewportPivot.center(viewportSize)

        assertThat(pivot).isEqualTo(Offset(x = 1000f, y = 700f))
    }

    @Test
    fun `center 는 홀수 차원에서도 부동소수 절반 byte 동일을 보존한다`() {
        val viewportSize = IntSize(width = 1281, height = 801)

        val pivot = ViewportPivot.center(viewportSize)

        // 기대값은 production 식 복제가 아닌 독립 리터럴로 봉인한다 — 구현을 동일 식으로
        //   바꿔도 통과하는 self-referential 약점을 제거하고, 홀수 차원 float-half(정수 나눗셈
        //   회귀 시 640f/400f 로 절단) 거동을 구현과 무관하게 고정한다.
        assertThat(pivot).isEqualTo(Offset(x = 640.5f, y = 400.5f))
    }

    @Test
    fun `center 는 0 차원에서 원점을 반환한다`() {
        val pivot = ViewportPivot.center(IntSize.Zero)

        assertThat(pivot).isEqualTo(Offset.Zero)
    }

    @Test
    fun `center x 를 padded 분모로 나눈 fraction 이 인라인 산식과 byte 동일하다`() {
        // EditorCanvas forward fraction 분자가 `ViewportPivot.center(...).x / paddedW` 로
        //   수렴됐다(SSoT). 두 site 의 직접 단위 가드 부재를 메우기 위해 fraction 산출이
        //   기존 인라인 `(viewport.width / 2f) / paddedW` 와 byte 동일함을 봉인한다.
        val viewportSize = IntSize(width = 2000, height = 1400)
        val paddedWidthPx = 7133f

        val fraction = ViewportPivot.center(viewportSize).x / paddedWidthPx

        assertThat(fraction).isEqualTo(2000f / 2f / paddedWidthPx)
    }
}
