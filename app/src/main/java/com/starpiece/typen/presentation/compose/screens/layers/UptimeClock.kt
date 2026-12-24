package com.starpiece.typen.presentation.compose.screens.layers

import android.os.SystemClock
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 포인터 이벤트 시각축의 "지금" 을 읽는 시계 — [EditorInputLayer][com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer] 의 가장자리 자동 스크롤 tick
 * 이 Δt 적분에 쓰는 실 경과 시각의 소스(renderer Spec §22 "Δt 적분").
 *
 * # 축 계약
 *
 * 반환값은 [androidx.compose.ui.input.pointer.PointerInputChange.uptimeMillis] 와 **같은 시각축**
 * 이어야 한다. 실 포인터 이동 프레임은 이벤트의 `uptimeMillis` 를, 정지 손가락의 tick 프레임(합성
 * 재주입 — 새 포인터 이벤트가 없다)은 이 시계를 읽어 같은 타이머(`lastEdgeStepUptimeMs`)에
 * 적분하므로, 두 축이 다르면 밴드 진입 직후 첫 tick 의 Δt 가 임의값이 된다.
 *
 * - 프로덕션(기본값): [SystemClock.uptimeMillis] — Android 의 `MotionEvent.eventTime` 이 이 축이다.
 * - Compose 테스트 하네스: `{ composeTestRule.mainClock.currentTime }` 을 provide 한다 —
 *   compose-ui-test 의 `InputDispatcher` 는 이벤트 시각을 `mainClock` 축으로 찍고 flush 시
 *   `mainClock` 을 그 이벤트 시각까지 전진시키므로, 가상 시계에서 두 축이 일치해 tick 리터럴
 *   (8 ms 간격 × 10 회 = 100 px)이 결정론적으로 선다. Robolectric 의 `SystemClock` 은
 *   `mainClock` 과 함께 전진하지 않으므로 기본값을 그대로 두면 tick Δt 가 0 으로 붕괴한다.
 *
 * 값이 세션 중 바뀌지 않으므로 `static` 이다. 소비자는
 * [com.starpiece.typen.presentation.compose.screens.EditorCanvas] 하나이며, 그 값을 [EditorInputLayer][com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer]
 * 의 명시 인자(`tickClock`, 기본값 없음)로 내려보낸다.
 */
internal val LocalUptimeClock: ProvidableCompositionLocal<() -> Long> =
    staticCompositionLocalOf { { SystemClock.uptimeMillis() } }
