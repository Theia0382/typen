package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * IME 세션 활성 축(editor Spec §18.8) **결선 좌표** 소스 드리프트 게이트 —
 * 세션 상태([ImeSessionController.active])가 실제로 `readOnly`·`EditorCanvas`·`onTapDispatched` 에, 전이 규칙이
 * [ImeSessionController] 메서드에, 비텍스트 트리거 관측이 [ImeSessionEffects] 에 결선되는지를 pin 한다. 전이 규칙의 값은
 * [ImeSessionControllerTest] 가 실행으로 잰다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * 세션 state 자체와 그 값에 따른 렌더/키 처분은 실호스팅 가드([ImeSessionEntryGuardTest] 등)가
 * 값으로 봉인하지만, `EditorScreen` 안에서 `readOnly` 가 실제로 `imeSessionActive` 를 참조하는지,
 * `EditorCanvas(` 호출이 그 값을 실제로 넘기는지는 리터럴/상수로 퇴화해도 가드 자신이 구성한
 * 값(하네스가 직접 tap 을 주입해 관측)과 달라지지 않는 결선 이음매다 — 선례
 * [EditorImeFieldContractSourceGateTest]·[EditorFocusWiringSourceGateTest] 와 같은 공백을 같은
 * 방식으로 메운다.
 *
 * # 오라클 성격
 *
 * "결선이 SSoT 심볼을 인자로 넘기는가" 만 재고 값·동작은 재지 않는다(그건 실호스팅 오라클
 * 소관). denylist 가 아니라 **구조적 형태 매칭**이므로, 결선을 리터럴·상수·별도 사본으로 바꾸는
 * 변경은 표현을 어떻게 고르든 매칭 실패로 드러난다.
 */
class ImeSessionWiringSourceGateTest {

    private val editorScreenSource: String by lazy { File(EDITOR_SCREEN_SOURCE_PATH).readText() }
    private val imeSessionSource: String by lazy { File(IME_SESSION_SOURCE_PATH).readText() }

    /** (a) invisible BasicTextField 블록의 readOnly 가 세션 state 의 부정에 결선된다(ADR-0105). */
    @Test
    fun basicTextFieldReadOnlyIsWiredToTheSessionState() {
        val block = extractBasicTextFieldBlock()

        assertWithMessage(
            "EditorScreen 소스의 IME 통로 BasicTextField( 블록에서 readOnly = !imeSessionActive" +
                " 결선을 찾지 못했다 — 세션 토글이 readOnly 를 켜고 끈다는 물리(ADR-0105)가 끊겼다." +
                " 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""readOnly\s*=\s*!imeSessionActive""")
    }

    /** (b) EditorCanvas( 호출이 세션 state 와 페이지 밖 tap 통지 콜백을 실제로 넘긴다. */
    @Test
    fun editorCanvasCallIsWiredToTheSessionStateAndTapOutsideCallback() {
        val block = extractBalancedBlock(anchor = "EditorCanvas(", openLength = "EditorCanvas".length)

        assertWithMessage(
            "EditorScreen 소스의 EditorCanvas( 호출 블록에서 imeSessionActive = imeSessionActive" +
                " 결선을 찾지 못했다 — 하향 세션 state 결선이 리터럴/상수로 퇴화했다. 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""imeSessionActive\s*=\s*imeSessionActive,""")

        assertWithMessage(
            "EditorScreen 소스의 EditorCanvas( 호출 블록에서 input = canvasInput 결선을 찾지 못했다 — 입력 콜백 묶음이" +
                " 다른 값으로 바뀌었다. 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""input\s*=\s*canvasInput,""")
        val inputBlock = extractBalancedBlock(anchor = "CanvasInputCallbacks(", openLength = "CanvasInputCallbacks".length)
        assertWithMessage(
            "EditorScreen 소스의 입력 콜백 묶음 CanvasInputCallbacks( 에서 onTapOutsidePage 가 세션 비활성화" +
                "(imeSession.deactivate(ImeSessionTrigger.TAP_OUTSIDE_PAGE))로 결선돼 있지 않다 — 페이지 밖 tap 상향 통지가" +
                " 제거됐다. 실제 블록=$inputBlock"
        )
            .that(inputBlock)
            .containsMatch("""onTapOutsidePage\s*=\s*\{\s*imeSession\.deactivate\(ImeSessionTrigger\.TAP_OUTSIDE_PAGE\)\s*\}""")
    }

