package com.starpiece.docunote.testing.compose

import androidx.compose.ui.test.junit4.ComposeContentTestRule
import com.google.common.truth.Truth.assertWithMessage

/** density 전제 단언의 허용 오차 — Robolectric `@Config qualifiers` 가 주는 density 는 정확한 리터럴(1.0 · 1.75 등)이다. */
private const val DENSITY_PREMISE_TOLERANCE = 0.0001

/**
 * 실행 density 가 [expected] 인지 확인하는 전제 단언 — density 고정 실노드 가드의 공용 헬퍼다.
 *
 * `@Config qualifiers`(mdpi · 280dpi 등)가 주는 density 에 가드의 모든 손계산 px 리터럴이 종속되므로,
 * 한정자가 바뀌면 리터럴이 조용히 무근거가 되기 전에 크게 실패시킨다. density 고정 가드는 본문
 * 첫 항에서 이 단언을 호출한다(`ViewportClipFitFloorVerticalGuardTest.assertPremises` (a)항과 동형).
 *
 * 하네스 전용 `PageNavigationGuardHarness.assertDensityIsOne` 은 density 가 아니라 그 dpi 사상
 * (`DpiConstants.densityToDpi`)이 하네스 상수와 같은지를 재는 별개 오라클이라 이 헬퍼로 대체하지 않는다.
 */
fun ComposeContentTestRule.assertDensityIs(expected: Float) {
    val actual = this.density.density
    assertWithMessage(
        "전제 — 실행 density 가 $expected 가 아니다(density=$actual) — " +
            "@Config qualifiers 가 바뀌면 이 클래스의 density 종속 손계산 리터럴이 무근거가 된다"
    ).that(actual.toDouble()).isWithin(DENSITY_PREMISE_TOLERANCE).of(expected.toDouble())
}
