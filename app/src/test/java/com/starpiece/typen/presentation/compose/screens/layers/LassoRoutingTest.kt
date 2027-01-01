package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.document.Emu
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.application.viewmodel.element.BundleMovePreview
import com.starpiece.typen.application.viewmodel.element.BundleSelection
import com.starpiece.typen.application.viewmodel.element.LassoKind
import com.starpiece.typen.application.viewmodel.element.LassoOutcome
import com.starpiece.typen.application.viewmodel.element.LassoPathState
import com.starpiece.typen.application.viewmodel.element.LassoSelectionController
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer
import com.starpiece.typen.presentation.input.InputMode
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.Pt
import io.mockk.slot

/**
 * 올가미 모드의 입력 라우팅 — 실 [EditorInputLayer] 를 600 × 1200 px 노드에 호스팅하고 올가미 controller 는 mock 이다.
 *
 * # 주입 경로
 *
 * 손가락은 Compose 테스트 주입기(`performTouchInput`), 스타일러스는 호스트 view 에 `TOOL_TYPE_STYLUS` [MotionEvent] 를 직접
 * dispatch 한다(Compose 주입기는 도구 종류를 정할 수 없다). 문서는 A5 한 장(여백 0), dpi 72 — 1 px = 12,700 EMU.
 *
 * # 오라클
 *
 * | 입력 | 기대 |
 * |---|---|
 * | 스타일러스 (100,100) → (300,100) → (300,300) → (100,300) → 뗌 | `selectByLasso(page, [4 점], 필터)` 1 회 — 점은 누름 · 이동 3 점의 page-local EMU, 획 시작 0 |
 * | 스타일러스 제자리 누름 · 뗌 | 작은 올가미 — `selectNothing` 1, `selectByLasso` 0 |
 * | 손가락 빠른 tap | `selectNothing` 1, `selectByLasso` 0 |
 * | 손가락 정지 hold (long-press 시간 + 50 ms) 뒤 끌고 뗌 | `onLassoLongPress(page, (3,175,000, 3,810,000))` 1, 고르기 · 해제 0 |
 * | 두 손가락 (시작 창 안) | 경로를 거두고 고르지 않는다 — `selectByLasso` · `selectNothing` 0 |
 * | 묶음 경계 위 손가락 끌기 (100,100) → (150,100) → (200,100) | `beginMove` 1, `moveBy(1,270,000, 0)` 1, `finishMove` 1, 고르기 0 |
 * | 묶음 경계 위 손가락 tap | `requestMenu` 1, 이동 0 |
 * | A5 두 장, 묶음 위 손가락 (100,500) → (100,560) → (100,700) — 둘째 장은 y 595.28 + 간격 4.25 = 599.53 px(= 7,560,000 + 54,000 = 7,614,000 EMU)부터 | `rebaseOwner(둘째 장, 0, −7,614,000 ± 1)` 1, `finishMove` 1 |
 * | 묶음 경계 위 스타일러스 (대조) | 올가미 — 작은 올가미 `selectNothing` 1, 이동 0 |
 * | 회색(페이지 밖 — A5 폭 419.53 px 오른쪽) (500,300) 손가락 둘 | 처분 없음 — `selectNothing` · `onTapOutsidePage` · `selectByLasso` 0, 엔진 양보의 `LassoCancel`(`updateLassoPath(null)`) ≥ 1 · 경로 미리보기 0 |
 * | 회색 손가락 tap / 문서 밖(페이지 아래 — 높이 595.28 px 밖) (200,900) 손가락 tap | `selectNothing` 1 · `onTapOutsidePage` 1 / 1 · 0 |
 * | 회색 손가락 뒤 150 ms(창 밖) 두 번째 손가락 / 50 ms(창 안) | 처분 1 · 1, `updateLassoPath(null)` 0(잔여 대기로 넘김) / 처분 0 · 0, `updateLassoPath(null)` ≥ 1(양보) |
 * | 페이지 위 손가락이 slop 을 넘은 뒤 창 안 두 번째 손가락 / 150 ms 뒤 | 경로를 거두고 고르지 않음 / `selectByLasso` 1 |
 * | 회색 스타일러스 누름 · 뗌 | 곧바로 처분 — `selectNothing` 1 · `onTapOutsidePage` 1 |
 * | 회색 손가락이 처분을 기다리는 동안 시스템 취소 | 처분 없음 — `selectNothing` · `onTapOutsidePage` 0, 다음 손가락 끌기는 새 올가미 — `selectByLasso` 1 |
 * | 올가미를 그리다 시스템 취소 / 입력 코루틴 재시작 | 마지막 경로 null, 고르기 · 해제 0 |
 * | 손가락을 slop 안에서 왕복하며 조금 길게 눌렀다 뗌 — 경로 길이 40 px 은 slop 을 넘고 첫 점에서의 거리 10 px 은 넘지 않는다 | 점 — `selectNothing` 1, `selectByLasso` 0 |
 * | 묶음을 끌다 두 번째 손가락 / 시스템 취소 / 입력 코루틴 재시작 | `cancelMove` 1, `finishMove` 0 |
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1000dp-h1600dp")
class LassoRoutingTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = 72f
    private val nodeWidthPx = 600f
    private val nodeHeightPx = 1200f
    private val tag = "inputLayer"
    private val kinds = setOf(LassoKind.HANDWRITING, LassoKind.SHAPE)
    private lateinit var hostView: View
    private var longPressMillis = 0L
    private var touchSlop = 0f
    private var outsidePageTaps = 0
    private val longPresses = mutableListOf<Pair<PageId, PointEMU>>()
    private val paths = mutableListOf<LassoPathState?>()

    // pointerInput key — 바꾸면 진행 중 gesture 의 입력 코루틴이 다시 시작된다.
    private val pen: MutableState<PenConfig> = mutableStateOf(PenConfig(penType = PenType.PEN, baseWidth = Pt(2f)))

    private class Fixture(
        val pageId: PageId,
        val lasso: LassoSelectionController,
        val hw: HandwritingViewModel,
        val secondPageId: PageId? = null
    )

    @Test
    fun `스타일러스 올가미는 손 뗄 때 누름과 이동 점으로 고른다`() {
        val f = host()

        stylus(listOf(100f to 100f, 300f to 100f, 300f to 300f, 100f to 300f))

        verify(exactly = 1) {
            f.lasso.selectByLasso(
                f.pageId,
                listOf(
                    PointEMU(Emu(1_270_000L), Emu(1_270_000L)),
                    PointEMU(Emu(3_810_000L), Emu(1_270_000L)),
                    PointEMU(Emu(3_810_000L), Emu(3_810_000L)),
                    PointEMU(Emu(1_270_000L), Emu(3_810_000L))
                ),
                kinds
            )
        }
        verify(exactly = 0) { f.lasso.selectNothing() }
        verify(atLeast = 1) { f.lasso.updateLassoPath(match { it != null }) }
        verify(atLeast = 1) { f.lasso.updateLassoPath(null) }
        verify(exactly = 0) { f.hw.startLiveStroke(any(), any()) }
    }

    @Test
    fun `스타일러스 제자리 누름은 작은 올가미라 선택을 푼다`() {
        val f = host()

        stylus(listOf(100f to 100f))

        verify(exactly = 1) { f.lasso.selectNothing() }
        verify(exactly = 0) { f.lasso.selectByLasso(any(), any(), any()) }
    }

    @Test
    fun `손가락 빠른 tap 은 선택을 푼다`() {
        val f = host()

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { f.lasso.selectNothing() }
        verify(exactly = 0) { f.lasso.selectByLasso(any(), any(), any()) }
        verify(exactly = 0) { f.hw.startLiveStroke(any(), any()) }
    }

    @Test
    fun `손가락 정지 hold 는 붙여넣기 메뉴를 요청하고 남은 끌기를 흡수한다`() {
        val f = host()

        composeTestRule.onNodeWithTag(tag).performTouchInput { down(0, Offset(250f, 300f)) }
        composeTestRule.mainClock.advanceTimeBy(longPressMillis + 50L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            moveTo(0, Offset(400f, 500f))
            up(0)
        }
        composeTestRule.waitForIdle()

        assertThat(longPresses).containsExactly(f.pageId to PointEMU(Emu(3_175_000L), Emu(3_810_000L)))
        verify(atLeast = 1) { f.lasso.updateLassoPath(null) }
        verify(exactly = 0) { f.lasso.selectByLasso(any(), any(), any()) }
        verify(exactly = 0) { f.lasso.selectNothing() }
    }

    @Test
    fun `두 번째 손가락이 시작 창 안에 오면 올가미를 거두고 고르지 않는다`() {
        val f = host()

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            down(1, Offset(350f, 300f))
            moveTo(0, Offset(230f, 300f))
            moveTo(1, Offset(380f, 300f))
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(atLeast = 1) { f.lasso.updateLassoPath(null) }
        verify(exactly = 0) { f.lasso.selectByLasso(any(), any(), any()) }
        verify(exactly = 0) { f.lasso.selectNothing() }
    }

    @Test
    fun `회색에서 시작한 두 손가락은 선택과 IME 를 그대로 두고 viewport 로 넘긴다`() {
        val f = host()

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(500f, 300f))
            down(1, Offset(560f, 300f))
            moveTo(0, Offset(480f, 300f))
            moveTo(1, Offset(590f, 300f))
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 0) { f.lasso.selectNothing() }
        verify(exactly = 0) { f.lasso.selectByLasso(any(), any(), any()) }
        assertThat(outsidePageTaps).isEqualTo(0)
        // 양보 갈래가 돌았다 — 회색은 경로를 내지 않으므로 경로 거둠은 엔진 승격의 LassoCancel 뿐이다.
        verify(atLeast = 1) { f.lasso.updateLassoPath(null) }
        verify(exactly = 0) { f.lasso.updateLassoPath(match { it != null }) }
    }

    @Test
    fun `대조 - 회색 손가락 tap 은 선택을 풀고 IME 를 끈다`() {
        val f = host()

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(500f, 300f))
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { f.lasso.selectNothing() }
        assertThat(outsidePageTaps).isEqualTo(1)
    }

    @Test
    fun `대조 - 문서 밖 손가락 tap 은 선택만 풀고 IME 는 그대로다`() {
        val f = host()

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(200f, 900f))
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { f.lasso.selectNothing() }
        assertThat(outsidePageTaps).isEqualTo(0)
    }

    @Test
    fun `회색 시작 뒤 창이 닫힌 다음 온 두 번째 손가락은 처분을 막지 못한다`() {
        val f = host()

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(500f, 300f))
            advanceEventTime(150L)
            down(1, Offset(560f, 300f))
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { f.lasso.selectNothing() }
        assertThat(outsidePageTaps).isEqualTo(1)
        // 처분 갈래 — 양보하지 않았으므로 LassoCancel 이 없다(두 손가락은 잔여 대기가 받는다).
        verify(exactly = 0) { f.lasso.updateLassoPath(null) }
    }

    @Test
    fun `대조 - 회색 시작 뒤 50 ms 에 온 두 번째 손가락은 처분하지 않는다`() {
        val f = host()

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(500f, 300f))
            advanceEventTime(50L)
            down(1, Offset(560f, 300f))
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 0) { f.lasso.selectNothing() }
        assertThat(outsidePageTaps).isEqualTo(0)
        verify(atLeast = 1) { f.lasso.updateLassoPath(null) }
    }

    @Test
    fun `페이지 위 손가락이 slop 을 넘은 뒤에도 창 안 두 번째 손가락이면 올가미를 거둔다`() {
        val f = host()

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            moveTo(0, Offset(250f + touchSlop + 10f, 300f))
            down(1, Offset(400f, 300f))
            moveTo(0, Offset(250f + touchSlop + 30f, 300f))
            moveTo(1, Offset(420f, 300f))
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(atLeast = 1) { f.lasso.updateLassoPath(null) }
        verify(exactly = 0) { f.lasso.selectByLasso(any(), any(), any()) }
        verify(exactly = 0) { f.lasso.selectNothing() }
    }

    @Test
    fun `대조 - 창이 닫힌 뒤 온 두 번째 손가락은 올가미를 거두지 않는다`() {
        val f = host()

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            moveTo(0, Offset(250f + touchSlop + 10f, 300f))
            advanceEventTime(150L)
            down(1, Offset(400f, 300f))
            moveTo(0, Offset(250f + touchSlop + 30f, 300f))
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { f.lasso.selectByLasso(any(), any(), any()) }
    }

    @Test
    fun `대조 - 회색 스타일러스는 곧바로 선택을 풀고 IME 를 끈다`() {
        val f = host()

        stylus(listOf(500f to 300f))

        verify(exactly = 1) { f.lasso.selectNothing() }
        assertThat(outsidePageTaps).isEqualTo(1)
    }

    @Test
    fun `묶음 경계 위 손가락 끌기는 묶음을 옮긴다`() {
        val f = host(bundleOwnerHit = true)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(100f, 100f))
            moveTo(0, Offset(150f, 100f))
            moveTo(0, Offset(200f, 100f))
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { f.lasso.beginMove() }
        verify(exactly = 1) { f.lasso.moveBy(Emu(1_270_000L), Emu(0L)) }
        verify(exactly = 1) { f.lasso.finishMove() }
        verify(exactly = 0) { f.lasso.cancelMove() }
        verify(exactly = 0) { f.lasso.selectByLasso(any(), any(), any()) }
        verify(exactly = 0) { f.lasso.selectNothing() }
    }

    @Test
    fun `묶음 경계 위 손가락 tap 은 메뉴를 다시 띄운다`() {
        val f = host(bundleOwnerHit = true)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(100f, 100f))
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { f.lasso.requestMenu() }
        verify(exactly = 0) { f.lasso.beginMove() }
        verify(exactly = 0) { f.lasso.selectNothing() }
    }

    @Test
    fun `묶음을 아래 페이지 band 로 끌면 그 페이지 기준으로 재기준한다`() {
        val f = host(bundleOwnerHit = true, pageCount = 2)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(100f, 500f))
            moveTo(0, Offset(100f, 560f))
            moveTo(0, Offset(100f, 700f))
            up(0)
        }
        composeTestRule.waitForIdle()

        // 위 장 원점 − 아래 장 원점 = (0, −(A5 높이 7,560,000 + 페이지 사이 간격 54,000) = −7,614,000) — 주축 원점 차는
        //   px 에서 EMU 로 바꿔 ±1 EMU 반올림 여유.
        // 값 타입 인자는 match 람다에 원시 값으로 와 ClassCastException 이다 — 잡은 뒤 단언한다.
        val originDeltaY = slot<Emu>()
        verify(exactly = 1) {
            f.lasso.rebaseOwner(checkNotNull(f.secondPageId), Emu(0L), capture(originDeltaY))
        }
        assertThat(kotlin.math.abs(originDeltaY.captured.value + 7_614_000L)).isAtMost(1L)
        verify(exactly = 1) { f.lasso.finishMove() }
        verify(exactly = 0) { f.lasso.cancelMove() }
    }

    @Test
    fun `대조 - 묶음 경계 위 스타일러스는 올가미다`() {
        val f = host(bundleOwnerHit = true)

        stylus(listOf(100f to 100f))

        verify(exactly = 1) { f.lasso.selectNothing() }
        verify(exactly = 0) { f.lasso.beginMove() }
        verify(exactly = 0) { f.lasso.requestMenu() }
    }

    // ========================================================================
    // 진행 중 조작을 끊는 입력 — 확정하지 않는다
    // ========================================================================

    @Test
    fun `묶음을 끌다 두 번째 손가락이 닿으면 이동을 되돌리고 확정하지 않는다`() {
        val f = host(bundleOwnerHit = true)
        startBundleDrag(f)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(1, Offset(350f, 300f))
            moveTo(1, Offset(380f, 300f))
        }
        composeTestRule.waitForIdle()
        // 손을 떼기 전 — 두 번째 손가락이 닿은 프레임에 되돌린다.
        verify(exactly = 1) { f.lasso.cancelMove() }

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { f.lasso.cancelMove() }
        verify(exactly = 0) { f.lasso.finishMove() }
    }

    @Test
    fun `묶음을 끌다 시스템 취소 - 이동을 되돌리고 확정하지 않는다`() {
        val f = host(bundleOwnerHit = true)
        startBundleDrag(f)

        composeTestRule.onNodeWithTag(tag).performTouchInput { cancel() }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { f.lasso.cancelMove() }
        verify(exactly = 0) { f.lasso.finishMove() }
    }

    @Test
    fun `묶음을 끌다 입력 코루틴이 다시 시작되면 이동을 되돌리고 떼도 확정하지 않는다`() {
        val f = host(bundleOwnerHit = true)
        startBundleDrag(f)

        restartInputCoroutine()
        composeTestRule.onNodeWithTag(tag).performTouchInput { up(0) }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { f.lasso.cancelMove() }
        verify(exactly = 0) { f.lasso.finishMove() }
    }

    @Test
    fun `올가미를 그리다 시스템 취소 - 경로를 거두고 고르지도 풀지도 않는다`() {
        val f = host()
        startLassoDrawing()

        composeTestRule.onNodeWithTag(tag).performTouchInput { cancel() }
        composeTestRule.waitForIdle()

        assertThat(paths.last()).isNull()
        verify(exactly = 0) { f.lasso.selectByLasso(any(), any(), any()) }
        verify(exactly = 0) { f.lasso.selectNothing() }
    }

    @Test
    fun `올가미를 그리다 입력 코루틴이 다시 시작되면 경로를 거두고 떼도 고르지 않는다`() {
        val f = host()
        startLassoDrawing()

        restartInputCoroutine()
        assertThat(paths.last()).isNull()
        composeTestRule.onNodeWithTag(tag).performTouchInput { up(0) }
        composeTestRule.waitForIdle()

        assertThat(paths.last()).isNull()
        verify(exactly = 0) { f.lasso.selectByLasso(any(), any(), any()) }
        verify(exactly = 0) { f.lasso.selectNothing() }
    }

    @Test
    fun `회색에서 시작한 손가락이 기다리는 동안 시스템 취소 - 선택과 IME 를 그대로 두고 다음 손가락은 올가미다`() {
        val f = host()

        composeTestRule.onNodeWithTag(tag).performTouchInput { down(0, Offset(500f, 300f)) }
        composeTestRule.onNodeWithTag(tag).performTouchInput { cancel() }
        composeTestRule.waitForIdle()

        verify(exactly = 0) { f.lasso.selectNothing() }
        assertThat(outsidePageTaps).isEqualTo(0)

        // 취소가 대기를 끝냈다 — 다음 누름은 남은 대기에 삼켜지지 않고 새 올가미가 된다.
        startLassoDrawing()
        composeTestRule.onNodeWithTag(tag).performTouchInput { up(0) }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { f.lasso.selectByLasso(any(), any(), any()) }
        verify(exactly = 0) { f.lasso.selectNothing() }
        assertThat(outsidePageTaps).isEqualTo(0)
    }

    @Test
    fun `손가락을 제자리에서 왕복하며 조금 길게 눌렀다 떼면 경로가 slop 보다 길어도 점이라 선택을 푼다`() {
        val f = host()
        // 전제 — 한 번의 이동(10 px)은 slop 안이고, 이동을 모두 더한 경로(40 px)는 slop 밖이다.
        assertThat(touchSlop).isGreaterThan(10f)
        assertThat(touchSlop).isLessThan(40f)

        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(250f, 300f))
            advanceEventTime(150L)
            moveTo(0, Offset(260f, 300f))
            moveTo(0, Offset(250f, 300f))
            moveTo(0, Offset(260f, 300f))
            moveTo(0, Offset(250f, 300f))
            up(0)
        }
        composeTestRule.waitForIdle()

        verify(exactly = 1) { f.lasso.selectNothing() }
        verify(exactly = 0) { f.lasso.selectByLasso(any(), any(), any()) }
        assertThat(longPresses).isEmpty()
    }

    // ========================================================================
    // helpers
    // ========================================================================

    /** 묶음 위 손가락을 100 px 끈 채로 둔다 — 이동이 실제로 진행 중임을 먼저 단언한다. */
    private fun startBundleDrag(f: Fixture) {
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(100f, 100f))
            moveTo(0, Offset(150f, 100f))
            moveTo(0, Offset(200f, 100f))
        }
        composeTestRule.waitForIdle()
        verify(exactly = 1) { f.lasso.beginMove() }
        verify(exactly = 1) { f.lasso.moveBy(Emu(1_270_000L), Emu(0L)) }
        verify(exactly = 0) { f.lasso.cancelMove() }
    }

    /** 손가락으로 올가미를 그리는 중으로 둔다 — 진행 경로가 실제로 떠 있음을 먼저 단언한다. */
    private fun startLassoDrawing() {
        composeTestRule.onNodeWithTag(tag).performTouchInput {
            down(0, Offset(100f, 100f))
            moveTo(0, Offset(300f, 100f))
            moveTo(0, Offset(300f, 300f))
        }
        composeTestRule.waitForIdle()
        assertThat(paths.last()?.points).containsExactly(
            PointEMU(Emu(1_270_000L), Emu(1_270_000L)),
            PointEMU(Emu(3_810_000L), Emu(1_270_000L)),
            PointEMU(Emu(3_810_000L), Emu(3_810_000L))
        ).inOrder()
    }

    private fun restartInputCoroutine() {
        pen.value = PenConfig(penType = PenType.PEN, baseWidth = Pt(3f))
        composeTestRule.waitForIdle()
    }

    private var nextDownTime = 1_000L

    /** 스타일러스로 [points] 첫 점 누름 → 나머지 점 이동 → 마지막 점에서 뗌. */
    private fun stylus(points: List<Pair<Float, Float>>) {
        val downTime = nextDownTime
        nextDownTime += 1_000L
        var t = downTime + 16L
        val (x0, y0) = points.first()
        dispatch(MotionEvent.ACTION_DOWN, downTime, t, x0, y0)
        for ((x, y) in points.drop(1)) {
            t += 16L
            dispatch(MotionEvent.ACTION_MOVE, downTime, t, x, y)
        }
        val (xl, yl) = points.last()
        dispatch(MotionEvent.ACTION_UP, downTime, t + 16L, xl, yl)
    }

    private fun dispatch(action: Int, downTime: Long, eventTime: Long, x: Float, y: Float) {
        val properties = MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_STYLUS
        }
        val coords = MotionEvent.PointerCoords().apply {
            this.x = x
            this.y = y
            pressure = 0.5f
            size = 1f
        }
        val event = MotionEvent.obtain(
            downTime, eventTime, action, 1, arrayOf(properties), arrayOf(coords),
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0
        )
        composeTestRule.runOnUiThread { hostView.dispatchTouchEvent(event) }
        event.recycle()
        composeTestRule.waitForIdle()
    }

    /**
     * @param bundleOwnerHit true 면 첫 페이지 소유 묶음이 선택돼 있고 어디를 눌러도 그 경계 안이다.
     */
    private fun host(bundleOwnerHit: Boolean = false, pageCount: Int = 1): Fixture {
        val base = Document.createEmpty().pages.first() as PermanentPage
        val pages = List(pageCount) { index ->
            PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings(
                    pageSize = PageSize.A5,
                    margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
                ),
                overlays = emptyList(),
                // 둘째 장부터는 빈 흐름 — 문단 id 가 장 사이에 겹치지 않게.
                flow = if (index == 0) base.flow else TextFlow(paragraphs = emptyList()),
                ephemeralPageIds = emptyList()
            )
        }
        val page = pages.first()
        val document = Document(id = DocumentId.generate(), pages = pages.map { it as Page }, metadata = null)
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.selection } returns
            MutableStateFlow(Selection.collapsed(Cursor(page.flow.paragraphs.first().id, 0))).asStateFlow()
        every { editorViewModel.document } returns MutableStateFlow(document).asStateFlow()
        val hw = mockk<HandwritingViewModel>(relaxed = true)
        val lasso = mockk<LassoSelectionController>(relaxed = true)
        val selection = if (bundleOwnerHit) BundleSelection(page.id, listOf(ElementId("a"), ElementId("b"))) else null
        every { lasso.selection } returns MutableStateFlow(selection).asStateFlow()
        // 이동 중 소유 페이지 — 실 controller 는 beginMove 가 미리보기를 낸다. 묶음은 첫 장 소유.
        val preview = if (bundleOwnerHit) BundleMovePreview(page.id, page.id, emptyList(), PointEMU(Emu(0L), Emu(0L))) else null
        every { lasso.movePreview } returns MutableStateFlow(preview).asStateFlow()
        every { lasso.contains(any(), any()) } returns bundleOwnerHit
        every { lasso.selectByLasso(any(), any(), any()) } returns LassoOutcome.None
        every { lasso.updateLassoPath(any()) } answers { paths += firstArg<LassoPathState?>() }
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        composeTestRule.setContent {
            hostView = LocalView.current
            longPressMillis = LocalViewConfiguration.current.longPressTimeoutMillis
            touchSlop = LocalViewConfiguration.current.touchSlop
            val density = LocalDensity.current
            Box(Modifier.size(with(density) { nodeWidthPx.toDp() }, with(density) { nodeHeightPx.toDp() })) {
                EditorInputLayer(
                    documentProvider = { document },
                    inputMode = InputMode.Lasso,
                    fingerAsPenEnabled = false,
                    penConfig = pen.value,
                    eraserTipConfig = PenConfig(penType = PenType.ERASER),
                    rotationSnapEnabled = true,
                    handwritingViewModel = hw,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = viewportManager,
                    transformStateProvider = { TransformState.IDENTITY },
                    dpi = dpi,
                    tickClock = { composeTestRule.mainClock.currentTime },
                    lassoController = lasso,
                    lassoKindsProvider = { kinds },
                    onLassoLongPress = { pageId, point -> longPresses += pageId to point },
                    onTapOutsidePage = { outsidePageTaps++ },
                    modifier = Modifier.testTag(tag)
                )
            }
        }
        composeTestRule.waitForIdle()
        return Fixture(page.id, lasso, hw, pages.getOrNull(1)?.id)
    }
}