    /** (c) onTapDispatched 콜백 본문 첫 문장이 세션을 활성화한다(tap 경로 0단계 — 순서 보존). */
    @Test
    fun onTapDispatchedActivatesSessionAsItsFirstStatement() {
        assertWithMessage(
            "EditorScreen 소스에서 onTapDispatched = { 블록의 첫 문장이" +
                " imeSession.activate(ImeSessionTrigger.TAP) 가 아니다 — tap 경로가 세션을 먼저" +
                " 활성화하지 않으면 이어지는 show · buffer reset 이 비활성 세션 위에서 수행되고," +
                " 세션 활성 전이 결선(effect)의 focus 요청도 이 전이에서 비롯되므로 순서가" +
                " 무너진다"
        )
            .that(editorScreenSource)
            .containsMatch(ON_TAP_ACTIVATE_REGEX)
    }

    /**
     * G-②-① `onTapDispatched` 콜백 블록 안에 `imeFocusRequester.requestFocus()` 가 없다 —
     * focus 요청이 tap 경로에서 세션 활성 전이 effect 로 옮겨졌음을 pin 한다(항상 지연).
     */
    @Test
    fun onTapDispatchedBlockNoLongerRequestsFocusDirectly() {
        val block = extractOnTapDispatchedBlock()

        assertWithMessage(
            "EditorScreen 소스의 onTapDispatched = { … } 블록 안에" +
                " imeFocusRequester.requestFocus() 가 남아 있다 — focus 요청이 세션 활성 전이" +
                " effect(ImeSessionEffects 의 LaunchedEffect(sessionActive))로 옮겨지지 않았다. 실제 블록=$block"
        )
            .that(block)
            .doesNotContainMatch("""imeFocusRequester\.requestFocus\(\)""")
    }

    /**
     * G-②-② 세션 활성 전이 effect(`ImeSessionEffects` 의 `LaunchedEffect(sessionActive)`)가 양성 가드
     * `if (sessionActive)` 아래에서 `imeFocusRequester.requestFocus()` 를 결선하고, 화면이 그 키에 세션 활성 값을
     * 넘긴다(tap · long-press 공통 키). 가드가 반전되거나 빠진 형상은 매치하지 않는다.
     */
    @Test
    fun sessionActiveTransitionEffectRequestsImeFocus() {
        assertWithMessage(
            "EditorImeSession 소스에서 LaunchedEffect(sessionActive) { if (sessionActive) … " +
                " imeFocusRequester.requestFocus() } 결선을 찾지 못했다 — 세션 활성 전이가 IME" +
                " 기본 focus 소유자의 focus 요청을 지연 결선하지 않는다"
        )
            .that(imeSessionSource)
            .containsMatch(SESSION_ACTIVE_EFFECT_FOCUS_REQUEST_REGEX)

        assertWithMessage(
            "EditorScreen 소스의 ImeSessionEffects( 호출에서 sessionActive = imeSessionActive 결선을 찾지 못했다 —" +
                " focus 요청 효과의 키가 세션 활성 값이 아니다"
        )
            .that(extractBalancedBlock(anchor = "ImeSessionEffects(", openLength = "ImeSessionEffects".length))
            .containsMatch("""sessionActive\s*=\s*imeSessionActive,""")
    }

    /**
     * (d) 세션 비활성화(`ImeSessionController.deactivate`) 본문이 composing 강제 commit → 선택 접기 → state write
     * 순서를 지키고(editor Spec §18.8 — 비활성 ∧ claim 0 ⇒ collapsed 불변식), 화면이 두 부수 동작을 IME 조정자 ·
     * 편집 ViewModel 에 결선한다.
     */
    @Test
    fun deactivateImeSessionFinalizesComposingThenCollapsesSelectionBeforeStateWrite() {
        val block = extractFunctionBlock(imeSessionSource, "fun deactivate(")

        assertWithMessage(
            "EditorImeSession 소스의 deactivate 본문이 finalizeComposing() → collapseSelection() → active = false" +
                " 순서를 지키지 않는다 — editor Spec §18.8 위반. 실제 블록=$block"
        )
            .that(block)
            .containsMatch(DEACTIVATE_ORDER_REGEX)

        assertWithMessage(
            "EditorScreen 소스의 ImeSessionController( 생성에서 finalizeComposing = imeCoordinator::finalizeComposingIfActive ·" +
                " collapseSelection = editorViewModel::collapseSelectionIfActive 결선을 찾지 못했다"
        )
            .that(extractBalancedBlock(anchor = "ImeSessionController(", openLength = "ImeSessionController".length))
            .containsMatch(CONTROLLER_WIRING_REGEX)
    }

