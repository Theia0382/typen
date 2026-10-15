package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

/**
 * 단축키/키 라우팅 **도달성**(reachability) instrumented 하니스 — IT-1 / IT-2.
 *
 * # 겨냥하는 계약
 *
 * EditorScreen 의 키 처리 인터셉터는 공통 조상 `Box.onPreviewKeyEvent` 에 배선되고, invisible
 * BasicTextField(IME 전용, `size(1.dp).alpha(0f)`)는 그 조상 Box 의 **자손**이다. Compose 의
 * `onPreviewKeyEvent` 는 root→focused 하향 터널이므로, focus 를 쥔 자손 BasicTextField(편집
 * focus regime = Regime B)가 있어도 조상 Box 가 **항상 먼저** KeyEvent 를 preview 한다. 따라서
 * 편집 focus 하에서도 Ctrl+Z 등 단축키가 조상 인터셉터에 focus-무관 도달한다.
 *
 * 이 하니스는 그 라우팅 불변식을 실 Compose 노드 그래프 위에서 재현한다. 조상 Box 는 production
 * 과 동일하게 **판정 SSoT** [resolveCtrlShortcut] 를 호출해 Ctrl 조합을 라우팅하고, 그 아래에
 * focus 를 쥔 invisible BasicTextField 자손(Regime B)을 둔다. 키 주입 시 조상이 실제로 먼저
 * 발화하여 dispatch 에 도달하는지(IT-1), bare 편집 키가 문서 편집 경로로 도달하고 Ctrl+편집
 * 조합은 소비되지 않고 자손으로 pass-through 되는지(IT-2)를 검증한다.
 *
 * # 오라클 성격 — post-fix 회귀-넷 (pre-fix RED oracle 아님)
 *
 * 라우팅 결함(B1: 형제 Row 배선 → focus 자손 BTF 선소비)의 실증 pre-fix RED 앵커는 실기기에서
 * 관측된 Cycle 2 Investigation B1/B2 다. 조상 Box 승격(fix)은 이 하니스보다 먼저 반영되므로 본
 * 하니스는 fix 이후에만 존재하며, 관측 가능한 pre-fix RED 이 아니라 **post-fix 회귀-넷**으로
 * 분류된다. 값은 라우팅 계약을 실행 가능한 코드로 고정하는 데 있다 — device/CI 확보 시 조상-우선
 * preview 불변식의 회귀를 자동 포착한다.
 *
 * # 실행 게이트 (환경 제약)
 *
 * DevContainer 는 연결된 디바이스/에뮬레이터가 없어 instrumented 실행이 불가하다. 본 하니스는
 * **androidTest 컴파일 게이트**로 건전성을 확인하고, 실 실행은 device/CI 확보 시점의 manual
 * 게이트로 이연한다. 실기기 최종 봉인은 Implementation Worklog 의 manual 체크리스트(M3~M7 /
 * M-TXT / M-STK / M-AC4)가 대행한다.
 *
 * # 재현 범위와 한계
 *
 * **Ctrl 판정과 bare-key 라우팅이 모두 SSoT 바인딩이다.** 조상 Box 인터셉터의 Ctrl 판정은
 * production 이 호출하는 [resolveCtrlShortcut] 를 직접 호출하고, bare-key 라우팅도 production 이
 * 호출하는 [resolveBareKeyRoute] 를 직접 호출한다(판정 SSoT 바인딩, forward replica 아님). 따라서
 * production bare-key 라우팅 회귀(예: Backspace→DeleteBackward 매핑 변경, 문자 키 소비)는 본
 * 하니스가 포착한다. 조상-우선 preview 구조는 실 노드 그래프로 재현하되 재현된 노드는 실제
 * `EditorScreen` 노드 그 자체는 아니므로, 인터셉터를 형제 Row 로 되돌리는 구조 회귀의 자동 포착은
 * 실 `EditorScreen` 을 기동하는 device/CI instrumented 테스트 + manual 게이트(M-1~M-6)가 담당한다.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class CtrlShortcutRoutingReachabilityTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** 조상 Box 인터셉터가 라우팅한 dispatch 를 기록하는 sentinel 로그. */
    private val dispatched = mutableListOf<String>()

    /**
     * 조상 Box `onPreviewKeyEvent` 의 **판정 축만** 재바인딩한 라우팅 클로저.
     *
     * Ctrl 판정은 production 이 호출하는 [resolveCtrlShortcut] 를, bare 판정은
     * [resolveBareKeyRoute] 를 각각 직접 호출한다 — 판정 SSoT 는 production 소유이므로 검출력
     * 저하가 없다. 다만 **결선 수준의 동형성은 주장하지 않는다**: production 결선
     * (`handleEditorPreviewKey`)이 갖는 composing commit guard 단계와 부수효과 콜백
     * (`onFinalizeComposing`/`onResetBuffer`)은 이 클로저에 재현돼 있지 않다. 이 파일의 관측
     * 대상은 "실 노드 그래프에서 조상이 키를 받아 판정에 도달하는가"(도달성)이며, 결선 본문의
     * 부수효과 계약은 `HandleEditorPreviewKeyTest`(C-6b/C-6c)와 동거 하네스 C-8/C-9 가 봉인한다.
     *
     * bare 편집 키는 [BareKeyRoute.Handle] 의 command sentinel 을 [dispatched] 에 기록하고
     * 소비한다. Ctrl+편집 조합·기타 Ctrl-letter 는 [CtrlShortcutAction.Consume] → true 로 조상이
     * 소비(no-op swallow)하여 자손 BTF 에 도달 0 (신규 도메인 편집 커맨드 0, 하위 편집도 유발 0).
     * `editableFieldFocused = true`(편집형 입력란이 focus 를 쥔 상태)면 두 resolver 모두
     * [CtrlShortcutAction.PassThrough]/[BareKeyRoute.PassThrough] 로 귀착해 전 키가 소비
     * 없이(consume=false) 통과한다.
     *
     * @param transformActive element transform(MOVING/RESIZING/ROTATING) 활성 여부. 도달성
     *   시나리오는 IDLE(=false)에서 검증한다.
     * @param editableFieldFocused 편집형 양보 claim 보유자가 focus 를 쥔 상태인가(pass-through
     *   게이트). **기본값을 두지 않는다** — 기본값이 있으면 새 케이스가 이 축을 빠뜨려도
     *   컴파일이 통과해 조용히 구 동작으로 판정되는 false-green 표면이 된다. 문서 편집 상태를
     *   재는 기존 도달성 시나리오는 전부 `false` 를 명시한다.
     */
    private fun routeKeyEvent(
        keyEvent: KeyEvent,
        transformActive: Boolean,
        editableFieldFocused: Boolean,
    ): Boolean {
        if (keyEvent.type != KeyEventType.KeyDown) return false

        if (keyEvent.isCtrlPressed) {
            return when (
                resolveCtrlShortcut(
                    key = keyEvent.key,
                    shiftPressed = keyEvent.isShiftPressed,
                    transformActive = transformActive,
                    isRepeat = keyEvent.nativeKeyEvent.repeatCount > 0,
                    editableFieldFocused = editableFieldFocused,
                )
            ) {
                CtrlShortcutAction.Undo -> {
                    dispatched.add("Undo")
                    true
                }
                CtrlShortcutAction.Redo -> {
                    dispatched.add("Redo")
                    true
                }
                // Ctrl+Home/End — 뷰포트 전용 페이지 전환(AC5, D6=A, command 비생성). 이 도달성
                //   하니스는 판정 도달만 재고, 결선 본문의 onPageNavigate 부수효과는 재현하지
                //   않는다(KDoc "재현 범위와 한계" — HandleEditorPreviewKeyTest·C-10b 가 봉인).
                CtrlShortcutAction.JumpFirstPage -> {
                    dispatched.add("JumpFirstPage")
                    true
                }
                CtrlShortcutAction.JumpLastPage -> {
                    dispatched.add("JumpLastPage")
                    true
                }
                // Ctrl+X/C/V — 클립보드 host 위임(editor Spec §24.4 · 참고: §9.4). 이 도달성 하니스는 판정 도달만 재고,
                //   결선 본문의 host 콜백 호출은 재현하지 않는다(KDoc "재현 범위와 한계" —
                //   HandleEditorPreviewKeyTest·C-12 계열이 봉인).
                CtrlShortcutAction.Cut -> {
                    dispatched.add("Cut")
                    true
                }
                CtrlShortcutAction.Copy -> {
                    dispatched.add("Copy")
                    true
                }
                CtrlShortcutAction.Paste -> {
                    dispatched.add("Paste")
                    true
                }
                // Ctrl+A — 전체 선택(editor Spec §24.8, EditorCommand.SelectPageText dispatch).
                CtrlShortcutAction.SelectAll -> {
                    dispatched.add("SelectAll")
                    true
                }
                CtrlShortcutAction.Consume -> true
                CtrlShortcutAction.PassThrough -> false
            }
        }

        // bare-key 라우팅은 production 판정 SSoT [resolveBareKeyRoute] 를 직접 호출한다
        //   (Ctrl 판정이 [resolveCtrlShortcut] 를 호출하는 방식과 동형). 반환된 [BareKeyRoute] 의
        //   결정(consume)과 command 매핑을 재사상 없이 그대로 사용한다 — bare-key when replica 제거.
        //   Handle(command) → command sentinel 기록 + 소비(true); PassThrough → 위임(consume=false)
        //   으로 focus 를 쥔 편집 주체가 흡수한다. shiftPressed 는 keyEvent 의 실 Shift modifier
        //   상태를 그대로 넘긴다(참고: editor Spec §9.4·§23.5 — ExtendSelection 게이트가 프로덕션과 동형으로 도달하는지 재기
        //   위함) — 이 하니스가 재는 대상이 프로덕션 라우팅 도달성이므로 false 고정은 부적합하다.
        return when (
            val route = resolveBareKeyRoute(
                keyEvent.key,
                keyEvent.utf16CodePoint,
                editableFieldFocused,
                shiftPressed = keyEvent.isShiftPressed,
            )
        ) {
            is BareKeyRoute.Handle -> {
                dispatched.add(sentinelFor(route.command))
                true
            }
            // Page Up/Down — 뷰포트 전용 페이지 전환(AC5, D6=A). 위 Ctrl 분기와 동형으로 sentinel
            //   기록 + 소비(true)만 재현한다.
            is BareKeyRoute.PageNavigate -> {
                dispatched.add("PageNavigate.${route.request}")
                true
            }
            // Key.Cut/Copy/Paste 전용 키 — bare 경로에서도 클립보드 host 위임으로 귀착한다(editor Spec §24.4 · 참고: §9.4,
            //   runClipboardAction 이 Ctrl 경로와 결선을 공유). 위 Ctrl 분기와 동형으로 sentinel
            //   기록 + 소비(true)만 재현한다.
            is BareKeyRoute.Clipboard -> {
                dispatched.add("Clipboard.${route.action}")
                true
            }
            BareKeyRoute.PassThrough -> false
        }
    }

    /**
     * production [EditorCommand] → dispatch sentinel 라벨. reachability 관측이 command 매핑까지
     * 포착하도록 [resolveBareKeyRoute] 반환 command 를 직접 사상한다.
     */
    private fun sentinelFor(command: EditorCommand): String = when (command) {
        is EditorCommand.MoveCursor -> {
            val direction = (command.target as CursorTarget.Direction).direction
            "MoveCursor.$direction"
        }
        EditorCommand.DeleteBackward -> "DeleteBackward"
        EditorCommand.DeleteForward -> "DeleteForward"
        EditorCommand.InsertParagraphBreak -> "InsertParagraphBreak"
        else -> command.toString()
    }

    /**
     * 조상 Box 인터셉터 + focus 를 쥔 invisible BasicTextField 자손(Regime B)을 **1회** 세운다.
     *
     * `ComposeContentTestRule.setContent` 는 테스트당 정확히 1회만 허용되므로(2회 호출 시
     * `IllegalStateException("Cannot call setContent twice per test!")`), 노드 그래프 구성은 본
     * 헬퍼가 전담하고 키 주입은 [injectKeys] 가 반복 수행한다. 편집 focus regime 은
     * [LaunchedEffect] 의 `requestFocus()` 로 명시 성립시키고 `assertIsFocused()` 로 load-bearing
     * 검증한다 — `performKeyInput` 은 대상 노드에 focus 를 자동 요청하지 않으므로 이 명시 요청이
     * Regime B 전제(편집 focus 를 쥔 자손 BTF)를 실제로 세운다.
     */
    private fun composeRegimeB() {
        composeTestRule.setContent {
            val focusRequester = remember { FocusRequester() }
            val tfv = remember { TextFieldValue("") }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("ancestor")
                    .onPreviewKeyEvent { keyEvent ->
                        routeKeyEvent(keyEvent, transformActive = false, editableFieldFocused = false)
                    }
            ) {
                // Regime B — invisible BasicTextField 자손이 편집 focus 를 쥔다.
                BasicTextField(
                    value = tfv,
                    onValueChange = {},
                    modifier = Modifier
                        .size(1.dp)
                        .alpha(0f)
                        .focusRequester(focusRequester)
                        .testTag("ime")
                )
            }
            LaunchedEffect(Unit) { focusRequester.requestFocus() }
        }
        // Regime B 전제를 검증 — 조상-우선 도달 계약이 가정이 아니라 검증 대상이 된다.
        composeTestRule.onNodeWithTag("ime").assertIsFocused()
    }

    /**
     * [composeRegimeB] 로 세운 동일 노드에 키를 주입한다. 주입 전 [dispatched] 를 초기화하므로
     * 한 @Test 안에서 여러 키 시나리오를 순차 검증할 수 있다 (재-`setContent` 없음).
     */
    private fun injectKeys(block: androidx.compose.ui.test.KeyInjectionScope.() -> Unit) {
        dispatched.clear()
        composeTestRule.onNodeWithTag("ime").performKeyInput(block)
        composeTestRule.waitForIdle()
    }

    /**
     * IT-1 — Regime B(invisible BTF focus)에서 Ctrl+Z 주입 시 조상 인터셉터가 먼저 발화하여
     * Undo dispatch 에 도달한다 (focus-무관 도달, B1 해소의 회귀-넷). Ctrl+Y → Redo 도 동일 경로.
     */
    @Test
    fun it1_regimeB_ctrlZ_reachesUndoDispatch() {
        composeRegimeB()

        injectKeys { withKeyDown(Key.CtrlLeft) { pressKey(Key.Z) } }
        assertThat(dispatched).containsExactly("Undo")

        injectKeys { withKeyDown(Key.CtrlLeft) { pressKey(Key.Y) } }
        assertThat(dispatched).containsExactly("Redo")
    }

    /**
     * IT-2 — Regime B 에서 bare 편집 키(Backspace/Delete/방향키)는 조상 인터셉터의 문서 편집 경로에
     * 도달·소비되어 편집 동작이 보존된다. bare Handle arm 의 consume=true 는 [routeKeyEvent] 반환값을
     * 라우팅 site 에서 직접 관측해(dispatched 기록은 arm 진입만 증명) `is Handle -> { dispatch; false }`
     * 변이→consume(Boolean) 오배선까지 봉인한다 — U-1(resolveBareKeyRoute 반환값)이 넷하지 못하는
     * 라우팅 site 사상을 보완한다. Ctrl+편집 조합(Ctrl+Backspace)은 [CtrlShortcutAction.Consume]
     * → 조상이 소비(no-op swallow)하여 문서 커맨드 dispatch 0 (하위 BTF 도달도 0). `dispatched` 공집합은
     * pass-through 와 swallow 를 구별하지 못하므로, [routeKeyEvent] 가 Ctrl+편집에 consume(true) 를
     * 반환함을 직접 관측해 swallow 계약을 Ignore→Consume 전환에 민감하게 봉인한다.
     */
    @Test
    fun it2_regimeB_bareEditKeys_passThroughToDocumentDispatch() {
        composeRegimeB()

        injectKeys { pressKey(Key.Backspace) }
        assertThat(dispatched).containsExactly("DeleteBackward")

        injectKeys { pressKey(Key.Delete) }
        assertThat(dispatched).containsExactly("DeleteForward")

        injectKeys { pressKey(Key.DirectionLeft) }
        assertThat(dispatched).containsExactly("MoveCursor.Left")

        injectKeys { pressKey(Key.DirectionRight) }
        assertThat(dispatched).containsExactly("MoveCursor.Right")

        // bare Handle arm 의 consume=true 를 라우팅 site 에서 직접 관측한다. dispatched 기록은 Handle
        //   arm 진입만 증명할 뿐 반환값(consume)을 넷하지 못하므로, `is Handle -> { dispatch; false }`
        //   같은 변이→consume(Boolean) 오배선(bare 편집키가 소비되지 않아 자손 BTF InputConnection 에
        //   이중 도달하는 회귀)을 U-1(resolveBareKeyRoute 반환값) 넷 밖에서 별도로 봉인한다.
        val bareBackspace = KeyEvent(
            android.view.KeyEvent(
                /* downTime */ 0L,
                /* eventTime */ 0L,
                android.view.KeyEvent.ACTION_DOWN,
                android.view.KeyEvent.KEYCODE_DEL,
                /* repeat */ 0,
                /* metaState */ 0,
            )
        )
        assertThat(routeKeyEvent(bareBackspace, transformActive = false, editableFieldFocused = false)).isTrue()

        // Ctrl+Backspace — Ctrl+편집 조합은 조상이 no-op swallow(consume=true)하여 문서 커맨드 dispatch 0.
        injectKeys { withKeyDown(Key.CtrlLeft) { pressKey(Key.Backspace) } }
        assertThat(dispatched).isEmpty()

        // dispatched.isEmpty() 만으로는 pass-through(consume=false)와 no-op swallow(consume=true)를
        // 구별하지 못한다 (두 경우 모두 dispatched 공집합, onValueChange={} 로 자손도 무기록). resolver→라우팅이
        // 실제로 consume(true) 를 반환함을 직접 관측해 Ignore→Consume 전환에 민감한 회귀-넷으로 승격한다.
        val ctrlBackspace = KeyEvent(
            android.view.KeyEvent(
                /* downTime */ 0L,
                /* eventTime */ 0L,
                android.view.KeyEvent.ACTION_DOWN,
                android.view.KeyEvent.KEYCODE_DEL,
                /* repeat */ 0,
                android.view.KeyEvent.META_CTRL_ON,
            )
        )
        assertThat(routeKeyEvent(ctrlBackspace, transformActive = false, editableFieldFocused = false)).isTrue()
    }

    /**
     * I-2 — Regime B(invisible BTF focus)에서 bare 문자 키는 조상 인터셉터가 **소비하지 않고**
     * (consume=false) focus 자손 BasicTextField 로 위임한다. 이것이 하드웨어 키보드 한글 IME 조합이
     * onValueChange path 로 흡수되는 회귀 수정의 도달성 계약이다.
     *
     * bare-key 라우팅이 production [resolveBareKeyRoute] 로 **재바인딩(replica 제거)** 된 뒤에만 이
     * 문자 pass-through 관측이 자기 else-branch 를 테스트하는 tautology 를 벗어난다 — 문자 키에 대해
     * [resolveBareKeyRoute] 가 [BareKeyRoute.PassThrough] 를 반환함이 production 판정에 직접
     * 바인딩되어 검증된다. `dispatched` 공집합(조상 미dispatch) + [routeKeyEvent] 직접 반환값
     * false(조상 미소비)를 함께 관측해 pass-through 를 소비와 구별한다.
     */
    @Test
    fun it2b_regimeB_charKey_delegatedToImeNotConsumed() {
        composeRegimeB()

        // 문자 키 주입 — 조상 인터셉터는 dispatch 하지 않는다 (문자 InsertText 는 IME onValueChange
        //   단일 경로이며 조상 라우팅에 문자 dispatch 가 없다).
        injectKeys { pressKey(Key.A) }
        assertThat(dispatched).isEmpty()

        // dispatched.isEmpty() 는 pass-through 와 (문자 dispatch 없는) 소비를 구별하지 못하므로,
        //   routeKeyEvent 가 문자 키에 consume(false) 를 반환함을 직접 관측해 조상 미소비(IME 위임)를
        //   봉인한다 — PassThrough→false. codePoint 는 리터럴로 주입한다(KeyCharacterMap 무의존).
        val charA = KeyEvent(
            android.view.KeyEvent(
                /* downTime */ 0L,
                /* eventTime */ 0L,
                android.view.KeyEvent.ACTION_DOWN,
                android.view.KeyEvent.KEYCODE_A,
                /* repeat */ 0,
                /* metaState */ 0,
            )
        )
        assertThat(routeKeyEvent(charA, transformActive = false, editableFieldFocused = false)).isFalse()
    }

    /**
     * IT-3 — `editableFieldFocused = true`(D2, 편집형 양보 claim 보유자 focus 중) 상태에서 Ctrl+Z 는
     * 문서 Undo dispatch 에 도달하지 않고 소비 없이(consume=false) 통과한다. Regime B(IME 필드 focus)
     * 자체는 이 축과 독립이므로 재사용하되, 판정 입력만 `editableFieldFocused = true` 로 전환한다 —
     * UDQ-2=A(전 Ctrl 조합 pass-through) 도달성 회귀-넷.
     */
    @Test
    fun it3_editableFieldFocused_ctrlZ_passesThroughWithoutDispatch() {
        composeRegimeB()

        dispatched.clear()
        val ctrlZ = KeyEvent(
            android.view.KeyEvent(
                /* downTime */ 0L,
                /* eventTime */ 0L,
                android.view.KeyEvent.ACTION_DOWN,
                android.view.KeyEvent.KEYCODE_Z,
                /* repeat */ 0,
                android.view.KeyEvent.META_CTRL_ON,
            )
        )
        assertThat(routeKeyEvent(ctrlZ, transformActive = false, editableFieldFocused = true))
            .isFalse()
        assertThat(dispatched).isEmpty()
    }

    /**
     * IT-4 — `editableFieldFocused = true` 상태에서 bare 편집 키(Backspace)는 문서 커맨드 dispatch
     * 없이 소비 없이(consume=false) 통과한다. `false` 축(IT-2)이면 [BareKeyRoute.Handle] 로 귀착해
     * 소비되는 정확히 같은 키가 이 축에서는 pass-through 로 뒤집힘을 도달성 하니스로 봉인한다.
     */
    @Test
    fun it4_editableFieldFocused_bareBackspace_passesThroughWithoutDispatch() {
        composeRegimeB()

        dispatched.clear()
        val bareBackspace = KeyEvent(
            android.view.KeyEvent(
                /* downTime */ 0L,
                /* eventTime */ 0L,
                android.view.KeyEvent.ACTION_DOWN,
                android.view.KeyEvent.KEYCODE_DEL,
                /* repeat */ 0,
                /* metaState */ 0,
            )
        )
        assertThat(routeKeyEvent(bareBackspace, transformActive = false, editableFieldFocused = true))
            .isFalse()
        assertThat(dispatched).isEmpty()
    }
}
