package com.starpiece.docunote.presentation.compose.toolbar

import android.view.KeyEvent as NativeKeyEvent
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.components.LocalModalCardWindowOriginOnScreen
import com.starpiece.docunote.presentation.compose.screens.editor.PageNavigationGuardHarness
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/**
 * [PaletteModalWindow] 창 골격의 성질(전체 화면 대화상자 창·창 속성·시스템 제스처 비제외·
 * scrim·바깥 tap 판정·Back·Esc·창 안 focus 유지·일시정지 닫힘)과 카드 배치([com.starpiece.docunote.presentation.compose.components.placeTriggerAnchoredCard]
 * 결선·키보드 가림)를 실 호스팅으로 봉인한다. 이름·메시지에 결정·방침 ID 를 두지 않는다 —
 * 오라클은 좌표·창 속성·이벤트 목록 리터럴이다.
 *
 * `w1280dp-h800dp-land-mdpi` 로 호스팅한다(`1dp = 1px`) — [ColorPalettePopupFlagsGuardTest]
 * 동형 관용구, `createAndroidComposeRule<ComponentActivity>` 로 활동 dispatcher 에 접근한다.
 * 창은 카드 노드 루트 view 의 부모([DialogWindowProvider])에서 얻는다([dialogWindow]).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land-mdpi")
class PaletteModalWindowTest : BaseTest() {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var dismissEvents: MutableList<Unit>
    private lateinit var focusClaimEvents: MutableList<Boolean>
    private lateinit var visibleState: androidx.compose.runtime.MutableState<Boolean>
    private lateinit var anchorYState: androidx.compose.runtime.MutableState<androidx.compose.ui.unit.Dp>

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
     * 앵커 y 를 [anchorYState] 로 호스팅해 열린 뒤에도 앵커를 옮길 수 있게 한다(x 는
     * [DefaultAnchorX] 고정, 카드는 [defaultCardContent] — 240×300). 창은 열린 채로
     * 호스팅한다 — down·up 을 나눈 두 [androidx.compose.ui.test.performTouchInput] 호출 사이에
     * 앵커를 옮기는 시나리오 전용이다.
     */
    private fun hostWindowWithMovableAnchor(initialAnchorY: androidx.compose.ui.unit.Dp) {
        dismissEvents = mutableListOf()
        focusClaimEvents = mutableListOf()
        composeTestRule.setContent {
            DocunoteTheme {
                val visible = remember { mutableStateOf(true) }
                visibleState = visible
                val anchorY = remember { mutableStateOf(initialAnchorY) }
                anchorYState = anchorY
                Box(Modifier.size(1280.dp, 800.dp)) {
                    Box(
                        Modifier
                            .offset(x = DefaultAnchorX, y = anchorY.value)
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
                                content = { defaultCardContent() },
                            )
                        }
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
    }

    /**
     * 활동 창(호스트 `hostAnchor` 노드가 속한 창)에 IME 인셋을 심는다 — [PaletteModalWindow] 가
     * 여는 [androidx.compose.ui.window.Dialog] 창과는 다른 창이다([dialogWindow] 대조).
     */
    private fun dispatchActivityIme(bottomPx: Int, plantAtZero: Boolean = false) {
        val hostRoot = composeTestRule.onNodeWithTag("hostAnchor").fetchSemanticsNode().root as ViewRootForTest
        composeTestRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                hostRoot.view,
                PageNavigationGuardHarness.imeInsets(bottomPx = bottomPx, plantImeAtZero = plantAtZero),
            )
        }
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

    /**
     * 열린 [PaletteModalWindow] 가 띄운 [androidx.compose.ui.window.Dialog] 의 창 — 카드 노드의
     * 루트 view 의 부모가 언제나 [DialogWindowProvider] 다(라이브러리가 바뀌면 여기서
     * `ClassCastException` 으로 fail-loud 한다).
     */
    private fun dialogWindow(): Window {
        val root = composeTestRule.onNodeWithTag("paletteModal-card").fetchSemanticsNode().root as ViewRootForTest
        return (root.view.parent as DialogWindowProvider).window
    }

    /**
     * 창 루트([android.view.ViewRootImpl] — `decorView` 의 부모)가 쥔 `LayoutParams` 사본
     * 전체. 이 사본은 `Window.getAttributes()` 와 다른 인스턴스로, `Window.setAttributes`
     * 전달(`ViewRootImpl.setLayoutParams` 의 복사)과 호환 인셋 조정을 거친 값이다 — 창 쪽 값을
     * 되읽는 자기 대입 판독과 달리, 조정 건너뜀(fit 인셋 형식·창 크기·gravity 를 직접 지정한
     * 창)이 실제로 성립했는지 본다. 부모가 `ViewRootImpl` 이 아니거나 필드가 없으면 반사가
     * 예외로 fail-loud 한다(다른 판독으로 대체하지 않는다).
     */
    private fun observedRootAttributes(window: Window): WindowManager.LayoutParams {
        val viewRootImpl = window.decorView.parent
        return ReflectionHelpers.getField(viewRootImpl, "mWindowAttributes")
    }

    /**
     * 카드 콘텐츠 자리를 대신하는 탐침 — [Modifier.layout] 의 측정 콜백에서 창 루트 사본의
     * `width` · `height` · `gravity` · `flags` 를 **첫 측정 1회만** [recorded] 에 기록한다(이후
     * 측정은 대화상자 라이브러리가 콘텐츠 크기로 고정한 창 크기가 섞여 판별력을 잃는다). 창은
     * 생산 코드와 같은 자리·같은 방법(`LocalView.current.parent as DialogWindowProvider`)으로
     * 얻는다.
     */
    @androidx.compose.runtime.Composable
    private fun firstMeasureProbeCardContent(recorded: MutableList<IntArray>) {
        val window = (LocalView.current.parent as DialogWindowProvider).window
        Box(
            Modifier
                .size(240.dp, 284.dp)
                .testTag("paletteModalTestContent")
                .layout { measurable, constraints ->
                    if (recorded.isEmpty()) {
                        val attrs = observedRootAttributes(window)
                        recorded += intArrayOf(attrs.width, attrs.height, attrs.gravity, attrs.flags)
                    }
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                },
        )
    }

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
    fun `골격 창은 Dialog 자신의 디스패처를 갖는 전체 화면 창이고 시스템 제스처를 제외하지 않는다`() {
        hostWindow()
        open()

        val window = dialogWindow()
        assertWithMessage("window.callback 이 ComponentDialog 가 아니다 (실제=${window.callback})")
            .that(window.callback).isInstanceOf(ComponentDialog::class.java)

        val attrs = window.attributes
        assertWithMessage("FLAG_NOT_FOCUSABLE 가 서 있다 — 창이 focus·IME 타깃을 가져야 한다")
            .that(attrs.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).isEqualTo(0)
        assertWithMessage("FLAG_DIM_BEHIND 가 서 있다 — 플랫폼 dim 을 꺼야 한다")
            .that(attrs.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND).isEqualTo(0)
        assertWithMessage("windowAnimations 가 0 이 아니다 (실측=${attrs.windowAnimations})")
            .that(attrs.windowAnimations).isEqualTo(0)
        assertWithMessage(
            "softInputMode 의 조정 비트가 SOFT_INPUT_ADJUST_NOTHING 이 아니다" +
                " (실측=${attrs.softInputMode})"
        ).that(attrs.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST)
            .isEqualTo(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        assertWithMessage(
            "창 루트가 쥔 속성 사본의 fitInsetsTypes 가 0 이 아니다 — 창 frame 이 화면 전체로" +
                " 넓어지지 않는다 (실측=${observedRootAttributes(window).fitInsetsTypes})"
        ).that(observedRootAttributes(window).fitInsetsTypes).isEqualTo(0)
        assertWithMessage(
            "정착 뒤 창 루트 사본의 gravity 가 TOP|START(0x00800033) 가 아니다" +
                " (실측=${observedRootAttributes(window).gravity})"
        ).that(observedRootAttributes(window).gravity).isEqualTo(TopStartGravity)
        assertWithMessage(
            "decorView.systemGestureExclusionRects 가 비어 있지 않다(문서화 단언 — Dialog 는 제외" +
                " 영역을 스스로 걸지 않는다) (실측=${window.decorView.systemGestureExclusionRects})"
        ).that(window.decorView.systemGestureExclusionRects).isEmpty()
        composeTestRule.onAllNodes(isRoot()).assertCountEquals(2)
    }

    /**
     * 상태바 인셋은 scrim 에만 패딩으로 반영되고, 창 콘텐츠 루트(`paletteModal-root`)는 무패딩을
     * 유지해 카드 배치 좌표계가 창 좌표와 같게 남는다.
     */
    @Test
    fun `상태바 인셋은 scrim에만 패딩되고 루트와 카드 배치는 무패딩 창 좌표를 유지한다`() {
        hostWindow()
        open()

        val root = composeTestRule.onNodeWithTag("paletteModal-card").fetchSemanticsNode().root as ViewRootForTest
        composeTestRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(root.view, PageNavigationGuardHarness.imeInsets(systemBars = true))
        }
        composeTestRule.waitForIdle()

        val rootPos = screenPositionOf("paletteModal-root")
        val scrimPos = screenPositionOf("paletteModal-scrim")
        val cardPos = screenPositionOf("paletteModal-card")

        assertWithMessage("루트 윗변이 0 이 아니다 (실측=$rootPos) — 상태바 인셋 패딩이 루트에 걸렸다")
            .that(rootPos.y).isWithin(0.5f).of(0f)
        assertWithMessage(
            "scrim 윗변(창 좌표)이 40 이 아니다 (루트=$rootPos, scrim=$scrimPos) — 상태바 영역이" +
                " 비 dim 으로 남지 않는다"
        ).that(scrimPos.y - rootPos.y).isWithin(0.5f).of(40f)
        assertWithMessage("카드 left 가 1000 이 아니다 (실측=$cardPos)")
            .that(cardPos.x).isWithin(0.5f).of(1000f)
        assertWithMessage(
            "카드 top 이 148 이 아니다 (실측=$cardPos) — 루트 무패딩(카드 배치 좌표계 = 창 좌표)이" +
                " 깨졌다"
        ).that(cardPos.y).isWithin(0.5f).of(148f)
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

    // ---- 시스템 터치 취소는 tap 이 아니다 ----

    /**
     * 취소는 그 제스처만 끝낸다 — 바깥 tap 판정 루프 자체는 살아 있어, 이어진 카드 밖 click 은 정확히 1회
     * 닫힘을 요청한다.
     */
    @Test
    fun `카드 밖을 누르는 중 시스템이 터치를 취소하면 닫지 않는다`() {
        hostWindow()
        open()
        assertOutsideCard(listOf(Offset(5f, 5f)))

        composeTestRule.onNodeWithTag("paletteModal-scrim").performTouchInput {
            down(Offset(5f, 5f))
            cancel()
        }
        composeTestRule.waitForIdle()

        assertWithMessage("시스템 취소가 닫힘 요청을 냈다").that(dismissEvents).isEmpty()

        composeTestRule.onNodeWithTag("paletteModal-scrim")
            .performTouchInput { click(Offset(5f, 5f)) }
        composeTestRule.waitForIdle()
        assertWithMessage("취소 뒤 카드 밖 click 이 닫힘 요청을 내지 않았다").that(dismissEvents).hasSize(1)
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

    /**
     * 창 안 색상 코드 칸에서 하드웨어 Enter 를 쳐도 창 안의 다른 노드가 눌리지 않는다. 하드웨어 키는
     * 창을 터치 모드에서 끌어내고, 칸의 완료 처리 `clearFocus()` 는 터치 모드가 아니면 창 루트에
     * 새 focus 배정(refocus)을 부른다 — 그 배정이 clickable 을 고르면 같은 키의 KeyUp 이 그것을
     * 누른다. 이 창은 루트 자신이 창 전체를 덮는 focus 대상이라 배정이 루트로 가고, 루트는 Esc 만
     * 처리하므로 KeyUp 은 아무것도 누르지 않는다. 터치 모드는 창 루트 View 의 `ViewRootImpl` 에
     * 명시하고(Robolectric 창의 초기 상태에 기대지 않는다), 두 키 사이에는 조회 · idle 을 두지
     * 않는다(조회가 idle 을 진행시키면 판정력이 사라진다).
     */
    @Test
    fun `색상 코드 칸의 하드웨어 Enter 는 비터치 모드에서도 창 안 다른 노드를 누르지 않고 루트가 focus 를 쥔다`() {
        val committedColors = mutableListOf<Int>()
        hostWindow(
            cardContent = {
                Box(Modifier.size(240.dp, 284.dp)) {
                    HexColorField(color = 0x123456, onColorChanged = { committedColors += it })
                }
            },
        )
        open()
        composeTestRule.onNodeWithTag("palettePicker-hex").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-hex").assertIsFocused()

        val windowRoot = (composeTestRule.onNodeWithTag("palettePicker-hex").fetchSemanticsNode().root as ViewRootForTest).view
        ReflectionHelpers.callInstanceMethod<Boolean>(
            ReflectionHelpers.callInstanceMethod<Any>(windowRoot, "getViewRootImpl"),
            "ensureTouchMode",
            ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, false),
        )
        windowRoot.dispatchKeyEvent(NativeKeyEvent(NativeKeyEvent.ACTION_DOWN, NativeKeyEvent.KEYCODE_ENTER))
        windowRoot.dispatchKeyEvent(NativeKeyEvent(NativeKeyEvent.ACTION_UP, NativeKeyEvent.KEYCODE_ENTER))
        composeTestRule.waitForIdle()

        assertWithMessage("색상 코드 칸의 Enter 가 창 닫힘을 요청했다").that(dismissEvents).isEmpty()
        assertWithMessage("색상 코드 칸의 Enter 가 색을 확정했다").that(committedColors).isEmpty()
        composeTestRule.onNodeWithTag("paletteModal-root").assertIsFocused()
    }

    // ---- Back ----

    @Test
    fun `Back은 창 자신의 디스패처가 받아 닫고 활동 디스패처는 활성 콜백을 갖지 않는다`() {
        hostWindow()
        open()

        assertWithMessage("팝업이 열려 있는데 활동 onBackPressedDispatcher 가 활성 콜백을 가진다")
            .that(composeTestRule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
            .isFalse()

        val window = dialogWindow()
        val dialog = window.callback as ComponentDialog
        assertWithMessage("팝업이 열려 있는데 창 자신의 onBackPressedDispatcher 가 활성 콜백을 갖지 않는다")
            .that(dialog.onBackPressedDispatcher.hasEnabledCallbacks())
            .isTrue()

        // 사전조건 — 카드 안 자식이 focus 면 Compose 루트가 Back KeyDown 을 focus 이동으로
        // 소비해 Dialog 의 Back 추적이 시작되지 못한다. 루트 자신이 focus 여야 한다.
        composeTestRule.onNodeWithTag("paletteModal-root").assertIsFocused()

        composeTestRule.runOnUiThread {
            window.decorView.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BACK))
            window.decorView.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BACK))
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

    /**
     * 앵커가 화면 아래쪽에 있어 카드가 화면 하단을 넘쳐도, 카드는 뒤집혀 앵커 위로 올라가는 게
     * 아니라 앵커 아래를 기준 그대로 두고 넘친 만큼만 위로 올라간다(앵커를 덮을 수 있다).
     * 좌표는 [paletteModal-root] 기준(= 창 좌표, 루트 무패딩)이다.
     */
    @Test
    fun `앵커가 화면 아래쪽에 있어도 카드는 앵커 아래를 기준으로 넘친 만큼만 위로 올라간다`() {
        hostWindow(anchorX = 1000.dp, anchorY = 700.dp)
        open()

        val rootPos = screenPositionOf("paletteModal-root")
        val cardPos = screenPositionOf("paletteModal-card")
        val cardSize = sizeOf("paletteModal-card")

        assertWithMessage("카드 top(창 좌표)이 452 가 아니다 (실측=${cardPos.y - rootPos.y})")
            .that(cardPos.y - rootPos.y).isWithin(0.5f).of(452f)
        assertWithMessage(
            "카드 bottom(창 좌표)이 752 가 아니다 (실측=${cardPos.y - rootPos.y + cardSize.height})"
        ).that(cardPos.y - rootPos.y + cardSize.height).isWithin(0.5f).of(752f)
    }

    /**
     * 키보드 가림은 활동 창(부모 컴포지션)의 IME 인셋을 읽고, 카드 안 노드가 focus 인 동안만
     * 반응한다 — 색상 코드 필드처럼 카드 안 노드가 focus 를 얻어야 화면 키보드가 뜨고, 그 동안만
     * 카드가 키보드 윗변 위로 올라간다. `Done`(focus 해제) 뒤에는 IME 값이 남아 있어도 카드가
     * 반응하지 않는다 — 가림 반응이 "카드 안 focus" 라는 사실 자체에 묶여 있다는 뜻이다.
     */
    @Test
    fun `카드 안 노드가 focus인 동안만 활동 창 IME에 반응해 카드가 올라간다`() {
        hostWindow(anchorX = 1000.dp, anchorY = 300.dp, cardContent = { cardContentWithTextField() })
        enterTouchModeForNewWindows()
        open()

        composeTestRule.onNodeWithTag("paletteModalTestField").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("paletteModalTestField").assertIsFocused()

        dispatchActivityIme(bottomPx = 330)
        val rootPosA = screenPositionOf("paletteModal-root")
        val cardPosA = screenPositionOf("paletteModal-card")
        assertWithMessage("필드 focus 중 IME 330 일 때 카드 top(창 좌표)이 154 가 아니다 (실측=${cardPosA.y - rootPosA.y})")
            .that(cardPosA.y - rootPosA.y).isWithin(0.5f).of(154f)

        dispatchActivityIme(bottomPx = 0, plantAtZero = true)
        val rootPosB = screenPositionOf("paletteModal-root")
        val cardPosB = screenPositionOf("paletteModal-card")
        assertWithMessage("IME 가 내려간 뒤 카드 top(창 좌표)이 348 이 아니다 (실측=${cardPosB.y - rootPosB.y})")
            .that(cardPosB.y - rootPosB.y).isWithin(0.5f).of(348f)

        composeTestRule.onNodeWithTag("paletteModalTestDoneButton").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("paletteModal-root").assertIsFocused()

        dispatchActivityIme(bottomPx = 330)
        val rootPosC = screenPositionOf("paletteModal-root")
        val cardPosC = screenPositionOf("paletteModal-card")
        assertWithMessage(
            "Done 뒤 focus 가 root 로 돌아갔는데 IME 330 에 카드가 반응해 top 이 348 이 아니다" +
                " (실측=${cardPosC.y - rootPosC.y})"
        ).that(cardPosC.y - rootPosC.y).isWithin(0.5f).of(348f)
    }

    /** 카드 경계를 [paletteModal-root] 노드 좌표(= 창 좌표, 루트 무패딩)로 옮긴 사각형. */
    private fun cardRectInRoot(): androidx.compose.ui.geometry.Rect =
        androidx.compose.ui.geometry.Rect(
            offset = screenPositionOf("paletteModal-card") - screenPositionOf("paletteModal-root"),
            size = androidx.compose.ui.geometry.Size(
                sizeOf("paletteModal-card").width.toFloat(),
                sizeOf("paletteModal-card").height.toFloat(),
            ),
        )

    /**
     * 바깥 tap 판정은 뗄 때가 아니라 **누른 순간**의 카드 경계로 고정된다 — 누른 순간 카드
     * 안이었으면, 손을 떼기 전에 앵커(따라서 카드)가 옮겨져 누른 점이 카드 밖이 되어도 닫히지
     * 않는다. 터치는 [paletteModal-root] 노드 좌표(= 창 좌표, 루트 무패딩)로 주고, 앵커 이동은
     * down 과 up 을 나눈 두 `performTouchInput` 호출 사이에서 한다.
     */
    @Test
    fun `누른 순간 카드 안이었으면 떼기 전에 카드가 옮겨져도 닫지 않는다`() {
        hostWindowWithMovableAnchor(initialAnchorY = 100.dp)
        val pressed = Offset(1120f, 298f)
        assertWithMessage("사전조건 — 누른 점 $pressed 가 누르기 전 카드 경계 ${cardRectInRoot()} 안이 아니다")
            .that(cardRectInRoot().contains(pressed)).isTrue()

        composeTestRule.onNodeWithTag("paletteModal-root")
            .performTouchInput { down(pressed) }
        composeTestRule.runOnUiThread { anchorYState.value = 600.dp }
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — 앵커 이동 뒤에도 누른 점 $pressed 가 카드 경계 ${cardRectInRoot()} 안이다")
            .that(cardRectInRoot().contains(pressed)).isFalse()
        composeTestRule.onNodeWithTag("paletteModal-root")
            .performTouchInput { up() }
        composeTestRule.waitForIdle()

        assertWithMessage("누른 순간 카드 안이었는데 닫힘 요청이 왔다").that(dismissEvents).isEmpty()
    }

    /**
     * 바깥 tap 판정은 뗄 때가 아니라 **누른 순간**의 카드 경계로 고정된다 — 누른 순간 카드
     * 밖이었으면, 손을 떼기 전에 카드가 그 점 위로 옮겨와도 닫힌다(앞 경우의 거울).
     */
    @Test
    fun `누른 순간 카드 밖이었으면 떼기 전에 카드가 그 점을 덮어도 닫는다`() {
        hostWindowWithMovableAnchor(initialAnchorY = 100.dp)
        val pressed = Offset(1120f, 600f)
        assertWithMessage("사전조건 — 누른 점 $pressed 가 누르기 전 카드 경계 ${cardRectInRoot()} 안이다")
            .that(cardRectInRoot().contains(pressed)).isFalse()

        composeTestRule.onNodeWithTag("paletteModal-root")
            .performTouchInput { down(pressed) }
        composeTestRule.runOnUiThread { anchorYState.value = 400.dp }
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — 앵커 이동 뒤 누른 점 $pressed 가 카드 경계 ${cardRectInRoot()} 안이 아니다")
            .that(cardRectInRoot().contains(pressed)).isTrue()
        composeTestRule.onNodeWithTag("paletteModal-root")
            .performTouchInput { up() }
        composeTestRule.waitForIdle()

        assertWithMessage("누른 순간 카드 밖이었는데 닫힘 요청이 오지 않았다").that(dismissEvents).hasSize(1)
    }

    // ---- 창 콘텐츠 첫 측정의 창 루트 사본 크기·gravity ----

    /**
     * 창 콘텐츠 첫 측정 시점의 창 루트 사본이 이미 화면 전체 창 크기·원점 gravity 다 — 대화상자
     * 라이브러리가 콘텐츠 크기로 창을 고정하기 **전**에도 창 관리자가 화면 전체·`(0,0)` 로 첫
     * relayout 을 낸다(창 이동 애니메이션의 원천 제거).
     */
    @Test
    fun `창 콘텐츠 첫 측정 시점의 창 루트 사본이 화면 전체 창 크기와 TOP START gravity다`() {
        val recorded = mutableListOf<IntArray>()
        hostWindow(cardContent = { firstMeasureProbeCardContent(recorded) })
        open()

        assertWithMessage(
            "탐침이 측정되지 않았다(기록 수=${recorded.size}) — 창 콘텐츠가 한 번도 측정되지 않아" +
                " 이 가드가 아무것도 재지 못한다"
        ).that(recorded).hasSize(1)

        val width = recorded.first()[0]
        val height = recorded.first()[1]
        val gravity = recorded.first()[2]
        assertWithMessage("첫 측정 창 루트 사본의 width 가 MATCH_PARENT(-1) 가 아니다 (실측=$width)")
            .that(width).isEqualTo(WindowManager.LayoutParams.MATCH_PARENT)
        assertWithMessage("첫 측정 창 루트 사본의 height 가 MATCH_PARENT(-1) 가 아니다 (실측=$height)")
            .that(height).isEqualTo(WindowManager.LayoutParams.MATCH_PARENT)
        assertWithMessage("첫 측정 창 루트 사본의 gravity 가 TOP|START(0x00800033) 가 아니다 (실측=$gravity)")
            .that(gravity).isEqualTo(TopStartGravity)
    }

    // ---- 창 콘텐츠 첫 측정·정착 시점의 시스템 바 배경 그리기 플래그 ----

    /**
     * 창 콘텐츠 첫 측정 시점의 창 루트 사본과, 열고 유휴가 지난 정착 시점(대화상자 라이브러리가
     * 창 크기를 콘텐츠 크기로 고정한 뒤의 relayout — 창 관리자가 이 창을 내비게이션 바 배경
     * 창으로 잡는 단계) 모두 시스템 바 배경 그리기 플래그를 갖는다 — 이 플래그가 없으면 창
     * 관리자가 이 창을 상태바·내비게이션 바 배경 창으로 잡을 때마다 그 바를 불투명으로 바꾼다
     * (대화상자 floating 테마는 이 플래그를 스스로 걸지 않는다). 두 값을 단언 전에 모두 읽어 두
     * leg 의 실패 메시지에 16진으로 함께 싣는다 — 한 [Test] 안이라 첫 실패에서 멈춰도 정착
     * flags 값이 관측된다.
     */
    @Test
    fun `창 콘텐츠 첫 측정과 정착 시점의 창 루트 사본이 시스템 바 배경 그리기 플래그를 갖는다`() {
        val recorded = mutableListOf<IntArray>()
        hostWindow(cardContent = { firstMeasureProbeCardContent(recorded) })
        open()

        assertWithMessage(
            "탐침이 측정되지 않았다(기록 수=${recorded.size}) — 창 콘텐츠가 한 번도 측정되지 않아" +
                " 이 가드가 아무것도 재지 못한다"
        ).that(recorded).hasSize(1)

        val firstMeasureFlags = recorded.first()[3]
        val settledFlags = observedRootAttributes(dialogWindow()).flags
        val observedHex = "첫 측정=0x${firstMeasureFlags.toUInt().toString(16)}," +
            " 정착=0x${settledFlags.toUInt().toString(16)}"

        assertWithMessage(
            "첫 측정 창 루트 사본의 flags 에 시스템 바 배경 그리기 비트가 없다 ($observedHex)"
        ).that(firstMeasureFlags and SystemBarBackgroundsFlagBit).isEqualTo(SystemBarBackgroundsFlagBit)
        assertWithMessage(
            "정착 뒤 창 루트 사본의 flags 에 시스템 바 배경 그리기 비트가 없다 ($observedHex)"
        ).that(settledFlags and SystemBarBackgroundsFlagBit).isEqualTo(SystemBarBackgroundsFlagBit)
    }

    // ---- scrim 그림 여부와 카드 배치 여부의 프레임 동시성 ----

    /**
     * scrim 의 dim 표출은 카드 배치 준비(두 화면 좌표가 모두 산출됨)와 같은 판정값에 묶여
     * 있다 — 카드가 미배치인 매 관측에서 scrim 에 배경 원소가 없고, 배치된 매 관측에서 있다.
     * 테스트 시계를 꺼(`mainClock.autoAdvance = false`) 프레임을 손으로 밟아 그 동치가 준비
     * 전·후 모두 성립하는지 관측한다. scrim 그림 판정은 원소 클래스만 보고 값(알파)은 보지
     * 않는다 — scrim 알파 값 판정과 축을 분리한다. 사전조건(fail-loud) ⓐ 미배치 관측이
     * 1회 이상 ⓑ 마지막 관측에서 배치됨 — 둘 다 성립해야 동치 판정이 공허하지 않다.
     */
    @Test
    fun `scrim 그림 여부와 카드 배치 여부는 매 관측에서 동치다`() {
        hostWindow()
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.runOnUiThread { visibleState.value = true }

        // scrim 그림 판정의 원소 클래스 — `Modifier.background` 호출이 만드는 원소에서 직접 얻는다
        // (라이브러리 내부 클래스 이름 문자열에 기대지 않는다). 색·알파는 보지 않는다.
        val backgroundElementClass = Modifier.background(Color.Black).javaClass
        var observationCount = 0
        var unplacedObserved = false
        var lastCardPlaced = false

        for (frame in 1..MaxFrameSteps) {
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.waitForIdle()

            val scrimNodes = composeTestRule.onAllNodesWithTag("paletteModal-scrim")
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
            if (scrimNodes.isEmpty()) continue

            val cardNodes = composeTestRule.onAllNodesWithTag("paletteModal-card")
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
            val cardPlaced = cardNodes.isNotEmpty() && cardNodes.first().layoutInfo.isPlaced
            val scrimDrawn = scrimNodes.first().layoutInfo.getModifierInfo()
                .any { it.modifier.javaClass == backgroundElementClass }

            observationCount++
            lastCardPlaced = cardPlaced
            if (!cardPlaced) unplacedObserved = true

            assertWithMessage(
                "프레임 $frame 관측에서 scrim 그림=$scrimDrawn · 카드 배치=$cardPlaced 가 동치가" +
                    " 아니다"
            ).that(scrimDrawn).isEqualTo(cardPlaced)
        }

        assertWithMessage(
            "scrim 노드가 $MaxFrameSteps 프레임 안에 한 번도 나타나지 않았다" +
                "(observations=$observationCount) — 사전조건 판정 자체가 성립하지 않는다"
        ).that(observationCount).isGreaterThan(0)
        assertWithMessage("사전조건 ⓐ — 카드 미배치 관측이 한 번도 없었다").that(unplacedObserved).isTrue()
        assertWithMessage("사전조건 ⓑ — 마지막 관측에서 카드가 배치되지 않았다").that(lastCardPlaced).isTrue()
    }

    // ---- scrim 알파 정착값 · 옛 값 비잔존 ----

    /**
     * scrim 알파는 뒤 문서가 살짝 비쳐 보이는 값(0.2)으로 pin 한다 — 정착 뒤 scrim 수식어
     * 목록이 `Color(0x33000000)`(0.2 의 sRGB 8비트 포장) 원소를 포함하고, 옛 값
     * `Color(0x52000000)`(0.32) 원소는 포함하지 않는다(옛 값 잔존 대조).
     */
    @Test
    fun `scrim 알파는 0점2가 정착값이고 옛 알파 0점32는 남지 않는다`() {
        hostWindow()
        open()

        val scrimModifiers = composeTestRule.onNodeWithTag("paletteModal-scrim")
            .fetchSemanticsNode().layoutInfo.getModifierInfo()
            .map { it.modifier }

        assertWithMessage("scrim 수식어 목록에 알파 0.2 원소(Color(0x33000000))가 없다")
            .that(scrimModifiers).contains(Modifier.background(Color(0x33000000)))
        assertWithMessage("scrim 수식어 목록에 옛 알파 0.32 원소(Color(0x52000000))가 남아 있다")
            .that(scrimModifiers).doesNotContain(Modifier.background(Color(0x52000000)))
    }

    // ---- 창 전체 카드(FullWindow) — 스포이드 카드가 쓰는 골격 변형 ----

    private lateinit var stepBackEvents: MutableList<Unit>
    private var fullWindowOrigin: Offset = Offset.Unspecified

    /**
     * [PaletteModalPresentation.FullWindow] 로 창을 연 채 호스팅한다(앵커는 기본 자리). content 는
     * 창을 채우는 Box(`fullWindowTestContent`)이고, 골격이 주는 창 원점을 [fullWindowOrigin] 에 적는다.
     */
    private fun hostFullWindow(lifecycleOwner: LifecycleOwner? = null) {
        dismissEvents = mutableListOf()
        focusClaimEvents = mutableListOf()
        stepBackEvents = mutableListOf()
        composeTestRule.setContent {
            DocunoteTheme {
                val body = @androidx.compose.runtime.Composable {
                    Box(Modifier.size(1280.dp, 800.dp)) {
                        Box(
                            Modifier
                                .offset(x = DefaultAnchorX, y = DefaultAnchorY)
                                .size(DefaultAnchorSize)
                        ) {
                            PaletteModalWindow(
                                onDismissRequest = { dismissEvents += Unit },
                                onFocusClaimChanged = { focusClaimEvents += it },
                                presentation = PaletteModalPresentation.FullWindow(onStepBack = { stepBackEvents += Unit }),
                            ) {
                                fullWindowOrigin = LocalModalCardWindowOriginOnScreen.current
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .testTag("fullWindowTestContent")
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

    /** 창 콘텐츠 루트 노드의 창 — 창 전체 카드에는 카드 노드가 없어 루트에서 얻는다. */
    private fun fullWindowDialogWindow(): Window {
        val root = composeTestRule.onNodeWithTag("paletteModal-root").fetchSemanticsNode().root as ViewRootForTest
        return (root.view.parent as DialogWindowProvider).window
    }

    @Test
    fun `창 전체 카드는 scrim을 그리지 않고 content가 창 콘텐츠 전체를 채운다`() {
        hostFullWindow()

        composeTestRule.onAllNodesWithTag("paletteModal-scrim").assertCountEquals(0)
        assertWithMessage("content 크기가 창 콘텐츠 루트 크기와 다르다")
            .that(sizeOf("fullWindowTestContent"))
            .isEqualTo(sizeOf("paletteModal-root"))
    }

    @Test
    fun `창 전체 카드의 content는 창 콘텐츠 루트의 화면 좌표를 받는다`() {
        hostFullWindow()

        assertWithMessage("content 가 받은 창 원점이 창 콘텐츠 루트의 화면 좌표가 아니다")
            .that(fullWindowOrigin)
            .isEqualTo(screenPositionOf("paletteModal-root"))
    }

    @Test
    fun `창 전체 카드에서 Back은 한 단계 뒤로 가고 닫힘 요청을 내지 않는다`() {
        hostFullWindow()
        composeTestRule.onNodeWithTag("paletteModal-root").assertIsFocused()

        val window = fullWindowDialogWindow()
        composeTestRule.runOnUiThread {
            window.decorView.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BACK))
            window.decorView.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BACK))
        }
        composeTestRule.waitForIdle()

        assertWithMessage("BACK 뒤 한 단계 뒤로 가기가 1회가 아니다").that(stepBackEvents).hasSize(1)
        assertWithMessage("BACK 이 닫힘 요청을 냈다").that(dismissEvents).isEmpty()
    }

    @Test
    fun `창 전체 카드에서 Esc는 한 단계 뒤로 가고 닫힘 요청을 내지 않는다`() {
        enterTouchModeForNewWindows()
        hostFullWindow()

        composeTestRule.onNodeWithTag("paletteModal-root").performKeyInput { pressKey(Key.Escape) }
        composeTestRule.waitForIdle()

        assertWithMessage("Esc 뒤 한 단계 뒤로 가기가 1회가 아니다").that(stepBackEvents).hasSize(1)
        assertWithMessage("Esc 가 닫힘 요청을 냈다").that(dismissEvents).isEmpty()
    }

    @Test
    fun `창 전체 카드에서는 어디를 눌러도 바깥 tap 닫힘이 없다`() {
        hostFullWindow()

        composeTestRule.onNodeWithTag("paletteModal-root").performTouchInput { click(Offset(100f, 100f)) }
        composeTestRule.waitForIdle()

        assertWithMessage("창 전체 카드에서 tap 이 닫힘 요청을 냈다").that(dismissEvents).isEmpty()
    }

    /** 대조 — 일시정지는 표시 방식과 무관하게 창 전체를 닫는다. */
    @Test
    fun `창 전체 카드에서도 골격 바깥 생명주기가 ON_PAUSE하면 닫힘 요청이 1회 온다`() {
        val owner = ModalTestLifecycleOwner().apply { registry.currentState = Lifecycle.State.RESUMED }
        hostFullWindow(lifecycleOwner = owner)

        composeTestRule.runOnUiThread { owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE) }
        composeTestRule.waitForIdle()

        assertWithMessage("ON_PAUSE 뒤 닫힘 요청이 1회가 아니다").that(dismissEvents).hasSize(1)
        assertWithMessage("ON_PAUSE 가 한 단계 뒤로 가기를 냈다").that(stepBackEvents).isEmpty()
    }

    private companion object {
        private val DefaultAnchorX = 1000.dp
        private val DefaultAnchorY = 100.dp
        private val DefaultAnchorSize = 48.dp
        private const val DefaultAnchorSizePx = 48f

        /** [scrim 그림 여부와 카드 배치 여부는 매 관측에서 동치다] 프레임 스텝 상한. */
        private const val MaxFrameSteps = 10

        /**
         * 창 gravity `TOP`(0x30) | `START`(0x00800003) 의 리터럴 — 생산 식(`Gravity` 상수 조합)과
         * 독립인 오라클이다.
         */
        private const val TopStartGravity = 0x00800033

        /**
         * 시스템 바 배경 그리기 플래그(`FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS`, 비트값
         * `0x80000000`)의 리터럴 — 생산 식(`WindowManager.LayoutParams` 상수)과 독립인
         * 오라클이다.
         */
        private const val SystemBarBackgroundsFlagBit = Int.MIN_VALUE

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