    /**
     * G-④-① 비활성화가 `EDITABLE_FIELD_CLAIM` 트리거에서는 선택을 접지 않는다
     * (editor Spec §18.8 "claim 획득은 선택을 접지 않는다") — 본문에 트리거 조건부 선택 접기가 있어야 한다.
     */
    @Test
    fun deactivateImeSessionSkipsCollapseForEditableFieldClaimTrigger() {
        val block = extractFunctionBlock(imeSessionSource, "fun deactivate(")

        assertWithMessage(
            "EditorImeSession 소스의 deactivate 본문에서" +
                " if (trigger != ImeSessionTrigger.EDITABLE_FIELD_CLAIM) collapseSelection()" +
                " 결선을 찾지 못했다 — 편집형 claim 획득이 선택을 접지 않는 결선이 없다." +
                " 실제 블록=$block"
        )
            .that(block)
            .containsMatch(DEACTIVATE_HELPER_CLAIM_GUARD_REGEX)
    }

    /**
     * G-④-② 편집형 claim 해제(claims 0 ∧ 세션 비활성 — 레벨 형 술어) 관측 분기가 선택 접기로 이어지고, 관측 효과가
     * 화면이 넘긴 카운터 값을 키로 그 메서드를 부른다(claim 을 벗어난 선택을 접는 유일한 결선).
     */
    @Test
    fun editableFieldClaimReleaseObserverCollapsesSelectionWhenSessionInactive() {
        val block = extractFunctionBlock(imeSessionSource, "fun onEditableFocusClaims(")

        assertWithMessage(
            "EditorImeSession 소스의 onEditableFocusClaims 본문에서 claims == 0 && !active 해제 분기의 collapseSelection()" +
                " 결선을 찾지 못했다 — claim 해제 뒤 선택을 접는 관측 분기가 없다. 실제 블록=$block"
        )
            .that(block)
            .containsMatch(CLAIM_RELEASE_COLLAPSE_REGEX)

        assertWithMessage(
            "EditorImeSession 소스에서 LaunchedEffect(editableFocusClaims) { controller.onEditableFocusClaims(editableFocusClaims) }" +
                " 결선을 찾지 못했다 — 양보 카운터 관측 효과가 없다"
        )
            .that(imeSessionSource)
            .containsMatch(CLAIM_OBSERVER_EFFECT_REGEX)

        assertWithMessage(
            "EditorScreen 소스의 ImeSessionEffects( 호출에서 editableFocusClaims = editableFocusClaimState.claims 결선을 찾지 못했다"
        )
            .that(extractBalancedBlock(anchor = "ImeSessionEffects(", openLength = "ImeSessionEffects".length))
            .containsMatch("""editableFocusClaims\s*=\s*editableFocusClaimState\.claims,""")
    }

    /**
     * (e) 소프트 키보드 하강 시작 에지 관측자가 `snapshotFlow` 로 `imeAnimationTarget` 을 읽어 그 값과 수집 시점의 양보
     * 카운터를 `onImeVisibility` 에 넘기고, 그 본문이 하강 조건(`!visible && active`)에서 비활성화 인자를
     * `keyboardDismissEdgePreservesSelection(editableFocusClaims)` 규칙으로 `EDITABLE_FIELD_CLAIM`(claim 보유 — 선택
     * 보존) / `KEYBOARD_DISMISSED`(claim 없음 — 선택 접힘) 중 고름을 pin 한다(editor Spec §18.8).
     */
    @Test
    fun keyboardDismissEdgeObserverChoosesDeactivationTriggerViaKeyboardDismissEdgePreservesSelectionRule() {
        assertWithMessage(
            "EditorImeSession 소스에서 snapshotFlow { … imeAnimationTarget … } 뒤 이어지는" +
                " controller.onImeVisibility(visible, editableFocusClaimState.claims) 결선을 찾지 못했다 — 소프트 키보드 하강" +
                " 시작 에지 관측자가 제거됐다"
        )
            .that(imeSessionSource)
            .containsMatch(KEYBOARD_DISMISS_OBSERVER_REGEX)

        assertWithMessage(
            "EditorImeSession 소스의 onImeVisibility 본문에서 deactivate(keyboardDismissEdgePreservesSelection(...) 로 고른" +
                " EDITABLE_FIELD_CLAIM/KEYBOARD_DISMISSED 결선을 찾지 못했다 — 트리거가 고정 리터럴로 퇴화했다"
        )
            .that(extractFunctionBlock(imeSessionSource, "fun onImeVisibility("))
            .containsMatch(KEYBOARD_DISMISS_EDGE_REGEX)
    }

