package com.starpiece.typen.core.rendering.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * 단위 테스트 — [ImageDownscale] 의 목표 크기 · 표본 배율.
 *
 * 기대값은 손 계산한 리터럴이다. 목표 크기는 축척 `min(2048 / 폭, 2048 / 높이)` 를 단정도로 구해 각 변에 곱한 뒤 버린
 * 값이고, 표본 배율은 `원본 / 배율`(정수 나눗셈)의 두 변이 모두 목표 이상인 가장 큰 2 의 거듭제곱이다.
 */
class ImageDownscaleTest {

    private fun target(w: Int, h: Int, max: Int = ImageDownscale.MAX_DIMENSION) =
        ImageDownscale.targetSize(PixelSize(w, h), max)

    @Test
    fun `목표 크기 - 긴 변이 상한을 넘으면 비율을 지켜 긴 변을 상한으로`() {
        assertEquals(PixelSize(2048, 1365), target(2100, 1400))
        assertEquals(PixelSize(2048, 1228), target(5000, 3000))
        assertEquals(PixelSize(2048, 1536), target(4000, 3000))
        assertEquals(PixelSize(2048, 1536), target(8000, 6000))
        assertEquals(PixelSize(1536, 2048), target(3000, 4000))
        assertEquals(PixelSize(2048, 1498), target(4100, 3000))
    }

    /**
     * 2048 / 2213 의 단정도 값에 2213 을 곱하면 2048 보다 아주 조금 작아 버림이 2047 이 된다 — 긴 변이 상한보다 1 작아도
     * 상한 이하는 지킨다. 배치 크기와 디코드 크기가 같은 산술을 쓰므로 둘 다 이 값이다.
     */
    @Test
    fun `목표 크기 - 단정도 곱이 상한 바로 아래면 긴 변은 상한보다 1 작다`() {
        assertEquals(PixelSize(2047, 925), target(2213, 1000))
    }

    @Test
    fun `목표 크기 - 상한 이하는 그대로`() {
        assertEquals(PixelSize(2048, 2048), target(2048, 2048))
        assertEquals(PixelSize(1, 1), target(1, 1))
    }

    @Test
    fun `목표 크기 - 짧은 변은 최소 1`() {
        assertEquals(PixelSize(2048, 1), target(10000, 1))
    }

    @Test
    fun `목표 크기 - 다른 상한`() {
        assertEquals(PixelSize(512, 384), target(4000, 3000, max = 512))
    }

    @Test
    fun `목표 크기 - 상한 0 은 거부`() {
        assertThrows(IllegalArgumentException::class.java) { target(10, 10, max = 0) }
    }

    @Test
    fun `표본 배율`() {
        assertEquals(1, ImageDownscale.sampleSize(PixelSize(4000, 3000), PixelSize(2048, 1536)))
        assertEquals(2, ImageDownscale.sampleSize(PixelSize(8000, 6000), PixelSize(2048, 1536)))
        assertEquals(2, ImageDownscale.sampleSize(PixelSize(4096, 3072), PixelSize(2048, 1536)))
        assertEquals(2, ImageDownscale.sampleSize(PixelSize(4100, 3000), PixelSize(2048, 1498)))
        assertEquals(8, ImageDownscale.sampleSize(PixelSize(16384, 12288), PixelSize(2048, 1536)))
        assertEquals(1, ImageDownscale.sampleSize(PixelSize(2000, 1000), PixelSize(2000, 1000)))
    }

    @Test
    fun `픽셀 크기 0 은 거부`() {
        assertThrows(IllegalArgumentException::class.java) { PixelSize(0, 1) }
    }
}
