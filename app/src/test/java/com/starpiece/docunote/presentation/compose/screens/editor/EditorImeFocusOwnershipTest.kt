package com.starpiece.docunote.presentation.compose.screens.editor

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
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.editor.ImeFocusReclaimEffect
import com.starpiece.docunote.presentation.compose.editor.rememberEditableFocusClaimState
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
 * 양보(claim) 카운터가 함께 [shouldReclaimImeFocus] 판정을 구동해, transient focus 상실 시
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
 * 미러한 노드에서 [I-1] 의 `assertIsFocused(ime)` 를 실행하면 Row 가 focus 를 쥐고 IME 필드는
 * focus 가 없어 RED 가 관측된다 (Worklog 기록). first-composition 요청 적용 후 GREEN. 본
 * 헬퍼는 경쟁 편집형 claim 보유자를 두지 않으므로 `assertIsFocused()` 는 결정론적이다(재탈취
 * race 부재) — claim 보유자가 있는 경합 상태는 C-1~C-7 이 별도로 검증한다.
 *
 * # 자동 게이트 범위와 한계
 *
 * 본 테스트는 production `EditorScreen`([ImeFocusReclaimEffect]·[rememberEditableFocusClaimState]
 * host + `LaunchedEffect(Unit)` first-composition 요청 + `.onFocusChanged` → imeHasFocus →
 * 조건부 재획득) focus 배선을 손으로 재선언한 **구조 미러**이지 실 `EditorScreen` 노드가 아니다.
 * 재획득 결선·판정 함수 자체는 production 심볼을 그대로 host 하므로 판정 로직의 replica
 * drift 는 없으나, production `EditorScreen` 트리 자체의 구조 배선(Row 가 실제로 focus 에
 * 미참여하는지 등)은 본 미러가 포착하지 못하고, 실기기 manual(M-4) + 자매
 * [CtrlShortcutRoutingReachabilityTest] 가 이연한 구조 회귀 게이트(device/CI)가 담당한다 —
 * 자매 reachability 테스트의 정직 공개와 대칭이다. 본 미러가 봉인하는 것은 'first-composition
 * 요청 + 상실 시 조건부 재요청' 배선 패턴이 IME 기본 focus 소유자를 산출한다는 **패턴 유효성**
 * 뿐이다. bare-key 판정/command 매핑 회귀 넷은 [resolveBareKeyRoute] SSoT 에 바인딩된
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
     * I-1b: transient focus 상실(`clearFocus()`) 후 자동 재요청 path 가 IME 필드 focus 를 회복한다.
     *
     * `clearFocus()` → `onFocusChanged(false)` → `imeHasFocus=false` → `LaunchedEffect(imeHasFocus)`
     * 재발화 → `requestFocus()` → 회복. R2(재획득 실패 시 전 키 라우팅 중단) 최심각 위험을 manual
     * 단독에서 이탈시킨다.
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
     * 경쟁 focusable 동거 트리 — 편집형 victim 2개([OutlinedTextField], claim 을 거는 보유자) +
     * 비편집 focusable 1개(claim 을 걸지 않는 보유자) + IME 기본 focus 소유자를 sibling 으로
     * 호스팅한다.
     *
     * 재획득 결선은 production [ImeFocusReclaimEffect]·[rememberEditableFocusClaimState] 를
     * 그대로 host 한다(결선 재선언 0). victim 의 `onFocusChanged` 는 claim SSoT
     * (`EditableFocusClaimState.onClaimChanged`)를 **직접** 호출한다 — 최소 동거 트리(1차
     * 하네스, P30)는 claim 생산자(`MarginTextField`→…→`EditorScreen` 4홉 배관)의 실 배선과
     * 무관하게 재획득 판정 로직 자체를 검증하는 것이 목적이므로, production 4홉 배관을 통하지
     * 않고 claim SSoT 를 직접 조작한다 — 4홉 배관 자체의 무단선은 2차 통합 하네스
     * (`MarginFocusClaimIntegrationTest`, C-5/C-5b)가 별도로 검증한다.
     */
    private fun setCoexistenceFocusRegime(): CoexistenceFocusHandles {
        lateinit var imeRequester: FocusRequester
        lateinit var victimRequester: FocusRequester
        lateinit var victim2Requester: FocusRequester
        lateinit var nonEditableRequester: FocusRequester
        lateinit var focusManager: FocusManager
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

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onPreviewKeyEvent { false }
            ) {
                // 편집형 victim — claim SSoT 직결(4홉 배관은 Stage 6 산출물).
                OutlinedTextField(
                    value = "",
                    onValueChange = {},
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
            imeRequester, victimRequester, victim2Requester, nonEditableRequester, focusManager
        )
    }

    private data class CoexistenceFocusHandles(
        val imeRequester: FocusRequester,
        val victimRequester: FocusRequester,
        val victim2Requester: FocusRequester,
        val nonEditableRequester: FocusRequester,
        val focusManager: FocusManager,
    )

    /**
     * C-1 — victim(편집형, claim 보유자)이 focus 를 얻으면 그 focus 를 유지해야 한다(AC-1 본체).
     *
     * # pre-fix RED → post-fix GREEN (AC-3)
     *
     * Stage 5 시점의 [shouldReclaimImeFocus] 는 `editableFocusClaims` 축을 무시했으므로
     * (`!imeHasFocus` 단독), victim 이 focus 를 얻어 IME 필드가 focus 를 잃는 순간 재획득이
     * 무조건 발화해 IME 필드가 focus 를 되빼앗았다 — victim 은 focus 를 "유지"하지 못하고 RED
     * (관측된 실패 메시지 원문은 Stage 5 Implementation Worklog 에 채록). Stage 6 에서
     * [shouldReclaimImeFocus] 판정식에 `&& editableFocusClaims == 0` 한 항이 더해져(전환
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
     * [applyEditableFocusClaimDelta] 단위 오라클(C-6a)이 별도로 봉인한다).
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
     * I-1/I-1b 와 동형의 초기 점유 + idempotent 재요청이 성립한다. 추출이 기존 행위를
     * 보존했다는 근거는 이 케이스 GREEN + 추출 전후 본문 동일성 diff 다 — 기존 I-1/I-1b/I-3
     * 자체의 GREEN 은 P22 봉인 보존 요건이지 추출 검증 근거가 아니다.
     */
    @Test
    fun c4a_noCompetitor_preservesInitialOccupationAndRecovery() {
        val handles = setCoexistenceFocusRegime()

        // 초기 점유 — 아무 경쟁자도 focus 를 요청하지 않으면 IME 필드가 기본 소유자다.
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
}
