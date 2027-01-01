package com.starpiece.typen.document.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.StrokeLod
import com.starpiece.typen.document.StrokePoint
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.typen.document.model.domain.body.ArrayStrokeLod

/**
 * 획 LOD 의 결정론 — 같은 점 열은 언제나 같은 LOD 이고, 그 값은 손으로 계산한 리터럴과 같다.
 *
 * 허용 오차는 [ArrayStrokeLod.STROKE_TOLERANCE_EMU] = 1,440 EMU 다. 아래 리터럴은 이 값으로 손 계산했다 — 거리 판정은
 * `cross² ≤ tol² × len²`(`cross` = `AB × AP`), 시작 · 끝이 같은 구간은 `|AP|² ≤ tol²` 이다.
 */
class StrokeLodFactoryTest {

    private fun body(vararg xy: Pair<Long, Long>, pressure: Float = 0.5f): StrokeBody =
        StrokeBody(xy.mapIndexed { i, (x, y) -> StrokePoint(Emu(x), Emu(y), pressure, i * 8L) })

    private fun StrokeLod.points(): List<Pair<Int, Int>> = (0 until size).map { x(it).value.toInt() to y(it).value.toInt() }

    private fun StrokeLod.steps(): List<Int> = (0 until size).map { pressureStep(it) }

    @Test
    fun toleranceLiteral() {
        assertThat(ArrayStrokeLod.STROKE_TOLERANCE_EMU.value).isEqualTo(1_440L)
    }

    @Test
    fun collinearInteriorPoints_areDropped_endpointsKept() {
        val lod = ArrayStrokeLod.of(body(0L to 0L, 1_000L to 0L, 2_000L to 0L, 3_000L to 0L))

        assertThat(lod.points()).containsExactly(0 to 0, 3_000 to 0).inOrder()
    }

    @Test
    fun pointExactlyAtTolerance_isDropped() {
        // AB = (10000, 0), AP = (5000, 1440): cross = 10000 × 1440 = 14,400,000 → cross² = 2.0736e14
        // tol² × len² = 1440² × 10000² = 2,073,600 × 1e8 = 2.0736e14 → 같다 → 솎는다
        val lod = ArrayStrokeLod.of(body(0L to 0L, 5_000L to 1_440L, 10_000L to 0L))

        assertThat(lod.points()).containsExactly(0 to 0, 10_000 to 0).inOrder()
    }

    @Test
    fun pointOneEmuBeyondTolerance_isKept() {
        // cross = 10000 × 1441 = 14,410,000 → cross² = 2.076481e14 > 2.0736e14 → 남긴다
        val lod = ArrayStrokeLod.of(body(0L to 0L, 5_000L to 1_441L, 10_000L to 0L))

        assertThat(lod.points()).containsExactly(0 to 0, 5_000 to 1_441, 10_000 to 0).inOrder()
    }

    @Test
    fun equallyFarPoints_splitAtTheFirst() {
        // AB = (9000, 0): (3000, 2000) · (6000, 2000) 의 cross 가 둘 다 18,000,000 → 앞 점 (3000, 2000) 에서 나눈다.
        // 뒤 구간 (3000, 2000) → (9000, 0): AB = (6000, −2000), AP = (3000, 0) → cross = 6000·0 − (−2000)·3000 = 6,000,000
        //   cross² = 3.6e13, tol² × len² = 2,073,600 × (36e6 + 4e6) = 8.2944e13 → 솎는다
        // (뒤 점에서 나누면 결과가 (0,0) · (6000,2000) · (9000,0) 이 된다.)
        val lod = ArrayStrokeLod.of(body(0L to 0L, 3_000L to 2_000L, 6_000L to 2_000L, 9_000L to 0L))

        assertThat(lod.points()).containsExactly(0 to 0, 3_000 to 2_000, 9_000 to 0).inOrder()
    }

