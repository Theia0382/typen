package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.document.Emu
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
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.domain.testing.createSimpleDocument
import com.starpiece.typen.document.CaretPosition
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.document.layout.domain.testing.createMockTextMeasurement
import com.starpiece.typen.core.rendering.PageViewport
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.presentation.compose.screens.fixtures.CompositionCountTracer
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [CursorLayer] 의 caret blink 토글이 CursorLayer 자신의 recomposition 을 유발하지 않음을
 * (draw-only invalidation 성질) composable 본문 실행 수 counting 으로 봉인하는 가드.
 *
 * # 계측점 — Compose 추적 후크의 `CursorLayer` 본문 시작
 *
 * [CompositionCountTracer] 가 Compose 런타임의 추적 후크로 [CursorLayer] 본문이 시작될 때마다 센다 —
 * 컴파일러가 restartable composable 본문마다 넣는 추적 호출이 그 함수의 FQN 을 싣는다. 이 수가 곧
 * CursorLayer recomposition 수다. 프로덕션 코드에 후크를 두지 않는다.
 *
 * # 네 레그 구성 (vacuous 차단)
 *
 * 0. **관측 비공허 레그**: 최초 composition 뒤 계측 수가 1 이상이다(`c0 ≥ 1`) — 테스트 빌드에 추적
 *    호출이 없어 계측이 늘 0 이면 여기서 실패한다.
 * 1. **핵심 단언**: `mainClock.advanceTimeBy(1600)` (blink 토글 3 회 결정론 구동 —
 *    [BlinkIdiomVirtualTimeProbeTest] 실측) 전후로 계측점 호출 수가 불변이다(`c1 == c0`).
 * 2. **토글 실발생 레그**(vacuous 차단 의무 ①): `c1 == c0` 만으로는 "그 구간에 토글이 0 회였다"
 *    와 구분되지 않는다. 같은 회차 안에 동일 관용구(LaunchedEffect + delay(500) + boolean 을
 *    draw 람다에서 read)를 호스팅한 보조 노드를 두어, `advanceTimeBy(1600)` 후 토글이 3 회
 *    이상 실제로 일어났음을 독립적으로 단언한다.
 *
 *    **계측 지점 — 상태 변이 지점 (draw 지점 아님, 실측 근거)**: 이 카운터는 draw 람다 안이
 *    아니라 `LaunchedEffect` 안 `visible = !visible` 직후(상태 변이 시점)에서 증가한다. 본
 *    project 의 Robolectric Compose 테스트 구성(`Config(manifest = Config.NONE)`, SDK 는 전역 `robolectric.properties`)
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
 * 계측점을 오염시키지 않도록 격리한다. `caretPosition` 은 CursorLayer 의 hoist 인자로 직접
 * 조립해 넘긴다([CursorLayerIsolationAbsenceGuardTest] 와 동일 수단 — 조립 방식 분열 금지).
 * 토글 실발생 대조 노드는 파일 로컬 private composable
 * (`BlinkIdiomReplica`)로 분리해 자체 restart group 을 갖게 한다 — 그 노드의 상태 read 가
 * 루트 restart group 을 재구성시켜 계측점을 오염시킬 여지를 구조적으로 없앤다.
 *
 * fixture 자가 단언은 [CursorLayerTestTags.CARET_CANVAS] 노드의 `assertExists()` 다 — page
 * culling early-return 을 통과해 caret Canvas 가 실제 배치됐음을 계측 단언과 분리해 확인한다.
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
@Config(manifest = Config.NONE)
class CursorLayerBlinkRecompositionGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** caret blink 관용구의 반주기(ms) — CursorLayer 의 실제 상수값과 동일 (500ms). */
    private val HALF_PERIOD_MS = 500L

    private val tracer = CompositionCountTracer(listOf(CURSOR_LAYER_FQN))

    @Before
    fun installTracer() = tracer.install()

    @After
    fun uninstallTracer() = tracer.uninstall()

    @Test
    fun blink_toggle_does_not_recompose_cursor_layer() {
        val document = createSimpleDocument("caret host paragraph")
        val page = document.pages.first() as PermanentPage
        val paragraph = page.flow.paragraphs.first()
        val cursorA = Cursor(paragraphId = paragraph.id, charOffset = 0)
        val cursorB = Cursor(paragraphId = paragraph.id, charOffset = 1)

        val caretPosition = CaretPosition(
            pageId = page.id,
            rect = RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(100_000L), bottom = Emu(200_000L)),
            baselineOffsetEmu = Emu(160_000L)
        )

        val pageViewports = listOf(PageViewport(page = page, pageOriginContentPx = PointPx.ORIGIN))

        val cursorState = mutableStateOf(cursorA)
        val toggleCount = AtomicInteger(0)

        composeTestRule.setContent {
            CursorLayer(
                cursor = cursorState.value,
                caretPosition = caretPosition,
                pageViewports = pageViewports,
                dpi = 160f
            )

            // 토글 실발생 대조 노드(vacuous 차단 의무 ①) — CursorLayer 와 별개로 동일 관용구를
            // 호스팅해 advanceTimeBy 가 실제로 토글을 구동함을 독립 확증한다. 자체 restart
            // group 을 갖는 private composable 로 분리해 계측점 오염 경로를 차단한다.
            BlinkIdiomReplica(halfPeriodMs = HALF_PERIOD_MS, toggleCount = toggleCount)
        }
        composeTestRule.waitForIdle()

        // fixture 자가 단언 — page culling early-return 을 통과해 caret Canvas 가 실제 배치됐다
        // (계측 단언과 분리 배치 — 엉뚱한 이유의 RED 를 유효 RED 로 계상하지 않는다).
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()

        val c0 = tracer.count(CURSOR_LAYER_FQN)
        // 관측 비공허 레그 — 계측이 실제 composition 을 관측한다.
        assertThat(c0).isAtLeast(1)

        // blink 토글 3 회 결정론 구동 (BlinkIdiomVirtualTimeProbeTest 실측 전제).
        composeTestRule.mainClock.advanceTimeBy(1600L)
        composeTestRule.waitForIdle()
        val c1 = tracer.count(CURSOR_LAYER_FQN)

        // 토글 실발생 레그 — 같은 구간에 토글이 실제로 3 회 이상 일어났음을 독립 확증.
        assertThat(toggleCount.get()).isAtLeast(3)

        // 핵심 단언 — blink 토글은 CursorLayer 의 recomposition 을 유발하지 않는다(draw-only).
        assertThat(c1).isEqualTo(c0)

        // 대조 레그(vacuous 차단 의무 ②) — cursor 상태 변경은 실제로 recomposition 을 유발하고
        // counter 가 이를 정확히 센다는 자기 증명.
        composeTestRule.runOnIdle { cursorState.value = cursorB }
        composeTestRule.waitForIdle()
        val c2 = tracer.count(CURSOR_LAYER_FQN)
        assertThat(c2).isGreaterThan(c1)
    }
}

/**
 * [CursorLayer] 의 blink 관용구(LaunchedEffect + `delay` 반주기 + boolean, draw 람다에서만 read)
 * 를 동형으로 재조립한 대조 노드 — `advanceTimeBy` 가 delay 루프를 실제로 구동함을 독립 확증한다.
 *
 * 자체 restart group 을 갖도록 별도 composable 로 분리한다 — 호스트 루트 스코프에 상태를 두면
 * 이후 그 상태를 composition 에서 read 하게 될 때 루트가 재구성되어 계측점(CursorLayer 본문
 * 실행 수)이 격리 회귀와 무관한 이유로 증가한다.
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

private const val CURSOR_LAYER_FQN = "com.starpiece.typen.presentation.compose.screens.layers.CursorLayer"
