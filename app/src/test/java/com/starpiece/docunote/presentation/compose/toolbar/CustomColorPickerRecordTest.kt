package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
 * 절이 그 확정값을 아직 보여주고 있는 동안 같은 팔레트(인라인 프리셋·팝업 그리드·최근 사용
 * 색 행)에서 **다른** RGB 를 재선택하면 그 대기값은 폐기된다 — 재선택이 아닌 경로(대상 전환·
 * 펜 종류 전환·실행 취소 등)로 현재색이 바뀐 경우에는 절이 원인을 구별할 수 없어 대기값이
 * 그대로 보존된다.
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
    private val committed = mutableListOf<Int>()

    /**
     * 호스트의 현재색 — 클래스 필드 스냅샷 상태로 두어, `remember` 로 컴포지션에 갇히지 않고
     * 테스트 스레드에서 직접 `hostColor = X` 로 써서 외부 변경(대상 전환·Undo·펜 종류 전환·대상
     * 삭제 등 절이 원인을 모르는 경로)을 모사할 수 있게 한다.
     */
    private var hostColor by mutableStateOf(PenColors.BLACK)

    /**
     * 실 호스트처럼 커밋값이 곧바로 [ColorPaletteSelector] 의 `currentColor` 로 되돌아오게
     * 호스팅한다([feedBack] 기본값 `true`) — 절의 피커 base 는 `currentColor` 를 key 로
     * 재정렬되므로, 현재색이 고정된 호스트에서는 "커밋으로 현재색이 바뀌어도 기록 대기값이
     * 살아남는가" 가 판별되지 않는다. [feedBack] 을 `false` 로 주면 커밋이 [hostColor] 를
     * 바꾸지 않는 역방향 선택 호스트를 모사한다.
     */
    private fun openCustomPicker(
        palette: List<Int> = PenColors.ALL,
        customAlpha: Int = 0xFF,
        lifecycleOwner: LifecycleOwner? = null,
        recentColors: List<Int> = emptyList(),
        feedBack: Boolean = true,
    ) {
        composeRule.setContent {
            val content = @androidx.compose.runtime.Composable {
                DocunoteTheme {
                    ColorPaletteSelector(
                        palette = palette,
                        currentColor = hostColor,
                        onColorSelected = {
                            committed += it
                            if (feedBack) {
                                hostColor = it
                            }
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

    /** 트리거를 다시 눌러 팝업을 연다 — "사용자 지정…" 탭이 이미 팝업을 닫혔기 때문에 필요. */
    private fun openPopup() {
        composeRule.onNodeWithTag("paletteTrigger-penColor").performClick()
        composeRule.waitForIdle()
    }

    /** 팝업 최근 사용 색 행에서 합성 ARGB `composeSurfaceColor(customAlpha, rgb)` 스와치를 탭한다. */
    private fun tapRecent(rgb: Int, customAlpha: Int = 0xFF) {
        val tag = "recentColor-penColor-${composeSurfaceColor(customAlpha, rgb).toColorHexTag()}"
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
    }

    /** 팝업 전체 팔레트 그리드에서 [argb] 스와치를 탭한다. */
    private fun tapGrid(argb: Int) {
        composeRule.onNodeWithTag("paletteColor-${argb.toColorHexTag()}").performClick()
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

        assertThat(committed).hasSize(1)
        collapseSection()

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

        collapseSection()

        assertThat(recorded).containsExactly(0x1A5E9C)
    }

    /**
     * 절을 연 채 최근 사용 색 행을 재선택하면, 화면에서 사라지는 확정값의 기록 대기는
     * 그 순간 폐기되고 새로 고른 값이 그 자리에서 즉시 기록된다(재선택 자체의 기록 경로) —
     * 그 뒤 접어도 폐기된 값이 다시 나타나지 않는다.
     */
    @Test
    fun `HEX 커밋 후 최근 행 재선택은 대기값을 폐기하고 즉시 기록한다`() {
        openCustomPicker(recentColors = listOf(0x2A9D8F))
        commitHex("1A5E9D")

        openPopup()
        tapRecent(0x2A9D8F)
        assertThat(recorded).containsExactly(0x2A9D8F)
        assertThat(committed).containsExactly(0xFF1A5E9D.toInt(), 0xFF2A9D8F.toInt()).inOrder()

        collapseSection()

        assertThat(recorded).containsExactly(0x2A9D8F)
    }

    /** 팝업 전체 그리드 재선택도 최근 행과 같은 폐기를 일으킨다(그리드 자체는 기록하지 않는다). */
    @Test
    fun `HEX 커밋 후 팝업 그리드 재선택은 대기값을 폐기한다`() {
        openCustomPicker()
        commitHex("1A5E9C")

        openPopup()
        tapGrid(PenColors.GREEN)
        assertThat(committed).containsExactly(0xFF1A5E9C.toInt(), PenColors.GREEN).inOrder()

        collapseSection()

        assertThat(recorded).isEmpty()
    }

    /**
     * 대기값이 있는 동안 같은 팔레트에서 다른 색을 인라인 프리셋으로 고르면 대기값이
     * 폐기된다 — 화면에서 이미 사라진 확정값을 절 닫힘 때 기록하지 않기 위함이다.
     */
    @Test
    fun `HEX 커밋 후 인라인 프리셋을 탭하면 대기값이 폐기된다`() {
        openCustomPicker()
        commitHex("1A5E9C")

        composeRule.onNodeWithTag("colorButton-${PenColors.RED.toColorHexTag()}").performClick()
        composeRule.waitForIdle()
        assertThat(committed).containsExactly(0xFF1A5E9C.toInt(), PenColors.RED).inOrder()

        collapseSection()

        assertThat(recorded).isEmpty()
    }

    /**
     * 대기값이 현재색을 key 로 재생성되면 안 된다는 판별 leg — 절을 연 뒤 인라인 프리셋 탭으로
     * 현재색을 먼저 바꾸고(그 시점엔 대기값이 없어 폐기할 것이 없다), 그 다음 커밋한다. 대기값
     * 상태가 현재색이 바뀔 때마다 새로 만들어지면, 절 이탈 시점에 읽히는 상태(절이 처음 뜰 때
     * 잡힌 것)에는 커밋값이 한 번도 쓰이지 않아 빈 기록이 된다.
     */
    @Test
    fun `현재색이 커밋 전에 바뀌어도 기록은 그 커밋값이다`() {
        openCustomPicker()
        composeRule.onNodeWithTag("colorButton-${PenColors.BLUE.toColorHexTag()}").performClick()
        composeRule.waitForIdle()
        commitHex("1A5E9C")
        assertThat(committed)
            .containsExactly(PenColors.BLUE, 0xFF1A5E9C.toInt())
            .inOrder()

        collapseSection()

        assertThat(recorded).containsExactly(0x1A5E9C)
    }

    /**
     * 대상 전환처럼 절이 원인을 모르는 경로로 현재색이 바뀐 뒤에 인라인 프리셋을 재선택해도,
     * 그 순간 피커가 보여주는 값은 이미 바뀐 현재색이지 대기값이 아니므로("피커가 대기값을
     * 보여주고 있을 때"라는 조건이 성립하지 않는다) 대기값은 폐기되지 않고 보존된다.
     */
    @Test
    fun `대상 전환 뒤 인라인 프리셋 재선택은 대기값을 보존한다`() {
        openCustomPicker()
        commitHex("1A5E9C")

        hostColor = 0xFF264653.toInt()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("colorButton-${PenColors.RED.toColorHexTag()}").performClick()
        composeRule.waitForIdle()

        collapseSection()

        assertThat(recorded).containsExactly(0x1A5E9C)
    }

    /** 재선택 자체가 없으면(외부 변경만 있고 팔레트 탭이 없으면) 대기값은 그대로 기록된다. */
    @Test
    fun `외부에서 색이 바뀌어도 재선택 없이 접으면 대기값이 그대로 기록된다`() {
        openCustomPicker()
        commitHex("1A5E9C")

        hostColor = 0xFF264653.toInt()
        composeRule.waitForIdle()

        collapseSection()

        assertThat(recorded).containsExactly(0x1A5E9C)
    }

    /**
     * 인라인 프리셋으로 먼저 현재색을 바꾼 뒤(그 시점엔 대기값이 없어 폐기할 것이 없다)
     * 커밋하고, 그 커밋값을 최근 행 재선택으로 폐기한다 — 재선택 판정이 절이 처음 뜰 때 잡힌
     * 상태가 아니라 항상 최신 피커 값을 본다는 것의 확인이다.
     */
    @Test
    fun `프리셋 재선택 뒤 커밋한 값도 최근 행 재선택으로 폐기된다`() {
        openCustomPicker(recentColors = listOf(0x2A9D8F))
        composeRule.onNodeWithTag("colorButton-${PenColors.BLUE.toColorHexTag()}").performClick()
        composeRule.waitForIdle()
        commitHex("1A5E9C")

        openPopup()
        tapRecent(0x2A9D8F)

        assertThat(committed)
            .containsExactly(PenColors.BLUE, 0xFF1A5E9C.toInt(), 0xFF2A9D8F.toInt())
            .inOrder()

        collapseSection()

        assertThat(recorded).containsExactly(0x2A9D8F)
    }

    /**
     * 역방향 선택 호스트(커밋이 현재색을 바꾸지 않는다) 에서도 최근 행 재선택은 대기값을
     * 폐기한다 — 판정 기준이 호스트의 현재색이 아니라 절의 피커 기준값이라는 것의 확인이다.
     * 판정 기준이 현재색이었다면 현재색이 그대로라 대기값이 살아남아 옛 확정값이 다시
     * 기록되었을 것이다.
     */
    @Test
    fun `역방향 선택 호스트에서도 최근 행 재선택은 대기값을 폐기한다`() {
        openCustomPicker(recentColors = listOf(0x2A9D8F), feedBack = false)
        commitHex("1A5E9D")

        openPopup()
        tapRecent(0x2A9D8F)

        collapseSection()

        assertThat(recorded).containsExactly(0x2A9D8F)
    }

    /** 재선택으로 고른 색이 대기값과 같은 RGB 면("다른 색"이 아니므로) 폐기하지 않는다. */
    @Test
    fun `재선택 색이 대기값과 같으면 폐기하지 않는다`() {
        openCustomPicker()
        commitHex("CC0000")

        composeRule.onNodeWithTag("colorButton-${PenColors.RED.toColorHexTag()}").performClick()
        composeRule.waitForIdle()
        assertThat(committed).containsExactly(0xFFCC0000.toInt(), 0xFFCC0000.toInt()).inOrder()

        collapseSection()

        assertThat(recorded).containsExactly(0xCC0000)
    }

    /**
     * 재선택으로 폐기된 대기값은 `ON_PAUSE` 선기록에서도 기록되지 않는다 — 기록 지점이 둘이라도
     * 같은 대기값을 읽으므로 폐기가 양쪽 모두에 적용된다.
     */
    @Test
    fun `재선택으로 폐기된 대기값은 ON_PAUSE에서도 선기록되지 않는다`() {
        val owner = TestLifecycleOwner().apply { registry.currentState = Lifecycle.State.RESUMED }
        openCustomPicker(lifecycleOwner = owner)
        commitHex("1A5E9C")

        composeRule.onNodeWithTag("colorButton-${PenColors.RED.toColorHexTag()}").performClick()
        composeRule.waitForIdle()

        composeRule.runOnUiThread {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        composeRule.waitForIdle()

        assertThat(recorded).isEmpty()
        composeRule.onNodeWithTag("palettePicker-section").assertExists()

        collapseSection()

        assertThat(recorded).isEmpty()
    }

    /**
     * `ON_PAUSE` 로 선기록된 뒤에도 대기값은 남아 있다(선기록은 대기값을 비우지 않는다) —
     * 복귀 후 최근 행을 재선택하면 그 남은 대기값이 폐기되고 새 값이 즉시 기록된다.
     */
    @Test
    fun `일시정지 선기록 뒤 복귀해 최근 행을 재선택하면 대기값이 폐기된다`() {
        val owner = TestLifecycleOwner().apply { registry.currentState = Lifecycle.State.RESUMED }
        openCustomPicker(lifecycleOwner = owner, recentColors = listOf(0x2A9D8F))
        commitHex("1A5E9C")

        composeRule.runOnUiThread {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        composeRule.waitForIdle()
        assertThat(recorded).containsExactly(0x1A5E9C)

        composeRule.runOnUiThread {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeRule.waitForIdle()

        openPopup()
        tapRecent(0x2A9D8F)

        collapseSection()

        assertThat(recorded).containsExactly(0x1A5E9C, 0x2A9D8F)
    }

    /**
     * 폐기는 대기값을 한 번 비울 뿐이다 — 재선택 뒤 피커로 다시 만든 새 커밋은 새 대기값이
     * 되어 정상적으로 기록된다(재선택이 이후의 모든 커밋을 영구히 막는 형상이 아니다).
     */
    @Test
    fun `폐기 뒤 다시 커밋한 값은 새로 대기해 기록된다`() {
        openCustomPicker()
        commitHex("1A5E9C")

        composeRule.onNodeWithTag("colorButton-${PenColors.RED.toColorHexTag()}").performClick()
        composeRule.waitForIdle()

        commitHex("1A5E9D")

        assertThat(committed)
            .containsExactly(0xFF1A5E9C.toInt(), PenColors.RED, 0xFF1A5E9D.toInt())
            .inOrder()

        collapseSection()

        assertThat(recorded).containsExactly(0x1A5E9D)
    }
}

/** [LifecycleRegistry] 를 테스트가 직접 구동하는 최소 [LifecycleOwner]. */
private class TestLifecycleOwner : LifecycleOwner {
    val registry: LifecycleRegistry = LifecycleRegistry.createUnsafe(this)
    override val lifecycle: Lifecycle get() = registry
}