    @Test
    fun closedSegment_comparesPointDistance() {
        // 시작 = 끝 (0, 0): |AP|² = 1000² + 1000² = 2,000,000 ≤ tol² = 2,073,600 → 솎는다
        val near = ArrayStrokeLod.of(body(0L to 0L, 1_000L to 1_000L, 0L to 0L))
        // |AP|² = 1100² + 1000² = 2,210,000 > 2,073,600 → 남긴다
        val far = ArrayStrokeLod.of(body(0L to 0L, 1_100L to 1_000L, 0L to 0L))

        assertThat(near.points()).containsExactly(0 to 0, 0 to 0).inOrder()
        assertThat(far.points()).containsExactly(0 to 0, 1_100 to 1_000, 0 to 0).inOrder()
    }

    @Test
    fun cornerPoint_isKept() {
        val lod = ArrayStrokeLod.of(body(0L to 0L, 10_000L to 0L, 10_000L to 10_000L))

        assertThat(lod.points()).containsExactly(0 to 0, 10_000 to 0, 10_000 to 10_000).inOrder()
    }

    @Test
    fun singleAndTwoPointStrokes_areKeptAsIs() {
        assertThat(ArrayStrokeLod.of(body(5L to 7L)).points()).containsExactly(5 to 7)
        assertThat(ArrayStrokeLod.of(body(-3L to 4L, 9L to -1L)).points()).containsExactly(-3 to 4, 9 to -1).inOrder()
    }

    @Test
    fun pressure_isQuantizedTo255StepsRoundingHalfUp() {
        val points = listOf(0f, 1f, 0.5f, 0.25f, 1.5f, -0.1f).mapIndexed { i, p ->
            // 꺾인 점 열이라 모든 점이 남는다(각 점이 이전 구간에서 10000 EMU 벗어남).
            StrokePoint(Emu(i * 10_000L), Emu(if (i % 2 == 0) 0L else 10_000L), p, i * 8L)
        }
        val lod = ArrayStrokeLod.of(StrokeBody(points))

        // 0 → 0, 1 → 255, 0.5 × 255 = 127.5 → 128, 0.25 × 255 = 63.75 → 64, 1.5 → 1 → 255, −0.1 → 0 → 0
        assertThat(lod.steps()).containsExactly(0, 255, 128, 64, 255, 0).inOrder()
        assertThat(lod.pressure(2)).isEqualTo(128f / 255f)
    }

    @Test
    fun sameInput_givesTheSameLod() {
        val input = body(0L to 0L, 2_500L to 900L, 5_000L to 3_000L, 7_500L to 2_000L, 10_000L to 0L)

        assertThat(ArrayStrokeLod.of(input).contentEquals(ArrayStrokeLod.of(input))).isTrue()
    }

    @Test
    fun differentInput_givesADifferentLod() {
        val base = ArrayStrokeLod.of(body(0L to 0L, 10_000L to 0L))
        // 좌표 하나가 1 EMU 다르다 — 두 점 획이라 솎기 없이 (10000, 1) 이 남는다
        val moved = ArrayStrokeLod.of(body(0L to 0L, 10_000L to 1L))
        // 필압만 다르다 — 0.5 → 128, 0.6 × 255 = 153 → 153
        val pressed = ArrayStrokeLod.of(body(0L to 0L, 10_000L to 0L, pressure = 0.6f))

        assertThat(base.contentEquals(moved)).isFalse()
        assertThat(base.contentEquals(pressed)).isFalse()
        assertThat(pressed.steps()).containsExactly(153, 153).inOrder()
    }

    @Test
    fun relativeCoordinateBeyondInt_isRejected() {
        val outOfRange = Int.MAX_VALUE.toLong() + 1
        val atLimit = Int.MAX_VALUE.toLong()

        assertThrows(IllegalArgumentException::class.java) {
            ArrayStrokeLod.of(body(0L to 0L, outOfRange to 0L))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ArrayStrokeLod.of(body(0L to 0L, 0L to Int.MIN_VALUE.toLong() - 1))
        }
        assertThat(ArrayStrokeLod.of(body(0L to 0L, atLimit to 0L)).points())
            .containsExactly(0 to 0, Int.MAX_VALUE to 0).inOrder()
    }
}