    /**
     * (f) 편집형 claim 획득 관측이 claim 획득 시 `deactivate(ImeSessionTrigger.EDITABLE_FIELD_CLAIM)` 로 이어짐을 pin 한다
     * (editor Spec §18.8 Active→Inactive 표).
     */
    @Test
    fun editableFieldClaimObserverReadsClaimsAndDeactivatesWithEditableFieldClaimTrigger() {
        assertWithMessage(
            "EditorImeSession 소스의 onEditableFocusClaims 본문에서 claims > 0 && active 일 때" +
                " deactivate(ImeSessionTrigger.EDITABLE_FIELD_CLAIM) 결선을 찾지 못했다 —" +
                " 편집형 claim 획득 관측이 제거됐거나 트리거 라벨이 바뀌었다"
        )
            .that(extractFunctionBlock(imeSessionSource, "fun onEditableFocusClaims("))
            .containsMatch(EDITABLE_FIELD_CLAIM_REGEX)
    }

    /**
     * (g) ON_PAUSE 관측자가 `Lifecycle.Event.ON_PAUSE` 를 읽어 `controller.onAppPause()` 로 이어지고, 그 본문이
     * `deactivate(ImeSessionTrigger.APP_PAUSE)` 임을 pin 한다(editor Spec §18.8 Active→Inactive 표).
     */
    @Test
    fun appPauseObserverReadsOnPauseEventAndDeactivatesWithAppPauseTrigger() {
        assertWithMessage(
            "EditorImeSession 소스에서 Lifecycle.Event.ON_PAUSE 뒤 controller.onAppPause() 결선을 찾지 못했다 —" +
                " 앱 이탈 관측자가 제거됐거나 채널이 바뀌었다"
        )
            .that(imeSessionSource)
            .containsMatch(APP_PAUSE_OBSERVER_REGEX)

        assertWithMessage(
            "EditorImeSession 소스의 onAppPause 본문에서 deactivate(ImeSessionTrigger.APP_PAUSE) 결선을 찾지 못했다"
        )
            .that(extractFunctionBlock(imeSessionSource, "fun onAppPause("))
            .containsMatch("""deactivate\(ImeSessionTrigger\.APP_PAUSE\)""")
    }

