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

        assertThat(pivot.x).isEqualTo(viewportSize.width.toFloat() / 2f)
        assertThat(pivot.y).isEqualTo(viewportSize.height.toFloat() / 2f)
    }

    @Test
    fun `center 는 0 차원에서 원점을 반환한다`() {
        val pivot = ViewportPivot.center(IntSize.Zero)

        assertThat(pivot).isEqualTo(Offset.Zero)
    }
}
