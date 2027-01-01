package com.starpiece.typen.document

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import kotlin.math.abs

/**
 * [Emu] · [Px] · [Pt] 의 환산 — 손으로 계산한 값과 입력 정의역 거부.
 *
 * 허용 오차는 왕복 · 포인트 → 픽셀 근사에만 쓴다(0.5 · 0.1 px). 그 밖의 기대값은 손으로 적은 정확값이다. 거부 테스트는 메시지까지
 * 단언한다 — 예외 타입만 보면 어느 검사가 던졌는지 구별하지 못해, 특수 값(NaN · ±∞)이 범위 검사에 먼저 걸려도 통과한다.
 */
class LengthTest {

    // ── 픽셀 ↔ EMU ──────────────────────────────────────────────────────────

    @Test
    fun `Px toEmu converts standard densities to exact EMU`() {
        // 손계산 pixel × 914,400 / dpi
        assertThat(Px(100f).toEmu(160f)).isEqualTo(Emu(571_500))
        assertThat(Px(100f).toEmu(320f)).isEqualTo(Emu(285_750))
        assertThat(Px(50f).toEmu(160f)).isEqualTo(Emu(285_750))
        assertThat(Px(2560f).toEmu(480f)).isEqualTo(Emu(4_876_800))
    }

    @Test
    fun `Px toEmu and Emu toPx round trip within half a pixel`() {
        val cases = listOf(100f to 160f, 100f to 320f, 50.5f to 160f, 0f to 160f, 2560f to 480f, 100f to 240f, 100f to 640f)
        for ((pixel, dpi) in cases) {
            val recovered = Px(pixel).toEmu(dpi).toPx(dpi).value
            assertThat(abs(recovered - pixel)).isLessThan(0.5f)
        }
    }

    @Test
    fun `origin maps to origin exactly in both directions for every density bucket`() {
        // 0 px ↔ 0 EMU 는 왕복 허용오차 없이 정확히 대응한다 — page-local 원점이 어느 밀도에서도 흔들리지 않는다.
        for (dpi in listOf(160f, 240f, 320f, 480f, 640f)) {
            assertThat(Px(0f).toEmu(dpi)).isEqualTo(Emu.ZERO)
            assertThat(Emu.ZERO.toPx(dpi)).isEqualTo(Px(0f))
        }
    }

    @Test
    fun `Emu toPx converts to the density's pixel`() {
        assertThat(Emu(285_750).toPx(320f)).isEqualTo(Px(100f))
        assertThat(Emu(285_750).toPx(160f)).isEqualTo(Px(50f))
    }

    @Test
    fun `Px toEmu keeps fractional pixels ordered`() {
        val e1 = Px(100.0f).toEmu(160f)
        val e2 = Px(100.1f).toEmu(160f)
        val e3 = Px(100.5f).toEmu(160f)
        assertThat(e2.value).isGreaterThan(e1.value)
        assertThat(e3.value).isGreaterThan(e2.value)
    }

    @Test
    fun `Px toEmu accepts negative pixels because page-local negative is legal`() {
        // 음수 EMU 는 page-local 좌표의 합법 값이다(owner page 왼쪽 · 위로 돌출한 element)
        assertThat(Px(-100f).toEmu(320f).value).isLessThan(0L)
    }

    @Test
    fun `Px toEmu has no upper bound on the pixel`() {
        // 독립 손계산: 50,000 × (914,400/320) = 142,875,000 (수학값). Float32 는 이 크기에서 16 단위 해상도라 142,875,000 은 두
        // 후보(142,874,992 / 142,875,008)의 정중앙 tie 이고 round-half-even 이 짝수 가수인 142,875,008 을 택한다.
        assertThat(Px(50_000f).toEmu(320f)).isEqualTo(Emu(142_875_008))
        // 10,000 px @ 480 dpi 도 Int 범위 안의 양수다
        val large = Px(10_000f).toEmu(480f).value
        assertThat(large).isGreaterThan(0L)
        assertThat(large).isLessThan(Int.MAX_VALUE.toLong())
    }

