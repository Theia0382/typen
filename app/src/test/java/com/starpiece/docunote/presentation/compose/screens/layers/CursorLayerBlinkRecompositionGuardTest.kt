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
import com.starpiece.docunote.createMockTextMeasurement
import com.starpiece.docunote.createSimpleDocument
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.presentation.rendering.PageViewport
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [CursorLayer] 의 caret blink 토글이 CursorLayer 자신의 recomposition 을 유발하지 않음을
 * (draw-only invalidation 성질) composition-phase 협력자 호출 수 counting 으로 봉인하는 가드.
 *
 * # 계측점 — `positionCalculator.documentToScreenRect`
 *
 * [CursorLayer] 는 caret 의 화면 좌표를 `remember` 밖(composition-phase, CursorLayer.kt:145)에서
 * `positionCalculator.documentToScreenRect` 로 산출한다 — 이 호출은 caret Canvas 배치 전
 * composable 본문 실행마다 정확히 1 회 일어나므로, 그 호출 수가 CursorLayer recomposition 수와
 * 등가다. 본 가드는 [PositionCalculator] 를 실 [PositionCalculatorImpl] 에 위임하는 counting
 * wrapper 로 감싸 이 등가성을 관측한다(값 왜곡 0 — 계측만).
 *
 * **주의**: 이 등가 전제는 :145 호출이 `remember` 로 감싸이지 않았다는 사실에 의존한다. 향후
 * 해당 호출을 memoize 하는 최적화를 도입하면 본 가드의 계측점이 소멸하므로, 그 변경은 본 가드의
 * 재설계를 동반해야 한다.
 *
 * # 세 레그 구성 (vacuous 차단)
 *
 * 1. **핵심 단언**: `mainClock.advanceTimeBy(1600)` (blink 토글 3 회 결정론 구동 —
 *    [BlinkIdiomVirtualTimeProbeTest] 실측) 전후로 계측점 호출 수가 불변이다(`c1 == c0`).
 * 2. **토글 실발생 레그**(vacuous 차단 의무 ①): `c1 == c0` 만으로는 "그 구간에 토글이 0 회였다"
 *    와 구분되지 않는다. 같은 회차 안에 동일 관용구(LaunchedEffect + delay(500) + boolean 을
 *    draw 람다에서 read)를 호스팅한 보조 노드를 두어, `advanceTimeBy(1600)` 후 토글이 3 회
 *    이상 실제로 일어났음을 독립적으로 단언한다.
 *
 *    **계측 지점 — 상태 변이 지점 (draw 지점 아님, 실측 근거)**: 이 카운터는 draw 람다 안이
 *    아니라 `LaunchedEffect` 안 `visible = !visible` 직후(상태 변이 시점)에서 증가한다. 본
 *    project 의 Robolectric Compose 테스트 구성(`Config(manifest = Config.NONE, sdk = [33])`,
 *    저장소 전체 선례 0 건)에서는 `Canvas` 의 draw 람다가 `waitForIdle()` 은 물론
 *    `captureToImage()`(2000ms 타임아웃 `ComposeTimeoutException`)로도 전혀 실행되지
 *    않음을 사전 실측으로 확인했다(실 rendering surface 부재 — 헤드리스 JVM 제약). 따라서
 *    "draw 람다 안에서 카운팅" 은 이 harness 에서 항상 0 을 반환하는 구조적으로 실행
 *    불가능한 오라클이며, 채택하면 이 레그가 상시 FAIL(또는 draw 자체를 관측 못 해 vacuous)
 *    이 된다. 상태 변이 지점 카운팅은 "그 구간에 delay 루프가 실제로 3 회 토글했다" 는
 *    동일한 사실을 등가로 증명하며 — draw-only 성질 자체는 이 레그가 아니라 핵심 단언
 *    (`c1 == c0`, composition-phase 계측점)이 봉인한다. `visible` 은 여전히 draw 람다
 *    안에서만 read 되도록 유지해(관용구 형태 보존) 실행되지 않는 draw 경로의 read-position
 *    자체는 원 관용구와 동형이다.
 * 3. **대조 레그**(vacuous 차단 의무 ②): cursor 상태를 변경하면 계측점 호출 수가 실제로
 *    증가함을 단언한다(`c2 > c1`) — counter 자체가 살아있고 recomposition 을 정확히 센다는
 *    자기 증명.
 *
 * # fixture 성격 — 프로덕션 무변경 (P6)
 *
 * CursorLayer 를 (full-mount 가 아닌) 직접 호스팅한다 — 형제 Layer 의 recomposition 이
 * 계측점을 오염시키지 않도록 격리한다. `layoutEngine` 은 `mockk(relaxed = true)` +
 * `resolveCaretPosition` 만 스텁하는 조립 수단을 쓴다([CursorLayerIsolationGuardTest] 와
 * 동일 수단 — 조립 방식 분열 금지).
 *
 * # Stage 1 시점 — 격리 modifier / testTag 미도입
 *
 * 본 가드는 Stage 1(blink 이산 토글 교체) 시점에 작성됐다 — [CursorLayer] 의 Canvas 에는 아직
 * `testTag` 가 없으므로(Stage 2 에서 도입), fixture 자가 단언은 `onNodeWithTag` 대신
 * "documentToScreenRect 호출 수 ≥ 1"(첫 composition 이 caret Canvas 배치 경로를 실제로 통과했음
 * 의 대리 지표)로 대체한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class CursorLayerBlinkRecompositionGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** caret blink 관용구의 반주기(ms) — CursorLayer 의 실제 상수값과 동일 (500ms). */
    private val HALF_PERIOD_MS = 500L

    /**
     * [PositionCalculator] 를 실 [PositionCalculatorImpl] 에 위임(값 왜곡 0)하며
     * `documentToScreenRect` 호출 수만 별도 counting 하는 wrapper.
     */
    private class CountingPositionCalculator(
        private val delegate: PositionCalculator
    ) : PositionCalculator by delegate {

        private val count = AtomicInteger(0)

        val documentToScreenRectCallCount: Int
            get() = count.get()

        override fun documentToScreenRect(rect: RectEMU): RectPx {
            count.incrementAndGet()
            return delegate.documentToScreenRect(rect)
        }
    }

    @Test
    fun blink_toggle_does_not_recompose_cursor_layer() {
        val document = createSimpleDocument("caret host paragraph")
        val page = document.pages.first() as PermanentPage
        val paragraph = page.flow.paragraphs.first()
        val cursorA = Cursor(pageId = page.id, paragraphId = paragraph.id, charOffset = 0)
        val cursorB = Cursor(pageId = page.id, paragraphId = paragraph.id, charOffset = 1)

        val caretPosition = CaretPosition(
            pageId = page.id,
            rect = RectEMU(left = 0L, top = 0L, right = 100_000L, bottom = 200_000L),
            baselineOffsetEmu = 160_000L
        )
        val layoutEngine = mockk<LayoutEngine>(relaxed = true)
        every {
            layoutEngine.resolveCaretPosition(document = any(), paragraphId = any(), charOffset = any())
        } returns caretPosition

        val realPositionCalculator = PositionCalculatorImpl(
            document = document,
            screenDensity = 1f,
            textMeasurement = createMockTextMeasurement(),
            logger = NoOpLogger
        )
        val countingPositionCalculator = CountingPositionCalculator(realPositionCalculator)

        val pageViewports = listOf(PageViewport(page = page, pageTopContentPx = 0f))

        val cursorState = mutableStateOf(cursorA)
        val toggleCount = AtomicInteger(0)

        composeTestRule.setContent {
            CursorLayer(
                cursor = cursorState.value,
                document = document,
                layoutEngine = layoutEngine,
                pageViewports = pageViewports,
                dpi = 160f,
                positionCalculator = countingPositionCalculator
            )

            // 토글 실발생 대조 노드(vacuous 차단 의무 ①) — CursorLayer 와 별개로 동일 관용구를
            // 호스팅해 advanceTimeBy 가 실제로 토글을 구동함을 독립 확증한다. 카운팅은 상태
            // 변이 지점(위 KDoc 실측 근거)에서 수행 — `visible` 자체는 여전히 draw 람다
            // 안에서만 read 한다(관용구 read-position 보존).
            var visible by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) {
                while (true) {
                    delay(HALF_PERIOD_MS)
                    visible = !visible
                    toggleCount.incrementAndGet()
                }
            }
            Canvas(modifier = Modifier.size(1.dp)) {
                if (!visible) return@Canvas
                drawRect(color = Color.Black)
            }
        }
        composeTestRule.waitForIdle()

        // fixture 자가 단언(Stage 1 — testTag 미도입) — 첫 composition 이 caret 배치 경로를
        // 실제로 통과했음을 계측점 호출 수 ≥ 1 로 확인한다.
        val c0 = countingPositionCalculator.documentToScreenRectCallCount
        assertThat(c0).isAtLeast(1)

        // blink 토글 3 회 결정론 구동 (BlinkIdiomVirtualTimeProbeTest 실측 전제).
        composeTestRule.mainClock.advanceTimeBy(1600L)
        composeTestRule.waitForIdle()
        val c1 = countingPositionCalculator.documentToScreenRectCallCount

        // 토글 실발생 레그 — 같은 구간에 토글이 실제로 3 회 이상 일어났음을 독립 확증.
        assertThat(toggleCount.get()).isAtLeast(3)

        // 핵심 단언 — blink 토글은 CursorLayer 의 recomposition 을 유발하지 않는다(draw-only).
        assertThat(c1).isEqualTo(c0)

        // 대조 레그(vacuous 차단 의무 ②) — cursor 상태 변경은 실제로 recomposition 을 유발하고
        // counter 가 이를 정확히 센다는 자기 증명.
        composeTestRule.runOnIdle { cursorState.value = cursorB }
        composeTestRule.waitForIdle()
        val c2 = countingPositionCalculator.documentToScreenRectCallCount
        assertThat(c2).isGreaterThan(c1)
    }
}
