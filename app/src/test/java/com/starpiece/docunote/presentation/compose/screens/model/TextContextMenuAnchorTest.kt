package com.starpiece.docunote.presentation.compose.screens.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Test

/**
 * [textContextMenuAnchors] · [textContextMenuBottomClearanceEmu] 순수 단위 가드. 기대값은 사전
 * 손계산으로 확정한 리터럴이다 — `topCenter`/`bottomCenter`/[TEXT_CONTEXT_MENU_ANCHOR_GAP_EMU] 산식이나
 * `pixelToEMU` 를 다시 세워 기대값을 만드는 것을 금지한다(replica 차단).
 *
 * | 케이스 | 입력 | 기대 |
 * |---|---|---|
 * | 단일 rect(여유 0) | rect 1개 | 상단 = `topCenter - (0, gap)`, 하단 = `bottomCenter + (0, gap)`, 둘 다 같은 pageId |
 * | 다중 rect(서로 다른 pageId) | 첫/마지막 pageId 상이한 rect 2개 | 상단 anchor 의 pageId = 첫 원소, 하단 anchor 의 pageId = 마지막 원소 |
 * | 빈 목록 | `emptyList()` | `null` |
 * | 하단 여유 | rect 1개 + `bottomClearanceEmu = 165_735` | 상단 불변, 하단 = `bottomCenter + (0, gap + 165_735)` |
 * | 음수 여유 | `bottomClearanceEmu = -1` | `IllegalArgumentException` |
 * | 여유 EMU 환산 | (29 px, scale 1, dpi 160) / (29 px, scale 0.5, dpi 160) / (58 px, scale 1, dpi 320) | 165_735 / 331_470 / 165_735 |
 *
 * @see textContextMenuAnchors
 * @see textContextMenuBottomClearanceEmu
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
        val rect = RectEMU(left = 100_000L, top = 200_000L, right = 300_000L, bottom = 250_000L)

        val result = textContextMenuAnchors(listOf(PageAnchoredRect(pageId, rect)), bottomClearanceEmu = 0L)

        assertThat(result).isNotNull()
        val (top, bottom) = requireNotNull(result)
        assertThat(top.pageId).isEqualTo(pageId)
        assertThat(top.point.x).isEqualTo(200_000L)
        assertThat(top.point.y).isEqualTo(128_000L)
        assertThat(bottom.pageId).isEqualTo(pageId)
        assertThat(bottom.point.x).isEqualTo(200_000L)
        assertThat(bottom.point.y).isEqualTo(322_000L)
    }

    /**
     * 하단 여유 — 같은 단일 rect 에 `bottomClearanceEmu = 165_735`(29 dp 를 배율 1·mdpi 로 환산한
     * 값, 손계산 29 × 5,715)를 더하면 하단 anchor 만 `322_000 + 165_735 = 487_735` 로 내려가고
     * 상단 anchor 는 `(200_000, 128_000)` 그대로다.
     */
    @Test
    fun `bottom clearance lowers only the bottom anchor`() {
        val pageId = PageId("page-1")
        val rect = RectEMU(left = 100_000L, top = 200_000L, right = 300_000L, bottom = 250_000L)

        val result = textContextMenuAnchors(listOf(PageAnchoredRect(pageId, rect)), bottomClearanceEmu = 165_735L)

        assertThat(result).isNotNull()
        val (top, bottom) = requireNotNull(result)
        assertThat(top.point.x).isEqualTo(200_000L)
        assertThat(top.point.y).isEqualTo(128_000L)
        assertThat(bottom.point.x).isEqualTo(200_000L)
        assertThat(bottom.point.y).isEqualTo(487_735L)
    }

    /** 음수 여유는 인자 계약 위반 — 상단 anchor 쪽으로 메뉴를 끌어올리는 오용을 막는다. */
    @Test(expected = IllegalArgumentException::class)
    fun `negative bottom clearance is rejected`() {
        val pageId = PageId("page-1")
        val rect = RectEMU(left = 100_000L, top = 200_000L, right = 300_000L, bottom = 250_000L)

        textContextMenuAnchors(listOf(PageAnchoredRect(pageId, rect)), bottomClearanceEmu = -1L)
    }

    /**
     * 여유 EMU 환산 — 화면 px 를 배율로 나눠 content px 로 만든 뒤 EMU 화한다(손계산: mdpi 1 px =
     * 5,715 EMU).
     * - `(29 px, scale 1, dpi 160)` → `29 × 5,715 = 165_735`
     * - `(29 px, scale 0.5, dpi 160)` → `58 × 5,715 = 331_470` — 축소 배율에서 EMU 여유가 두 배로
     *   늘어나 화면에서는 같은 29 px 를 유지한다
     * - `(58 px, scale 1, dpi 320)` → xhdpi 에서 29 dp = 58 px, `58 × 2,857.5 = 165_735` — 같은 dp 는
     *   density 와 무관하게 같은 EMU 다
     */
    @Test
    fun `bottom clearance emu scales inversely with zoom and is density invariant`() {
        assertThat(textContextMenuBottomClearanceEmu(clearanceScreenPx = 29f, scale = 1f, dpi = 160f))
            .isEqualTo(165_735L)
        assertThat(textContextMenuBottomClearanceEmu(clearanceScreenPx = 29f, scale = 0.5f, dpi = 160f))
            .isEqualTo(331_470L)
        assertThat(textContextMenuBottomClearanceEmu(clearanceScreenPx = 58f, scale = 1f, dpi = 320f))
            .isEqualTo(165_735L)
    }

    /** 배율 0 이하는 인자 계약 위반. */
    @Test(expected = IllegalArgumentException::class)
    fun `non-positive scale is rejected for bottom clearance`() {
        textContextMenuBottomClearanceEmu(clearanceScreenPx = 29f, scale = 0f, dpi = 160f)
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
        val firstRect = RectEMU(left = 100_000L, top = 200_000L, right = 300_000L, bottom = 250_000L)
        val lastRect = RectEMU(left = 50_000L, top = 900_000L, right = 650_000L, bottom = 950_000L)

        val result = textContextMenuAnchors(
            listOf(PageAnchoredRect(firstPage, firstRect), PageAnchoredRect(lastPage, lastRect)),
            bottomClearanceEmu = 0L
        )

        assertThat(result).isNotNull()
        val (top, bottom) = requireNotNull(result)
        assertThat(top.pageId).isEqualTo(firstPage)
        assertThat(top.point.x).isEqualTo(200_000L)
        assertThat(top.point.y).isEqualTo(128_000L)
        assertThat(bottom.pageId).isEqualTo(lastPage)
        assertThat(bottom.point.x).isEqualTo(350_000L)
        assertThat(bottom.point.y).isEqualTo(1_022_000L)
    }

    /**
     * 빈 목록 — anchor 를 산출할 fragment 가 없으므로 `null` (메뉴 미표출).
     */
    @Test
    fun `empty list yields null`() {
        val result = textContextMenuAnchors(emptyList(), bottomClearanceEmu = 0L)

        assertThat(result).isNull()
    }
}
