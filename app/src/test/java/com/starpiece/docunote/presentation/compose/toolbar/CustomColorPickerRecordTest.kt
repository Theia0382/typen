package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.PenColors
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 최근 사용 색 기록 계약 — 인라인 커스텀 피커 절([CustomColorPickerSection])이 컴포지션을
 * 떠날 때(접기·탭 전환·표면 게이트로 인한 셀렉터째 제거 등 전부가 이 한 사건으로 수렴)와
 * 일시정지(`ON_PAUSE`, 절은 유지) 시점에, 절 개방 동안의 마지막 커밋값 1건만 기록됨을
 * [ColorPaletteSelector] 를 통해 실제로 여닫으며 검증한다. 커밋이 없으면 기록도 없다.
 *
 * # 테스트 환경
 *
 * `w1280dp-h800dp-land` qualifiers 로 호스팅한다 — [ColorPaletteRecentRowTest] 와 동일한
 * 이유(기본 창 폭의 팝업 절삭 회피).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class CustomColorPickerRecordTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private val recorded = mutableListOf<Int>()

    private fun openCustomPicker(
        palette: List<Int> = PenColors.ALL,
        customAlpha: Int = 0xFF,
        lifecycleOwner: LifecycleOwner? = null,
    ) {
        composeRule.setContent {
            val content = @androidx.compose.runtime.Composable {
                DocunoteTheme {
                    ColorPaletteSelector(
                        palette = palette,
                        currentColor = PenColors.BLACK,
                        onColorSelected = {},
                        surfaceTag = "penColor",
                        customAlpha = customAlpha,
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

    private fun collapseSection() {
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
    fun `커밋 없이 접으면 기록이 없다`() {
        openCustomPicker()
        collapseSection()

        assertThat(recorded).isEmpty()
    }

    @Test
    fun `접기 전엔 기록이 없고 접은 뒤 절 개방 동안의 최종 HEX 값 1건만 기록된다`() {
        openCustomPicker()
        commitHex("1A5E9C")
        commitHex("1A5E9D")
        assertThat(recorded).isEmpty()

        collapseSection()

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

    @Test
    fun `절이 열린 채 ON_PAUSE가 오면 그 시점 값이 선기록되고 접으면 다시 기록된다`() {
        val owner = TestLifecycleOwner().apply { registry.currentState = Lifecycle.State.RESUMED }
        openCustomPicker(lifecycleOwner = owner)
        commitHex("1A5E9C")

        composeRule.runOnUiThread {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        composeRule.waitForIdle()

        assertThat(recorded).containsExactly(0x1A5E9C)
        composeRule.onNodeWithTag("palettePicker-section").assertExists()

        collapseSection()

        assertThat(recorded).containsExactly(0x1A5E9C, 0x1A5E9C)
    }

    @Test
    fun `SV면 탭 1회 커밋 후 접으면 커밋값 RGB가 1건 기록된다`() {
        openCustomPicker()

        composeRule.onNodeWithTag("palettePicker-sv").performTouchInput { down(center) }
        composeRule.onNodeWithTag("palettePicker-sv").performTouchInput { up() }
        composeRule.waitForIdle()

        collapseSection()

        assertThat(recorded).hasSize(1)
        assertThat(recorded[0] and 0xFF000000.toInt()).isEqualTo(0)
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

        collapseSection()

        assertThat(recorded).containsExactly(0x1A5E9C)
    }

    @Test
    fun `HEX 커밋 후 인라인 프리셋을 탭해도 대기값은 유지된다`() {
        openCustomPicker()
        commitHex("1A5E9C")

        composeRule.onNodeWithTag("colorButton-${PenColors.RED.toColorHexTag()}").performClick()
        composeRule.waitForIdle()

        collapseSection()

        assertThat(recorded).containsExactly(0x1A5E9C)
    }
}

/** [LifecycleRegistry] 를 테스트가 직접 구동하는 최소 [LifecycleOwner]. */
private class TestLifecycleOwner : LifecycleOwner {
    val registry: LifecycleRegistry = LifecycleRegistry.createUnsafe(this)
    override val lifecycle: Lifecycle get() = registry
}
