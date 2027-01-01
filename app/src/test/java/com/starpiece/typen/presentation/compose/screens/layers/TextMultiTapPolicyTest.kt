package com.starpiece.typen.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.domain.editor.TextSelectionUnit
import com.starpiece.typen.presentation.compose.screens.input.TapChain
import com.starpiece.typen.presentation.compose.screens.input.nextTapCount
import com.starpiece.typen.presentation.compose.screens.input.textMultiTapUnit
import org.junit.Test

/**
 * [nextTapCount] · [textMultiTapUnit] 순수 단위 가드(G32·G33). 기대값은 사전 손계산으로
 * 확정한 리터럴이다 — 산식을 다시 세워 기대값을 만드는 것을 금지한다(replica 차단).
 */
class TextMultiTapPolicyTest {

    private val minMs = 40L
    private val maxMs = 300L
    private val slop = 100f

    private fun chain(count: Int, upUptimeMillis: Long, upX: Float, upY: Float) =
        TapChain(count, upUptimeMillis, PointPx(Px(upX), Px(upY)))

    /** 창 안(dt=200 ∈ [40,300]) ∧ 거리 이내(√200 ≈ 14.14 ≤ 100) → 사슬을 이어 2. */
    @Test
    fun `within window and slop advances the chain`() {
        val result = nextTapCount(
            chain = chain(1, 1000L, 0f, 0f),
            downUptimeMillis = 1200L,
            downPos = PointPx(Px(10f), Px(10f)),
            minIntervalMillis = minMs,
            maxIntervalMillis = maxMs,
            slopPx = Px(slop)
        )
        assertThat(result).isEqualTo(2)
    }

    /** 창 밖(dt=301 > 300) → 거리와 무관하게 새 사슬(1). */
    @Test
    fun `beyond the max interval resets to one`() {
        val result = nextTapCount(
            chain = chain(1, 1000L, 0f, 0f),
            downUptimeMillis = 1301L,
            downPos = PointPx(Px(10f), Px(10f)),
            minIntervalMillis = minMs,
            maxIntervalMillis = maxMs,
            slopPx = Px(slop)
        )
        assertThat(result).isEqualTo(1)
    }

    /** 창 밖(dt=20 < 40, 더블탭이라기엔 너무 빠른 연속 down) → 새 사슬(1). */
    @Test
    fun `below the min interval resets to one`() {
        val result = nextTapCount(
            chain = chain(1, 1000L, 0f, 0f),
            downUptimeMillis = 1020L,
            downPos = PointPx(Px(10f), Px(10f)),
            minIntervalMillis = minMs,
            maxIntervalMillis = maxMs,
            slopPx = Px(slop)
        )
        assertThat(result).isEqualTo(1)
    }

    /** 창 안(dt=200) ∧ 거리 초과(150 > 100) → 새 사슬(1). */
    @Test
    fun `beyond the slop distance resets to one`() {
        val result = nextTapCount(
            chain = chain(1, 1000L, 0f, 0f),
            downUptimeMillis = 1200L,
            downPos = PointPx(Px(150f), Px(0f)),
            minIntervalMillis = minMs,
            maxIntervalMillis = maxMs,
            slopPx = Px(slop)
        )
        assertThat(result).isEqualTo(1)
    }

    /** 사슬이 이미 상한(3)이면 더 진행해도 상한을 유지한다(4탭 이후에도 문단 선택을 유지하는 정규형). */
    @Test
    fun `chain already at the cap stays at the cap`() {
        val result = nextTapCount(
            chain = chain(3, 1000L, 0f, 0f),
            downUptimeMillis = 1200L,
            downPos = PointPx(Px(0f), Px(0f)),
            minIntervalMillis = minMs,
            maxIntervalMillis = maxMs,
            slopPx = Px(slop)
        )
        assertThat(result).isEqualTo(3)
    }

    /** 사슬 없음(직전 tap 없음 또는 이미 끊긴 상태) → 새 사슬(1). */
    @Test
    fun `no chain always starts a new chain`() {
        val result = nextTapCount(
            chain = null,
            downUptimeMillis = 1200L,
            downPos = PointPx(Px(0f), Px(0f)),
            minIntervalMillis = minMs,
            maxIntervalMillis = maxMs,
            slopPx = Px(slop)
        )
        assertThat(result).isEqualTo(1)
    }

    /** 확정 탭 사상: 2 번째 탭은 문장, 3 번째는 문단. */
    @Test
    fun `tap count two maps to sentence`() {
        assertThat(textMultiTapUnit(2)).isEqualTo(TextSelectionUnit.Sentence)
    }

    @Test
    fun `tap count three maps to paragraph`() {
        assertThat(textMultiTapUnit(3)).isEqualTo(TextSelectionUnit.Paragraph)
    }

    /** MAX_TAP_COUNT 가 누적을 3 에서 상한하므로 4 이상이 이 함수에 들어올 일은 없으나, 방어적으로도 문단을 유지한다. */
    @Test
    fun `tap count beyond the cap still maps to paragraph`() {
        assertThat(textMultiTapUnit(4)).isEqualTo(TextSelectionUnit.Paragraph)
    }
}
