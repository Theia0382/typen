package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * pan 경계 축별 clamp 순수 함수 — [TransformState.clampMainAxisOffset] · [TransformState.clampCrossAxisOffset].
 *
 * 리터럴은 각 테스트 KDoc 의 산식으로 손으로 유도한 값이다.
 */
class TransformStateAxisClampTest {

    /**
     * 주축 — 경계 `[−P, C − P]` (C = 1000, P = 750 → [−750, 250]). 안의 값은 그대로(비트 동일 — 같은
     * 인스턴스 값), 밖은 끝값.
     */
    @Test
    fun mainAxis_keepsScreenCenterInsideDocument() {
        assertThat(TransformState.clampMainAxisOffset(offsetPx = -900f, contentLengthPx = 1000f, pivotPx = 750f)).isEqualTo(-750f)
        assertThat(TransformState.clampMainAxisOffset(offsetPx = 5000f, contentLengthPx = 1000f, pivotPx = 750f)).isEqualTo(250f)
        assertThat(TransformState.clampMainAxisOffset(offsetPx = 123.456f, contentLengthPx = 1000f, pivotPx = 750f)).isEqualTo(123.456f)
    }

    /**
     * 교차축 수렴 — `s·C + 2m ≤ V` (0.5 · 1000 + 2 · 40 = 580 ≤ 2000) 이면 요청과 무관하게
     * `(C − V)/2 = (1000 − 2000)/2 = −500`.
     */
    @Test
    fun crossAxis_convergesWhenDocumentFitsWithMargin() {
        for (request in listOf(-9999f, 0f, 9999f)) {
            val r = TransformState.clampCrossAxisOffset(request, contentLengthPx = 1000f, viewportLengthPx = 2000f, pivotPx = 1000f, scale = 0.5f, marginPx = 40f)
            assertThat(r).isEqualTo(-500f)
        }
    }

    /**
     * 교차축 pan — C = 3000, V = 2000, P = 1000, s = 1, m = 80: 밴드 `[0 − 80, 3000 − 2000 + 80]` = [−80, 1080].
     */
    @Test
    fun crossAxis_pansWithMarginWhenDocumentExceedsViewport() {
        assertThat(TransformState.clampCrossAxisOffset(-5000f, 3000f, 2000f, 1000f, 1f, 80f)).isWithin(TOL).of(-80f)
        assertThat(TransformState.clampCrossAxisOffset(5000f, 3000f, 2000f, 1000f, 1f, 80f)).isWithin(TOL).of(1080f)
        assertThat(TransformState.clampCrossAxisOffset(500f, 3000f, 2000f, 1000f, 1f, 80f)).isWithin(TOL).of(500f)
    }

    /**
     * 수렴 · pan 경계 연속 — C = 1840, V = 2000, P = 1000, m = 80 에서 임계 배율은 `s·1840 + 160 = 2000`
     * → s = 1. 그 위(s = 1.01)의 밴드는 중점이 수렴값 `(1840 − 2000)/2 = −80` 이고 폭이
     * `C − V/s + 2m/s = 1840 − 1980.198 + 158.416 = 18.218` 이라, 밴드 끝값은 −80 ± 9.109.
     * 임계 ± 1e-3 배율: s = 0.999 는 `1838.16 + 160 ≤ 2000` 이라 수렴 −80, s = 1.001 은 밴드 폭
     * `1840 − 1998.002 + 159.840 = 1.838` 이라 끝값 −80 ± 0.919 — 경계 양쪽이 수렴값에서 이어진다.
     */
    @Test
    fun crossAxis_continuousAcrossConvergenceBoundary() {
        val atBoundary = TransformState.clampCrossAxisOffset(9999f, 1840f, 2000f, 1000f, 1f, 80f)
        assertThat(atBoundary).isWithin(TOL).of(-80f)

        val justAbove = TransformState.clampCrossAxisOffset(9999f, 1840f, 2000f, 1000f, 1.01f, 80f)
        assertThat(justAbove).isWithin(TOL).of(-80f + 9.109f)
        val justAboveLow = TransformState.clampCrossAxisOffset(-9999f, 1840f, 2000f, 1000f, 1.01f, 80f)
        assertThat(justAboveLow).isWithin(TOL).of(-80f - 9.109f)

        assertThat(TransformState.clampCrossAxisOffset(9999f, 1840f, 2000f, 1000f, 0.999f, 80f)).isWithin(TOL).of(-80f)
        assertThat(TransformState.clampCrossAxisOffset(9999f, 1840f, 2000f, 1000f, 1.001f, 80f)).isWithin(TOL).of(-80f + 0.919f)
        assertThat(TransformState.clampCrossAxisOffset(-9999f, 1840f, 2000f, 1000f, 1.001f, 80f)).isWithin(TOL).of(-80f - 0.919f)
    }

    /**
     * 교차축 여유 비율은 화면 교차축의 12% 인 독립 상수다 — 맞춤 여백(`(1 − 0.92)/2` = 4%)보다 넓고, 커서 추종
     * inset(4%) 이상이다.
     */
    @Test
    fun crossAxisMarginFactor_isTwelvePercentAndAtLeastFollowInset() {
        assertThat(TransformState.CROSS_AXIS_EDGE_MARGIN_FACTOR).isWithin(1e-6f).of(0.12f)
        assertThat(TransformState.CROSS_AXIS_EDGE_MARGIN_FACTOR).isAtLeast(TransformState.FOLLOW_EDGE_INSET_FACTOR)
    }

    private companion object {
        const val TOL = 1e-3f
    }
}
