package com.starpiece.docunote.presentation.compose.toolbar

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowWindowManagerImpl

/**
 * [PaletteModalWindow] 창 골격의 성질(focus 전체 창·시스템 제스처 비제외·dim·바깥 tap 판정·
 * Esc·창 안 focus 유지·일시정지 닫힘)과 카드 배치([placePaletteCard] 결선)를 실 호스팅으로
 * 봉인한다. 이름·메시지에 결정·방침 ID 를 두지 않는다 — 오라클은 좌표·flags·이벤트 목록
 * 리터럴이다.
 *
 * `w1280dp-h800dp-land-mdpi` 로 호스팅한다(`1dp = 1px`) — [ColorPalettePopupFlagsGuardTest]
 * 동형 관용구, `createAndroidComposeRule<ComponentActivity>` 로 windowManager shadow·
 * activity dispatcher 에 접근한다.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land-mdpi")
class PaletteModalWindowTest : BaseTest() {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var dismissEvents: MutableList<Unit>
    private lateinit var focusClaimEvents: MutableList<Boolean>
    private lateinit var visibleState: androidx.compose.runtime.MutableState<Boolean>

    /**
     * 앵커 Box(기본 시작 1000dp·위 100dp·48dp) 안에 [PaletteModalWindow] 를 조건부로
     * 호스팅한다. 카드 콘텐츠는 [defaultCardContent] — 세로 안쪽 여백 8dp(생산 코드)를 더하면
     * 최종 카드가 정확히 240×300dp 가 되도록 내부 높이를 284dp 로 잡는다.
     */
    private fun hostWindow(
        anchorX: androidx.compose.ui.unit.Dp = DefaultAnchorX,
        anchorY: androidx.compose.ui.unit.Dp = DefaultAnchorY,
        lifecycleOwner: LifecycleOwner? = null,
        cardContent: @androidx.compose.runtime.Composable () -> Unit = { defaultCardContent() },
    ) {
        dismissEvents = mutableListOf()
        focusClaimEvents = mutableListOf()
        composeTestRule.setContent {
            DocunoteTheme {
                val visible = remember { mutableStateOf(false) }
                visibleState = visible
                val body = @androidx.compose.runtime.Composable {
                    Box(Modifier.size(1280.dp, 800.dp)) {
                        Box(
                            Modifier
                                .offset(x = anchorX, y = anchorY)
                                .size(DefaultAnchorSize)
                                .testTag("hostAnchor")
                        ) {
                            if (visible.value) {
                                PaletteModalWindow(
                                    onDismissRequest = {
                                        dismissEvents += Unit
                                        visible.value = false
                                    },
                                    onFocusClaimChanged = { focusClaimEvents += it },
                                    content = cardContent,
                                )
                            }
                        }
                    }
                }
                if (lifecycleOwner != null) {
                    CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) { body() }
                } else {
                    body()
                }
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun open() {
        composeTestRule.runOnUiThread { visibleState.value = true }
        composeTestRule.waitForIdle()
    }

    /**
     * 이후 추가되는 창(골격 팝업)을 실기기처럼 터치 모드로 연다. Robolectric 의 창은 기본이
     * 비터치 모드라, 플랫폼이 창의 첫 focus 와 `clearFocus()` 뒤 재focus 를 스스로 배정해 골격의
     * 명시 focus 요청이 있든 없든 루트가 focus 를 얻는다 — 터치 모드에서는 그 배정이 없어 루트
     * focus 가 골격 자신의 요청으로만 성립한다.
     */
    private fun enterTouchModeForNewWindows() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
    }

    @After
    fun leaveTouchMode() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }

    private fun popupLayoutViews() =
        (Shadows.shadowOf(composeTestRule.activity.windowManager) as ShadowWindowManagerImpl)
            .views
            .filter { it.javaClass.simpleName == "PopupLayout" }

    private fun screenPositionOf(tag: String): Offset =
        composeTestRule.onNodeWithTag(tag).fetchSemanticsNode().layoutInfo.coordinates.positionOnScreen()

    private fun sizeOf(tag: String): IntSize =
        composeTestRule.onNodeWithTag(tag).fetchSemanticsNode().layoutInfo.coordinates.size

    /** 카드 경계를 scrim 노드 좌표로 옮긴 사각형 — scrim 터치 좌표가 카드 밖인지 사전조건 판정용. */
    private fun cardRectInScrim(): androidx.compose.ui.geometry.Rect =
        androidx.compose.ui.geometry.Rect(
            offset = screenPositionOf("paletteModal-card") - screenPositionOf("paletteModal-scrim"),
            size = androidx.compose.ui.geometry.Size(
                sizeOf("paletteModal-card").width.toFloat(),
                sizeOf("paletteModal-card").height.toFloat(),
            ),
        )

    private fun assertOutsideCard(points: List<Offset>) {
        val card = cardRectInScrim()
        for (point in points) {
            assertWithMessage("사전조건 — scrim 터치 좌표 $point 가 카드 경계 $card 안에 있다")
                .that(card.contains(point)).isFalse()
        }
    }

    // ---- 창 flags · 창 수 · 시스템 제스처 제외 목록 ----

    @Test
    fun `골격 창은 focusable하고 watch-outside-touch를 채택하며 시스템 제스처를 제외하지 않는다`() {
        hostWindow()
        open()

        val views = popupLayoutViews()
        assertWithMessage("PopupLayout view 를 찾지 못했다 (등록된 view = ${views.size}개)")
            .that(views).hasSize(1)
        val view = views.single()
        val flags = (view.layoutParams as WindowManager.LayoutParams).flags

        assertWithMessage("FLAG_NOT_FOCUSABLE 가 서 있다 — focusable = true 여야 한다")
            .that(flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).isEqualTo(0)
        assertWithMessage("FLAG_WATCH_OUTSIDE_TOUCH 가 서 있지 않다")
            .that(flags and WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH).isNotEqualTo(0)
        assertWithMessage(
            "systemGestureExclusionRects 가 비어 있지 않다 — excludeFromSystemGesture = false 여야 한다" +
                " (rects=${view.systemGestureExclusionRects})"
        ).that(view.systemGestureExclusionRects).isEmpty()
    }

    // ---- scrim 바깥 tap / 카드 안 tap ----

    @Test
    fun `scrim의 카드 밖 한 점을 real touch로 누르면 닫힘 요청이 오고 카드 안이면 오지 않는다`() {
        hostWindow()
        open()

        val cardCenter = cardRectInScrim().center
        assertOutsideCard(listOf(Offset(5f, 5f)))

        composeTestRule.onNodeWithTag("paletteModal-scrim")
            .performTouchInput { click(cardCenter) }
        composeTestRule.waitForIdle()
        assertWithMessage("카드 안 click 뒤 닫힘 요청이 왔다").that(dismissEvents).isEmpty()

        composeTestRule.onNodeWithTag("paletteModal-scrim")
            .performTouchInput { click(Offset(5f, 5f)) }
        composeTestRule.waitForIdle()
        assertWithMessage("카드 밖 click 뒤 닫힘 요청이 오지 않았다").that(dismissEvents).hasSize(1)
    }

    // ---- 대조: 두 포인터 / 슬롭 밖 드래그는 닫지 않는다 ----

    @Test
    fun `카드 밖이라도 두 포인터 제스처나 슬롭 밖 드래그는 닫지 않는다`() {
        hostWindow()
        open()
        assertOutsideCard(listOf(Offset(5f, 5f), Offset(15f, 15f), Offset(65f, 5f)))

        composeTestRule.onNodeWithTag("paletteModal-scrim").performTouchInput {
            down(0, Offset(5f, 5f))
            down(1, Offset(15f, 15f))
            up(0)
            up(1)
        }
        composeTestRule.waitForIdle()
        assertWithMessage("두 포인터 제스처가 닫힘 요청을 냈다").that(dismissEvents).isEmpty()

        composeTestRule.onNodeWithTag("paletteModal-scrim").performTouchInput {
            down(Offset(5f, 5f))
            moveTo(Offset(65f, 5f))
            up()
        }
        composeTestRule.waitForIdle()
        assertWithMessage("슬롭 밖 드래그가 닫힘 요청을 냈다").that(dismissEvents).isEmpty()
    }

    // ---- scrim 의미 동작 OnClick(TalkBack) ----

    @Test
    fun `scrim의 의미 동작 onClick은 닫기 라벨로 닫힘 요청을 낸다`() {
        hostWindow()
        open()

        val node = composeTestRule.onNodeWithTag("paletteModal-scrim")
        val actionLabel = node.fetchSemanticsNode().config
            .getOrNull(SemanticsActions.OnClick)
            ?.label
        assertWithMessage("scrim 의 onClick 의미 동작 라벨이 '닫기' 가 아니다").that(actionLabel).isEqualTo("닫기")

        // 실 터치(performClick — 노드 중심 터치)가 아니라 의미 동작 자체를 호출한다 — 터치는
        // 루트의 바깥 tap 판정이 따로 닫으므로, 터치로 재면 의미 동작의 효과가 가려진다.
        node.performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.waitForIdle()
        assertWithMessage("scrim 의미 동작 onClick 뒤 닫힘 요청이 1회가 아니다").that(dismissEvents).hasSize(1)
    }

    // ---- 열림 시 루트 focus 자동 획득, Esc 만 소비, Done 뒤 focus 재획득 ----

    @Test
    fun `열리면 루트가 자동으로 focus를 갖고 Esc만 닫으며 문자키는 무시한다`() {
        hostWindow()
        enterTouchModeForNewWindows()
        open()

        composeTestRule.onNodeWithTag("paletteModal-root").assertIsFocused()

        composeTestRule.onNodeWithTag("paletteModal-root")
            .performKeyInput { pressKey(Key.A) }
        composeTestRule.waitForIdle()
        assertWithMessage("문자 키가 닫힘 요청을 냈다").that(dismissEvents).isEmpty()

        composeTestRule.onNodeWithTag("paletteModal-root")
            .performKeyInput { pressKey(Key.Escape) }
        composeTestRule.waitForIdle()
        assertWithMessage("Esc 뒤 닫힘 요청이 1회가 아니다").that(dismissEvents).hasSize(1)
    }

    @Test
    fun `카드 안 필드가 focus를 비우면 루트가 다시 쥐어 Esc를 받는다`() {
        hostWindow(cardContent = { cardContentWithTextField() })
        enterTouchModeForNewWindows()
        open()

        // 색상 코드 필드에 focus 를 준 뒤, Done 버튼이 LocalFocusManager.clearFocus() 를
        // 불러 "창 안 focus 공백" 을 재현한다(색상 코드 필드의 실제 Done 과 같은 호출).
        composeTestRule.onNodeWithTag("paletteModalTestField").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("paletteModalTestField").assertIsFocused()
        composeTestRule.onNodeWithTag("paletteModalTestDoneButton").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("paletteModal-root").assertIsFocused()

        composeTestRule.onNodeWithTag("paletteModal-root")
            .performKeyInput { pressKey(Key.Escape) }
        composeTestRule.waitForIdle()
        assertWithMessage("focus 공백 뒤 루트가 Esc 를 받지 못했다").that(dismissEvents).hasSize(1)
    }

    // ---- Back ----

    @Test
    fun `Back은 창을 닫고 활동 디스패처는 활성 콜백을 갖지 않는다`() {
        hostWindow()
        open()

        assertWithMessage("팝업이 열려 있는데 활동 onBackPressedDispatcher 가 활성 콜백을 가진다")
            .that(composeTestRule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
            .isFalse()

        val view = popupLayoutViews().single()
        composeTestRule.runOnUiThread {
            view.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BACK))
            view.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BACK))
        }
        composeTestRule.waitForIdle()

        assertWithMessage("BACK 뒤 닫힘 요청이 1회가 아니다").that(dismissEvents).hasSize(1)
        assertWithMessage("BACK 뒤에도 활동 디스패처가 활성 콜백을 가진다")
            .that(composeTestRule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
            .isFalse()
    }

    // ---- 부모 생명주기 ON_PAUSE ----

    @Test
    fun `골격 바깥 생명주기가 ON_PAUSE하면 닫힘 요청이 1회 온다`() {
        val owner = ModalTestLifecycleOwner().apply { registry.currentState = Lifecycle.State.RESUMED }
        hostWindow(lifecycleOwner = owner)
        open()

        composeTestRule.runOnUiThread {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        composeTestRule.waitForIdle()

        assertWithMessage("ON_PAUSE 뒤 닫힘 요청이 1회가 아니다").that(dismissEvents).hasSize(1)
    }

    // ---- 닫힘 요청 콜백 최신 참조 ----

    /**
     * 호출부가 열린 동안 닫힘 요청 콜백을 바꾸면, 수명이 긴 관찰자(부모 생명주기 관찰자 · 루트의
     * 바깥 tap 판정 루프)도 바뀐 콜백을 불러야 한다 — 첫 컴포지션의 콜백에 묶이면 호출부의 최신
     * 상태가 아닌 옛 상태로 닫힘을 처리한다. 콜백은 컴포지션에서 읽은 라벨을 값으로 붙잡는다.
     *
     * 포인터 판정 루프는 첫 포인터 이벤트에서야 시작되므로, 바꾸기 전에 카드 안을 한 번 눌러
     * 루프를 먼저 띄운다 — 그래야 바뀐 뒤의 바깥 tap 이 이미 돌고 있는 루프를 지난다.
     */
    @Test
    fun `열린 뒤 바뀐 닫힘 요청 콜백을 생명주기와 바깥 tap이 최신으로 부른다`() {
        val owner = ModalTestLifecycleOwner().apply { registry.currentState = Lifecycle.State.RESUMED }
        val received = mutableListOf<String>()
        lateinit var swapped: androidx.compose.runtime.MutableState<Boolean>
        composeTestRule.setContent {
            DocunoteTheme {
                val swappedState = remember { mutableStateOf(false) }
                swapped = swappedState
                val label = if (swappedState.value) "바뀐 콜백" else "첫 콜백"
                CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                    Box(Modifier.size(1280.dp, 800.dp)) {
                        Box(
                            Modifier
                                .offset(x = DefaultAnchorX, y = DefaultAnchorY)
                                .size(DefaultAnchorSize)
                        ) {
                            PaletteModalWindow(
                                onDismissRequest = { received += label },
                                onFocusClaimChanged = {},
                                content = { defaultCardContent() },
                            )
                        }
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        val cardCenter = cardRectInScrim().center
        composeTestRule.onNodeWithTag("paletteModal-scrim").performTouchInput { click(cardCenter) }
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — 카드 안 tap 이 닫힘 요청을 냈다").that(received).isEmpty()
        composeTestRule.runOnUiThread { swapped.value = true }
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread { owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE) }
        composeTestRule.waitForIdle()
        assertWithMessage("ON_PAUSE 가 바뀐 콜백이 아닌 콜백을 불렀다")
            .that(received).containsExactly("바뀐 콜백")

        assertOutsideCard(listOf(Offset(5f, 5f)))
        composeTestRule.onNodeWithTag("paletteModal-scrim").performTouchInput { click(Offset(5f, 5f)) }
        composeTestRule.waitForIdle()
        assertWithMessage("카드 밖 tap 이 바뀐 콜백이 아닌 콜백을 불렀다")
            .that(received).containsExactly("바뀐 콜백", "바뀐 콜백").inOrder()
    }

    // ---- 양보(claim) 이벤트 목록 ----

    @Test
    fun `진입 시 양보를 얻고 이탈 시 해제한다`() {
        hostWindow()
        open()
        assertWithMessage("진입 뒤 claim 이벤트가 [true] 가 아니다").that(focusClaimEvents).containsExactly(true)

        composeTestRule.runOnUiThread { visibleState.value = false }
        composeTestRule.waitForIdle()
        assertWithMessage("이탈 뒤 claim 이벤트가 [true, false] 가 아니다")
            .that(focusClaimEvents).containsExactly(true, false).inOrder()
    }

    // ---- 탐침: 카드 안 텍스트 입력 하네스 성립성 ----

    @Test
    fun `카드 안 텍스트 필드에 입력할 수 있다`() {
        hostWindow(cardContent = { cardContentWithTextField() })
        open()

        composeTestRule.onNodeWithTag("paletteModalTestField").performTextInput("AB")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("paletteModalTestField").assertTextEquals("AB")
    }

    // ---- 카드 배치가 앵커 화면 좌표 차로 결정된다(창 원점 무관) ----

    @Test
    fun `카드는 앵커 화면 좌표를 기준으로 배치된다`() {
        hostWindow(anchorX = 1000.dp, anchorY = 100.dp)
        open()

        val anchorPos = screenPositionOf("hostAnchor")
        val cardPos = screenPositionOf("paletteModal-card")
        val cardSize = sizeOf("paletteModal-card")

        assertWithMessage("카드 left - 앵커 left != 0").that(cardPos.x - anchorPos.x).isWithin(0.5f).of(0f)
        assertWithMessage("카드 top - 앵커 bottom != 0")
            .that(cardPos.y - (anchorPos.y + DefaultAnchorSizePx)).isWithin(0.5f).of(0f)
        assertWithMessage("카드 크기가 240x300 가 아니다")
            .that(cardSize).isEqualTo(IntSize(240, 300))
    }

    @Test
    fun `앵커를 위로 옮기면 카드가 앵커 위로 flip한다`() {
        hostWindow(anchorX = 1000.dp, anchorY = 700.dp)
        open()

        val anchorPos = screenPositionOf("hostAnchor")
        val cardPos = screenPositionOf("paletteModal-card")
        val cardSize = sizeOf("paletteModal-card")

        assertWithMessage("카드 bottom - 앵커 top != 0")
            .that((cardPos.y + cardSize.height) - anchorPos.y).isWithin(0.5f).of(0f)
    }

    private companion object {
        private val DefaultAnchorX = 1000.dp
        private val DefaultAnchorY = 100.dp
        private val DefaultAnchorSize = 48.dp
        private const val DefaultAnchorSizePx = 48f

        /** 8dp 상하 안쪽 여백(생산 코드) 을 더해 최종 카드가 240×300 이 되도록 잡은 콘텐츠 크기. */
        @androidx.compose.runtime.Composable
        private fun defaultCardContent() {
            Box(
                Modifier
                    .size(240.dp, 284.dp)
                    .testTag("paletteModalTestContent")
            )
        }

        @androidx.compose.runtime.Composable
        private fun cardContentWithTextField() {
            Box(Modifier.size(240.dp, 284.dp).testTag("paletteModalTestContent")) {
                var value by remember { mutableStateOf("") }
                val focusManager = LocalFocusManager.current
                Column {
                    BasicTextField(
                        value = value,
                        onValueChange = { value = it },
                        modifier = Modifier.testTag("paletteModalTestField"),
                    )
                    // 색상 코드 필드의 실제 Done 처리(`LocalFocusManager.clearFocus()`)와
                    // 같은 호출을 내는 최소 대역 — 창 안 focus 공백을 재현한다.
                    Box(
                        Modifier
                            .size(24.dp)
                            .clickable { focusManager.clearFocus() }
                            .testTag("paletteModalTestDoneButton")
                    )
                }
            }
        }
    }
}

/** [LifecycleRegistry] 를 테스트가 직접 구동하는 최소 [LifecycleOwner]. */
private class ModalTestLifecycleOwner : LifecycleOwner {
    val registry: LifecycleRegistry = LifecycleRegistry.createUnsafe(this)
    override val lifecycle: Lifecycle get() = registry
}
