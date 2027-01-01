package com.starpiece.typen.core.rendering

import android.graphics.Path
import android.graphics.RectF
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import com.starpiece.typen.document.StrokePointSource
import com.starpiece.typen.document.Pt

/**
 * 수정 가드 — 작은 필압 펜 획의 "점으로 그릴 만큼 작은가" 판정이 획의 위치에 의존하지 않는다.
 *
 * 외곽선 경로(PRESSURE_PEN)는 점들의 대각선이 최대 반폭보다 작으면 원 하나로 그린다. 판정의 최댓값 초기값이
 * `Float.MIN_VALUE`(가장 작은 **양수**)면, 점이 모두 음수 픽셀 좌표인 획(페이지 왼쪽 · 위 밖)에서 최댓값이 0 근처로 남아
 * 대각선을 크게 잰다 — 같은 획이 페이지 안에서는 원, 밖에서는 외곽선 경로가 되어, 획을 옮기면 모양이 바뀐다.
 *
 * 입력: dpi 72(1 px = 12 700 EMU), PRESSURE_PEN 20pt · 필압 1.0 → 굵기 20pt = 20 px, 반폭 h = 10 px. 점 2개 6 px 간격
 * (근접 점 필터 최소 거리 = max(0.5, h × 0.5) = 5 px 이상이라 둘 다 남고, 대각선 6 < h 라 원이어야 한다).
 * 오라클 = `Path.computeBounds` — 원 중심은 두 점 평균, 경계는 중심 ± 10 px(손 계산 리터럴).
 *
 * - 가드: x ∈ {−100, −94} px → 중심 −97, 경계 x [−107, −87]. 최댓값 초기값이 `Float.MIN_VALUE` 면 대각선을 약 100 px
 *   로 재 외곽선 경로가 되어 왼쪽 경계가 −115 px(캡 곡선의 제어점 — `computeBounds` 는 제어점까지 잰다)이 된다.
 * - 대조 leg: 같은 획을 x ∈ {100, 106} px 로 → 중심 103, 경계 x [93, 113] — 초기값과 무관하게 원.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StrokePathGeneratorPositionInvarianceTest : BaseTest() {

    private val generator = StrokePathGenerator(dpi = 72f)

    private fun boundsOf(xPx: List<Long>, yPx: Long): RectF {
        val points = xPx.mapIndexed { i, x ->
            StrokePoint(x = Emu(x * EMU_PER_PX), y = Emu(yPx * EMU_PER_PX), pressure = 1f, timestamp = i.toLong())
        }
        val path = generator.generateOutlinePath(StrokePointSource.ofAbsolute(points), PenType.PRESSURE_PEN, Pt(20f), Path())
        return RectF().also { path.computeBounds(it, true) }
    }

    @Test
    fun `small stroke entirely at negative pixel coordinates is drawn as a dot`() {
        val bounds = boundsOf(listOf(-100L, -94L), yPx = 100L)

        assertThat(bounds.left).isWithin(TOLERANCE).of(-107f)
        assertThat(bounds.right).isWithin(TOLERANCE).of(-87f)
        assertThat(bounds.top).isWithin(TOLERANCE).of(90f)
        assertThat(bounds.bottom).isWithin(TOLERANCE).of(110f)
    }

    @Test
    fun `the same small stroke at positive pixel coordinates is drawn as a dot`() {
        val bounds = boundsOf(listOf(100L, 106L), yPx = 100L)

        assertThat(bounds.left).isWithin(TOLERANCE).of(93f)
        assertThat(bounds.right).isWithin(TOLERANCE).of(113f)
        assertThat(bounds.top).isWithin(TOLERANCE).of(90f)
        assertThat(bounds.bottom).isWithin(TOLERANCE).of(110f)
    }

    private companion object {
        /** dpi 72 에서 1 px 의 EMU — 914 400 / 72. */
        const val EMU_PER_PX = 12_700L
        const val TOLERANCE = 0.01f
    }
}
