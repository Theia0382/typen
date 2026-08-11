package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewstate.FormattingViewState
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.presentation.compose.editor.ImeFocusReclaimEffect
import com.starpiece.docunote.presentation.compose.editor.rememberEditableFocusClaimState
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [ToolbarPanel] LAYOUT 탭의 사용자 정의 여백 mm 필드가 편집형 양보(claim) 신호를 실 4홉
 * 배관(`MarginTextField`→`MarginInputFields`→`LayoutTab`→`ToolbarPanel`→호출부)으로 실제로
 * production claim state 까지 전달하는지 검증하는 통합 하네스(P30 2차 하네스).
 *
 * [EditorImeFocusOwnershipTest] 의 최소 동거 트리(1차 하네스, C-1~C-7)는 victim 의
 * `onFocusChanged` 가 claim SSoT 를 직접 호출해 재획득 판정 로직 자체를 검증한다 — 4홉 배관
 * 자체가 침묵 단선되는 결함(신설 필드가 claim 배선을 누락하는 등)은 그 하네스가 포착하지
 * 못한다. 본 하네스는 실 [ToolbarPanel]·[LayoutTab] 을 그대로 host 하고
 * `onFocusClaimChanged` 를 claim SSoT 까지 실제로 연결해 그 배관 자체를 가드한다.
 *
 * 여백 프리셋은 [MarginPreset.CUSTOM] 으로 seed 해 mm 필드 4종이 진입 즉시 노출되도록 한다
 * (드롭다운 상호작용은 [LayoutTabPresetDropdownTest] 가 별도로 담당).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class MarginFocusClaimIntegrationTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private val imeTag = "ime"

    private fun hostEditorLikeTree(onMarginsChanged: (PageSettings) -> Unit = {}): FocusHandles {
        lateinit var imeRequester: FocusRequester
        composeRule.setContent {
            val requester = remember { FocusRequester() }
            imeRequester = requester
            var imeHasFocus by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { requester.requestFocus() }

            val claimState = rememberEditableFocusClaimState()
            ImeFocusReclaimEffect(
                imeHasFocus = imeHasFocus,
                editableFocusClaims = claimState.claims,
                imeFocusRequester = requester,
            )

            var settings by remember { mutableStateOf(PageSettings()) }
            var preset by remember { mutableStateOf<MarginPreset?>(MarginPreset.CUSTOM) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onPreviewKeyEvent { false }
            ) {
                ToolbarPanel(
                    formattingState = FormattingViewState(),
                    renderingState = ToolbarRenderingState(),
                    currentInputMode = InputMode.TextInput,
                    currentPenConfig = PenConfig.default(),
                    onFormatChanged = {},
                    onFontSizeChanged = {},
                    onAlignmentChanged = {},
                    onColorSelected = {},
                    onInputModeChanged = {},
                    onPenConfigChanged = {},
                    currentPageSettings = settings,
                    onPageSettingsChanged = { newSettings ->
                        settings = newSettings
                        onMarginsChanged(newSettings)
                    },
                    selectedMarginPreset = preset,
                    onMarginPresetSelected = { preset = it },
                    onFocusClaimChanged = claimState::onClaimChanged,
                    modifier = Modifier.width(240.dp)
                )

                BasicTextField(
                    value = TextFieldValue(""),
                    onValueChange = {},
                    modifier = Modifier
                        .size(1.dp)
                        .alpha(0f)
                        .focusRequester(requester)
                        .onFocusChanged { imeHasFocus = it.isFocused }
                        .testTag(imeTag)
                )
            }
        }
        composeRule.waitForIdle()
        return FocusHandles(imeRequester)
    }

    private data class FocusHandles(val imeRequester: FocusRequester)

    /**
     * C-5 — 실 4홉 claim 배관을 경유해 mm 필드가 focus 를 유지하고(AC-1 본체), 입력이
     * 반영되며, focus 이탈 시 commit 콜백이 발화한다 — 배관 무단선의 증거.
     */
    @Test
    fun c5_marginFieldFocusRetained_throughRealClaimWiring_andCommitFires() {
        val emitted = mutableListOf<PageSettings>()
        hostEditorLikeTree(onMarginsChanged = { emitted += it })

        composeRule.onNodeWithText("LAYOUT").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("좌측").performScrollTo().performClick()
        composeRule.waitForIdle()

        // 실 4홉 claim 배관을 통해 IME 필드로 재요청되지 않고 focus 를 유지한다.
        composeRule.onNodeWithText("좌측").assertIsFocused()

        composeRule.onNodeWithText("좌측").performTextReplacement("40")
        composeRule.waitForIdle()

        // focus 이탈(우측 필드 탭) → commit 발화.
        composeRule.onNodeWithText("우측").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "실 4홉 claim 배관을 경유한 mm 필드 입력이 onPageSettingsChanged 로 commit 되지 않았다" +
                " — claim 배선이 침묵 단선됐을 수 있다"
        ).that(emitted).isNotEmpty()
    }

    /**
     * C-5b — mm 필드 focus 중 LAYOUT 탭을 이탈(다른 탭 선택)해 서브트리가 dispose 되면,
     * `DisposableEffect` 의 release 보증으로 claim 이 복귀하고 IME 필드가 focus 를 회수한다
     * (R1 — dispose stale 로 claim 이 고착되지 않음을 실 배관으로 확인).
     */
    @Test
    fun c5b_leavingLayoutTabWhileFieldFocused_releasesClaimAndReclaimsIme() {
        hostEditorLikeTree()

        composeRule.onNodeWithText("LAYOUT").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("좌측").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("좌측").assertIsFocused()

        // LayoutTab 서브트리 dispose(HOME 탭 전환) — DisposableEffect release 가 claim 을 해제해야 한다.
        composeRule.onNodeWithText("HOME").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(imeTag).assertIsFocused()
    }
}
