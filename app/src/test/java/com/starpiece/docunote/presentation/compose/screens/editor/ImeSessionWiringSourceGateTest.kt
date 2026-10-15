package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * IME 세션 활성 축(editor Spec §18.8) **결선 좌표** 소스 드리프트 게이트 —
 * `imeSessionActive` state 가 실제로 `readOnly`·`EditorCanvas`·`onTapDispatched`·전이 헬퍼에
 * 결선되는지를 pin 한다.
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
            "EditorScreen 소스의 EditorCanvas( 호출 블록에서 onTapOutsidePage = 결선을 찾지" +
                " 못했다 — 페이지 밖 tap 상향 통지가 제거됐다. 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""onTapOutsidePage\s*=""")
    }

    /** (c) onTapDispatched 콜백 본문 첫 문장이 세션을 활성화한다(tap 경로 0단계 — 순서 보존). */
    @Test
    fun onTapDispatchedActivatesSessionAsItsFirstStatement() {
        assertWithMessage(
            "EditorScreen 소스에서 onTapDispatched = { 블록의 첫 문장이" +
                " activateImeSession(ImeSessionTrigger.TAP) 가 아니다 — tap 경로가 세션을 먼저" +
                " 활성화하지 않으면 이어지는 show · buffer reset 이 비활성 세션 위에서 수행되고," +
                " 세션 활성 전이 결선(effect)의 focus 요청도 이 전이에서 비롯되므로 순서가" +
                " 무너진다"
        )
            .that(editorScreenSource)
            .containsMatch("""onTapDispatched\s*=\s*\{\s*\n\s*activateImeSession\(ImeSessionTrigger\.TAP\)""")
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
                " effect(LaunchedEffect(imeSessionActive))로 옮겨지지 않았다. 실제 블록=$block"
        )
            .that(block)
            .doesNotContainMatch("""imeFocusRequester\.requestFocus\(\)""")
    }

    /**
     * G-②-② 세션 활성 전이 effect(`LaunchedEffect(imeSessionActive)`)가 양성 가드
     * `if (imeSessionActive)` 아래에서 `imeFocusRequester.requestFocus()` 를 결선한다(tap ·
     * long-press 공통 키). 가드가 반전되거나 빠진 형상은 매치하지 않는다.
     */
    @Test
    fun sessionActiveTransitionEffectRequestsImeFocus() {
        assertWithMessage(
            "EditorScreen 소스에서 LaunchedEffect(imeSessionActive) { … " +
                " imeFocusRequester.requestFocus() } 결선을 찾지 못했다 — 세션 활성 전이가 IME" +
                " 기본 focus 소유자의 focus 요청을 지연 결선하지 않는다"
        )
            .that(editorScreenSource)
            .containsMatch(SESSION_ACTIVE_EFFECT_FOCUS_REQUEST_REGEX)
    }

    /**
     * (d) deactivateImeSession 헬퍼 본문이 composing 강제 commit → 선택 접기 → state write
     * 순서를 지킨다(editor Spec §18.8 — 비활성 ∧ claim 0 ⇒ collapsed 불변식).
     */
    @Test
    fun deactivateImeSessionFinalizesComposingThenCollapsesSelectionBeforeStateWrite() {
        val block = extractDeactivateImeSessionBlock()

        assertWithMessage(
            "EditorScreen 소스의 deactivateImeSession 람다 본문이 finalizeComposingIfActive() →" +
                " collapseSelectionIfActive() 순서를 지키지 않는다 — editor Spec §18.8 위반. 실제 블록=$block"
        )
            .that(block)
            .containsMatch(
                """finalizeComposingIfActive\(\)[\s\S]{0,300}?collapseSelectionIfActive\(\)"""
            )
    }

    /**
     * G-④-① `deactivateImeSession` 헬퍼가 `EDITABLE_FIELD_CLAIM` 트리거에서는 선택을 접지 않는다
     * (editor Spec §18.8 "claim 획득은 선택을 접지 않는다") — 헬퍼 본문에 트리거 조건부
     * `collapseSelectionIfActive()` 호출이 있어야 한다.
     */
    @Test
    fun deactivateImeSessionSkipsCollapseForEditableFieldClaimTrigger() {
        val block = extractDeactivateImeSessionBlock()

        assertWithMessage(
            "EditorScreen 소스의 deactivateImeSession 람다 본문에서" +
                " if (trigger != ImeSessionTrigger.EDITABLE_FIELD_CLAIM) collapseSelectionIfActive()" +
                " 결선을 찾지 못했다 — 편집형 claim 획득이 선택을 접지 않는 결선이 없다." +
                " 실제 블록=$block"
        )
            .that(block)
            .containsMatch(DEACTIVATE_HELPER_CLAIM_GUARD_REGEX)
    }

    /**
     * G-④-② 편집형 claim 해제(claims 1→0 ∧ 세션 비활성 — 레벨 형 술어 claims == 0 ∧
     * !imeSessionActive) 관측 분기가
     * `collapseSelectionIfActive()` 로 이어짐을 pin 한다(claim 을 벗어난 선택을
     * 접는 유일한 신규 결선).
     */
    @Test
    fun editableFieldClaimReleaseObserverCollapsesSelectionWhenSessionInactive() {
        assertWithMessage(
            "EditorScreen 소스에서 LaunchedEffect(editableFocusClaimState.claims) 블록 안" +
                " claims == 0 && !imeSessionActive 해제 분기의 collapseSelectionIfActive() 결선을" +
                " 찾지 못했다 — claim 해제 뒤 선택을 접는 관측 분기가 없다"
        )
            .that(editorScreenSource)
            .containsMatch(CLAIM_RELEASE_COLLAPSE_REGEX)
    }

    /**
     * (e) 소프트 키보드 하강 시작 에지 관측자가 `snapshotFlow` 로 `imeAnimationTarget` 을 읽고,
     * 하강 조건(`!visible && imeSessionActive`)에서 `deactivateImeSession(` 인자를
     * `keyboardDismissEdgePreservesSelection(editableFocusClaimState.claims)` 규칙으로
     * `ImeSessionTrigger.EDITABLE_FIELD_CLAIM`(claim 보유 — 선택 보존) /
     * `ImeSessionTrigger.KEYBOARD_DISMISSED`(claim 없음 — 선택 접힘) 중 고름을 pin 한다
     * (editor Spec §18.8) — 하강은 언제나 세션을 끝내되, 편집형 claim 이 걸린 동안이면 그
     * 트리거가 선택을 보존한다.
     */
    @Test
    fun keyboardDismissEdgeObserverChoosesDeactivationTriggerViaKeyboardDismissEdgePreservesSelectionRule() {
        assertWithMessage(
            "EditorScreen 소스에서 snapshotFlow { … imeAnimationTarget … } 뒤 이어지는" +
                " deactivateImeSession(keyboardDismissEdgePreservesSelection(...) 로 고른" +
                " EDITABLE_FIELD_CLAIM/KEYBOARD_DISMISSED 결선을 찾지 못했다 — 소프트 키보드 하강" +
                " 시작 에지 관측자가 제거됐거나 트리거가 다시 고정 리터럴로 퇴화했다"
        )
            .that(editorScreenSource)
            .containsMatch(KEYBOARD_DISMISS_EDGE_REGEX)
    }

    /**
     * (f) 편집형 claim 획득 관측자가 `editableFocusClaimState.claims` 를 읽고, claim 획득 시
     * `deactivateImeSession(ImeSessionTrigger.EDITABLE_FIELD_CLAIM)` 로 이어짐을 pin 한다
     * (editor Spec §18.8 Active→Inactive 표).
     */
    @Test
    fun editableFieldClaimObserverReadsClaimsAndDeactivatesWithEditableFieldClaimTrigger() {
        assertWithMessage(
            "EditorScreen 소스에서 LaunchedEffect(editableFocusClaimState.claims) 블록 안" +
                " deactivateImeSession(ImeSessionTrigger.EDITABLE_FIELD_CLAIM) 결선을 찾지 못했다 —" +
                " 편집형 claim 획득 관측자가 제거됐거나 채널/트리거 라벨이 바뀌었다"
        )
            .that(editorScreenSource)
            .containsMatch(EDITABLE_FIELD_CLAIM_REGEX)
    }

    /**
     * (g) ON_PAUSE 관측자가 `Lifecycle.Event.ON_PAUSE` 를 읽고
     * `deactivateImeSession(ImeSessionTrigger.APP_PAUSE)` 로 이어짐을 pin 한다(editor Spec §18.8 Active→Inactive 표).
     */
    @Test
    fun appPauseObserverReadsOnPauseEventAndDeactivatesWithAppPauseTrigger() {
        assertWithMessage(
            "EditorScreen 소스에서 Lifecycle.Event.ON_PAUSE 블록 안" +
                " deactivateImeSession(ImeSessionTrigger.APP_PAUSE) 결선을 찾지 못했다 —" +
                " 앱 이탈 관측자가 제거됐거나 채널/트리거 라벨이 바뀌었다"
        )
            .that(editorScreenSource)
            .containsMatch(APP_PAUSE_OBSERVER_REGEX)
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

        val tapRegex = Regex("""onTapDispatched\s*=\s*\{\s*\n\s*activateImeSession\(ImeSessionTrigger\.TAP\)""")
        assertThat(tapRegex.containsMatchIn("onTapDispatched = {\n    activateImeSession(ImeSessionTrigger.TAP)\n")).isTrue()
        assertThat(tapRegex.containsMatchIn("onTapDispatched = {\n    imeFocusRequester.requestFocus()\n")).isFalse()

        val orderRegex = Regex("""finalizeComposingIfActive\(\)[\s\S]{0,300}?collapseSelectionIfActive\(\)""")
        assertThat(
            orderRegex.containsMatchIn(
                "imeCoordinator.finalizeComposingIfActive()\neditorViewModel.collapseSelectionIfActive()"
            )
        ).isTrue()
        assertThat(
            orderRegex.containsMatchIn(
                "editorViewModel.collapseSelectionIfActive()\nimeCoordinator.finalizeComposingIfActive()"
            )
        ).isFalse()

        val keyboardDismissEdgeRegex = Regex(KEYBOARD_DISMISS_EDGE_REGEX)
        assertThat(
            keyboardDismissEdgeRegex.containsMatchIn(
                "snapshotFlow { imeAnimationTargetInsets.getBottom(density) > 0 }\n" +
                    ".collect { visible ->\n" +
                    "if (!visible && imeSessionActive) {\n" +
                    "deactivateImeSession(\n" +
                    "if (keyboardDismissEdgePreservesSelection(editableFocusClaimState.claims)) {\n" +
                    "ImeSessionTrigger.EDITABLE_FIELD_CLAIM\n" +
                    "} else {\n" +
                    "ImeSessionTrigger.KEYBOARD_DISMISSED\n" +
                    "}\n)\n}\n}"
            )
        ).isTrue()
        assertThat(
            keyboardDismissEdgeRegex.containsMatchIn(
                "snapshotFlow { imeAnimationTargetInsets.getBottom(density) > 0 }\n" +
                    ".collect { visible ->\n" +
                    "if (!visible && imeSessionActive) {\n" +
                    "deactivateImeSession(ImeSessionTrigger.KEYBOARD_DISMISSED)\n" +
                    "}\n}"
            )
        ).isFalse()
        assertThat(
            keyboardDismissEdgeRegex.containsMatchIn(
                "snapshotFlow { imeAnimationTargetInsets.getBottom(density) > 0 }\n" +
                    ".collect { visible ->\n" +
                    "if (!visible && imeSessionActive) {\n" +
                    "deactivateImeSession(\n" +
                    "if (keyboardDismissEdgePreservesSelection(editableFocusClaimState.claims)) {\n" +
                    "ImeSessionTrigger.EDITABLE_FIELD_CLAIM\n" +
                    "} else {\n" +
                    "ImeSessionTrigger.APP_PAUSE\n" +
                    "}\n)\n}\n}"
            )
        ).isFalse()
        assertThat(
            keyboardDismissEdgeRegex.containsMatchIn(
                "snapshotFlow { imeAnimationTargetInsets.getBottom(density) > 0 }\n" +
                    ".collect { visible ->\n" +
                    "if (!visible) {\n" +
                    "deactivateImeSession(\n" +
                    "if (keyboardDismissEdgePreservesSelection(editableFocusClaimState.claims)) {\n" +
                    "ImeSessionTrigger.EDITABLE_FIELD_CLAIM\n" +
                    "} else {\n" +
                    "ImeSessionTrigger.KEYBOARD_DISMISSED\n" +
                    "}\n)\n}\n}"
            )
        ).isFalse()

        val editableFieldClaimRegex = Regex(EDITABLE_FIELD_CLAIM_REGEX)
        assertThat(
            editableFieldClaimRegex.containsMatchIn(
                "LaunchedEffect(editableFocusClaimState.claims) {\n" +
                    "if (editableFocusClaimState.claims > 0 && imeSessionActive) {\n" +
                    "deactivateImeSession(ImeSessionTrigger.EDITABLE_FIELD_CLAIM)\n" +
                    "}\n}"
            )
        ).isTrue()
        assertThat(
            editableFieldClaimRegex.containsMatchIn(
                "LaunchedEffect(editableFocusClaimState.claims) {\n" +
                    "if (editableFocusClaimState.claims > 0 && imeSessionActive) {\n" +
                    "deactivateImeSession(ImeSessionTrigger.APP_PAUSE)\n" +
                    "}\n}"
            )
        ).isFalse()

        val appPauseObserverRegex = Regex(APP_PAUSE_OBSERVER_REGEX)
        assertThat(
            appPauseObserverRegex.containsMatchIn(
                "if (event == Lifecycle.Event.ON_PAUSE && imeSessionActive) {\n" +
                    "deactivateImeSession(ImeSessionTrigger.APP_PAUSE)\n" +
                    "}"
            )
        ).isTrue()
        assertThat(
            appPauseObserverRegex.containsMatchIn(
                "if (event == Lifecycle.Event.ON_PAUSE && imeSessionActive) {\n" +
                    "deactivateImeSession(ImeSessionTrigger.EDITABLE_FIELD_CLAIM)\n" +
                    "}"
            )
        ).isFalse()

        val sessionEffectFocusRequestRegex = Regex(SESSION_ACTIVE_EFFECT_FOCUS_REQUEST_REGEX)
        assertThat(
            sessionEffectFocusRequestRegex.containsMatchIn(
                "LaunchedEffect(imeSessionActive) {\n" +
                    "if (imeSessionActive) {\n" +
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
                "LaunchedEffect(imeSessionActive) {\n" +
                    "if (!imeSessionActive) {\n" +
                    "imeFocusRequester.requestFocus()\n" +
                    "}\n}"
            )
        ).isFalse()
        assertThat(
            sessionEffectFocusRequestRegex.containsMatchIn(
                "LaunchedEffect(imeSessionActive) {\n" +
                    "imeFocusRequester.requestFocus()\n" +
                    "}"
            )
        ).isFalse()

        val onTapDispatchedBlockRegex = Regex(ON_TAP_DISPATCHED_BLOCK_REGEX)
        val positiveTapBlockLiteral =
            "onTapDispatched = {\n" +
                "                        activateImeSession(ImeSessionTrigger.TAP)\n" +
                "                        keyboardController?.show()\n" +
                "                    }"
        val positiveMatch = onTapDispatchedBlockRegex.find(positiveTapBlockLiteral)
        assertThat(positiveMatch).isNotNull()
        assertThat(positiveMatch!!.value.contains("imeFocusRequester.requestFocus()")).isFalse()

        val negativeTapBlockLiteral =
            "onTapDispatched = {\n" +
                "                        activateImeSession(ImeSessionTrigger.TAP)\n" +
                "                        imeFocusRequester.requestFocus()\n" +
                "                    }"
        val negativeMatch = onTapDispatchedBlockRegex.find(negativeTapBlockLiteral)
        assertThat(negativeMatch).isNotNull()
        assertThat(negativeMatch!!.value.contains("imeFocusRequester.requestFocus()")).isTrue()

        val deactivateHelperClaimGuardRegex = Regex(DEACTIVATE_HELPER_CLAIM_GUARD_REGEX)
        assertThat(
            deactivateHelperClaimGuardRegex.containsMatchIn(
                "if (trigger != ImeSessionTrigger.EDITABLE_FIELD_CLAIM) editorViewModel.collapseSelectionIfActive()"
            )
        ).isTrue()
        assertThat(
            deactivateHelperClaimGuardRegex.containsMatchIn(
                "editorViewModel.collapseSelectionIfActive()"
            )
        ).isFalse()

        val claimReleaseCollapseRegex = Regex(CLAIM_RELEASE_COLLAPSE_REGEX)
        assertThat(
            claimReleaseCollapseRegex.containsMatchIn(
                "LaunchedEffect(editableFocusClaimState.claims) {\n" +
                    "if (editableFocusClaimState.claims > 0 && imeSessionActive) {\n" +
                    "deactivateImeSession(ImeSessionTrigger.EDITABLE_FIELD_CLAIM)\n" +
                    "} else if (editableFocusClaimState.claims == 0 && !imeSessionActive) {\n" +
                    "editorViewModel.collapseSelectionIfActive()\n" +
                    "}\n}"
            )
        ).isTrue()
        assertThat(
            claimReleaseCollapseRegex.containsMatchIn(
                "LaunchedEffect(editableFocusClaimState.claims) {\n" +
                    "if (editableFocusClaimState.claims > 0 && imeSessionActive) {\n" +
                    "deactivateImeSession(ImeSessionTrigger.EDITABLE_FIELD_CLAIM)\n" +
                    "} else if (editableFocusClaimState.claims == 0) {\n" +
                    "editorViewModel.collapseSelectionIfActive()\n" +
                    "}\n}"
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
     * `val deactivateImeSession: (ImeSessionTrigger) -> Unit = { trigger -> ... }` 람다 본문을
     * 여는 중괄호부터 짝이 맞는 닫는 중괄호까지 깊이 계수로 잘라낸다.
     */
    private fun extractDeactivateImeSessionBlock(): String {
        val declIndex = editorScreenSource.indexOf("val deactivateImeSession")
        assertWithMessage(
            "EditorScreen 소스에서 val deactivateImeSession 선언을 찾지 못했다 — 세션 비활성화" +
                " 헬퍼가 제거됐거나 형태가 이탈했다"
        ).that(declIndex).isAtLeast(0)
        val braceStart = editorScreenSource.indexOf('{', declIndex)
        assertWithMessage(
            "EditorScreen 소스에서 deactivateImeSession 람다 본문의 여는 중괄호를 찾지 못했다"
        ).that(braceStart).isAtLeast(0)

        var depth = 0
        var index = braceStart
        var blockEnd = -1
        while (index < editorScreenSource.length) {
            when (editorScreenSource[index]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) blockEnd = index
                }
            }
            if (blockEnd >= 0) break
            index++
        }
        assertWithMessage(
            "EditorScreen 소스에서 deactivateImeSession 람다 본문의 닫는 중괄호를 찾지 못했다"
        ).that(blockEnd).isAtLeast(0)
        return editorScreenSource.substring(braceStart, blockEnd + 1)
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

        /**
         * (e) 하강 시작 에지 관측자 결선 — 조건(`!visible && imeSessionActive`)을 지나
         * `deactivateImeSession(` 이 `keyboardDismissEdgePreservesSelection(editableFocusClaimState.claims)`
         * 규칙으로 `EDITABLE_FIELD_CLAIM`/`KEYBOARD_DISMISSED` 를 고르는 형태까지 pin 한다 —
         * [keyboardDismissEdgeObserverChoosesDeactivationTriggerViaKeyboardDismissEdgePreservesSelectionRule] 참조.
         */
        private const val KEYBOARD_DISMISS_EDGE_REGEX =
            """snapshotFlow \{[\s\S]{0,120}?imeAnimationTarget[\s\S]{0,250}?if\s*\(\s*!visible\s*&&\s*imeSessionActive\s*\)[\s\S]{0,400}?deactivateImeSession\([\s\S]{0,150}?keyboardDismissEdgePreservesSelection\(editableFocusClaimState\.claims\)[\s\S]{0,250}?ImeSessionTrigger\.EDITABLE_FIELD_CLAIM[\s\S]{0,250}?ImeSessionTrigger\.KEYBOARD_DISMISSED"""

        /** (f) 편집형 claim 획득 관측자 결선 — [editableFieldClaimObserverReadsClaimsAndDeactivatesWithEditableFieldClaimTrigger] 참조. */
        private const val EDITABLE_FIELD_CLAIM_REGEX =
            """LaunchedEffect\(editableFocusClaimState\.claims\)[\s\S]{0,300}?deactivateImeSession\(ImeSessionTrigger\.EDITABLE_FIELD_CLAIM\)"""

        /** (g) 앱 이탈(ON_PAUSE) 관측자 결선 — [appPauseObserverReadsOnPauseEventAndDeactivatesWithAppPauseTrigger] 참조. */
        private const val APP_PAUSE_OBSERVER_REGEX =
            """Lifecycle\.Event\.ON_PAUSE[\s\S]{0,300}?deactivateImeSession\(ImeSessionTrigger\.APP_PAUSE\)"""

        /** G-②-① `onTapDispatched` 블록 추출 앵커 — [extractOnTapDispatchedBlock] 참조. */
        private const val ON_TAP_DISPATCHED_BLOCK_REGEX =
            """onTapDispatched\s*=\s*\{[\s\S]*?\n {20}\}"""

        /**
         * G-②-② 세션 활성 전이 effect 의 focus 요청 결선 — [sessionActiveTransitionEffectRequestsImeFocus]
         * 참조. 양성 가드 `if (imeSessionActive)` 까지 pin 한다 — 가드가 반전(`if (!imeSessionActive)`)
         * 되거나 빠지면 매치하지 않는다.
         */
        private const val SESSION_ACTIVE_EFFECT_FOCUS_REQUEST_REGEX =
            """LaunchedEffect\(imeSessionActive\)\s*\{\s*if\s*\(imeSessionActive\)\s*\{?[\s\S]{0,120}?imeFocusRequester\.requestFocus\(\)"""

        /** G-④-① 헬퍼의 claim 트리거 조건부 collapse — [deactivateImeSessionSkipsCollapseForEditableFieldClaimTrigger] 참조. */
        private const val DEACTIVATE_HELPER_CLAIM_GUARD_REGEX =
            """if\s*\(trigger\s*!=\s*ImeSessionTrigger\.EDITABLE_FIELD_CLAIM\)\s*editorViewModel\.collapseSelectionIfActive\(\)"""

        /** G-④-② claim 해제 관측 분기의 collapse — [editableFieldClaimReleaseObserverCollapsesSelectionWhenSessionInactive] 참조. */
        private const val CLAIM_RELEASE_COLLAPSE_REGEX =
            """LaunchedEffect\(editableFocusClaimState\.claims\)[\s\S]{0,400}?claims\s*==\s*0\s*&&\s*!imeSessionActive\)\s*\{\s*editorViewModel\.collapseSelectionIfActive\(\)"""
    }
}
