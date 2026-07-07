package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * IME 필드 durable focus 소유자 계약 Robolectric 노드 테스트 — 하드웨어 키보드 IME 우회 회귀 게이트.
 *
 * EditorScreen 의 편집 focus 배선(축2)을 축소 재현한다 — 공통 조상 `Box.onPreviewKeyEvent` 아래
 * focus 에 참여하지 않는 Row 와, **유일 focusable + durable focus 소유자**인 invisible
 * BasicTextField(`imeFocusRequester`)를 sibling 으로 둔다. 배선은 production 과 동형이다:
 * `LaunchedEffect(Unit)` 가 first composition 에 focus 를 점유하고, `.onFocusChanged` → `imeHasFocus`
 * state → `LaunchedEffect(imeHasFocus)` 가 transient focus 상실 시 자동 재요청한다.
 *
 * # 검증 시나리오
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **I-1** | first composition 후 focus 소유자 | IME 필드 `assertIsFocused()` (유일 focusable → 결정론) |
 * | **I-1b** | `clearFocus()` 로 transient 상실 후 | 자동 재요청 path 가 IME 필드 focus 회복 |
 * | **I-3** | `onTapDispatched` 재요청 경로(`imeFocusRequester.requestFocus()`) 직접 호출 후 | IME 필드 focus 지속 (idempotent) |
 *
 * # pre-fix RED 프로토콜 (관측된 RED)
 *
 * pre-fix 배선(Row 가 유일 focusable + auto re-request, IME 필드는 tap 시에만 focus 요청)을 미러한
 * 노드에서 [I-1] 의 `assertIsFocused(ime)` 를 실행하면 Row 가 focus 를 쥐고 IME 필드는 focus 가
 * 없어 RED 가 관측된다 (Worklog 기록). 축2(IME 필드 유일 focusable + first-composition 요청) 적용
 * 후 GREEN. UDQ-1=A 로 focusable 노드가 IME 필드 하나뿐이므로 `assertIsFocused()` 는 결정론적이다
 * (Row-vs-IME 재탈취 race 부재).
 *
 * # 자동 게이트 범위와 한계
 *
 * 본 테스트는 production `EditorScreen`(imeFocusRequester 유일 focusable + `LaunchedEffect(Unit)`
 * first-composition 요청 + `.onFocusChanged` → imeHasFocus → `LaunchedEffect(imeHasFocus)` 재요청)
 * focus 배선을 손으로 재선언한 **구조 미러**이지 실 `EditorScreen` 노드가 아니다. 따라서 production
 * 이 유일-focusable 불변식을 실제로 인스턴스화하는지(구조 회귀: Row 가 `focusable` 을 재획득해
 * sole-focusable 이 깨지거나 `LaunchedEffect(imeHasFocus)` 재획득 결선이 삭제되는 UDQ-1=A 역행)는
 * 본 미러가 포착하지 못하고, 실기기 manual(M-4) + 자매 [CtrlShortcutRoutingReachabilityTest] 가
 * 이연한 구조 회귀 게이트(device/CI)가 담당한다 — 자매 reachability 테스트의 정직 공개와 대칭이다.
 * 본 미러가 봉인하는 것은 '유일 focusable + first-composition 요청 + 상실 시 재요청' 배선 패턴이
 * durable focus 를 산출한다는 **패턴 유효성**뿐이다. bare-key 판정/command 매핑 회귀 넷은
 * [resolveBareKeyRoute] SSoT 에 바인딩된 U-1(BareKeyRouteResolverTest)이 담당한다.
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
     * 축2 post-fix 배선 미러 — IME 필드가 유일 focusable + durable focus 소유자.
     *
     * FocusRequester 와 FocusManager 를 캡처하여 테스트가 재요청(I-3) / clearFocus(I-1b) 를 구동할
     * 수 있게 한다. `ComposeContentTestRule.setContent` 는 테스트당 1회만 허용되므로 각 @Test 가
     * 본 헬퍼를 1회 호출한다.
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
            // transient focus 상실 시 IME 필드가 focus 를 회복한다.
            LaunchedEffect(imeHasFocus) {
                if (!imeHasFocus) requester.requestFocus()
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 조상 키 처리 인터셉터 — 본 테스트는 focus 소유만 관측하므로 pass-through.
                    .onPreviewKeyEvent { false }
            ) {
                // Row — focus 에 참여하지 않는다 (focusRequester / focusable 미보유).
                Row(modifier = Modifier.fillMaxSize()) {}

                // 유일 focusable + durable focus 소유자.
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

    /** I-1: first composition 후 IME 필드가 focus 소유자다 (유일 focusable → 결정론). */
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
}
