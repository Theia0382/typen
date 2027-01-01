package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.PointPx
import org.junit.Test
import com.starpiece.typen.presentation.compose.screens.input.edgePanDelta
import com.starpiece.typen.presentation.compose.screens.input.edgeStepPx
import com.starpiece.typen.presentation.compose.screens.input.edgeVector
import com.starpiece.typen.presentation.compose.screens.input.speedPxPerSec

/**
 * [edgeVector] · [speedPxPerSec] · [edgeStepPx] · [edgePanDelta] 순수 단위 가드. 기대값은
 * 사전 손계산으로 확정한 리터럴이다 — 산식을 다시 세워 기대값을 만드는 것을 금지한다(replica
 * 차단).
 */
class TextSelectionEdgeScrollTest {

    private val viewport = IntSize(1000, 800)
    private val band = 48f

    /**
     * `(20,400)` — 왼쪽 가장자리(distance=20)만 밴드(48) 안. penetration = (48−20)/48 =
     * 0.58333(손계산). 세로축은 밴드 밖(0).
     */
    @Test
    fun `pointer near left edge yields ex -1 with penetration from distance`() {
        val vector = edgeVector(PointPx(Px(20f), Px(400f)), viewport, Px(band))

        assertThat(vector).isNotNull()
        val v = requireNotNull(vector)
        assertThat(v.ex).isEqualTo(-1)
        assertThat(v.ey).isEqualTo(0)
        assertThat(v.penetration).isWithin(0.0001f).of(0.58333f)
    }

    /**
     * `(990,790)` — 오른쪽(distance=10) · 아래쪽(distance=10) 모두 밴드 안. 두 축 모두
     * penetration = (48−10)/48 = 0.79167(손계산) → 두 축 max 도 동일값.
     */
    @Test
    fun `pointer near bottom-right corner yields both axes with penetration max of the two`() {
        val vector = edgeVector(PointPx(Px(990f), Px(790f)), viewport, Px(band))

        assertThat(vector).isNotNull()
        val v = requireNotNull(vector)
        assertThat(v.ex).isEqualTo(1)
        assertThat(v.ey).isEqualTo(1)
        assertThat(v.penetration).isWithin(0.0001f).of(0.79167f)
    }

    /**
     * `(500,400)` — 뷰포트 중앙, 네 가장자리 모두 밴드 밖 → `null`(자동 스크롤 비활성).
     */
    @Test
    fun `pointer at viewport center yields null`() {
        assertThat(edgeVector(PointPx(Px(500f), Px(400f)), viewport, Px(band))).isNull()
    }

    /**
     * `(-5,400)` — 뷰포트 밖(왼쪽으로 5px 벗어남). distance=−5 는 `(48−(−5))/48 ≈ 1.104` 로
     * 1 을 초과해 1.0 으로 clamp 된다.
     */
    @Test
    fun `pointer past viewport edge clamps penetration to 1`() {
        val vector = edgeVector(PointPx(Px(-5f), Px(400f)), viewport, Px(band))

        assertThat(vector).isNotNull()
        val v = requireNotNull(vector)
        assertThat(v.ex).isEqualTo(-1)
        assertThat(v.penetration).isWithin(0.0001f).of(1.0f)
    }

    /**
     * 퇴화 뷰포트(`IntSize.Zero`) — 밴드 판정 자체가 성립하지 않아 `null`.
     */
    @Test
    fun `zero viewport size yields null`() {
        assertThat(edgeVector(PointPx(Px(0f), Px(0f)), IntSize.Zero, Px(band))).isNull()
    }

    /** `speedPxPerSec(0.5, 300, 1500)` == 900 — 중간 침투는 최소·최대의 중간 속도. */
    @Test
    fun `speedPxPerSec linearly interpolates between min and max`() {
        assertThat(speedPxPerSec(0.5f, 300f, 1500f)).isWithin(0.001f).of(900f)
    }

    /** `edgeStepPx(900, 8)` == 7.2 — tick 명목 간격(8ms)의 스텝. */
    @Test
    fun `edgeStepPx integrates speed over 8ms tick`() {
        assertThat(edgeStepPx(900f, 8L).value).isWithin(0.001f).of(7.2f)
    }

    /** `edgeStepPx(1250, 32)` == 40 — 상한 Δt(32ms)의 스텝. */
    @Test
    fun `edgeStepPx integrates speed over 32ms clamp upper bound`() {
        assertThat(edgeStepPx(1250f, 32L).value).isWithin(0.001f).of(40f)
    }

    /**
     * `edgePanDelta((0,+1), 7.5)` == `(0,−7.5)` — 아래쪽(ey=+1) 체류는 음의 panY 를 낳는다
     * (`viewportCascade` 가 부호를 반전해 콘텐츠를 위로 밀어 아래를 드러낸다).
     */
    @Test
    fun `edgePanDelta negates vector direction`() {
        val delta = edgePanDelta(0 to 1, Px(7.5f))

        assertThat(delta.x.value).isWithin(0.001f).of(0f)
        assertThat(delta.y.value).isWithin(0.001f).of(-7.5f)
    }
}