    /**
     * (h) 정규식 양성/음성 자기 대조 — 위 판정식들이 실제로 매치 능력을 보유함을 리터럴로
     * 직접 확인한다([GesturePurityGateTest] 의 자기 대조 형태와 동형).
     */
    @Test
    fun wiringRegexesMatchPositiveLiteralsAndRejectNegativeOnes() {
        assertThat(Regex("""readOnly\s*=\s*!imeSessionActive""").containsMatchIn("readOnly = !imeSessionActive,"))
            .isTrue()
        assertThat(Regex("""readOnly\s*=\s*!imeSessionActive""").containsMatchIn("readOnly = true,")).isFalse()

        assertThat(Regex("""imeSessionActive\s*=\s*imeSessionActive,""").containsMatchIn("imeSessionActive = imeSessionActive,"))
            .isTrue()
        assertThat(Regex("""imeSessionActive\s*=\s*imeSessionActive,""").containsMatchIn("imeSessionActive = true,"))
            .isFalse()

        val tapRegex = Regex(ON_TAP_ACTIVATE_REGEX)
        assertThat(tapRegex.containsMatchIn("onTapDispatched = {\n    imeSession.activate(ImeSessionTrigger.TAP)\n")).isTrue()
        assertThat(tapRegex.containsMatchIn("onTapDispatched = {\n    imeFocusRequester.requestFocus()\n")).isFalse()

        val orderRegex = Regex(DEACTIVATE_ORDER_REGEX)
        assertThat(
            orderRegex.containsMatchIn(
                "finalizeComposing()\nif (trigger != ImeSessionTrigger.EDITABLE_FIELD_CLAIM) collapseSelection()\n" +
                    "if (active) {\nactive = false"
            )
        ).isTrue()
        assertThat(
            orderRegex.containsMatchIn(
                "collapseSelection()\nfinalizeComposing()\nif (active) {\nactive = false"
            )
        ).isFalse()
        assertThat(
            orderRegex.containsMatchIn(
                "finalizeComposing()\nif (active) {\nactive = false\n}\ncollapseSelection()"
            )
        ).isFalse()

        val controllerWiringRegex = Regex(CONTROLLER_WIRING_REGEX)
        assertThat(
            controllerWiringRegex.containsMatchIn(
                "finalizeComposing = imeCoordinator::finalizeComposingIfActive,\n" +
                    "collapseSelection = editorViewModel::collapseSelectionIfActive,"
            )
        ).isTrue()
        assertThat(
            controllerWiringRegex.containsMatchIn(
                "finalizeComposing = {},\ncollapseSelection = editorViewModel::collapseSelectionIfActive,"
            )
        ).isFalse()

        val keyboardDismissObserverRegex = Regex(KEYBOARD_DISMISS_OBSERVER_REGEX)
        assertThat(
            keyboardDismissObserverRegex.containsMatchIn(
                "snapshotFlow { imeAnimationTargetInsets.getBottom(density) > 0 }\n" +
                    ".distinctUntilChanged()\n" +
                    ".collect { visible -> controller.onImeVisibility(visible, editableFocusClaimState.claims) }"
            )
        ).isTrue()
        assertThat(
            keyboardDismissObserverRegex.containsMatchIn(
                "snapshotFlow { imeAnimationTargetInsets.getBottom(density) > 0 }\n" +
                    ".collect { visible -> controller.onImeVisibility(visible, 0) }"
            )
        ).isFalse()

        val keyboardDismissEdgeRegex = Regex(KEYBOARD_DISMISS_EDGE_REGEX)
        assertThat(
            keyboardDismissEdgeRegex.containsMatchIn(
                "if (!visible && active) {\n" +
                    "deactivate(\n" +
                    "if (keyboardDismissEdgePreservesSelection(editableFocusClaims)) {\n" +
                    "ImeSessionTrigger.EDITABLE_FIELD_CLAIM\n" +
                    "} else {\n" +
                    "ImeSessionTrigger.KEYBOARD_DISMISSED\n" +
                    "}\n)\n}"
            )
        ).isTrue()
        assertThat(
            keyboardDismissEdgeRegex.containsMatchIn(
                "if (!visible && active) {\n" +
                    "deactivate(ImeSessionTrigger.KEYBOARD_DISMISSED)\n" +
                    "}"
            )
        ).isFalse()
        assertThat(
            keyboardDismissEdgeRegex.containsMatchIn(
                "if (!visible && active) {\n" +
                    "deactivate(\n" +
                    "if (keyboardDismissEdgePreservesSelection(editableFocusClaims)) {\n" +
                    "ImeSessionTrigger.EDITABLE_FIELD_CLAIM\n" +
                    "} else {\n" +
                    "ImeSessionTrigger.APP_PAUSE\n" +
                    "}\n)\n}"
            )
        ).isFalse()
        assertThat(
            keyboardDismissEdgeRegex.containsMatchIn(
                "if (!visible) {\n" +
                    "deactivate(\n" +
                    "if (keyboardDismissEdgePreservesSelection(editableFocusClaims)) {\n" +
                    "ImeSessionTrigger.EDITABLE_FIELD_CLAIM\n" +
                    "} else {\n" +
                    "ImeSessionTrigger.KEYBOARD_DISMISSED\n" +
                    "}\n)\n}"
            )
        ).isFalse()

        val editableFieldClaimRegex = Regex(EDITABLE_FIELD_CLAIM_REGEX)
        assertThat(
            editableFieldClaimRegex.containsMatchIn(
                "if (claims > 0 && active) {\n" +
                    "deactivate(ImeSessionTrigger.EDITABLE_FIELD_CLAIM)\n" +
                    "}"
            )
        ).isTrue()
        assertThat(
            editableFieldClaimRegex.containsMatchIn(
                "if (claims > 0 && active) {\n" +
                    "deactivate(ImeSessionTrigger.APP_PAUSE)\n" +
                    "}"
            )
        ).isFalse()

        val appPauseObserverRegex = Regex(APP_PAUSE_OBSERVER_REGEX)
        assertThat(
            appPauseObserverRegex.containsMatchIn(
                "if (event == Lifecycle.Event.ON_PAUSE) controller.onAppPause()"
            )
        ).isTrue()
        assertThat(
            appPauseObserverRegex.containsMatchIn(
                "if (event == Lifecycle.Event.ON_RESUME) controller.onAppPause()"
            )
        ).isFalse()

        val sessionEffectFocusRequestRegex = Regex(SESSION_ACTIVE_EFFECT_FOCUS_REQUEST_REGEX)
        assertThat(
            sessionEffectFocusRequestRegex.containsMatchIn(
                "LaunchedEffect(sessionActive) {\n" +
                    "if (sessionActive) {\n" +
                    "imeFocusRequester.requestFocus()\n" +
                    "}\n}"
            )
        ).isTrue()
        assertThat(
            sessionEffectFocusRequestRegex.containsMatchIn(
                "LaunchedEffect(Unit) {\n" +
                    "imeFocusRequester.requestFocus()\n" +
                    "}"
            )
        ).isFalse()
        assertThat(
            sessionEffectFocusRequestRegex.containsMatchIn(
                "LaunchedEffect(sessionActive) {\n" +
                    "if (!sessionActive) {\n" +
                    "imeFocusRequester.requestFocus()\n" +
                    "}\n}"
            )
        ).isFalse()
        assertThat(
            sessionEffectFocusRequestRegex.containsMatchIn(
                "LaunchedEffect(sessionActive) {\n" +
                    "imeFocusRequester.requestFocus()\n" +
                    "}"
            )
        ).isFalse()

        val onTapDispatchedBlockRegex = Regex(ON_TAP_DISPATCHED_BLOCK_REGEX)
        val positiveTapBlockLiteral =
            "onTapDispatched = {\n" +
                "                        imeSession.activate(ImeSessionTrigger.TAP)\n" +
                "                        keyboardController?.show()\n" +
                "                    }"
        val positiveMatch = onTapDispatchedBlockRegex.find(positiveTapBlockLiteral)
        assertThat(positiveMatch).isNotNull()
        assertThat(positiveMatch!!.value.contains("imeFocusRequester.requestFocus()")).isFalse()

        val negativeTapBlockLiteral =
            "onTapDispatched = {\n" +
                "                        imeSession.activate(ImeSessionTrigger.TAP)\n" +
                "                        imeFocusRequester.requestFocus()\n" +
                "                    }"
        val negativeMatch = onTapDispatchedBlockRegex.find(negativeTapBlockLiteral)
        assertThat(negativeMatch).isNotNull()
        assertThat(negativeMatch!!.value.contains("imeFocusRequester.requestFocus()")).isTrue()

        val deactivateHelperClaimGuardRegex = Regex(DEACTIVATE_HELPER_CLAIM_GUARD_REGEX)
        assertThat(
            deactivateHelperClaimGuardRegex.containsMatchIn(
                "if (trigger != ImeSessionTrigger.EDITABLE_FIELD_CLAIM) collapseSelection()"
            )
        ).isTrue()
        assertThat(deactivateHelperClaimGuardRegex.containsMatchIn("collapseSelection()")).isFalse()

        val claimReleaseCollapseRegex = Regex(CLAIM_RELEASE_COLLAPSE_REGEX)
        assertThat(
            claimReleaseCollapseRegex.containsMatchIn(
                "} else if (claims == 0 && !active) {\n" +
                    "collapseSelection()\n" +
                    "}"
            )
        ).isTrue()
        assertThat(
            claimReleaseCollapseRegex.containsMatchIn(
                "} else if (claims == 0) {\n" +
                    "collapseSelection()\n" +
                    "}"
            )
        ).isFalse()

        val claimObserverEffectRegex = Regex(CLAIM_OBSERVER_EFFECT_REGEX)
        assertThat(
            claimObserverEffectRegex.containsMatchIn(
                "LaunchedEffect(editableFocusClaims) {\n    controller.onEditableFocusClaims(editableFocusClaims)\n}"
            )
        ).isTrue()
        assertThat(
            claimObserverEffectRegex.containsMatchIn(
                "LaunchedEffect(Unit) {\n    controller.onEditableFocusClaims(editableFocusClaims)\n}"
            )
        ).isFalse()
    }

