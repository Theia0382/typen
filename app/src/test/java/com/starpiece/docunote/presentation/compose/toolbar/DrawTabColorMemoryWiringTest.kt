package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.PenColors
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.input.InputMode
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [DrawTab] 펜 타입 Segmented 클릭 → [resolvePenConfigChange] 배선까지 이어지는 도구별 색 · 두께
 * 기억의 배선 레벨 가드 — 순수 함수 자체는 [PenToolMemory] 계열 테스트가 담당하고, 여기서는 UI
 * 클릭이 그 함수를 거쳐 실제로 기억색을 복원하는지를 검증한다.
 *
 * 호출부(편집 화면 명령 허브 `EditorCommandHub.onPenConfigChanged`)의 배선을 그대로 재현한다: 콜백에서
 * [resolvePenConfigChange] 를 호출해 [penConfig]/[penToolMemory] state 를 갱신한다
 * (선례 [InsertTabSliderCommitTest]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h1280dp-land")
class DrawTabColorMemoryWiringTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    /**
     * PEN(검정) 상태에서 PRESSURE_PEN 으로 전환하면, 사전에 기억된 PRESSURE_PEN 의 색
     * (보라 — 팔레트 기본값과 상이한 독립 리터럴)으로 복원된 [PenConfig] 가 최종 적용된다.
     */
    @Test
    fun `penType segment click restores remembered color via resolvePenConfigChange wiring`() {
        var penConfig by mutableStateOf(PenConfig.default())
        var penToolMemory by mutableStateOf(
            PenToolMemory.default().remembering(PenConfig.pressurePen(PenColors.PURPLE))
        )

        composeRule.setContent {
            DocunoteTheme {
                DrawTab(
                    currentInputMode = InputMode.ShapeDrawing,
                    currentPenConfig = penConfig,
                    fingerAsPenEnabled = true,
                    onPenConfigChanged = { newConfig ->
                        val (resolvedConfig, updatedMemory) =
                            resolvePenConfigChange(penConfig, newConfig, penToolMemory)
                        penConfig = resolvedConfig
                        penToolMemory = updatedMemory
                    },
                    onFingerAsPenEnabledChanged = {},
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("압력 펜").performClick()
        composeRule.waitForIdle()

        assertThat(penConfig.penType).isEqualTo(PenType.PRESSURE_PEN)
        assertThat(penConfig.color).isEqualTo(PenColors.PURPLE)
    }

    /**
     * 위 테스트는 호출부 배선을 **재현**하므로, 실 편집 화면이 그 위임을 잃어도 GREEN 이다 — 도구별 기억이 실제로 사는
     * 지점은 편집 화면 도구 상태(`EditorToolState.kt` 의 `rememberEditorToolState`)와 툴바의 `onPenConfigChanged` 를 받는
     * 명령 허브(`EditorCommandHub.onPenConfigChanged`)다. 그 위임이 소스에 존속하는지를 소스 게이트로 별도 봉인한다(단위
     * 테스트 작업 디렉터리는 `app/` 이다).
     *
     * 검사 대상은 네 요소다: (a) 화면 재생성에 보존되는 `penToolMemory` state, (b) 편집 화면이 툴바의 `onPenConfigChanged` 를
     * 허브 메서드에 결선, (c) 허브의 `resolvePenConfigChange` 위임 호출, (d) 그 산출로 두 state 를 모두 갱신하는 대입. 하나라도
     * 빠지면 UI 클릭이 기억색을 복원하지 못한다.
     */
    @Test
    fun `EditorScreen delegates pen config changes to resolvePenConfigChange`() {
        val toolStateSource = File("$EDITOR_PACKAGE_DIR/EditorToolState.kt").readText()
        val editorScreenSource = File("$EDITOR_PACKAGE_DIR/EditorScreen.kt").readText()
        val commandHubSource = File("$EDITOR_PACKAGE_DIR/EditorCommandHub.kt").readText()

        assertWithMessage("편집 화면 도구 상태가 penToolMemory 를 rememberSaveable 로 보존하지 않는다 — 도구별 기억 상태 소실")
            .that(toolStateSource)
            .contains("rememberSaveable(stateSaver = PenToolMemory.Saver)")

        assertWithMessage("EditorScreen 이 툴바의 onPenConfigChanged 를 명령 허브에 결선하지 않는다 — 도구별 기억 배선 소실")
            .that(editorScreenSource)
            .contains("onPenConfigChanged = { newConfig -> commandHub.onPenConfigChanged(newConfig, placementActive) },")

        assertWithMessage("명령 허브의 onPenConfigChanged 가 resolvePenConfigChange 로 위임하지 않는다 — 도구별 기억 배선 소실")
            .that(
                Regex("""resolvePenConfigChange\(toolState\.penConfig, newConfig, toolState\.penToolMemory\)""")
                    .findAll(commandHubSource).count()
            )
            .isEqualTo(1)

        assertWithMessage("명령 허브가 resolvePenConfigChange 산출로 펜 설정 · penToolMemory 를 갱신하지 않는다 — 기억이 누적되지 않는다")
            .that(
                Regex("""toolState\.penConfig = resolvedConfig""").findAll(commandHubSource).count() == 1 &&
                    Regex("""toolState\.penToolMemory = updatedMemory""").findAll(commandHubSource).count() == 1
            )
            .isTrue()
    }

    private companion object {
        private const val EDITOR_PACKAGE_DIR =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor"
    }
}
