package com.starpiece.typen.presentation.compose.screens.model

import androidx.compose.ui.geometry.Offset
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.PageId
import com.starpiece.typen.domain.editor.SelectionEdge
import org.junit.Test
import com.starpiece.typen.document.Px

/**
 * [selectionHandleAnchors] · [selectionHandleCircleCenter] 순수 단위 가드. 기대값은 사전
 * 손계산으로 확정한 리터럴이다 — `bottomLeft`/`bottomRight`/`centerY` 산식을 다시 세워 기대값을
 * 만드는 것을 금지한다(replica 차단).
 */
class SelectionHandleGeometryTest {

    /**
     * 두 rect(같은 page) — 시작 anchor 는 첫 rect 의 좌하단(1000,3000), 끝 anchor 는 마지막
     * rect 의 우하단(3000,4000). 첫 rect `left=1000, top=2000, bottom=3000` → centerY=2500 →
     * startFocusRef=(1000,2500). 마지막 rect `right=3000, top=3000, bottom=4000` →
     * centerY=3500 → endFocusRef=(3000,3500)(손계산).
     */
    @Test
    fun `two rects on same page yield bottomLeft start, bottomRight end and center-y focus refs`() {
        val pageId = PageId("page-1")
        val first = RectEMU(left = Emu(1000L), top = Emu(2000L), right = Emu(5000L), bottom = Emu(3000L))
        val last = RectEMU(left = Emu(1000L), top = Emu(3000L), right = Emu(3000L), bottom = Emu(4000L))

        val result = selectionHandleAnchors(listOf(PageAnchoredRect(pageId, first), PageAnchoredRect(pageId, last)))

        assertThat(result).isNotNull()
        val anchors = requireNotNull(result)
        assertThat(anchors.start.point.x).isEqualTo(Emu(1000L))
        assertThat(anchors.start.point.y).isEqualTo(Emu(3000L))
        assertThat(anchors.end.point.x).isEqualTo(Emu(3000L))
        assertThat(anchors.end.point.y).isEqualTo(Emu(4000L))
        assertThat(anchors.startFocusRef.point.x).isEqualTo(Emu(1000L))
        assertThat(anchors.startFocusRef.point.y).isEqualTo(Emu(2500L))
        assertThat(anchors.endFocusRef.point.x).isEqualTo(Emu(3000L))
        assertThat(anchors.endFocusRef.point.y).isEqualTo(Emu(3500L))
    }

    /**
     * 서로 다른 pageId 의 rect 2개 — 시작 anchor 의 pageId 는 첫 원소를, 끝 anchor 의 pageId
     * 는 마지막 원소를 승계한다(둘이 다름을 관측).
     */
    @Test
    fun `two rects on different pages carry first page for start anchor and last page for end anchor`() {
        val firstPage = PageId("page-1")
        val lastPage = PageId("page-2")
        val first = RectEMU(left = Emu(1000L), top = Emu(2000L), right = Emu(5000L), bottom = Emu(3000L))
        val last = RectEMU(left = Emu(1000L), top = Emu(3000L), right = Emu(3000L), bottom = Emu(4000L))

        val result = selectionHandleAnchors(
            listOf(PageAnchoredRect(firstPage, first), PageAnchoredRect(lastPage, last))
        )

        assertThat(result).isNotNull()
        val anchors = requireNotNull(result)
        assertThat(anchors.start.pageId).isEqualTo(firstPage)
        assertThat(anchors.end.pageId).isEqualTo(lastPage)
        assertThat(anchors.start.pageId).isNotEqualTo(anchors.end.pageId)
    }

    /**
     * 빈 목록 — anchor 를 산출할 fragment 가 없으므로 `null`(핸들 미표출).
     */
    @Test
    fun `empty list yields null`() {
        assertThat(selectionHandleAnchors(emptyList())).isNull()
    }

    /**
     * `circleCenter((100,200), Start, 50)` == `(75,225)` — Start 는 anchor 의 왼쪽 위로
     * 반지름(25)만큼 이동.
     */
    @Test
    fun `circleCenter for Start moves left and up by radius from anchor`() {
        val center = selectionHandleCircleCenter(Offset(100f, 200f), SelectionEdge.Start, Px(50f))

        assertThat(center.x).isWithin(0.001f).of(75f)
        assertThat(center.y).isWithin(0.001f).of(225f)
    }

    /**
     * `circleCenter((100,200), End, 50)` == `(125,225)` — End 는 anchor 의 오른쪽 위로
     * 반지름(25)만큼 이동.
     */
    @Test
    fun `circleCenter for End moves right and up by radius from anchor`() {
        val center = selectionHandleCircleCenter(Offset(100f, 200f), SelectionEdge.End, Px(50f))

        assertThat(center.x).isWithin(0.001f).of(125f)
        assertThat(center.y).isWithin(0.001f).of(225f)
    }
}
