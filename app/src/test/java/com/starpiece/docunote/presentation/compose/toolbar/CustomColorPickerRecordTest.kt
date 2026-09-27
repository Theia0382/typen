package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.PenColors
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 최근 사용 색 기록 계약 — 커스텀 색 편집 카드([CustomColorPickerPopup])를 담는
 * [PaletteModalWindow] 가 **닫힐 때**(닫기 X · 카드 밖 탭 · `Back` · `Esc` · 일시정지 · 셀렉터째
 * 이탈) 그 순간까지의 마지막 커밋값 1건만 기록됨을 [ColorPaletteSelector] 를 통해 실제로
 * 여닫으며 검증한다(닫힘 1회 = 기록 1건). 커밋이 없으면 기록도 없다.
 *
 * # 테스트 환경
 *
 * `w1280dp-h800dp-land` qualifiers 로 호스팅한다 — [ColorPaletteRecentRowTest] 와 동일한
 * 이유(기본 창 폭의 팝업 절삭 회피).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class CustomColorPickerRecordTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private val recorded = mutableListOf<Int>()
    private val committed = mutableListOf<Int>()

    /**
     * 호스트의 현재색 — 클래스 필드 스냅숏 상태로 두어, `remember` 로 컴포지션에 갇히지 않고
     * 테스트 스레드에서 직접 `hostColor = X` 로 써서 외부 변경(대상 전환·Undo·펜 종류 전환·대상
     * 삭제 등)을 모사할 수 있게 한다. 커밋값이 곧바로 [ColorPaletteSelector] 의 `currentColor`
     * 로 되돌아오는 실 호스트 형상으로 고정한다(커밋 → 되먹임).
     */
    private var hostColor by mutableStateOf(PenColors.BLACK)

    private fun openCustomPicker(
        palette: List<Int> = PenColors.ALL,
        customAlpha: Int = 0xFF,
        lifecycleOwner: LifecycleOwner? = null,
        recentColors: List<Int> = emptyList(),
    ) {
        composeRule.setContent {
            val content = @androidx.compose.runtime.Composable {
                DocunoteTheme {
                    ColorPaletteSelector(
                        palette = palette,
                        currentColor = hostColor,
                        onColorSelected = {
                            committed += it
                            hostColor = it
                        },
                        surfaceTag = "penColor",
                        customAlpha = customAlpha,
                        recentColors = recentColors,
                        onRecentColorUsed = { recorded += it },
                        modifier = Modifier.width(208.dp)
                    )
                }
            }
            if (lifecycleOwner != null) {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) { content() }
            } else {
                content()
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("palettePicker-custom").performClick()
        composeRule.waitForIdle()
    }

    /** 카드 헤더의 닫기 버튼(X) — 편집 카드와 창을 함께 닫는다. */
    private fun closeEditorCard() {
        composeRule.onNodeWithContentDescription("사용자 지정 색 닫기").performClick()
        composeRule.waitForIdle()
    }

    private fun commitHex(hex: String) {
        composeRule.onNodeWithTag("palettePicker-hex").performTextClearance()
        composeRule.onNodeWithTag("palettePicker-hex").performTextInput(hex)
        composeRule.onNodeWithTag("palettePicker-hex").performImeAction()
        composeRule.waitForIdle()
    }

    @Test
    fun `커밋 없이 닫으면 기록이 없다`() {
        openCustomPicker()
        closeEditorCard()

        assertThat(recorded).isEmpty()
    }

    /**
     * 대기값이 [hostColor] 를 key 로 재키잉되지 않는다는 판별도 겸한다 — 커밋이 곧바로
     * `currentColor` 로 되먹여지는 이 호스트 구성에서, 대기값이 재키잉된다면 두 번째 커밋의
     * 되먹임만으로 방금 쓴 대기값이 사라져 기록이 빈다(자기 커밋 되먹임 내성).
     */
    @Test
    fun `닫기 전엔 기록이 없고 닫은 뒤 카드 개방 동안의 최종 HEX 값 1건만 기록된다`() {
        openCustomPicker()
        commitHex("1A5E9C")
        commitHex("1A5E9D")
        assertThat(recorded).isEmpty()

        closeEditorCard()

        assertThat(recorded).containsExactly(0x1A5E9D)
    }

    @Test
    fun `셀렉터째 제거되어도 마지막 커밋값이 기록된다`() {
        var shown by mutableStateOf(true)
        composeRule.setContent {
            DocunoteTheme {
                if (shown) {
                    ColorPaletteSelector(
                        palette = PenColors.ALL,
                        currentColor = PenColors.BLACK,
                        onColorSelected = {},
                        surfaceTag = "penColor",
                        onRecentColorUsed = { recorded += it },
                        modifier = Modifier.width(208.dp)
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("palettePicker-custom").performClick()
        composeRule.waitForIdle()
        commitHex("1A5E9C")

        shown = false
        composeRule.waitForIdle()

        assertThat(recorded).containsExactly(0x1A5E9C)
    }

    /**
     * 편집 카드가 열려 있는 동안 호출부가 기록 콜백을 바꾼 뒤 셀렉터째 이탈하면, 구조적 안전망의
     * 플러시는 바뀐(최신) 콜백으로 기록한다 — 편집 모드에 들어선 시점의 콜백에 고착되지 않는다.
     */
    @Test
    fun `편집 카드가 열린 동안 바뀐 기록 콜백으로 셀렉터째 이탈 기록이 간다`() {
        val firstRecorded = mutableListOf<Int>()
        val latestRecorded = mutableListOf<Int>()
        val recordToFirst: (Int) -> Unit = { firstRecorded += it }
        val recordToLatest: (Int) -> Unit = { latestRecorded += it }
        var useLatest by mutableStateOf(false)
        var shown by mutableStateOf(true)
        composeRule.setContent {
            DocunoteTheme {
                if (shown) {
                    ColorPaletteSelector(
                        palette = PenColors.ALL,
                        currentColor = PenColors.BLACK,
                        onColorSelected = {},
                        surfaceTag = "penColor",
                        onRecentColorUsed = if (useLatest) recordToLatest else recordToFirst,
                        modifier = Modifier.width(208.dp)
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("palettePicker-custom").performClick()
        composeRule.waitForIdle()
        commitHex("1A5E9C")

        useLatest = true
        composeRule.waitForIdle()
        shown = false
        composeRule.waitForIdle()

        assertWithMessage("편집 모드에 들어선 시점의 기록 콜백이 불렸다").that(firstRecorded).isEmpty()
        assertThat(latestRecorded).containsExactly(0x1A5E9C)
    }

    /**
     * 카드가 열린 채 `ON_PAUSE` 가 오면(부모 컴포지션 생명주기 — [PaletteModalWindow] 가
     * 관찰하는 그 생명주기) 골격이 즉시 닫힘을 요청해, 그 시점까지의 커밋값이 기록되고 창이
     * 제거된다. 복귀해도 이미 닫혀 있어 추가 기록은 없다.
     */
    @Test
    fun `카드가 열린 채 ON_PAUSE가 오면 그 시점 값이 기록되고 창이 닫힌다`() {
        val owner = TestLifecycleOwner().apply { registry.currentState = Lifecycle.State.RESUMED }
        openCustomPicker(lifecycleOwner = owner)
        commitHex("1A5E9C")
        composeRule.onNodeWithTag("palettePicker-editor").assertExists()

        composeRule.runOnUiThread {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        composeRule.waitForIdle()

        assertThat(recorded).containsExactly(0x1A5E9C)
        composeRule.onNodeWithTag("palettePicker-editor").assertDoesNotExist()

        composeRule.waitForIdle()
        assertThat(recorded).containsExactly(0x1A5E9C)
    }

    /** 카드 밖(scrim) 탭으로 닫아도 그 시점까지의 커밋값이 기록된다. */
    @Test
    fun `HEX 커밋 후 카드 밖 탭으로 닫으면 그 값이 기록된다`() {
        openCustomPicker()
        commitHex("1A5E9D")

        composeRule.tapPaletteScrimOutsideCard()
        composeRule.waitForIdle()

        assertThat(recorded).containsExactly(0x1A5E9D)
    }

    /**
     * 창 `Back`(창의 `decorView` 에 직접 배달)으로 닫아도 그 시점까지의 커밋값이 기록된다.
     * `commitHex` 의 Done 이 칸의 focus 를 해제해 루트로 되돌리므로(카드 안 자식이 focus 면
     * Compose 루트가 Back KeyDown 을 focus 이동으로 소비해 창의 Back 추적이 시작되지 못한다),
     * 이 순서 자체가 그 사전조건을 만족한다.
     */
    @Test
    fun `HEX 커밋 후 창 Back으로 닫으면 그 값이 기록된다`() {
        openCustomPicker()
        commitHex("264653")

        val root = composeRule.onNodeWithTag("palettePicker-editor").fetchSemanticsNode().root as ViewRootForTest
        val window = (root.view.parent as DialogWindowProvider).window
        composeRule.runOnUiThread {
            window.decorView.dispatchKeyEvent(
                android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BACK)
            )
            window.decorView.dispatchKeyEvent(
                android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BACK)
            )
        }
        composeRule.waitForIdle()

        assertThat(recorded).containsExactly(0x264653)
    }

    /** 창 루트의 `Esc` 로 닫아도 그 시점까지의 커밋값이 기록된다. */
    @Test
    fun `HEX 커밋 후 창 루트 Esc로 닫으면 그 값이 기록된다`() {
        openCustomPicker()
        commitHex("E9C46A")

        composeRule.onNodeWithTag("paletteModal-root").performKeyInput { pressKey(Key.Escape) }
        composeRule.waitForIdle()

        assertThat(recorded).containsExactly(0xE9C46A)
    }

    @Test
    fun `SV면 탭 1회 커밋 후 닫으면 커밋값 RGB가 1건 기록된다`() {
        openCustomPicker()

        composeRule.onNodeWithTag("palettePicker-sv").performTouchInput { down(center) }
        composeRule.onNodeWithTag("palettePicker-sv").performTouchInput { up() }
        composeRule.waitForIdle()

        assertThat(committed).hasSize(1)
        closeEditorCard()

        assertThat(recorded).containsExactly(committed.single() and 0x00FFFFFF)
    }

    @Test
    fun `형광펜 표면 HEX 커밋은 alpha 합성이고 기록은 RGB다`() {
        var committed: Int? = null
        composeRule.setContent {
            DocunoteTheme {
                ColorPaletteSelector(
                    palette = PenColors.ALL,
                    currentColor = PenColors.BLACK,
                    onColorSelected = { committed = it },
                    surfaceTag = "penColor",
                    customAlpha = 0x80,
                    onRecentColorUsed = { recorded += it },
                    modifier = Modifier.width(208.dp)
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("palettePicker-custom").performClick()
        composeRule.waitForIdle()

        commitHex("1A5E9C")
        assertThat(committed).isEqualTo(0x801A5E9C.toInt())

        closeEditorCard()

        assertThat(recorded).containsExactly(0x1A5E9C)
    }

}

/** [LifecycleRegistry] 를 테스트가 직접 구동하는 최소 [LifecycleOwner]. */
private class TestLifecycleOwner : LifecycleOwner {
    val registry: LifecycleRegistry = LifecycleRegistry.createUnsafe(this)
    override val lifecycle: Lifecycle get() = registry
}
