package com.starpiece.docunote.presentation.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx
import org.junit.Test

/**
 * [pageLocalToContentPx] · [pageLocalRectToContentPx] 순수 단위 가드. 기대값은 사전 손계산으로 확정한
 * 리터럴이다 — `emuToPixel` 산식을 다시 세워 기대값을 만드는 것을 금지한다(replica 차단).
 *
 * 손계산 근거: 1 inch = 914,400 EMU. dpi 160 에서 914,400 EMU = 160 px, 457,200 EMU = 80 px.
 * dpi 320 에서 914,400 EMU = 320 px, 1,828,800 EMU = 640 px. 모두 float32 로 정확히 표현된다.
 *
 * | 케이스 | 입력 | 기대 |
 * |---|---|---|
 * | 음수 점 | `(-914_400, 457_200)`, 원점 `(10, 20)`, dpi 160 | `(-150, 100)` |
 * | 인접 양수 점 | `(914_400, 457_200)`, 같은 원점 · dpi | `(170, 100)` |
 * | 사각형 | `(0, 0)-(914_400, 1_828_800)`, 원점 `(5, -3)`, dpi 320 | `(5, -3)-(325, 637)` |
 * | page 왼쪽 · 위 밖 사각형 | `(-457_200, -914_400)-(0, 0)`, 원점 `(100, 200)`, dpi 160 | `(20, 40)-(100, 200)` |
 */
class PageLocalContentConversionsTest {

    /** 음수 page-local 점을 자르거나 거부하지 않고 원점 위에 놓는다 — 인접 양수 점은 x 만 320 px 다르다. */
    @Test
    fun `negative page-local point is placed on the page origin without clamping`() {
        val origin = PointPx(10f, 20f)

        assertThat(pageLocalToContentPx(PointEMU(-914_400L, 457_200L), origin, dpi = 160f))
            .isEqualTo(PointPx(-150f, 100f))
        assertThat(pageLocalToContentPx(PointEMU(914_400L, 457_200L), origin, dpi = 160f))
            .isEqualTo(PointPx(170f, 100f))
    }

    /** 네 변을 같은 원점 · dpi 로 환산한다 — 원점의 음수 성분도 그대로 더해진다. */
    @Test
    fun `rect edges are each converted and offset by the page origin`() {
        val rect = RectEMU(left = 0L, top = 0L, right = 914_400L, bottom = 1_828_800L)

        assertThat(pageLocalRectToContentPx(rect, PointPx(5f, -3f), dpi = 320f))
            .isEqualTo(RectPx(5f, -3f, 325f, 637f))
    }

    /** owner page 왼쪽 · 위로 돌출한 사각형 — 변이 원점보다 왼쪽 · 위에 놓인다. */
    @Test
    fun `rect protruding left and above the page keeps its negative extent`() {
        val rect = RectEMU(left = -457_200L, top = -914_400L, right = 0L, bottom = 0L)

        assertThat(pageLocalRectToContentPx(rect, PointPx(100f, 200f), dpi = 160f))
            .isEqualTo(RectPx(20f, 40f, 100f, 200f))
    }

    /**
     * content px 사각형에서 원점을 빼 page-local px 로 — 원점의 음수 성분 · page 밖(음수) 변을 그대로 둔다. 원점 (5, −3) ·
     * 사각형 (−20, 7)-(325, 637) → (−25, 10)-(320, 640) (손계산).
     */
    @Test
    fun `content rect is moved onto the page by subtracting the page origin`() {
        assertThat(contentRectToPageLocalPx(RectPx(-20f, 7f, 325f, 637f), PointPx(5f, -3f)))
            .isEqualTo(RectPx(-25f, 10f, 320f, 640f))
    }

    /** [pageLocalRectToContentPx] 의 위치 몫과 서로 되돌린다 — 같은 원점으로 놓았다 빼면 page-local px 가 돌아온다. */
    @Test
    fun `content rect to page-local reverses the page origin offset`() {
        val origin = PointPx(100f, 200f)
        val content = pageLocalRectToContentPx(RectEMU(-457_200L, -914_400L, 0L, 0L), origin, dpi = 160f)

        assertThat(contentRectToPageLocalPx(content, origin)).isEqualTo(RectPx(-80f, -160f, 0f, 0f))
    }
}