    @Test
    fun `Px toEmu rejects NaN and infinities with the pixel message`() {
        assertThat(assertThrows(IllegalArgumentException::class.java) { Px(Float.NaN).toEmu(320f) }.message)
            .isEqualTo("pixel must not be NaN")
        assertThat(assertThrows(IllegalArgumentException::class.java) { Px(Float.POSITIVE_INFINITY).toEmu(320f) }.message)
            .isEqualTo("pixel must not be Infinite")
        assertThat(assertThrows(IllegalArgumentException::class.java) { Px(Float.NEGATIVE_INFINITY).toEmu(320f) }.message)
            .isEqualTo("pixel must not be Infinite")
    }

    // ── DPI 검증 (세 환산 공통) ──────────────────────────────────────────────

    @Test
    fun `every dpi taking conversion accepts the range bounds`() {
        for (dpi in listOf(72f, 100f, 160f, 320f, 480f, 640f, 800f)) {
            Px(1f).toEmu(dpi)
            Emu(1).toPx(dpi)
            Pt(1f).toPx(dpi)
        }
    }

    @Test
    fun `every dpi taking conversion rejects invalid dpi by the matching check`() {
        val cases = listOf(
            Float.NaN to "dpi must not be NaN: NaN",
            Float.POSITIVE_INFINITY to "dpi must not be Infinite: Infinity",
            0f to "dpi below minimum (72.0): 0.0",
            -10f to "dpi below minimum (72.0): -10.0",
            71f to "dpi below minimum (72.0): 71.0",
            1000f to "dpi exceeds maximum (800.0): 1000.0",
        )
        for ((dpi, message) in cases) {
            assertThat(assertThrows(IllegalArgumentException::class.java) { Px(100f).toEmu(dpi) }.message).isEqualTo(message)
            assertThat(assertThrows(IllegalArgumentException::class.java) { Emu(100).toPx(dpi) }.message).isEqualTo(message)
            assertThat(assertThrows(IllegalArgumentException::class.java) { Pt(1f).toPx(dpi) }.message).isEqualTo(message)
        }
    }

    // ── 포인트 → EMU ────────────────────────────────────────────────────────

    @Test
    fun `Pt toEmu converts typical font sizes to exact EMU`() {
        // 손계산 pt × 12,700 — 모두 2²⁴ 미만이라 Float 곱이 정확하다
        assertThat(Pt(0f).toEmu()).isEqualTo(Emu(0))
        assertThat(Pt(8f).toEmu()).isEqualTo(Emu(101_600))
        assertThat(Pt(10.5f).toEmu()).isEqualTo(Emu(133_350))
        assertThat(Pt(12f).toEmu()).isEqualTo(Emu(152_400))
        assertThat(Pt(14f).toEmu()).isEqualTo(Emu(177_800))
        assertThat(Pt(36f).toEmu()).isEqualTo(Emu(457_200))
        assertThat(Pt(10000f).toEmu()).isEqualTo(Emu(127_000_000))
    }

    @Test
    fun `Pt toEmu rejects values outside its domain by the matching check`() {
        val cases = listOf(
            -10f to "Point must be non-negative: -10.0",
            10001f to "Point value too large (max 10000): 10001.0",
            Float.NaN to "Point must not be NaN",
            Float.POSITIVE_INFINITY to "Point must not be Infinite",
            Float.NEGATIVE_INFINITY to "Point must not be Infinite",
        )
        for ((points, message) in cases) {
            assertThat(assertThrows(IllegalArgumentException::class.java) { Pt(points).toEmu() }.message).isEqualTo(message)
        }
    }

