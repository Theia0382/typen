package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * `LaunchedEffect { while(true) { delay(500); toggle } }` + boolean read-in-draw 관용구가
 * Compose UI 테스트의 가상시간(`ComposeTestRule.mainClock`) 아래에서 실제로 결정론적으로
 * 구동됨을 상시 확인하는 가드.
 *
 * # 전제하는 것 (승격 사유)
 *
 * [CursorLayerBlinkRecompositionGuardTest] 의 AC5 단언(`c1 == c0`)은 그 구간에 토글이 실제로
 * 일어났다는 전제 위에서만 의미를 가진다 — 그 전제가 저장소 어디에도 가드되지 않으면, delay
 * 루프가 가상시간에 구동되지 않는 호스트 구성(또는 Compose 상향으로 인한 idling 정책 변경)에서
 * AC5 가드가 **vacuous GREEN**(토글이 0회였을 뿐인데도 카운터 불변으로 통과)이 될 수 있다.
 *
 * 본 가드는 그 전제를 독립적으로 봉인한다 — Compose 상향으로 idling 거동이 바뀌면 AC5 가드보다
 * 먼저 본 가드가 RED 로 전제 붕괴를 알린다.
 *
 * # 확인 사실 3건
 *
 * 1. `waitForIdle()` 은 delay 루프의 미도래 예약 코루틴 앞에서 매달리지 않는다 — 즉시 반환하며
 *    가상시간을 전진시키지 않는다(반복 호출도 동일).
 * 2. `mainClock.advanceTimeBy(1600)` 는 500 / 1000 / 1500ms 시점의 토글 3 회를 결정론적으로
 *    구동한다.
 * 3. 토글 이후에도 `waitForIdle()` 은 정상 반환한다(무한 루프가 idle 판정을 영구히 깨지 않음).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class BlinkIdiomVirtualTimeProbeTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** caret blink 관용구의 반주기(ms) — CursorLayer 의 실제 상수값과 동일 (500ms). */
    private val HALF_PERIOD_MS = 500L

    @Test
    fun delay_loop_idiom_drives_toggles_deterministically_under_virtual_time() {
        val toggleCount = AtomicInteger(0)

        composeTestRule.setContent {
            var visible by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) {
                while (true) {
                    delay(HALF_PERIOD_MS)
                    visible = !visible
                    toggleCount.incrementAndGet()
                }
            }
            // boolean 은 draw 람다 안에서만 read — CursorLayer 의 caretVisible read 위치와
            // 동일 성격(draw-only invalidation)을 재현한다.
            Canvas(modifier = Modifier.size(1.dp)) {
                if (!visible) return@Canvas
                drawRect(color = Color.Black)
            }
        }

        // idle#1 — 미도래 예약 코루틴은 비유휴 조건이 아니므로 즉시 반환, 가상시간 무전진.
        composeTestRule.waitForIdle()
        assertThat(composeTestRule.mainClock.currentTime).isEqualTo(0L)
        assertThat(toggleCount.get()).isEqualTo(0)

        // idle#2 — 반복 호출도 가상시간을 전진시키지 않는다.
        composeTestRule.waitForIdle()
        assertThat(composeTestRule.mainClock.currentTime).isEqualTo(0L)
        assertThat(toggleCount.get()).isEqualTo(0)

        // advance1600 — 500 / 1000 / 1500ms 토글 3회, 결정론 구동.
        composeTestRule.mainClock.advanceTimeBy(1600L)
        assertThat(composeTestRule.mainClock.currentTime).isEqualTo(1600L)
        assertThat(toggleCount.get()).isEqualTo(3)

        // idle#3 — 토글 후에도 idle 판정 정상.
        composeTestRule.waitForIdle()
        assertThat(toggleCount.get()).isEqualTo(3)
    }
}
