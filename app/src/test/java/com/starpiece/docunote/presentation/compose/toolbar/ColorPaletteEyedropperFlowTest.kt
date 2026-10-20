package com.starpiece.docunote.presentation.compose.toolbar

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.HighlighterColors
import com.starpiece.docunote.presentation.compose.components.ModeHintBannerTestTags
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.atomic.AtomicInteger

/**
 * [ColorPaletteSelector] 의 스포이드 흐름 — 격자 카드의 "스포이드" 항목 → 스포이드 카드 → 고르기
 * 적용 · 최근 색 기록 → 격자 카드 복귀, 취소(배너 · Back · Esc) → 격자 카드, 그림 해제, 양보 유지, 그림을 늦게
 * 내는 provider 의 기다림(격자 카드 유지 · 다시 누름 무시 · 기다리는 사이 닫으면 그림을 쓰지 않고 해제).
 *
 * # 호스팅
 *
 * 형광펜 표면(팔레트 [HighlighterColors.ALL] · 표면 알파 `0x80`, 태그 `highlighterColor`)으로 셀렉터를
 * 호스팅한다 — 표면 알파 합성이 결과에 드러난다. provider 는 균일 초록(`0xFF00FF00`) 2000 × 1200
 * 스냅샷(원점 `(0, 0)`, 고를 영역 전체)을 돌려준다 — 창 원점이 어디든 카드 가운데 tap 이 영역 안
 * 초록 화소가 된다. 고른 색 = `composeSurfaceColor(0x80, 0x00FF00)` = `0x8000FF00`, 기록 RGB = `0x00FF00`.
 *
 * # guard-first RED
 *
 * 스텁(provider · 항목 콜백을 받되 무시)에서는 "스포이드" 항목이 없어 진입 leg 가 모두 실패한다.
 * provider 미전달 → 항목 없음 · 기존 격자 탭 커밋은 스텁에서도 통과하는 대조다.
 *
 * 양보 단언(왕복 중 이벤트 `[true]`)은 스텁에서는 진입 실패로 함께 실패한다 — 판별력은 표시 방식별로
 * `PaletteModalWindow(` 호출 자리를 나눈 임시 변이에서 카드 교체마다 창이 다시 만들어져
 * `[true, false, true, false, true]`(열림 · 스포이드 진입 · 격자 복귀)로 실패하는 것으로 관측한다.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ColorPaletteEyedropperFlowTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private val committed = mutableListOf<Int>()
    private val recorded = mutableListOf<Int>()
    private val claims = mutableListOf<Boolean>()
    private val snapshots = mutableListOf<DocumentColorSnapshot>()
    private val lifecycleOwner = FlowTestLifecycleOwner().apply { registry.currentState = Lifecycle.State.RESUMED }

    private fun host(provider: (suspend () -> DocumentColorSnapshot?)? = { greenSnapshot().also { snapshots += it } }) {
        composeRule.setContent {
            DocunoteTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                    Box(Modifier.size(1280.dp, 800.dp)) {
                        ColorPaletteSelector(
                            palette = HighlighterColors.ALL,
                            currentColor = HighlighterColors.YELLOW,
                            onColorSelected = { committed += it },
                            surfaceTag = "highlighterColor",
                            customAlpha = 0x80,
                            onFocusClaimChanged = { claims += it },
                            onRecentColorUsed = { recorded += it },
                            documentColorSnapshotProvider = provider,
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun openGrid() {
        composeRule.onNodeWithTag("paletteTrigger-highlighterColor").performClick()
        composeRule.waitForIdle()
    }

    private fun enterEyedropper() {
        openGrid()
        composeRule.onNodeWithTag("palettePicker-eyedropper").performClick()
        composeRule.waitForIdle()
    }

    private fun tapCardCenter() {
        composeRule.onNodeWithTag(EyedropperCardTestTags.CARD).performTouchInput { click(center) }
        composeRule.waitForIdle()
    }

    private fun assertGridShownAndCardGone() {
        composeRule.onAllNodesWithTag("palettePopup-content").assertCountEquals(1)
        composeRule.onAllNodesWithTag(EyedropperCardTestTags.CARD).assertCountEquals(0)
    }

    /** 대조 — provider 가 없으면 격자 카드에 스포이드 항목이 없다. */
    @Test
    fun `provider가 없으면 격자 카드에 스포이드 항목이 없다`() {
        host(provider = null)
        openGrid()

        composeRule.onAllNodesWithTag("palettePicker-eyedropper").assertCountEquals(0)
    }

    /** 대조 — 기존 격자 탭은 그대로 커밋하고 닫는다(기록 없음). */
    @Test
    fun `격자 스와치 탭은 그대로 커밋하고 팔레트를 닫는다`() {
        host()
        openGrid()

        composeRule.onNodeWithTag("palettePopup-content").performTouchInput { click(Offset(36f, 36f)) }
        composeRule.waitForIdle()

        assertThat(committed).hasSize(1)
        assertThat(recorded).isEmpty()
        composeRule.onAllNodesWithTag("palettePopup-content").assertCountEquals(0)
    }

    @Test
    fun `스포이드 항목을 누르면 provider 그림으로 스포이드 카드가 뜬다`() {
        host()
        enterEyedropper()

        assertThat(snapshots).hasSize(1)
        composeRule.onAllNodesWithTag(EyedropperCardTestTags.CARD).assertCountEquals(1)
        composeRule.onAllNodesWithTag("palettePopup-content").assertCountEquals(0)
    }

    @Test
    fun `provider가 그림을 내지 못하면 격자 카드에 머문다`() {
        host(provider = { null })
        enterEyedropper()

        assertGridShownAndCardGone()
    }

    @Test
    fun `고르면 표면 알파로 합성해 적용하고 RGB를 기록한 뒤 격자 카드로 돌아온다`() {
        host()
        enterEyedropper()

        tapCardCenter()

        assertWithMessage("적용 색").that(committed).containsExactly(0x8000FF00.toInt())
        assertWithMessage("기록 RGB").that(recorded).containsExactly(0x00FF00)
        assertGridShownAndCardGone()
    }

    @Test
    fun `배너 취소는 적용 · 기록 없이 격자 카드로 돌아온다`() {
        host()
        enterEyedropper()

        composeRule.onNodeWithTag(ModeHintBannerTestTags.CANCEL).performClick()
        composeRule.waitForIdle()

        assertThat(committed).isEmpty()
        assertThat(recorded).isEmpty()
        assertGridShownAndCardGone()
    }

    @Test
    fun `Back은 적용 · 기록 없이 격자 카드로 돌아온다`() {
        host()
        enterEyedropper()

        val root = composeRule.onNodeWithTag("paletteModal-root").fetchSemanticsNode().root as ViewRootForTest
        val window = (root.view.parent as DialogWindowProvider).window
        composeRule.runOnUiThread {
            window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        }
        composeRule.waitForIdle()

        assertThat(committed).isEmpty()
        assertThat(recorded).isEmpty()
        assertGridShownAndCardGone()
    }

    @Test
    fun `Esc는 적용 · 기록 없이 격자 카드로 돌아온다`() {
        host()
        enterEyedropper()

        composeRule.onNodeWithTag("paletteModal-root").performKeyInput { pressKey(Key.Escape) }
        composeRule.waitForIdle()

        assertThat(committed).isEmpty()
        assertThat(recorded).isEmpty()
        assertGridShownAndCardGone()
    }

    @Test
    fun `그림은 고르기 · 취소 · 일시정지 닫힘 어느 경로로 나가도 해제된다`() {
        host()

        enterEyedropper()
        tapCardCenter()
        assertWithMessage("고르기 뒤 해제").that(snapshots[0].bitmap.isRecycled).isTrue()

        composeRule.onNodeWithTag("palettePicker-eyedropper").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ModeHintBannerTestTags.CANCEL).performClick()
        composeRule.waitForIdle()
        assertWithMessage("취소 뒤 해제").that(snapshots[1].bitmap.isRecycled).isTrue()

        composeRule.onNodeWithTag("palettePicker-eyedropper").performClick()
        composeRule.waitForIdle()
        composeRule.runOnUiThread { lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE) }
        composeRule.waitForIdle()
        assertWithMessage("일시정지 닫힘 뒤 해제").that(snapshots[2].bitmap.isRecycled).isTrue()
        composeRule.onAllNodesWithTag("paletteModal-root").assertCountEquals(0)
    }

    @Test
    fun `그림을 기다리는 동안 격자 카드에 머물고 다시 누른 요청은 무시한다`() {
        val gate = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        host(provider = gatedProvider(gate, calls))
        enterEyedropper()

        assertGridShownAndCardGone()
        composeRule.onNodeWithTag("palettePicker-eyedropper").performClick()
        composeRule.waitForIdle()
        assertWithMessage("기다리는 중 다시 누른 요청이 provider 를 또 불렀다").that(calls.get()).isEqualTo(1)

        gate.complete(Unit)
        composeRule.waitForIdle()

        assertThat(snapshots).hasSize(1)
        composeRule.onAllNodesWithTag(EyedropperCardTestTags.CARD).assertCountEquals(1)
    }

    @Test
    fun `그림을 기다리는 사이 팔레트를 닫으면 스포이드 카드로 다시 열지 않고 그림을 해제한다`() {
        val gate = CompletableDeferred<Unit>()
        host(provider = gatedProvider(gate, AtomicInteger()))
        enterEyedropper()

        // 기다리는 사이 격자 스와치를 골라 팔레트가 닫혔다.
        composeRule.onNodeWithTag("palettePopup-content").performTouchInput { click(Offset(36f, 36f)) }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("paletteModal-root").assertCountEquals(0)

        gate.complete(Unit)
        composeRule.waitForIdle()

        assertWithMessage("전제 — provider 가 그림을 냈다").that(snapshots).hasSize(1)
        composeRule.onAllNodesWithTag("paletteModal-root").assertCountEquals(0)
        composeRule.onAllNodesWithTag(EyedropperCardTestTags.CARD).assertCountEquals(0)
        assertWithMessage("쓰지 않은 그림은 해제한다").that(snapshots[0].bitmap.isRecycled).isTrue()
    }

    /** 같은 창 안 카드 교체 — 격자 → 스포이드 → 격자 왕복 동안 양보는 끊기지 않는다. */
    @Test
    fun `스포이드 왕복 동안 양보 이벤트는 열림 한 번뿐이다`() {
        host()
        enterEyedropper()
        tapCardCenter()

        assertWithMessage("격자 → 스포이드 → 격자 왕복 중 양보 이벤트").that(claims).containsExactly(true)
    }

    /** [gate] 가 열릴 때까지 그림을 내지 않는 provider — 보이는 페이지 원본을 기다리는 동안의 모사. 부른 횟수를 [calls] 에 센다. */
    private fun gatedProvider(gate: CompletableDeferred<Unit>, calls: AtomicInteger): suspend () -> DocumentColorSnapshot? = {
        calls.incrementAndGet()
        gate.await()
        greenSnapshot().also { snapshots += it }
    }

    /** 균일 초록 2000 × 1200 스냅샷 — 원점 (0, 0), 고를 영역 전체. */
    private fun greenSnapshot(): DocumentColorSnapshot {
        val bitmap = Bitmap.createBitmap(2000, 1200, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xFF00FF00.toInt())
        return DocumentColorSnapshot(bitmap, IntOffset(0, 0), listOf(IntRect(0, 0, 2000, 1200)))
    }
}

private class FlowTestLifecycleOwner : LifecycleOwner {
    val registry: LifecycleRegistry = LifecycleRegistry.createUnsafe(this)
    override val lifecycle: Lifecycle get() = registry
}