    @Test
    fun `Pt toEmuExact does not round`() {
        assertThat(Pt(0.5f).toEmuExact()).isEqualTo(6_350.0)
        assertThat(Pt(2f).toEmuExact()).isEqualTo(25_400.0)
    }

    // ── 포인트 → 픽셀 ───────────────────────────────────────────────────────

    @Test
    fun `Pt toPx converts typography sizes`() {
        // 손계산 pt × dpi / 72
        val cases = listOf(Triple(14f, 160f, 31.11f), Triple(14f, 320f, 62.22f), Triple(12f, 160f, 26.67f))
        for ((points, dpi, expected) in cases) {
            assertThat(abs(Pt(points).toPx(dpi).value - expected)).isLessThan(0.1f)
        }
    }

    @Test
    fun `Pt toTextSizePx and toPx are distinct contracts one ulp apart at 3pt 160dpi`() {
        // float32: 3 × (160 / 72) = 3 × 2.2222223 = 6.666667 (0x40D55556), 3 × 160 / 72 = 480 / 72 = 6.6666665 (0x40D55555)
        assertThat(Pt(3f).toTextSizePx(160f).value.toRawBits()).isEqualTo(0x40D55556)
        assertThat(Pt(3f).toPx(160f).value.toRawBits()).isEqualTo(0x40D55555)
    }

    // ── EMU → 정수 포인트 ───────────────────────────────────────────────────

    @Test
    fun `Emu toWholePoints rounds half up at the exact half point boundary`() {
        // 12,700 × 100 = 1,270,000 EMU = 100 pt. 절반 6,350 EMU = 0.5 pt.
        assertThat(Emu(1_270_000L + 6_349L).toWholePoints()).isEqualTo(100L)
        assertThat(Emu(1_270_000L + 6_350L).toWholePoints()).isEqualTo(101L)
        assertThat(Emu(1_270_000L).toWholePoints()).isEqualTo(100L)
    }

    @Test
    fun `Emu toWholePoints matches hand-rounded paper sizes`() {
        // A4 높이 10,692,000 = 12,700 × 841 + 11,300 → 842, A4 폭 7,560,000 = 12,700 × 595 + 3,500 → 595.
        assertThat(Emu(10_692_000L).toWholePoints()).isEqualTo(842L)
        assertThat(Emu(7_560_000L).toWholePoints()).isEqualTo(595L)
        // 편집기 입력 상한 1,500 mm = 54,000,000 EMU = 12,700 × 4,251 + 12,300 → 4,252.
        assertThat(Emu(54_000_000L).toWholePoints()).isEqualTo(4_252L)
        assertThat(Emu.ZERO.toWholePoints()).isEqualTo(0L)
    }

    @Test
    fun `Emu toWholePoints rejects negative EMU`() {
        assertThat(assertThrows(IllegalArgumentException::class.java) { Emu(-1L).toWholePoints() }.message)
            .isEqualTo("EMU must be non-negative: -1")
    }

    // ── 부호 있는 포인트 → EMU 반올림 ────────────────────────────────────────

    @Test
    fun `fromRoundedPoints rounds to the nearest EMU on both signs`() {
        // 오라클: pt × 12,700 을 손으로 계산한 값
        assertThat(Emu.fromRoundedPoints(1.0)).isEqualTo(Emu(12_700L))
        assertThat(Emu.fromRoundedPoints(-1.0)).isEqualTo(Emu(-12_700L))
        assertThat(Emu.fromRoundedPoints(6.292)).isEqualTo(Emu(79_908L)) // 79,908.4 → 내림
        assertThat(Emu.fromRoundedPoints(0.528)).isEqualTo(Emu(6_706L)) // 6,705.6 → 올림
        assertThat(Emu.fromRoundedPoints(-0.528)).isEqualTo(Emu(-6_706L))
        assertThat(Emu.fromRoundedPoints(-3.993)).isEqualTo(Emu(-50_711L)) // -50,711.1
        assertThat(Emu.fromRoundedPoints(0.0)).isEqualTo(Emu.ZERO)
        assertThat(Emu.fromRoundedPoints(-10_000.0)).isEqualTo(Emu(-127_000_000L))
    }

