package com.starpiece.docunote.presentation.compose.screens.editor

import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.presentation.compose.editor.ImeFocusReclaimEffect
import com.starpiece.docunote.presentation.compose.editor.PageNavRequest
import com.starpiece.docunote.presentation.compose.editor.handleEditorPreviewKey
import com.starpiece.docunote.presentation.compose.editor.isEditableFieldFocused
import com.starpiece.docunote.presentation.compose.util.rememberEditableFocusClaimState
import com.starpiece.docunote.testing.compose.keyDown
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * IME 기본 focus 소유자의 조건부 재획득(reclaim) 계약 Robolectric 노드 테스트 — 하드웨어
 * 키보드 IME 우회 회귀 게이트.
 *
 * EditorScreen 의 편집 focus 배선(축2)을 축소 재현한다 — 공통 조상 `Box.onPreviewKeyEvent` 아래
 * focus 에 참여하지 않는 Row 와, **IME 기본 focus 소유자**인 invisible BasicTextField
 * (`imeFocusRequester`)를 sibling 으로 둔다. 배선은 production 과 동형이다: `LaunchedEffect(Unit)`
 * 가 first composition 에 focus 를 점유하고, `.onFocusChanged` → `imeHasFocus` state 와 편집형
 * 양보(claim) 카운터가 함께 `shouldReclaimImeFocus` 판정을 구동해, transient focus 상실 시
 * (편집형 양보 claim 이 없는 한) 자동 재요청한다.
 *
 * # 검증 시나리오 (본 헬퍼 — 경쟁 focusable 부재, claims 항상 0)
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **I-1** | first composition 후 focus 소유자 | IME 필드 `assertIsFocused()` (경쟁 claim 보유자 부재 → 결정론) |
 * | **I-1b** | `clearFocus()` 로 transient 상실 후 | 자동 재요청 path 가 IME 필드 focus 회복 |
 * | **I-3** | `onTapDispatched` 재요청 경로(`imeFocusRequester.requestFocus()`) 직접 호출 후 | IME 필드 focus 지속 (idempotent) |
 *
 * 경쟁 편집형 focusable(양보 claim 보유자)이 동거하는 시나리오는 하단 C-1~C-7 이 별도로
 * 검증한다 — [setCoexistenceFocusRegime] 참조.
 *
 * # pre-fix RED 프로토콜 (관측된 RED)
 *
 * pre-fix 배선(Row 가 focus 에 참여하고 auto re-request, IME 필드는 tap 시에만 focus 요청)을
 * 미러한 노드에서 I-1 의 `assertIsFocused(ime)` 를 실행하면 Row 가 focus 를 쥐고 IME 필드는
 * focus 가 없어 RED 가 관측된다 (Worklog 기록). first-composition 요청 적용 후 GREEN. 본
 * 헬퍼는 경쟁 편집형 claim 보유자를 두지 않으므로 `assertIsFocused()` 는 결정론적이다(재탈취
 * race 부재) — claim 보유자가 있는 경합 상태는 C-1~C-7 이 별도로 검증한다.
 *
 * # 자동 게이트 범위와 한계
 *
 * 본 테스트는 production `EditorScreen`([ImeFocusReclaimEffect] + 편집형 양보 카운터 — 실 화면은
 * 호스트의 진입 홀더가 만든 인스턴스를 받고, 이 미러는 [rememberEditableFocusClaimState] 로 만든다 —
 * + `LaunchedEffect(Unit)` first-composition 요청 + `.onFocusChanged` → imeHasFocus → 조건부
 * 재획득) focus 배선을 손으로 재선언한 **구조 미러**이지 실 `EditorScreen` 노드가 아니다. 호스트의
 * 빈 focus 진입 리다이렉트는 이 미러에 없다 — 실 호스트는 `EditorFocusEntryGuardTest` 가 판정한다.
 * 재획득 결선·판정 함수 자체는 production 심볼을 그대로 host 하므로 판정 로직의 replica
 * drift 는 없으나, production `EditorScreen` 트리 자체의 구조 배선(Row 가 실제로 focus 에
 * 미참여하는지 등)은 본 미러가 포착하지 못하고, 실기기 manual(M-4) + 자매
 * `CtrlShortcutRoutingReachabilityTest`(androidTest 소스셋) 가 이연한 구조 회귀 게이트(device/CI)가 담당한다 —
 * 자매 reachability 테스트의 정직 공개와 대칭이다. 본 미러가 봉인하는 것은 'first-composition
 * 요청 + 상실 시 조건부 재요청' 배선 패턴이 IME 기본 focus 소유자를 산출한다는 **패턴 유효성**
 * 뿐이다. bare-key 판정/command 매핑 회귀 넷은 `resolveBareKeyRoute` SSoT 에 바인딩된
 * U-1(BareKeyRouteResolverTest)이 담당한다.
 *
 * `LaunchedEffect` 재요청의 스케줄/승자 타이밍 충실도, 그리고 실 tap→gesture→onTapDispatched 종단
 * 경로는 Robolectric 이 실 pointer/IMM 을 구동하지 못하므로 manual(M-4)로 잔여한다. 본 노드
 * 테스트는 재획득 결선의 **존재 + 초기 focus 회복**(I-1b)과 재요청 idempotency(I-3)를 봉인한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class EditorImeFocusOwnershipTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private val imeTag = "ime"

    /**
     * 축2 post-fix 배선 미러 — 경쟁 편집형 claim 보유자가 없는 상태에서 IME 필드가 기본
     * focus 소유자.
     *
     * FocusRequester 와 FocusManager 를 캡처하여 테스트가 재요청(I-3) / clearFocus(I-1b) 를 구동할
     * 수 있게 한다. `ComposeContentTestRule.setContent` 는 테스트당 1회만 허용되므로 각 @Test 가
     * 본 헬퍼를 1회 호출한다.
     *
     * 재획득(reclaim) 결선은 production 심볼 [ImeFocusReclaimEffect]·[rememberEditableFocusClaimState]
     * 를 그대로 host 한다 — 결선을 손으로 재선언하지 않는다(경쟁 focusable 이 없어 claims 는
     * 항상 0 으로 유지되고, 그 결과 I-1/I-1b/I-3 의 기대는 이관 전과 동일하다).
     */
    private fun setPostFixFocusRegime(): CapturedFocusHandles {
        lateinit var imeRequester: FocusRequester
        lateinit var focusManager: FocusManager
        composeRule.setContent {
            val requester = remember { FocusRequester() }
            imeRequester = requester
            focusManager = LocalFocusManager.current

            // IME 필드 focus 상태 — 자동 재요청 트리거.
            var imeHasFocus by remember { mutableStateOf(false) }

            // first composition focus — IME 필드가 기본 focus 소유자가 된다.
            LaunchedEffect(Unit) { requester.requestFocus() }

            // 자동 재획득(reclaim) path — production 심볼 host(결선 재선언 0).
            val claimState = rememberEditableFocusClaimState()
            ImeFocusReclaimEffect(
                imeHasFocus = imeHasFocus,
                editableFocusClaims = claimState.claims,
                imeFocusRequester = requester,
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 조상 키 처리 인터셉터 — 본 테스트는 focus 소유만 관측하므로 pass-through.
                    .onPreviewKeyEvent { false }
            ) {
                // Row — focus 에 참여하지 않는다 (focusRequester / focusable 미보유).
                Row(modifier = Modifier.fillMaxSize()) {}

                // 경쟁 claim 보유자 부재 상태의 IME 기본 focus 소유자.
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
        return CapturedFocusHandles(imeRequester, focusManager)
    }

    private data class CapturedFocusHandles(
        val imeRequester: FocusRequester,
        val focusManager: FocusManager,
    )

    /** I-1: first composition 후 IME 필드가 focus 소유자다 (경쟁 claim 보유자 부재 → 결정론). */
    @Test
    fun i1_firstComposition_imeFieldIsFocusOwner() {
        setPostFixFocusRegime()
        composeRule.onNodeWithTag(imeTag).assertIsFocused()
    }

    /**
     * I-1b: transient focus 상실(`clearFocus()`) 후 조건부 재획득(reclaim) path 가 IME 필드
     * focus 를 회복한다.
     *
     * `clearFocus()` → `onFocusChanged(false)` → `imeHasFocus=false` → 편집형 양보 claim 이
     * 없으므로 `shouldReclaimImeFocus` 가 참 → [ImeFocusReclaimEffect] 재발화 →
     * `requestFocus()` → 회복. 재획득 실패 시 전 키 라우팅이 통째로 중단되는 최심각 위험을
     * manual 단독에서 이탈시킨다.
     */
    @Test
    fun i1b_transientFocusLoss_reacquiresFocus() {
        val handles = setPostFixFocusRegime()
        composeRule.onNodeWithTag(imeTag).assertIsFocused()

        composeRule.runOnIdle { handles.focusManager.clearFocus(force = true) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(imeTag).assertIsFocused()
    }

    /**
     * I-3: `onTapDispatched` 재요청 경로(`imeFocusRequester.requestFocus()`) 직접 호출 후 IME 필드
     * focus 가 지속된다 (이미 소유 → idempotent). 실 tap→gesture 종단 경로는 pointer 구동 불가로
     * M-4 잔여.
     */
    @Test
    fun i3_reRequest_isIdempotentFocusRetention() {
        val handles = setPostFixFocusRegime()
        composeRule.onNodeWithTag(imeTag).assertIsFocused()

        composeRule.runOnIdle { handles.imeRequester.requestFocus() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(imeTag).assertIsFocused()
    }

    // ================================================================================
    // 경쟁 focusable 동거 하네스 — C-1 / C-1b / C-3 / C-4a
    // ================================================================================

    private val victimTag = "victim"
    private val victim2Tag = "victim2"
    private val nonEditableTag = "nonEditable"

    /**
     * [handleEditorPreviewKey](D2) 결선 3 콜백의 호출을 기록하는 spy — C-8/C-9 오라클.
     *
     * 부수효과가 전부 콜백 인자로 노출되는 production 소유 순수 함수를 하네스 Box 에 직접
     * 결선하므로(P31), 이 spy 는 실 노드 그래프 위에서 발화한 부수효과를 그대로 관측한다.
     */
    private class PreviewKeyEffects {
        val commands = mutableListOf<EditorCommand>()
        var finalizeComposingCalls = 0
            private set
        var resetBufferCalls = 0
            private set

        fun onCommand(command: EditorCommand) {
            commands.add(command)
        }

        fun onFinalizeComposing() {
            finalizeComposingCalls++
        }

        fun onResetBuffer() {
            resetBufferCalls++
        }

        val pageNavigateRequests = mutableListOf<PageNavRequest>()

        fun onPageNavigate(request: PageNavRequest) {
            pageNavigateRequests.add(request)
        }
    }

    /**
     * 경쟁 focusable 동거 트리 — 편집형 victim 2개([OutlinedTextField], claim 을 거는 보유자) +
     * 비편집 focusable 1개(claim 을 걸지 않는 보유자) + IME 기본 focus 소유자를 sibling 으로
     * 호스팅한다.
     *
     * 재획득 결선은 production [ImeFocusReclaimEffect]·[rememberEditableFocusClaimState] 를
     * 그대로 host 한다(결선 재선언 0). victim 의 `onFocusChanged` 는 claim SSoT
     * (`EditableFocusClaimState.onClaimChanged`)를 **직접** 호출한다 — 최소 동거 트리(1차
     * 하네스, P30)는 claim 생산자(`MmTextField`→…→`EditorScreen` 4홉 배관)의 실 배선과
     * 무관하게 재획득 판정 로직 자체를 검증하는 것이 목적이므로, production 4홉 배관을 통하지
     * 않고 claim SSoT 를 직접 조작한다 — 4홉 배관 자체의 무단선은 2차 통합 하네스
     * (`MarginFocusClaimIntegrationTest`, C-5/C-5b)가 별도로 검증한다.
     *
     * 조상 Box 의 `onPreviewKeyEvent` 는 production [handleEditorPreviewKey](D2) 를 그대로
     * 결선한다(C-8/C-9 — Stage 7 산출물) — `editableFieldFocused` 인자는 매 호출마다
     * [isEditableFieldFocused](claimState.claims, imeHasFocus) 로 산출되어 production 결선과
     * 동형이다. victim 은 `"ab"`(커서 말미) 초기값의 실 [TextFieldValue] 상태를 가져 Backspace
     * pass-through 가 victim 자신의 내장 KeyMapping 으로 실제 편집을 유발함을(C-8) 노드 텍스트로
     * 직접 관측할 수 있다.
     */
    private fun setCoexistenceFocusRegime(): CoexistenceFocusHandles {
        lateinit var imeRequester: FocusRequester
        lateinit var victimRequester: FocusRequester
        lateinit var victim2Requester: FocusRequester
        lateinit var nonEditableRequester: FocusRequester
        lateinit var focusManager: FocusManager
        val previewKeyEffects = PreviewKeyEffects()
        composeRule.setContent {
            val requester = remember { FocusRequester() }
            imeRequester = requester
            val victim = remember { FocusRequester() }
            victimRequester = victim
            val victim2 = remember { FocusRequester() }
            victim2Requester = victim2
            val nonEditable = remember { FocusRequester() }
            nonEditableRequester = nonEditable
            focusManager = LocalFocusManager.current

            var imeHasFocus by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { requester.requestFocus() }

            val claimState = rememberEditableFocusClaimState()
            ImeFocusReclaimEffect(
                imeHasFocus = imeHasFocus,
                editableFocusClaims = claimState.claims,
                imeFocusRequester = requester,
            )

            var victimValue by remember {
                mutableStateOf(TextFieldValue("ab", selection = TextRange(2)))
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onPreviewKeyEvent { keyEvent: KeyEvent ->
                        handleEditorPreviewKey(
                            keyEvent = keyEvent,
                            editableFieldFocused = isEditableFieldFocused(
                                claimState.claims,
                                imeHasFocus,
                            ),
                            transformActive = false,
                            onCommand = previewKeyEffects::onCommand,
                            onFinalizeComposing = previewKeyEffects::onFinalizeComposing,
                            onResetBuffer = previewKeyEffects::onResetBuffer,
                            onPageNavigate = previewKeyEffects::onPageNavigate,
                            onClipboardAction = {},
                        )
                    }
            ) {
                // 편집형 victim — claim SSoT 직결(4홉 배관은 Stage 6 산출물). 실 TextFieldValue
                //   상태로 C-8 의 pass-through 편집 반영을 노드 텍스트로 직접 관측한다.
                OutlinedTextField(
                    value = victimValue,
                    onValueChange = { victimValue = it },
                    modifier = Modifier
                        .focusRequester(victim)
                        .onFocusChanged { claimState.onClaimChanged(it.isFocused) }
                        .testTag(victimTag)
                )
                OutlinedTextField(
                    value = "",
                    onValueChange = {},
                    modifier = Modifier
                        .focusRequester(victim2)
                        .onFocusChanged { claimState.onClaimChanged(it.isFocused) }
                        .testTag(victim2Tag)
                )

                // 비편집 focusable — claim 을 걸지 않는다(앵커·IconButton 대역).
                Box(
                    modifier = Modifier
                        .size(1.dp)
                        .focusRequester(nonEditable)
                        .focusable(interactionSource = remember { MutableInteractionSource() })
                        .testTag(nonEditableTag)
                )

                // 유일 IME 기본 focus 소유자.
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
        return CoexistenceFocusHandles(
            imeRequester, victimRequester, victim2Requester, nonEditableRequester, focusManager,
            previewKeyEffects,
        )
    }

    private data class CoexistenceFocusHandles(
        val imeRequester: FocusRequester,
        val victimRequester: FocusRequester,
        val victim2Requester: FocusRequester,
        val nonEditableRequester: FocusRequester,
        val focusManager: FocusManager,
        val previewKeyEffects: PreviewKeyEffects,
    )

    /**
     * C-1 — victim(편집형, claim 보유자)이 focus 를 얻으면 그 focus 를 유지해야 한다(AC-1 본체).
     *
     * # pre-fix RED → post-fix GREEN (AC-3)
     *
     * Stage 5 시점의 `shouldReclaimImeFocus` 는 `editableFocusClaims` 축을 무시했으므로
     * (`!imeHasFocus` 단독), victim 이 focus 를 얻어 IME 필드가 focus 를 잃는 순간 재획득이
     * 무조건 발화해 IME 필드가 focus 를 되빼앗았다 — victim 은 focus 를 "유지"하지 못하고 RED
     * (관측된 실패 메시지 원문은 Stage 5 Implementation Worklog 에 채록). Stage 6 에서
     * `shouldReclaimImeFocus` 판정식에 `&& editableFocusClaims == 0` 한 항이 더해져(전환
     * 주체 = production 1행) GREEN 으로 전환됐다.
     */
    @Test
    fun c1_victimFocusClaim_isRetained() {
        val handles = setCoexistenceFocusRegime()

        composeRule.runOnIdle { handles.victimRequester.requestFocus() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(victimTag).assertIsFocused()
    }

    /**
     * C-1b — victim A 가 focus 를 얻은 뒤 victim B 로 focus 가 이동하면, 전이 순서와 무관하게
     * B 가 최종 focus 를 갖는다(claim 카운터 net 보존의 노드 측 확인 — 집계 규칙 자체의 결정론은
     * `applyEditableFocusClaimDelta` 단위 오라클(C-6a)이 별도로 봉인한다).
     */
    @Test
    fun c1b_focusMovesBetweenVictims_settlesOnLatest() {
        val handles = setCoexistenceFocusRegime()

        composeRule.runOnIdle { handles.victimRequester.requestFocus() }
        composeRule.waitForIdle()
        composeRule.runOnIdle { handles.victim2Requester.requestFocus() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(victim2Tag).assertIsFocused()
    }

    /**
     * C-3 — 비편집(claim 을 걸지 않는) focusable 이 focus 를 얻으면 즉시 회수된다(IME 필드가
     * focus 를 되찾는다). claim 을 걸지 않는 경로는 이 Stage 의 판정 변경과 무관하게 이미
     * GREEN 이다 — 순수 협착(narrowing) 증명이며 AC-2(정당 경로 무회귀) 구성적 성립의 근거다.
     */
    @Test
    fun c3_nonEditableFocusable_isImmediatelyReclaimed() {
        val handles = setCoexistenceFocusRegime()

        composeRule.runOnIdle { handles.nonEditableRequester.requestFocus() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(imeTag).assertIsFocused()
    }

    /**
     * C-4a — 신 동거 하네스가 host 하는 실 결선에서도 경쟁자가 focus 를 요청하지 않는 한
     * I-1/I-1b 와 동형의 **초기 점유 + 회복 + idempotent 재요청** 3요소가 성립한다.
     *
     * 추출이 기존 행위를 보존했다는 근거는 이 케이스 GREEN + 결선 외 무변경 diff + 키 등가
     * 논증(`!imeHasFocus` 는 `imeHasFocus` 의 전단사이므로 재기동 시점·조건이 동일하다)이다 —
     * 기존 I-1/I-1b/I-3 자체의 GREEN 은 P22 봉인 보존 요건이지 추출 검증 근거가 아니다.
     *
     * **회복 단계가 이 케이스의 검출력 본체다**: 초기 점유는 하네스 자신의
     * `LaunchedEffect(Unit)` 이, idempotent 는 직접 `requestFocus()` 호출이 각각 만들어 내므로
     * 두 단계만으로는 [ImeFocusReclaimEffect] 를 통째로 no-op 로 바꿔도 GREEN 이 된다. focus 를
     * 강제로 비운 뒤(claims = 0 이므로 `shouldReclaimImeFocus` 가 참) 자동 복귀하는지를 재는
     * 아래 단계가 재획득 결선 자체를 관통하는 유일한 관측점이다.
     */
    @Test
    fun c4a_noCompetitor_preservesInitialOccupationAndRecovery() {
        val handles = setCoexistenceFocusRegime()

        // 초기 점유 — 아무 경쟁자도 focus 를 요청하지 않으면 IME 필드가 기본 소유자다.
        composeRule.onNodeWithTag(imeTag).assertIsFocused()

        // 회복 — 경쟁자(claim 보유자) 없이 focus 를 비우면 재획득 결선이 자동으로 되찾는다.
        composeRule.runOnIdle { handles.focusManager.clearFocus(force = true) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(imeTag).assertIsFocused()

        // idempotent 재요청.
        composeRule.runOnIdle { handles.imeRequester.requestFocus() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(imeTag).assertIsFocused()
    }

    /**
     * C-2 — victim 이 focus 를 쥔 상태에서 claim 이 해제되면(`clearFocus()` — `onFocusChanged(false)`
     * → claim -1) IME 필드가 자동으로 focus 를 회수한다. 편집형 양보(claim) 상태에서 IME 기본
     * 소유자로 자동 복귀함을 봉인한다(R1 — claim 해제 전이에서 재요청이 발화하지 않아 focus
     * 무보유 상태가 영구화되는 위험의 반증).
     */
    @Test
    fun c2_claimReleaseWhileVictimFocused_recoversImeOwnership() {
        val handles = setCoexistenceFocusRegime()

        composeRule.runOnIdle { handles.victimRequester.requestFocus() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(victimTag).assertIsFocused()

        composeRule.runOnIdle { handles.focusManager.clearFocus(force = true) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(imeTag).assertIsFocused()
    }

    /**
     * C-7 — victim 이 focus 를 얻은 뒤 idle 을 반복해도 재탈취(ping-pong)가 재발하지 않는다
     * (R2 — 208 steal-back loop 비부활 봉인. §2.1.6 비부활 3논거 — 술어는 자기 결과로
     * 반전하지 않고, claim 은 재요청과 무관한 사용자 조작으로만 변한다).
     */
    @Test
    fun c7_repeatedIdleAfterVictimFocus_noReclaimPingPong() {
        val handles = setCoexistenceFocusRegime()

        composeRule.runOnIdle { handles.victimRequester.requestFocus() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(victimTag).assertIsFocused()

        repeat(5) {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(victimTag).assertIsFocused()
        }
    }

    // ================================================================================
    // C-8 / C-9 — [handleEditorPreviewKey](D2) 실노드 키 하이재킹 재현 (Stage 7)
    // ================================================================================

    /**
     * C-8 — victim(편집형, claim 보유자)이 focus 를 쥔 상태에서 Backspace/DirectionLeft/Ctrl+Z 를
     * 주입하면 조상 [handleEditorPreviewKey] 결선이 전건 **미소비**(부수효과 0)하고, victim 자신의
     * 내장 KeyMapping 이 Backspace 를 실제로 처리해 텍스트가 편집된다.
     *
     * # pre-fix RED → post-fix GREEN (AC-3, Stage 7)
     *
     * D2 도입 전(resolver 가 `editableFieldFocused` 축을 갖지 않던 시점)에는 조상 Box 가 victim
     * focus 여부와 무관하게 모든 Ctrl 조합과 bare 편집 키를 무조건 소비했으므로, victim focus
     * 중에도 Ctrl+Z 가 문서 Undo 로 dispatch 되고(누수) Backspace 는 조상이 먼저 소비해 victim 의
     * 내장 KeyMapping 에 도달하지 못했다(victim 텍스트 불변으로 RED). D2 의 `editableFieldFocused`
     * 게이트가 두 resolver 의 판정을 뒤집어(전환 주체 = production 두 함수) 이 케이스를 GREEN 으로
     * 만든다.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun c8_victimFocused_previewKeyPassesThroughWithZeroSideEffects() {
        val handles = setCoexistenceFocusRegime()

        composeRule.runOnIdle { handles.victimRequester.requestFocus() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(victimTag).assertIsFocused()

        // Backspace — victim 자신의 내장 KeyMapping 이 실제로 편집을 유발함을 텍스트로 직접
        //   관측한다("ab" 커서 말미 → "a").
        composeRule.onNodeWithTag(victimTag).performKeyPress(keyDown(NativeKeyEvent.KEYCODE_DEL))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(victimTag).assertTextEquals("a")

        // DirectionLeft / Ctrl+Z — 조상이 소비하지 않는 나머지 대표 케이스.
        composeRule.onNodeWithTag(victimTag)
            .performKeyPress(keyDown(NativeKeyEvent.KEYCODE_DPAD_LEFT))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(victimTag)
            .performKeyPress(keyDown(NativeKeyEvent.KEYCODE_Z, metaState = NativeKeyEvent.META_CTRL_ON))
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(victimTag).assertIsFocused()
        assertThat(handles.previewKeyEffects.commands).isEmpty()
        assertThat(handles.previewKeyEffects.finalizeComposingCalls).isEqualTo(0)
        assertThat(handles.previewKeyEffects.resetBufferCalls).isEqualTo(0)
    }

    /**
     * C-9 — C-8 대칭. victim 이 focus 를 쥐지 않은(IME 필드가 focus 를 쥔) 상태에서는 같은 키
     * 3종이 조상 [handleEditorPreviewKey] 결선에 전건 **소비**되어 문서 command dispatch 로
     * 귀착한다(AC-2 — `false` 축 무회귀).
     */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun c9_imeFocused_previewKeyIsConsumedWithDocumentDispatch() {
        val handles = setCoexistenceFocusRegime()
        composeRule.onNodeWithTag(imeTag).assertIsFocused()

        composeRule.onNodeWithTag(imeTag).performKeyPress(keyDown(NativeKeyEvent.KEYCODE_DEL))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(imeTag)
            .performKeyPress(keyDown(NativeKeyEvent.KEYCODE_DPAD_LEFT))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(imeTag)
            .performKeyPress(keyDown(NativeKeyEvent.KEYCODE_Z, metaState = NativeKeyEvent.META_CTRL_ON))
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(imeTag).assertIsFocused()
        assertThat(handles.previewKeyEffects.commands).containsExactly(
            EditorCommand.DeleteBackward,
            EditorCommand.MoveCursor(
                CursorTarget.Direction(MoveDirection.Left, MoveGranularity.Character)
            ),
            EditorCommand.Undo,
        ).inOrder()
        assertThat(handles.previewKeyEffects.finalizeComposingCalls).isEqualTo(3)
        assertThat(handles.previewKeyEffects.resetBufferCalls).isEqualTo(3)
    }
}
