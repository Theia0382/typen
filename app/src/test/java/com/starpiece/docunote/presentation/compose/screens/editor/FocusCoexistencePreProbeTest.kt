package com.starpiece.docunote.presentation.compose.screens.editor

import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.compose.toolbar.LayoutTab
import com.starpiece.docunote.presentation.compose.toolbar.LayoutTabTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * D1(포커스 양보 조건화)·D2(focus-aware 키 pass-through) 설계 전제가 이 Robolectric 환경에서
 * 실제로 성립하는지 선확정하는 pre-probe다(Iter01 P16 스파이크 규약 승계 — 축별 3단 판정,
 * 파일 커밋 보존). UDQ-1=B(명시 양보 신호) 확정으로 PP-4(조상 hasFocus 합성 축)는 불요하다.
 *
 * # PP-1 — Material3 `OutlinedTextField` 병합 노드의 focus assertion 성립 여부
 *
 * **실측: GREEN.** `assertIsNotFocused()`/`assertIsFocused()` 모두 병합 노드(`Focused` semantics
 * property)에서 정상 판정된다 — 저장소의 기존 focus 하네스는 전부 invisible `BasicTextField`
 * 대상이었으나(선례 0건), `OutlinedTextField` 도 동일 매체로 동작한다. C-1/C-5 등 편집형 victim
 * 오라클의 매체로 채택한다.
 *
 * # PP-2 — 경쟁 편집형 focusable + 무조건 재요청 결선 동거 시 탈취 재현성
 *
 * **실측: GREEN(재현).** victim(OutlinedTextField)이 focus 를 얻어도, 형제로 배선된 무조건
 * 재요청(`LaunchedEffect(imeHasFocus) { if (!imeHasFocus) requestFocus() }`, 조건화 이전 형상의
 * 리터럴 미러)이 `waitForIdle()` 안에서 즉시 발화해 IME 필드가 focus 를 되빼앗는다 — victim 은
 * focus 를 유지하지 못한다. 이는 [EditorImeFocusOwnershipTest] 의 C-1 pre-fix RED 성립 조건이
 * 이 매체에서 실제로 재현됨을 확인한다.
 *
 * # PP-3 — 드롭다운 앵커(readOnly + `PrimaryNotEditable`)의 focusable 인스턴스화 여부
 *
 * **실측: GREEN(포커스 가능).** [LayoutTab] 의 용지 크기 드롭다운 앵커
 * (`LayoutTabTestTags.PAGE_SIZE_ANCHOR`)를 클릭하면 `assertIsFocused()` 가 성립한다 — 앵커는
 * `readOnly=true` + `menuAnchor(MenuAnchorType.PrimaryNotEditable)` 이지만 Material3 내부적으로
 * focus target 을 갖는다(OQ-5 해소). UDQ-1=B(권장안) 채택으로 이 실측은 D1 판정 축(claim 기반) 을
 * 게이트하지 않는다 — 앵커는 claim 을 걸지 않으므로 오늘과 동일하게 즉시 회수된다(C-3, §2.1.7
 * 설계 비게이트). 결과는 실기기 B-6 기대 기술의 참조 자료로만 쓴다.
 *
 * # PP-5 — `performKeyPress` 가 focused 자손 보유 상태에서 조상 `onPreviewKeyEvent` 를 관통하는가
 *
 * **실측: GREEN(관통).** focused 자손(BasicTextField)이 있는 상태에서
 * `SemanticsNodeInteraction.performKeyPress`(자손 노드에 호출)가 조상 `Box.onPreviewKeyEvent`
 * 람다를 실제로 발화시킨다 — Stage 7 의 C-8(키 하이재킹 실노드 재현)이 이 매체로 성립 가능함을
 * 확인한다(R8 ③ 폴백 불요).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class FocusCoexistencePreProbeTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    // ================================================================================
    // PP-1
    // ================================================================================

    @Test
    fun pp1_outlinedTextField_supportsFocusAssertions() {
        composeRule.setContent {
            OutlinedTextField(
                value = "",
                onValueChange = {},
                modifier = Modifier.testTag("pp1_field")
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("pp1_field").assertIsNotFocused()

        composeRule.onNodeWithTag("pp1_field").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("pp1_field").assertIsFocused()
    }

    // ================================================================================
    // PP-2 — 무조건 재요청(조건화 이전 형상)의 리터럴 미러. production 심볼을 쓰지 않는다 —
    //   pre-probe 는 추출(§3 Stage 5 ②) 이전 시점의 재현성 확정이 목적이다.
    // ================================================================================

    @Test
    fun pp2_competingEditableFocusable_isReclaimedByUnconditionalReRequest() {
        lateinit var victimRequester: FocusRequester
        composeRule.setContent {
            val imeRequester = remember { FocusRequester() }
            val victim = remember { FocusRequester() }
            victimRequester = victim
            var imeHasFocus by remember { mutableStateOf(false) }

            LaunchedEffect(Unit) { imeRequester.requestFocus() }
            // 무조건 재요청 — 조건화 이전 형상의 리터럴 미러(production 심볼 미사용).
            LaunchedEffect(imeHasFocus) {
                if (!imeHasFocus) imeRequester.requestFocus()
            }

            Box(modifier = Modifier.fillMaxSize().onPreviewKeyEvent { false }) {
                OutlinedTextField(
                    value = "",
                    onValueChange = {},
                    modifier = Modifier.focusRequester(victim).testTag("pp2_victim")
                )
                BasicTextField(
                    value = TextFieldValue(""),
                    onValueChange = {},
                    modifier = Modifier
                        .width(1.dp)
                        .alpha(0f)
                        .focusRequester(imeRequester)
                        .onFocusChanged { imeHasFocus = it.isFocused }
                        .testTag("pp2_ime")
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle { victimRequester.requestFocus() }
        composeRule.waitForIdle()

        // 탈취 재현 — victim 이 focus 를 유지하지 못하고 IME 필드가 되빼앗는다.
        composeRule.onNodeWithTag("pp2_ime").assertIsFocused()
        composeRule.onNodeWithTag("pp2_victim").assertIsNotFocused()
    }

    // ================================================================================
    // PP-3
    // ================================================================================

    @Test
    fun pp3_pageSizeDropdownAnchor_isFocusableOnClick() {
        composeRule.setContent {
            DocunoteTheme {
                LayoutTab(
                    currentPageSettings = PageSettings(),
                    onPageSettingsChanged = {},
                    onMarginPresetSelected = {},
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR)
            .performScrollTo()
            .assertIsNotFocused()

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).assertIsFocused()
    }

    // ================================================================================
    // PP-5
    // ================================================================================

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun pp5_performKeyPress_traversesAncestorPreviewKeyEvent() {
        var previewSeen = false
        var ancestorBoundsKnown = false
        composeRule.setContent {
            val requester = remember { FocusRequester() }
            LaunchedEffect(Unit) { requester.requestFocus() }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { ancestorBoundsKnown = true }
                    .onPreviewKeyEvent {
                        previewSeen = true
                        false
                    }
            ) {
                BasicTextField(
                    value = TextFieldValue(""),
                    onValueChange = {},
                    modifier = Modifier
                        .width(1.dp)
                        .alpha(0f)
                        .focusRequester(requester)
                        .testTag("pp5_field")
                )
            }
        }
        composeRule.waitForIdle()
        assertThat(ancestorBoundsKnown).isTrue()
        composeRule.onNodeWithTag("pp5_field").assertIsFocused()

        val nativeKeyDown = NativeKeyEvent(NativeKeyEvent.ACTION_DOWN, NativeKeyEvent.KEYCODE_A)
        composeRule.onNodeWithTag("pp5_field").performKeyPress(KeyEvent(nativeKeyDown))
        composeRule.waitForIdle()

        assertThat(previewSeen).isTrue()
    }
}
