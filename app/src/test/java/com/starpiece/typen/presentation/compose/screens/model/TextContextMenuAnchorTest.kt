package com.starpiece.typen.presentation.compose.screens.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.PageId
import org.junit.Test
import com.starpiece.typen.document.Emu

/**
 * [textContextMenuAnchors] 순수 단위 가드. 기대값은 사전 손계산으로 확정한 리터럴이다 —
 * `topCenter`/`bottomCenter`/[TEXT_CONTEXT_MENU_ANCHOR_GAP_EMU] 산식을 다시 세워 기대값을 만드는 것을
 * 금지한다(replica 차단).
 *
 * | 케이스 | 입력 | 기대 |
 * |---|---|---|
 * | 단일 rect(여유 0) | rect 1개 | 상단 = `topCenter - (0, gap)`, 하단 = `bottomCenter + (0, gap)`, 둘 다 같은 pageId |
 * | 다중 rect(서로 다른 pageId) | 첫/마지막 pageId 상이한 rect 2개 | 상단 anchor 의 pageId = 첫 원소, 하단 anchor 의 pageId = 마지막 원소 |
 * | 빈 목록 | `emptyList()` | `null` |
 * | 하단 여유 | rect 1개 + `bottomClearanceEmu = 165_735` | 상단 불변, 하단 = `bottomCenter + (0, gap + 165_735)` |
 * | 음수 여유 | `bottomClearanceEmu = -1` | `IllegalArgumentException` |
 *
 * 화면 px → page-local EMU 여유 환산 자체의 가드는
 * `TransformStateScreenLengthTest` 가 전담한다.
 *
 * @see textContextMenuAnchors
 */
class TextContextMenuAnchorTest {

    /**
     * 단일 rect — 상단 anchor 는 `topCenter` 에서 gap 만큼 위, 하단 anchor 는 `bottomCenter` 에서
     * gap 만큼 아래. `left=100_000, top=200_000, right=300_000, bottom=250_000` →
     * `topCenter=(200_000, 200_000)`, `bottomCenter=(200_000, 250_000)` (손계산).
     * `TEXT_CONTEXT_MENU_ANCHOR_GAP_EMU = 72_000` 이므로 기대값은
     * 상단 `(200_000, 128_000)`, 하단 `(200_000, 322_000)`.
     */
    @Test
    fun `single rect yields topCenter minus gap and bottomCenter plus gap on same page`() {
        val pageId = PageId("page-1")
        val rect = RectEMU(left = Emu(100_000L), top = Emu(200_000L), right = Emu(300_000L), bottom = Emu(250_000L))

        val result = textContextMenuAnchors(listOf(PageAnchoredRect(pageId, rect)), bottomClearanceEmu = Emu(0L))

        assertThat(result).isNotNull()
        val (top, bottom) = requireNotNull(result)
        assertThat(top.pageId).isEqualTo(pageId)
        assertThat(top.point.x).isEqualTo(Emu(200_000L))
        assertThat(top.point.y).isEqualTo(Emu(128_000L))
        assertThat(bottom.pageId).isEqualTo(pageId)
        assertThat(bottom.point.x).isEqualTo(Emu(200_000L))
        assertThat(bottom.point.y).isEqualTo(Emu(322_000L))
    }

    /**
     * 하단 여유 — 같은 단일 rect 에 `bottomClearanceEmu = 165_735`(29 dp 를 배율 1·mdpi 로 환산한
     * 값, 손계산 29 × 5,715)를 더하면 하단 anchor 만 `322_000 + 165_735 = 487_735` 로 내려가고
     * 상단 anchor 는 `(200_000, 128_000)` 그대로다.
     */
    @Test
    fun `bottom clearance lowers only the bottom anchor`() {
        val pageId = PageId("page-1")
        val rect = RectEMU(left = Emu(100_000L), top = Emu(200_000L), right = Emu(300_000L), bottom = Emu(250_000L))

        val result = textContextMenuAnchors(listOf(PageAnchoredRect(pageId, rect)), bottomClearanceEmu = Emu(165_735L))

        assertThat(result).isNotNull()
        val (top, bottom) = requireNotNull(result)
        assertThat(top.point.x).isEqualTo(Emu(200_000L))
        assertThat(top.point.y).isEqualTo(Emu(128_000L))
        assertThat(bottom.point.x).isEqualTo(Emu(200_000L))
        assertThat(bottom.point.y).isEqualTo(Emu(487_735L))
    }

    /** 음수 여유는 인자 계약 위반 — 상단 anchor 쪽으로 메뉴를 끌어올리는 오용을 막는다. */
    @Test(expected = IllegalArgumentException::class)
    fun `negative bottom clearance is rejected`() {
        val pageId = PageId("page-1")
        val rect = RectEMU(left = Emu(100_000L), top = Emu(200_000L), right = Emu(300_000L), bottom = Emu(250_000L))

        textContextMenuAnchors(listOf(PageAnchoredRect(pageId, rect)), bottomClearanceEmu = Emu(-1L))
    }

    /**
     * 서로 다른 pageId 의 rect 2개 — 상단 anchor 의 pageId 는 첫 원소("page-1")를, 하단 anchor 의
     * pageId 는 마지막 원소("page-2")를 승계한다. 첫 rect `topCenter=(200_000, 200_000)` → 상단
     * `(200_000, 128_000)`. 마지막 rect `left=50_000, top=900_000, right=650_000, bottom=950_000` →
     * `bottomCenter=(350_000, 950_000)`(손계산) → 하단 `(350_000, 1_022_000)`.
     */
    @Test
    fun `two rects on different pages carry first page for top anchor and last page for bottom anchor`() {
        val firstPage = PageId("page-1")
        val lastPage = PageId("page-2")
        val firstRect = RectEMU(left = Emu(100_000L), top = Emu(200_000L), right = Emu(300_000L), bottom = Emu(250_000L))
        val lastRect = RectEMU(left = Emu(50_000L), top = Emu(900_000L), right = Emu(650_000L), bottom = Emu(950_000L))

        val result = textContextMenuAnchors(
            listOf(PageAnchoredRect(firstPage, firstRect), PageAnchoredRect(lastPage, lastRect)),
            bottomClearanceEmu = Emu(0L)
        )

        assertThat(result).isNotNull()
        val (top, bottom) = requireNotNull(result)
        assertThat(top.pageId).isEqualTo(firstPage)
        assertThat(top.point.x).isEqualTo(Emu(200_000L))
        assertThat(top.point.y).isEqualTo(Emu(128_000L))
        assertThat(bottom.pageId).isEqualTo(lastPage)
        assertThat(bottom.point.x).isEqualTo(Emu(350_000L))
        assertThat(bottom.point.y).isEqualTo(Emu(1_022_000L))
    }

    /**
     * 빈 목록 — anchor 를 산출할 fragment 가 없으므로 `null` (메뉴 미표출).
     */
    @Test
    fun `empty list yields null`() {
        val result = textContextMenuAnchors(emptyList(), bottomClearanceEmu = Emu(0L))

        assertThat(result).isNull()
    }
}