    @Test
    fun `fromRoundedPoints is symmetric about zero`() {
        for (p in listOf(0.001, 0.03937, 0.5, 1.1, 2.75, 7.7, 11.2893, 33.333333, 99.99)) {
            assertThat(Emu.fromRoundedPoints(-p)).isEqualTo(-Emu.fromRoundedPoints(p))
        }
    }

    @Test
    fun `fromRoundedPoints sends an exact half EMU away from zero`() {
        // 아래 Double 은 × 12,700 의 곱이 정확히 k + 0.5 가 된다(0.5 · 6,705.5 — IEEE 754 배정도 곱)
        assertThat(Emu.fromRoundedPoints(3.937007874015748e-05)).isEqualTo(Emu(1L))
        assertThat(Emu.fromRoundedPoints(-3.937007874015748e-05)).isEqualTo(Emu(-1L))
        assertThat(Emu.fromRoundedPoints(0.5279921259842519)).isEqualTo(Emu(6_706L))
        assertThat(Emu.fromRoundedPoints(-0.5279921259842519)).isEqualTo(Emu(-6_706L))
    }

    @Test
    fun `fromRoundedPoints rejects NaN, infinities and values beyond 10000 points`() {
        for (bad in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 10_001.0, -10_001.0)) {
            assertThrows(IllegalArgumentException::class.java) { Emu.fromRoundedPoints(bad) }
        }
    }

    // ── 상수 ────────────────────────────────────────────────────────────────

    @Test
    fun `EMU constants are the ISO IEC 29500 values`() {
        assertThat(Emu.PER_INCH).isEqualTo(914_400)
        assertThat(Emu.PER_CM).isEqualTo(360_000)
        assertThat(Emu.PER_MM).isEqualTo(36_000)
        assertThat(Emu.PER_PT).isEqualTo(12_700)
        assertThat(Pt.PER_INCH).isEqualTo(72f)
    }

    // ── 정수 산술 ───────────────────────────────────────────────────────────

    @Test
    fun `Emu arithmetic is exact Long arithmetic`() {
        assertThat(Emu(7) + Emu(5)).isEqualTo(Emu(12))
        assertThat(Emu(7) - Emu(5)).isEqualTo(Emu(2))
        assertThat(-Emu(7)).isEqualTo(Emu(-7))
        assertThat(Emu(7) * 3).isEqualTo(Emu(21))
        assertThat(Emu(7) * 3L).isEqualTo(Emu(21))
        assertThat(Emu(7) / 2).isEqualTo(Emu(3))
        assertThat(Emu(-7) / 2L).isEqualTo(Emu(-3))
        assertThat(Emu(3) < Emu(4)).isTrue()
        assertThat(Emu(4) < Emu(3)).isFalse()
        assertThat(Emu(3) <= Emu(3)).isTrue()
    }

    @Test
    fun `Px arithmetic is plain Float arithmetic`() {
        // 모두 2 진 소수로 정확한 값이라 Float 연산의 반올림이 끼지 않는다
        assertThat(Px(1.5f) + Px(2.25f)).isEqualTo(Px(3.75f))
        assertThat(Px(1.5f) - Px(2.25f)).isEqualTo(Px(-0.75f))
        assertThat(-Px(1.5f)).isEqualTo(Px(-1.5f))
        assertThat(Px(1.5f) * 2f).isEqualTo(Px(3f))
        assertThat(Px(3f) / 2f).isEqualTo(Px(1.5f))
    }

    @Test
    fun `Emu clamps and picks the smaller or larger value like Long`() {
        assertThat(Emu(-7).abs()).isEqualTo(Emu(7))
        assertThat(Emu(7).abs()).isEqualTo(Emu(7))
        assertThat(Emu(-3).coerceAtLeast(Emu(0))).isEqualTo(Emu(0))
        assertThat(Emu(5).coerceAtLeast(Emu(0))).isEqualTo(Emu(5))
        assertThat(Emu(-3).coerceIn(Emu(0), Emu(10))).isEqualTo(Emu(0))
        assertThat(Emu(13).coerceIn(Emu(0), Emu(10))).isEqualTo(Emu(10))
        assertThat(Emu(4).coerceIn(Emu(0), Emu(10))).isEqualTo(Emu(4))
        assertThat(Emu.min(Emu(3), Emu(-2))).isEqualTo(Emu(-2))
        assertThat(Emu.max(Emu(3), Emu(-2))).isEqualTo(Emu(3))
    }

    @Test
    fun `Emu coerceIn rejects an empty range like Long`() {
        val thrown = assertThrows(IllegalArgumentException::class.java) { Emu(4).coerceIn(Emu(10), Emu(0)) }
        assertThat(thrown).hasMessageThat().contains("empty range")
    }

    @Test
    fun `Pt divides by a Float like Float`() {
        assertThat(Pt(5f) / 2f).isEqualTo(Pt(2.5f))
    }

    @Test
    fun `Pt multiplies by a Float and adds like Float`() {
        assertThat(Pt(15f) * 2f).isEqualTo(Pt(30f))
        assertThat(Pt(2f) + Pt(6f)).isEqualTo(Pt(8f))
        // float32 곱 0.1f × 3f 는 0x3E99999A(= 0.3f)다 — 배정도 0.1 × 3 이 0.3 과 다른 것과 달리 Float 한 번 반올림이다
        assertThat((Pt(0.1f) * 3f).value.toRawBits()).isEqualTo(0x3E99999A)
    }

    @Test
    fun `Emu coerceAtMost lowers to the maximum like Long`() {
        assertThat(Emu(7).coerceAtMost(Emu(5))).isEqualTo(Emu(5))
        assertThat(Emu(-3).coerceAtMost(Emu(5))).isEqualTo(Emu(-3))
    }

    @Test
    fun `Px max and min pick like Float max and min including NaN`() {
        assertThat(Px.max(Px(1.5f), Px(-2f))).isEqualTo(Px(1.5f))
        assertThat(Px.min(Px(1.5f), Px(-2f))).isEqualTo(Px(-2f))
        // kotlin.math.max · min 처럼 NaN 이 하나라도 있으면 NaN 이다
        assertThat(Px.max(Px(Float.NaN), Px(1f)).value.isNaN()).isTrue()
        assertThat(Px.min(Px(1f), Px(Float.NaN)).value.isNaN()).isTrue()
    }

    @Test
    fun `OptionalEmu tells a present value from none`() {
        val present: OptionalEmu = OptionalEmu.Some(Emu(12_700))
        val absent: OptionalEmu = OptionalEmu.None

        assertThat(present).isEqualTo(OptionalEmu.Some(Emu(12_700)))
        assertThat(present).isNotEqualTo(OptionalEmu.Some(Emu(12_701)))
        assertThat(absent).isNotEqualTo(present)
        assertThat((present as OptionalEmu.Some).value).isEqualTo(Emu(12_700))
    }

    @Test
    fun `toString writes the wrapped number like the primitive`() {
        assertThat(Emu(-12_700L).toString()).isEqualTo("-12700")
        assertThat(Px(1.5f).toString()).isEqualTo("1.5")
        assertThat(Pt(2f).toString()).isEqualTo("2.0")
        // 성분이 값 타입인 data class 의 문자열도 원시 필드일 때와 같은 꼴이다
        assertThat(RectEMU(Emu(1L), Emu(-2L), Emu(3L), Emu(4L)).toString()).isEqualTo("RectEMU(left=1, top=-2, right=3, bottom=4)")
    }
}
