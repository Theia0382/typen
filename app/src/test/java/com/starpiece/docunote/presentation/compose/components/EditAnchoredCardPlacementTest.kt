package com.starpiece.docunote.presentation.compose.components

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 편집 위치 카드 배치([placeEditAnchoredCard]) — 앵커 아래가 기준, 넘치면 앵커 위로 뒤집기(뒤집은 아랫변도 한계 안일 때), 그래도 넘치면 아랫변 한계에 맞추되
 * 윗변 하한 위로는 올리지 않음. 아랫변 한계는 팔레트와 같은 [cardBottomLimit] 다.
 *
 * 기대값은 이 파일 안에서 손으로 계산한 리터럴이다. 컨테이너는 1280 × 800, 하단 여백 48, 키보드 간격 16, 윗변 하한(상태바) 24.
 */
class EditAnchoredCardPlacementTest {

    private val width = 1280
    private val height = 800
    private val topLimit = 24

    private fun limit(imeBottomPx: Int = 0) = cardBottomLimit(height, bottomMarginPx = 48, imeBottomPx = imeBottomPx, keyboardGapPx = 16)

    /** 앵커 줄 (300,100)-(301,140), 카드 480 × 300 — 아래 140+300=440 ≤ 752 → 아래 그대로, x = 앵커 왼쪽 300. */
    @Test
    fun `아래에 자리가 있으면 앵커 줄 바로 아래 · 앵커 왼쪽에 붙는다`() {
        val offset = placeEditAnchoredCard(IntRect(300, 100, 301, 140), IntSize(480, 300), width, topLimit, limit())

        assertThat(offset).isEqualTo(IntOffset(300, 140))
    }

    /** 앵커 줄 (300,600)-(301,640), 카드 480 × 300 — 아래 640+300=940 > 752 → 위 600−300=300 ≥ 24 → (300, 300). */
    @Test
    fun `아래가 넘치면 앵커 줄 위로 뒤집는다`() {
        val offset = placeEditAnchoredCard(IntRect(300, 600, 301, 640), IntSize(480, 300), width, topLimit, limit())

        assertThat(offset).isEqualTo(IntOffset(300, 300))
    }

    /**
     * 키보드 하단 인셋 400 — 한계 = min(752, 800−400−16=384) = 384. 앵커 줄 (300,200)-(301,240), 카드 480 × 300 — 아래
     * 240+300=540 > 384, 위 200−300=−100 < 24 → 아랫변을 384 에 맞춰 84(≥ 24).
     */
    @Test
    fun `키보드가 있으면 키보드 윗변 위로 맞추고 위아래 모두 넘치면 한계에 붙인다`() {
        val offset = placeEditAnchoredCard(IntRect(300, 200, 301, 240), IntSize(480, 300), width, topLimit, limit(imeBottomPx = 400))

        assertThat(offset).isEqualTo(IntOffset(300, 84))
    }

    /**
     * 키보드 하단 인셋 400 — 한계 384. 앵커 줄 (300,500)-(301,540) 은 키보드 뒤다. 아래 540+300=840 > 384, 위 500−300=200 ≥ 24
     * 이지만 뒤집은 아랫변 500 > 384 라 키보드에 걸린다 → 뒤집지 않고 아랫변을 한계에 맞춰 384−300=84.
     */
    @Test
    fun `앵커 줄이 키보드 뒤면 위로 뒤집지 않고 키보드 윗변에 맞춘다`() {
        val offset = placeEditAnchoredCard(IntRect(300, 500, 301, 540), IntSize(480, 300), width, topLimit, limit(imeBottomPx = 400))

        assertThat(offset).isEqualTo(IntOffset(300, 84))
    }

    /** 키보드 하단 인셋 600 — 한계 = 184. 카드 480 × 300 은 한계 안에 못 든다 → 184−300=−116 이지만 윗변 하한 24 로. */
    @Test
    fun `한계에 붙여도 윗변 하한 위로는 올리지 않는다`() {
        val offset = placeEditAnchoredCard(IntRect(300, 100, 301, 140), IntSize(480, 300), width, topLimit, limit(imeBottomPx = 600))

        assertThat(offset).isEqualTo(IntOffset(300, 24))
    }

    /** 앵커 왼쪽 1000 — 1000+480=1480 > 1280 → x 는 1280−480=800 으로 clamp. */
    @Test
    fun `카드가 오른쪽으로 넘치면 컨테이너 안으로 당긴다`() {
        val offset = placeEditAnchoredCard(IntRect(1000, 100, 1001, 140), IntSize(480, 300), width, topLimit, limit())

        assertThat(offset).isEqualTo(IntOffset(800, 140))
    }

    /** 대조 — 같은 아래 넘침 앵커에서 트리거 아래 배치는 뒤집지 않고 넘친 만큼(940−752=188)만 올린다 → 640−188=452. */
    @Test
    fun `대조 — 트리거 아래 배치는 같은 자리에서 뒤집지 않는다`() {
        val offset = placeTriggerAnchoredCard(IntRect(300, 600, 301, 640), IntSize(480, 300), width, limit())

        assertThat(offset.y).isEqualTo(452)
    }
}
