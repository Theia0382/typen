package com.starpiece.typen.document.model.domain.body

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.StrokeLod
import com.starpiece.typen.document.StrokePoint
import kotlin.math.roundToInt

/**
 * 배열로 쥔 획 LOD. 배열은 밖으로 내보내지 않는다 — 문서 값 · Undo 스냅샷이 같은 인스턴스를 공유하므로 내보내지 않는 것이
 * 변이를 막는 방벽이다.
 */
class ArrayStrokeLod @StrokeLodConstructor constructor(
    private val xs: IntArray,
    private val ys: IntArray,
    private val pressures: ByteArray,
) : StrokeLod {

    init {
        require(xs.size == ys.size && xs.size == pressures.size) {
            "StrokeLod arrays must be the same size (x=${xs.size}, y=${ys.size}, p=${pressures.size})"
        }
    }

    override val size: Int get() = xs.size

    override fun x(i: Int): Emu = Emu(xs[i].toLong())

    override fun y(i: Int): Emu = Emu(ys[i].toLong())

    override fun pressureStep(i: Int): Int = pressures[i].toInt() and 0xFF

    override fun contentEquals(other: StrokeLod): Boolean =
        if (other is ArrayStrokeLod) {
            xs.contentEquals(other.xs) && ys.contentEquals(other.ys) && pressures.contentEquals(other.pressures)
        } else {
            super.contentEquals(other)
        }

    companion object {
        /**
         * 점 솎기 허용 오차 (EMU) — LOD 의 선이 원본 점에서 벗어나는 최대 거리. 0.04 mm.
         *
         * 기준: 편집 화면 기준 배율 1 에서 이탈이 0.5 px 이하가 되는 값을 0.01 mm(360 EMU) 단위로 내린 값이다. 기준 dpi 는
         * 실측 기기 화면 280 dpi — 0.5 px = [com.starpiece.typen.document.Emu.PER_INCH] / 280 / 2
         * ≈ 1,633 EMU → 360 단위로 내림 = 1,440. 값은 고정 상수다 — 실행 중 기기 dpi 를 읽지 않는다.
         */
        val STROKE_TOLERANCE_EMU: Emu = Emu(1_440)

        /**
         * [body] 의 LOD — 같은 원본 → 같은 LOD 다(결정론). 입력은 점뿐이고 기기 · dpi · 배율 · 펜 속성을 쓰지 않는다. 산술은
         * 정수와 IEEE 754 기본 연산(+, −, ×) · 비교 · 반올림(`roundToInt`)뿐이다 — 나눗셈 · 제곱근 · 초월 함수를 쓰지 않는다.
         *
         * 점 솎기(Ramer–Douglas–Peucker, 두 끝점 보존) 뒤 남은 점의 필압을 8 bit 로 양자화한다.
         *
         * 솎기 규칙: 구간 `A → B` 의 안쪽 점 가운데 선분 `AB` 에서 가장 먼 점(같으면 앞 점)이 허용 오차 이내(`≤`)면 안쪽
         * 점을 모두 버리고, 넘으면 그 점을 남기고 두 구간으로 나눈다. 거리 비교는 나눗셈 없이
         * `cross² ≤ tol² × len²`(`cross` = `AB × AP`)로 한다. `A` 와 `B` 가 같은 점이면 `|AP|² ≤ tol²` 로 비교한다.
         *
         * 필압 단계 = `round(clamp(p, 0, 1) × 255)`(0.5 는 올림).
         *
         * @throws IllegalArgumentException 상대 좌표가 `Int` 범위를 넘는 점이 있는 경우 — 잘라서 모양을 바꾸지 않는다.
         */
        @OptIn(StrokeLodConstructor::class)
        fun of(body: StrokeBody): ArrayStrokeLod {
            val points = body.points
            val n = points.size
            val xs = IntArray(n)
            val ys = IntArray(n)
            for (i in 0 until n) {
                xs[i] = toIntExactOrThrow(points[i].x.value, "x", i)
                ys[i] = toIntExactOrThrow(points[i].y.value, "y", i)
            }

            val keep = BooleanArray(n)
            if (n > 0) {
                keep[0] = true
                keep[n - 1] = true
                markKept(xs, ys, keep)
            }

            val kept = keep.count { it }
            val lodXs = IntArray(kept)
            val lodYs = IntArray(kept)
            val lodPressures = ByteArray(kept)
            var j = 0
            for (i in 0 until n) {
                if (!keep[i]) continue
                lodXs[j] = xs[i]
                lodYs[j] = ys[i]
                lodPressures[j] = quantizePressure(points[i]).toByte()
                j++
            }
            return ArrayStrokeLod(lodXs, lodYs, lodPressures)
        }

        /** 구간 스택으로 RDP 를 돌려 남길 점을 [keep] 에 표시한다. */
        private fun markKept(xs: IntArray, ys: IntArray, keep: BooleanArray) {
            val tolerance = STROKE_TOLERANCE_EMU.value.toDouble()
            val toleranceSquared = tolerance * tolerance
            val stack = ArrayDeque<Long>()
            stack.addLast(packRange(0, xs.size - 1))
            while (stack.isNotEmpty()) {
                val range = stack.removeLast()
                val start = (range ushr 32).toInt()
                val end = range.toInt()
                if (end - start < 2) continue

                val ax = xs[start].toDouble()
                val ay = ys[start].toDouble()
                val dx = xs[end].toDouble() - ax
                val dy = ys[end].toDouble() - ay
                val lengthSquared = dx * dx + dy * dy

                var farthest = -1
                var farthestValue = -1.0
                for (i in start + 1 until end) {
                    val px = xs[i].toDouble() - ax
                    val py = ys[i].toDouble() - ay
                    val value = if (lengthSquared == 0.0) {
                        px * px + py * py
                    } else {
                        val cross = dx * py - dy * px
                        cross * cross
                    }
                    if (value > farthestValue) {
                        farthestValue = value
                        farthest = i
                    }
                }

                val threshold = if (lengthSquared == 0.0) toleranceSquared else toleranceSquared * lengthSquared
                if (farthestValue <= threshold) continue
                keep[farthest] = true
                stack.addLast(packRange(start, farthest))
                stack.addLast(packRange(farthest, end))
            }
        }

        private fun packRange(start: Int, end: Int): Long = (start.toLong() shl 32) or (end.toLong() and 0xFFFF_FFFFL)

        private fun quantizePressure(point: StrokePoint): Int =
            (point.pressure.coerceIn(0f, 1f) * StrokeLod.PRESSURE_STEPS).roundToInt()

        private fun toIntExactOrThrow(value: Long, axis: String, index: Int): Int {
            require(value in Int.MIN_VALUE..Int.MAX_VALUE) {
                "획 상대 좌표가 Int 범위를 넘습니다 (point=$index, $axis=$value)"
            }
            return value.toInt()
        }
    }
}
