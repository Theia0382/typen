package com.starpiece.typen.domain.image

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement

/**
 * [ImagePlacement] 단위 테스트 — 이미지 원본 크기 환산과 삽입 사각형 산식.
 *
 * 페이지는 A4 세로 (0, 0)-(7,560,000, 10,692,000) EMU, 본문 영역은 기본 여백 40 mm 를 뺀
 * (1,440,000, 1,440,000)-(6,120,000, 9,252,000) EMU(폭 4,680,000 · 높이 7,812,000)다. 기대값은 전부
 * 산식과 독립으로 손 계산한 리터럴이다(맞춤은 정수 교차곱·버림, 중심은 정수 나눗셈).
 *
 * 검증 항목:
 * 1. [ImagePlacement.place] — 폭 제한 맞춤 · 높이 제한 맞춤 · 확대 없음 · 본문과 같은 크기 무축소 ·
 *    극단 비율의 최소 1 EMU 와 홀수 폭 중심 · 맞춤 버림이 0 이 되는 축의 최소 1 EMU(폭 제한 · 높이 제한) ·
 *    네 변 밀어 넣기(좌상단 · 우하단 · 문서 위 밖 · 문서 아래 밖)
 * 2. [ImagePlacement.naturalSize] — Float 환산 뒤 버림(정확한 몫의 버림과 다른 경우 포함)
 * 3. 입력 계약 위반은 예외
 */
class ImagePlacementTest : BaseTest() {

    private val a4 = RectEMU(Emu(0L), Emu(0L), Emu(7_560_000L), Emu(10_692_000L))
    private val a4Content = RectEMU(Emu(1_440_000L), Emu(1_440_000L), Emu(6_120_000L), Emu(9_252_000L))
    private val a4Center = PointEMU(Emu(3_780_000L), Emu(5_346_000L))

    private fun origin(width: Long, height: Long) = RectEMU(Emu(0L), Emu(0L), Emu(width), Emu(height))

    // ========================================================================
    // place — 본문 맞춤
    // ========================================================================

    @Test
    fun `place - 폭이 제한 축이면 폭을 본문 폭에 맞추고 높이는 같은 비율로 줄인다`() {
        // 6,000,000×4,500,000 → 4,680,000×3,510,000, 중심 (3,780,000, 5,346,000)
        val placed = ImagePlacement.place(origin(6_000_000L, 4_500_000L), a4Center, a4, a4Content, placement = DefaultElementPagePlacement())

        assertThat(placed).isEqualTo(RectEMU(Emu(1_440_000L), Emu(3_591_000L), Emu(6_120_000L), Emu(7_101_000L)))
    }

    @Test
    fun `place - 높이가 제한 축이면 높이를 본문 높이에 맞추고 폭은 같은 비율로 줄인다`() {
        // 2,000,000×10,000,000 → 1,562,400×7,812,000
        val placed = ImagePlacement.place(origin(2_000_000L, 10_000_000L), a4Center, a4, a4Content, placement = DefaultElementPagePlacement())

        assertThat(placed).isEqualTo(RectEMU(Emu(2_998_800L), Emu(1_440_000L), Emu(4_561_200L), Emu(9_252_000L)))
    }

    @Test
    fun `place - 본문과 같은 크기는 줄이지 않는다`() {
        val placed = ImagePlacement.place(origin(4_680_000L, 7_812_000L), a4Center, a4, a4Content, placement = DefaultElementPagePlacement())

        assertThat(placed).isEqualTo(RectEMU(Emu(1_440_000L), Emu(1_440_000L), Emu(6_120_000L), Emu(9_252_000L)))
    }

    @Test
    fun `place - 극단 비율도 최소 1 EMU 를 지키고 홀수 폭의 중심은 정수 나눗셈이다`() {
        // 3,000,001×1 은 본문보다 작다 — 무축소. left = 3,780,000 − 1,500,000, top = 5,346,000 − 0
        val placed = ImagePlacement.place(origin(3_000_001L, 1L), a4Center, a4, a4Content, placement = DefaultElementPagePlacement())

        assertThat(placed).isEqualTo(RectEMU(Emu(2_280_000L), Emu(5_346_000L), Emu(5_280_001L), Emu(5_346_001L)))
    }

    @Test
    fun `place - 폭 제한 맞춤에서 버림으로 0 이 되는 높이는 1 EMU 로 올린다`() {
        // 100,000,000×1 → 폭 4,680,000, 높이 floor(1 × 4,680,000 / 100,000,000) = 0 → 1.
        // left = 3,780,000 − 2,340,000, top = 5,346,000 − 0
        val placed = ImagePlacement.place(origin(100_000_000L, 1L), a4Center, a4, a4Content, placement = DefaultElementPagePlacement())

        assertThat(placed).isEqualTo(RectEMU(Emu(1_440_000L), Emu(5_346_000L), Emu(6_120_000L), Emu(5_346_001L)))
    }