    /**
     * `value = imeCoordinator.bufferValue` 앵커에서 거슬러 올라간 `BasicTextField(` 의 여는
     * 괄호부터 괄호 깊이가 0 으로 돌아오는 지점까지를 잘라낸다([EditorImeFieldContractSourceGateTest]
     * 의 동형 추출과 같은 이유 — 고정 길이 창 누수 회피).
     */
    private fun extractBasicTextFieldBlock(): String {
        val anchorIndex = editorScreenSource.indexOf("value = imeCoordinator.bufferValue")
        assertWithMessage(
            "EditorScreen 소스에서 value = imeCoordinator.bufferValue 앵커를 찾지 못했다"
        ).that(anchorIndex).isAtLeast(0)
        val fieldStart = editorScreenSource.lastIndexOf("BasicTextField(", anchorIndex)
        assertWithMessage(
            "EditorScreen 소스에서 앵커보다 앞선 BasicTextField( 호출을 찾지 못했다"
        ).that(fieldStart).isAtLeast(0)
        return extractBalancedBlockFrom(fieldStart, "BasicTextField".length)
    }

    /** [anchor] 문자열의 첫 출현부터 괄호 깊이 계수로 블록을 잘라낸다. */
    private fun extractBalancedBlock(anchor: String, openLength: Int): String {
        val start = editorScreenSource.indexOf(anchor)
        assertWithMessage("EditorScreen 소스에서 $anchor 호출을 찾지 못했다").that(start).isAtLeast(0)
        return extractBalancedBlockFrom(start, openLength)
    }

