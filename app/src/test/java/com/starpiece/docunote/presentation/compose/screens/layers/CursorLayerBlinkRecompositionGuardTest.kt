package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
 * [CursorLayer] 는 caret 의 화면 좌표를 **`remember` 밖(composition-phase)에서 수행되는 유일한
 * `positionCalculator.documentToScreenRect` 호출**(Step 3 — 두 early-return 통과 직후)로
 * 산출한다 — 이 호출은 caret Canvas 배치 전 composable 본문 실행마다 정확히 1 회 일어나므로,
 * 그 호출 수가 CursorLayer recomposition 수와 등가다. 본 가드는 [PositionCalculator] 를 실
 * [PositionCalculatorImpl] 에 위임하는 counting wrapper 로 감싸 이 등가성을 관측한다(값 왜곡
 * 0 — 계측만).
 *
 * **주의**: 이 등가 전제는 해당 호출이 `remember` 로 감싸이지 않았다는 사실에 의존한다. 향후
 * 그 호출을 memoize 하는 최적화를 도입하면 본 가드의 계측점이 소멸하므로, 그 변경은 본 가드의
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
 *    project 의 Robolectric Compose 테스트 구성(`Config(manifest = Config.NONE, sdk = [33])`)
 *    에서는 `Canvas` 의 draw 람다가 `waitForIdle()` 은 물론 `captureToImage()`(2000ms 타임아웃
 *    `ComposeTimeoutException`)로도 전혀 실행되지 않는다(실 rendering surface 부재 — 헤드리스
 *    JVM 제약).
 *
 *    이 실측은 **GraphicsMode 두 모드 모두**에서 확인됐다 — 기본 `LEGACY` 와, 같은 저장소가
 *    실 Bitmap 픽셀 판정에 쓰는 `@GraphicsMode(GraphicsMode.Mode.NATIVE)`
 *    (`CanvasThumbnailGeneratorTest` 선례) 어느 쪽에서도 동일 관용구의 draw 카운터가
 *    `advanceTimeBy(1600)` 전후로 0 이고(토글은 3 회 정상 구동), NATIVE 에서도
 *    `captureToImage()` 는 동일하게 2000ms 타임아웃으로 실패한다. 따라서 "draw 람다 안에서
 *    카운팅" 은 이 harness 에서 항상 0 을 반환하는 오라클이며, 채택하면 이 레그가 상시
 *    FAIL(또는 draw 자체를 관측 못 해 vacuous)이 된다. 상태 변이 지점 카운팅은 "그 구간에
 *    delay 루프가 실제로 3 회 토글했다" 는 동일한 사실을 등가로 증명하며 — draw-only 성질
 *    자체는 이 레그가 아니라 핵심 단언(`c1 == c0`, composition-phase 계측점)이 봉인한다.
 *    `visible` 은 여전히 draw 람다 안에서만 read 되도록 유지해(관용구 형태 보존) 실행되지
 *    않는 draw 경로의 read-position 자체는 원 관용구와 동형이다.
 * 3. **대조 레그**(vacuous 차단 의무 ②): cursor 상태를 변경하면 계측점 호출 수가 실제로
 *    증가함을 단언한다(`c2 > c1`) — counter 자체가 살아있고 recomposition 을 정확히 센다는
 *    자기 증명.
 *
 * # fixture 성격 — 프로덕션 무변경 (P6)
 *
 * CursorLayer 를 (full-mount 가 아닌) 직접 호스팅한다 — 형제 Layer 의 recomposition 이
 * 계측점을 오염시키지 않도록 격리한다. `layoutEngine` 은 `mockk(relaxed = true)` +
 * `resolveCaretPosition` 만 스텁하는 조립 수단을 쓴다([CursorLayerIsolationAbsenceGuardTest] 와
 * 동일 수단 — 조립 방식 분열 금지). 토글 실발생 대조 노드는 파일 로컬 private composable
 * (`BlinkIdiomReplica`)로 분리해 자체 restart group 을 갖게 한다 — 그 노드의 상태 read 가
 * 루트 restart group 을 재구성시켜 계측점을 오염시킬 여지를 구조적으로 없앤다.
 *
 * fixture 자가 단언은 [CursorLayerTestTags.CARET_CANVAS] 노드의 `assertExists()` 다 — 두
 * early-return(caretPosition null / page culling)을 통과해 caret Canvas 가 실제 배치됐음을
 * 계측 단언과 분리해 확인한다.
 *
 * # 봉인 범위 — recomposition 성질 한정
 *
 * 본 가드가 봉인하는 것은 "blink 토글이 CursorLayer 를 recompose 시키지 않는다" 는 성질이지
 * "caret 이 실제로 점멸한다" 는 UX 귀결이 **아니다**. 토글 실발생 레그가 관측하는 것은
 * [CursorLayer] 자신의 구동자가 아니라 파일 로컬 replica 이므로, 프로덕션의 `LaunchedEffect`
 * 블록이 통째로 사라져 caret 이 영구 solid 가 되어도 본 가드는 GREEN 을 유지한다. D1=C 의 UX
 * 충족(진입 solid / 1000ms 하드 점멸 / 타이핑 시 solid 리셋 / DRAW 탭 소거)은 실기기 육안
 * 확인이 유일 판정 근거다.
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
            // 호스팅해 advanceTimeBy 가 실제로 토글을 구동함을 독립 확증한다. 자체 restart
            // group 을 갖는 private composable 로 분리해 계측점 오염 경로를 차단한다.
            BlinkIdiomReplica(halfPeriodMs = HALF_PERIOD_MS, toggleCount = toggleCount)
        }
        composeTestRule.waitForIdle()

        // fixture 자가 단언 — 두 early-return 을 통과해 caret Canvas 가 실제 배치됐다
        // (계측 단언과 분리 배치 — 엉뚱한 이유의 RED 를 유효 RED 로 계상하지 않는다).
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()

        val c0 = countingPositionCalculator.documentToScreenRectCallCount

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

/**
 * [CursorLayer] 의 blink 관용구(LaunchedEffect + `delay` 반주기 + boolean, draw 람다에서만 read)
 * 를 동형으로 재조립한 대조 노드 — `advanceTimeBy` 가 delay 루프를 실제로 구동함을 독립 확증한다.
 *
 * 자체 restart group 을 갖도록 별도 composable 로 분리한다 — 호스트 루트 스코프에 상태를 두면
 * 이후 그 상태를 composition 에서 read 하게 될 때 루트가 재구성되어 계측점(CursorLayer 의
 * `documentToScreenRect` 호출 수)이 격리 회귀와 무관한 이유로 증가한다.
 *
 * 카운팅은 draw 람다가 아닌 상태 변이 지점에서 한다(근거는
 * [CursorLayerBlinkRecompositionGuardTest] KDoc 실측).
 */
@Composable
private fun BlinkIdiomReplica(halfPeriodMs: Long, toggleCount: AtomicInteger) {
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(halfPeriodMs)
            visible = !visible
            toggleCount.incrementAndGet()
        }
    }
    Canvas(modifier = Modifier.size(1.dp)) {
        if (!visible) return@Canvas
        drawRect(color = Color.Black)
    }
}
