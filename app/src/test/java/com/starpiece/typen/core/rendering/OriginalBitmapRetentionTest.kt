package com.starpiece.typen.core.rendering

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.domain.testing.createPermanentPage
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.viewport.RangePx
import org.junit.Test

/**
 * 편집 화면의 원본 비트맵 보존 범위 — 가시 페이지의 이미지 전부 + 화면 주축 구간을 양쪽으로 화면 1 개만큼 넓힌 띠에
 * 표시 범위(회전 반영)가 걸친 이미지.
 *
 * dpi 72 라 1 px = 12,700 EMU 다. 화면 주축 구간 [1000, 2000] px → 띠 [0, 3000] px. 페이지 원점과 이미지 위치는 px 리터럴로
 * 두고 EMU 는 × 12,700 으로 적는다.
 */
class OriginalBitmapRetentionTest {

    private val dpi = 72f

    @Test
    fun `띠는 화면 구간을 양쪽으로 화면 주축 길이만큼 넓힌다`() {
        assertThat(retentionBand(RangePx(Px(1000f), Px(2000f)))).isEqualTo(RangePx(Px(0f), Px(3000f)))
    }

    @Test
    fun `세로 축 - 가시 페이지의 화면 밖 이미지와 띠 안 이웃 페이지 이미지는 보존하고 띠 밖은 뺀다`() {
        val offScreen = image("off-screen", mainStartPx = 1500, mainEndPx = 1600, axis = PageFlowAxis.VERTICAL)
        val inBand = image("in-band", mainStartPx = 100, mainEndPx = 300, axis = PageFlowAxis.VERTICAL)
        val outOfBand = image("out-of-band", mainStartPx = 300, mainEndPx = 400, axis = PageFlowAxis.VERTICAL)
        val visible = viewport("p1", listOf(offScreen), PointPx(Px(0f), Px(1000f)))
        val next = viewport("p2", listOf(inBand, outOfBand), PointPx(Px(0f), Px(2800f)))

        val keys = originalBitmapRetentionKeys(listOf(visible), listOf(visible, next), RangePx(Px(0f), Px(3000f)), PageFlowAxis.VERTICAL, dpi)

        assertThat(keys).containsExactly(offScreen.body, inBand.body)
    }

    @Test
    fun `세로 축 - 가시 페이지의 이미지는 띠 밖이어도 보존한다`() {
        // 가시 페이지 p1(원점 1000)의 page-local 2500 ~ 2600 px → content 3500 ~ 3600 — 띠 끝 3000 밖이다.
        val beyondBand = image("beyond-band", mainStartPx = 2500, mainEndPx = 2600, axis = PageFlowAxis.VERTICAL)
        val visible = viewport("p1", listOf(beyondBand), PointPx(Px(0f), Px(1000f)))

        val keys = originalBitmapRetentionKeys(listOf(visible), listOf(visible), RangePx(Px(0f), Px(3000f)), PageFlowAxis.VERTICAL, dpi)

        assertThat(keys).containsExactly(beyondBand.body)
    }

    @Test
    fun `세로 축 - 회전으로 표시 범위만 띠에 걸치는 이미지도 보존한다`() {
        // 400 × 40 px, 중심 주축 350 px. 45° 회전 축 정렬 상자의 주축 반폭 = (400 + 40) × sin45° / 2 ≈ 155.6 px
        //   → 주축 194.4 ~ 505.6 px, 원점 2800 을 더하면 2994.4 ~ 3305.6 — 띠 끝 3000 에 걸친다.
        val rotated = image("rotated", mainStartPx = 330, mainEndPx = 370, axis = PageFlowAxis.VERTICAL, crossLengthPx = 400, rotation = 45f)
        val next = viewport("p2", listOf(rotated), PointPx(Px(0f), Px(2800f)))

        val keys = originalBitmapRetentionKeys(emptyList(), listOf(next), RangePx(Px(0f), Px(3000f)), PageFlowAxis.VERTICAL, dpi)

        assertThat(keys).containsExactly(rotated.body)
    }

    @Test
    fun `대조 - 회전하지 않은 같은 이미지는 띠 밖이라 뺀다`() {
        val flat = image("flat", mainStartPx = 330, mainEndPx = 370, axis = PageFlowAxis.VERTICAL, crossLengthPx = 400)
        val next = viewport("p2", listOf(flat), PointPx(Px(0f), Px(2800f)))

        val keys = originalBitmapRetentionKeys(emptyList(), listOf(next), RangePx(Px(0f), Px(3000f)), PageFlowAxis.VERTICAL, dpi)

        assertThat(keys).isEmpty()
    }

    @Test
    fun `가로 축 - 주축이 x 라도 같은 배치면 같은 키를 보존한다`() {
        val offScreen = image("h-off-screen", mainStartPx = 1500, mainEndPx = 1600, axis = PageFlowAxis.HORIZONTAL)
        val inBand = image("h-in-band", mainStartPx = 100, mainEndPx = 300, axis = PageFlowAxis.HORIZONTAL)
        val outOfBand = image("h-out-of-band", mainStartPx = 300, mainEndPx = 400, axis = PageFlowAxis.HORIZONTAL)
        val visible = viewport("h1", listOf(offScreen), PointPx(Px(1000f), Px(0f)))
        val next = viewport("h2", listOf(inBand, outOfBand), PointPx(Px(2800f), Px(0f)))

        val keys = originalBitmapRetentionKeys(listOf(visible), listOf(visible, next), RangePx(Px(0f), Px(3000f)), PageFlowAxis.HORIZONTAL, dpi)

        assertThat(keys).containsExactly(offScreen.body, inBand.body)
    }

    private fun viewport(id: String, overlays: List<ImageElement>, origin: PointPx): PageViewport {
        val base = createPermanentPage(id)
        val page = PermanentPage(id = PageId(id), pageSettings = base.pageSettings, overlays = overlays, flow = base.flow)
        return PageViewport(page = page, pageOriginContentPx = origin)
    }

    /** 주축 [mainStartPx] ~ [mainEndPx], 교차축 0 ~ [crossLengthPx] (page-local px) 의 이미지. */
    private fun image(
        name: String,
        mainStartPx: Int,
        mainEndPx: Int,
        axis: PageFlowAxis,
        crossLengthPx: Int = 100,
        rotation: Float = 0f,
    ): ImageElement {
        val main = mainStartPx * EMU_PER_PX to mainEndPx * EMU_PER_PX
        val cross = 0L to crossLengthPx * EMU_PER_PX
        val bounds = when (axis) {
            PageFlowAxis.VERTICAL -> RectEMU(left = Emu(cross.first), top = Emu(main.first), right = Emu(cross.second), bottom = Emu(main.second))
            PageFlowAxis.HORIZONTAL -> RectEMU(left = Emu(main.first), top = Emu(cross.first), right = Emu(main.second), bottom = Emu(cross.second))
        }
        return testImage(
            id = ElementId("image-$name"),
            bounds = bounds,
            zOrder = 0,
            media = testMedia("media/img-retention-$name.png"),
            mimeType = "image/png",
            transform = ElementTransform(rotation = rotation),
        )
    }

    private companion object {
        /** dpi 72 에서 1 px 의 EMU — 914,400 / 72. */
        const val EMU_PER_PX = 12_700L
    }
}