    private fun extractBalancedBlockFrom(start: Int, openLength: Int): String {
        var depth = 0
        var index = start + openLength
        var blockEnd = -1
        while (index < editorScreenSource.length) {
            when (editorScreenSource[index]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) blockEnd = index
                }
            }
            if (blockEnd >= 0) break
            index++
        }
        assertWithMessage(
            "EditorScreen 소스에서 괄호 깊이가 0 으로 돌아오는 지점을 찾지 못했다(불균형 또는" +
                " 파일 끝까지 닫히지 않음) — start=$start"
        ).that(blockEnd).isAtLeast(0)
        return editorScreenSource.substring(start, blockEnd + 1)
    }

    /**
     * [source] 에서 [declaration](예: `fun deactivate(`)의 함수 본문을 여는 중괄호부터 짝이 맞는 닫는 중괄호까지 깊이
     * 계수로 잘라낸다.
     */
    private fun extractFunctionBlock(source: String, declaration: String): String {
        val declIndex = source.indexOf(declaration)
        assertWithMessage(
            "소스에서 $declaration 선언을 찾지 못했다 — 세션 전이 메서드가 제거됐거나 형태가 이탈했다"
        ).that(declIndex).isAtLeast(0)
        val braceStart = source.indexOf('{', declIndex)
        assertWithMessage("소스에서 $declaration 본문의 여는 중괄호를 찾지 못했다").that(braceStart).isAtLeast(0)

        var depth = 0
        var index = braceStart
        var blockEnd = -1
        while (index < source.length) {
            when (source[index]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) blockEnd = index
                }
            }
            if (blockEnd >= 0) break
            index++
        }
        assertWithMessage("소스에서 $declaration 본문의 닫는 중괄호를 찾지 못했다").that(blockEnd).isAtLeast(0)
        return source.substring(braceStart, blockEnd + 1)
    }

    /**
     * `onTapDispatched = {` 부터 들여쓰기 앵커(`\n` + 공백 20개 + `}`)까지를 잘라낸다 —
     * [ON_TAP_DISPATCHED_BLOCK_REGEX] 참조.
     */
    private fun extractOnTapDispatchedBlock(): String {
        val match = Regex(ON_TAP_DISPATCHED_BLOCK_REGEX).find(editorScreenSource)
        assertWithMessage(
            "EditorScreen 소스에서 onTapDispatched = { … } 블록(들여쓰기 앵커 20칸 닫는 중괄호까지)을" +
                " 찾지 못했다"
        ).that(match).isNotNull()
        return match!!.value
    }

    private companion object {
        private const val EDITOR_SCREEN_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt"
        private const val IME_SESSION_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt"

        /** (c) tap 콜백 첫 문장이 세션 활성화 — [onTapDispatchedActivatesSessionAsItsFirstStatement] 참조. */
        private const val ON_TAP_ACTIVATE_REGEX =
            """onTapDispatched\s*=\s*\{\s*\n\s*imeSession\.activate\(ImeSessionTrigger\.TAP\)"""

        /** (d) 비활성화 본문 순서 — 조합 확정 → 선택 접기 → 상태 쓰기. */
        private const val DEACTIVATE_ORDER_REGEX =
            """finalizeComposing\(\)[\s\S]{0,200}?collapseSelection\(\)[\s\S]{0,200}?active\s*=\s*false"""

        /** (d) 화면의 controller 부수 동작 결선. */
        private const val CONTROLLER_WIRING_REGEX =
            """finalizeComposing\s*=\s*imeCoordinator::finalizeComposingIfActive,\s*collapseSelection\s*=\s*editorViewModel::collapseSelectionIfActive,"""

        /** (e) 하강 시작 에지 관측 효과 — snapshotFlow 의 imeAnimationTarget 을 수집 시점 양보 카운터와 함께 넘긴다. */
        private const val KEYBOARD_DISMISS_OBSERVER_REGEX =
            """snapshotFlow \{[\s\S]{0,120}?imeAnimationTarget[\s\S]{0,250}?controller\.onImeVisibility\(visible,\s*editableFocusClaimState\.claims\)"""

        /**
         * (e) 하강 판정 본문 — 조건(`!visible && active`)을 지나 `deactivate(` 가 `keyboardDismissEdgePreservesSelection(…)`
         * 규칙으로 `EDITABLE_FIELD_CLAIM`/`KEYBOARD_DISMISSED` 를 고르는 형태까지 pin 한다.
         */
        private const val KEYBOARD_DISMISS_EDGE_REGEX =
            """if\s*\(\s*!visible\s*&&\s*active\s*\)[\s\S]{0,200}?deactivate\([\s\S]{0,150}?keyboardDismissEdgePreservesSelection\(editableFocusClaims\)[\s\S]{0,250}?ImeSessionTrigger\.EDITABLE_FIELD_CLAIM[\s\S]{0,250}?ImeSessionTrigger\.KEYBOARD_DISMISSED"""

        /** (f) 편집형 claim 획득 관측 — [editableFieldClaimObserverReadsClaimsAndDeactivatesWithEditableFieldClaimTrigger] 참조. */
        private const val EDITABLE_FIELD_CLAIM_REGEX =
            """claims\s*>\s*0\s*&&\s*active\)\s*\{\s*deactivate\(ImeSessionTrigger\.EDITABLE_FIELD_CLAIM\)"""

        /** (g) 앱 이탈(ON_PAUSE) 관측 효과 — [appPauseObserverReadsOnPauseEventAndDeactivatesWithAppPauseTrigger] 참조. */
        private const val APP_PAUSE_OBSERVER_REGEX =
            """Lifecycle\.Event\.ON_PAUSE[\s\S]{0,100}?controller\.onAppPause\(\)"""

        /** G-②-① `onTapDispatched` 블록 추출 앵커 — [extractOnTapDispatchedBlock] 참조. */
        private const val ON_TAP_DISPATCHED_BLOCK_REGEX =
            """onTapDispatched\s*=\s*\{[\s\S]*?\n {20}\}"""

        /**
         * G-②-② 세션 활성 전이 effect 의 focus 요청 결선 — [sessionActiveTransitionEffectRequestsImeFocus]
         * 참조. 양성 가드 `if (sessionActive)` 까지 pin 한다 — 가드가 반전(`if (!sessionActive)`)
         * 되거나 빠지면 매치하지 않는다.
         */
        private const val SESSION_ACTIVE_EFFECT_FOCUS_REQUEST_REGEX =
            """LaunchedEffect\(sessionActive\)\s*\{\s*if\s*\(sessionActive\)\s*\{?[\s\S]{0,120}?imeFocusRequester\.requestFocus\(\)"""

        /** G-④-① 비활성화의 claim 트리거 조건부 선택 접기 — [deactivateImeSessionSkipsCollapseForEditableFieldClaimTrigger] 참조. */
        private const val DEACTIVATE_HELPER_CLAIM_GUARD_REGEX =
            """if\s*\(trigger\s*!=\s*ImeSessionTrigger\.EDITABLE_FIELD_CLAIM\)\s*collapseSelection\(\)"""

        /** G-④-② claim 해제 관측 분기의 선택 접기 — [editableFieldClaimReleaseObserverCollapsesSelectionWhenSessionInactive] 참조. */
        private const val CLAIM_RELEASE_COLLAPSE_REGEX =
            """claims\s*==\s*0\s*&&\s*!active\)\s*\{\s*collapseSelection\(\)"""

        /**
         * G-④-② 양보 카운터 관측 효과 — 화면이 넘긴 값을 키로 controller 메서드를 부른다(반환값이 수식 패널 재개 여부라
         * `if (…)` 로 감쌀 수 있다).
         */
        private const val CLAIM_OBSERVER_EFFECT_REGEX =
            """LaunchedEffect\(editableFocusClaims\)\s*\{\s*(?:if\s*\(\s*)?controller\.onEditableFocusClaims\(editableFocusClaims\)"""
    }
}
