package com.starpiece.typen.presentation.compose.screens.input

import androidx.compose.ui.unit.IntSize
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.PointPx

/**
 * 텍스트 선택 드래그 중 뷰포트 가장자리 자동 스크롤의 밴드 폭·속도 상수 — dp 단위 SSoT.
 *
 * pixel 환산은 소비자(어댑터)가 [androidx.compose.ui.unit.Density] 로 수행한다. 스텝은
 * 트리거(포인터 이동 또는 정지 중 tick)와 무관하게 경과 시간(Δt)으로 적분하므로, 초당
 * 이동량이 트리거 빈도에 의존하지 않는다.
 */
internal object TextSelectionEdgeScroll {
    /** 가장자리 밴드 폭(dp) — 포인터가 뷰포트 이 폭 안으로 들어오면 자동 스크롤이 무장한다. */
    const val EDGE_BAND_DP: Int = 48

    /** 밴드 진입 직후(침투 0)의 최소 속도(dp/s). */
    const val MIN_SPEED_DP_PER_SEC: Float = 300f

    /** 뷰포트 경계에 닿았을 때(침투 1)의 최대 속도(dp/s). */
    const val MAX_SPEED_DP_PER_SEC: Float = 1500f

    /**
     * 정지 손가락에서도 스크롤을 이어가는 tick 의 **웨이크업 상한**(ms) — 어댑터가 다음 포인터
     * 이벤트 대기에 거는 타임아웃 값이다. tick 프레임의 Δt 는 이 값이 **아니라** 주입 시계
     * ([LocalUptimeClock][com.starpiece.typen.presentation.compose.screens.layers.LocalUptimeClock] — 포인터 이벤트와 같은 시각축)의 실 경과다. 따라서 tick 이 이 값보다 늦게
     * 깨어나도(코루틴 재개 지연 — 8 ms 상한에서 실 주기 10~12 ms 실측) 그 실 경과가 그대로 스텝에
     * 실려 초당 이동량은 발화 주기와 무관하고, 늦게 깨어난 만큼은 한 스텝의 크기가 커질 뿐이다
     * (상한은 [MAX_STEP_DT_MS]).
     *
     * 한 프레임(120 Hz 8.3 ms)보다 짧거나 같게 둔다. 실 주기가 프레임 주기보다 길어 프레임당
     * dispatch 는 이미 하나이므로, 이 값을 키워도 프레임 비용은 줄지 않고 화면 갱신 빈도만
     * 떨어진다(16 ms 실측: 갱신 37/s, 프레임 시간 악화).
     */
    const val TICK_MS: Long = 8L

    /**
     * 한 스텝이 적분할 수 있는 경과 시간의 상한(ms) — 긴 정지·GC 뒤의 늦은 tick·이벤트가 한 스텝에
     * 점프를 만드는 것을 막는다. 상한을 넘은 경과는 다음 스텝으로 이월하지 않고 버린다.
     */
    const val MAX_STEP_DT_MS: Long = 32L
}

/**
 * [edgeVector] 의 산출 — 방향(각 축 −1/0/+1)과 침투 깊이([0, 1], 두 축 중 큰 값).
 */
internal data class EdgeVector(val ex: Int, val ey: Int, val penetration: Float)

/**
 * 포인터가 가장자리 밴드 안에 있는지, 있다면 어느 방향으로 얼마나 깊이 침투했는지를
 * 산출한다.
 *
 * 각 축을 독립 판정한다 — 어느 한 축이라도 밴드 안이면 그 축의 부호를 세운다. 침투 깊이는
 * 밴드 안쪽으로 갈수록 0→1 로 커지고, 뷰포트 밖(음의 거리)까지 나가면 1 로 clamp 된다. 두
 * 축이 함께 활성이면(모서리) 더 깊이 침투한 축의 값을 취한다. 두 축 모두 밴드 밖이거나
 * [viewportSize] 가 퇴화(0 이하)면 `null`(자동 스크롤 비활성)을 반환한다.
 *
 * @param pointerPx 뷰포트-local 포인터 pixel 좌표.
 * @param viewportSize 뷰포트 pixel 크기.
 * @param bandPx 가장자리 밴드 폭(pixel).
 */
internal fun edgeVector(pointerPx: PointPx, viewportSize: IntSize, bandPx: Px): EdgeVector? {
    if (viewportSize.width <= 0 || viewportSize.height <= 0) return null

    val band = bandPx.value
    fun axis(distanceToNear: Px, distanceToFar: Px): Pair<Int, Float> = when {
        distanceToNear.value < band -> -1 to ((band - distanceToNear.value) / band).coerceIn(0f, 1f)
        distanceToFar.value < band -> 1 to ((band - distanceToFar.value) / band).coerceIn(0f, 1f)
        else -> 0 to 0f
    }

    val (ex, penetrationX) = axis(pointerPx.x, Px(viewportSize.width - pointerPx.x.value))
    val (ey, penetrationY) = axis(pointerPx.y, Px(viewportSize.height - pointerPx.y.value))

    if (ex == 0 && ey == 0) return null
    return EdgeVector(ex = ex, ey = ey, penetration = maxOf(penetrationX, penetrationY))
}

/**
 * 침투 깊이를 속도로 선형 보간한다 — 반환 단위는 [minSpeed]/[maxSpeed] 와 같다.
 */
internal fun speedPxPerSec(penetration: Float, minSpeed: Float, maxSpeed: Float): Float =
    minSpeed + (maxSpeed - minSpeed) * penetration.coerceIn(0f, 1f)

/**
 * 속도와 경과 시간으로부터 한 스텝의 이동 거리를 산출한다 — `speed × dt`.
 *
 * @param speedPxPerSec 초당 이동 거리(호출부가 이미 pixel/s 로 환산한 값).
 * @param dtMillis 경과 시간(ms) — 호출부가 [TextSelectionEdgeScroll.MAX_STEP_DT_MS] 로 clamp
 *   한 값을 넘긴다.
 */
internal fun edgeStepPx(speedPxPerSec: Float, dtMillis: Long): Px = Px(speedPxPerSec * dtMillis / 1000f)

/**
 * 가장자리 방향과 스텝 거리로부터 viewport pan delta 를 산출한다.
 *
 * 부호는 손가락이 향한 방향과 반대다 — 예를 들어 아래쪽(+1) 가장자리에 손가락이 머물면
 * `panDelta.y` 는 음수가 되고, `viewportCascade` 가 그 부호를 다시 반전해 콘텐츠를 위로
 * 밀어(offsetY 증가) 아래쪽을 드러낸다.
 *
 * @param vector [EdgeVector] 의 (ex, ey) 방향.
 * @param stepPx [edgeStepPx] 산출값.
 */
internal fun edgePanDelta(vector: Pair<Int, Int>, stepPx: Px): PointPx =
    PointPx(Px(-vector.first * stepPx.value), Px(-vector.second * stepPx.value))
