package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * `LaunchedEffect { withFrameNanos 루프 }` + `Float` read-in-draw 관용구([RevealHighlightLayer]
 * 의 프레임 클록 루프)가 Compose UI 테스트의 가상시간(`ComposeTestRule.mainClock`) 아래에서 실제로
 * 결정론적으로 구동됨을 상시 확인하는 가드.
 *
 * # 전제하는 것 (승격 사유)
 *
 * [RevealFadeFactorTest] 는 [revealFadeFactor](정책 층)만 검증한다 — 구동 층(`withFrameNanos`
 * 루프)이 실제 Compose 가상시간 아래에서 결정론적으로 프레임을 소비하며 종료한다는 전제는 그
 * 가드가 봉인하지 못한다. 본 가드는 그 전제를 독립적으로 봉인한다 — Compose 상향으로 프레임
 * 클록 구동 방식이 바뀌면 [RevealHighlightLayer] 를 쓰는 상위 가드보다 먼저 본 가드가 RED 로
 * 전제 붕괴를 알린다.
 *
 * # `delay` 관용구([BlinkIdiomVirtualTimeProbeTest])와의 차이 — 실측 확인
 *
 * `delay(ms)` 는 가상시간이 그 ms 만큼 전진해야만 재개되므로 `waitForIdle()` 단독으로는 가상시간이
 * 전진하지 않는다(그 테스트의 idle#1/#2 단언). `withFrameNanos` 도 `autoAdvance = false` 아래에서는
 * 같다 — "다음 프레임" 신호가 오지 않으면 재개되지 않으므로, `waitForIdle()` 단독 호출은 루프를
 * 전진시키지 못한다(아래 idle#1 단언). 두 관용구가 진짜 갈라지는 지점은 `autoAdvance = true`(기본값)
 * 아래에서다 — `withFrameNanos` 는 "프레임이 와야" 재개되므로, 자동 전진 클록은 유휴 판정 이전에
 * 그 프레임들을 스스로 만들어 펌프한다. 본 가드는 `autoAdvance = false` 로 프레임을 직접 통제해
 * **프레임 단위 결정론**(1 회 `mainClock.advanceTimeByFrame()` = 정확히 1 프레임 콜백)을
 * 실측 리터럴로 고정한다 — `frameDelayMillis`(Robolectric Compose 테스트 기본값, 실측 16ms)가
 * 리터럴의 근거다.
 *
 * # 확인 사실 3건
 *
 * 1. `autoAdvance = false` 아래에서 `waitForIdle()` 단독 호출은 루프를 전진시키지 않는다
 *    (가상시간 무전진, 루프 미착수).
 * 2. `mainClock.advanceTimeByFrame()` 반복 호출이 루프 반복을 **정확히 1 프레임당 1 회**
 *    결정론적으로 구동한다(리터럴 — 4 회 호출 후 반복 횟수 3, 5 회 호출 후 4 — 최초 1 회는
 *    시작 시각 확정에 소비되고 이후 매 회가 1 반복을 낸다).
 * 3. 총 지속(64ms, probe 전용 값)을 넘는 시점에 루프가 자연 종료된다(완주 플래그 관측).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class RevealFadeIdiomVirtualTimeProbeTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** 루프의 완주 임계값(ms) — 프로덕션 총 지속(800ms)과 별개인 probe 전용 값. */
    private val LOOP_TOTAL_MS = 64L

    @Test
    fun frame_clock_idiom_drives_loop_deterministically_under_virtual_time() {
        val iterationCount = AtomicInteger(0)
        var finished = false

        composeTestRule.mainClock.autoAdvance = false

        composeTestRule.setContent {
            var factor by remember { mutableStateOf(1f) }
            LaunchedEffect(Unit) {
                val startNanos = withFrameNanos { it }
                while (true) {
                    val nowNanos = withFrameNanos { it }
                    iterationCount.incrementAndGet()
                    val elapsedMs = (nowNanos - startNanos) / 1_000_000L
                    factor = if (elapsedMs >= LOOP_TOTAL_MS) 0f else 1f
                    if (elapsedMs >= LOOP_TOTAL_MS) break
                }
                finished = true
            }
            // factor 는 draw 람다 안에서만 read — RevealHighlightLayer 의 실제 read 위치와
            // 동일 성격(draw-only invalidation)을 재현한다.
            Canvas(modifier = Modifier.size(1.dp)) {
                if (factor <= 0f) return@Canvas
                drawRect(color = Color.Black)
            }
        }

        // idle#1 — autoAdvance=false 이므로 waitForIdle() 단독으로는 루프가 착수조차 못 한다
        // (첫 withFrameNanos 가 프레임 신호를 못 받아 미해결로 남는다).
        composeTestRule.waitForIdle()
        assertThat(finished).isFalse()
        assertThat(iterationCount.get()).isEqualTo(0)

        // 프레임 4 개 결정론적 소비 — 1 회는 시작 시각 확정, 이후 3 회가 반복 3 회를 낸다
        // (elapsed = 16/32/48ms, 모두 LOOP_TOTAL_MS=64 미만이라 미완주).
        repeat(4) {
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.waitForIdle()
        }
        assertThat(finished).isFalse()
        assertThat(iterationCount.get()).isEqualTo(3)

        // 5 번째 프레임 — elapsed=64ms 로 총 지속 도달, 루프가 자연 종료된다.
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.waitForIdle()
        assertThat(finished).isTrue()
        assertThat(iterationCount.get()).isEqualTo(4)
    }
}
