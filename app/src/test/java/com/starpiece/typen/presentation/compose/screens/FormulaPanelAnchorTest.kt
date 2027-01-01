package com.starpiece.typen.presentation.compose.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntRect
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.PageId
import com.starpiece.typen.presentation.compose.screens.model.PageAnchoredPoint
import com.starpiece.typen.presentation.compose.screens.model.PageAnchoredRect
import com.starpiece.typen.presentation.compose.screens.model.TEXT_CONTEXT_MENU_ANCHOR_GAP_EMU
import org.junit.Test

/**
 * 수식 편집 패널 앵커 사각형([formulaPanelAnchorRect]) — 텍스트 메뉴와 같은 위 · 아래 앵커 점을 viewport px 로 바꿔 위 점 x 를
 * 왼쪽 변, 위 · 아래 점 y 를 위 · 아랫변으로 둔다.
 *
 * 변환은 EMU 를 1/1000 로 줄이는 손 변환(page 무관)이라 기대값을 손으로 적는다. 앵커 점 간격은 텍스트 메뉴 상수
 * [TEXT_CONTEXT_MENU_ANCHOR_GAP_EMU](72,000 EMU) 다.
 */
class FormulaPanelAnchorTest {

    private val page = PageId("p")

    private val toPx: (PageAnchoredPoint) -> Offset? =
        { Offset(it.point.x.value / 1000f, it.point.y.value / 1000f) }

    /**
     * 사각형 (100,000 · 200,000)-(300,000 · 260,000) — 위 앵커 = 가운데 x 200,000 · y 200,000 − 72,000 = 128,000, 아래 앵커 =
     * y 260,000 + 72,000 = 332,000 → px (200, 128) · (200, 332).
     */
    @Test
    fun `위 앵커 점 x 가 왼쪽 변이고 위아래 앵커 점 y 가 위아랫변이다`() {
        val rect = formulaPanelAnchorRect(listOf(PageAnchoredRect(page, RectEMU(Emu(100_000), Emu(200_000), Emu(300_000), Emu(260_000)))), toPx)

        assertThat(rect).isEqualTo(IntRect(200, 128, 201, 332))
    }

    /** 여러 줄(문서 순서) — 위 앵커는 첫 사각형 위, 아래 앵커는 마지막 사각형 아래. */
    @Test
    fun `여러 사각형이면 첫 사각형 위와 마지막 사각형 아래를 쓴다`() {
        val rects = listOf(
            PageAnchoredRect(page, RectEMU(Emu(100_000), Emu(200_000), Emu(300_000), Emu(260_000))),
            PageAnchoredRect(page, RectEMU(Emu(0), Emu(300_000), Emu(400_000), Emu(360_000))),
        )

        val rect = formulaPanelAnchorRect(rects, toPx)

        assertThat(rect).isEqualTo(IntRect(200, 128, 201, 432))
    }

    @Test
    fun `사각형이 없거나 변환하지 못하면 null 이다`() {
        assertThat(formulaPanelAnchorRect(emptyList(), toPx)).isNull()
        assertThat(formulaPanelAnchorRect(listOf(PageAnchoredRect(page, RectEMU(Emu(0), Emu(0), Emu(10), Emu(10)))), { null })).isNull()
    }
}
