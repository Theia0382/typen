package com.starpiece.typen.presentation.layout

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.layout.TransformState
import com.starpiece.typen.presentation.compose.screens.ContentCanvasNodeExtentBudget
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
    fun `P-EQ1 graphicsLayerSpec originScreen 은 ViewportPivot center 와 동치다`() {
        // P-EQ1 — 정변환 단일 권위 동치 봉인. forward Domain SSoT
        //   ([TransformState.graphicsLayerSpec].originScreenX/Y) 와 presentation pivot SSoT
        //   ([ViewportPivot.center]) 가 동일 viewport 에서 동일 screen-px (w/2, h/2) 를 산출함을
        //   단정한다. 두 곳이 같은 산식을 인코딩하되 본 동치가 분열(한쪽만 회귀)을 RED 로 감지한다.
        //   기대값은 산식 복제가 아닌 ViewportPivot 실측 + 독립 리터럴 양측으로 봉인한다.
        val viewportSize = IntSize(width = 2330, height = 1494)
        val pivot = ViewportPivot.center(viewportSize)

        for (scale in floatArrayOf(0.25f, 0.42f, 0.5f, 1.0f, 2.0f, 4.0f)) {
            val spec = TransformState(scale = scale, offsetX = -7.52f, offsetY = 890.01f)
                .graphicsLayerSpec(
                    viewportWidthPx = viewportSize.width.toFloat(),
                    viewportHeightPx = viewportSize.height.toFloat(),
                    cumulativeContentWidthPx = 2314.96f,
                    cumulativeContentHeightPx = 3274.02f,
                    maxNodeExtentPx = ContentCanvasNodeExtentBudget.MAX_NODE_EXTENT_PX
                )
            // graphicsLayerSpec originScreen == ViewportPivot.center (forward/pivot SSoT 동치).
            assertThat(spec.originScreenX).isEqualTo(pivot.x)
            assertThat(spec.originScreenY).isEqualTo(pivot.y)
            // 독립 리터럴 봉인 — viewport 2330x1494 → (1165, 747), scale 무관.
            assertThat(spec.originScreenX).isEqualTo(1165f)
            assertThat(spec.originScreenY).isEqualTo(747f)
        }
    }
}