    @Test
    fun `place - 높이 제한 맞춤에서 버림으로 0 이 되는 폭은 1 EMU 로 올린다`() {
        // 1×100,000,000 → 높이 7,812,000, 폭 floor(1 × 7,812,000 / 100,000,000) = 0 → 1.
        // left = 3,780,000 − 0, top = 5,346,000 − 3,906,000
        val placed = ImagePlacement.place(origin(1L, 100_000_000L), a4Center, a4, a4Content, placement = DefaultElementPagePlacement())

        assertThat(placed).isEqualTo(RectEMU(Emu(3_780_000L), Emu(1_440_000L), Emu(3_780_001L), Emu(9_252_000L)))
    }

    // ========================================================================
    // place — 페이지 안으로 밀어 넣기
    // ========================================================================

    @Test
    fun `place - 작은 이미지는 확대하지 않고 좌상단 밖이면 페이지 모서리에 붙인다(여백 안 허용)`() {
        // 중심 (100,000, 100,000) → (−400,000, −300,000)-(600,000, 500,000) → 두 축 모두 페이지 변으로
        val placed = ImagePlacement.place(origin(1_000_000L, 800_000L), PointEMU(Emu(100_000L), Emu(100_000L)), a4, a4Content, placement = DefaultElementPagePlacement())

        assertThat(placed).isEqualTo(RectEMU(Emu(0L), Emu(0L), Emu(1_000_000L), Emu(800_000L)))
    }

    @Test
    fun `place - 우하단 밖이면 오른쪽 변과 아래쪽 변에 붙인다`() {
        // 중심 (7,500,000, 10,600,000) → (7,000,000, 10,200,000)-(8,000,000, 11,000,000)
        val placed = ImagePlacement.place(origin(1_000_000L, 800_000L), PointEMU(Emu(7_500_000L), Emu(10_600_000L)), a4, a4Content, placement = DefaultElementPagePlacement())

        assertThat(placed).isEqualTo(RectEMU(Emu(6_560_000L), Emu(9_892_000L), Emu(7_560_000L), Emu(10_692_000L)))
    }

    @Test
    fun `place - 중심이 페이지 위 밖이면 세로만 위쪽 변에 붙고 가로는 중심을 따른다`() {
        // 중심 (1,000,000, −635,000) → (500,000, −1,035,000)-(1,500,000, −235,000) → 세로만 +1,035,000
        val placed = ImagePlacement.place(origin(1_000_000L, 800_000L), PointEMU(Emu(1_000_000L), Emu(-635_000L)), a4, a4Content, placement = DefaultElementPagePlacement())

        assertThat(placed).isEqualTo(RectEMU(Emu(500_000L), Emu(0L), Emu(1_500_000L), Emu(800_000L)))
    }

    @Test
    fun `place - 중심이 페이지 아래 밖이면 세로만 아래쪽 변에 붙고 가로는 중심을 따른다`() {
        // 중심 (1,000,000, 11,000,000) → (500,000, 10,600,000)-(1,500,000, 11,400,000) → 세로만 −708,000
        val placed = ImagePlacement.place(origin(1_000_000L, 800_000L), PointEMU(Emu(1_000_000L), Emu(11_000_000L)), a4, a4Content, placement = DefaultElementPagePlacement())

        assertThat(placed).isEqualTo(RectEMU(Emu(500_000L), Emu(9_892_000L), Emu(1_500_000L), Emu(10_692_000L)))
    }

    // ========================================================================
    // naturalSize
    // ========================================================================

    @Test
    fun `naturalSize - 고정 96 dpi 로 환산한 원점 사각형이다`() {
        // 96 dpi = 914,400 ÷ 96 = 9,525 EMU/px. 300 × 9,525 = 2,857,500, 200 × 9,525 = 1,905,000.
        assertThat(ImagePlacement.naturalSize(300, 200)).isEqualTo(RectEMU(Emu(0L), Emu(0L), Emu(2_857_500L), Emu(1_905_000L)))
        // 2048 × 9,525 = 19,507,200 (2²⁴ 초과지만 짝수라 단정도로 정확), 1536 × 9,525 = 14,630,400.
        assertThat(ImagePlacement.naturalSize(2048, 1536)).isEqualTo(RectEMU(Emu(0L), Emu(0L), Emu(19_507_200L), Emu(14_630_400L)))
    }

    @Test
    fun `naturalSize - 1 px 는 축마다 9,525 EMU 다`() {
        assertThat(ImagePlacement.naturalSize(1, 1)).isEqualTo(RectEMU(Emu(0L), Emu(0L), Emu(9_525L), Emu(9_525L)))
    }

    @Test
    fun `naturalSize - 환산은 Float 곱 뒤 버림이라 2의 24제곱을 넘는 홀수 곱은 단정도 반올림 값이다`() {
        // 2,047 × 9,525 = 19,497,675 (홀수, 2²⁴ 초과) — 단정도 격자 간격 2 에서 짝수 가수 쪽 19,497,676 으로 반올림된다.
        // 2,046 × 9,525 = 19,488,150 (짝수) 은 정확하다.
        assertThat(ImagePlacement.naturalSize(2047, 2046)).isEqualTo(RectEMU(Emu(0L), Emu(0L), Emu(19_497_676L), Emu(19_488_150L)))
    }

    // ========================================================================
    // 입력 계약
    // ========================================================================

    @Test
    fun `naturalSize - 픽셀이 1 미만이면 예외다`() {
        assertThrows(IllegalArgumentException::class.java) { ImagePlacement.naturalSize(0, 10) }
        assertThrows(IllegalArgumentException::class.java) { ImagePlacement.naturalSize(10, 0) }
    }

    @Test
    fun `place - 폭이나 높이가 1 EMU 미만인 원본 크기와 본문 영역은 예외다`() {
        assertThrows(IllegalArgumentException::class.java) {
            ImagePlacement.place(origin(0L, 800_000L), a4Center, a4, a4Content, placement = DefaultElementPagePlacement())
        }
        assertThrows(IllegalArgumentException::class.java) {
            ImagePlacement.place(origin(1_000_000L, 0L), a4Center, a4, a4Content, placement = DefaultElementPagePlacement())
        }
        assertThrows(IllegalArgumentException::class.java) {
            ImagePlacement.place(origin(1_000_000L, 800_000L), a4Center, a4, RectEMU(Emu(1_440_000L), Emu(1_440_000L), Emu(1_440_000L), Emu(9_252_000L)), placement = DefaultElementPagePlacement())
        }
        assertThrows(IllegalArgumentException::class.java) {
            ImagePlacement.place(origin(1_000_000L, 800_000L), a4Center, a4, RectEMU(Emu(1_440_000L), Emu(1_440_000L), Emu(6_120_000L), Emu(1_440_000L)), placement = DefaultElementPagePlacement())
        }
    }

    @Test
    fun `place - 원점 사각형이 아닌 원본 크기는 예외다`() {
        assertThrows(IllegalArgumentException::class.java) {
            ImagePlacement.place(RectEMU(Emu(10L), Emu(0L), Emu(1_000_010L), Emu(800_000L)), a4Center, a4, a4Content, placement = DefaultElementPagePlacement())
        }
    }

    @Test
    fun `place - 본문 영역이 페이지 밖으로 나가면 페이지 안 부분에 맞춘다`() {
        // 왼쪽 여백이 음수인 본문 (−1,000,000, 1,440,000)-(6,120,000, 9,252,000) → 맞춤 기준은
        // (0, 1,440,000)-(6,120,000, 9,252,000), 폭 6,120,000. 7,000,000×1,000,000 은 폭 제한:
        // 6,120,000 × floor(1,000,000 × 6,120,000 / 7,000,000) = 874,285.
        // left = 3,780,000 − 3,060,000, top = 5,346,000 − 437,142
        val negativeLeftMargin = RectEMU(Emu(-1_000_000L), Emu(1_440_000L), Emu(6_120_000L), Emu(9_252_000L))
        val placed = ImagePlacement.place(origin(7_000_000L, 1_000_000L), a4Center, a4, negativeLeftMargin, placement = DefaultElementPagePlacement())

        assertThat(placed).isEqualTo(RectEMU(Emu(720_000L), Emu(4_908_858L), Emu(6_840_000L), Emu(5_783_143L)))
    }

    @Test
    fun `place - 페이지 안에 본문 영역이 없으면 페이지 전체에 맞춘다`() {
        // 본문 (−5,000,000, 1,440,000)-(−4,000,000, 9,252,000) 은 페이지와 겹치지 않는다 → 기준 = A4 전체.
        // 8,000,000×800,000 은 A4 폭 제한: 7,560,000 × floor(800,000 × 7,560,000 / 8,000,000) = 756,000.
        // left = 3,780,000 − 3,780,000, top = 5,346,000 − 378,000
        val outsideContent = RectEMU(Emu(-5_000_000L), Emu(1_440_000L), Emu(-4_000_000L), Emu(9_252_000L))
        val placed = ImagePlacement.place(origin(8_000_000L, 800_000L), a4Center, a4, outsideContent, placement = DefaultElementPagePlacement())

        assertThat(placed).isEqualTo(RectEMU(Emu(0L), Emu(4_968_000L), Emu(7_560_000L), Emu(5_724_000L)))
    }
}
